package com.example.akaishi.forbidden.boss.agaitolos.arena;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.example.akaishi.forbidden.nether.worldgen.PalaceBlueprint;
import com.example.akaishi.forbidden.nether.worldgen.PalacePartitionPiece;
import com.example.akaishi.forbidden.nether.worldgen.PalaceProtection;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 王座殿<b>殿堂战场</b>（v2 方案 §2，2026-11-25 用户选定方案 A）：女王在精修王庭的王座长厅内开战时，
 * 把 {@link ThroneHall#SEAL_BOXES} 的 44 处通往其它房间的开口临时封死，高窗等露天开口由服务端边界兜底。
 * <p>
 * <b>不清场、不做快照</b>：只在「蓝图原状不挡路、当前世界也不挡路」的格子放 {@link #SEAL}；
 * 撤封时凡是当前仍为 {@link #SEAL} 的封门格，一律写回<b>蓝图原状</b>（已按整座宫城的旋转转好朝向）。
 * 蓝图本身就是还原凭据，所以中途崩服、重启都能收敛回原样；封门方块不在蓝图调色板里，撤封不会误删建筑。
 * <p>
 * <b>状态机</b>（同一时刻全服只有一座王庭、一条记录，存主世界数据盘）：
 * <pre>
 *   begin → SEALING ──(封完)──→ ACTIVE ──(BOSS 离场/死亡/移除)──→ UNSEALING ──(扫完)──→ 记录注销
 *              └──────────────(BOSS 离场)──────────────────────────↗
 * </pre>
 * <b>女王在场判定</b>（2026-11-25 用户选定「两者都做」，修复封门中途重启即撤封的缺陷）：
 * <ul>
 *   <li>SEALING/ACTIVE 期用一张不落盘的区块票据（{@link #BOSS_TICKET}）跟随女王所在区块，她不会因区块卸载消失；
 *       重启后按记录里的 {@code BossChunk} 重新挂票。</li>
 *   <li>找不到女王时区分两种情况：她最后所在区块的实体尚未加载 ⇒ 保持现状等待（封门暂停），
 *       超过 {@link #MISSING_TIMEOUT_TICKS} 仍未出现才按离场撤封；实体已加载却没有她 ⇒ 离场。</li>
 *   <li>死亡与移除仍由 {@link #end} 直接转入撤封，不经这里的等待。</li>
 * </ul>
 * <b>边界</b>（ACTIVE 期每 {@link #GUARD_INTERVAL_TICKS} tick）：进过长厅的生存/冒险玩家一旦越出
 * {@link ThroneHall#inHall} 就被送回殿门内侧；越出 {@link #LEASH_DISTANCE} 视为已离开（死亡回城、跨维度），不再拉回。
 * 女王越出长厅则送回开战落脚点。创造/旁观玩家不受约束。
 * <p>
 * 只接管精修蓝图（{@link PalacePartitionPiece#BLUEPRINT}）王庭；旧存档的 G10 原型王庭没有这座殿，不封门。
 * <p>未验证：实机观感、封门期间站在门洞里的实体、多人；女王真正离场且区块迟迟不加载时的超时兜底未实机触发。
 */
public final class ThroneHallArena {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** 封门方块：哭泣黑曜石（与旧下界牢狱同族；不在 ember_court_v10 调色板中，撤封据此识别）。 */
    public static final BlockState SEAL = Blocks.CRYING_OBSIDIAN.defaultBlockState();
    /** 每 tick 处理的封门格数：共 6983 格，约 14 tick 封完。 */
    public static final int CELLS_PER_TICK = 512;
    public static final int GUARD_INTERVAL_TICKS = 10;
    /** 离殿门超过这个距离的参战者视为已离场（死亡回城、传送走），不再拉回。 */
    public static final double LEASH_DISTANCE = 192;
    public static final int PERSIST_INTERVAL_TICKS = 100;
    /** 女王所在区块实体迟迟未加载时，最多等这么久再按离场撤封（兜底，避免记录永远挂着）。 */
    public static final int MISSING_TIMEOUT_TICKS = 600;
    /** 票据半径 2：女王所在区块为实体运算级（与原版强制加载同级），相邻区块保持加载。 */
    public static final int BOSS_TICKET_RADIUS = 2;
    /** 交战期间跟随女王的区块票据；不落盘，重启后由 {@link Record#bossChunk} 重新挂上。 */
    private static final TicketType<ChunkPos> BOSS_TICKET =
            TicketType.create("forbidden_hex_throne_hall", Comparator.comparingLong(ChunkPos::toLong));
    private static final long NO_TICKET = Long.MAX_VALUE;

    private ThroneHallArena() {
    }

    enum Stage { SEALING, ACTIVE, UNSEALING }

    private enum Presence { PRESENT, WAITING, GONE }

    static final class Record {
        final ResourceLocation dimension;
        final UUID bossId;
        final int coreX, coreZ, turns;
        Stage stage;
        int cursor;
        /** 女王最后所在区块（落盘）：重启后据此挂票、判断「未加载」还是「已离场」。 */
        long bossChunk;
        /** 连续找不到女王且其区块实体未加载的 tick 数（不落盘：重启后重新计时）。 */
        int missingTicks;
        /** 当前挂着票据的区块（不落盘）。 */
        long ticketChunk = NO_TICKET;
        /** 进过长厅的玩家（不落盘：重启后从新进殿者重新累计）。 */
        final Set<UUID> participants = new HashSet<>();

        Record(ResourceLocation dimension, UUID bossId, int coreX, int coreZ, int turns, Stage stage, int cursor, long bossChunk) {
            this.dimension = dimension; this.bossId = bossId; this.coreX = coreX; this.coreZ = coreZ; this.turns = turns;
            this.stage = stage; this.cursor = cursor; this.bossChunk = bossChunk;
        }

        ThroneHall hall() {
            return ThroneHall.of(coreX, coreZ, turns);
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("Dimension", dimension.toString());
            tag.putUUID("Boss", bossId);
            tag.putInt("CoreX", coreX); tag.putInt("CoreZ", coreZ); tag.putInt("Turns", turns);
            tag.putString("Stage", stage.name()); tag.putInt("Cursor", cursor);
            tag.putLong("BossChunk", bossChunk);
            return tag;
        }

        static Record load(CompoundTag tag) {
            Stage stage;
            try {
                stage = Stage.valueOf(tag.getString("Stage"));
            } catch (IllegalArgumentException e) {
                stage = Stage.UNSEALING; // 无法识别的状态一律按撤封处理：只会还原封门方块，安全
            }
            Record r = new Record(new ResourceLocation(tag.getString("Dimension")), tag.getUUID("Boss"),
                    tag.getInt("CoreX"), tag.getInt("CoreZ"), tag.getInt("Turns"), stage, tag.getInt("Cursor"), 0L);
            // 修复前的旧记录没有 BossChunk：退回开战落脚点所在区块（ACTIVE 期边界会把女王拉回长厅）
            r.bossChunk = tag.contains("BossChunk", Tag.TAG_LONG) ? tag.getLong("BossChunk") : new ChunkPos(r.hall().bossStart()).toLong();
            return r;
        }
    }

    /** 主世界数据盘上的殿堂战场记录（与 {@link ArenaSnapshotStore} 同一口径）。 */
    public static final class Store extends SavedData {
        public static final String DATA_NAME = "akaishi_throne_hall";
        @Nullable Record record;

        public Store() {
        }

        public Store(CompoundTag tag) {
            if (tag.contains("Hall", 10)) record = Record.load(tag.getCompound("Hall"));
        }

        public static Store get(ServerLevel level) {
            return level.getServer().overworld().getDataStorage().computeIfAbsent(Store::new, Store::new, DATA_NAME);
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            if (record != null) tag.put("Hall", record.save());
            return tag;
        }
    }

    /** 蓝图原状/当前状态是否不挡路（空气、地毯、火把等无碰撞箱的方块）。 */
    public static boolean passable(BlockState state) {
        return state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
    }

    // ---------------------------------------------------------------- 对外入口

    /**
     * 女王在王庭内开战时调用（{@link NetherPrisonArena#begin} 的王庭分支）。
     * @return 该位置属于王庭（无论是否真的封门），调用方据此不再铺临时牢狱
     */
    public static boolean begin(ServerLevel level, LivingEntity boss) {
        var found = PalaceProtection.pieceAt(level, boss.blockPosition());
        if (found.isEmpty()) return false;
        PalacePartitionPiece piece = found.get();
        if (piece.layout() != PalacePartitionPiece.BLUEPRINT) {
            LOGGER.info("[akaishi] {} 位于 G10 原型王庭，无殿堂战场，不封门", boss.blockPosition());
            return true;
        }
        var plan = piece.plan();
        ThroneHall hall = ThroneHall.of(plan);
        if (!hall.inHall(boss.blockPosition())) {
            LOGGER.info("[akaishi] {} 在王庭内但不在王座长厅，不封门", boss.blockPosition());
            return true;
        }
        Store store = Store.get(level);
        Record old = store.record;
        if (old != null && old.stage != Stage.UNSEALING && !old.bossId.equals(boss.getUUID())) {
            LOGGER.warn("[akaishi] 王座殿已被另一场战斗封锁（{}），本次不重复封门", old.bossId);
            return true;
        }
        if (old != null) releaseTicket(level, old);
        // 覆盖撤封中的旧记录是安全的：封门只放 SEAL，撤封只认 SEAL，两者对同一组格子幂等
        store.record = new Record(level.dimension().location(), boss.getUUID(), plan.coreX(), plan.coreZ(),
                plan.quarterTurns(), Stage.SEALING, 0, new ChunkPos(boss.blockPosition()).toLong());
        store.setDirty();
        ArenaSnapshotStore.persistNow(level); // 先落盘再改方块：世界被改过就一定有撤封凭据
        LOGGER.info("[akaishi] 王座殿封门开始：core=({}, {}) turns={} cells={}",
                plan.coreX(), plan.coreZ(), plan.quarterTurns(), ThroneHall.sealCellCount());
        return true;
    }

    /** 战斗结束（BOSS 死亡 / 被移除）：转入撤封。幂等。 */
    public static void end(LivingEntity boss) {
        if (!(boss.level() instanceof ServerLevel level)) return;
        Store store = Store.get(level);
        Record r = store.record;
        if (r != null && r.bossId.equals(boss.getUUID()) && r.stage != Stage.UNSEALING) {
            startUnseal(level, store, r);
        }
    }

    /** 当前是否有殿堂战场在封门/交战/撤封中。 */
    public static boolean isEngaged(ServerLevel level) {
        return Store.get(level).record != null;
    }

    // ---------------------------------------------------------------- 每 tick 驱动

    public static void serverTick(ServerLevel level) {
        Store store = Store.get(level);
        Record r = store.record;
        if (r == null || !level.dimension().location().equals(r.dimension)) return;
        switch (r.stage) {
            case SEALING -> {
                Presence p = presence(level, store, r);
                if (p == Presence.GONE) {
                    startUnseal(level, store, r);
                } else {
                    holdTicket(level, r);
                    if (p == Presence.PRESENT && step(level, r, true)) {
                        r.stage = Stage.ACTIVE; r.cursor = 0; store.setDirty();
                        ArenaSnapshotStore.persistNow(level);
                        LOGGER.info("[akaishi] 王座殿封门完成");
                    }
                }
            }
            case ACTIVE -> {
                Presence p = presence(level, store, r);
                if (p == Presence.GONE) {
                    startUnseal(level, store, r);
                } else {
                    holdTicket(level, r);
                    if (p == Presence.PRESENT && level.getGameTime() % GUARD_INTERVAL_TICKS == 0) guard(level, r);
                }
            }
            case UNSEALING -> {
                releaseTicket(level, r);
                if (step(level, r, false)) {
                    store.record = null; store.setDirty();
                    ArenaSnapshotStore.persistNow(level);
                    LOGGER.info("[akaishi] 王座殿撤封完成");
                }
            }
        }
        if (store.record != null && store.record.stage != Stage.ACTIVE) {
            store.setDirty();
            if (level.getGameTime() % PERSIST_INTERVAL_TICKS == 0) ArenaSnapshotStore.persistNow(level);
        }
    }

    private static void startUnseal(ServerLevel any, Store store, Record r) {
        releaseTicket(any, r);
        r.stage = Stage.UNSEALING; r.cursor = 0; r.missingTicks = 0; r.participants.clear(); store.setDirty();
    }

    /**
     * 女王是否在场。在场时顺带更新 {@link Record#bossChunk}；找不到时按她最后所在区块的实体加载状态区分
     * 「还没加载出来（等待）」与「确已离场」。
     */
    private static Presence presence(ServerLevel level, Store store, Record r) {
        Entity boss = level.getEntity(r.bossId);
        if (boss instanceof AgaitolosEntity queen) {
            if (!queen.isAlive() || queen.isRemoved()) return Presence.GONE;
            long chunk = ChunkPos.asLong(queen.getBlockX() >> 4, queen.getBlockZ() >> 4);
            if (chunk != r.bossChunk) {
                r.bossChunk = chunk; store.setDirty();
            }
            if (r.missingTicks > 0) {
                LOGGER.info("[akaishi] 王座殿：女王在等待 {} tick 后已加载，继续{}", r.missingTicks, r.stage == Stage.SEALING ? "封门" : "交战");
                r.missingTicks = 0;
            }
            return Presence.PRESENT;
        }
        if (boss != null) return Presence.GONE; // 该 UUID 已不是女王
        ChunkPos last = new ChunkPos(r.bossChunk);
        if (level.areEntitiesLoaded(r.bossChunk)) {
            LOGGER.info("[akaishi] 王座殿：女王最后所在区块 {} 实体已加载但找不到她，按离场撤封", last);
            return Presence.GONE;
        }
        if (r.missingTicks++ == 0) LOGGER.info("[akaishi] 王座殿：女王所在区块 {} 实体尚未加载，保持{}并等待", last, r.stage);
        if (r.missingTicks > MISSING_TIMEOUT_TICKS) {
            LOGGER.warn("[akaishi] 王座殿：等待女王加载超过 {} tick，按离场撤封", MISSING_TIMEOUT_TICKS);
            return Presence.GONE;
        }
        return Presence.WAITING;
    }

    @Nullable
    private static ServerLevel hallLevel(ServerLevel any, Record r) {
        return any.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, r.dimension));
    }

    /** 把票据挂到 {@link Record#bossChunk}（已挂在别处则先摘）。 */
    private static void holdTicket(ServerLevel level, Record r) {
        if (r.ticketChunk == r.bossChunk) return;
        releaseTicket(level, r);
        ChunkPos pos = new ChunkPos(r.bossChunk);
        level.getChunkSource().addRegionTicket(BOSS_TICKET, pos, BOSS_TICKET_RADIUS, pos);
        r.ticketChunk = r.bossChunk;
    }

    private static void releaseTicket(ServerLevel any, Record r) {
        if (r.ticketChunk == NO_TICKET) return;
        ServerLevel level = hallLevel(any, r);
        if (level != null) {
            ChunkPos pos = new ChunkPos(r.ticketChunk);
            level.getChunkSource().removeRegionTicket(BOSS_TICKET, pos, BOSS_TICKET_RADIUS, pos);
        }
        r.ticketChunk = NO_TICKET;
    }

    /**
     * 推进封门/撤封一批。区块未加载时停在当前格等下一 tick（撤封必须逐格做完，不能跳过）。
     * @return 是否已扫完全部封门格
     */
    static boolean step(ServerLevel level, Record r, boolean seal) {
        ThroneHall hall = r.hall();
        PalaceBlueprint.Reader blueprint = PalaceBlueprint.get().reader(r.turns);
        int[] c = new int[3];
        int total = ThroneHall.sealCellCount();
        for (int budget = CELLS_PER_TICK; budget > 0 && r.cursor < total; budget--) {
            ThroneHall.sealCell(r.cursor, c);
            BlockPos pos = hall.toWorld(c[0], c[1], c[2]);
            if (!level.hasChunkAt(pos)) return false;
            BlockState current = level.getBlockState(pos);
            if (seal) {
                if (passable(current) && passable(blueprint.state(c[0], c[1], c[2]))) {
                    level.setBlock(pos, SEAL, Block.UPDATE_CLIENTS);
                }
            } else if (current.is(SEAL.getBlock())) {
                level.setBlock(pos, blueprint.state(c[0], c[1], c[2]), Block.UPDATE_CLIENTS);
            }
            r.cursor++;
        }
        return r.cursor >= total;
    }

    /** ACTIVE 期边界：参战玩家拉回殿门内侧，女王拉回开战落脚点。 */
    private static void guard(ServerLevel level, Record r) {
        ThroneHall hall = r.hall();
        Entity boss = level.getEntity(r.bossId);
        if (boss != null && !hall.inHall(boss.blockPosition())) {
            BlockPos start = hall.bossStart();
            boss.teleportTo(start.getX() + .5, start.getY(), start.getZ() + .5);
        }
        BlockPos entry = hall.entry();
        double leash = LEASH_DISTANCE * LEASH_DISTANCE;
        r.participants.removeIf(id -> {
            var p = level.getPlayerByUUID(id);
            return p == null || !p.isAlive();
        });
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || player.isCreative() || !player.isAlive()) continue;
            UUID id = player.getUUID();
            if (hall.inHall(player.blockPosition())) {
                r.participants.add(id);
            } else if (r.participants.contains(id)) {
                if (player.distanceToSqr(entry.getX() + .5, entry.getY(), entry.getZ() + .5) > leash) {
                    r.participants.remove(id);
                } else {
                    player.teleportTo(level, entry.getX() + .5, entry.getY(), entry.getZ() + .5, player.getYRot(), player.getXRot());
                    player.displayClientMessage(Component.translatableWithFallback(
                            "message.forbidden_hex.throne_hall.sealed", "王座殿已被封锁，无法离开"), true);
                }
            }
        }
    }
}
