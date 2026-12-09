package com.example.akaishi.forbidden.equipment;

import com.example.akaishi.forbidden.material.MaterialCatalog;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Built-in equipment tuning shared by the client preview and server settlement. */
public final class EquipmentBalance {
    private static final JsonObject DATA = load();
    private static final double MULTIPLIER = DATA.get("equipmentOutputMultiplier").getAsDouble();
    private static final double BASIC_MATERIAL_SCALE = DATA.get("basicMaterialOutputMultiplier").getAsDouble() / MULTIPLIER;
    private static final double DURABILITY_BASE_OUTPUT = DATA.get("durabilityBaseOutputMultiplier").getAsDouble();
    private static final int DURABILITY_SCALE = DATA.get("durabilityMultiplier").getAsInt();

    private EquipmentBalance() { }

    /** Shared read-only table. */
    public static JsonObject table(String key) {
        return DATA.getAsJsonObject(key);
    }

    /** Look up an actual registered ingredient; activated refers to the stack activation flag. */
    @Nullable
    public static JsonObject material(String materialId, boolean activated) {
        if (materialId == null) return null;
        ResourceLocation id = ResourceLocation.tryParse(materialId);
        if (id == null || !id.toString().equals(materialId)) return null;
        var family = MaterialCatalog.familyForItem(id);
        var materials = table("materials");
        if (family != null) {
            if (family.activated() && activated) return null;
            var identity = MaterialCatalog.identityForItem(id, family.activated() || activated);
            if (identity == null) return null;
            return materials.getAsJsonObject(id.getPath() + (identity.parentId() != null ? "+" : ""));
        }
        if (activated) return null;
        if ("forbidden_hex:ember_iron_ingot".equals(materialId)) return materials.getAsJsonObject("ember_iron_ingot");
        if ("minecraft:bone".equals(materialId) || "minecraft:bone_block".equals(materialId)) {
            return materials.getAsJsonObject(materialId);
        }
        return BuiltInRegistries.ITEM.getHolder(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.ITEM, id))
                .filter(holder -> holder.is(ItemTags.PLANKS)).isPresent()
                ? materials.getAsJsonObject("#minecraft:planks") : null;
    }

    public static double boost(double value) {
        return value > 0 ? value * MULTIPLIER : value;
    }

    /** Normalize the basic-tier bonus before the common output multiplier and final caps. */
    public static double materialContribution(JsonObject material, double value) {
        return value > 0 && "basic".equals(material.get("tier").getAsString()) ? value * BASIC_MATERIAL_SCALE : value;
    }

    /** The previous panel rounded the maximum before the new durability multiplier applies. */
    public static int maxDurability(double baseOutput) {
        return Math.toIntExact(Math.round(baseOutput * DURABILITY_BASE_OUTPUT) * DURABILITY_SCALE);
    }

    private static JsonObject load() {
        String path = "/data/forbidden_hex/materials/equipment_balance.json";
        try (var input = EquipmentBalance.class.getResourceAsStream(path)) {
            if (input == null) throw new IllegalStateException("Missing " + path);
            return JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load " + path, e);
        }
    }
}
