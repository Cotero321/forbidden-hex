package com.example.akaishi.forbidden.armor;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.ForbiddenItemTags;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public enum ArmorForgePart implements ForgeFabrication {
    LINING("lining", ForbiddenItemTags.MATERIAL_LEATHERS, 1, 2),
    HEAVY_THREAD("heavy_thread_bundle", ForbiddenItemTags.MATERIAL_THREADS, 1, 1),
    HELM_SHELL("heavy_helm_shell", ForbiddenItemTags.MATERIAL_METALS, 1, 1),
    FACE_GUARD("heavy_face_guard", ForbiddenItemTags.MATERIAL_METALS, 1, 1),
    CHEST_MAIN("heavy_chest_main", ForbiddenItemTags.MATERIAL_METALS, 2, 1),
    CHEST_SECONDARY("heavy_chest_secondary", ForbiddenItemTags.MATERIAL_METALS, 1, 1),
    METAL_FASTENER("metal_fastener", ForbiddenItemTags.MATERIAL_METALS, 1, 2),
    REINFORCED_SOLE("reinforced_sole", ForbiddenItemTags.MATERIAL_LEATHERS, 1, 2),
    STITCH_BUNDLE("stitch_bundle", ForbiddenItemTags.MATERIAL_THREADS, 1, 2),
    HEAVY_LEG_PLATE("heavy_leg_plate", ForbiddenItemTags.MATERIAL_METALS, 2, 2),
    HEAVY_KNEE_GUARD("heavy_knee_guard", ForbiddenItemTags.MATERIAL_METALS, 2, 2),
    HEAVY_BOOT_SHELL("heavy_boot_shell", ForbiddenItemTags.MATERIAL_METALS, 1, 2),
    LIGHT_CAP("light_cap", ForbiddenItemTags.MATERIAL_LEATHERS, 1, 1),
    LIGHT_CHEST_PLATE("light_chest_plate", ForbiddenItemTags.MATERIAL_METALS, 3, 2),
    LIGHT_CHEST_WEAVE("light_chest_weave", ForbiddenItemTags.MATERIAL_SILKS, 2, 1),
    LIGHT_LEG_PANEL("light_leg_panel", ForbiddenItemTags.MATERIAL_SILKS, 3, 2),
    LIGHT_KNEE_GUARD("light_knee_guard", ForbiddenItemTags.MATERIAL_METALS, 1, 2),
    LIGHT_BOOT_UPPER("light_boot_upper", ForbiddenItemTags.MATERIAL_LEATHERS, 1, 2),
    ROBE_HOOD_PANEL("robe_hood_panel", ForbiddenItemTags.MATERIAL_SILKS, 1, 1),
    ROBE_BODY_PANEL("robe_body_panel", ForbiddenItemTags.MATERIAL_SILKS, 4, 2),
    ROBE_HEM_PANEL("robe_hem_panel", ForbiddenItemTags.MATERIAL_SILKS, 3, 2),
    ROBE_BOOT_UPPER("robe_boot_upper", ForbiddenItemTags.MATERIAL_SILKS, 2, 2);

    private static final String MATERIAL = "Material";
    private static final String ACTIVATED = "MaterialActivated";
    private final String id;
    private final TagKey<Item> materialTag;
    private final int inputCount;
    private final int outputCount;
    private RegistrySupplier<Item> item;
    private RegistrySupplier<Item> template;

    ArmorForgePart(String id, TagKey<Item> materialTag, int inputCount, int outputCount) {
        this.id = id;
        this.materialTag = materialTag;
        this.inputCount = inputCount;
        this.outputCount = outputCount;
    }

    static void register(Registrar<Item> items) {
        for (ArmorForgePart part : values()) {
            part.template = items.register(new ResourceLocation(AkaishiMod.MOD_ID, "armor_part_template_" + part.id),
                    () -> new Item(new Item.Properties().stacksTo(1)) {
                        @Override
                        public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                                    TooltipFlag flag) {
                            tooltip.add(Component.translatable("gui.forbidden_hex.armor_forge.fabrication.batch",
                                    part.inputCount(), part.outputCount()));
                            part.listUses(tooltip);
                        }
                    });
            part.item = items.register(new ResourceLocation(AkaishiMod.MOD_ID, "armor_part_" + part.id),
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
        for (ArmorForgeAssembly recipe : ArmorForgeAssembly.values()) {
            int count = recipe.requirements().stream().filter(required -> required.part() == this)
                    .mapToInt(ArmorForgeAssembly.Requirement::count).sum();
            if (count > 0) tooltip.add(Component.translatable("gui.forbidden_hex.armor_forge.assembly.used_in",
                    recipe.preview().getHoverName(), count));
        }
    }

    public Item item() { return item.get(); }
    public Item template() { return template.get(); }
    boolean matches(ItemStack stack) { return stack.is(item()); }
    public String id() { return id; }
    public int inputCount() { return inputCount; }
    public int outputCount() { return outputCount; }
    public ResourceLocation materialTagId() { return materialTag.location(); }

    @Override public Component materialHint() {
        return Component.translatable("gui.forbidden_hex.armor_forge.fabrication.material."
                + materialTagId().getPath().substring("materials/".length()), inputCount);
    }

    public boolean acceptsMaterial(ItemStack material) {
        return ArmorForgeRules.validMaterial(material, materialTag, 1);
    }

    public ItemStack craft(ItemStack material) {
        if (!ArmorForgeRules.validMaterial(material, materialTag, inputCount)) return ItemStack.EMPTY;
        ItemStack result = new ItemStack(item(), outputCount);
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
