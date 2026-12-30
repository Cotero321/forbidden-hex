package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.engine.ReloadableEngineRegistry;
import com.example.akaishi.forbidden.engine.ReloadableEngineTable;
import com.example.akaishi.forbidden.engine.StartupTable;
import net.minecraft.resources.ResourceLocation;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 27 件锻造部件（22 护甲部件 + 5 武器部件）的离线安全双轨声明加载器
 * （从 {@code data/forbidden_hex/engine/forge_parts.json} 加载，支持定键热重载批次消耗 {@code input_count} 与产出 {@code output_count}）。
 */
public final class ForgePartTable {
    public static final int EXPECTED_PARTS = 27;

    public enum Domain { ARMOR, WEAPON }

    public record Spec(String id, Domain domain, String enumName, ResourceLocation materialTagId,
                       int inputCount, int outputCount) {}

    private record Identity(String id, Domain domain, String enumName, ResourceLocation materialTagId) {}

    private record Snapshot(List<Spec> all, Map<String, Spec> byKey) {}

    private static volatile Map<String, Identity> builtinIdentities;

    private static final ReloadableEngineTable<Snapshot> TABLE = ReloadableEngineRegistry.register(
            "forge_parts", "forge_parts.json",
            ReloadableEngineTable.SyncMode.SERVER_AND_CLIENT, false,
            (bytes, strict) -> buildSnapshot(StartupTable.parse("forge_parts.json", bytes,
                    EXPECTED_PARTS, ForgePartTable::decode), strict),
            snap -> snap.all().size(), null);

    private ForgePartTable() {}

    private static String key(Domain domain, String enumName) {
        return domain.name() + ":" + enumName;
    }

    private static Snapshot buildSnapshot(List<Spec> specs, boolean strict) {
        Map<String, Spec> byKey = new LinkedHashMap<>();
        Map<String, Identity> identities = new LinkedHashMap<>();
        for (Spec spec : specs) {
            String k = key(spec.domain(), spec.enumName());
            if (byKey.putIfAbsent(k, spec) != null) {
                throw new IllegalArgumentException("Duplicate forge part key " + k + " in forge_parts.json");
            }
            identities.put(k, new Identity(spec.id(), spec.domain(), spec.enumName(), spec.materialTagId()));
        }
        if (strict) {
            builtinIdentities = Map.copyOf(identities);
        } else if (builtinIdentities != null && !identities.equals(builtinIdentities)) {
            throw new IllegalArgumentException("forge_parts.json override must keep exact 27 built-in part IDs, domains, enum names, and material tags");
        }
        return new Snapshot(List.copyOf(specs), Map.copyOf(byKey));
    }

    public static List<Spec> all() {
        return TABLE.get().all();
    }

    /** 热路径按域与枚举名读取最新部件规格（单次 volatile 读，用于热重载 {@code inputCount}/{@code outputCount}）。 */
    public static Spec require(Domain domain, String enumName) {
        Spec spec = TABLE.get().byKey().get(key(domain, enumName));
        if (spec == null) {
            throw new IllegalStateException("Missing forge part spec for " + domain + ":" + enumName);
        }
        return spec;
    }

    public static <E extends Enum<E>> Map<E, Spec> byEnum(Domain domain, Class<E> enumType) {
        EnumMap<E, Spec> map = new EnumMap<>(enumType);
        for (Spec spec : TABLE.get().all()) {
            if (spec.domain() != domain) continue;
            E constant;
            try {
                constant = Enum.valueOf(enumType, spec.enumName());
            } catch (IllegalArgumentException invalid) {
                throw new IllegalStateException("Unknown " + enumType.getSimpleName() + " constant " + spec.enumName()
                        + " in forge_parts.json");
            }
            if (map.putIfAbsent(constant, spec) != null) {
                throw new IllegalStateException("Duplicate enum_name " + spec.enumName() + " in forge_parts.json");
            }
        }
        E[] constants = enumType.getEnumConstants();
        if (map.size() != constants.length) {
            throw new IllegalStateException("Expected " + constants.length + " " + domain
                    + " parts in forge_parts.json, found " + map.size());
        }
        return Map.copyOf(map);
    }

    private static Spec decode(StartupTable.Row row) {
        String id = row.id();
        Domain domain = row.choice("domain", Domain.class);
        String enumName = row.text("enum_name");
        ResourceLocation tagId = row.location("material_tag");
        if (!tagId.getNamespace().equals("forbidden_hex") || !tagId.getPath().startsWith("materials/")) {
            throw row.invalid("material_tag", "expected forbidden_hex:materials/* tag, got " + tagId);
        }
        int inputCount = row.count("input_count", 64);
        int outputCount = row.count("output_count", 64);
        return new Spec(id, domain, enumName, tagId, inputCount, outputCount);
    }
}
