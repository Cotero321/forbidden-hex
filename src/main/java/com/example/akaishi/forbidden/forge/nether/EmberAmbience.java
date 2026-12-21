package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.nether.survival.UpperWeather;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.lang.ref.WeakReference;

/** One local sound and at most one quiet reflection. No persistent sound instances. */
final class EmberAmbience {
    private static final RandomSource RANDOM = RandomSource.create();
    private static WeakReference<ClientLevel> current = new WeakReference<>(null);
    private static long next;
    private static Reflection echo;
    private record Reflection(long due, Vec3 origin, SoundEvent sound, float pitch) {}

    private EmberAmbience() {}

    static void tick(Minecraft mc) {
        var level = mc.level;
        if (current.get() != level) {
            current = new WeakReference<>(level);
            echo = null;
            next = level == null ? 0 : level.getGameTime()+80;
        }
        if (level == null || level.dimension() != EmberGate.EMBER || mc.player == null) return;
        long now = level.getGameTime();
        if (UpperWeatherClient.remaining(level, "STILLNESS") > 0) {
            echo = null;
            next = now+80;
            return;
        }
        if (echo == null && now < next) return;
        Vec3 eye = mc.player.getEyePosition();
        BlockPos pos = BlockPos.containing(eye);
        if (!level.hasChunkAt(pos) || !level.getFluidState(pos).isEmpty()) {
            echo = null;
            next = now+60;
            return;
        }
        if (echo != null && now >= echo.due) {
            if (eye.distanceToSqr(echo.origin) < 144 && !UpperWeather.exposed(level,pos))
                play(level, echo.origin, echo.sound, .075f, echo.pitch);
            echo = null;
        }
        if (now < next) return;
        next = now + 180 + RANDOM.nextInt(280);
        var region = level.getBiome(pos).unwrapKey().orElse(null);
        if (region == null || !region.location().getNamespace().equals("forbidden_hex")) return;
        SoundEvent sample = switch (region.location().getPath()) {
            case "ember/peaks", "ember/lava", "ember/sulfur" -> SoundEvents.LAVA_POP;
            case "ember/sea", "ember/marsh" -> SoundEvents.WATER_AMBIENT;
            case "ember/abyss", "ember/crystals", "ember/cinnabar" -> SoundEvents.AMETHYST_BLOCK_HIT;
            case "ember/grove", "ember/fungi", "ember/heart_fungi" -> SoundEvents.GRASS_PLACE;
            case "ember/wastes", "ember/salt_flats" -> SoundEvents.SAND_PLACE;
            case "ember/bones", "ember/ossuary" -> SoundEvents.BONE_BLOCK_HIT;
            case "ember/ravine", "ember/rift", "ember/ash_caves" -> SoundEvents.GRAVEL_PLACE;
            case "ember/pillars", "ember/black_hollows", "ember/dark" -> SoundEvents.BASALT_HIT;
            default -> null;
        };
        if (sample == null) return;
        var direction = Direction.Plane.HORIZONTAL.getRandomDirection(RANDOM);
        Vec3 axis = Vec3.atLowerCornerOf(direction.getNormal());
        float pitch = .64f + RANDOM.nextFloat()*.25f;
        play(level, eye.add(axis.scale(5)), sample, .21f, pitch);
        if (UpperWeather.exposed(level,pos)) return;
        // Find the opposite wall. Small rooms and open shafts produce no distinct repeat.
        for (int d = 1; d <= 32; d++) {
            var wall = pos.relative(direction.getOpposite(),d);
            if (!level.hasChunkAt(wall)) break;
            if (!level.getBlockState(wall).isSolidRender(level,wall)) continue;
            if (d >= 8) echo = new Reflection(now+2+d/5,eye.subtract(axis.scale(Math.min(8,d-1))),sample,pitch*.94f);
            break;
        }
    }

    private static void play(ClientLevel level, Vec3 p, SoundEvent sample, float volume, float pitch) {
        com.example.akaishi.forbidden.forge.magic.sound.SpellSoundHandler.INSTANCE.playPlan(
                com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer.ambientLocal(
                        sample, p, volume, pitch, "ember_ambience"));
    }
}
