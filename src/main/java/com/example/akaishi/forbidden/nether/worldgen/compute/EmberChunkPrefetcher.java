package com.example.akaishi.forbidden.nether.worldgen.compute;

import com.example.akaishi.forbidden.ember.EmberGate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Phase 2 predictive movement & ring prefetcher for the Ember dimension.
 *
 * <p>Runs lightweight velocity tracking every 4 server ticks for players inside {@link EmberGate#EMBER}.
 * Opportunistically submits ungenerated chunks ahead of player movement into {@link EmberBatchCoordinator}
 * under a strict per-tick budget so active chunk generation is never starved.
 */
public final class EmberChunkPrefetcher {
    private static final int TICK_INTERVAL = 4;
    private static final int MAX_PREFETCH_PER_POLL = 8;
    private static final double MOVE_THRESHOLD = 0.12D;

    private static final class PlayerMotion {
        int lastChunkX;
        int lastChunkZ;
        double emaVx;
        double emaVz;
        long lastSeenTick;

        PlayerMotion(int cx, int cz, long tick) {
            this.lastChunkX = cx;
            this.lastChunkZ = cz;
            this.lastSeenTick = tick;
        }
    }

    private static final Map<UUID, PlayerMotion> PLAYER_MOTION = new ConcurrentHashMap<>();
    private static long tickCounter = 0L;

    private EmberChunkPrefetcher() {
    }

    /** Called on {@code TickEvent.ServerTickEvent} (Phase.END). */
    public static void onServerTick(MinecraftServer server) {
        if (server == null) {
            return;
        }
        long tick = ++tickCounter;
        if ((tick & (TICK_INTERVAL - 1)) != 0L) {
            return;
        }
        if (!EmberComputeService.isFastPathActive() || !EmberBatchCoordinator.isPrefetchEnabled()) {
            return;
        }
        ServerLevel ember = server.getLevel(EmberGate.EMBER);
        if (ember == null || ember.players().isEmpty()) {
            return;
        }
        int budget = Math.min(MAX_PREFETCH_PER_POLL,
                C2MECompatBridge.recommendedPrefetchBudget() - EmberBatchCoordinator.speculativeInFlight());
        if (budget <= 0) {
            return;
        }

        int submitted = 0;
        for (ServerPlayer player : ember.players()) {
            if (submitted >= budget) {
                break;
            }
            ChunkPos cur = player.chunkPosition();
            PlayerMotion motion = PLAYER_MOTION.computeIfAbsent(
                    player.getUUID(), id -> new PlayerMotion(cur.x, cur.z, tick));
            double dx = cur.x - motion.lastChunkX;
            double dz = cur.z - motion.lastChunkZ;
            motion.emaVx = motion.emaVx * 0.65D + dx * 0.35D;
            motion.emaVz = motion.emaVz * 0.65D + dz * 0.35D;
            motion.lastChunkX = cur.x;
            motion.lastChunkZ = cur.z;
            motion.lastSeenTick = tick;

            double speed = Math.hypot(motion.emaVx, motion.emaVz);
            if (speed >= MOVE_THRESHOLD) {
                submitted += prefetchDirectionalCone(ember, cur.x, cur.z,
                        motion.emaVx / speed, motion.emaVz / speed, budget - submitted);
            } else {
                submitted += prefetchNearRing(ember, cur.x, cur.z, budget - submitted);
            }
        }

        // Prune disconnected/left players periodically.
        if ((tick & 255L) == 0L && !PLAYER_MOTION.isEmpty()) {
            PLAYER_MOTION.entrySet().removeIf(e -> tick - e.getValue().lastSeenTick > 400L);
        }
    }

    /** Predictively prefetches a forward cone 2..6 chunks ahead of player travel direction. */
    private static int prefetchDirectionalCone(ServerLevel ember, int baseX, int baseZ,
                                               double dirX, double dirZ, int budget) {
        int submitted = 0;
        double perpX = -dirZ;
        double perpZ = dirX;
        for (int ahead = 2; ahead <= 6 && submitted < budget; ahead++) {
            int maxLat = ahead <= 3 ? 2 : 3;
            for (int lat = 0; lat <= maxLat && submitted < budget; lat++) {
                if (trySubmit(ember, baseX + (int) Math.round(dirX * ahead + perpX * lat),
                        baseZ + (int) Math.round(dirZ * ahead + perpZ * lat))) {
                    submitted++;
                }
                if (lat > 0 && submitted < budget) {
                    if (trySubmit(ember, baseX + (int) Math.round(dirX * ahead - perpX * lat),
                            baseZ + (int) Math.round(dirZ * ahead - perpZ * lat))) {
                        submitted++;
                    }
                }
            }
        }
        return submitted;
    }

    /** Prefetches ungenerated perimeter chunks around a stationary or newly arrived player. */
    private static int prefetchNearRing(ServerLevel ember, int baseX, int baseZ, int budget) {
        int submitted = 0;
        for (int r = 2; r <= 4 && submitted < budget; r++) {
            for (int d = -r; d <= r && submitted < budget; d++) {
                if (trySubmit(ember, baseX + d, baseZ - r)) submitted++;
                if (submitted < budget && trySubmit(ember, baseX + d, baseZ + r)) submitted++;
                if (d > -r && d < r) {
                    if (submitted < budget && trySubmit(ember, baseX - r, baseZ + d)) submitted++;
                    if (submitted < budget && trySubmit(ember, baseX + r, baseZ + d)) submitted++;
                }
            }
        }
        return submitted;
    }

    private static boolean trySubmit(ServerLevel ember, int cx, int cz) {
        // Skip chunks already loaded/generated in chunk map.
        if (ember.getChunkSource().hasChunk(cx, cz)) {
            return false;
        }
        return EmberComputeService.tryPrefetchChunk(ember, cx, cz);
    }

    public static void clearAll() {
        PLAYER_MOTION.clear();
        tickCounter = 0L;
    }
}
