package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.nether.survival.UpperSettlementClock;

import com.mojang.blaze3d.platform.NativeImage;
import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.compat.ShaderCompatibility;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Applies the upper Nether's airy daylight, ember twilight and cool moonlit night tones to the vanilla client lightmap,
 * with subtle biome color harmony.
 */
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
        var sample = NetherAtmosphere.sample(level, position);
        float upper = sample.upperStrength();
        // Yield to active/unknown shader packs and force-vanilla mode rather than fighting their lightmap/tone-mapping.
        var shaderState = ClientShaderCompatibility.state();
        if (upper <= 0.001f || VisualLibrary.settings().forceVanillaRendering()
                || shaderState == ShaderCompatibility.State.ACTIVE
                || shaderState == ShaderCompatibility.State.UNKNOWN) return;

        int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(position.x), Mth.floor(position.z));
        float exposure = (float) Mth.smoothstep(Mth.clamp((position.y - surface + 5) / 5, 0, 1));
        float amount = upper * exposure;
        if (amount <= 0.001f) return;

        var daylight = NetherAtmosphere.daylight(UpperSettlementClock.time(level), partialTick);
        float day = daylight.day();
        float dusk = daylight.twilight();
        float night = daylight.night();
        Vec3 dayTint = sample.dayHorizon();
        Vec3 moonTint = sample.moonVeil();

        // Airy daytime clarity + warm twilight tint + cool readable moonlit nights.
        float liftR = day * (0.44f + 0.08f * (float) dayTint.x) + dusk * 0.14f + night * 0.03f * (float) moonTint.x;
        float liftG = day * (0.41f + 0.07f * (float) dayTint.y) + dusk * 0.06f + night * 0.05f * (float) moonTint.y;
        float liftB = day * (0.37f + 0.08f * (float) dayTint.z) + dusk * 0.04f + night * 0.10f * (float) moonTint.z;

        float dimR = night * 0.36f;
        float dimG = night * 0.28f;
        float dimB = night * 0.16f;

        // Local block light progressively takes over. Bright lights and full-bright sprites keep their values.
        for (int block = 0; block < 13; block++) {
            float ambient = amount * (1 - (float) Mth.smoothstep(block / 13.0));
            for (int sky = 0; sky < 16; sky++) {
                int abgr = lightmap.getPixelRGBA(block, sky);
                int red = shade(abgr & 255, dimR, liftR, ambient);
                int green = shade((abgr >> 8) & 255, dimG, liftG, ambient);
                int blue = shade((abgr >> 16) & 255, dimB, liftB, ambient);
                lightmap.setPixelRGBA(block, sky, (abgr & 0xFF000000) | (blue << 16) | (green << 8) | red);
            }
        }
    }

    private static int shade(int value, float dim, float lift, float ambient) {
        return Mth.clamp(Math.round(value + ambient * (lift * (255 - value) - dim * value)), 0, 255);
    }
}
