package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.example.akaishi.forbidden.boss.agaitolos.arena.ThroneHall;
import com.example.akaishi.forbidden.boss.agaitolos.arena.ThroneHallArena;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.worldgen.*;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;

/**
 * 显式隔离夹具：王座殿封门的「击杀」与「封门中途重启」两条生命周期路径（G14 宫城存档副本）。
 * <ul>
 *   <li>{@code kill}：封门完成 → 等复活/出场结束 → genericKill 走原版死亡链（die → NetherPrisonArena.end）
 *       → 撤封 → 逐格还原 → 全宫城摘要等于基线。另记录封门期每 tick 游标，解释封门耗时。</li>
 *   <li>{@code restart}：第一次启动在 SEALING 中途（游标 ≥1024 且未完）落盘并停服；第二次启动观察
 *       是续封（PASS）还是因女王实体尚未加载被判 bossGone 而撤封（DEFECT，记录撤封时女王是否仍存活）。
 *       两种结果都核对最终还原与摘要。</li>
 *   <li>{@code active_restart}：第一次启动封完后在 ACTIVE 停留 {@link #HOLD_TICKS} tick 再落盘停服；第二次启动要求女王加载前后
 *       大厅始终 ACTIVE、加载后再保持 {@link #HOLD_TICKS} tick 且封门完整（PASS），中途撤封记 DEFECT；随后击杀并核对还原与摘要。</li>
 * </ul>
 * 只读断言 + 真实玩法入口，不改玩法代码。仅当 -Dforbidden_hex.throneSealLifecycle=kill|restart 且存档位于对应夹具目录时启用。
 */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID)
public final class ThroneHallSealLifecycleProbe {
    private static final Logger LOG = LoggerFactory.getLogger(ThroneHallSealLifecycleProbe.class);
    private static final int SEAL_TIMEOUT = 1200, KILL_TIMEOUT = 600, UNSEAL_TIMEOUT = 1200, OBSERVE_TIMEOUT = 1200,
            TRACE_CAP = 80, RESTART_MIN_CURSOR = ThroneHallArena.CELLS_PER_TICK * 2,
            /** ACTIVE_RESTART：停服前、女王重新加载后各在 ACTIVE 停留的 tick 数（覆盖 4 轮边界巡检）。 */
            HOLD_TICKS = 40;

    private enum Mode { KILL, RESTART, ACTIVE_RESTART }
    private enum Stage { SEALING, HOLD, OBSERVE, KILLING, UNSEALING, HASH }

    /** ACTIVE_RESTART 第二阶段：女王重新加载时的观察 tick（-1 = 尚未加载）。 */
    private static int loadedAt = -1;

    private static boolean active, resumedRun;
    private static Mode mode;
    private static MinecraftServer server;
    private static ServerLevel level;
    private static Path out;
    private static String prefix;
    private static Stage stage;
    private static int stageTicks, serverTicks, coreX, coreZ, turns, expectedSeals, sealStartTick = -1, sealTicks,
            killAttempts, killTick = -1, unsealTicks;
    private static UUID queenId;
    private static BlockPos[] cells;
    private static BlockState[] before;
    private static boolean[] expectSeal;
    private static final Set<Long> forced = new LinkedHashSet<>();
    private static final List<String> stagesSeen = new ArrayList<>(), trace = new ArrayList<>();
    private static List<NetherLandmarkPlanner.PalacePartition> partitions;
    private static MessageDigest digest;
    private static int hashIndex;
    private static long hashStates;
    private static String outcome = "";
    private static Boolean queenAliveWhenUnsealDone;
    private static JsonObject phase1;

    private ThroneHallSealLifecycleProbe() { }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) throws Exception {
        String m = System.getProperty("forbidden_hex.throneSealLifecycle");
        if (m == null) return;
        mode = Mode.valueOf(m.toUpperCase(Locale.ROOT));
        server = event.getServer();
        String dir = switch (mode) {
            case KILL -> "nether-g14-seal-kill-run";
            case RESTART -> "nether-g14-seal-restart-run";
            case ACTIVE_RESTART -> "nether-g14-seal-active-restart-run";
        };
        prefix = switch (mode) {
            case KILL -> "seal-kill";
            case RESTART -> "seal-restart";
            case ACTIVE_RESTART -> "seal-active-restart";
        };
        var root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        check(root.endsWith(Path.of("build", dir, "saves", "nether_g14")), "Unrelated lifecycle fixture " + root);
        out = root.getParent().getParent();
        check(Files.exists(out.resolve("palace-first.json")), "Missing baseline palace-first.json");
        check(!Files.exists(out.resolve(prefix + ".json")) && !Files.exists(out.resolve(prefix + "-fail.json")),
                "Lifecycle probe already finished in this fixture");
        level = Objects.requireNonNull(server.getLevel(Level.NETHER));
        check(level.getSeed() == 20261112L, "Wrong seed");
        check(level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator, "Wrong generator");
        var gen = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        check(gen.stable(NetherWorldgen.G14_SETTINGS), "Wrong g14 profile");
        var palace = NetherPlanningContext.forG11(gen, level.getChunkSource().randomState()).palace(0, 0);
        partitions = palace.partitions();
        check(partitions.size() == 16, "No complete palace plan");
        coreX = (int) palace.core().minX(); coreZ = (int) palace.core().minZ(); turns = palace.quarterTurns();

        // 封门格与期望值全部由蓝图重建：首轮前置条件已断言「世界 == 蓝图」，故重启轮无需另存原状
        ThroneHall hall = ThroneHall.of(coreX, coreZ, turns);
        var reader = PalaceBlueprint.get().reader(turns);
        int n = ThroneHall.sealCellCount();
        cells = new BlockPos[n]; before = new BlockState[n]; expectSeal = new boolean[n];
        int[] c = new int[3];
        for (int i = 0; i < n; i++) {
            ThroneHall.sealCell(i, c);
            cells[i] = hall.toWorld(c[0], c[1], c[2]);
            before[i] = reader.state(c[0], c[1], c[2]);
            expectSeal[i] = ThroneHallArena.passable(before[i]);
            if (expectSeal[i]) expectedSeals++;
            forced.add(ChunkPos.asLong(cells[i].getX() >> 4, cells[i].getZ() >> 4));
        }
        BlockPos start = hall.bossStart();
        forced.add(ChunkPos.asLong(start.getX() >> 4, start.getZ() >> 4));

        Path p1 = out.resolve(prefix + "-phase1.json");
        resumedRun = mode != Mode.KILL && Files.exists(p1);
        if (resumedRun) {
            phase1 = JsonParser.parseString(Files.readString(p1)).getAsJsonObject();
            queenId = UUID.fromString(phase1.get("queen").getAsString());
            // 不重新强制加载：区块票据随存档恢复（ForcedChunksSavedData），观察的就是自然重载顺序
            check(ThroneHallArena.isEngaged(level), "Seal record lost across restart");
            if (mode == Mode.ACTIVE_RESTART) {
                // ServerStartedEvent 先于首个 tick：此时读到的就是落盘记录本身
                check(hallStage().equals("ACTIVE"), "Active-restart record not ACTIVE after restart: " + hallStage());
                check(hallTag().contains("BossChunk", 4 /* TAG_LONG */), "Saved record has no BossChunk");
            }
            trace.add("started stage=" + hallStage() + " cursor=" + hallCursor() + " queenLoaded=" + (level.getEntity(queenId) != null));
            stage = Stage.OBSERVE; stageTicks = 0; active = true;
            LOG.info("THRONE_SEAL_LIFECYCLE restart-resume start phase1Cursor={} {}", phase1.get("cursor"), trace.get(0));
            return;
        }

        check(!ThroneHallArena.isEngaged(level), "Throne hall already engaged before probe");
        for (long key : forced) level.setChunkForced(ChunkPos.getX(key), ChunkPos.getZ(key), true);
        for (int i = 0; i < n; i++) {
            BlockState w = level.getBlockState(cells[i]);
            check(w.equals(before[i]), "Precondition: world differs from blueprint at " + cells[i] + " world=" + w + " blueprint=" + before[i]);
        }
        var piece = PalaceProtection.pieceAt(level, start);
        check(piece.isPresent() && piece.get().layout() == PalacePartitionPiece.BLUEPRINT, "Boss start not in a blueprint palace piece " + start);
        check(hall.inHall(start), "Boss start not in throne nave " + start);
        var queen = AkaishiForbiddenEntities.AGAITOLOS.get().create(level);
        check(queen != null, "Queen create failed");
        queen.moveTo(start.getX() + .5, start.getY(), start.getZ() + .5, 0f, 0f);
        check(level.addFreshEntity(queen), "Queen spawn rejected");
        queenId = queen.getUUID();
        stage = Stage.SEALING; stageTicks = 0; active = true;
        LOG.info("THRONE_SEAL_LIFECYCLE mode={} start core=({}, {}) turns={} cells={} expectedSeals={} forcedChunks={} bossStart={}",
                mode, coreX, coreZ, turns, n, expectedSeals, forced.size(), start);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (!active || event.phase != TickEvent.Phase.END) return;
        try {
            serverTicks++;
            step();
        } catch (Throwable t) {
            active = false;
            LOG.error("THRONE_SEAL_LIFECYCLE_FAIL mode={} stage={} ticks={} stagesSeen={} trace={} : {}", mode, stage, stageTicks, stagesSeen, trace, t.toString(), t);
            try {
                var r = base("FAIL"); r.addProperty("stage", String.valueOf(stage)); r.addProperty("stage_ticks", stageTicks);
                r.addProperty("error", t.toString());
                Files.writeString(out.resolve(prefix + "-fail.json"), new GsonBuilder().setPrettyPrinting().create().toJson(r));
            } catch (Exception ignored) { }
            server.halt(false);
        }
    }

    private static CompoundTag hallTag() {
        CompoundTag tag = ThroneHallArena.Store.get(level).save(new CompoundTag());
        return tag.contains("Hall", 10) ? tag.getCompound("Hall") : null;
    }

    private static String hallStage() {
        var h = hallTag();
        return h == null ? "NONE" : h.getString("Stage");
    }

    private static int hallCursor() {
        var h = hallTag();
        return h == null ? -1 : h.getInt("Cursor");
    }

    private static void note(String s) {
        if (stagesSeen.isEmpty() || !stagesSeen.get(stagesSeen.size() - 1).equals(s)) stagesSeen.add(s);
    }

    private static void traceAdd(String s) {
        if (trace.size() < TRACE_CAP) trace.add(s);
    }

    private static boolean queenAlive() {
        return level.getEntity(queenId) instanceof AgaitolosEntity q && q.isAlive() && !q.isRemoved();
    }

    private static int verifySealed() {
        int sealed = 0;
        for (int i = 0; i < cells.length; i++) {
            BlockState actual = level.getBlockState(cells[i]);
            if (expectSeal[i]) {
                check(actual.is(ThroneHallArena.SEAL.getBlock()), "Expected seal at " + cells[i] + " actual=" + actual);
                sealed++;
            } else {
                check(actual.equals(before[i]), "Non-seal cell changed at " + cells[i] + " before=" + before[i] + " actual=" + actual);
            }
        }
        return sealed;
    }

    private static int countSeal() {
        int s = 0;
        for (BlockPos pos : cells) if (level.getBlockState(pos).is(ThroneHallArena.SEAL.getBlock())) s++;
        return s;
    }

    private static void step() throws Exception {
        stageTicks++;
        String hs = hallStage();
        int cur = hallCursor();
        note(hs);
        switch (stage) {
            case SEALING -> {
                if (hs.equals("SEALING")) {
                    if (sealStartTick < 0) sealStartTick = serverTicks;
                    traceAdd(serverTicks + ":SEALING:" + cur);
                }
                check(!hs.equals("UNSEALING"), "Unseal started before seal finished (queen gone?)");
                check(!(hs.equals("NONE") && stageTicks > 20), "Seal never started");
                check(stageTicks <= SEAL_TIMEOUT, "Seal timeout");
                if (mode == Mode.RESTART) {
                    check(!hs.equals("ACTIVE"), "Seal completed before the restart point was captured");
                    if (hs.equals("SEALING") && cur >= RESTART_MIN_CURSOR && cur < cells.length) {
                        var p = new JsonObject();
                        p.addProperty("queen", queenId.toString()); p.addProperty("cursor", cur);
                        p.addProperty("sealed_now", countSeal()); p.addProperty("server_ticks", serverTicks);
                        p.addProperty("queen_alive", queenAlive()); p.add("trace", arr(trace));
                        check(server.saveEverything(false, true, true), "Phase-1 save incomplete");
                        Files.writeString(out.resolve("seal-restart-phase1.json"), new GsonBuilder().setPrettyPrinting().create().toJson(p));
                        LOG.info("THRONE_SEAL_LIFECYCLE_RESTART_PHASE1 cursor={} sealedNow={} ticks={} trace={}", cur, p.get("sealed_now"), serverTicks, trace);
                        active = false;
                        server.halt(false);
                        return;
                    }
                }
                if (hs.equals("ACTIVE")) {
                    check(queenAlive(), "Queen not alive at seal completion");
                    int sealed = verifySealed();
                    check(sealed == expectedSeals, "Sealed count " + sealed + " != " + expectedSeals);
                    sealTicks = serverTicks - sealStartTick + 1;
                    LOG.info("THRONE_SEAL_LIFECYCLE sealed={} sealTicksFromSealingStart={} firstSealingAtServerTick={}", sealed, sealTicks, sealStartTick);
                    stage = mode == Mode.ACTIVE_RESTART ? Stage.HOLD : Stage.KILLING; stageTicks = 0;
                }
            }
            case HOLD -> {
                // ACTIVE_RESTART 第一阶段：先在 ACTIVE 停留几轮边界巡检，再落盘停服
                check(hs.equals("ACTIVE"), "Hall left ACTIVE during hold: " + hs);
                check(queenAlive(), "Queen not alive during hold");
                if (stageTicks >= HOLD_TICKS) {
                    int sealed = verifySealed();
                    check(sealed == expectedSeals, "Sealed count before active restart " + sealed + " != " + expectedSeals);
                    String bossChunk = String.valueOf(new ChunkPos(hallTag().getLong("BossChunk")));
                    var p = new JsonObject();
                    p.addProperty("queen", queenId.toString()); p.addProperty("stage", hs); p.addProperty("boss_chunk", bossChunk);
                    p.addProperty("sealed_now", sealed); p.addProperty("server_ticks", serverTicks);
                    p.addProperty("active_ticks", stageTicks); p.addProperty("queen_alive", true); p.add("trace", arr(trace));
                    check(server.saveEverything(false, true, true), "Phase-1 save incomplete");
                    Files.writeString(out.resolve(prefix + "-phase1.json"), new GsonBuilder().setPrettyPrinting().create().toJson(p));
                    LOG.info("THRONE_SEAL_LIFECYCLE_ACTIVE_RESTART_PHASE1 activeTicks={} sealed={} bossChunk={} ticks={}", stageTicks, sealed, bossChunk, serverTicks);
                    active = false;
                    server.halt(false);
                    return;
                }
            }
            case OBSERVE -> {
                boolean loaded = level.getEntity(queenId) != null;
                if (stageTicks <= 40) traceAdd(stageTicks + ":" + hs + ":" + cur + ":loaded=" + loaded + ":alive=" + queenAlive());
                check(stageTicks <= OBSERVE_TIMEOUT, "Observe timeout, hall stage " + hs);
                if (mode == Mode.ACTIVE_RESTART) {
                    observeActive(hs, loaded);
                } else if (hs.equals("ACTIVE")) {
                    outcome = "resumed_and_sealed";
                    check(queenAlive(), "Queen not alive when resumed seal completed");
                    int sealed = verifySealed();
                    check(sealed == expectedSeals, "Sealed count after resume " + sealed + " != " + expectedSeals);
                    LOG.info("THRONE_SEAL_LIFECYCLE restart resumed and sealed={} after {} ticks", sealed, stageTicks);
                    stage = Stage.KILLING; stageTicks = 0;
                } else if (hs.equals("UNSEALING") || hs.equals("NONE")) {
                    outcome = "unsealed_after_restart";
                    LOG.warn("THRONE_SEAL_LIFECYCLE restart went to {} after {} ticks, queenLoaded={} queenAlive={}", hs, stageTicks, loaded, queenAlive());
                    stage = Stage.UNSEALING; stageTicks = 0;
                }
            }
            case KILLING -> {
                check(stageTicks <= KILL_TIMEOUT, "Kill timeout after " + killAttempts + " attempts");
                if (level.getEntity(queenId) instanceof AgaitolosEntity q && q.isAlive()) {
                    check(hs.equals("ACTIVE"), "Hall left ACTIVE while queen alive: " + hs);
                    killAttempts++;
                    boolean applied = q.hurt(level.damageSources().genericKill(), q.getMaxHealth() * 4f);
                    if (applied && !q.isAlive()) {
                        killTick = stageTicks;
                        LOG.info("THRONE_SEAL_LIFECYCLE queen killed after {} ticks / {} attempts, dying={}", stageTicks, killAttempts, q.isDeadOrDying());
                    }
                } else {
                    check(killTick > 0, "Queen vanished without a kill");
                    stage = Stage.UNSEALING; stageTicks = 0;
                }
            }
            case UNSEALING -> {
                check(stageTicks <= UNSEAL_TIMEOUT, "Unseal timeout, hall stage " + hs);
                if (hs.equals("NONE")) {
                    for (int i = 0; i < cells.length; i++) {
                        BlockState actual = level.getBlockState(cells[i]);
                        check(actual.equals(before[i]), "Not restored at " + cells[i] + " before=" + before[i] + " actual=" + actual);
                    }
                    unsealTicks = stageTicks;
                    queenAliveWhenUnsealDone = queenAlive();
                    if (!outcome.equals("unsealed_after_restart")) check(!queenAliveWhenUnsealDone, "Queen alive after kill unseal");
                    LOG.info("THRONE_SEAL_LIFECYCLE restored cells={} unsealTicks={} queenAlive={}", cells.length, unsealTicks, queenAliveWhenUnsealDone);
                    if (queenAliveWhenUnsealDone) Objects.requireNonNull(level.getEntity(queenId)).discard(); // 清理：记录已空，end 为空操作
                    digest = MessageDigest.getInstance("SHA-256"); hashIndex = 0; hashStates = 0;
                    stage = Stage.HASH; stageTicks = 0;
                }
            }
            case HASH -> {
                var part = partitions.get(hashIndex);
                var p = new PalacePrototypeLayout.Plan(coreX, coreZ, turns, part.gridX(), part.gridZ());
                PalaceBlueprint.get().visit(p, p.box(), (pos, expected) -> {
                    var actual = level.getBlockState(pos);
                    check(actual.equals(expected), "Palace state differs at " + pos + " expected=" + expected + " actual=" + actual);
                    check(actual.getFluidState().isEmpty(), "Fluid in palace at " + pos);
                    digest.update((pos + ":" + actual + "\n").getBytes(StandardCharsets.UTF_8));
                    hashStates++;
                });
                hashIndex++;
                if (hashIndex == partitions.size()) finish();
            }
        }
    }

    /** ACTIVE_RESTART 第二阶段：女王加载前后大厅都必须保持 ACTIVE；加载后再观察 {@link #HOLD_TICKS} 并核对封门仍完整。 */
    private static void observeActive(String hs, boolean loaded) {
        if (hs.equals("UNSEALING") || hs.equals("NONE")) {
            outcome = "unsealed_after_restart";
            LOG.warn("THRONE_SEAL_LIFECYCLE active restart went to {} after {} ticks, queenLoaded={} queenAlive={}", hs, stageTicks, loaded, queenAlive());
            stage = Stage.UNSEALING; stageTicks = 0;
            return;
        }
        check(hs.equals("ACTIVE"), "Hall not ACTIVE after active restart: " + hs);
        if (!(loaded && queenAlive())) return;
        if (loadedAt < 0) {
            loadedAt = stageTicks;
            boolean ticking = level.isPositionEntityTicking(Objects.requireNonNull(level.getEntity(queenId)).blockPosition());
            traceAdd("loaded@" + stageTicks + ":entityTicking=" + ticking);
            LOG.info("THRONE_SEAL_LIFECYCLE active restart: queen loaded after {} ticks, hall still ACTIVE, entityTicking={}", stageTicks, ticking);
        }
        if (stageTicks - loadedAt >= HOLD_TICKS) {
            int sealed = verifySealed();
            check(sealed == expectedSeals, "Sealed count after active restart " + sealed + " != " + expectedSeals);
            outcome = "resumed_active";
            LOG.info("THRONE_SEAL_LIFECYCLE active restart held ACTIVE sealed={} for {} ticks after load", sealed, stageTicks - loadedAt);
            stage = Stage.KILLING; stageTicks = 0;
        }
    }

    private static JsonArray arr(List<String> list) {
        var a = new JsonArray();
        list.forEach(a::add);
        return a;
    }

    private static JsonObject base(String status) {
        var r = new JsonObject();
        r.addProperty("status", status); r.addProperty("mode", String.valueOf(mode)); r.addProperty("resumed_run", resumedRun);
        r.addProperty("outcome", outcome); r.addProperty("stages_seen", stagesSeen.toString()); r.add("trace", arr(trace));
        if (phase1 != null) r.add("phase1", phase1);
        return r;
    }

    private static void finish() throws Exception {
        active = false;
        String hash = HexFormat.of().formatHex(digest.digest());
        var baseJson = JsonParser.parseString(Files.readString(out.resolve("palace-first.json"))).getAsJsonObject();
        String baseline = baseJson.get("block_state_digest").getAsString();
        check(baseJson.get("core_x").getAsInt() == coreX && baseJson.get("core_z").getAsInt() == coreZ
                && baseJson.get("quarter_turns").getAsInt() == turns, "Baseline palace plan differs");
        check(hash.equals(baseline), "Palace hash " + hash + " != baseline " + baseline);
        for (long key : forced) level.setChunkForced(ChunkPos.getX(key), ChunkPos.getZ(key), false);
        check(server.saveEverything(false, true, true), "Save incomplete");
        String status = mode == Mode.KILL || outcome.equals("resumed_and_sealed") || outcome.equals("resumed_active") ? "PASS" : "DEFECT";
        var r = base(status);
        r.addProperty("core_x", coreX); r.addProperty("core_z", coreZ); r.addProperty("quarter_turns", turns);
        r.addProperty("seal_cells", cells.length); r.addProperty("expected_seals", expectedSeals);
        r.addProperty("seal_ticks_from_sealing_start", sealTicks); r.addProperty("first_sealing_server_tick", sealStartTick);
        r.addProperty("kill_attempts", killAttempts); r.addProperty("kill_tick", killTick); r.addProperty("unseal_ticks", unsealTicks);
        r.addProperty("queen_alive_when_unseal_done", String.valueOf(queenAliveWhenUnsealDone));
        r.addProperty("palace_states", hashStates); r.addProperty("block_state_digest", hash); r.addProperty("baseline_digest", baseline);
        r.addProperty("saved", true);
        Files.writeString(out.resolve(prefix + ".json"), new GsonBuilder().setPrettyPrinting().create().toJson(r));
        LOG.info("THRONE_SEAL_LIFECYCLE_{} mode={} outcome={} stages={} killAttempts={} unsealTicks={} states={} hash={}",
                status, mode, outcome, stagesSeen, killAttempts, unsealTicks, hashStates, hash);
        server.halt(false);
    }

    private static void check(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }
}
