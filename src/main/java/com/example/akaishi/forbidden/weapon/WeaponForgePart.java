package com.example.akaishi.forbidden.weapon;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.ForbiddenItemTags;
import com.example.akaishi.forbidden.armor.ForgeAssemblyPart;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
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

/** Reusable templates; crafting returns a batch without mutating its input or template. */
public enum WeaponForgePart implements ForgeAssemblyPart {
    STRAIGHT_BLADE("straight_blade", ForbiddenItemTags.MATERIAL_METALS, 3, 1),
    SPEARHEAD("spearhead", ForbiddenItemTags.MATERIAL_METALS, 2, 1),
    HAMMER_HEAD("hammer_head", ForbiddenItemTags.MATERIAL_METALS, 5, 1),
    SHORT_GRIP("short_grip", WeaponForgeMaterials.HANDLES, 1, 2),
    LONG_HAFT("long_haft", WeaponForgeMaterials.HANDLES, 2, 1);

    public static final String DATA_VERSION = "WeaponPartDataVersion";
    public static final String PART_TYPE = "WeaponPartType";
    public static final int VERSION = 1;
    private final String id;
    private final TagKey<Item> materialTag;
    private final int inputCount;
    private final int outputCount;
    private RegistrySupplier<Item> item;
    private RegistrySupplier<Item> template;

    WeaponForgePart(String id, TagKey<Item> materialTag, int inputCount, int outputCount) {
        this.id = id;
        this.materialTag = materialTag;
        this.inputCount = inputCount;
        this.outputCount = outputCount;
    }

    static void register(Registrar<Item> items) {
        for (WeaponForgePart part : values()) {
            part.template = items.register(new ResourceLocation(AkaishiMod.MOD_ID, "weapon_part_template_" + part.id),
                    () -> new Item(new Item.Properties().stacksTo(1)) {
                        @Override
                        public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                                    TooltipFlag flag) {
                            tooltip.add(Component.translatable("gui.forbidden_hex.armor_forge.fabrication.batch",
                                    part.inputCount(), part.outputCount()));
                            part.listUses(tooltip);
                        }
                    });
            part.item = items.register(new ResourceLocation(AkaishiMod.MOD_ID, "weapon_part_" + part.id),
                    () -> new Item(new Item.Properties()) {
                        @Override
                        public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                                    TooltipFlag flag) {
                            ItemStack material = part.material(stack);
                            tooltip.add(material.isEmpty()
                                    ? Component.translatable("tooltip.forbidden_hex.weapon.invalid_material")
                                    : Component.translatable("item.forbidden_hex.armor_part.material",
                                            WeaponForgeMaterials.materialName(material)));
                            part.listUses(tooltip);
                        }
                    });
        }
    }

    private void listUses(List<Component> tooltip) {
        for (WeaponForgeAssembly recipe : WeaponForgeAssembly.values()) {
            int count = recipe.requirements().stream().filter(required -> required.part() == this)
                    .mapToInt(WeaponForgeAssembly.Requirement::count).sum();
            if (count > 0) tooltip.add(Component.translatable("gui.forbidden_hex.armor_forge.assembly.used_in",
                    recipe.preview().getHoverName(), count));
        }
    }

    public String id() { return id; }
    @Override public Item item() { return item.get(); }
    public Item template() { return template.get(); }
    public ResourceLocation materialTagId() { return materialTag.location(); }
    TagKey<Item> materialTag() { return materialTag; }
    @Override public int inputCount() { return inputCount; }
    @Override public int outputCount() { return outputCount; }

    @Override
    public Component materialHint() {
        return Component.translatable(materialTag.equals(WeaponForgeMaterials.HANDLES)
                ? "gui.forbidden_hex.weapon_forge.fabrication.material.handles"
                : "gui.forbidden_hex.armor_forge.fabrication.material.metals", inputCount);
    }

    @Override
    public boolean acceptsMaterial(ItemStack material) {
        return !WeaponForgeMaterials.fromStack(material, materialTag).isEmpty();
    }

    @Override
    public ItemStack craft(ItemStack material) {
        if (material == null || material.getCount() < inputCount) return ItemStack.EMPTY;
        ItemStack canonical = WeaponForgeMaterials.fromStack(material, materialTag);
        if (canonical.isEmpty()) return ItemStack.EMPTY;
        ItemStack result = new ItemStack(item(), outputCount);
        CompoundTag tag = result.getOrCreateTag();
        tag.putInt(DATA_VERSION, VERSION);
        tag.putString(PART_TYPE, id);
        tag.putString(WeaponForgeMaterials.MATERIAL, BuiltInRegistries.ITEM.getKey(canonical.getItem()).toString());
        tag.putBoolean(WeaponForgeMaterials.ACTIVATED, FamiliarMaterialItems.isActivated(canonical));
        return result;
    }

    @Override
    public ItemStack material(ItemStack partStack) {
        if (partStack == null || partStack.isEmpty() || !matches(partStack) || partStack.getTag() == null) {
            return ItemStack.EMPTY;
        }
        CompoundTag tag = partStack.getTag();
        if (!tag.contains(DATA_VERSION, Tag.TAG_INT) || tag.getInt(DATA_VERSION) != VERSION
                || !tag.contains(PART_TYPE, Tag.TAG_STRING) || !id.equals(tag.getString(PART_TYPE))
                || !tag.contains(WeaponForgeMaterials.MATERIAL, Tag.TAG_STRING)
                || !WeaponForgeMaterials.validBoolean(tag, WeaponForgeMaterials.ACTIVATED, true)) return ItemStack.EMPTY;
        return WeaponForgeMaterials.resolve(tag.getString(WeaponForgeMaterials.MATERIAL),
                tag.getBoolean(WeaponForgeMaterials.ACTIVATED), materialTag);
    }

    @Nullable
    public static WeaponForgePart forTemplate(ItemStack stack) {
        if (stack == null || stack.isEmpty() || stack.getCount() != 1) return null;
        for (WeaponForgePart part : values()) if (part.template != null && stack.is(part.template())) return part;
        return null;
    }

    @Nullable
    public static WeaponForgePart forPart(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        for (WeaponForgePart part : values()) if (part.item != null && stack.is(part.item())) return part;
        return null;
    }
}
