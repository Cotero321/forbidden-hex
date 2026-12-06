package com.example.akaishi.forbidden.forge.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Samples the resolved vanilla footstep while the local player's own movement emits it. */
public final class UnnameableFootsteps {
    private static long now;
    private static boolean sampling;
    private static Step last;
    private static Pending pending;
    private static long waitUntil;
    private static Echo playing;
    private static long busyUntil;

    private record Step(long tick, SoundInstance original) {}
    private record Pending(long tick, Step step, int side, double distance) {}

    private UnnameableFootsteps() {}

    public static void playStep(Entity entity, SoundEvent event, float volume, float pitch) {
        if (UnnameableAtmosphere.LEGACY || !(entity instanceof LocalPlayer player) || player.isSilent()) {
            entity.playSound(event, volume, pitch);
            return;
        }
        sampling = true;
        try {
            player.playSound(event, volume, pitch);
        } finally {
            sampling = false;
        }
    }

    static void observe(SoundInstance sound, WeighedSoundEvents event) {
        if (sampling && sound.getSource() == SoundSource.PLAYERS && !(sound instanceof Echo)
                && !sound.getSound().shouldStream() && !UnnameableAtmosphere.blocked(Minecraft.getInstance())) {
            last = new Step(now, sound);
            if (pending != null && pending.step() == null && now <= waitUntil) {
                pending = new Pending(now + pending.tick(), last, pending.side(), pending.distance());
            }
        }
    }

    static boolean queue(long clock, double delay, double side, double distance) {
        if (last == null || clock - last.tick() > 200) {
            return false;
        }
        // A sample can only be played 30–60 ticks after the original. Older walking samples
        // establish eligibility, then the next actual footfall within two seconds supplies the sound.
        long delayTicks = 30 + (long) (delay * 31);
        boolean recent = last.tick() + delayTicks > clock;
        waitUntil = clock + 40;
        pending = new Pending(recent ? last.tick() + delayTicks : delayTicks,
                recent ? last : null, side < .5 ? -1 : 1, 4 + 4 * distance);
        return true;
    }

    static boolean tick(Minecraft minecraft, long clock) {
        now = clock;
        if (pending != null && pending.step() == null && clock > waitUntil) {
            pending = null;
        }
        if (pending != null && pending.step() != null && clock >= pending.tick()) {
            Pending echo = pending;
            pending = null;
            if (clock - echo.step().tick() <= 60) {
                LocalPlayer player = minecraft.player;
                float yaw = player.getYRot() * Mth.DEG_TO_RAD;
                Vec3 facing = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
                Vec3 lateral = new Vec3(facing.z, 0, -facing.x).scale(echo.side());
                Vec3 position = player.position().add(facing.scale(-.78).add(lateral.scale(.63))
                        .normalize().scale(echo.distance()));
                playing = new Echo(echo.step().original(), position);
                minecraft.getSoundManager().play(playing);
                busyUntil = clock + 12;
            }
        }
        if (playing != null && clock >= busyUntil && !minecraft.getSoundManager().isActive(playing)) {
            playing = null;
        }
        return pending != null || playing != null;
    }

    static void cancel(Minecraft minecraft, boolean forget) {
        pending = null;
        if (forget) {
            last = null;
        }
        if (playing != null) {
            minecraft.getSoundManager().stop(playing);
            playing = null;
        }
    }

    static void reset() {
        cancel(Minecraft.getInstance(), true);
        now = busyUntil = 0;
    }

    private static final class Echo extends AbstractSoundInstance {
        private final Sound sample;

        Echo(SoundInstance original, Vec3 position) {
            super(original.getLocation(), original.getSource(), SoundInstance.createUnseededRandom());
            sample = original.getSound();
            volume = original.getVolume() * .4f;
            pitch = original.getPitch();
            x = position.x;
            y = position.y;
            z = position.z;
        }

        @Override
        public WeighedSoundEvents resolve(SoundManager manager) {
            sound = sample;
            return manager.getSoundEvent(location);
        }

        @Override
        public float getVolume() {
            return volume;
        }

        @Override
        public float getPitch() {
            return pitch;
        }
    }
}
