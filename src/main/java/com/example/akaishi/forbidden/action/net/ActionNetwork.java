package com.example.akaishi.forbidden.action.net;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.action.core.ActionController;
import com.example.akaishi.forbidden.action.core.ActionHost;
import com.example.akaishi.forbidden.action.core.ActionInstance;
import com.example.akaishi.forbidden.action.core.ActionInterruptPolicy;
import com.example.akaishi.forbidden.action.core.ActionSpec;
import com.example.akaishi.forbidden.engine.EngineDiagnostics;
import com.example.akaishi.forbidden.engine.EngineNetwork;
import com.example.akaishi.forbidden.engine.EngineNetworkAoi;
import com.example.akaishi.forbidden.weapon.ForgedWeaponItem;
import dev.architectury.networking.NetworkManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * 动作框架 Architectury 网络通道与玩家服务端/客户端控制器管理表。
 *
 * <p>服务端在 {@code AkaishiForbiddenMod#init()} 调用 {@link #register()}，
 * 客户端在 {@code Env.CLIENT} 分支调用 {@link #registerClient()}。
 * 对未实现 {@link ActionHost} 的原版玩家，服务端通过 {@link #playerController(ServerPlayer)} 维护权威控制器，
 * 客户端收包后写入本类维护的轻量镜像表。
 */
public final class ActionNetwork {
    public static final ResourceLocation SYNC_CHANNEL = new ResourceLocation(AkaishiMod.MOD_ID, "action_sync");

    /** 触发 {@link ActionInterruptPolicy#ON_MOVE} 打断的水平位移阈值（格）：高于浮点抖动、低于 1 tick 潜行步幅。 */
    public static final double MOVE_INTERRUPT_THRESHOLD = 0.06D;
    private static final double MOVE_INTERRUPT_THRESHOLD_SQ = MOVE_INTERRUPT_THRESHOLD * MOVE_INTERRUPT_THRESHOLD;

    private static final class ServerPlayerSlot {
        final ActionController controller;
        @Nullable
        volatile MinecraftServer server;
        @Nullable
        volatile WeakReference<ServerPlayer> lastPlayer;
        double moveAnchorX = Double.NaN;
        double moveAnchorZ = Double.NaN;
        @Nullable
        ResourceLocation moveAnchorDimension;
        int latchedHotbarSlot = -1;

        ServerPlayerSlot(UUID id) {
            controller = new ActionController(spec -> captureBufferGuard(id, spec));
        }

        private BooleanSupplier captureBufferGuard(UUID id, ActionSpec spec) {
            ServerPlayer player = resolveLiveServerPlayer(id, this);
            if (player == null) return () -> false;
            boolean checkItem = ActionInterruptPolicy.has(spec.interruptFlags(), ActionInterruptPolicy.ON_ITEM_SWAP);
            boolean checkMove = ActionInterruptPolicy.has(spec.interruptFlags(), ActionInterruptPolicy.ON_MOVE);
            ResourceLocation dimension = player.serverLevel().dimension().location();
            MainHandSnapshot hand = checkItem ? new MainHandSnapshot(player) : null;
            double x = player.getX(), z = player.getZ();
            // 不能捕获原玩家或活的主手栈，换槽可能不发装备事件，同槽 NBT 也可能原地修改。
            return () -> {
                ServerPlayer live = resolveLiveServerPlayer(id, this);
                if (live == null || !live.isAlive() || !dimension.equals(live.serverLevel().dimension().location())) {
                    return false;
                }
                if (checkMove && exceedsMoveInterruptThreshold(x, z, live.getX(), live.getZ())) return false;
                return hand == null || hand.matches(live);
            };
        }

        void bind(@Nullable ServerPlayer player) {
            if (player == null) {
                return;
            }
            MinecraftServer srv = player.getServer();
            if (srv != null) {
                this.server = srv;
            }
            if (!player.isRemoved() && (lastPlayer == null || lastPlayer.get() != player)) {
                this.lastPlayer = new WeakReference<>(player);
            }
        }

        void release() {
            controller.setSyncListener(null);
            controller.clearAll();
            clearMoveAnchor();
            clearHotbarSlot();
            lastPlayer = null;
            server = null;
        }

        void latchMoveAnchor(ServerPlayer player) {
            this.moveAnchorX = player.getX();
            this.moveAnchorZ = player.getZ();
            this.moveAnchorDimension = player.serverLevel().dimension().location();
        }

        void clearMoveAnchor() {
            this.moveAnchorX = Double.NaN;
            this.moveAnchorZ = Double.NaN;
            this.moveAnchorDimension = null;
        }

        void latchHotbarSlot(ServerPlayer player) {
            this.latchedHotbarSlot = player.getInventory().selected;
        }

        void clearHotbarSlot() {
            this.latchedHotbarSlot = -1;
        }

        void detachPlayerIfMatches(@Nullable ServerPlayer player) {
            if (player == null) {
                return;
            }
            WeakReference<ServerPlayer> ref = this.lastPlayer;
            if (ref != null && ref.get() == player) {
                this.lastPlayer = null;
            }
        }
    }

    private static final Map<UUID, ServerPlayerSlot> SERVER_PLAYERS = new ConcurrentHashMap<>();
    private static final ClientActionMirrors CLIENT_MIRRORS = new ClientActionMirrors();
    private static volatile Consumer<EntityActionSyncS2C> clientHook = packet -> { };
    private static boolean registered;
    private static boolean clientRegistered;

    private ActionNetwork() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
    }

    public static void registerClient() {
        if (clientRegistered) {
            return;
        }
        clientRegistered = true;
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, SYNC_CHANNEL, (buffer, context) -> {
            EntityActionSyncS2C packet = EntityActionSyncS2C.decode(buffer);
            if (packet == null) {
                return;
            }
            context.queue(() -> {
                var player = context.getPlayer();
                if (player != null && !player.isRemoved()) {
                    applyClientPacket(player.level(), packet);
                }
            });
        });
    }

    public static void setClientHook(@Nullable Consumer<EntityActionSyncS2C> hook) {
        clientHook = hook == null ? packet -> { } : hook;
    }

    /**
     * 获取或创建服务端玩家的权威动作控制器（状态变化时实时解析当前在线 {@link ServerPlayer} 并广播，
     * 不在闭包中持有旧实体引用，防止跨维度或死亡重生后同步失效）。
     */
    public static ActionController playerController(ServerPlayer player) {
        Objects.requireNonNull(player, "player");
        UUID playerId = player.getUUID();
        ServerPlayerSlot slot = SERVER_PLAYERS.computeIfAbsent(playerId, id -> {
            ServerPlayerSlot created = new ServerPlayerSlot(id);
            created.controller.setSyncListener((channel, instance) -> {
                ServerPlayer target = resolveLiveServerPlayer(id, created);
                if (target != null) {
                    long now = target.serverLevel().getGameTime();
                    if (instance != null
                            && ActionInterruptPolicy.has(instance.spec().interruptFlags(), ActionInterruptPolicy.ON_MOVE)) {
                        // Always re-latch on every newly started ON_MOVE action so prior micro-drift never carries over.
                        created.latchMoveAnchor(target);
                    } else if (!created.controller.hasActiveWithInterrupt(ActionInterruptPolicy.ON_MOVE, now)) {
                        created.clearMoveAnchor();
                    }
                    if (instance != null
                            && ActionInterruptPolicy.has(instance.spec().interruptFlags(), ActionInterruptPolicy.ON_ITEM_SWAP)) {
                        created.latchHotbarSlot(target);
                    } else if (!created.controller.hasActiveWithInterrupt(ActionInterruptPolicy.ON_ITEM_SWAP, now)) {
                        created.clearHotbarSlot();
                    }
                    broadcast(target, channel, instance);
                }
            });
            return created;
        });
        slot.bind(player);
        return slot.controller;
    }

    @Nullable
    private static ServerPlayer resolveLiveServerPlayer(UUID playerId, ServerPlayerSlot slot) {
        MinecraftServer server = slot.server;
        WeakReference<ServerPlayer> ref = slot.lastPlayer;
        ServerPlayer fallback = ref == null ? null : ref.get();
        return resolveSyncTarget(
                playerId,
                server != null && server.getPlayerList() != null ? server.getPlayerList()::getPlayer : null,
                fallback,
                Entity::isRemoved);
    }

    /**
     * 权威目标解析：优先通过在线玩家表实时查找当前活着的玩家实体（自动跨越跨维度与死亡重生后的实体重建），
     * 仅在假人/测试实体不在在线列表时回退到未移除的最近绑定引用。
     */
    @Nullable
    public static <P> P resolveSyncTarget(@Nullable UUID playerId,
                                          @Nullable Function<UUID, P> serverLookup,
                                          @Nullable P fallback,
                                          Predicate<P> isRemoved) {
        Objects.requireNonNull(isRemoved, "isRemoved");
        if (playerId != null && serverLookup != null) {
            P live = serverLookup.apply(playerId);
            if (live != null && !isRemoved.test(live)) {
                return live;
            }
        }
        return fallback != null && !isRemoved.test(fallback) ? fallback : null;
    }

    /** 纯数值水平位移判定（供服务端 {@code ON_MOVE} 打断检测与独立单测共用）。 */
    public static boolean exceedsMoveInterruptThreshold(double anchorX, double anchorZ,
                                                        double currentX, double currentZ) {
        if (!Double.isFinite(anchorX) || !Double.isFinite(anchorZ)
                || !Double.isFinite(currentX) || !Double.isFinite(currentZ)) {
            return false;
        }
        double dx = currentX - anchorX;
        double dz = currentZ - anchorZ;
        return (dx * dx + dz * dz) > MOVE_INTERRUPT_THRESHOLD_SQ;
    }

    /** 快捷栏选中槽位变更判定（防止手持两把同 Item 武器切槽漏过 {@code ON_ITEM_SWAP}）。 */
    public static boolean hasHotbarSlotChanged(int latchedSlot, int currentSlot) {
        return latchedSlot >= 0 && currentSlot >= 0 && latchedSlot != currentSlot;
    }

    /** 主手动作入队或进入可能换装的回调前取样。仅保留槽位和独立栈副本。 */
    public static final class MainHandSnapshot {
        private final int slot;
        private final ItemStack held;

        public MainHandSnapshot(ServerPlayer player) {
            slot = player.getInventory().selected;
            held = player.getMainHandItem().copy();
        }

        public boolean matches(ServerPlayer player) {
            return slot == player.getInventory().selected && isSameEquippedItemIdentity(held, player.getMainHandItem());
        }
    }

    /**
     * 判定主手前后 {@link ItemStack} 是否仍为同一把装备实例：
     * 忽略原版 Damage 和锻制武器自身的回韧余量，保留部件、词条、附魔及能力差异。
     */
    public static boolean isSameEquippedItemIdentity(@Nullable ItemStack from, @Nullable ItemStack to) {
        if (from == to) {
            return true;
        }
        if (from == null || to == null || from.isEmpty() != to.isEmpty()) {
            return false;
        }
        if (from.isEmpty()) {
            return true;
        }
        if (!ItemStack.isSameItem(from, to) || !from.areCapsCompatible(to)) {
            return false;
        }
        CompoundTag a = from.getTag(), b = to.getTag();
        boolean ignoreCredit = from.getItem() instanceof ForgedWeaponItem
                && ForgedWeaponItem.validRepairCredit(a) && ForgedWeaponItem.validRepairCredit(b);
        return sameEquipmentTags(a, b, ignoreCredit);
    }

    /** 比较两份物品 NBT（忽略原版 {@code Damage} 耐久损耗字段），供装备替换检测与纯 CPU 自测共用。 */
    public static boolean areItemTagsEquivalentIgnoringDamage(@Nullable CompoundTag a, @Nullable CompoundTag b) {
        return sameEquipmentTags(a, b, false);
    }

    private static boolean sameEquipmentTags(@Nullable CompoundTag a, @Nullable CompoundTag b, boolean ignoreCredit) {
        if (a == b) {
            return true;
        }
        Set<String> keysA = a == null ? Set.of() : a.getAllKeys();
        Set<String> keysB = b == null ? Set.of() : b.getAllKeys();
        for (String key : keysA) {
            if (ItemStack.TAG_DAMAGE.equals(key) || (ignoreCredit && ForgedWeaponItem.REPAIR_CREDIT.equals(key))) {
                continue;
            }
            if (b == null || !Objects.equals(a.get(key), b.get(key))) {
                return false;
            }
        }
        for (String key : keysB) {
            if (ItemStack.TAG_DAMAGE.equals(key) || (ignoreCredit && ForgedWeaponItem.REPAIR_CREDIT.equals(key))) {
                continue;
            }
            if (a == null || !a.contains(key)) {
                return false;
            }
        }
        return true;
    }

    /** 查询服务端实体（含 {@link ActionHost} 与已激活过的 {@link ServerPlayer}）当前的控制器；无则返回 {@code null}。 */
    @Nullable
    public static ActionController peekServerController(@Nullable Entity entity) {
        if (entity instanceof ActionHost host) {
            return host.actionController();
        }
        if (entity instanceof ServerPlayer player) {
            ServerPlayerSlot slot = SERVER_PLAYERS.get(player.getUUID());
            return slot == null ? null : slot.controller;
        }
        return null;
    }

    /** 服务端玩家每 tick 推进，若所有通道与缓冲均已空闲则无需额外工作。 */
    public static void tickServerPlayer(@Nullable ServerPlayer player) {
        if (player == null) {
            return;
        }
        ServerPlayerSlot slot = SERVER_PLAYERS.get(player.getUUID());
        if (slot != null) {
            slot.bind(player);
            slot.controller.tick(player.serverLevel().getGameTime(), null);
        }
    }

    /**
     * 服务端玩家水平位移打断检测：仅当存在带 {@link ActionInterruptPolicy#ON_MOVE} 标志的活跃动作时，
     * 才记录起手位置锚点并在水平位移超过 {@link #MOVE_INTERRUPT_THRESHOLD} 时自动打断；空闲时零开销。
     */
    public static boolean checkServerPlayerMovementInterrupt(@Nullable ServerPlayer player) {
        if (player == null) {
            return false;
        }
        ServerPlayerSlot slot = SERVER_PLAYERS.get(player.getUUID());
        if (slot == null) {
            return false;
        }
        slot.bind(player);
        long now = player.serverLevel().getGameTime();
        if (!slot.controller.hasActiveWithInterrupt(ActionInterruptPolicy.ON_MOVE, now)) {
            slot.clearMoveAnchor();
            return false;
        }
        ResourceLocation dim = player.serverLevel().dimension().location();
        double x = player.getX();
        double z = player.getZ();
        if (Double.isNaN(slot.moveAnchorX) || !Objects.equals(slot.moveAnchorDimension, dim)) {
            slot.moveAnchorX = x;
            slot.moveAnchorZ = z;
            slot.moveAnchorDimension = dim;
            return false;
        }
        if (exceedsMoveInterruptThreshold(slot.moveAnchorX, slot.moveAnchorZ, x, z)) {
            slot.clearMoveAnchor();
            slot.controller.interruptBy(ActionInterruptPolicy.ON_MOVE);
            return true;
        }
        return false;
    }

    /**
     * 服务端玩家主手快捷栏槽位切换打断检测：即便两个槽位放有完全相同的物品，切槽也立即触发 {@link ActionInterruptPolicy#ON_ITEM_SWAP}。
     */
    public static boolean checkServerPlayerHotbarSwap(@Nullable ServerPlayer player) {
        if (player == null) {
            return false;
        }
        ServerPlayerSlot slot = SERVER_PLAYERS.get(player.getUUID());
        if (slot == null) {
            return false;
        }
        slot.bind(player);
        long now = player.serverLevel().getGameTime();
        if (!slot.controller.hasActiveWithInterrupt(ActionInterruptPolicy.ON_ITEM_SWAP, now)) {
            slot.clearHotbarSlot();
            return false;
        }
        int currentSlot = player.getInventory().selected;
        if (slot.latchedHotbarSlot < 0) {
            slot.latchedHotbarSlot = currentSlot;
            return false;
        }
        if (hasHotbarSlotChanged(slot.latchedHotbarSlot, currentSlot)) {
            slot.clearHotbarSlot();
            slot.controller.interruptBy(ActionInterruptPolicy.ON_ITEM_SWAP);
            return true;
        }
        return false;
    }

    /** 玩家死亡、跨维度或 Clone 时清空服务端玩家活跃动作、重置移动锚点并刷新/解绑实体引用。 */
    public static void clearServerPlayer(@Nullable ServerPlayer player) {
        if (player == null) {
            return;
        }
        ServerPlayerSlot slot = SERVER_PLAYERS.get(player.getUUID());
        if (slot != null) {
            slot.clearMoveAnchor();
            slot.clearHotbarSlot();
            if (!player.isRemoved() && !player.isDeadOrDying()) {
                slot.bind(player);
            }
            slot.controller.clearAll();
            if (player.isRemoved() || player.isDeadOrDying()) {
                slot.detachPlayerIfMatches(player);
            }
        }
    }

    /** 玩家登出时释放服务端控制器条目与移动锚点。 */
    public static void removeServerPlayer(@Nullable UUID playerId) {
        ServerPlayerSlot removed = playerId == null ? null : SERVER_PLAYERS.remove(playerId);
        if (removed != null) {
            removed.release();
        }
    }

    /** 服务端停服时清空玩家控制器表与全部引用。 */
    public static void clearAllServerPlayers() {
        for (ServerPlayerSlot slot : SERVER_PLAYERS.values()) {
            slot.release();
        }
        SERVER_PLAYERS.clear();
    }

    /** 向所有追踪 {@code entity} 的真实联机玩家（若自身为玩家则包含自身）广播单通道状态。 */
    public static void broadcast(Entity entity, ActionChannel channel, @Nullable ActionInstance instance) {
        if (entity == null || !(entity.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        EntityActionSyncS2C packet = EntityActionSyncS2C.fromState(
                entity.getId(), channel, instance, serverLevel.getGameTime());
        ServerChunkCache chunkSource = serverLevel.getChunkSource();
        double maxDist = entity.getType().clientTrackingRange() * 16.0;
        List<ServerPlayer> chunkWatchers = chunkSource.chunkMap.getPlayers(entity.chunkPosition(), false);
        boolean sentSelf = false;
        int culled = 0;
        for (ServerPlayer viewer : chunkWatchers) {
            if (viewer == entity) {
                sentSelf = true;
                sendToPlayer(viewer, packet);
            } else if (!EngineNetworkAoi.isConnected(viewer)) {
                continue;
            } else if (EngineNetworkAoi.isWithinRange(viewer.position(), entity.position(), maxDist)) {
                sendToPlayer(viewer, packet);
            } else {
                culled++;
            }
        }
        if (culled > 0) {
            EngineDiagnostics.aoiCulled(SYNC_CHANNEL, culled);
        }
        if (!sentSelf && entity instanceof ServerPlayer self) {
            sendToPlayer(self, packet);
        }
    }

    /** 迟到观察者（StartTracking）接入时，补发目标实体（含 ActionHost 与玩家）当前全部活跃通道快照。 */
    public static void syncAllToPlayer(ServerPlayer viewer, Entity target) {
        if (viewer == null || target == null || !(target.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        ActionController controller = peekServerController(target);
        if (controller == null) {
            return;
        }
        long now = serverLevel.getGameTime();
        controller.forEachActive(now, (channel, instance) ->
                sendToPlayer(viewer, EntityActionSyncS2C.fromState(target.getId(), channel, instance, now)));
    }

    public static void sendToPlayer(ServerPlayer player, EntityActionSyncS2C packet) {
        if (packet == null || !EngineNetworkAoi.isConnected(player)) {
            return;
        }
        EngineNetwork.sendToPlayer(player, SYNC_CHANNEL, packet.encode());
    }

    /** 供客户端姿态/渲染层查询任意实体的动作控制器（优先实体自身 ActionHost，否则读镜像）。 */
    @Nullable
    public static ActionController clientController(Entity entity) {
        if (entity == null) {
            return null;
        }
        if (entity instanceof ActionHost host) {
            return host.actionController();
        }
        return CLIENT_MIRRORS.controller(entity);
    }

    /** 仅含已同步的动作。实例号只在客户端分配，校正后的本地起点和服务端起点均不充当实例号。 */
    public record ClientAction(int entityId, UUID entityUuid, long instanceId, ActionSpec spec,
                               long startGameTime, double rate, int variant) {
        public double age(long gameTime, float partialTick) {
            return Math.max(0.0, gameTime - startGameTime + partialTick) * rate;
        }
    }

    /** 客户端主线程只读快照。仅在活跃集合发生变化时重建，不向绘制层暴露控制器、实体或可变实例。 */
    public static List<ClientAction> activeClientActions(@Nullable Level level) {
        return CLIENT_MIRRORS.snapshot(level);
    }

    /** 首个客户端 tick 之前也可能已经接收了本世界的同步。 */
    public static boolean hasClientStateFor(Level level) {
        return CLIENT_MIRRORS.belongsTo(level);
    }

    /** 离场事件要核对实际对象，避免旧实体迟到的事件删除同编号后继。 */
    public static void evictClientEntity(Entity entity) {
        CLIENT_MIRRORS.evict(entity.getId(), entity);
    }

    public static void evictClientEntity(int entityId) {
        CLIENT_MIRRORS.evict(entityId, null);
    }

    /** 客户端周期清理已过期的镜像条目，防止丢包或实体销毁后残留。 */
    public static void pruneExpiredMirrors(long clientGameTime) {
        CLIENT_MIRRORS.prune(clientGameTime);
    }

    /** 客户端登出或切换世界时清空镜像表。 */
    public static void clearClientMirrors() {
        CLIENT_MIRRORS.clear();
    }

    static long resolveClientStartGameTime(@Nullable Level level, EntityActionSyncS2C packet) {
        if (level == null || packet.actionId() == null) {
            return packet.startGameTime();
        }
        long localNow = level.getGameTime();
        long localElapsed = localNow - packet.startGameTime();
        if (localElapsed < 0L || Math.abs(localElapsed - packet.elapsedTicks()) > 2L) {
            return localNow - packet.elapsedTicks();
        }
        return packet.startGameTime();
    }

    static void applyClientPacket(@Nullable Level level, EntityActionSyncS2C packet) {
        if (CLIENT_MIRRORS.apply(level, packet)) {
            clientHook.accept(packet);
        }
    }
}
