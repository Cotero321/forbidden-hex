package com.example.akaishi.forbidden.engine;

import com.example.akaishi.forbidden.altar.SourceAltarRules;
import com.example.akaishi.forbidden.armor.ArmorMaterialStats;
import com.example.akaishi.forbidden.armor.ForgePartTable;
import com.example.akaishi.forbidden.brewing.BrewingEffectType;
import com.example.akaishi.forbidden.brewing.BrewingFumes;
import com.example.akaishi.forbidden.brewing.BrewingModifiers;
import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import com.example.akaishi.forbidden.magic.table.MagicDeliveryTable;
import com.example.akaishi.forbidden.magic.table.MagicEffectTable;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.nether.ecology.RemnantTrades;
import com.example.akaishi.forbidden.sanity.SanityCogCurve;
import com.example.akaishi.forbidden.sanity.content.SanityBuiltinFood;
import com.example.akaishi.forbidden.wand.WandPartCatalog;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * 可重载引擎声明表注册中心、事务性重载器与 GZIP 同步编解码器（纯公共代码，离线可测）。
 */
public final class ReloadableEngineRegistry {
    /** 全量 19 张内置引擎表清单，供 {@code /fh_engine tables} 统一展示双轨状态。 */
    public static final List<String> ALL_ENGINE_TABLE_FILES = List.of(
            "magic_deliveries.json", "magic_inks.json", "magic_effects.json",
            "armor_materials.json", "armor_assemblies.json", "weapon_assemblies.json",
            "ritual_diagram_bindings.json", "ancient_spells.json", "brewing_effects.json",
            "familiar_skills.json", "wand_parts.json", "rework_words.json", "source_altar_rules.json",
            "brewing_modifiers.json", "brewing_fumes.json", "sanity_food.json", "sanity_cog_curve.json",
            "remnant_trades.json", "forge_parts.json"
    );

    public static final int WIRE_MAGIC = 0x46484554; // "FHET"
    public static final int WIRE_VERSION = 1;
    public static final int MAX_SINGLE_TABLE_BYTES = 512 * 1024;
    public static final int MAX_TOTAL_DECOMPRESSED_BYTES = 2 * 1024 * 1024;
    public static final int MAX_COMPRESSED_BYTES = 1024 * 1024;

    public record ReloadSummary(int total, int overridden, int builtin, int failed) {}

    private record Staged(ReloadableEngineTable<?> table, Object candidate, byte[] bytes, String hash) {}

    private static final Map<String, ReloadableEngineTable<?>> BY_ID = new LinkedHashMap<>();
    private static final Map<String, ReloadableEngineTable<?>> BY_FILE = new LinkedHashMap<>();

    private ReloadableEngineRegistry() {
    }

    /** 触发全部 16 张可重载引擎表（Batch R1 开放表 5 张 + Batch R2/R3 定键表 11 张）的静态注册（100% 离线安全）。 */
    public static void ensureAllRegistered() {
        // Track 2A: open-count tables (5)
        RemnantTrades.loadSpecs();
        SourceAltarRules.environmentEntries();
        BrewingModifiers.loadSpecs();
        SanityBuiltinFood.loadProfiles();
        SanityCogCurve.tierCount();
        // Track 2B: fixed-key balance tables (Batch R2: 6 + Batch R3: 5 = 11)
        ArmorMaterialStats.materialCount();
        AncientSpell.UNDEAD_BANE.price();
        FamiliarBookSkill.TRAIL_CLAW.cost();
        BrewingEffectType.GLOWING.cost();
        WandPartCatalog.all();
        ReworkWordCatalog.all();
        MagicDeliveryTable.size();
        MagicInkTable.size();
        MagicEffectTable.size();
        ForgePartTable.all();
        BrewingFumes.isAllowed(BrewingFumes.EVIL_BREATH);
    }

    public static synchronized <S> ReloadableEngineTable<S> register(
            String id, String file, ReloadableEngineTable.SyncMode syncMode, boolean openCount,
            BiFunction<byte[], Boolean, S> decoder,
            ToIntFunction<S> entryCounter,
            Consumer<S> onApply) {
        if (BY_ID.containsKey(id) || BY_FILE.containsKey(file)) {
            throw new IllegalStateException("Duplicate reloadable engine table: " + id + " (" + file + ")");
        }
        ReloadableEngineTable<S> table = new ReloadableEngineTable<>(
                id, file, syncMode, openCount, decoder, entryCounter, onApply);
        BY_ID.put(id, table);
        BY_FILE.put(file, table);
        return table;
    }

    public static synchronized List<ReloadableEngineTable<?>> all() {
        return List.copyOf(BY_ID.values());
    }

    public static synchronized ReloadableEngineTable<?> byId(String id) {
        return BY_ID.get(id);
    }

    public static synchronized ReloadableEngineTable<?> byFile(String file) {
        return BY_FILE.get(file);
    }

    public static synchronized List<ReloadableEngineTable.Meta> metas() {
        List<ReloadableEngineTable.Meta> out = new ArrayList<>(BY_ID.size());
        for (ReloadableEngineTable<?> table : BY_ID.values()) {
            out.add(table.meta());
        }
        return List.copyOf(out);
    }

    public static int overriddenCount() {
        int count = 0;
        for (ReloadableEngineTable<?> table : all()) {
            if (table.isOverridden()) count++;
        }
        return count;
    }

    public static int syncedCount() {
        int count = 0;
        for (ReloadableEngineTable<?> table : all()) {
            if (table.meta().source() == ReloadableEngineTable.Source.SYNCED) count++;
        }
        return count;
    }

    /**
     * 两阶段事务重载：先解码全部变更表，单表失败仅记录诊断并保持上一有效快照；
     * 未变更（哈希同内置）或缺失的表自动回退内置基线。
     */
    public static synchronized ReloadSummary reloadFromBytes(Map<String, byte[]> filesByName) {
        Objects.requireNonNull(filesByName, "filesByName");
        List<Staged> staged = new ArrayList<>();
        List<ReloadableEngineTable<?>> revertToBuiltin = new ArrayList<>();
        int failed = 0;

        for (ReloadableEngineTable<?> table : BY_ID.values()) {
            byte[] raw = filesByName.get(table.file());
            if (raw == null || raw.length == 0) {
                revertToBuiltin.add(table);
                continue;
            }
            String hash = ReloadableEngineTable.sha256Hex(raw);
            if (hash.equals(table.builtinHash())) {
                revertToBuiltin.add(table);
                continue;
            }
            try {
                Object candidate = table.decodeCandidate(raw);
                staged.add(new Staged(table, candidate, raw, hash));
            } catch (RuntimeException failure) {
                failed++;
                EngineDiagnostics.failure("engine.table", "reload", table.file(),
                        "Keeping previous snapshot: " + failure.getMessage(), failure);
            }
        }

        for (ReloadableEngineTable<?> table : revertToBuiltin) {
            table.resetToBuiltin();
        }
        for (Staged entry : staged) {
            entry.table().commitCandidate(entry.candidate(), entry.bytes(), entry.hash(),
                    ReloadableEngineTable.Source.DATAPACK);
        }

        int overridden = 0;
        int builtin = 0;
        for (ReloadableEngineTable<?> table : BY_ID.values()) {
            if (table.isOverridden()) overridden++;
            else builtin++;
        }
        return new ReloadSummary(BY_ID.size(), overridden, builtin, failed);
    }

    /** 将全部已注册的可重载表恢复至内置基线（停服与客户端断线清理调用）。 */
    public static synchronized void resetAllToBuiltin() {
        for (ReloadableEngineTable<?> table : BY_ID.values()) {
            table.resetToBuiltin();
        }
    }

    /**
     * 编码服务端 S2C 同步载荷（GZIP 压缩）。仅包含 {@code SERVER_AND_CLIENT} 且相对内置已覆写的表；
     * 无覆写时仅编码 count=0 的极简重置帧（~29 字节）。
     */
    public static synchronized byte[] encodeSyncPayload() {
        List<ReloadableEngineTable<?>> dirty = new ArrayList<>();
        for (ReloadableEngineTable<?> table : BY_ID.values()) {
            if (table.syncMode() == ReloadableEngineTable.SyncMode.SERVER_AND_CLIENT && table.isOverridden()) {
                byte[] bytes = table.activeOverrideBytes();
                if (bytes != null) {
                    if (bytes.length > MAX_SINGLE_TABLE_BYTES) {
                        throw new IllegalStateException("Engine table " + table.id()
                                + " exceeds sync size cap: " + bytes.length);
                    }
                    dirty.add(table);
                }
            }
        }
        try (ByteArrayOutputStream rawOut = new ByteArrayOutputStream();
             GZIPOutputStream gzip = new GZIPOutputStream(rawOut);
             DataOutputStream out = new DataOutputStream(gzip)) {
            out.writeInt(WIRE_MAGIC);
            out.writeByte(WIRE_VERSION);
            out.writeInt(dirty.size());
            for (ReloadableEngineTable<?> table : dirty) {
                byte[] bytes = table.activeOverrideBytes();
                out.writeUTF(table.id());
                out.writeInt(bytes.length);
                out.write(bytes);
            }
            out.flush();
            gzip.finish();
            byte[] compressed = rawOut.toByteArray();
            if (compressed.length > MAX_COMPRESSED_BYTES) {
                throw new IllegalStateException("Compressed engine table sync payload exceeds cap: " + compressed.length);
            }
            return compressed;
        } catch (IOException failure) {
            throw new IllegalStateException("Failed to encode engine table sync payload", failure);
        }
    }

    /**
     * 客户端解码并原子应用服务端发来的同步载荷（含流式解压上限防炸弹校验）。
     * 若载荷格式、表 ID、同步权限或 JSON 校验任一失败，抛出异常且不修改任何已生效快照。
     */
    public static synchronized int applySyncPayload(byte[] compressedPayload) {
        if (compressedPayload == null || compressedPayload.length == 0
                || compressedPayload.length > MAX_COMPRESSED_BYTES) {
            throw new IllegalArgumentException("Invalid engine table sync payload size");
        }
        byte[] plain = gunzipBounded(compressedPayload, MAX_TOTAL_DECOMPRESSED_BYTES);
        List<Staged> staged = new ArrayList<>();
        Set<String> seenIds = new LinkedHashSet<>();

        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(plain))) {
            int magic = in.readInt();
            if (magic != WIRE_MAGIC) {
                throw new IllegalArgumentException("Bad engine table sync magic: 0x" + Integer.toHexString(magic));
            }
            int version = in.readUnsignedByte();
            if (version != WIRE_VERSION) {
                throw new IllegalArgumentException("Unsupported engine table sync version: " + version);
            }
            int count = in.readInt();
            if (count < 0 || count > BY_ID.size()) {
                throw new IllegalArgumentException("Invalid engine table sync count: " + count);
            }
            for (int i = 0; i < count; i++) {
                String id = in.readUTF();
                if (!seenIds.add(id)) {
                    throw new IllegalArgumentException("Duplicate engine table id in sync payload: " + id);
                }
                ReloadableEngineTable<?> table = BY_ID.get(id);
                if (table == null) {
                    throw new IllegalArgumentException("Unknown engine table id in sync payload: " + id);
                }
                if (table.syncMode() != ReloadableEngineTable.SyncMode.SERVER_AND_CLIENT) {
                    throw new IllegalArgumentException("Server-only engine table sent to client: " + id);
                }
                int len = in.readInt();
                if (len <= 0 || len > MAX_SINGLE_TABLE_BYTES) {
                    throw new IllegalArgumentException("Invalid table payload length for " + id + ": " + len);
                }
                byte[] jsonBytes = new byte[len];
                in.readFully(jsonBytes);
                Object candidate = table.decodeCandidate(jsonBytes);
                staged.add(new Staged(table, candidate, jsonBytes, ReloadableEngineTable.sha256Hex(jsonBytes)));
            }
            if (in.available() != 0) {
                throw new IllegalArgumentException("Trailing bytes in engine table sync payload: " + in.available());
            }
        } catch (IOException failure) {
            throw new IllegalArgumentException("Corrupted engine table sync payload: " + failure.getMessage(), failure);
        }

        // All tables decoded cleanly -> commit atomically and revert non-overridden sync tables to builtin
        for (ReloadableEngineTable<?> table : BY_ID.values()) {
            if (table.syncMode() == ReloadableEngineTable.SyncMode.SERVER_AND_CLIENT
                    && !seenIds.contains(table.id())) {
                table.resetToBuiltin();
            }
        }
        for (Staged entry : staged) {
            entry.table().commitCandidate(entry.candidate(), entry.bytes(), entry.hash(),
                    ReloadableEngineTable.Source.SYNCED);
        }
        return staged.size();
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
                    throw new IllegalArgumentException("Engine table sync payload exceeded decompressed cap (" + maxBytes + ")");
                }
                out.write(buf, 0, read);
            }
            return out.toByteArray();
        } catch (IOException failure) {
            throw new IllegalArgumentException("Failed to decompress engine table sync payload: " + failure.getMessage(), failure);
        }
    }
}
