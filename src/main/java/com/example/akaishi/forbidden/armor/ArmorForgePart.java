package com.example.akaishi.forbidden.armor;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** 22 件锻造护甲部件声明（从 {@code data/forbidden_hex/engine/forge_parts.json} 加载；延迟绑定 {@link TagKey} 以保证离线安全）。 */
public enum ArmorForgePart implements ForgeAssemblyPart {
    LINING, HEAVY_THREAD, HELM_SHELL, FACE_GUARD, CHEST_MAIN, CHEST_SECONDARY, METAL_FASTENER,
    REINFORCED_SOLE, STITCH_BUNDLE, HEAVY_LEG_PLATE, HEAVY_KNEE_GUARD, HEAVY_BOOT_SHELL,
    LIGHT_CAP, LIGHT_CHEST_PLATE, LIGHT_CHEST_WEAVE, LIGHT_LEG_PANEL, LIGHT_KNEE_GUARD, LIGHT_BOOT_UPPER,
    ROBE_HOOD_PANEL, ROBE_BODY_PANEL, ROBE_HEM_PANEL, ROBE_BOOT_UPPER;

    private static final String MATERIAL = "Material";
    private static final String ACTIVATED = "MaterialActivated";
    private static final Map<ArmorForgePart, ForgePartTable.Spec> SPECS =
            ForgePartTable.byEnum(ForgePartTable.Domain.ARMOR, ArmorForgePart.class);

    private static final class TagHolder {
        private static final Map<ArmorForgePart, TagKey<Item>> TAGS = build();

        private static Map<ArmorForgePart, TagKey<Item>> build() {
            EnumMap<ArmorForgePart, TagKey<Item>> map = new EnumMap<>(ArmorForgePart.class);
            for (ArmorForgePart part : values()) {
                map.put(part, TagKey.create(Registries.ITEM, part.materialTagId()));
            }
            return Map.copyOf(map);
        }
    }

    private RegistrySupplier<Item> item;
    private RegistrySupplier<Item> template;

    static void register(Registrar<Item> items) {
        for (ArmorForgePart part : values()) {
            part.template = items.register(new ResourceLocation(AkaishiMod.MOD_ID, "armor_part_template_" + part.id()),
                    () -> new Item(new Item.Properties().stacksTo(1)) {
                        @Override
                        public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                                    TooltipFlag flag) {
                            tooltip.add(Component.translatable("gui.forbidden_hex.armor_forge.fabrication.batch",
                                    part.inputCount(), part.outputCount()));
                            part.listUses(tooltip);
                        }
                    });
            part.item = items.register(new ResourceLocation(AkaishiMod.MOD_ID, "armor_part_" + part.id()),
                    () -> new Item(new Item.Properties()) {
                        @Override
                        public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                                    TooltipFlag flag) {
                            ItemStack material = part.material(stack);
                            if (!material.isEmpty()) {
                                tooltip.add(Component.translatable("item.forbidden_hex.armor_part.material",
                                        material.getHoverName()));
                            }
                            part.listUses(tooltip);
                        }
                    });
        }
    }

    private void listUses(List<Component> tooltip) {
        for (ForgeAssembly recipe : ForgeAssembly.all()) {
            int count = recipe.requirements().stream().filter(required -> required.part() == this)
                    .mapToInt(ForgeAssembly.Requirement::count).sum();
            if (count > 0) tooltip.add(Component.translatable("gui.forbidden_hex.armor_forge.assembly.used_in",
                    recipe.preview().getHoverName(), count));
        }
    }

    public Item item() { return item.get(); }
    public Item template() { return template.get(); }
    public boolean matches(ItemStack stack) { return stack.is(item()); }
    public String id() { return SPECS.get(this).id(); }
    public int inputCount() { return ForgePartTable.require(ForgePartTable.Domain.ARMOR, name()).inputCount(); }
    public int outputCount() { return ForgePartTable.require(ForgePartTable.Domain.ARMOR, name()).outputCount(); }
    public ResourceLocation materialTagId() { return SPECS.get(this).materialTagId(); }

    @Override public Component materialHint() {
        return Component.translatable("gui.forbidden_hex.armor_forge.fabrication.material."
                + materialTagId().getPath().substring("materials/".length()), inputCount());
    }

    public boolean acceptsMaterial(ItemStack material) {
        return ArmorForgeRules.validMaterial(material, TagHolder.TAGS.get(this), 1);
    }

    public ItemStack craft(ItemStack material) {
        if (!ArmorForgeRules.validMaterial(material, TagHolder.TAGS.get(this), inputCount())) return ItemStack.EMPTY;
        ItemStack result = new ItemStack(item(), outputCount());
        result.getOrCreateTag().putString(MATERIAL, BuiltInRegistries.ITEM.getKey(material.getItem()).toString());
        if (FamiliarMaterialItems.isActivated(material)) result.getOrCreateTag().putBoolean(ACTIVATED, true);
        return result;
    }

    public ItemStack material(ItemStack stack) {
        if (!stack.is(item()) || stack.getTag() == null || !stack.getTag().contains(MATERIAL, Tag.TAG_STRING)) {
            return ItemStack.EMPTY;
        }
        ItemStack raw = rawMaterial(stack.getTag().getString(MATERIAL));
        if (raw.isEmpty()) return ItemStack.EMPTY;
        return stack.getTag().getBoolean(ACTIVATED) ? FamiliarMaterialItems.activatedCopy(raw) : raw;
    }

    ItemStack rawMaterial(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        if (key == null) return ItemStack.EMPTY;
        ItemStack raw = BuiltInRegistries.ITEM.getOptional(key).map(ItemStack::new).orElse(ItemStack.EMPTY);
        return acceptsMaterial(raw) ? raw : ItemStack.EMPTY;
    }

    @Nullable
    public static ArmorForgePart forTemplate(ItemStack stack) {
        if (stack.getCount() != 1) return null;
        for (ArmorForgePart part : values()) {
            if (stack.is(part.template())) return part;
        }
        return null;
    }
}
