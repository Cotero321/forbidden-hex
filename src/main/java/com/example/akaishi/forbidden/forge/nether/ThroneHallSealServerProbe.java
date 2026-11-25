package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.example.akaishi.forbidden.boss.agaitolos.arena.ThroneHall;
import com.example.akaishi.forbidden.boss.agaitolos.arena.ThroneHallArena;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.worldgen.*;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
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
 * 显式隔离夹具：在 G14 宫城存档副本里生成女王，验证王座殿封门 → 交战 → 撤封往返。
 * <p>只读断言 + 真实玩法入口（女王首 tick 的 beginFirstSummon → ThroneHallArena.begin；discard → end）。
 * 逐格核对 6983 个封门格：封门期只有「原状与蓝图都不挡路」的格子变为 SEAL，其余不变；撤封后全部回到原状；
 * 最后按 NetherPalaceServerProbe 的同一算法重扫全宫城（每 tick 一个分块，避免单 tick 过长），摘要须等于 palace-first.json。
 * 仅当 -Dforbidden_hex.throneSealProbe=true 且存档位于 build/nether-g14-seal-run/saves/nether_g14 时启用。
 */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID)
public final class ThroneHallSealServerProbe {
    private static final Logger LOG = LoggerFactory.getLogger(ThroneHallSealServerProbe.class);
    private static final int HOLD_TICKS = 40, SEAL_TIMEOUT = 1200, UNSEAL_TIMEOUT = 1200;

    private enum Stage { SEALING, HOLD, UNSEALING, HASH }

    private static boolean active;
    private static MinecraftServer server;
    private static ServerLevel level;
    private static Path out;
    private static Stage stage;
    private static int stageTicks, coreX, coreZ, turns, expectedSeals, sealTicks, unsealTicks, hashIndex;
    private static UUID queenId;
    private static BlockPos[] cells;
    private static BlockState[] before;
    private static boolean[] expectSeal;
    private static final Set<Long> forced = new LinkedHashSet<>();
    private static final List<String> stagesSeen = new ArrayList<>();
    private static List<NetherLandmarkPlanner.PalacePartition> partitions;
    private static MessageDigest digest;
    private static long hashStates;

    private ThroneHallSealServerProbe() { }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) throws Exception {
        if (!Boolean.getBoolean("forbidden_hex.throneSealProbe")) return;
        server = event.getServer();
        var root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        check(root.endsWith(Path.of("build", "nether-g14-seal-run", "saves", "nether_g14")), "Unrelated seal fixture " + root);
        out = root.getParent().getParent();
        check(Files.exists(out.resolve("palace-first.json")), "Missing baseline palace-first.json");
        check(!Files.exists(out.resolve("seal-roundtrip.json")), "Seal probe already ran in this fixture");
        level = Objects.requireNonNull(server.getLevel(Level.NETHER));
        check(level.getSeed() == 20261112L, "Wrong seed");
        check(level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator, "Wrong generator");
        var gen = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        check(gen.stable(NetherWorldgen.G14_SETTINGS), "Wrong g14 profile");
        var palace = NetherPlanningContext.forG11(gen, level.getChunkSource().randomState()).palace(0, 0);
        partitions = palace.partitions();
        check(partitions.size() == 16, "No complete palace plan");
        coreX = (int) palace.core().minX(); coreZ = (int) palace.core().minZ(); turns = palace.quarterTurns();
        check(!ThroneHallArena.isEngaged(level), "Throne hall already engaged before probe");

        ThroneHall hall = ThroneHall.of(coreX, coreZ, turns);
        int n = ThroneHall.sealCellCount();
        cells = new BlockPos[n]; before = new BlockState[n]; expectSeal = new boolean[n];
        int[] c = new int[3];
        int[][] local = new int[n][];
        for (int i = 0; i < n; i++) {
            ThroneHall.sealCell(i, c);
            local[i] = c.clone();
            cells[i] = hall.toWorld(c[0], c[1], c[2]);
            forced.add(net.minecraft.world.level.ChunkPos.asLong(cells[i].getX() >> 4, cells[i].getZ() >> 4));
        }
        BlockPos start = hall.bossStart();
        forced.add(net.minecraft.world.level.ChunkPos.asLong(start.getX() >> 4, start.getZ() >> 4));
        // 强制加载：无玩家时女王与封门状态机仍需 tick
        for (long key : forced) level.setChunkForced(net.minecraft.world.level.ChunkPos.getX(key), net.minecraft.world.level.ChunkPos.getZ(key), true);

        var reader = PalaceBlueprint.get().reader(turns);
        for (int i = 0; i < n; i++) {
            before[i] = level.getBlockState(cells[i]);
            BlockState bp = reader.state(local[i][0], local[i][1], local[i][2]);
            check(before[i].equals(bp), "Precondition: world differs from blueprint at " + cells[i] + " world=" + before[i] + " blueprint=" + bp);
            check(!before[i].is(ThroneHallArena.SEAL.getBlock()), "Precondition: seal block already present at " + cells[i]);
            expectSeal[i] = ThroneHallArena.passable(before[i]) && ThroneHallArena.passable(bp);
            if (expectSeal[i]) expectedSeals++;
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
        LOG.info("THRONE_SEAL_PROBE start core=({}, {}) turns={} cells={} expectedSeals={} forcedChunks={} bossStart={}",
                coreX, coreZ, turns, n, expectedSeals, forced.size(), start);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (!active || event.phase != TickEvent.Phase.END) return;
        try {
            step();
        } catch (Throwable t) {
            active = false;
            LOG.error("THRONE_SEAL_PROBE_FAIL stage={} ticks={} stagesSeen={} : {}", stage, stageTicks, stagesSeen, t.toString(), t);
            try {
                var r = new JsonObject(); r.addProperty("status", "FAIL"); r.addProperty("stage", String.valueOf(stage));
                r.addProperty("stage_ticks", stageTicks); r.addProperty("error", t.toString()); r.addProperty("stages_seen", stagesSeen.toString());
                Files.writeString(out.resolve("seal-roundtrip-fail.json"), new GsonBuilder().setPrettyPrinting().create().toJson(r));
            } catch (Exception ignored) { }
            server.halt(false);
        }
    }

    private static String hallStage() {
        CompoundTag tag = ThroneHallArena.Store.get(level).save(new CompoundTag());
        return tag.contains("Hall", 10) ? tag.getCompound("Hall").getString("Stage") : "NONE";
    }

    private static void note(String s) {
        if (stagesSeen.isEmpty() || !stagesSeen.get(stagesSeen.size() - 1).equals(s)) stagesSeen.add(s);
    }

    private static boolean queenAlive() {
        return level.getEntity(queenId) instanceof AgaitolosEntity q && q.isAlive() && !q.isRemoved();
    }

    /** 封门态逐格：应封格为 SEAL，其余与原状完全一致。返回已封格数。 */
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

    private static void step() throws Exception {
        stageTicks++;
        String hs = hallStage();
        note(hs);
        switch (stage) {
            case SEALING -> {
                check(!hs.equals("UNSEALING"), "Unseal started before seal finished (queen gone?)");
                check(!(hs.equals("NONE") && stageTicks > 20), "Seal never started");
                check(stageTicks <= SEAL_TIMEOUT, "Seal timeout");
                if (hs.equals("ACTIVE")) {
                    check(queenAlive(), "Queen not alive at seal completion");
                    int sealed = verifySealed();
                    check(sealed == expectedSeals, "Sealed count " + sealed + " != " + expectedSeals);
                    sealTicks = stageTicks;
                    LOG.info("THRONE_SEAL_PROBE sealed={} ticks={}", sealed, sealTicks);
                    stage = Stage.HOLD; stageTicks = 0;
                }
            }
            case HOLD -> {
                check(hs.equals("ACTIVE") && queenAlive(), "Hall left ACTIVE during hold: " + hs);
                if (stageTicks >= HOLD_TICKS) {
                    verifySealed();
                    Objects.requireNonNull(level.getEntity(queenId)).discard();
                    LOG.info("THRONE_SEAL_PROBE queen discarded after hold={}", HOLD_TICKS);
                    stage = Stage.UNSEALING; stageTicks = 0;
                }
            }
            case UNSEALING -> {
                check(stageTicks <= UNSEAL_TIMEOUT, "Unseal timeout, hall stage " + hs);
                if (hs.equals("NONE")) {
                    check(!queenAlive(), "Queen still present after unseal");
                    for (int i = 0; i < cells.length; i++) {
                        BlockState actual = level.getBlockState(cells[i]);
                        check(actual.equals(before[i]), "Not restored at " + cells[i] + " before=" + before[i] + " actual=" + actual);
                    }
                    unsealTicks = stageTicks;
                    LOG.info("THRONE_SEAL_PROBE restored cells={} ticks={}", cells.length, unsealTicks);
                    digest = MessageDigest.getInstance("SHA-256"); hashIndex = 0; hashStates = 0;
                    stage = Stage.HASH; stageTicks = 0;
                }
            }
            case HASH -> {
                // 与 NetherPalaceServerProbe 相同的遍历顺序与摘要格式（本宫城全部为精修蓝图分块）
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

    private static void finish() throws Exception {
        active = false;
        String hash = HexFormat.of().formatHex(digest.digest());
        var base = JsonParser.parseString(Files.readString(out.resolve("palace-first.json"))).getAsJsonObject();
        String baseline = base.get("block_state_digest").getAsString();
        check(base.get("core_x").getAsInt() == coreX && base.get("core_z").getAsInt() == coreZ && base.get("quarter_turns").getAsInt() == turns, "Baseline palace plan differs");
        check(hash.equals(baseline), "Palace hash after round trip " + hash + " != baseline " + baseline);
        for (long key : forced) level.setChunkForced(net.minecraft.world.level.ChunkPos.getX(key), net.minecraft.world.level.ChunkPos.getZ(key), false);
        check(server.saveEverything(false, true, true), "Save incomplete");
        var r = new JsonObject();
        r.addProperty("status", "PASS"); r.addProperty("settings", "forbidden_hex:dual_layer_nether_g14_v1");
        r.addProperty("core_x", coreX); r.addProperty("core_z", coreZ); r.addProperty("quarter_turns", turns);
        r.addProperty("seal_cells", cells.length); r.addProperty("expected_seals", expectedSeals);
        r.addProperty("seal_ticks", sealTicks); r.addProperty("hold_ticks", HOLD_TICKS); r.addProperty("unseal_ticks", unsealTicks);
        r.addProperty("stages_seen", stagesSeen.toString()); r.addProperty("forced_chunks", forced.size());
        r.addProperty("palace_states", hashStates); r.addProperty("block_state_digest", hash); r.addProperty("baseline_digest", baseline);
        r.addProperty("saved", true);
        Files.writeString(out.resolve("seal-roundtrip.json"), new GsonBuilder().setPrettyPrinting().create().toJson(r));
        LOG.info("THRONE_SEAL_PROBE_PASS cells={} sealed={} sealTicks={} unsealTicks={} stages={} states={} hash={}",
                cells.length, expectedSeals, sealTicks, unsealTicks, stagesSeen, hashStates, hash);
        server.halt(false);
    }

    private static void check(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }
}
