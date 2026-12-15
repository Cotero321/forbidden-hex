package com.example.akaishi.forbidden.forge.client.cinematic;

import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A local door-light cue. It never starts a camera session or changes player input. */
public final class AgaitolosPrelude {
    private static ClientLevel level;
    private static Vec3 entry;
    private static Vec3 along;
    private static int ticks;
    private static int retreat;

    private AgaitolosPrelude() {}

    public static void begin(BlockPos door, BlockPos approach) {
        var client = Minecraft.getInstance();
        Vec3 outward = Vec3.atBottomCenterOf(approach).subtract(Vec3.atBottomCenterOf(door));
        if (client.level == null || client.level.dimension() != Level.NETHER || client.player == null
                || !ForbiddenVisualConfig.CINEMATICS_ENABLED.get() || CinematicClient.frame(0).isPresent()
                || outward.lengthSqr() < 1) return;
        level = client.level;
        entry = Vec3.atBottomCenterOf(door);
        along = outward.normalize();
        ticks = 0;
        retreat = 0;
    }

    static void tick() {
        if (entry == null) return;
        var client = Minecraft.getInstance();
        if (client.level != level || client.player == null || !client.player.isAlive()
                || !ForbiddenVisualConfig.CINEMATICS_ENABLED.get() || CinematicClient.frame(0).isPresent()) {
            clear();
            return;
        }
        if (client.isPaused()) return;
        Vec3 local = client.player.position().subtract(entry);
        double forward = local.dot(along);
        double lateral = local.dot(new Vec3(along.z, 0, -along.x));
        if (retreat > 0 || forward < 3 || forward >= 24 || Math.abs(lateral) >= 12 || Math.abs(local.y) >= 8) {
            retreat++;
        }
        if (++ticks >= 62 || retreat >= 8) clear();
    }

    static void clear() {
        level = null;
        entry = null;
        along = null;
    }

    static boolean active() {
        return entry != null && level == Minecraft.getInstance().level;
    }

    static Sample sample(ClientLevel renderLevel, float partialTick) {
        if (entry == null || level != renderLevel || !ForbiddenVisualConfig.CINEMATICS_ENABLED.get()
                || CinematicClient.frame(0).isPresent()) return null;
        return new Sample(entry, along, ticks + (Minecraft.getInstance().isPaused() ? 0 : partialTick), 1 - retreat / 8F);
    }

    record Sample(Vec3 entry, Vec3 outward, float age, float opacity) {}
}
