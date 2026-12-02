package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.lang.ref.WeakReference;
import java.util.Set;

/** Regional palette and day cycle for the burnt-out firmament above the upper Nether. */
final class NetherAtmosphere {
    private static final Set<String> VERSIONS = Set.of("g11_v1", "g11c_v1", "g11d_v1", "g11e_v1", "g11f_v1");
    static final double UPPER_FLOOR = 128;
    static final long DAY_TICKS = 24000;

    /** Zenith soot, horizon smoke and the ember light that leaks through it. */
    enum Region {
        ASHEN_MEADOW(0x16110F, 0x4E2D22, 0xC24E1E, 1.00f),
        DUSKROOT_WOODLAND(0x121113, 0x3A3135, 0x9C4429, 0.78f),
        CINDER_HILLS(0x1A0F0B, 0x62301F, 0xDE5718, 1.22f),
        SOULLIGHT_HOLLOWS(0x0D1315, 0x2B4242, 0x6FA69B, 0.86f),
        OBSIDIAN_TABLES(0x0F0B14, 0x35273B, 0xA84838, 0.92f);

        final Vec3 zenith;
        final Vec3 horizon;
        final Vec3 ember;
        final float glow;

        Region(int zenith, int horizon, int ember, float glow) {
            this.zenith = Vec3.fromRGB24(zenith);
            this.horizon = Vec3.fromRGB24(horizon);
            this.ember = Vec3.fromRGB24(ember);
            this.glow = glow;
        }
    }

    record Sample(Vec3 zenith, Vec3 horizon, Vec3 ember, float glow, float upperStrength) {
        static final Sample NONE = new Sample(Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, 0, 0);
    }

    record Daylight(double orbit, float day, float twilight) {
        /** Overall sky exposure. Nights stay readable instead of turning into the clear color. */
        float exposure() {
            return 0.42f + 0.58f * day;
        }
    }

    // The sky, fog and lightmap all sample the same camera position each frame. Render thread only.
    private static WeakReference<ClientLevel> cachedLevel = new WeakReference<>(null);
    private static Vec3 cachedCamera = Vec3.ZERO;
    private static Sample cachedSample = Sample.NONE;

    private NetherAtmosphere() { }

    static Daylight daylight(long dayTime, float partialTick) {
        // The Nether's fixed dimension time is a separate value. Use the synchronized world clock.
        double ticks = Math.floorMod(dayTime, DAY_TICKS) + partialTick;
        double orbit = ticks / DAY_TICKS * (Math.PI * 2);
        float sunHeight = (float) Math.sin(orbit);
        float day = (float) Mth.smoothstep(Mth.clamp((sunHeight + 0.12) / 0.76, 0, 1));
        float twilight = 1 - (float) Mth.smoothstep(Mth.clamp(Math.abs(sunHeight) / 0.42, 0, 1));
        return new Daylight(orbit, day, twilight);
    }

    static Region region(ResourceLocation id) {
        if (!AkaishiForbiddenMod.MOD_ID.equals(id.getNamespace())) return null;
        String[] parts = id.getPath().split("/");
        if (parts.length < 2 || !parts[0].equals("nether")) return null;
        if (parts.length != 2 && (parts.length != 3 || !VERSIONS.contains(parts[1]))) return null;
        return switch (parts[parts.length - 1]) {
            case "ashen_meadow" -> Region.ASHEN_MEADOW;
            case "duskroot_woodland" -> Region.DUSKROOT_WOODLAND;
            case "cinder_hills" -> Region.CINDER_HILLS;
            case "soullight_hollows" -> Region.SOULLIGHT_HOLLOWS;
            case "obsidian_tables" -> Region.OBSIDIAN_TABLES;
            default -> null;
        };
    }

    /** Spatial interpolation avoids retaining colors across world changes or resource reloads. */
    static Sample sample(ClientLevel level, Vec3 camera) {
        if (!Level.NETHER.equals(level.dimension()) || camera.y <= UPPER_FLOOR) return Sample.NONE;
        if (cachedLevel.get() == level && cachedCamera.equals(camera)) return cachedSample;
        Sample sample = interpolate(level, camera);
        cachedLevel = new WeakReference<>(level);
        cachedCamera = camera;
        cachedSample = sample;
        return sample;
    }

    private static Sample interpolate(ClientLevel level, Vec3 camera) {
        double gridX = camera.x / 16.0;
        double gridZ = camera.z / 16.0;
        int cellX = Mth.floor(gridX);
        int cellZ = Mth.floor(gridZ);
        double blendX = Mth.smoothstep(gridX - cellX);
        double blendZ = Mth.smoothstep(gridZ - cellZ);
        Vec3 zenith = Vec3.ZERO;
        Vec3 horizon = Vec3.ZERO;
        Vec3 ember = Vec3.ZERO;
        float glow = 0;
        float upper = 0;
        for (int x = 0; x < 2; x++) {
            for (int z = 0; z < 2; z++) {
                var biome = level.getBiome(BlockPos.containing((cellX + x) * 16, camera.y, (cellZ + z) * 16));
                Region region = biome.unwrapKey().map(key -> region(key.location())).orElse(null);
                if (region == null) continue;
                float weight = (float) ((x == 0 ? 1 - blendX : blendX) * (z == 0 ? 1 - blendZ : blendZ));
                zenith = zenith.add(region.zenith.scale(weight));
                horizon = horizon.add(region.horizon.scale(weight));
                ember = ember.add(region.ember.scale(weight));
                glow += region.glow * weight;
                upper += weight;
            }
        }
        if (upper <= 0) return Sample.NONE;
        float heightFade = (float) Mth.smoothstep(Mth.clamp((camera.y - UPPER_FLOOR) / 16, 0, 1));
        double inverse = 1.0 / upper;
        return new Sample(zenith.scale(inverse), horizon.scale(inverse), ember.scale(inverse),
                glow / upper, upper * heightFade);
    }

    /** Sky color at the horizon without the sun lobe. The terrain fog fades into this. */
    static Vec3 horizonColor(Sample sample, Daylight daylight) {
        float band = sample.glow() * (0.20f + 0.16f * daylight.twilight());
        return sample.horizon().add(sample.ember().scale(band)).scale(daylight.exposure());
    }
}
