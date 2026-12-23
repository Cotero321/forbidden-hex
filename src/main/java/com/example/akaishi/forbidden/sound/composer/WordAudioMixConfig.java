package com.example.akaishi.forbidden.sound.composer;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.sound.InkTextureSoundCatalog;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 词魔法实时混音的可热重载参数表（纯公共/服务端安全，不依赖任何客户端类）：
 * <ul>
 *     <li>客户端资源重载时由 {@code ForbiddenClientReloads} 读取 {@code assets/forbidden_hex/audio/word_mix.json} 并调用 {@link #reloadFromJson(String)}；</li>
 *     <li>所有数值在加载时做安全钳位，缺省字段自动回退到代码默认值，异常 JSON 不会导致崩溃或静默失声；</li>
 *     <li>预留每墨可选 {@code textureSound}（L2 实录墨质纹理层），未配置或资源未注册时自动跳过。</li>
 * </ul>
 */
public final class WordAudioMixConfig {
    public static final ResourceLocation RESOURCE_ID = new ResourceLocation(AkaishiMod.MOD_ID, "audio/word_mix.json");
    private static final Logger LOGGER = LoggerFactory.getLogger(WordAudioMixConfig.class);

    public record LoopSettings(
            int fadeInTicks,
            int fadeOutTicks,
            long refreshTimeoutTicks,
            float baseGain,
            float holdChargePitchRise,
            int holdChargeRampTicks) {
        public static final LoopSettings DEFAULT = new LoopSettings(4, 6, 24L, 0.28f, 0.14f, 30);
    }

    public record ModifierRule(
            float pitchMul,
            float volumeMul,
            float extraPitchJitter,
            float jitterScale,
            int staggerDelta,
            float distanceMul) {
        public static final ModifierRule IDENTITY = new ModifierRule(1.0f, 1.0f, 0.0f, 1.0f, 0, 1.0f);
    }

    /** 四源（white/life/dark/san）的声学档案；未知源安全回退到 IDENTITY。 */
    public record SourceRule(
            String sourceId,
            String label,
            float pitchMul,
            float volumeMul,
            float jitterScale,
            int staggerDelta,
            String note) {
        public static final SourceRule IDENTITY = new SourceRule("neutral", "中性", 1.0f, 1.0f, 1.0f, 0, "默认平衡");
    }

    /** 混音动态控制：同 tick 多目标阶梯压限与 CRITICAL 瞬时 Ducking 闪避。 */
    public record DynamicsSettings(
            boolean crowdAttenuateEnabled,
            float globalCrowdScale,
            int duckWindowTicks,
            float duckAmbientScale,
            float duckNormalScale,
            float duckImportantScale) {
        public static final DynamicsSettings DEFAULT = new DynamicsSettings(true, 0.85f, 6, 0.45f, 0.65f, 0.85f);
    }

    public record Snapshot(
            int schema,
            boolean loadedFromJson,
            float wordBaseVolume,
            float phaseBaseVolume,
            float secondaryVolumeScale,
            float secondaryPitchMul,
            int secondaryDelayTicks,
            float defaultMaxDistance,
            float restrainedMaxDistance,
            float reachMaxDistance,
            float echoVolumeScale,
            float echoPitchMul,
            int echoDelayTicks,
            float breachAccentVolume,
            float breachAccentPitch,
            float inkTextureVolumeScale,
            int inkTextureDelayTicks,
            float selfCastVolumeScale,
            float erosionTickVolumeScale,
            float erosionTickPitchMul,
            LoopSettings loop,
            DynamicsSettings dynamics,
            Map<String, InkAcousticProfile> inks,
            Map<String, String> inkTextureSounds,
            Map<String, SourceRule> sources,
            Map<String, ModifierRule> modifiers) {

        public InkAcousticProfile ink(String inkId) {
            if (inkId == null || inkId.isEmpty()) return InkAcousticProfile.NEUTRAL;
            return inks.getOrDefault(inkId, InkAcousticProfile.NEUTRAL);
        }

        public String inkTextureSound(String inkId) {
            if (inkId == null || inkId.isEmpty()) return null;
            return inkTextureSounds.get(inkId);
        }

        public SourceRule source(String sourceId) {
            if (sourceId == null || sourceId.isEmpty()) return SourceRule.IDENTITY;
            return sources.getOrDefault(sourceId.toLowerCase(Locale.ROOT), SourceRule.IDENTITY);
        }

        public ModifierRule modifier(String key) {
            if (key == null || key.isEmpty()) return ModifierRule.IDENTITY;
            return modifiers.getOrDefault(key.toLowerCase(Locale.ROOT), ModifierRule.IDENTITY);
        }
    }

    public record ReloadResult(boolean ok, boolean loadedFromJson, int inkOverrides, int sourceOverrides,
                               int modifierOverrides, String error) {
        public ReloadResult(boolean ok, boolean loadedFromJson, int inkOverrides, int modifierOverrides, String error) {
            this(ok, loadedFromJson, inkOverrides, 0, modifierOverrides, error);
        }
    }

    private static final Snapshot DEFAULT = buildDefaultSnapshot();
    private static volatile Snapshot current = DEFAULT;

    private WordAudioMixConfig() { }

    public static Snapshot current() {
        return current;
    }

    public static Snapshot defaults() {
        return DEFAULT;
    }

    public static void resetToDefaults() {
        current = DEFAULT;
    }

    public static ReloadResult reloadFromJson(String jsonText) {
        if (jsonText == null || jsonText.isBlank()) {
            current = DEFAULT;
            return new ReloadResult(false, false, 0, 0, "Empty word_mix.json");
        }
        try {
            JsonElement parsed = JsonParser.parseString(jsonText);
            if (!parsed.isJsonObject()) {
                current = DEFAULT;
                return new ReloadResult(false, false, 0, 0, "Root must be a JSON object");
            }
            JsonObject root = parsed.getAsJsonObject();
            int schema = readInt(root, "schema", DEFAULT.schema(), 1, 10);

            JsonObject mixObj = obj(root, "mix");
            float wordBaseVol = readFloat(mixObj, "word_base_volume", DEFAULT.wordBaseVolume(), 0.05f, 1.50f);
            float phaseBaseVol = readFloat(mixObj, "phase_base_volume", DEFAULT.phaseBaseVolume(), 0.05f, 1.50f);
            float secondaryVol = readFloat(mixObj, "secondary_volume_scale", DEFAULT.secondaryVolumeScale(), 0.20f, 1.00f);
            float secondaryPitch = readFloat(mixObj, "secondary_pitch_mul", DEFAULT.secondaryPitchMul(), 0.70f, 1.40f);
            int secondaryDelay = readInt(mixObj, "secondary_delay_ticks", DEFAULT.secondaryDelayTicks(), 0, 8);
            float defaultMaxDist = readFloat(mixObj, "default_max_distance", DEFAULT.defaultMaxDistance(), 12.0f, 64.0f);
            float restrainedMaxDist = readFloat(mixObj, "restrained_max_distance", DEFAULT.restrainedMaxDistance(), 8.0f, 32.0f);
            float reachMaxDist = readFloat(mixObj, "reach_max_distance", DEFAULT.reachMaxDistance(), 20.0f, 64.0f);
            float echoVol = readFloat(mixObj, "echo_volume_scale", DEFAULT.echoVolumeScale(), 0.10f, 0.90f);
            float echoPitch = readFloat(mixObj, "echo_pitch_mul", DEFAULT.echoPitchMul(), 0.75f, 1.40f);
            int echoDelay = readInt(mixObj, "echo_delay_ticks", DEFAULT.echoDelayTicks(), 1, 12);
            float breachVol = readFloat(mixObj, "breach_accent_volume", DEFAULT.breachAccentVolume(), 0.0f, 0.80f);
            float breachPitch = readFloat(mixObj, "breach_accent_pitch", DEFAULT.breachAccentPitch(), 0.80f, 1.60f);
            float inkTexVol = readFloat(mixObj, "ink_texture_volume_scale", DEFAULT.inkTextureVolumeScale(), 0.0f, 0.85f);
            int inkTexDelay = readInt(mixObj, "ink_texture_delay_ticks", DEFAULT.inkTextureDelayTicks(), 0, 6);
            float selfCastVol = readFloat(mixObj, "self_cast_volume_scale", DEFAULT.selfCastVolumeScale(), 0.45f, 1.00f);
            float erosionVol = readFloat(mixObj, "erosion_tick_volume_scale", DEFAULT.erosionTickVolumeScale(), 0.15f, 1.00f);
            float erosionPitch = readFloat(mixObj, "erosion_tick_pitch_mul", DEFAULT.erosionTickPitchMul(), 0.70f, 1.30f);

            JsonObject loopObj = obj(root, "loop");
            LoopSettings dl = DEFAULT.loop();
            LoopSettings loop = new LoopSettings(
                    readInt(loopObj, "fade_in_ticks", dl.fadeInTicks(), 0, 20),
                    readInt(loopObj, "fade_out_ticks", dl.fadeOutTicks(), 1, 20),
                    readInt(loopObj, "refresh_timeout_ticks", (int) dl.refreshTimeoutTicks(), 6, 80),
                    readFloat(loopObj, "base_gain", dl.baseGain(), 0.05f, 0.90f),
                    readFloat(loopObj, "hold_charge_pitch_rise", dl.holdChargePitchRise(), 0.0f, 0.35f),
                    readInt(loopObj, "hold_charge_ramp_ticks", dl.holdChargeRampTicks(), 5, 60));

            JsonObject dynObj = obj(root, "dynamics");
            DynamicsSettings dd = DEFAULT.dynamics();
            DynamicsSettings dynamics = new DynamicsSettings(
                    readBoolean(dynObj, "crowd_attenuate_enabled", dd.crowdAttenuateEnabled()),
                    readFloat(dynObj, "global_crowd_scale", dd.globalCrowdScale(), 0.50f, 1.00f),
                    readInt(dynObj, "duck_window_ticks", dd.duckWindowTicks(), 0, 20),
                    readFloat(dynObj, "duck_ambient_scale", dd.duckAmbientScale(), 0.15f, 1.00f),
                    readFloat(dynObj, "duck_normal_scale", dd.duckNormalScale(), 0.25f, 1.00f),
                    readFloat(dynObj, "duck_important_scale", dd.duckImportantScale(), 0.45f, 1.00f));

            Map<String, InkAcousticProfile> inks = new LinkedHashMap<>(DEFAULT.inks());
            Map<String, String> inkTextures = new LinkedHashMap<>(DEFAULT.inkTextureSounds());
            int inkOverrides = 0;
            JsonObject inksObj = obj(root, "inks");
            if (inksObj != null) {
                for (String inkId : MagicInkTable.order()) {
                    JsonObject entry = obj(inksObj, inkId);
                    if (entry == null) continue;
                    InkAcousticProfile base = inks.getOrDefault(inkId, InkAcousticProfile.NEUTRAL);
                    InkAcousticProfile updated = new InkAcousticProfile(
                            base.inkId(),
                            base.label(),
                            readFloat(entry, "pitch_base", base.pitchBase(), SoundLayer.MIN_PITCH, SoundLayer.MAX_PITCH),
                            readFloat(entry, "pitch_jitter", base.pitchJitter(), 0.0f, 0.25f),
                            readFloat(entry, "volume_scale", base.volumeScale(), 0.40f, 1.50f),
                            readInt(entry, "stagger_offset_ticks", base.staggerOffsetTicks(), -2, 4),
                            readFloat(entry, "loop_pitch", base.loopPitch(), SoundLayer.MIN_PITCH, SoundLayer.MAX_PITCH),
                            readString(entry, "note", base.characterNote()));
                    inks.put(inkId, updated);
                    String tex = readOptionalString(entry, "texture_sound");
                    if (tex != null) inkTextures.put(inkId, tex);
                    else if (entry.has("texture_sound") && entry.get("texture_sound").isJsonNull()) inkTextures.remove(inkId);
                    inkOverrides++;
                }
            }

            Map<String, SourceRule> sources = new LinkedHashMap<>(DEFAULT.sources());
            int sourceOverrides = 0;
            JsonObject sourcesObj = obj(root, "sources");
            if (sourcesObj != null) {
                for (MagicSource src : MagicSource.values()) {
                    String sid = src.id();
                    JsonObject entry = obj(sourcesObj, sid);
                    if (entry == null) continue;
                    SourceRule base = sources.getOrDefault(sid, SourceRule.IDENTITY);
                    SourceRule updated = new SourceRule(
                            base.sourceId(),
                            base.label(),
                            readFloat(entry, "pitch_mul", base.pitchMul(), 0.75f, 1.35f),
                            readFloat(entry, "volume_mul", base.volumeMul(), 0.60f, 1.30f),
                            readFloat(entry, "jitter_scale", base.jitterScale(), 0.35f, 1.65f),
                            readInt(entry, "stagger_delta", base.staggerDelta(), -1, 2),
                            readString(entry, "note", base.note()));
                    sources.put(sid, updated);
                    sourceOverrides++;
                }
            }

            Map<String, ModifierRule> modifiers = new LinkedHashMap<>(DEFAULT.modifiers());
            int modifierOverrides = 0;
            JsonObject modsObj = obj(root, "modifiers");
            if (modsObj != null) {
                for (Map.Entry<String, JsonElement> entry : modsObj.entrySet()) {
                    if (!entry.getValue().isJsonObject()) continue;
                    String key = entry.getKey().toLowerCase(Locale.ROOT);
                    JsonObject m = entry.getValue().getAsJsonObject();
                    ModifierRule base = modifiers.getOrDefault(key, ModifierRule.IDENTITY);
                    ModifierRule updated = new ModifierRule(
                            readFloat(m, "pitch_mul", base.pitchMul(), 0.65f, 1.45f),
                            readFloat(m, "volume_mul", base.volumeMul(), 0.40f, 1.40f),
                            readFloat(m, "extra_pitch_jitter", base.extraPitchJitter(), 0.0f, 0.15f),
                            readFloat(m, "jitter_scale", base.jitterScale(), 0.20f, 1.80f),
                            readInt(m, "stagger_delta", base.staggerDelta(), -2, 3),
                            readFloat(m, "distance_mul", base.distanceMul(), 0.40f, 1.80f));
                    modifiers.put(key, updated);
                    modifierOverrides++;
                }
            }

            current = new Snapshot(
                    schema, true,
                    wordBaseVol, phaseBaseVol,
                    secondaryVol, secondaryPitch, secondaryDelay,
                    defaultMaxDist, restrainedMaxDist, reachMaxDist,
                    echoVol, echoPitch, echoDelay,
                    breachVol, breachPitch,
                    inkTexVol, inkTexDelay,
                    selfCastVol, erosionVol, erosionPitch,
                    loop,
                    dynamics,
                    Collections.unmodifiableMap(inks),
                    Collections.unmodifiableMap(inkTextures),
                    Collections.unmodifiableMap(sources),
                    Collections.unmodifiableMap(modifiers));
            return new ReloadResult(true, true, inkOverrides, sourceOverrides, modifierOverrides, null);
        } catch (RuntimeException ex) {
            LOGGER.warn("Failed to parse {}, falling back to default word audio mix: {}", RESOURCE_ID, ex.getMessage());
            current = DEFAULT;
            return new ReloadResult(false, false, 0, 0, 0, ex.getMessage());
        }
    }

    private static Snapshot buildDefaultSnapshot() {
        Map<String, SourceRule> sources = new LinkedHashMap<>();
        sources.put(MagicSource.WHITE.id(), new SourceRule(MagicSource.WHITE.id(), MagicSource.WHITE.label(),
                1.05f, 0.98f, 0.85f, 0, "白源 · 明亮澄澈、稳重收敛"));
        sources.put(MagicSource.LIFE.id(), new SourceRule(MagicSource.LIFE.id(), MagicSource.LIFE.label(),
                0.96f, 1.00f, 0.95f, 1, "绿源 · 温润自然、微缓铺展"));
        sources.put(MagicSource.DARK.id(), new SourceRule(MagicSource.DARK.id(), MagicSource.DARK.label(),
                0.90f, 1.06f, 1.05f, 0, "黑源 · 低沉凌厉、下潜饱满"));
        sources.put(MagicSource.SAN.id(), new SourceRule(MagicSource.SAN.id(), MagicSource.SAN.label(),
                1.10f, 0.96f, 1.20f, 0, "灰源 · 空灵高远、理智微颤"));

        Map<String, ModifierRule> mods = new LinkedHashMap<>();
        // 修饰与形态/时序词默认声学塑形表
        mods.put("restrain", new ModifierRule(0.98f, 0.65f, 0.0f, 0.55f, 0, 16.0f / 28.0f));
        mods.put("weight",   new ModifierRule(0.86f, 1.10f, 0.0f, 1.00f, 1, 1.00f));
        mods.put("expand",   new ModifierRule(0.91f, 1.05f, 0.0f, 1.00f, 0, 1.10f));
        mods.put("volume",   new ModifierRule(0.91f, 1.05f, 0.0f, 1.00f, 0, 1.10f));
        mods.put("dome",     new ModifierRule(0.90f, 1.05f, 0.0f, 1.00f, 0, 1.05f));
        mods.put("curtain",  new ModifierRule(0.94f, 1.02f, 0.0f, 1.00f, 0, 1.00f));
        mods.put("line",     new ModifierRule(1.05f, 1.00f, 0.0f, 0.80f, 0, 1.05f));
        mods.put("ring",     new ModifierRule(1.03f, 1.00f, 0.0f, 1.00f, 0, 1.00f));
        mods.put("chain",    new ModifierRule(1.06f, 0.98f, 0.01f, 0.95f, 0, 1.05f));
        mods.put("vortex",   new ModifierRule(0.95f, 1.02f, 0.01f, 1.00f, 0, 1.05f));
        mods.put("wave",     new ModifierRule(0.93f, 1.04f, 0.0f, 1.00f, 0, 1.10f));
        mods.put("fall",     new ModifierRule(1.00f, 1.05f, 0.0f, 1.00f, 0, 1.05f));
        mods.put("rise",     new ModifierRule(1.04f, 1.00f, 0.0f, 1.00f, 0, 1.00f));
        mods.put("rain",     new ModifierRule(1.02f, 0.88f, 0.02f, 1.00f, 0, 1.05f));
        mods.put("focus",    new ModifierRule(1.07f, 1.04f, 0.0f, 0.85f, 0, 0.95f));
        mods.put("haste",    new ModifierRule(1.11f, 1.00f, 0.0f, 1.00f, -1, 1.00f));
        mods.put("quick",    new ModifierRule(1.11f, 1.00f, 0.0f, 1.00f, -1, 1.00f));
        mods.put("linger",   new ModifierRule(0.92f, 1.00f, 0.0f, 1.00f, 0, 1.00f));
        mods.put("sustain",  new ModifierRule(0.92f, 1.00f, 0.0f, 1.00f, 0, 1.00f));
        mods.put("delay",    new ModifierRule(0.96f, 1.00f, 0.0f, 1.00f, 1, 1.00f));
        mods.put("trigger",  new ModifierRule(1.00f, 0.96f, 0.0f, 0.75f, 0, 1.00f));
        mods.put("echo",     new ModifierRule(1.00f, 0.96f, 0.0f, 0.95f, 0, 1.00f));
        mods.put("burst",    new ModifierRule(1.02f, 0.94f, 0.01f, 0.95f, 0, 1.00f));
        mods.put("ramp",     new ModifierRule(1.00f, 1.00f, 0.0f, 0.90f, 0, 1.00f));
        mods.put("charge",   new ModifierRule(0.97f, 1.04f, 0.0f, 0.90f, 0, 1.05f));
        mods.put("return",   new ModifierRule(1.03f, 0.98f, 0.0f, 0.95f, 0, 1.05f));
        mods.put("bounce",   new ModifierRule(1.04f, 0.98f, 0.01f, 1.00f, 0, 1.00f));
        mods.put("fork",     new ModifierRule(1.00f, 0.96f, 0.03f, 1.00f, 0, 1.00f));
        mods.put("scatter",  new ModifierRule(1.00f, 0.96f, 0.03f, 1.00f, 0, 1.00f));
        mods.put("pierce",   new ModifierRule(1.06f, 1.02f, 0.0f, 0.90f, 0, 1.05f));
        mods.put("breach",   new ModifierRule(0.98f, 1.04f, 0.0f, 0.90f, 0, 1.05f));
        mods.put("steady",   new ModifierRule(1.00f, 1.00f, 0.0f, 0.45f, 0, 1.00f));
        mods.put("reach",    new ModifierRule(1.03f, 1.00f, 0.0f, 1.00f, 0, 40.0f / 28.0f));
        mods.put("guide",    new ModifierRule(1.02f, 1.00f, 0.0f, 0.70f, 0, 1.05f));

        Map<String, String> defaultInkTextures = new LinkedHashMap<>();
        for (String inkId : InkTextureSoundCatalog.inks()) {
            defaultInkTextures.put(inkId, InkTextureSoundCatalog.event(inkId));
        }

        return new Snapshot(
                2, false,
                0.50f, 0.40f,
                0.72f, 1.04f, 1,
                28.0f, 16.0f, 40.0f,
                0.42f, 1.07f, 3,
                0.30f, 1.24f,
                0.36f, 1,
                0.86f, 0.58f, 0.94f,
                LoopSettings.DEFAULT,
                DynamicsSettings.DEFAULT,
                InkAcousticProfile.defaultProfiles(),
                Collections.unmodifiableMap(defaultInkTextures),
                Collections.unmodifiableMap(sources),
                Collections.unmodifiableMap(mods));
    }

    private static JsonObject obj(JsonObject parent, String key) {
        if (parent == null || !parent.has(key) || !parent.get(key).isJsonObject()) return null;
        return parent.getAsJsonObject(key);
    }

    private static float readFloat(JsonObject obj, String key, float fallback, float min, float max) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) return fallback;
        try {
            float v = obj.get(key).getAsFloat();
            if (!Float.isFinite(v)) return fallback;
            return Math.max(min, Math.min(max, v));
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static int readInt(JsonObject obj, String key, int fallback, int min, int max) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) return fallback;
        try {
            int v = obj.get(key).getAsInt();
            return Math.max(min, Math.min(max, v));
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static boolean readBoolean(JsonObject obj, String key, boolean fallback) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) return fallback;
        try {
            return obj.get(key).getAsBoolean();
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static String readString(JsonObject obj, String key, String fallback) {
        String s = readOptionalString(obj, key);
        return s != null ? s : fallback;
    }

    private static String readOptionalString(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) return null;
        String s = obj.get(key).getAsString().trim();
        return s.isEmpty() ? null : s;
    }
}
