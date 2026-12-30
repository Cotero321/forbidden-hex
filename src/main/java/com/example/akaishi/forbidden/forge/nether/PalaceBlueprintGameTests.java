package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.ember.EmberCourtBlocks;
import com.example.akaishi.forbidden.nether.worldgen.BlueprintMetadata;
import com.example.akaishi.forbidden.nether.worldgen.BlueprintTerrainSkirt;
import com.example.akaishi.forbidden.nether.worldgen.ChunkColumnBlueprint;
import com.example.akaishi.forbidden.nether.worldgen.NetherLandmarkPlanner;
import com.example.akaishi.forbidden.nether.worldgen.PalaceBlueprint;
import com.example.akaishi.forbidden.nether.worldgen.PalacePartitionPiece;
import com.example.akaishi.forbidden.nether.worldgen.PalacePartitionStructure;
import com.example.akaishi.forbidden.nether.worldgen.PalaceProtection;
import com.example.akaishi.forbidden.nether.worldgen.PalacePrototypeLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** FHPL v3 通用蓝图引擎、烬源王庭内嵌元数据、43 箱子分区战利品、四向旋转与外围自然护坡校验。 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class PalaceBlueprintGameTests {
    private PalaceBlueprintGameTests() { }

    @GameTest(template = "brewing_empty", timeoutTicks = 200)
    public static void blueprintLoadsWithRegisteredKeyPoints(GameTestHelper h) {
        var bp = PalaceBlueprint.get();
        h.assertTrue(bp.paletteSize() == 75, "Palette size " + bp.paletteSize());
        // 主殿开战点、入口与王座高台脚下方块（localY=19 / 27）
        h.assertTrue(bp.sourceState(128, 19, 100).is(EmberCourtBlocks.COURT_MARBLE.get()), "Boss start floor changed");
        h.assertTrue(bp.sourceState(128, 20, 100).is(EmberCourtBlocks.ROYAL_CRIMSON_CARPET.get()), "Boss start carpet changed");
        h.assertTrue(bp.sourceState(128, 19, 140).is(EmberCourtBlocks.COURT_MARBLE.get()), "Door floor changed");
        h.assertTrue(bp.sourceState(128, 27, 55).is(EmberCourtBlocks.COURT_MARBLE.get()), "Throne stand floor changed");
        h.assertTrue(bp.sourceState(128, 27, 54).is(EmberCourtBlocks.ROYAL_MOSAIC_FLOOR.get()), "Throne dais mosaic changed");
        for (int[] p : new int[][]{{128, 21, 100}, {128, 28, 100}, {128, 21, 140}, {128, 28, 55}, {128, 36, 55}})
            h.assertTrue(bp.sourceState(p[0], p[1], p[2]).isAir(), "Expected headroom at " + java.util.Arrays.toString(p));
        h.assertTrue(bp.sourceState(10, 0, 10) != null && !bp.sourceState(10, 0, 10).isAir(), "Base layer missing");
        h.assertTrue(bp.sourceState(256, 0, 0) == null && bp.sourceState(0, 104, 0) == null, "Out of range not refused");

        // 统计全蓝图 43 个宝箱，并确认全部 5 套分区战利品表均有命中
        int[] chests = {0};
        Set<String> lootTables = new HashSet<>();
        var fullClip = new BoundingBox(1920, PalacePrototypeLayout.ORIGIN_Y, 1920, 2175, PalacePrototypeLayout.MAX_Y, 2175);
        for (int gz = 0; gz < 2; gz++) for (int gx = 0; gx < 2; gx++) {
            var plan = new PalacePrototypeLayout.Plan(1920, 1920, 0, gx, gz);
            bp.visit(plan, fullClip, (pos, state, u, ly, v) -> {
                if (state.is(Blocks.CHEST)) {
                    chests[0]++;
                    lootTables.add(PalacePartitionPiece.chestLootTableFor(u, ly, v).toString());
                }
            });
        }
        h.assertTrue(chests[0] == 43, "Expected 43 chests in ember_court_v3, got " + chests[0]);
        h.assertTrue(lootTables.size() == 5, "Expected 5 distinct chest loot zones, got " + lootTables);

        // 校验 FHPL v3 内嵌元数据与外围自然护坡策略
        BlueprintMetadata meta = bp.metadata();
        h.assertTrue("forbidden_hex:ember_court".equals(meta.id().toString()) && meta.originY() == 96,
                "Unexpected FHPL v3 metadata header: " + meta.id());
        h.assertTrue(meta.anchors().size() == 5 && meta.regions().size() == 5 && meta.sealBoxes().size() == 5,
                "Expected 5 anchors, 5 regions, 5 seal boxes in FHPL v3 metadata");
        BlueprintMetadata.TerrainPolicy policy = meta.terrainPolicy();
        h.assertTrue(policy.hasSkirt() && policy.skirtWidth() == 14 && policy.foundationFloorLimit() == 16,
                "Unexpected terrain policy: " + policy);

        // 校验通用 ChunkColumnBlueprint FHPL v3 二进制编码与往返解析
        byte[] dummySha = new byte[32];
        dummySha[0] = 0x5A;
        byte[] col = new byte[16 * 16 * 16];
        col[1 * 256 + 2 * 16 + 3] = 1;
        var miniMeta = new BlueprintMetadata(
                new ResourceLocation("forbidden_hex", "mini_ruin_probe"), 64,
                Map.of("spawn", new BlueprintMetadata.Anchor(3, 1, 2)),
                Map.of("room", new BlueprintMetadata.Box3i(0, 15, 0, 15, 0, 15)),
                List.of(), new ResourceLocation("forbidden_hex", "chests/ember_tomb"),
                List.of(), new BlueprintMetadata.TerrainPolicy(12, 240, 8, 16, 3.0f, true));
        byte[] encoded = ChunkColumnBlueprint.encodeV3(dummySha, 16, 16, 16, miniMeta,
                List.of("minecraft:air", "minecraft:obsidian"), List.of(col));
        ChunkColumnBlueprint decoded = ChunkColumnBlueprint.loadBytes(encoded, "5a00");
        h.assertTrue(decoded.sizeX() == 16 && decoded.height() == 16 && decoded.sizeZ() == 16
                        && decoded.sourceState(3, 1, 2).is(Blocks.OBSIDIAN)
                        && decoded.metadata().requireAnchor("spawn").equals(new BlueprintMetadata.Anchor(3, 1, 2))
                        && decoded.metadata().terrainPolicy().skirtWidth() == 8,
                "FHPL v3 generic round-trip failed");

        // 校验外围自然护坡（Terrain Skirt）数学合同：核心内忽略、墙根无缝衔接、随距外缘自然降落且不击穿洞穴底限
        long seed = 424242L;
        h.assertTrue(BlueprintTerrainSkirt.sampleSkirtTopY(seed, 2048, 2048,
                PalaceProtection.CORE_MIN_X, PalaceProtection.CORE_MIN_Z,
                PalaceProtection.CORE_MAX_X, PalaceProtection.CORE_MAX_Z, 96, policy) == Integer.MIN_VALUE,
                "Skirt must not write inside palace core");
        int nearWallY = BlueprintTerrainSkirt.sampleSkirtTopY(seed, PalaceProtection.CORE_MIN_X - 1, 2048,
                PalaceProtection.CORE_MIN_X, PalaceProtection.CORE_MIN_Z,
                PalaceProtection.CORE_MAX_X, PalaceProtection.CORE_MAX_Z, 96, policy);
        int midSkirtY = BlueprintTerrainSkirt.sampleSkirtTopY(seed, PalaceProtection.CORE_MIN_X - 10, 2048,
                PalaceProtection.CORE_MIN_X, PalaceProtection.CORE_MIN_Z,
                PalaceProtection.CORE_MAX_X, PalaceProtection.CORE_MAX_Z, 96, policy);
        int farOutY = BlueprintTerrainSkirt.sampleSkirtTopY(seed, PalaceProtection.CORE_MIN_X - 24, 2048,
                PalaceProtection.CORE_MIN_X, PalaceProtection.CORE_MIN_Z,
                PalaceProtection.CORE_MAX_X, PalaceProtection.CORE_MAX_Z, 96, policy);
        h.assertTrue(nearWallY == 95, "Skirt adjacent to wall must flush-meet ORIGIN_Y - 1 (95), got " + nearWallY);
        h.assertTrue(midSkirtY < nearWallY && midSkirtY >= policy.foundationFloorLimit(),
                "Skirt must slope down organically above floorLimit, got " + midSkirtY);
        h.assertTrue(farOutY == Integer.MIN_VALUE, "Skirt must terminate outside width+noise envelope");

        int t = PalacePartitionStructure.quarterTurnsForSeed(123456789L);
        h.assertTrue(t >= 0 && t < 4 && t == PalacePartitionStructure.quarterTurnsForSeed(123456789L),
                "Seed rotation must be deterministic in [0, 3]");
        h.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 400)
    public static void blueprintChunkWritesFollowWholePalaceRotation(GameTestHelper h) {
        var bp = PalaceBlueprint.get();
        int coreX = NetherLandmarkPlanner.SINGLE_PALACE_CORE_X,
                coreZ = NetherLandmarkPlanner.SINGLE_PALACE_CORE_Z, checked = 0;
        for (int turns = 0; turns < 4; turns++) {
            var rotation = PalaceBlueprint.rotation(turns);
            // 区块同时跨分区边界检查，验证 2×2 分块接缝无重复写、无遗漏
            int u0 = 120, v0 = 120;
            var probe = new PalacePrototypeLayout.Plan(coreX, coreZ, turns, 0, 0);
            var corner = probe.world(u0, 0, v0);
            int cx = corner.getX() >> 4, cz = corner.getZ() >> 4;
            var clip = new BoundingBox(cx << 4, 0, cz << 4, (cx << 4) + 15, 255, (cz << 4) + 15);
            Map<BlockPos, BlockState> writes = new HashMap<>();
            for (int gridZ = 0; gridZ < 2; gridZ++) for (int gridX = 0; gridX < 2; gridX++) {
                var plan = new PalacePrototypeLayout.Plan(coreX, coreZ, turns, gridX, gridZ);
                bp.visit(plan, clip, (pos, state) -> {
                    h.assertTrue(clip.isInside(pos) && plan.box().isInside(pos)
                            && pos.getY() >= PalacePrototypeLayout.ORIGIN_Y
                            && pos.getY() <= PalacePrototypeLayout.MAX_Y, "Write outside clip or owner");
                    h.assertTrue(writes.put(pos, state) == null, "Duplicate write");
                });
            }
            h.assertTrue(writes.size() == 16 * 16 * PalaceBlueprint.HEIGHT,
                    "Wrong write count " + writes.size() + " turns=" + turns);
            for (int dv = 0; dv < 16; dv++) for (int du = 0; du < 16; du++) for (int ly = 0; ly < PalaceBlueprint.HEIGHT; ly += 7) {
                var pos = new BlockPos(clip.minX() + du, ly + PalacePrototypeLayout.ORIGIN_Y, clip.minZ() + dv);
                int[] source = probe.source(pos.getX(), pos.getZ());
                var expected = bp.sourceState(source[0], ly, source[1]).rotate(rotation);
                h.assertTrue(expected.equals(writes.get(pos)), "Rotated state mismatch at " + pos + " turns=" + turns);
                checked++;
            }
            // 不重叠的分块范围不写入（取对角区块验证）
            var farClip = new BoundingBox(coreX + 240, 0, coreZ + 240, coreX + 255, 255, coreZ + 255);
            var other = new PalacePrototypeLayout.Plan(coreX, coreZ, turns, 0, 0);
            int[] count = {0};
            bp.visit(other, farClip, (pos, state) -> count[0]++);
            h.assertTrue(count[0] == 0, "Foreign partition wrote into clip");
        }
        org.slf4j.LoggerFactory.getLogger(PalaceBlueprintGameTests.class).info("PALACE_BLUEPRINT_PASS rotations=4 samples={}", checked);
        h.succeed();
    }
}
