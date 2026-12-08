package com.example.akaishi.forbidden.weapon;

import com.example.akaishi.forbidden.ForbiddenItemTags;
import com.example.akaishi.forbidden.armor.ArmorForgePart;
import com.example.akaishi.forbidden.armor.ForgeAssemblyPart;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.material.MaterialCatalog;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** Resolve actual registry identities, never a stack's claimed material or stat budget. */
final class WeaponForgeMaterials {
    static final String MATERIAL = "Material";
    static final String ACTIVATED = "MaterialActivated";
    static final TagKey<Item> HANDLES = TagKey.create(Registries.ITEM,
            new ResourceLocation("forbidden_hex", "materials/weapon_handles"));
    private static final ResourceLocation EMBER_IRON = new ResourceLocation("forbidden_hex", "ember_iron_ingot");

    private WeaponForgeMaterials() { }

    static TagKey<Item> tagFor(ForgeAssemblyPart part) {
        if (part instanceof WeaponForgePart weapon) return weapon.materialTag();
        if (part instanceof ArmorForgePart armor) return TagKey.create(Registries.ITEM, armor.materialTagId());
        throw new IllegalArgumentException("Unsupported weapon assembly part");
    }

    /** Rebuild only canonical identity and valid activation; discard unrelated input NBT. */
    static ItemStack fromStack(ItemStack input, TagKey<Item> expected) {
        if (input == null || input.isEmpty()) return ItemStack.EMPTY;
        CompoundTag tag = input.getTag();
        if (tag != null && !validBoolean(tag, FamiliarMaterialItems.ACTIVATED_TAG, false)) return ItemStack.EMPTY;
        boolean activated = FamiliarMaterialItems.isActivated(input);
        ItemStack canonical = resolve(BuiltInRegistries.ITEM.getKey(input.getItem()).toString(), activated, expected);
        if (canonical.isEmpty()) return ItemStack.EMPTY;
        if (activated && (tag == null || !tag.contains(FamiliarMaterialItems.ACTIVATION_TRAIT_TAG, Tag.TAG_STRING)
                || !tag.contains("BiomassCost", Tag.TAG_INT))) return ItemStack.EMPTY;
        if (tag != null) {
            // These legacy fields must not be used to impersonate another registered family.
            for (String key : new String[]{"FamiliarMaterial", "BiomassCost", FamiliarMaterialItems.ACTIVATION_TRAIT_TAG}) {
                if (tag.contains(key) && !tag.get(key).equals(canonical.getTag() == null ? null : canonical.getTag().get(key))) {
                    return ItemStack.EMPTY;
                }
            }
        }
        return canonical;
    }

    static ItemStack resolve(String id, boolean activated, TagKey<Item> expected) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        if (key == null || !key.toString().equals(id)) return ItemStack.EMPTY;
        ItemStack raw = BuiltInRegistries.ITEM.getOptional(key).map(ItemStack::new).orElse(ItemStack.EMPTY);
        if (raw.isEmpty() || !raw.is(expected)) return ItemStack.EMPTY;
        if (expected.equals(HANDLES)) {
            // The union grants handle eligibility only. A catalog material must still pass
            // its own exact parent-family tag and activation contract below.
            MaterialCatalog.Entry family = MaterialCatalog.familyForItem(key);
            if (family != null) {
                return resolve(id, activated, family.category().tag());
            }
            if (key.equals(EMBER_IRON)) return resolve(id, activated, ForbiddenItemTags.MATERIAL_METALS);
            if (raw.is(ItemTags.PLANKS) || raw.is(Items.BONE) || raw.is(Items.BONE_BLOCK)) {
                return activated ? ItemStack.EMPTY : raw;
            }
            return ItemStack.EMPTY;
        }
        if (expected.equals(ItemTags.PLANKS)) return activated ? ItemStack.EMPTY : raw;
        // Ember iron predates the dossier catalog; its existing tier tag is basic.
        if (key.equals(EMBER_IRON)) {
            return expected.equals(ForbiddenItemTags.MATERIAL_METALS) && !activated ? raw : ItemStack.EMPTY;
        }
        MaterialCatalog.Entry family = MaterialCatalog.familyForItem(key);
        if (family == null || !family.category().tag().equals(expected)) return ItemStack.EMPTY;
        // Active vine silk is intrinsically active, with no additional stack activation allowed.
        if (family.activated() && activated) return ItemStack.EMPTY;
        MaterialCatalog.Entry identity = MaterialCatalog.identityForItem(key, family.activated() || activated);
        if (identity == null || identity.activated() != (family.activated() || activated)) return ItemStack.EMPTY;
        FamiliarMaterialItems.Definition definition = FamiliarMaterialItems.definition(key.getPath());
        if (definition == null || !raw.is(definition.item().get())) return ItemStack.EMPTY;
        ItemStack canonical = FamiliarMaterialItems.stack(definition.id());
        if (activated) {
            if (!definition.activationAllowed()) return ItemStack.EMPTY;
            canonical = FamiliarMaterialItems.activatedCopy(canonical);
            if (canonical.isEmpty() || !FamiliarMaterialItems.isActivated(canonical)) return ItemStack.EMPTY;
        }
        return canonical;
    }

    /** Shared armor parts retain their existing schema; apply the same identity checks here. */
    static ItemStack fromPart(ForgeAssemblyPart part, ItemStack stack) {
        if (stack == null || stack.isEmpty() || !part.matches(stack)) return ItemStack.EMPTY;
        if (part instanceof WeaponForgePart weapon) return weapon.material(stack);
        if (!(part instanceof ArmorForgePart) || stack.getTag() == null) return ItemStack.EMPTY;
        CompoundTag tag = stack.getTag();
        if (!tag.contains(MATERIAL, Tag.TAG_STRING) || !validBoolean(tag, ACTIVATED, false)) return ItemStack.EMPTY;
        ItemStack canonical = resolve(tag.getString(MATERIAL), tag.getBoolean(ACTIVATED), tagFor(part));
        // Honor the shared part's own acceptance API as well as the stricter weapon contract.
        ItemStack shared = part.material(stack);
        return !canonical.isEmpty() && !shared.isEmpty() && shared.is(canonical.getItem())
                && FamiliarMaterialItems.isActivated(shared) == FamiliarMaterialItems.isActivated(canonical)
                ? canonical : ItemStack.EMPTY;
    }

    static boolean validBoolean(CompoundTag tag, String key, boolean required) {
        if (!tag.contains(key)) return !required;
        return tag.contains(key, Tag.TAG_BYTE) && (tag.getByte(key) == 0 || tag.getByte(key) == 1);
    }

    @Nullable
    static MaterialCatalog.Tier metalTier(ItemStack material) {
        if (material.isEmpty()) return null;
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(material.getItem());
        if (key.equals(EMBER_IRON)) return FamiliarMaterialItems.isActivated(material) ? null : MaterialCatalog.Tier.BASIC;
        MaterialCatalog.Entry entry = MaterialCatalog.identityForItem(key, FamiliarMaterialItems.isActivated(material));
        return entry != null && entry.category() == MaterialCatalog.Category.METALS ? entry.tier() : null;
    }

    static Component materialName(ItemStack material) {
        return FamiliarMaterialItems.isActivated(material)
                ? Component.translatable("tooltip.forbidden_hex.weapon.activated_material", material.getHoverName())
                : material.getHoverName();
    }
}
