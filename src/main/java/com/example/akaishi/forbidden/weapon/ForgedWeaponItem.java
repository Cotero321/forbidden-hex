package com.example.akaishi.forbidden.weapon;

import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.material.MaterialCatalog;
import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ToolAction;
import net.minecraftforge.common.ToolActions;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Physical melee only. All weapon statistics are derived from validated main-head identity. */
public final class ForgedWeaponItem extends Item {
    public static final String DATA = "ForgedWeapon";
    public static final String DATA_VERSION = "Version";
    public static final String TYPE = "Type";
    public static final String COMPONENTS = "Components";
    public static final String COMPONENT_SLOT = "Slot";
    public static final String COMPONENT_ROLE = "Role";
    public static final String COMPONENT_PART = "Part";
    public static final String COMPONENT_COUNT = "Count";
    public static final String COMPONENT_MATERIAL = "Material";
    public static final String COMPONENT_ACTIVATED = "Activated";
    public static final int VERSION = 1;

    private final WeaponForgeAssembly recipe;

    public ForgedWeaponItem(WeaponForgeAssembly recipe) {
        // A nonzero base also keeps vanilla durability, anvil and Mending behavior enabled.
        super(new Item.Properties().durability(1));
        this.recipe = recipe;
    }

    public WeaponForgeAssembly recipe() { return recipe; }

    /**
     * Public assembly factory. One canonical source stack per requirement, in requirement order.
     * Counts are part counts from the recipe, not additional attack contributions.
     */
    public static ItemStack create(WeaponForgeAssembly recipe, List<ItemStack> sourceMaterials) {
        if (recipe == null || sourceMaterials == null || sourceMaterials.size() != recipe.requirements().size()) {
            return ItemStack.EMPTY;
        }
        ListTag components = new ListTag();
        for (int index = 0; index < recipe.requirements().size(); index++) {
            WeaponForgeAssembly.Requirement required = recipe.requirements().get(index);
            ItemStack material = WeaponForgeMaterials.fromStack(sourceMaterials.get(index),
                    WeaponForgeMaterials.tagFor(required.part()));
            if (material.isEmpty()) return ItemStack.EMPTY;
            CompoundTag component = new CompoundTag();
            component.putInt(COMPONENT_SLOT, required.slot());
            component.putString(COMPONENT_ROLE, required.role());
            component.putString(COMPONENT_PART, BuiltInRegistries.ITEM.getKey(required.part().item()).toString());
            component.putInt(COMPONENT_COUNT, required.count());
            component.putString(COMPONENT_MATERIAL, BuiltInRegistries.ITEM.getKey(material.getItem()).toString());
            component.putBoolean(COMPONENT_ACTIVATED, FamiliarMaterialItems.isActivated(material));
            components.add(component);
        }
        ItemStack result = recipe.preview();
        CompoundTag data = new CompoundTag();
        data.putInt(DATA_VERSION, VERSION);
        data.putString(TYPE, recipe.id());
        data.put(COMPONENTS, components);
        result.getOrCreateTag().put(DATA, data);
        return result;
    }

    /** Safe for tint and repair callers; an invalid field anywhere invalidates the whole assembly. */
    public static ItemStack primaryMaterial(ItemStack stack) {
        return componentMaterial(stack, "head");
    }

    /**
     * Canonical source for independent component tinting: head, grip, fastener, wrap, thread.
     * Unknown roles or invalid assembly data return EMPTY; returned stacks do not alias stored NBT.
     */
    public static ItemStack componentMaterial(ItemStack stack, String role) {
        if (role == null) return ItemStack.EMPTY;
        List<ItemStack> materials = readMaterials(stack);
        if (materials.isEmpty()) return ItemStack.EMPTY;
        ForgedWeaponItem weapon = (ForgedWeaponItem) stack.getItem();
        for (int index = 0; index < weapon.recipe.requirements().size(); index++) {
            if (weapon.recipe.requirements().get(index).role().equals(role)) return materials.get(index);
        }
        return ItemStack.EMPTY;
    }

    public static boolean hasAssemblyData(ItemStack stack) { return !readMaterials(stack).isEmpty(); }

    private static List<ItemStack> readMaterials(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof ForgedWeaponItem weapon)
                || stack.getTag() == null || !stack.getTag().contains(DATA, Tag.TAG_COMPOUND)) return List.of();
        CompoundTag data = stack.getTag().getCompound(DATA);
        if (!data.contains(DATA_VERSION, Tag.TAG_INT) || data.getInt(DATA_VERSION) != VERSION
                || !data.contains(TYPE, Tag.TAG_STRING) || !weapon.recipe.id().equals(data.getString(TYPE))
                || !data.contains(COMPONENTS, Tag.TAG_LIST)) return List.of();
        ListTag components = data.getList(COMPONENTS, Tag.TAG_COMPOUND);
        List<WeaponForgeAssembly.Requirement> requirements = weapon.recipe.requirements();
        if (components.size() != requirements.size()) return List.of();
        List<ItemStack> materials = new ArrayList<>(requirements.size());
        for (int index = 0; index < requirements.size(); index++) {
            WeaponForgeAssembly.Requirement required = requirements.get(index);
            CompoundTag component = components.getCompound(index);
            if (!component.contains(COMPONENT_SLOT, Tag.TAG_INT) || component.getInt(COMPONENT_SLOT) != required.slot()
                    || !component.contains(COMPONENT_ROLE, Tag.TAG_STRING)
                    || !required.role().equals(component.getString(COMPONENT_ROLE))
                    || !component.contains(COMPONENT_PART, Tag.TAG_STRING)
                    || !BuiltInRegistries.ITEM.getKey(required.part().item()).toString().equals(component.getString(COMPONENT_PART))
                    || !component.contains(COMPONENT_COUNT, Tag.TAG_INT) || component.getInt(COMPONENT_COUNT) != required.count()
                    || !component.contains(COMPONENT_MATERIAL, Tag.TAG_STRING)
                    || !WeaponForgeMaterials.validBoolean(component, COMPONENT_ACTIVATED, true)) return List.of();
            ItemStack material = WeaponForgeMaterials.resolve(component.getString(COMPONENT_MATERIAL),
                    component.getBoolean(COMPONENT_ACTIVATED), WeaponForgeMaterials.tagFor(required.part()));
            if (material.isEmpty()) return List.of();
            materials.add(material);
        }
        return materials;
    }

    private Stats stats(ItemStack stack) {
        if (stack == null || !stack.is(this)) return Stats.PREVIEW;
        ItemStack primary = primaryMaterial(stack);
        MaterialCatalog.Tier tier = WeaponForgeMaterials.metalTier(primary);
        if (tier == null) return Stats.PREVIEW;
        double baseDamage = switch (tier) {
            case BASIC -> 6D;
            case INTERMEDIATE -> 7D;
            case ADVANCED -> 8D;
            case ULTIMATE -> 9D;
            case APEX -> 10D;
        };
        int baseDurability = switch (tier) {
            case BASIC -> 300;
            case INTERMEDIATE -> 500;
            case ADVANCED -> 800;
            case ULTIMATE -> 1200;
            case APEX -> 1600;
        };
        double activation = FamiliarMaterialItems.isActivated(primary) ? 1.25D : 1D;
        return new Stats(baseDamage * recipe.damageMultiplier(),
                (int) Math.round(baseDurability * recipe.durabilityMultiplier() * activation));
    }

    /** Total unenchanted player damage, including the player's ordinary base point. */
    public double attackDamage(ItemStack stack) { return stats(stack).damage(); }
    public double attackSpeed() { return recipe.attackSpeed(); }

    @Override public int getMaxDamage(ItemStack stack) { return stats(stack).durability(); }
    @Override public int getEnchantmentValue() { return 14; }

    @Override
    public boolean isRepairable(ItemStack stack) {
        // Disable generic two-item crafting/grindstone repair. Use anvil raw-material
        // repair or Mending instead; those paths retain all five component identities.
        return false;
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        return ImmutableMultimap.of();
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        if (slot != EquipmentSlot.MAINHAND) return ImmutableMultimap.of();
        return ImmutableMultimap.<Attribute, AttributeModifier>builder()
                .put(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID, "Weapon modifier",
                        stats(stack).damage() - 1D, AttributeModifier.Operation.ADDITION))
                .put(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID, "Weapon modifier",
                        recipe.attackSpeed() - 4D, AttributeModifier.Operation.ADDITION))
                .build();
    }

    @Override
    public boolean canPerformAction(ItemStack stack, ToolAction action) {
        // Forge 1.20.1 Player.attack checks this hook, rather than instanceof SwordItem.
        return recipe == WeaponForgeAssembly.SWORD && action == ToolActions.SWORD_SWEEP;
    }

    @Override
    public boolean canApplyAtEnchantingTable(ItemStack stack, Enchantment enchantment) {
        if (enchantment == Enchantments.SWEEPING_EDGE) return recipe == WeaponForgeAssembly.SWORD;
        return enchantment.category == EnchantmentCategory.WEAPON || super.canApplyAtEnchantingTable(stack, enchantment);
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        stack.hurtAndBreak(1, attacker, entity -> entity.broadcastBreakEvent(EquipmentSlot.MAINHAND));
        return true;
    }

    @Override
    public boolean mineBlock(ItemStack stack, Level level, BlockState state, BlockPos pos, LivingEntity miner) {
        if (!level.isClientSide && state.getDestroySpeed(level, pos) != 0F) {
            stack.hurtAndBreak(2, miner, entity -> entity.broadcastBreakEvent(EquipmentSlot.MAINHAND));
        }
        return true;
    }

    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return !player.isCreative();
    }

    @Override
    public boolean isValidRepairItem(ItemStack stack, ItemStack repair) {
        ItemStack primary = primaryMaterial(stack);
        if (primary.isEmpty() || repair == null || repair.isEmpty() || !repair.is(primary.getItem())) return false;
        // Valid raw or activated copies of the same item repair without changing the weapon's activation.
        return !WeaponForgeMaterials.fromStack(repair, WeaponForgeMaterials.tagFor(recipe.requirements().get(0).part())).isEmpty();
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        List<ItemStack> materials = readMaterials(stack);
        if (materials.isEmpty()) {
            tooltip.add(Component.translatable("tooltip.forbidden_hex.forged_weapon.unassembled").withStyle(ChatFormatting.GRAY));
        } else {
            for (int index = 0; index < recipe.requirements().size(); index++) {
                WeaponForgeAssembly.Requirement required = recipe.requirements().get(index);
                tooltip.add(Component.translatable("tooltip.forbidden_hex.forged_weapon.component",
                        new ItemStack(required.part().item()).getHoverName(), required.count(),
                        WeaponForgeMaterials.materialName(materials.get(index))).withStyle(ChatFormatting.GRAY));
            }
        }
        String technique = recipe == WeaponForgeAssembly.WARHAMMER
                ? "tooltip.forbidden_hex.forged_weapon.heavy_strike" : "tooltip.forbidden_hex.forged_weapon.no_technique";
        tooltip.add(Component.translatable(technique).withStyle(ChatFormatting.DARK_GRAY));
    }

    private record Stats(double damage, int durability) {
        private static final Stats PREVIEW = new Stats(1D, 1);
    }
}
