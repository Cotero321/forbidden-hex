package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.worldgen.PalaceBlueprint;
import com.example.akaishi.forbidden.nether.worldgen.PalacePrototypeLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.Map;

/** 精修王庭蓝图资源的加载、关键点与四向旋转写入（纯数据，不生成世界）。 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class PalaceBlueprintGameTests {
    private PalaceBlueprintGameTests() { }

    @GameTest(template = "brewing_empty", timeoutTicks = 200)
    public static void blueprintLoadsWithRegisteredKeyPoints(GameTestHelper h) {
        var bp = PalaceBlueprint.get();
        h.assertTrue(bp.paletteSize() == 134, "Palette size " + bp.paletteSize());
        // 打包脚本自检时记录的三处脚下方块（局部 y23 / y31）
        h.assertTrue(bp.sourceState(256, 23, 192).is(Blocks.WAXED_EXPOSED_CUT_COPPER), "Boss start floor changed");
        h.assertTrue(bp.sourceState(256, 23, 288).is(Blocks.CHISELED_POLISHED_BLACKSTONE), "Door floor changed");
        h.assertTrue(bp.sourceState(256, 31, 88).is(Blocks.DEEPSLATE_TILES), "Throne floor changed");
        for (int[] p : new int[][]{{256, 24, 192}, {256, 25, 192}, {256, 24, 288}, {256, 40, 192}})
            h.assertTrue(bp.sourceState(p[0], p[1], p[2]).isAir(), "Expected headroom at " + java.util.Arrays.toString(p));
        h.assertTrue(bp.sourceState(10, 0, 10) != null && !bp.sourceState(10, 0, 10).isAir(), "Base layer missing");
        h.assertTrue(bp.sourceState(512, 0, 0) == null && bp.sourceState(0, 128, 0) == null, "Out of range not refused");
        h.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 400)
    public static void blueprintChunkWritesFollowWholePalaceRotation(GameTestHelper h) {
        var bp = PalaceBlueprint.get();
        int coreX = com.example.akaishi.forbidden.nether.worldgen.NetherLandmarkPlanner.SINGLE_PALACE_CORE_X,
                coreZ = com.example.akaishi.forbidden.nether.worldgen.NetherLandmarkPlanner.SINGLE_PALACE_CORE_Z, checked = 0;
        for (int turns = 0; turns < 4; turns++) {
            var rotation = PalaceBlueprint.rotation(turns);
            // 区块同时跨越分区边界和同一分区内的源区块柱，验证非区块对齐定位后的接缝。
            int u0 = 256, v0 = 272;
            var probe = new PalacePrototypeLayout.Plan(coreX, coreZ, turns, 0, 0);
            var corner = probe.world(u0, 0, v0);
            int cx = corner.getX() >> 4, cz = corner.getZ() >> 4;
            var clip = new BoundingBox(cx << 4, 0, cz << 4, (cx << 4) + 15, 255, (cz << 4) + 15);
            Map<BlockPos, BlockState> writes = new HashMap<>();
            for (int gridZ = 0; gridZ < 4; gridZ++) for (int gridX = 0; gridX < 4; gridX++) {
                var plan = new PalacePrototypeLayout.Plan(coreX, coreZ, turns, gridX, gridZ);
                bp.visit(plan, clip, (pos, state) -> {
                    h.assertTrue(clip.isInside(pos) && plan.box().isInside(pos)
                            && pos.getY() >= 128 && pos.getY() <= 255, "Write outside clip or owner");
                    h.assertTrue(writes.put(pos, state) == null, "Duplicate write");
                });
            }
            h.assertTrue(writes.size() == 16 * 16 * 128, "Wrong write count " + writes.size() + " turns=" + turns);
            for (int dv = 0; dv < 16; dv++) for (int du = 0; du < 16; du++) for (int ly = 0; ly < 128; ly += 7) {
                var pos = new BlockPos(clip.minX() + du, ly + 128, clip.minZ() + dv);
                int[] source = probe.source(pos.getX(), pos.getZ());
                var expected = bp.sourceState(source[0], ly, source[1]).rotate(rotation);
                h.assertTrue(expected.equals(writes.get(pos)), "Rotated state mismatch at " + pos + " turns=" + turns);
                checked++;
            }
            // 不重叠的分块范围不写入
            var other = new PalacePrototypeLayout.Plan(coreX, coreZ, turns, 0, 0);
            int[] count = {0};
            bp.visit(other, clip, (pos, state) -> count[0]++);
            h.assertTrue(count[0] == 0, "Foreign partition wrote into clip");
        }
        org.slf4j.LoggerFactory.getLogger(PalaceBlueprintGameTests.class).info("PALACE_BLUEPRINT_PASS rotations=4 samples={}", checked);
        h.succeed();
    }
}
