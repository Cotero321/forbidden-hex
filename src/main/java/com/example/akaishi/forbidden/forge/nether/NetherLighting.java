package com.example.akaishi.forbidden.forge.nether;

import com.mojang.blaze3d.platform.NativeImage;
import com.ssakuracotero.umbralib.api.client.ClientShaderCompatibility;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/** Applies the upper Nether's ambient light to the vanilla client lightmap. */
public final class NetherLighting {
    private NetherLighting() { }

    public static void apply(Minecraft minecraft, NativeImage lightmap, float partialTick) {
        var level = minecraft.level;
        if (level == null || !Level.NETHER.equals(level.dimension())) return;
        Camera camera = minecraft.gameRenderer.getMainCamera();
        if (!camera.isInitialized() || NetherSkyRenderer.obscured(camera)
                || camera.getEntity() instanceof LivingEntity living && living.hasEffect(MobEffects.NIGHT_VISION)) return;

        var position = camera.getPosition();
        if (position.y <= 128) return;
        float upper = NetherAtmosphere.sample(level, position).upperStrength();
        if (upper <= 0.001f || !ClientShaderCompatibility.allowsCustomPrograms()) return;

        int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(position.x), Mth.floor(position.z));
        float exposure = (float) Mth.smoothstep(Mth.clamp((position.y - surface + 5) / 5, 0, 1));
        float amount = upper * exposure;
        if (amount <= 0.001f) return;

        var daylight = NetherAtmosphere.daylight(level.getDayTime(), partialTick);
        float night = 1 - daylight.day();
        // Local block light progressively takes over. The brightest lights and full-bright sprites keep their values.
        for (int block = 0; block < 13; block++) {
            float ambient = amount * (1 - (float) Mth.smoothstep(block / 13.0));
            for (int sky = 0; sky < 16; sky++) {
                int abgr = lightmap.getPixelRGBA(block, sky);
                int red = shade(abgr & 255, night * 0.33f, daylight.day() * 0.40f + daylight.twilight() * 0.07f, ambient);
                int green = shade((abgr >> 8) & 255, night * 0.28f, daylight.day() * 0.36f, ambient);
                int blue = shade((abgr >> 16) & 255, night * 0.20f, daylight.day() * 0.29f, ambient);
                lightmap.setPixelRGBA(block, sky, (abgr & 0xFF000000) | (blue << 16) | (green << 8) | red);
            }
        }
    }

    private static int shade(int value, float dim, float lift, float ambient) {
        return Math.round(value + ambient * (lift * (255 - value) - dim * value));
    }
}
