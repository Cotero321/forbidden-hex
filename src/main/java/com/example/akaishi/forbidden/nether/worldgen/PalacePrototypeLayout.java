package com.example.akaishi.forbidden.nether.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import java.util.function.BiConsumer;

/**
 * Partition coordinate contract for the 256x104x256 Ember Court (2x2 partitions of 128x128).
 * World Y spans [ORIGIN_Y, MAX_Y] = [96, 199].
 */
public final class PalacePrototypeLayout {
    public static final int VERSION = 2;
    public static final int ORIGIN_Y = 96;
    public static final int MAX_Y = ORIGIN_Y + PalaceBlueprint.HEIGHT - 1;
    public static final int FEET_Y = ORIGIN_Y + 20;
    public static final int PARTITIONS_PER_SIDE = PalaceBlueprint.SIZE / NetherLandmarkPlanner.PARTITION_SIZE;

    /** Block-exact core corner and shared whole-palace quarter-turn rotation for one 128x128 partition. */
    public record Plan(int coreX, int coreZ, int quarterTurns, int gridX, int gridZ) {
        public Plan {
            if (quarterTurns < 0 || quarterTurns > 3
                    || gridX < 0 || gridX >= PARTITIONS_PER_SIDE
                    || gridZ < 0 || gridZ >= PARTITIONS_PER_SIDE
                    || coreX < -NetherLandmarkPlanner.WORLD_LIMIT + 128
                    || coreZ < -NetherLandmarkPlanner.WORLD_LIMIT + 128
                    || (long) coreX + PalaceBlueprint.SIZE + 128 > NetherLandmarkPlanner.WORLD_LIMIT
                    || (long) coreZ + PalaceBlueprint.SIZE + 128 > NetherLandmarkPlanner.WORLD_LIMIT) {
                throw new IllegalArgumentException("Ember Court partition bounds");
            }
        }

        public int minX() {
            return coreX + NetherLandmarkPlanner.PARTITION_SIZE * gridX;
        }

        public int minZ() {
            return coreZ + NetherLandmarkPlanner.PARTITION_SIZE * gridZ;
        }

        public BoundingBox box() {
            return new BoundingBox(minX(), ORIGIN_Y, minZ(), minX() + 127, MAX_Y, minZ() + 127);
        }

        public BlockPos world(int u, int y, int v) {
            int max = PalaceBlueprint.SIZE - 1;
            int x = u, z = v;
            for (int i = 0; i < quarterTurns; i++) {
                int old = x;
                x = max - z;
                z = old;
            }
            return new BlockPos(coreX + x, y, coreZ + z);
        }

        /** Canonical source coordinates, inverse of the shared whole-palace rotation. */
        public int[] source(int x, int z) {
            int max = PalaceBlueprint.SIZE - 1;
            int u = x - coreX, v = z - coreZ;
            for (int i = 0; i < quarterTurns; i++) {
                int old = u;
                u = v;
                v = max - old;
            }
            return new int[]{u, v};
        }
    }

    private PalacePrototypeLayout() {
    }
}
