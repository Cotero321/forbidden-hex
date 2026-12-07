package com.example.akaishi.forbidden.forge.data;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.ForbiddenItemTags;
import com.example.akaishi.forbidden.alchemy.AlchemyMaterials;
import com.example.akaishi.forbidden.brewing.BrewingItems;
import com.example.akaishi.forbidden.item.AkaishiMagicItems;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.material.MaterialCatalog;
import com.example.akaishi.forbidden.ore.ForbiddenOres;
import com.example.akaishi.forbidden.soul.SoulContent;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import com.example.akaishi.forbidden.armor.ArmorForgeContent;
import com.example.akaishi.forbidden.armor.ArmorForgePart;
import com.example.akaishi.forbidden.armor.ArmorPart;
import com.example.akaishi.forbidden.armor.ArmorStyle;
import com.example.akaishi.forbidden.armor.ArmorTemplateItems;
import com.example.akaishi.forbidden.wand.AkaishiWandItems;
import com.example.akaishi.forbidden.wand.WandPartDef;
import com.example.akaishi.forbidden.wand.WandPartItem;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.tags.ItemTagsProvider;
import net.minecraft.data.tags.TagsProvider;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.data.ExistingFileHelper;

import java.util.concurrent.CompletableFuture;

/** 只生成内部分类；公共矿物与植物标签继续由原模块维护，避免同路径抢写。 */
public final class ForbiddenItemTagsProvider extends ItemTagsProvider {
    public ForbiddenItemTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookup,
                                     ExistingFileHelper existingFiles) {
        super(output, lookup, CompletableFuture.completedFuture(TagsProvider.TagLookup.empty()),
                AkaishiForbiddenMod.MOD_ID, existingFiles);
    }

    @Override
    protected void addTags(HolderLookup.Provider lookup) {
        tag(ForbiddenItemTags.HERBS).add(BrewingItems.MANDRAKE_ROOT.get(), BrewingItems.HENBANE.get(),
                BrewingItems.BELLADONNA.get(), BrewingItems.DATURA.get(), BrewingItems.ACONITE.get(),
                BrewingItems.FOXGLOVE.get(), BrewingItems.HELLROOT.get(), BrewingItems.COLCHICUM.get(),
                BrewingItems.YEW.get(), BrewingItems.ERGOT.get(), BrewingItems.PARASITIC_VINE.get(),
                BrewingItems.EMBER_MOSS.get(), BrewingItems.GLINT_WEED.get());
        tag(ForbiddenItemTags.CINNABAR_FRAGMENTS).add(ForbiddenOres.CINNABAR_FRAGMENT.get());
        tag(ForbiddenItemTags.SULFUR_FRAGMENTS).add(ForbiddenOres.SULFUR_FRAGMENT.get());
        tag(ForbiddenItemTags.ORE_FRAGMENTS).addTag(ForbiddenItemTags.CINNABAR_FRAGMENTS)
                .addTag(ForbiddenItemTags.SULFUR_FRAGMENTS);
        parts(ForbiddenItemTags.WAND_TIPS, WandPartDef.Kind.TIP);
        parts(ForbiddenItemTags.WAND_HANDLES, WandPartDef.Kind.HANDLE);
        parts(ForbiddenItemTags.WAND_CORES, WandPartDef.Kind.CORE);
        tag(ForbiddenItemTags.WAND_PARTS).addTag(ForbiddenItemTags.WAND_TIPS)
                .addTag(ForbiddenItemTags.WAND_HANDLES).addTag(ForbiddenItemTags.WAND_CORES);
        tag(ForbiddenItemTags.WANDS).add(AkaishiWandItems.wand.get());
        tag(ForbiddenItemTags.INKS).add(AkaishiMagicItems.inks().values().stream()
                .map(supplier -> supplier.get()).toArray(Item[]::new));
        tag(ForbiddenItemTags.BOTTLED).addTag(ForbiddenItemTags.INKS)
                .add(BrewingItems.SLAKED_LIME_BOTTLE.get(), BrewingItems.POTION.get(), BrewingItems.FUME.get())
                .add(AlchemyMaterials.MATERIALS.stream().filter(material -> material.shape().equals("bottle"))
                        .map(material -> AlchemyMaterials.item(material.name())).toArray(Item[]::new));
        tag(ForbiddenItemTags.MAGIC_CORES).add(AkaishiMagicItems.cores().values().stream()
                .map(supplier -> supplier.get()).toArray(Item[]::new));

        Item carbonizedFlesh = FamiliarMaterialItems.item("carbonized_flesh").get();
        Item activeProtoplasm = FamiliarMaterialItems.item("active_protoplasm").get();
        Item abyssalSoftHide = FamiliarMaterialItems.item("abyssal_soft_hide").get();
        Item voidObsidian = FamiliarMaterialItems.item("void_obsidian").get();
        Item alchemicalWhiteSalt = FamiliarMaterialItems.item("alchemical_white_salt").get();
        Item soulBoneBlock = FamiliarMaterialItems.item("soul_bone_block").get();
        Item resilientVineCore = FamiliarMaterialItems.item("resilient_vine_core").get();
        Item dreamCrystal = FamiliarMaterialItems.item("dream_crystal").get();
        Item antimagicCrystal = FamiliarMaterialItems.item("antimagic_crystal").get();
        tag(ForbiddenItemTags.MATERIALS).add(FamiliarMaterialItems.definitions().values().stream()
                .map(definition -> definition.item().get()).toArray(Item[]::new));
        materialCategoriesAndTiers();
        tag(MaterialCatalog.Category.METALS.tierTag(MaterialCatalog.Tier.BASIC))
                .add(com.example.akaishi.forbidden.nether.survival.UpperMiningContent.EMBER_IRON_INGOT.get());
        tag(ForbiddenItemTags.MATERIAL_MINERALS).add(voidObsidian);
        tag(ForbiddenItemTags.MATERIAL_POWDERS).add(voidObsidian);
        tag(ForbiddenItemTags.MATERIAL_SALTS).add(alchemicalWhiteSalt);
        tag(ForbiddenItemTags.MATERIAL_CRYSTALS).add(dreamCrystal, antimagicCrystal);
        tag(ForbiddenItemTags.MATERIAL_BIOLOGICAL).add(carbonizedFlesh, activeProtoplasm, abyssalSoftHide, resilientVineCore);
        tag(ForbiddenItemTags.MATERIAL_PLANT).add(resilientVineCore);
        tag(ForbiddenItemTags.MATERIAL_SOUL).add(soulBoneBlock, SoulContent.SOUL_FRAGMENT.get());
        tag(ForbiddenItemTags.FUMES).add(BrewingItems.FUME.get());
        tag(ForbiddenItemTags.SOUL_CRYSTALS).add(SoulContent.SOUL_CRYSTAL.get());
        tag(ForbiddenItemTags.MATERIAL_BIOMASS).add(LifeFurnaceContent.BIOMASS.get(),
                LifeFurnaceContent.COMPRESSED_BIOMASS.get(), LifeFurnaceContent.ULTIMATE_BIOMASS.get());
        tag(ForbiddenItemTags.MATERIAL_ACTIVATED);

        // Every registered material can be activated. Familiar slots still use the
        // four narrower family tags above and therefore remain unaffected.
        tag(ForbiddenItemTags.MATERIAL_ACTIVATABLE).add(FamiliarMaterialItems.definitions().values().stream()
                .filter(FamiliarMaterialItems.Definition::activationAllowed)
                .map(definition -> definition.item().get()).toArray(Item[]::new));
        for (ArmorStyle style : ArmorStyle.values()) for (ArmorPart part : ArmorPart.values()) {
            if (ArmorTemplateItems.item(style, part) != null) tag(ForbiddenItemTags.ARMOR_PARTS).add(ArmorTemplateItems.item(style, part).get());
            if (ArmorForgeContent.armor(style, part) != null) tag(ForbiddenItemTags.ARMOR_PARTS).add(ArmorForgeContent.armor(style, part).get());
        }
        for (ArmorForgePart part : ArmorForgePart.values()) {
            tag(ForbiddenItemTags.ARMOR_PARTS).add(part.item(), part.template());
        }

    }

    private void materialCategoriesAndTiers() {
        // Leaves contain the actual intersection; aggregate tags are unions of those leaves.
        for (MaterialCatalog.Category category : MaterialCatalog.Category.values()) {
            for (MaterialCatalog.Tier tier : MaterialCatalog.Tier.values()) {
                TagKey<Item> leaf = category.tierTag(tier);
                tag(leaf);
                tag(category.tag()).addTag(leaf);
                tag(tier.tag()).addTag(leaf);
            }
        }
        for (MaterialCatalog.Entry family : MaterialCatalog.families()) {
            // Planned identities have no item binding until registration and assets are ready.
            if (family.itemId() == null) continue;
            FamiliarMaterialItems.Definition definition = FamiliarMaterialItems.definition(family.itemId().getPath());
            if (definition == null || !family.itemId().getNamespace().equals(AkaishiForbiddenMod.MOD_ID))
                throw new IllegalStateException("Material catalog binding has no registration: " + family.itemId());
            tag(family.category().tierTag(family.tier())).add(definition.item().get());
        }
    }

    private void parts(TagKey<Item> key, WandPartDef.Kind kind) {
        tag(key).add(AkaishiWandItems.parts().values().stream().map(supplier -> supplier.get())
                .filter(item -> item instanceof WandPartItem part && part.def().kind() == kind)
                .toArray(Item[]::new));
    }
}
