package com.example.akaishi.forbidden.weapon;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.armor.ForgeAssemblyPart;
import com.example.akaishi.forbidden.armor.ForgePartTable;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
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

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** 5 件锻造武器部件声明（从 {@code data/forbidden_hex/engine/forge_parts.json} 加载；延迟绑定 {@link TagKey} 以保证离线安全）。 */
public enum WeaponForgePart implements ForgeAssemblyPart {
    STRAIGHT_BLADE, SPEARHEAD, HAMMER_HEAD, SHORT_GRIP, LONG_HAFT;

    public static final String DATA_VERSION = "WeaponPartDataVersion";
    public static final String PART_TYPE = "WeaponPartType";
    public static final int VERSION = 1;
    private static final Map<WeaponForgePart, ForgePartTable.Spec> SPECS =
            ForgePartTable.byEnum(ForgePartTable.Domain.WEAPON, WeaponForgePart.class);

    private static final class TagHolder {
        private static final Map<WeaponForgePart, TagKey<Item>> TAGS = build();

        private static Map<WeaponForgePart, TagKey<Item>> build() {
            EnumMap<WeaponForgePart, TagKey<Item>> map = new EnumMap<>(WeaponForgePart.class);
            for (WeaponForgePart part : values()) {
                map.put(part, TagKey.create(Registries.ITEM, part.materialTagId()));
            }
            return Map.copyOf(map);
        }
    }

    private RegistrySupplier<Item> item;
    private RegistrySupplier<Item> template;

    static void register(Registrar<Item> items) {
        for (WeaponForgePart part : values()) {
            part.template = items.register(new ResourceLocation(AkaishiMod.MOD_ID, "weapon_part_template_" + part.id()),
                    () -> new Item(new Item.Properties().stacksTo(1)) {
                        @Override
                        public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                                    TooltipFlag flag) {
                            tooltip.add(Component.translatable("gui.forbidden_hex.armor_forge.fabrication.batch",
                                    part.inputCount(), part.outputCount()));
                            part.listUses(tooltip);
                        }
                    });
            part.item = items.register(new ResourceLocation(AkaishiMod.MOD_ID, "weapon_part_" + part.id()),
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

    public String id() { return SPECS.get(this).id(); }
    @Override public Item item() { return item.get(); }
    public Item template() { return template.get(); }
    public ResourceLocation materialTagId() { return SPECS.get(this).materialTagId(); }
    TagKey<Item> materialTag() { return TagHolder.TAGS.get(this); }
    @Override public int inputCount() { return ForgePartTable.require(ForgePartTable.Domain.WEAPON, name()).inputCount(); }
    @Override public int outputCount() { return ForgePartTable.require(ForgePartTable.Domain.WEAPON, name()).outputCount(); }

    @Override
    public Component materialHint() {
        return Component.translatable(materialTagId().getPath().equals("materials/weapon_handles")
                ? "gui.forbidden_hex.weapon_forge.fabrication.material.handles"
                : "gui.forbidden_hex.armor_forge.fabrication.material.metals", inputCount());
    }

    @Override
    public boolean acceptsMaterial(ItemStack material) {
        return !WeaponForgeMaterials.fromStack(material, materialTag()).isEmpty();
    }

    @Override
    public ItemStack craft(ItemStack material) {
        if (material == null || material.getCount() < inputCount()) return ItemStack.EMPTY;
        ItemStack canonical = WeaponForgeMaterials.fromStack(material, materialTag());
        if (canonical.isEmpty()) return ItemStack.EMPTY;
        ItemStack result = new ItemStack(item(), outputCount());
        CompoundTag tag = result.getOrCreateTag();
        tag.putInt(DATA_VERSION, VERSION);
        tag.putString(PART_TYPE, id());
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
                || !tag.contains(PART_TYPE, Tag.TAG_STRING) || !id().equals(tag.getString(PART_TYPE))
                || !tag.contains(WeaponForgeMaterials.MATERIAL, Tag.TAG_STRING)
                || !WeaponForgeMaterials.validBoolean(tag, WeaponForgeMaterials.ACTIVATED, true)) return ItemStack.EMPTY;
        return WeaponForgeMaterials.resolve(tag.getString(WeaponForgeMaterials.MATERIAL),
                tag.getBoolean(WeaponForgeMaterials.ACTIVATED), materialTag());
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
