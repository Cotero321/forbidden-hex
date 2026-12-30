package com.example.akaishi.forbidden.action.core;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.engine.EngineDiagnostics;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * {@code data/<namespace>/action_cues/*.json} 数据驱动动作提示轨覆盖层（Common 双端安全，零客户端引用）。
 *
 * <p>核心能力：</p>
 * <ul>
 *   <li>支持 {@code replace}（默认，可置空数组静音）与 {@code append}（追加到内置提示轨并按帧重排）两种模式；</li>
 *   <li>严格校验 {@code schema_version}、未知字段、目标 {@link ActionRegistry} 存在性、{@code tick <= durationTicks} 与上限 {@value ActionSpec#MAX_CUES}；</li>
 *   <li>热路径 {@link #effectiveCues(ActionSpec)} 仅执行一次 {@code volatile} 读（零锁、零分配）；</li>
 *   <li>支持带流式解压防炸弹保护的 GZIP S2C 同步（{@code FHAC} v1），失败绝不污染既有快照，停服/断线一键回退内置基线。</li>
 * </ul>
 */
public final class ActionCueOverrides {
    public static final int SCHEMA_VERSION = 1;
    public static final int WIRE_MAGIC = 0x46484143; // "FHAC"
    public static final int WIRE_VERSION = 1;
    public static final int MAX_SINGLE_FILE_BYTES = 128 * 1024;
    public static final int MAX_TOTAL_DECOMPRESSED_BYTES = 1024 * 1024;
    public static final int MAX_COMPRESSED_BYTES = 512 * 1024;
    public static final int MAX_FILES = 256;

    private static final Pattern HEX_COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$");
    private static final Set<String> ROOT_KEYS = Set.of("schema_version", "action", "mode", "cues");
    private static final Set<String> VISUAL_KEYS = Set.of(
            "tick", "kind", "anchor", "target_id", "forward_offset", "y_offset",
            "scale", "color", "accent", "bloom_ticks", "duration_ticks", "optics_strength", "intensity");
    private static final Set<String> PARTICLE_KEYS = Set.of(
            "tick", "kind", "preset", "anchor", "forward_offset", "y_offset",
            "count", "speed", "intensity", "radius", "scale", "color", "accent", "life_ticks", "duration_ticks");
    private static final Set<String> SOUND_KEYS = Set.of(
            "tick", "kind", "target_id", "volume", "intensity", "pitch", "scale");
    private static final Set<String> CAMERA_KEYS = Set.of(
            "tick", "kind", "strength", "intensity", "max_distance");
    private static final Set<String> HITSTOP_KEYS = Set.of(
            "tick", "kind", "duration_ticks", "slow_factor", "intensity");

    public enum Source { BUILTIN, DATAPACK, SYNCED }

    public enum Mode { REPLACE, APPEND }

    public record ReloadSummary(int files, int overriddenActions, int failed) { }

    public record Snapshot(Source source, int overriddenActions, int totalCues,
                           long revision, String sha256, List<ResourceLocation> actionIds) {
        public Snapshot {
            actionIds = List.copyOf(actionIds);
        }

        public String shortHash() {
            return sha256.length() > 8 ? sha256.substring(0, 8) : sha256;
        }
    }

    private record ParsedOverride(ResourceLocation actionId, List<ActionCue> cues) { }

    private record State(
            Map<ResourceLocation, List<ActionCue>> overrides,
            Map<String, byte[]> rawFiles,
            Map<String, ResourceLocation> fileToAction,
            Source source,
            long revision,
            String sha256
    ) {
        static final State EMPTY = new State(
                Map.of(), Map.of(), Map.of(), Source.BUILTIN, 0L, sha256Hex(new byte[0]));
    }

    private static volatile State state = State.EMPTY;

    private ActionCueOverrides() {
    }

    /** 热路径唯一读口：若该动作存在热重载覆盖则返回覆盖后的有序提示轨，否则直返内置 {@link ActionSpec#cues()}。 */
    public static List<ActionCue> effectiveCues(ActionSpec spec) {
        if (spec == null) {
            return List.of();
        }
        Map<ResourceLocation, List<ActionCue>> overrides = state.overrides();
        if (overrides.isEmpty()) {
            return spec.cues();
        }
        List<ActionCue> custom = overrides.get(spec.id());
        return custom != null ? custom : spec.cues();
    }

    public static boolean isOverridden(ResourceLocation actionId) {
        return actionId != null && state.overrides().containsKey(actionId);
    }

    public static int overriddenCount() {
        return state.overrides().size();
    }

    public static int syncedCount() {
        State current = state;
        return current.source() == Source.SYNCED ? current.overrides().size() : 0;
    }

    public static Snapshot snapshot() {
        State current = state;
        int totalCues = 0;
        for (List<ActionCue> list : current.overrides().values()) {
            totalCues += list.size();
        }
        return new Snapshot(current.source(), current.overrides().size(), totalCues,
                current.revision(), current.sha256(), List.copyOf(current.overrides().keySet()));
    }

    /** 服务端数据包重载入口：按文件键有序解码校验；单文件非法时保留该文件既有合法覆盖并记录故障。 */
    public static synchronized ReloadSummary reloadFromBytes(Map<String, byte[]> files) {
        ActionBuiltins.register();
        State prev = state;
        if (files == null || files.isEmpty()) {
            resetToBuiltin();
            return new ReloadSummary(0, 0, 0);
        }
        if (files.size() > MAX_FILES) {
            EngineDiagnostics.failure("action.cue", "reload", "action_cues",
                    "Too many action_cues files (" + files.size() + " > " + MAX_FILES + ")");
            return new ReloadSummary(files.size(), prev.overrides().size(), files.size());
        }

        TreeMap<String, byte[]> sorted = new TreeMap<>(files);
        Map<ResourceLocation, List<ActionCue>> nextOverrides = new LinkedHashMap<>();
        Map<String, byte[]> nextRaw = new LinkedHashMap<>();
        Map<String, ResourceLocation> nextFileToAction = new LinkedHashMap<>();
        int failed = 0;

        for (var entry : sorted.entrySet()) {
            String fileKey = entry.getKey();
            byte[] raw = entry.getValue();
            try {
                if (raw == null || raw.length == 0 || raw.length > MAX_SINGLE_FILE_BYTES) {
                    throw new IllegalArgumentException("Invalid file size (" + (raw == null ? 0 : raw.length) + " bytes)");
                }
                ParsedOverride parsed = decodeOverrideFile(fileKey, raw);
                if (nextOverrides.containsKey(parsed.actionId())) {
                    throw new IllegalArgumentException("Duplicate action_cues override for " + parsed.actionId());
                }
                nextOverrides.put(parsed.actionId(), parsed.cues());
                nextRaw.put(fileKey, raw.clone());
                nextFileToAction.put(fileKey, parsed.actionId());
            } catch (RuntimeException ex) {
                failed++;
                EngineDiagnostics.failure("action.cue", "reload", fileKey,
                        "Keeping previous override: " + ex.getMessage(), ex);
                // 若该文件此前已有合法覆盖，则保留既有覆盖不被坏配置抹除
                ResourceLocation prevAction = prev.fileToAction().get(fileKey);
                if (prevAction != null && !nextOverrides.containsKey(prevAction)) {
                    List<ActionCue> prevCues = prev.overrides().get(prevAction);
                    byte[] prevBytes = prev.rawFiles().get(fileKey);
                    if (prevCues != null && prevBytes != null) {
                        nextOverrides.put(prevAction, prevCues);
                        nextRaw.put(fileKey, prevBytes);
                        nextFileToAction.put(fileKey, prevAction);
                    }
                }
            }
        }

        if (nextOverrides.isEmpty()) {
            if (prev.source() != Source.BUILTIN || !prev.overrides().isEmpty()) {
                state = new State(Map.of(), Map.of(), Map.of(), Source.BUILTIN,
                        prev.revision() + 1L, State.EMPTY.sha256());
            }
            return new ReloadSummary(sorted.size(), 0, failed);
        }

        String digest = computeBatchDigest(nextRaw);
        state = new State(
                Collections.unmodifiableMap(nextOverrides),
                Collections.unmodifiableMap(nextRaw),
                Collections.unmodifiableMap(nextFileToAction),
                Source.DATAPACK,
                prev.revision() + 1L,
                digest);
        return new ReloadSummary(sorted.size(), nextOverrides.size(), failed);
    }

    /** 原子回退至内置基线（停服与客户端断线清理调用）。 */
    public static synchronized void resetToBuiltin() {
        State prev = state;
        if (prev.source() == Source.BUILTIN && prev.overrides().isEmpty()) {
            return;
        }
        state = new State(Map.of(), Map.of(), Map.of(), Source.BUILTIN,
                prev.revision() + 1L, State.EMPTY.sha256());
    }

    /** 编码服务端 S2C GZIP 同步载荷（无覆盖时为极简 count=0 重置帧）。 */
    public static synchronized byte[] encodeSyncPayload() {
        State current = state;
        Map<String, byte[]> raw = current.source() == Source.BUILTIN ? Map.of() : current.rawFiles();
        try (ByteArrayOutputStream rawOut = new ByteArrayOutputStream();
             GZIPOutputStream gzip = new GZIPOutputStream(rawOut);
             DataOutputStream out = new DataOutputStream(gzip)) {
            out.writeInt(WIRE_MAGIC);
            out.writeByte(WIRE_VERSION);
            out.writeInt(raw.size());
            for (var entry : raw.entrySet()) {
                byte[] bytes = entry.getValue();
                if (bytes.length > MAX_SINGLE_FILE_BYTES) {
                    throw new IllegalStateException("ActionCue override exceeds sync cap: " + entry.getKey());
                }
                out.writeUTF(entry.getKey());
                out.writeInt(bytes.length);
                out.write(bytes);
            }
            out.flush();
            gzip.finish();
            byte[] compressed = rawOut.toByteArray();
            if (compressed.length > MAX_COMPRESSED_BYTES) {
                throw new IllegalStateException("Compressed ActionCue sync payload exceeds cap: " + compressed.length);
            }
            return compressed;
        } catch (IOException failure) {
            throw new IllegalStateException("Failed to encode ActionCue sync payload", failure);
        }
    }

    /** 客户端原子解码并应用服务端发来的 S2C 同步载荷；任何格式或校验失败直接抛异常并保留原快照。 */
    public static synchronized int applySyncPayload(byte[] compressedPayload) {
        ActionBuiltins.register();
        if (compressedPayload == null || compressedPayload.length == 0
                || compressedPayload.length > MAX_COMPRESSED_BYTES) {
            throw new IllegalArgumentException("Invalid ActionCue sync payload size");
        }
        byte[] plain = gunzipBounded(compressedPayload, MAX_TOTAL_DECOMPRESSED_BYTES);
        Map<ResourceLocation, List<ActionCue>> stagedOverrides = new LinkedHashMap<>();
        Map<String, byte[]> stagedRaw = new LinkedHashMap<>();
        Map<String, ResourceLocation> stagedFileToAction = new LinkedHashMap<>();
        Set<String> seenFiles = new LinkedHashSet<>();

        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(plain))) {
            int magic = in.readInt();
            if (magic != WIRE_MAGIC) {
                throw new IllegalArgumentException("Bad ActionCue sync magic: 0x" + Integer.toHexString(magic));
            }
            int version = in.readUnsignedByte();
            if (version != WIRE_VERSION) {
                throw new IllegalArgumentException("Unsupported ActionCue sync version: " + version);
            }
            int count = in.readInt();
            if (count < 0 || count > MAX_FILES) {
                throw new IllegalArgumentException("Invalid ActionCue sync count: " + count);
            }
            for (int i = 0; i < count; i++) {
                String fileKey = in.readUTF();
                if (fileKey.isBlank() || !seenFiles.add(fileKey)) {
                    throw new IllegalArgumentException("Invalid or duplicate ActionCue file key: " + fileKey);
                }
                int len = in.readInt();
                if (len <= 0 || len > MAX_SINGLE_FILE_BYTES) {
                    throw new IllegalArgumentException("Invalid ActionCue file length for " + fileKey + ": " + len);
                }
                byte[] jsonBytes = new byte[len];
                in.readFully(jsonBytes);
                ParsedOverride parsed = decodeOverrideFile(fileKey, jsonBytes);
                if (stagedOverrides.containsKey(parsed.actionId())) {
                    throw new IllegalArgumentException("Duplicate ActionCue action in sync payload: " + parsed.actionId());
                }
                stagedOverrides.put(parsed.actionId(), parsed.cues());
                stagedRaw.put(fileKey, jsonBytes);
                stagedFileToAction.put(fileKey, parsed.actionId());
            }
            if (in.available() != 0) {
                throw new IllegalArgumentException("Trailing bytes in ActionCue sync payload: " + in.available());
            }
        } catch (IOException failure) {
            throw new IllegalArgumentException("Corrupted ActionCue sync payload: " + failure.getMessage(), failure);
        }

        State prev = state;
        if (stagedOverrides.isEmpty()) {
            resetToBuiltin();
            return 0;
        }
        String digest = computeBatchDigest(stagedRaw);
        state = new State(
                Collections.unmodifiableMap(stagedOverrides),
                Collections.unmodifiableMap(stagedRaw),
                Collections.unmodifiableMap(stagedFileToAction),
                Source.SYNCED,
                prev.revision() + 1L,
                digest);
        return stagedOverrides.size();
    }

    private static ParsedOverride decodeOverrideFile(String fileKey, byte[] utf8Bytes) {
        JsonElement rootEl = JsonParser.parseString(new String(utf8Bytes, StandardCharsets.UTF_8));
        if (!rootEl.isJsonObject()) {
            throw new IllegalArgumentException("Root must be a JSON object");
        }
        JsonObject root = rootEl.getAsJsonObject();
        checkAllowedKeys(root, ROOT_KEYS, "$");

        int schema = requireInt(root, "schema_version", "$");
        if (schema != SCHEMA_VERSION) {
            throw new IllegalArgumentException("Unsupported schema_version " + schema + " (expected " + SCHEMA_VERSION + ")");
        }

        ResourceLocation actionId = root.has("action")
                ? parseResourceLocation(requireString(root, "action", "$"), "$.action")
                : inferActionIdFromFileKey(fileKey);
        ActionSpec spec = ActionRegistry.get(actionId);
        if (spec == null) {
            throw new IllegalArgumentException("Unknown registered action spec: " + actionId);
        }

        Mode mode = Mode.REPLACE;
        if (root.has("mode")) {
            mode = parseEnum(requireString(root, "mode", "$"), Mode.class, "$.mode");
        }

        JsonElement cuesEl = root.get("cues");
        if (cuesEl == null || !cuesEl.isJsonArray()) {
            throw new IllegalArgumentException("Missing required array field $.cues");
        }
        JsonArray cuesArr = cuesEl.getAsJsonArray();
        List<ActionCue> parsed = new ArrayList<>(cuesArr.size() + (mode == Mode.APPEND ? spec.cueCount() : 0));
        if (mode == Mode.APPEND) {
            parsed.addAll(spec.cues());
        }
        for (int i = 0; i < cuesArr.size(); i++) {
            String ctx = "$.cues[" + i + "]";
            JsonElement item = cuesArr.get(i);
            if (!item.isJsonObject()) {
                throw new IllegalArgumentException(ctx + ": expected JSON object");
            }
            ActionCue cue = decodeCue(item.getAsJsonObject(), spec.durationTicks(), ctx);
            parsed.add(cue);
        }
        if (parsed.size() > ActionSpec.MAX_CUES) {
            throw new IllegalArgumentException("Merged cue count (" + parsed.size()
                    + ") exceeds ActionSpec.MAX_CUES (" + ActionSpec.MAX_CUES + ")");
        }
        parsed.sort(Comparator.comparingInt(ActionCue::tick));
        return new ParsedOverride(actionId, List.copyOf(parsed));
    }

    private static ActionCue decodeCue(JsonObject obj, int maxTick, String ctx) {
        int tick = requireInt(obj, "tick", ctx);
        if (tick < 0 || tick > maxTick) {
            throw new IllegalArgumentException(ctx + ".tick (" + tick + ") out of range [0, " + maxTick + "]");
        }
        ActionCue.Kind kind = parseEnum(requireString(obj, "kind", ctx), ActionCue.Kind.class, ctx + ".kind");
        return switch (kind) {
            case VISUAL_EFFECT -> {
                checkAllowedKeys(obj, VISUAL_KEYS, ctx);
                ResourceLocation effectId = parseResourceLocation(requireString(obj, "target_id", ctx), ctx + ".target_id");
                ActionCue.Anchor anchor = optionalEnum(obj, "anchor", ActionCue.Anchor.class, ActionCue.Anchor.ORIGIN, ctx);
                float fwd = optionalFloat(obj, "forward_offset", 0f, ctx);
                float yOff = optionalFloat(obj, "y_offset", 0f, ctx);
                float scale = optionalFloat(obj, "scale", 1f, ctx);
                int color = optionalColor(obj, "color", -1, ctx);
                int accent = optionalColor(obj, "accent", -1, ctx);
                int bloom = obj.has("bloom_ticks")
                        ? requireInt(obj, "bloom_ticks", ctx)
                        : optionalInt(obj, "duration_ticks", 16, ctx);
                float optics = obj.has("optics_strength")
                        ? optionalFloat(obj, "optics_strength", 0f, ctx)
                        : optionalFloat(obj, "intensity", 0f, ctx);
                yield ActionCue.visualEffect(tick, effectId, anchor, fwd, yOff, scale, color, accent, bloom, optics);
            }
            case GPU_PARTICLE -> {
                checkAllowedKeys(obj, PARTICLE_KEYS, ctx);
                ActionCue.ParticlePreset preset = optionalEnum(obj, "preset", ActionCue.ParticlePreset.class,
                        ActionCue.ParticlePreset.BURST, ctx);
                ActionCue.Anchor anchor = optionalEnum(obj, "anchor", ActionCue.Anchor.class, ActionCue.Anchor.ORIGIN, ctx);
                float fwd = optionalFloat(obj, "forward_offset", 0f, ctx);
                float yOff = optionalFloat(obj, "y_offset", 0f, ctx);
                int count = requireInt(obj, "count", ctx);
                if (count < 1 || count > ActionCue.MAX_PARTICLE_COUNT) {
                    throw new IllegalArgumentException(ctx + ".count out of range [1, " + ActionCue.MAX_PARTICLE_COUNT + "]");
                }
                float speed = obj.has("speed")
                        ? optionalFloat(obj, "speed", 4.5f, ctx)
                        : optionalFloat(obj, "intensity", 4.5f, ctx);
                float radius = obj.has("radius")
                        ? optionalFloat(obj, "radius", 0.45f, ctx)
                        : optionalFloat(obj, "scale", 0.45f, ctx);
                int color = optionalColor(obj, "color", -1, ctx);
                int accent = optionalColor(obj, "accent", -1, ctx);
                int life = obj.has("life_ticks")
                        ? requireInt(obj, "life_ticks", ctx)
                        : optionalInt(obj, "duration_ticks", 20, ctx);
                yield ActionCue.gpuParticles(tick, preset, anchor, fwd, yOff, count, speed, radius, color, accent, life);
            }
            case SOUND -> {
                checkAllowedKeys(obj, SOUND_KEYS, ctx);
                ResourceLocation soundId = parseResourceLocation(requireString(obj, "target_id", ctx), ctx + ".target_id");
                float volume = obj.has("volume")
                        ? optionalFloat(obj, "volume", 0.85f, ctx)
                        : optionalFloat(obj, "intensity", 0.85f, ctx);
                float pitch = obj.has("pitch")
                        ? optionalFloat(obj, "pitch", 1f, ctx)
                        : optionalFloat(obj, "scale", 1f, ctx);
                yield ActionCue.sound(tick, soundId, volume, pitch);
            }
            case CAMERA_IMPULSE -> {
                checkAllowedKeys(obj, CAMERA_KEYS, ctx);
                float strength = obj.has("strength")
                        ? optionalFloat(obj, "strength", 0.18f, ctx)
                        : optionalFloat(obj, "intensity", 0.18f, ctx);
                float maxDist = optionalFloat(obj, "max_distance", 12f, ctx);
                yield ActionCue.cameraImpulse(tick, strength, maxDist);
            }
            case HITSTOP -> {
                checkAllowedKeys(obj, HITSTOP_KEYS, ctx);
                int dur = optionalInt(obj, "duration_ticks", 2, ctx);
                if (dur < 1 || dur > 6) {
                    throw new IllegalArgumentException(ctx + ".duration_ticks out of range [1, 6]: " + dur);
                }
                float slow = obj.has("slow_factor")
                        ? optionalFloat(obj, "slow_factor", 0.15f, ctx)
                        : optionalFloat(obj, "intensity", 0.15f, ctx);
                yield ActionCue.hitstop(tick, dur, slow);
            }
        };
    }

    private static ResourceLocation inferActionIdFromFileKey(String fileKey) {
        String normalized = Objects.requireNonNull(fileKey, "fileKey").replace('\\', '/');
        String namespace = AkaishiMod.MOD_ID;
        String path = normalized;
        int colon = normalized.indexOf(':');
        if (colon >= 0) {
            namespace = normalized.substring(0, colon);
            path = normalized.substring(colon + 1);
        }
        if (path.startsWith("action_cues/")) {
            path = path.substring("action_cues/".length());
        }
        if (path.endsWith(".json")) {
            path = path.substring(0, path.length() - 5);
        }
        ResourceLocation id = ResourceLocation.tryBuild(namespace, path);
        if (id == null) {
            throw new IllegalArgumentException("Cannot infer valid action ID from file key: " + fileKey);
        }
        return id;
    }

    private static ResourceLocation parseResourceLocation(String raw, String ctx) {
        ResourceLocation id = raw.indexOf(':') >= 0
                ? ResourceLocation.tryParse(raw)
                : ResourceLocation.tryBuild(AkaishiMod.MOD_ID, raw);
        if (id == null) {
            throw new IllegalArgumentException(ctx + ": invalid ResourceLocation '" + raw + "'");
        }
        return id;
    }

    private static void checkAllowedKeys(JsonObject obj, Set<String> allowed, String ctx) {
        for (String key : obj.keySet()) {
            if (!allowed.contains(key)) {
                throw new IllegalArgumentException(ctx + ": unknown field '" + key + "'");
            }
        }
    }

    private static String requireString(JsonObject obj, String key, String ctx) {
        JsonElement el = obj.get(key);
        if (el == null || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException(ctx + "." + key + ": expected string");
        }
        String value = el.getAsString();
        if (value.isBlank()) {
            throw new IllegalArgumentException(ctx + "." + key + ": must not be blank");
        }
        return value;
    }

    private static int requireInt(JsonObject obj, String key, String ctx) {
        JsonElement el = obj.get(key);
        if (el == null || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException(ctx + "." + key + ": expected integer");
        }
        double d = el.getAsDouble();
        if (!Double.isFinite(d) || d != Math.rint(d) || d < Integer.MIN_VALUE || d > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(ctx + "." + key + ": expected integer, got " + d);
        }
        return (int) d;
    }

    private static int optionalInt(JsonObject obj, String key, int fallback, String ctx) {
        return obj.has(key) ? requireInt(obj, key, ctx) : fallback;
    }

    private static float optionalFloat(JsonObject obj, String key, float fallback, String ctx) {
        if (!obj.has(key)) return fallback;
        JsonElement el = obj.get(key);
        if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException(ctx + "." + key + ": expected number");
        }
        float v = el.getAsFloat();
        if (!Float.isFinite(v)) {
            throw new IllegalArgumentException(ctx + "." + key + ": expected finite number");
        }
        return v;
    }

    private static int optionalColor(JsonObject obj, String key, int fallback, String ctx) {
        if (!obj.has(key)) return fallback;
        JsonElement el = obj.get(key);
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
            String hex = el.getAsString();
            if (!HEX_COLOR.matcher(hex).matches()) {
                throw new IllegalArgumentException(ctx + "." + key + ": expected #RRGGBB hex color, got '" + hex + "'");
            }
            return Integer.parseInt(hex.substring(1), 16);
        }
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber()) {
            int val = requireInt(obj, key, ctx);
            if (val < -1 || val > 0xFFFFFF) {
                throw new IllegalArgumentException(ctx + "." + key + ": color int out of range [-1, 0xFFFFFF]");
            }
            return val;
        }
        throw new IllegalArgumentException(ctx + "." + key + ": expected #RRGGBB string or int");
    }

    private static <E extends Enum<E>> E parseEnum(String raw, Class<E> type, String ctx) {
        try {
            return Enum.valueOf(type, raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException(ctx + ": invalid " + type.getSimpleName() + " '" + raw + "'");
        }
    }

    private static <E extends Enum<E>> E optionalEnum(JsonObject obj, String key, Class<E> type, E fallback, String ctx) {
        return obj.has(key) ? parseEnum(requireString(obj, key, ctx), type, ctx + "." + key) : fallback;
    }

    private static String computeBatchDigest(Map<String, byte[]> files) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (var entry : files.entrySet()) {
                md.update(entry.getKey().getBytes(StandardCharsets.UTF_8));
                md.update((byte) 0);
                md.update(entry.getValue());
                md.update((byte) 0);
            }
            return toHex(md.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            return toHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String toHex(byte[] digest) {
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static byte[] gunzipBounded(byte[] compressed, int maxBytes) {
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed));
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int total = 0;
            int read;
            while ((read = gzip.read(buf)) >= 0) {
                total += read;
                if (total > maxBytes) {
                    throw new IllegalArgumentException("ActionCue sync payload exceeded decompressed cap (" + maxBytes + ")");
                }
                out.write(buf, 0, read);
            }
            return out.toByteArray();
        } catch (IOException failure) {
            throw new IllegalArgumentException("Failed to gunzip ActionCue sync payload: " + failure.getMessage(), failure);
        }
    }
}
