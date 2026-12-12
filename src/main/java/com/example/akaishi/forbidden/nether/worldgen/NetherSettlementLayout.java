package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.List;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.function.BiConsumer;

/** Fixed G14 building programs. A plan never changes the persisted G09 shaft program. */
public final class NetherSettlementLayout {
    public enum Kind { WEST_HOME, EAST_HOME, STORE, STALL, LOWER_CAMP, LOWER_CAMP_LEFT, HAMLET, FARM_VILLAGE, MARKET_TOWN;
        public static final List<Kind> V1_MODULES = List.of(WEST_HOME, EAST_HOME, STORE, STALL, LOWER_CAMP, LOWER_CAMP_LEFT);
    }

    public record Plan(T1PassageLayout.Plan passage, Kind kind, String biome, int version) {
        public Plan(T1PassageLayout.Plan passage, Kind kind) { this(passage, kind, "ashen_meadow"); }
        public Plan(T1PassageLayout.Plan passage, Kind kind, String biome) {
            this(passage, kind, biome, Kind.V1_MODULES.contains(kind) ? 1 : 3);
        }
        public boolean village() { return kind == Kind.HAMLET || kind == Kind.FARM_VILLAGE || kind == Kind.MARKET_TOWN; }
        public Plan {
            if (passage == null || kind == null) throw new IllegalArgumentException("Missing settlement plan");
            if (version < 1) throw new IllegalArgumentException("Invalid settlement version");
        }
        public int feet() { return lower() ? passage.lower() : passage.upper(); }
        public boolean upper() { return !lower(); }
        public boolean lower() { return kind == Kind.LOWER_CAMP || kind == Kind.LOWER_CAMP_LEFT; }
    }

    private final Map<BlockPos, BlockState> blocks;
    private final Set<BlockPos> walkingFeet;
    private final BoundingBox box;
    private record Placement(BlockPos pos, BlockState state) { }
    private final Map<Long, List<Placement>> byChunk;

    public NetherSettlementLayout(Plan plan) {
        this(plan, new T1PassageLayout(plan.passage()).blocks());
    }

    /** Survey-local reuse only; the supplied shaft is not retained or modified. */
    NetherSettlementLayout(Plan plan, Map<BlockPos, BlockState> shaft) {
        var builder = new Builder(plan);
        builder.build();
        // Separate pieces may meet the original porch, but must never rewrite its rails, stairs or air.
        builder.blocks.keySet().removeIf(shaft::containsKey);
        if (plan.village() && plan.version() >= 3) builder.finishVillageRoutes(shaft);
        blocks = Collections.unmodifiableMap(builder.blocks);
        walkingFeet = Collections.unmodifiableSet(builder.walkingFeet);
        box = BoundingBox.encapsulatingPositions(blocks.keySet()).orElseThrow();
        var p = plan.passage();
        if (box.minX() < p.x() - 44 || box.maxX() > p.x() + 44
                || box.minZ() < p.z() - 44 || box.maxZ() > p.z() + 44)
            throw new IllegalArgumentException("Settlement exceeds G14 reservation");
        var index = new HashMap<Long, List<Placement>>();
        blocks.forEach((pos, state) -> index.computeIfAbsent(new ChunkPos(pos).toLong(), k -> new ArrayList<>())
                .add(new Placement(pos, state)));
        index.replaceAll((key, values) -> List.copyOf(values));
        byChunk = Map.copyOf(index);
    }

    public Map<BlockPos, BlockState> blocks() { return blocks; }
    public Set<BlockPos> walkingFeet() { return walkingFeet; }
    public Set<BlockPos> route() { return walkingFeet; }
    public BoundingBox box() { return box; }

    /** Immutable chunk buckets preserve authored order and never query or retain a world. */
    public void visit(BoundingBox clip, ChunkPos chunk, BiConsumer<BlockPos, BlockState> write) {
        var local = byChunk.get(chunk.toLong());
        if (local == null || clip.maxY() < box.minY() || clip.minY() > box.maxY()) return;
        for (var placement : local) if (clip.isInside(placement.pos()))
            write.accept(placement.pos(), placement.state());
    }

    static final class Builder {
        private static final BlockState AIR = Blocks.CAVE_AIR.defaultBlockState();
        private static final BlockState STONE = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
        private static final BlockState ROOF = Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS.defaultBlockState();
        private final Plan plan;
        private final T1PassageLayout.Plan passage;
        private final int feet;
        private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        private final Set<BlockPos> walkingFeet = new LinkedHashSet<>();
        private final Map<BlockPos, Integer> villageSurfaces = new LinkedHashMap<>();

        Builder(Plan plan) { this.plan = plan; passage = plan.passage(); feet = plan.feet(); }

        BlockPos pos(int x, int y, int z) {
            return new BlockPos(passage.x() + x, feet + y, passage.z() + z * passage.exitSign());
        }

        void put(int x, int y, int z, BlockState state) {
            if (passage.exitSign() < 0) state = state.mirror(net.minecraft.world.level.block.Mirror.LEFT_RIGHT);
            blocks.put(pos(x, y, z), state);
        }

        void fill(int x1, int y1, int z1, int x2, int y2, int z2, BlockState state) {
            for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++)
                for (int z = z1; z <= z2; z++) put(x, y, z, state);
        }

        BlockState wood() { return NetherVegetation.DUSKROOT_PLANKS.get().defaultBlockState(); }
        BlockState log() { return NetherVegetation.STRIPPED_DUSKROOT_LOG.get().defaultBlockState(); }

        void foundation(int x1, int z1, int x2, int z2) {
            fill(x1, plan.village() ? -5 : -3, z1, x2, -2, z2, NetherTerrainBlocks.CINDERSTONE.get().defaultBlockState());
            fill(x1, -1, z1, x2, -1, z2, STONE);
            if (plan.village() && plan.version() >= 3)
                for (int columnX = x1; columnX <= x2; columnX++)
                    for (int columnZ = z1; columnZ <= z2; columnZ++)
                        villageSurfaces.put(pos(columnX, 0, columnZ), 0);
        }

        void villagePlatform(int x1, int z1, int x2, int z2, int height, BlockState surface) {
            foundation(x1, z1, x2, z2);
            fill(x1, -1, z1, x2, height - 1, z2, STONE);
            fill(x1, height - 1, z1, x2, height - 1, z2, surface);
            fill(x1, height, z1, x2, height + 2, z2, AIR);
            for (int columnX = x1; columnX <= x2; columnX++)
                for (int columnZ = z1; columnZ <= z2; columnZ++)
                    villageSurfaces.put(pos(columnX, 0, columnZ), height);
        }

        void villageStair(int x1, int x2, int height, int z, Direction ascent) {
            villagePlatform(x1, z, x2, z, height, STONE);
            for (int columnX = x1; columnX <= x2; columnX++) {
                put(columnX, height, z, ROOF.setValue(StairBlock.FACING, ascent));
                villageSurfaces.remove(pos(columnX, 0, z));
            }
        }

        void finishVillageRoutes(Map<BlockPos, BlockState> shaft) {
            walkingFeet.clear();
            villageSurfaces.forEach((column, height) -> {
                var destination = column.above(height);
                var support = blocks.getOrDefault(destination.below(), shaft.get(destination.below()));
                if (support == null || !support.canOcclude() || !support.getFluidState().isEmpty()) return;
                for (int clearance = 0; clearance <= 2; clearance++) {
                    var position = destination.above(clearance);
                    var state = blocks.getOrDefault(position, shaft.get(position));
                    if (state == null || !state.isAir()) return;
                }
                walkingFeet.add(destination);
            });
        }

        void path(int x1, int z1, int x2, int z2) {
            if (x1 != x2 && z1 != z2) throw new IllegalArgumentException("Diagonal settlement path");
            int dx = Integer.compare(x2, x1), dz = Integer.compare(z2, z1);
            int length = Math.abs(x2 - x1) + Math.abs(z2 - z1);
            for (int i = 0; i <= length; i++) {
                int x = x1 + i * dx, z = z1 + i * dz;
                for (int w = -1; w <= 1; w++) {
                    int xx = x + (dx == 0 ? w : 0), zz = z + (dx == 0 ? 0 : w);
                    foundation(xx, zz, xx, zz);
                    fill(xx, 0, zz, xx, 2, zz, AIR);
                    walkingFeet.add(pos(xx, 0, zz));
                }
            }
        }

        void upperRoad(int x, int doorZ) {
            path(0, -8, 0, -16);
            if (x != 0) path(0, -16, x, -16);
            path(x, -16, x, doorZ);
        }

        void house(int cx, int cz, boolean store) {
            foundation(cx - 4, cz - 4, cx + 4, cz + 4);
            fill(cx - 3, -1, cz - 3, cx + 3, -1, cz + 3, wood());
            fill(cx - 4, 0, cz - 4, cx + 4, 4, cz + 4, AIR);
            // One-block thick walls, an unbroken lower stone course and structural corner posts.
            for (int y = 0; y <= 3; y++) {
                var wall = y == 0 ? STONE : wood();
                fill(cx - 4, y, cz - 4, cx + 4, y, cz - 4, wall);
                fill(cx - 4, y, cz + 4, cx + 4, y, cz + 4, wall);
                fill(cx - 4, y, cz - 4, cx - 4, y, cz + 4, wall);
                fill(cx + 4, y, cz - 4, cx + 4, y, cz + 4, wall);
            }
            for (int dx : new int[]{-4, 4}) for (int dz : new int[]{-4, 4})
                fill(cx + dx, 0, cz + dz, cx + dx, 4, cz + dz, log());
            for (int dx : new int[]{-4, 4}) fill(cx + dx, 4, cz - 4, cx + dx, 4, cz + 4,
                    log().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
            // Complete glass openings on both side walls and the rear; none cuts a corner or door frame.
            var glass = Blocks.GRAY_STAINED_GLASS.defaultBlockState();
            for (int dx : new int[]{-4, 4}) fill(cx + dx, 1, cz - 1, cx + dx, 2, cz + 1, glass);
            fill(cx - 1, 1, cz - 4, cx + 1, 2, cz - 4, glass);
            for (int dx : new int[]{-2, 2}) fill(cx + dx, 1, cz + 4, cx + dx, 2, cz + 4, glass);
            // A three-wide open arch gives this first shelter no AI/door dependency.
            fill(cx - 1, 0, cz + 4, cx + 1, 2, cz + 4, AIR);
            fill(cx - 1, 3, cz + 4, cx + 1, 3, cz + 4,
                    log().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
            // Continuous gable roof, overhanging eaves and filled end triangles.
            for (int dx = -4; dx <= 4; dx++) {
                int rise = 4 - Math.abs(dx);
                fill(cx + dx, 4, cz - 4, cx + dx, 4 + rise, cz - 4, wood());
                fill(cx + dx, 4, cz + 4, cx + dx, 4 + rise, cz + 4, wood());
            }
            for (int dx = -5; dx <= 5; dx++) {
                int y = 4 + 5 - Math.abs(dx);
                var roof = dx == 0 ? STONE : ROOF.setValue(StairBlock.FACING, dx < 0 ? Direction.EAST : Direction.WEST);
                fill(cx + dx, y, cz - 5, cx + dx, y, cz + 5, roof);
            }
            put(cx, 3, cz, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
            // A hanging lamp has an actual beam above it; no suspended furniture blocks the route.
            fill(cx - 3, 4, cz, cx + 3, 4, cz,
                    log().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
            put(cx - 2, 0, cz - 2, Blocks.BARREL.defaultBlockState());
            put(cx + 2, 0, cz - 2, store ? Blocks.BARREL.defaultBlockState() : Blocks.CRAFTING_TABLE.defaultBlockState());
            put(cx + 2, 1, cz - 2, store ? Blocks.BARREL.defaultBlockState() : Blocks.BOOKSHELF.defaultBlockState());
            put(cx - 2, 0, cz + 1, Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS.defaultBlockState()
                    .setValue(StairBlock.FACING, Direction.WEST));
            if (store) {
                put(cx - 2, 1, cz - 2, Blocks.BARREL.defaultBlockState());
                put(cx + 2, 0, cz + 1, Blocks.CRAFTING_TABLE.defaultBlockState());
            }
            for (int z = cz - 1; z <= cz + 4; z++) for (int x = cx - 1; x <= cx + 1; x++)
                walkingFeet.add(pos(x, 0, z));
        }

        void stall() {
            int cx = 13, cz = -11;
            foundation(cx - 3, cz - 2, cx + 3, cz + 2);
            fill(cx - 3, 0, cz - 2, cx + 3, 4, cz + 2, AIR);
            for (int dx : new int[]{-3, 3}) for (int dz : new int[]{-2, 2})
                fill(cx + dx, 0, cz + dz, cx + dx, 3, cz + dz, log());
            fill(cx - 3, 4, cz - 2, cx + 3, 4, cz + 2, wood());
            for (int x = cx - 2; x <= cx + 2; x++) put(x, 0, cz + 1, Blocks.BARREL.defaultBlockState());
            put(cx, 3, cz, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
            path(cx, -16, cx, cz - 1);
            path(0, -16, cx, -16);
            path(0, -8, 0, -16);
        }

        void camp(boolean left) {
            int side = left ? -1 : 1;
            int cx = side * 6, cz = 8 + passage.extraConnection();
            // Compact open workpoint, using the existing cave ceiling rather than cutting room for a roof.
            foundation(cx - 2, cz - 2, cx + 2, cz + 2);
            fill(cx - 2, 0, cz - 2, cx + 2, 2, cz + 2, AIR);
            put(cx + side * 2, 0, cz - 2, Blocks.CRAFTING_TABLE.defaultBlockState());
            put(cx + side * 2, 0, cz + 2, Blocks.BARREL.defaultBlockState());
            put(cx + side * 2, 0, cz + 1, Blocks.BARREL.defaultBlockState());
            put(cx - side * 2, 0, cz - 2, log());
            put(cx - side * 2, 1, cz - 2, Blocks.LANTERN.defaultBlockState());
            put(cx - side * 2, 0, cz + 2, log());
            put(cx - side * 2, 1, cz + 2, Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState());
            // Furniture stays outside this three-wide approach and its turning space.
            path(0, cz, cx, cz);
        }

        void build() {
            switch (plan.kind()) {
                case HAMLET, FARM_VILLAGE, MARKET_TOWN -> {
                    if (plan.version() < 3) UpperVillageBuildings.buildLegacy(plan, this);
                    else UpperVillageBuildings.buildRefined(plan, this);
                }
                case WEST_HOME -> { house(-13, -26, false); upperRoad(-13, -22); }
                case EAST_HOME -> { house(13, -26, false); upperRoad(13, -22); }
                case STORE -> { house(0, -36, true); upperRoad(0, -32); }
                case STALL -> stall();
                case LOWER_CAMP -> camp(false);
                case LOWER_CAMP_LEFT -> camp(true);
            }
        }
    }
}
