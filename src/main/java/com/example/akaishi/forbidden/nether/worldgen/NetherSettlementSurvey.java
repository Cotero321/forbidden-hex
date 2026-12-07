package com.example.akaishi.forbidden.nether.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/** Bounded base-column survey: no level, chunk, entity or structure queries. */
public final class NetherSettlementSurvey {
    public static final int MAX_COLUMNS = 1024;

    private NetherSettlementSurvey() { }

    /**
     * Upper homes form a pair; the store, stall and lower camp are independently optional.
     * Caller must reserve the full +/-44 footprint against palace/baseline structures first.
     */
    public static List<NetherSettlementLayout.Plan> survey(T1PassageLayout.Plan passage,
                                                         BiFunction<Integer, Integer, NoiseColumn> source) {
        return survey(passage, source, true, true);
    }

    static List<NetherSettlementLayout.Plan> survey(T1PassageLayout.Plan passage,
                                                   BiFunction<Integer, Integer, NoiseColumn> source,
                                                   boolean includeUpper, boolean includeLowerCamp) {
        if (!includeUpper && !includeLowerCamp) return List.of();
        var memo = new Memo(source);
        var shaft = new T1PassageLayout(passage).blocks();
        List<NetherSettlementLayout.Plan> result = new ArrayList<>();
        var west = new NetherSettlementLayout.Plan(passage, NetherSettlementLayout.Kind.WEST_HOME);
        var east = new NetherSettlementLayout.Plan(passage, NetherSettlementLayout.Kind.EAST_HOME);
        try {
            if (accept(west, memo, shaft) && accept(east, memo, shaft)) {
                result.add(west); result.add(east);
                for (var kind : new NetherSettlementLayout.Kind[]{NetherSettlementLayout.Kind.STORE, NetherSettlementLayout.Kind.STALL}) {
                    var plan = new NetherSettlementLayout.Plan(passage, kind);
                    if (accept(plan, memo, shaft)) result.add(plan);
                }
            }
            if (includeLowerCamp) {
                for (var kind : new NetherSettlementLayout.Kind[]{NetherSettlementLayout.Kind.LOWER_CAMP,
                        NetherSettlementLayout.Kind.LOWER_CAMP_LEFT}) {
                    var camp = new NetherSettlementLayout.Plan(passage, kind);
                    if (accept(camp, memo, shaft)) { result.add(camp); break; }
                }
            }
        } catch (Budget exhausted) {
            // Already accepted independent pieces stay valid; no partially inspected piece is returned.
        }
        return includeUpper ? List.copyOf(result) : result.stream().filter(NetherSettlementLayout.Plan::lower).toList();
    }

    /** New starts choose the largest supported footprint up to the habitat's rolled size. */
    static List<NetherSettlementLayout.Plan> village(T1PassageLayout.Plan passage,
            BiFunction<Integer, Integer, NoiseColumn> source, String biome, boolean lower, long seed) {
        var memo = new Memo(source);
        var shaft = new T1PassageLayout(passage).blocks();
        var result = new ArrayList<NetherSettlementLayout.Plan>();
        try {
            if (lower) {
                for (var kind : List.of(NetherSettlementLayout.Kind.LOWER_CAMP, NetherSettlementLayout.Kind.LOWER_CAMP_LEFT)) {
                    var camp = new NetherSettlementLayout.Plan(passage,kind);
                    if (accept(camp,memo,shaft)) { result.add(camp); break; }
                }
            }
            int roll = Math.floorMod(net.minecraft.util.Mth.getSeed(passage.x(), 0, passage.z()) ^ seed, 12);
            boolean upland = biome.equals("obsidian_tables") || biome.equals("cinder_hills");
            for (var kind : List.of(NetherSettlementLayout.Kind.MARKET_TOWN, NetherSettlementLayout.Kind.FARM_VILLAGE,
                    NetherSettlementLayout.Kind.HAMLET)) {
                if (kind == NetherSettlementLayout.Kind.MARKET_TOWN && (upland || roll > 1)) continue;
                if (kind == NetherSettlementLayout.Kind.FARM_VILLAGE && (upland ? roll > 1 : roll > 8)) continue;
                var plan = new NetherSettlementLayout.Plan(passage,kind,biome);
                var layout = new NetherSettlementLayout(plan,shaft);
                // Survey the occupied four-block cells, sharing base columns between successively smaller layouts.
                var samples = new java.util.HashSet<Long>();
                for (var pos : layout.blocks().keySet()) {
                    if (pos.getY() == plan.feet()-1) samples.add(key(pos.getX() >> 2, pos.getZ() >> 2));
                }
                boolean supported = true;
                for (long cell : samples) {
                    int x = ((int)(cell >> 32) << 2) + 2;
                    int z = ((int)cell << 2) + 2;
                    var column = memo.at(x,z);
                    if (!solid(column.getBlock(plan.feet()-5)) || !column.getBlock(plan.feet()+2).isAir()) {
                        supported = false; break;
                    }
                    for (int y=plan.feet()-4;y<=plan.feet()+1;y++)
                        if (!column.getBlock(y).getFluidState().isEmpty()) { supported=false; break; }
                    if (!supported) break;
                }
                if (supported) { result.add(plan); break; }
            }
        } catch (Budget exhausted) {
            // Keep only complete site surveys.
        }
        return List.copyOf(result);
    }

    private static boolean accept(NetherSettlementLayout.Plan plan, Memo memo, Map<BlockPos, BlockState> shaft) {
        var layout = new NetherSettlementLayout(plan, shaft);
        int feet = plan.feet();
        // Every programmed column, not just four corners, must have a stable shallow foundation.
        var footprint = new java.util.HashSet<Long>();
        for (var pos : layout.blocks().keySet()) footprint.add(key(pos.getX(), pos.getZ()));
        for (long key : footprint) {
            int x = (int) (key >> 32), z = (int) key;
            var column = memo.at(x, z);
            if (!solid(column.getBlock(feet - 3))) return false;
            if (plan.upper()) {
                // At most two blocks cut or filled; no deep platform above a cliff and no terrain roof.
                for (int y = feet + 2; y < 256; y++) if (!column.getBlock(y).isAir()) return false;
            } else {
                // Camp is placed into an existing chamber: never excavate it from the surrounding rock.
                if (!solid(column.getBlock(feet - 1))) return false;
                // This roofless workpoint occupies only the same three-block height as its approach.
                // The complete footprint must already be open; rock above it is left untouched.
                for (int y = feet; y <= feet + 2; y++) {
                    var existing = effective(shaft, column, x, y, z);
                    if (!existing.isAir()) return false;
                }
            }
        }
        // Lava adjacent to any part of the roof, floor, furniture, clearance or foundation rejects the piece.
        for (var pos : layout.blocks().keySet()) {
            if (!dry(memo, pos)) return false;
            for (var direction : Direction.values()) if (!dry(memo, pos.relative(direction))) return false;
        }
        // Route checks use the final programs, so intersection with the untouched G09 porch is explicit.
        for (var pos : layout.route()) {
            var support = finalState(layout.blocks(), shaft, memo, pos.below());
            if (!solid(support)) return false;
            for (int y = 0; y <= 2; y++)
                if (!finalState(layout.blocks(), shaft, memo, pos.above(y)).isAir()) return false;
        }
        return true;
    }

    private static BlockState finalState(Map<BlockPos, BlockState> layout, Map<BlockPos, BlockState> shaft,
                                         Memo memo, BlockPos pos) {
        var state = layout.get(pos);
        return state != null ? state : effective(shaft, memo.at(pos.getX(), pos.getZ()), pos.getX(), pos.getY(), pos.getZ());
    }

    private static BlockState effective(Map<BlockPos, BlockState> shaft, NoiseColumn column, int x, int y, int z) {
        return shaft.getOrDefault(new BlockPos(x, y, z), column.getBlock(y));
    }

    private static boolean solid(BlockState state) {
        return !state.isAir() && state.getFluidState().isEmpty() && state.canOcclude()
                && !(state.getBlock() instanceof FallingBlock);
    }

    private static boolean dry(Memo memo, BlockPos pos) {
        return memo.at(pos.getX(), pos.getZ()).getBlock(pos.getY()).getFluidState().isEmpty();
    }

    private static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }

    private static final class Memo {
        private final BiFunction<Integer, Integer, NoiseColumn> source;
        private final Map<Long, NoiseColumn> columns = new HashMap<>();
        Memo(BiFunction<Integer, Integer, NoiseColumn> source) { this.source = java.util.Objects.requireNonNull(source); }
        NoiseColumn at(int x, int z) {
            long key = key(x, z);
            var known = columns.get(key);
            if (known != null) return known;
            if (columns.size() >= MAX_COLUMNS) throw new Budget();
            var column = java.util.Objects.requireNonNull(source.apply(x, z), "Missing settlement noise column");
            columns.put(key, column);
            return column;
        }
    }

    private static final class Budget extends RuntimeException { }
}
