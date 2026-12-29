package com.example.akaishi.forbidden.brewing;

import com.example.akaishi.forbidden.engine.ReloadableEngineRegistry;
import com.example.akaishi.forbidden.engine.ReloadableEngineTable;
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

    private static volatile List<BrewingModifier> defaults;
    private static final ReloadableEngineTable<List<Spec>> TABLE = ReloadableEngineRegistry.register(
            "brewing_modifiers", "brewing_modifiers.json",
            ReloadableEngineTable.SyncMode.SERVER_AND_CLIENT, true,
            (bytes, strict) -> StartupTable.parse("brewing_modifiers.json", bytes,
                    strict ? EXPECTED_MODIFIERS : StartupTable.OPEN_COUNT, BrewingModifiers::decodeSpec),
            List::size,
            ignored -> defaults = null);

    private BrewingModifiers() { }

    /** 离线安全的纯数据规格列表（不触发 Minecraft 注册表 Bootstrap；热重载/同步后实时生效）。 */
    public static List<Spec> loadSpecs() {
        return TABLE.get();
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
        List<BrewingModifier> cached = defaults;
        if (cached == null) {
            List<Spec> specs = TABLE.get();
            List<BrewingModifier> entries = new ArrayList<>(specs.size());
            for (Spec spec : specs) {
                Item item = BuiltInRegistries.ITEM.getOptional(spec.itemId())
                        .orElseThrow(() -> new IllegalStateException("Unknown brewing modifier item " + spec.itemId()));
                entries.add(new BrewingModifier(ingredient(item), spec.kind(), spec.value(), spec.delivery(), List.of()));
            }
            cached = List.copyOf(entries);
            defaults = cached;
        }
        return cached;
    }

    private static BrewingIngredient ingredient(Item item) {
        return new BrewingIngredient(Ingredient.of(item), new CompoundTag());
    }
}
