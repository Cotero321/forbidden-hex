package com.example.akaishi.forbidden.brewing;

import com.example.akaishi.forbidden.engine.StartupTable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.ArrayList;
import java.util.List;

/** 默认酿造修饰剂表（从 {@code data/forbidden_hex/engine/brewing_modifiers.json} 加载，离线可校验，运行期延迟绑定注册物品）。 */
public final class BrewingModifiers {
    private static final int EXPECTED_MODIFIERS = 20;

    public record Spec(ResourceLocation itemId, BrewingModifier.Kind kind, int value,
                       BrewingPotionData.Delivery delivery) {}

    private static final List<Spec> SPECS = StartupTable.load("brewing_modifiers.json", EXPECTED_MODIFIERS,
            BrewingModifiers::decodeSpec);
    private static List<BrewingModifier> defaults;

    private BrewingModifiers() { }

    /** 离线安全的纯数据规格列表（不触发 Minecraft 注册表 Bootstrap）。 */
    public static List<Spec> loadSpecs() {
        return SPECS;
    }

    private static Spec decodeSpec(StartupTable.Row row) {
        ResourceLocation itemId = row.location("id");
        BrewingModifier.Kind kind = row.choice("kind", BrewingModifier.Kind.class);
        return switch (kind) {
            case CAPACITY -> new Spec(itemId, kind, row.count("value", 4), BrewingPotionData.Delivery.DRINK);
            case DURATION -> {
                int v = row.count("value", BrewingPotionData.MAX_DURATION);
                if (v < 2) throw row.invalid("value", "duration modifier requires value >= 2");
                yield new Spec(itemId, kind, v, BrewingPotionData.Delivery.DRINK);
            }
            case STRENGTH -> {
                int v = row.count("value", BrewingPotionData.MAX_STRENGTH);
                if (v < 2) throw row.invalid("value", "strength modifier requires value >= 2");
                yield new Spec(itemId, kind, v, BrewingPotionData.Delivery.DRINK);
            }
            case DELIVERY -> {
                BrewingPotionData.Delivery delivery = row.choice("delivery", BrewingPotionData.Delivery.class);
                if (delivery == BrewingPotionData.Delivery.DRINK) {
                    throw row.invalid("delivery", "delivery modifier cannot target DRINK");
                }
                yield new Spec(itemId, kind, 0, delivery);
            }
            case HIDE_PARTICLES, PRESSURE_PLATES ->
                    new Spec(itemId, kind, 0, BrewingPotionData.Delivery.DRINK);
        };
    }

    public static List<BrewingModifier> defaults() {
        if (defaults == null) {
            List<BrewingModifier> entries = new ArrayList<>(SPECS.size());
            for (Spec spec : SPECS) {
                Item item = BuiltInRegistries.ITEM.getOptional(spec.itemId())
                        .orElseThrow(() -> new IllegalStateException("Unknown brewing modifier item " + spec.itemId()));
                entries.add(new BrewingModifier(ingredient(item), spec.kind(), spec.value(), spec.delivery(), List.of()));
            }
            defaults = List.copyOf(entries);
        }
        return defaults;
    }

    private static BrewingIngredient ingredient(Item item) {
        return new BrewingIngredient(Ingredient.of(item), new CompoundTag());
    }
}
