package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.engine.StartupTable;
import net.minecraft.resources.ResourceLocation;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 27 件锻造部件（22 护甲部件 + 5 武器部件）的离线安全声明加载器
 * （从 {@code data/forbidden_hex/engine/forge_parts.json} 加载，不触发 Minecraft 注册表 Bootstrap）。
 */
public final class ForgePartTable {
    public static final int EXPECTED_PARTS = 27;

    public enum Domain { ARMOR, WEAPON }

    public record Spec(String id, Domain domain, String enumName, ResourceLocation materialTagId,
                       int inputCount, int outputCount) {}

    private static final List<Spec> ALL = StartupTable.load("forge_parts.json", EXPECTED_PARTS, ForgePartTable::decode);

    private ForgePartTable() {}

    public static List<Spec> all() {
        return ALL;
    }

    public static <E extends Enum<E>> Map<E, Spec> byEnum(Domain domain, Class<E> enumType) {
        EnumMap<E, Spec> map = new EnumMap<>(enumType);
        for (Spec spec : ALL) {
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
