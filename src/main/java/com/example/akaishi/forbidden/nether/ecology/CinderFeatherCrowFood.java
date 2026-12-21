package com.example.akaishi.forbidden.nether.ecology;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayDeque;
import java.util.WeakHashMap;

/** Server-thread interest points. A claimed point expires immediately and never changes actual drops. */
public final class CinderFeatherCrowFood {
    private static final int MAX_POINTS_PER_LEVEL = 64;
    private static final int LIFETIME_TICKS = 20 * 24;
    private static final WeakHashMap<ServerLevel, ArrayDeque<Point>> LEVELS = new WeakHashMap<>();

    public static void clearServerState() {
        LEVELS.clear();
    }

    private CinderFeatherCrowFood() { }

    public static void record(ServerLevel level, BlockPos pos) {
        if (!CinderFeatherCrowSpawns.inHabitat(level, pos)) return;
        var points = LEVELS.computeIfAbsent(level, key -> new ArrayDeque<>());
        expire(level, points);
        BlockPos site = pos.immutable();
        if (points.stream().anyMatch(point -> point.pos().equals(site))) return;
        if (points.size() == MAX_POINTS_PER_LEVEL) points.removeFirst();
        points.addLast(new Point(site, level.getGameTime() + LIFETIME_TICKS));
    }

    static BlockPos nearest(ServerLevel level, BlockPos origin) {
        var points = LEVELS.get(level);
        if (points == null) return null;
        expire(level, points);
        double bestDistance = 144;
        BlockPos nearest = null;
        for (Point point : points) {
            double distance = point.pos().distSqr(origin);
            if (distance < bestDistance && level.hasChunkAt(point.pos())) {
                bestDistance = distance;
                nearest = point.pos();
            }
        }
        return nearest;
    }

    static boolean take(ServerLevel level, BlockPos pos) {
        var points = LEVELS.get(level);
        if (points == null) return false;
        expire(level, points);
        return points.removeIf(point -> point.pos().equals(pos));
    }

    private static void expire(ServerLevel level, ArrayDeque<Point> points) {
        long now = level.getGameTime();
        while (!points.isEmpty() && points.getFirst().expiresAt() <= now) points.removeFirst();
    }

    private record Point(BlockPos pos, long expiresAt) { }
}
