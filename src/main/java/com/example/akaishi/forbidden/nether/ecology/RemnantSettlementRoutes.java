package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pure, small road graphs for the exact authored upper settlement anchor signatures.
 * No world scan, loaded-chunk request, entity reference or persistent route state. */
public final class RemnantSettlementRoutes {
    private RemnantSettlementRoutes() { }

    /** Old saves need only their existing anchors. Modified/custom layouts keep their original navigation. */
    @Nullable public static Network authored(@Nullable BlockPos home, @Nullable BlockPos work,
                                             @Nullable BlockPos meeting, @Nullable BlockPos refuge,
                                             RemnantRoutine.Profession profession) {
        if (home == null || work == null || meeting == null || refuge == null) return null;
        int sign = Integer.compare(meeting.getZ(), home.getZ());
        if (sign == 0) return null;
        int hx = profession == RemnantRoutine.Profession.GROCER ? -13
                : profession == RemnantRoutine.Profession.HERDER ? 13 : 0;
        int hz = profession == RemnantRoutine.Profession.ARTISAN ? -35 : -25;
        int wx = profession == RemnantRoutine.Profession.GROCER ? 12
                : profession == RemnantRoutine.Profession.HERDER ? 14 : 1;
        int wz = profession == RemnantRoutine.Profession.ARTISAN ? -35 : -11;
        int mx = profession == RemnantRoutine.Profession.GROCER ? -1
                : profession == RemnantRoutine.Profession.HERDER ? 1 : 0;
        int mz = profession == RemnantRoutine.Profession.ARTISAN ? -15 : -16;
        var origin = home.offset(-hx, 0, -hz * sign);
        if (!work.equals(at(origin, sign, wx, wz)) || !meeting.equals(at(origin, sign, mx, mz))
                || !refuge.equals(at(origin, sign, hx, hz - 3))) return null;
        var graph = new LinkedHashMap<BlockPos, List<BlockPos>>();
        BlockPos entry = at(origin, sign, hx, hz + 3);
        BlockPos lane = at(origin, sign, hx, -16);
        BlockPos hub = at(origin, sign, 0, -16);
        connect(graph, refuge, home);
        connect(graph, home, entry);
        connect(graph, entry, lane);
        connect(graph, lane, hub);
        connect(graph, meeting, hub);
        if (profession == RemnantRoutine.Profession.ARTISAN) connect(graph, home, work);
        else {
            BlockPos stallRoad = at(origin, sign, 13, -16);
            BlockPos stallEntry = at(origin, sign, 13, -12);
            connect(graph, hub, stallRoad);
            connect(graph, stallRoad, stallEntry);
            connect(graph, stallEntry, work);
        }
        return new Network(graph);
    }

    private static BlockPos at(BlockPos origin, int sign, int x, int z) { return origin.offset(x, 0, z * sign); }

    private static void connect(Map<BlockPos, List<BlockPos>> graph, BlockPos a, BlockPos b) {
        graph.computeIfAbsent(a.immutable(), k -> new ArrayList<>());
        graph.computeIfAbsent(b.immutable(), k -> new ArrayList<>());
        if (!a.equals(b)) {
            if (!graph.get(a).contains(b)) graph.get(a).add(b.immutable());
            if (!graph.get(b).contains(a)) graph.get(b).add(a.immutable());
        }
    }

    public static final class Network {
        private final List<BlockPos> nodes;
        private final Map<BlockPos, List<BlockPos>> edges;

        private Network(Map<BlockPos, List<BlockPos>> graph) {
            nodes = List.copyOf(graph.keySet());
            var copy = new LinkedHashMap<BlockPos, List<BlockPos>>();
            graph.forEach((key, value) -> copy.put(key, List.copyOf(value)));
            edges = Map.copyOf(copy);
        }

        public boolean contains(BlockPos pos) { return edges.containsKey(pos); }
        public List<BlockPos> nodes() { return nodes; }

        /** A bounded set of possible links; the caller must verify an actual complete vanilla path. */
        public List<BlockPos> nearest(Vec3 position, int limit) {
            return nodes.stream().sorted(Comparator.comparingDouble(p -> p.distToCenterSqr(position)))
                    .limit(Math.max(0, Math.min(3, limit))).toList();
        }

        /** Deterministic weighted route. Geometry and runtime reachability remain separate. */
        public Cursor route(BlockPos from, BlockPos to) {
            if (!contains(from) || !contains(to)) throw new IllegalArgumentException("Unknown road node");
            var distance = new LinkedHashMap<BlockPos, Double>();
            var previous = new LinkedHashMap<BlockPos, BlockPos>();
            var pending = new ArrayList<>(nodes);
            distance.put(from, 0.0);
            while (!pending.isEmpty()) {
                BlockPos current = pending.stream().min(Comparator.comparingDouble(p -> distance.getOrDefault(p, Double.POSITIVE_INFINITY))).orElseThrow();
                pending.remove(current);
                if (current.equals(to)) break;
                double base = distance.getOrDefault(current, Double.POSITIVE_INFINITY);
                if (!Double.isFinite(base)) throw new IllegalStateException("Disconnected authored road");
                for (BlockPos neighbor : edges.get(current)) {
                    double candidate = base + Math.sqrt(current.distSqr(neighbor));
                    if (candidate < distance.getOrDefault(neighbor, Double.POSITIVE_INFINITY)) {
                        distance.put(neighbor, candidate);
                        previous.put(neighbor, current);
                    }
                }
            }
            var path = new ArrayList<BlockPos>();
            for (BlockPos p = to; p != null; p = previous.get(p)) path.add(0, p);
            if (!path.get(0).equals(from)) throw new IllegalStateException("Disconnected authored road");
            return new Cursor(path);
        }
    }

    /** Progress is latched for one trip. A failed segment never marks later nodes as reached. */
    public static final class Cursor {
        private final List<BlockPos> path;
        private int index;
        private Cursor(List<BlockPos> path) { this.path = List.copyOf(path); }
        public List<BlockPos> nodes() { return path; }
        public BlockPos next() { return path.get(index); }
        public boolean advance(Vec3 position) {
            int before = index;
            while (index + 1 < path.size() && next().distToCenterSqr(position) <= 1.0) index++;
            return before != index;
        }
    }
}
