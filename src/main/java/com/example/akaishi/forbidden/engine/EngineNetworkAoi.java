package com.example.akaishi.forbidden.engine;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 多人服 S2C 广播空间 AOI 裁剪与单玩家频控保护器（纯公共代码，零客户端引用）。
 *
 * <p>面向大型多人服与高频法术/音效/动作事件广播：</p>
 * <ul>
 *   <li>提供精确点距与线段距（{@link #isWithinSegmentRange}）AOI 判定，确保长射线/投射物中段掠过观察者时不被误裁；</li>
 *   <li>提供单玩家单频道每 tick 有界频控窗口（{@link RateLimiter}），防止多人密集团战洪峰冲垮单连接带宽；</li>
 *   <li>自动汇总 AOI 投递、距离裁剪与频控节流计数，供 {@code /fh_engine net} 与 {@link PerformanceRedlines} 审计。</li>
 * </ul>
 */
public final class EngineNetworkAoi {
    public static final int DEFAULT_MAX_PER_PLAYER_PER_TICK = 16;
    private static final int MAX_TRACKED_KEYS = 2048;

    private EngineNetworkAoi() {
    }

    /** 纯几何点距 AOI 判定（安全过滤 NaN/无穷大与非正半径）。 */
    public static boolean isWithinRange(Vec3 viewerPos, Vec3 sourcePos, double maxRadius) {
        if (viewerPos == null || sourcePos == null || !Double.isFinite(maxRadius) || maxRadius <= 0.0) {
            return false;
        }
        double dx = viewerPos.x - sourcePos.x;
        double dy = viewerPos.y - sourcePos.y;
        double dz = viewerPos.z - sourcePos.z;
        double distSq = dx * dx + dy * dy + dz * dz;
        return Double.isFinite(distSq) && distSq <= maxRadius * maxRadius;
    }

    /** 点到 3D 线段 [a, b] 的最短距离 AOI 判定（适用于长光束、链式法术与投射物轨迹）。 */
    public static boolean isWithinSegmentRange(Vec3 viewerPos, Vec3 a, Vec3 b, double maxRadius) {
        if (viewerPos == null || a == null || b == null || !Double.isFinite(maxRadius) || maxRadius <= 0.0) {
            return false;
        }
        double sx = b.x - a.x;
        double sy = b.y - a.y;
        double sz = b.z - a.z;
        double lenSq = sx * sx + sy * sy + sz * sz;
        double t = 0.0;
        if (lenSq > 1.0e-9) {
            t = ((viewerPos.x - a.x) * sx + (viewerPos.y - a.y) * sy + (viewerPos.z - a.z) * sz) / lenSq;
            t = Math.max(0.0, Math.min(1.0, t));
        }
        double cx = a.x + sx * t;
        double cy = a.y + sy * t;
        double cz = a.z + sz * t;
        double dx = viewerPos.x - cx;
        double dy = viewerPos.y - cy;
        double dz = viewerPos.z - cz;
        double distSq = dx * dx + dy * dy + dz * dz;
        return Double.isFinite(distSq) && distSq <= maxRadius * maxRadius;
    }

    /** 按点距收集同维度已连接且处于 AOI 半径内的接收玩家列表，并把被裁剪人数写入 {@code outCulled[0]}。 */
    public static List<ServerPlayer> collectNear(ServerLevel level, Vec3 origin, double maxRadius, int[] outCulled) {
        if (level == null || origin == null || maxRadius <= 0.0) {
            return List.of();
        }
        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) {
            return List.of();
        }
        List<ServerPlayer> matched = null;
        int culled = 0;
        for (ServerPlayer player : players) {
            if (!isConnected(player)) continue;
            if (isWithinRange(player.position(), origin, maxRadius)) {
                if (matched == null) matched = new ArrayList<>(Math.min(8, players.size()));
                matched.add(player);
            } else {
                culled++;
            }
        }
        if (outCulled != null && outCulled.length > 0) {
            outCulled[0] = culled;
        }
        return matched == null ? List.of() : matched;
    }

    /** 按线段距收集同维度已连接且处于 AOI 半径内的接收玩家列表，并把被裁剪人数写入 {@code outCulled[0]}。 */
    public static List<ServerPlayer> collectNearSegment(ServerLevel level, Vec3 a, Vec3 b, double maxRadius, int[] outCulled) {
        if (level == null || a == null || b == null || maxRadius <= 0.0) {
            return List.of();
        }
        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) {
            return List.of();
        }
        List<ServerPlayer> matched = null;
        int culled = 0;
        for (ServerPlayer player : players) {
            if (!isConnected(player)) continue;
            if (isWithinSegmentRange(player.position(), a, b, maxRadius)) {
                if (matched == null) matched = new ArrayList<>(Math.min(8, players.size()));
                matched.add(player);
            } else {
                culled++;
            }
        }
        if (outCulled != null && outCulled.length > 0) {
            outCulled[0] = culled;
        }
        return matched == null ? List.of() : matched;
    }

    public static boolean isConnected(ServerPlayer player) {
        return player != null && player.connection != null
                && player.connection.connection != null
                && player.connection.connection.isConnected();
    }

    /**
     * 纯 Java、零 Minecraft 依赖的单玩家单频道每 tick 频控限流器。
     * 供 {@link EngineNetwork#sendToNearThrottled} 与离线门禁自检共享。
     */
    public static final class RateLimiter {
        private record Key(UUID playerId, ResourceLocation channel) { }

        private static final class Bucket {
            long tick = Long.MIN_VALUE;
            int count;
        }

        private final Map<Key, Bucket> buckets = new HashMap<>();

        public synchronized boolean tryAcquire(UUID playerId, ResourceLocation channel, long gameTime, int maxPerTick) {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(channel, "channel");
            int cap = Math.max(1, maxPerTick);
            if (buckets.size() >= MAX_TRACKED_KEYS) {
                buckets.entrySet().removeIf(e -> gameTime - e.getValue().tick > 40L);
                if (buckets.size() >= MAX_TRACKED_KEYS) {
                    buckets.clear();
                }
            }
            Bucket bucket = buckets.computeIfAbsent(new Key(playerId, channel), ignored -> new Bucket());
            if (bucket.tick != gameTime) {
                bucket.tick = gameTime;
                bucket.count = 1;
                return true;
            }
            if (bucket.count >= cap) {
                return false;
            }
            bucket.count++;
            return true;
        }

        public synchronized void clear() {
            buckets.clear();
        }
    }

    private static final RateLimiter SHARED_LIMITER = new RateLimiter();

    public static boolean allowPlayerPacket(UUID playerId, ResourceLocation channel, long gameTime, int maxPerTick) {
        return SHARED_LIMITER.tryAcquire(playerId, channel, gameTime, maxPerTick);
    }

    public static void clearServerState() {
        SHARED_LIMITER.clear();
    }
}
