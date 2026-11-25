package com.example.akaishi.forbidden.boss.agaitolos.arena;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.example.akaishi.forbidden.nether.worldgen.PalaceBlueprint;
import com.example.akaishi.forbidden.nether.worldgen.PalacePartitionPiece;
import com.example.akaishi.forbidden.nether.worldgen.PalaceProtection;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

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
 *   begin → SEALING ──(封完)──→ ACTIVE ──(BOSS 不在场/死亡/移除)──→ UNSEALING ──(扫完)──→ 记录注销
 *              └──────────────(BOSS 不在场)──────────────────────────↗
 * </pre>
 * <b>边界</b>（ACTIVE 期每 {@link #GUARD_INTERVAL_TICKS} tick）：进过长厅的生存/冒险玩家一旦越出
 * {@link ThroneHall#inHall} 就被送回殿门内侧；越出 {@link #LEASH_DISTANCE} 视为已离开（死亡回城、跨维度），不再拉回。
 * 女王越出长厅则送回开战落脚点。创造/旁观玩家不受约束。
 * <p>
 * 只接管精修蓝图（{@link PalacePartitionPiece#BLUEPRINT}）王庭；旧存档的 G10 原型王庭没有这座殿，不封门。
 * <p>未验证：实机观感、封门期间站在门洞里的实体、多人与重启后 BOSS 未及加载就被判离场（与旧牢狱看门狗同口径）。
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

    private ThroneHallArena() {
    }

    enum Stage { SEALING, ACTIVE, UNSEALING }

    static final class Record {
        final ResourceLocation dimension;
        final UUID bossId;
        final int coreX, coreZ, turns;
        Stage stage;
        int cursor;
        /** 进过长厅的玩家（不落盘：重启后从新进殿者重新累计）。 */
        final Set<UUID> participants = new HashSet<>();

        Record(ResourceLocation dimension, UUID bossId, int coreX, int coreZ, int turns, Stage stage, int cursor) {
            this.dimension = dimension; this.bossId = bossId; this.coreX = coreX; this.coreZ = coreZ; this.turns = turns;
            this.stage = stage; this.cursor = cursor;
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
            return tag;
        }

        static Record load(CompoundTag tag) {
            Stage stage;
            try {
                stage = Stage.valueOf(tag.getString("Stage"));
            } catch (IllegalArgumentException e) {
                stage = Stage.UNSEALING; // 无法识别的状态一律按撤封处理：只会还原封门方块，安全
            }
            return new Record(new ResourceLocation(tag.getString("Dimension")), tag.getUUID("Boss"),
                    tag.getInt("CoreX"), tag.getInt("CoreZ"), tag.getInt("Turns"), stage, tag.getInt("Cursor"));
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
        // 覆盖撤封中的旧记录是安全的：封门只放 SEAL，撤封只认 SEAL，两者对同一组格子幂等
        store.record = new Record(level.dimension().location(), boss.getUUID(), plan.coreX(), plan.coreZ(),
                plan.quarterTurns(), Stage.SEALING, 0);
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
            startUnseal(store, r);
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
                if (bossGone(level, r)) {
                    startUnseal(store, r);
                } else if (step(level, r, true)) {
                    r.stage = Stage.ACTIVE; r.cursor = 0; store.setDirty();
                    ArenaSnapshotStore.persistNow(level);
                    LOGGER.info("[akaishi] 王座殿封门完成");
                }
            }
            case ACTIVE -> {
                if (bossGone(level, r)) {
                    startUnseal(store, r);
                } else if (level.getGameTime() % GUARD_INTERVAL_TICKS == 0) {
                    guard(level, r);
                }
            }
            case UNSEALING -> {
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

    private static void startUnseal(Store store, Record r) {
        r.stage = Stage.UNSEALING; r.cursor = 0; r.participants.clear(); store.setDirty();
    }

    private static boolean bossGone(ServerLevel level, Record r) {
        Entity boss = level.getEntity(r.bossId);
        return !(boss instanceof AgaitolosEntity queen && queen.isAlive() && !queen.isRemoved());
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
