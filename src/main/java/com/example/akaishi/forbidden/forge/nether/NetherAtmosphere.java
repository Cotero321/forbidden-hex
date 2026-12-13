package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.ember.EmberGate;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.lang.ref.WeakReference;
import java.util.Set;

/**
 * Regional palette and three-phase day/twilight/night cycle for the post-cataclysmic firmament above the upper Nether.
 *
 * <p>Each of the five upper Nether biomes carries distinct daytime, twilight and night zenith/horizon tones,
 * an ember-light accent that illuminates cloud undersides and the horizon band, and a cool-toned night veil/moon tint.
 */
final class NetherAtmosphere {
    private static final Set<String> VERSIONS = Set.of("g11_v1", "g11c_v1", "g11d_v1", "g11e_v1", "g11f_v1");
    private static final Vec3 WET_ZENITH = Vec3.fromRGB24(0x303944);
    private static final Vec3 WET_HORIZON = Vec3.fromRGB24(0x584E54);
    private static final Vec3 ASH_ZENITH = Vec3.fromRGB24(0x626166);
    private static final Vec3 ASH_HORIZON = Vec3.fromRGB24(0x9A8876);
    private static final Vec3 ASH_DUSK = Vec3.fromRGB24(0x796357);
    private static final Vec3 ASH_NIGHT = Vec3.fromRGB24(0x36323A);
    static final double UPPER_FLOOR = 128;
    static final long DAY_TICKS = 24000;

    /**
     * Distinct post-cataclysmic twilight palettes for the five upper Nether regions:
     * airy zeniths and warm/luminous horizons by day, vivid ember twilight at dawn/dusk,
     * and crisp atmospheric starlight nights with subtle regional aurora veils.
     */
    enum Region {
        EMBER_WASTES(0x403449, 0xD58A57, 0x361B35, 0xEE5525, 0x120F24, 0x4B293D, 0xFF9333, 0xAFBDE7, 1.08f),
        EMBER_PEAKS(0x322533, 0xAC4932, 0x270F25, 0xF33B16, 0x160D1C, 0x54201D, 0xFF6022, 0xF2AD8B, 1.32f),
        EMBER_SALT(0x57495D, 0xE9B491, 0x592B45, 0xF57649, 0x161630, 0x463B58, 0xFFA963, 0xC7CEFB, .91f),
        EMBER_GROVE(0x29354A, 0x967177, 0x342039, 0xC05552, 0x0D1423, 0x23334C, 0xF27748, 0x7DE0CF, .86f),
        ASHEN_MEADOW(
                0x3E4A5C, 0xA87E5E,  // Day: cool ash-slate zenith -> sunlit warm sand-apricot horizon
                0x362C42, 0xD47644,  // Twilight: dusky slate-violet -> glowing ember-peach horizon
                0x141A29, 0x2F384A,  // Night: deep steel-indigo -> misty slate-blue horizon
                0xE8823A, 0x9AC4DE, 1.00f),
        DUSKROOT_WOODLAND(
                0x4A3A59, 0xB8736C,  // Day: airy dusk-plum zenith -> warm rose-terracotta horizon
                0x3B234A, 0xDE6B6B,  // Twilight: rich twilight violet -> crimson-rose sunset
                0x1B1229, 0x3D264A,  // Night: deep plum-violet -> hazy mauve horizon
                0xDE6252, 0xC4A0E8, 0.88f),
        CINDER_HILLS(
                0x4F3E3A, 0xC47B46,  // Day: warm bronze-slate zenith -> hazy copper-gold horizon
                0x42241C, 0xEB7228,  // Twilight: deep charred umber -> molten forge-orange horizon
                0x1F1412, 0x45241A,  // Night: smoky iron-umber -> lingering forge-glow horizon
                0xF27424, 0xD9A87E, 1.24f),
        SOULLIGHT_HOLLOWS(
                0x2B4A4F, 0x7BA69E,  // Day: misty celadon-teal zenith -> pale luminous jade horizon
                0x1E3B42, 0x6EC4B4,  // Twilight: deep sea-slate -> vibrant spirit-aqua twilight
                0x0D1E24, 0x1F4045,  // Night: abyssal teal -> glowing spirit-mist horizon
                0x6CE0CE, 0x8EF7EB, 0.96f),
        OBSIDIAN_TABLES(
                0x362F54, 0x8A6DA8,  // Day: royal slate-indigo zenith -> pale amethyst-lavender horizon
                0x2B1E47, 0xBD6ECC,  // Twilight: deep obsidian-violet -> vivid orchid-amethyst dusk
                0x110E24, 0x2B204A,  // Night: crisp midnight indigo -> violet mist horizon
                0xB672E0, 0xB8C2F7, 0.94f);

        final Vec3 dayZenith;
        final Vec3 dayHorizon;
        final Vec3 duskZenith;
        final Vec3 duskHorizon;
        final Vec3 nightZenith;
        final Vec3 nightHorizon;
        final Vec3 ember;
        final Vec3 moonVeil;
        final float glow;

        Region(int dayZenith, int dayHorizon, int duskZenith, int duskHorizon,
               int nightZenith, int nightHorizon, int ember, int moonVeil, float glow) {
            this.dayZenith = Vec3.fromRGB24(dayZenith);
            this.dayHorizon = Vec3.fromRGB24(dayHorizon);
            this.duskZenith = Vec3.fromRGB24(duskZenith);
            this.duskHorizon = Vec3.fromRGB24(duskHorizon);
            this.nightZenith = Vec3.fromRGB24(nightZenith);
            this.nightHorizon = Vec3.fromRGB24(nightHorizon);
            this.ember = Vec3.fromRGB24(ember);
            this.moonVeil = Vec3.fromRGB24(moonVeil);
            this.glow = glow;
        }
    }

    record Sample(Vec3 dayZenith, Vec3 dayHorizon, Vec3 duskZenith, Vec3 duskHorizon,
                  Vec3 nightZenith, Vec3 nightHorizon, Vec3 ember, Vec3 moonVeil,
                  float glow, float upperStrength) {
        static final Sample NONE = new Sample(Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, Vec3.ZERO,
                Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, 0, 0);

        Vec3 zenith(Daylight daylight) {
            return nightZenith.lerp(dayZenith, daylight.day()).lerp(duskZenith, daylight.twilight() * 0.72);
        }

        Vec3 horizon(Daylight daylight) {
            return nightHorizon.lerp(dayHorizon, daylight.day()).lerp(duskHorizon, daylight.twilight() * 0.82);
        }
    }

    record Daylight(double orbit, float day, float twilight, float night) {
        /** Retained for ambient exposure scaling; distinct palettes already carry the main day/night contrast. */
        float exposure() {
            return 0.78f + 0.22f * day + 0.08f * twilight;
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
        float day = (float) Mth.smoothstep(Mth.clamp((sunHeight + 0.14) / 0.68, 0, 1));
        float night = (float) Mth.smoothstep(Mth.clamp((-sunHeight + 0.06) / 0.56, 0, 1));
        float twilight = 1 - (float) Mth.smoothstep(Mth.clamp(Math.abs(sunHeight - 0.02) / 0.36, 0, 1));
        return new Daylight(orbit, day, twilight, night);
    }

    static Region region(ResourceLocation id) {
        if (!AkaishiForbiddenMod.MOD_ID.equals(id.getNamespace())) return null;
        if (id.getPath().startsWith("ember/")) return switch (id.getPath()) {
            case "ember/peaks", "ember/sulfur", "ember/ravine" -> Region.EMBER_PEAKS;
            case "ember/salt_flats", "ember/bones" -> Region.EMBER_SALT;
            case "ember/grove", "ember/marsh" -> Region.EMBER_GROVE;
            default -> Region.EMBER_WASTES;
        };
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
        boolean ember = level.dimension() == EmberGate.EMBER;
        if (!ember && (!Level.NETHER.equals(level.dimension()) || camera.y <= UPPER_FLOOR)) return Sample.NONE;
        if (cachedLevel.get() != level || !cachedCamera.equals(camera)) {
            cachedSample = interpolate(level, camera);
            cachedLevel = new WeakReference<>(level);
            cachedCamera = camera;
        }
        if (!ember || !UpperWeatherClient.emberSkyExposed(level, camera)) return cachedSample;
        // The forecast and red moon can change with a stationary camera.
        var base = cachedSample;
        float red = UpperWeatherClient.redMoon(level);
        float wet = UpperWeatherClient.emberWetness(level);
        float ash = UpperWeatherClient.emberAshfall(level);
        if (red <= 0 && wet <= 0 && ash <= 0) return base;
        Vec3 nightZenith = base.nightZenith;
        Vec3 nightHorizon = base.nightHorizon;
        Vec3 moon = base.moonVeil;
        if (red > 0) {
            nightZenith = nightZenith.lerp(Vec3.fromRGB24(0x380B20), red);
            nightHorizon = nightHorizon.lerp(Vec3.fromRGB24(0x961E21), red);
            moon = moon.lerp(Vec3.fromRGB24(0xFF2110), red);
        }
        return new Sample(
                base.dayZenith.lerp(WET_ZENITH, wet * .62).lerp(ASH_ZENITH, ash * .63),
                base.dayHorizon.lerp(WET_HORIZON, wet * .64).lerp(ASH_HORIZON, ash * .76),
                base.duskZenith.lerp(WET_ZENITH, wet * .55).lerp(ASH_ZENITH, ash * .43),
                base.duskHorizon.lerp(WET_HORIZON, wet * .68).lerp(ASH_DUSK, ash * .69),
                nightZenith.scale(1 - wet * .22).lerp(ASH_NIGHT, ash * .26),
                nightHorizon.scale(1 - wet * .30).lerp(ASH_NIGHT, ash * .50),
                base.ember.scale((1 - wet * .60) * (1 - ash * .56)), moon, base.glow, base.upperStrength);
    }

    private static Sample interpolate(ClientLevel level, Vec3 camera) {
        double gridX = camera.x / 16.0;
        double gridZ = camera.z / 16.0;
        int cellX = Mth.floor(gridX);
        int cellZ = Mth.floor(gridZ);
        double blendX = Mth.smoothstep(gridX - cellX);
        double blendZ = Mth.smoothstep(gridZ - cellZ);
        Vec3 dayZ = Vec3.ZERO;
        Vec3 dayH = Vec3.ZERO;
        Vec3 duskZ = Vec3.ZERO;
        Vec3 duskH = Vec3.ZERO;
        Vec3 nightZ = Vec3.ZERO;
        Vec3 nightH = Vec3.ZERO;
        Vec3 ember = Vec3.ZERO;
        Vec3 moonVeil = Vec3.ZERO;
        float glow = 0;
        float upper = 0;
        for (int x = 0; x < 2; x++) {
            for (int z = 0; z < 2; z++) {
                var biome = level.getBiome(BlockPos.containing((cellX + x) * 16, camera.y, (cellZ + z) * 16));
                Region region = biome.unwrapKey().map(key -> region(key.location())).orElse(null);
                if (level.dimension() == EmberGate.EMBER && region == null) region = Region.EMBER_WASTES;
                if (region == null) continue;
                float weight = (float) ((x == 0 ? 1 - blendX : blendX) * (z == 0 ? 1 - blendZ : blendZ));
                dayZ = dayZ.add(region.dayZenith.scale(weight));
                dayH = dayH.add(region.dayHorizon.scale(weight));
                duskZ = duskZ.add(region.duskZenith.scale(weight));
                duskH = duskH.add(region.duskHorizon.scale(weight));
                nightZ = nightZ.add(region.nightZenith.scale(weight));
                nightH = nightH.add(region.nightHorizon.scale(weight));
                ember = ember.add(region.ember.scale(weight));
                moonVeil = moonVeil.add(region.moonVeil.scale(weight));
                glow += region.glow * weight;
                upper += weight;
            }
        }
        if (upper <= 0) return Sample.NONE;
        float heightFade = level.dimension() == EmberGate.EMBER ? 1f
                : (float) Mth.smoothstep(Mth.clamp((camera.y - UPPER_FLOOR) / 16, 0, 1));
        double inverse = 1.0 / upper;
        return new Sample(
                dayZ.scale(inverse), dayH.scale(inverse),
                duskZ.scale(inverse), duskH.scale(inverse),
                nightZ.scale(inverse), nightH.scale(inverse),
                ember.scale(inverse), moonVeil.scale(inverse),
                glow / upper, upper * heightFade);
    }

    /** Sky color at the horizon without the directional sun lobe. Terrain fog fades cleanly into this. */
    static Vec3 horizonColor(Sample sample, Daylight daylight) {
        Vec3 base = sample.horizon(daylight);
        float band = sample.glow() * (0.10f + 0.16f * daylight.twilight());
        Vec3 lit = base.add(sample.ember().scale(band)).add(sample.moonVeil().scale(0.05f * daylight.night()));
        return clampColor(lit);
    }

    static Vec3 clampColor(Vec3 c) {
        return new Vec3(Mth.clamp(c.x, 0, 1), Mth.clamp(c.y, 0, 1), Mth.clamp(c.z, 0, 1));
    }
}
