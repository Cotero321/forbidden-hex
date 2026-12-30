package com.example.akaishi.forbidden;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.alchemy.AlchemyContent;
import com.example.akaishi.forbidden.altar.SourceAltarContent;
import com.example.akaishi.forbidden.altar.workbench.SourceWorkbenchContent;
import com.example.akaishi.forbidden.armor.ArmorForgeContent;
import com.example.akaishi.forbidden.block.AkaishiForbiddenBlocks;
import com.example.akaishi.forbidden.block.AkaishiMotherAltarBlocks;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosRewards;
import com.example.akaishi.forbidden.brewing.BrewingBlocks;
import com.example.akaishi.forbidden.brewing.BrewingItems;
import com.example.akaishi.forbidden.familiar.FamiliarContent;
import com.example.akaishi.forbidden.familiar.activation.ActivationInfuserContent;
import com.example.akaishi.forbidden.familiar.chimera.ChimeraFurnaceContent;
import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.core.FamiliarPartSlot;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.familiar.item.ChimeraDropItems;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.familiar.item.FamiliarTemplateItems;
import com.example.akaishi.forbidden.familiar.refit.FamiliarRefitterContent;
import com.example.akaishi.forbidden.familiar.workbench.FamiliarWorkbenchContent;
import com.example.akaishi.forbidden.item.AkaishiCodexItems;
import com.example.akaishi.forbidden.item.AkaishiMagicItems;
import com.example.akaishi.forbidden.item.AkaishiSanityItems;
import com.example.akaishi.forbidden.item.ForbiddenMaterialItems;
import com.example.akaishi.forbidden.item.MagicCoreItem;
import com.example.akaishi.forbidden.item.RedMaterialItems;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellCoreItem;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.material.MaterialCatalog;
import com.example.akaishi.forbidden.nether.NetherBuildingBlocks;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover;
import com.example.akaishi.forbidden.nether.scrub.NetherScrub;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent;
import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import com.example.akaishi.forbidden.nether.survival.UpperMiningContent;
import com.example.akaishi.forbidden.nether.survival.UpperSettlementContent;
import com.example.akaishi.forbidden.nether.survival.UpperWeatherContent;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import com.example.akaishi.forbidden.ore.ForbiddenOres;
import com.example.akaishi.forbidden.ritual.RitualContent;
import com.example.akaishi.forbidden.soul.SoulContent;
import com.example.akaishi.forbidden.transmutation.biomass.BiomassConverterContent;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import com.example.akaishi.forbidden.transmutation.source_furnace.SourceTransmutationFurnaceContent;
import com.example.akaishi.forbidden.wand.AkaishiWandItems;

import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class AkaishiForbiddenCreativeTabs {

    /** 源能与魔咒栏沿用旧总栏 ID。 */
    public static final String FORBIDDEN_TAB_ID = "forbidden_hex";
    public static final String HERBS_BREWING_TAB_ID = "herbs_brewing";
    public static final String ALCHEMY_CRAFTING_TAB_ID = "alchemy_crafting";
    public static final String EQUIPMENT_TOOLS_TAB_ID = "equipment_tools";
    public static final String RITUALS_TAB_ID = "rituals";
    /** 矿物与装配材料沿用原杂项栏的注册 ID。 */
    public static final String MISC_TAB_ID = "misc";
    public static final String FAMILIARS_TAB_ID = "familiars";
    public static final String NETHER_TAB_ID = "nether";

    private AkaishiForbiddenCreativeTabs() {
    }

    public static void register() {
        Registrar<CreativeModeTab> tabs = RegistrarManager.get(AkaishiMod.MOD_ID).get(Registries.CREATIVE_MODE_TAB);
        registerTab(tabs, FORBIDDEN_TAB_ID, "forbidden", CreativeModeTabs.SPAWN_EGGS.location(),
                () -> new ItemStack(AkaishiCodexItems.forbiddenCodex.get()), AkaishiForbiddenCreativeTabs::addSourceMagicItems);
        registerTab(tabs, RITUALS_TAB_ID, "rituals", id(FORBIDDEN_TAB_ID),
                () -> new ItemStack(AkaishiMotherAltarBlocks.CHISHI_MOTHER_ALTAR.get()), AkaishiForbiddenCreativeTabs::addRitualItems);
        registerTab(tabs, HERBS_BREWING_TAB_ID, "herbs_brewing", id(RITUALS_TAB_ID),
                () -> new ItemStack(BrewingBlocks.CRUCIBLE.get()), AkaishiForbiddenCreativeTabs::addHerbsBrewingItems);
        registerTab(tabs, ALCHEMY_CRAFTING_TAB_ID, "alchemy_crafting", id(HERBS_BREWING_TAB_ID),
                () -> new ItemStack(AlchemyContent.BLOCKS.get(AlchemyContent.Kind.MANUAL_CRUSHER).get()),
                AkaishiForbiddenCreativeTabs::addAlchemyItems);
        registerTab(tabs, MISC_TAB_ID, "misc", id(ALCHEMY_CRAFTING_TAB_ID),
                () -> new ItemStack(ForbiddenOres.SILVER_INGOT.get()), AkaishiForbiddenCreativeTabs::addMaterials);
        registerTab(tabs, EQUIPMENT_TOOLS_TAB_ID, "equipment_tools", id(MISC_TAB_ID),
                () -> new ItemStack(ArmorForgeContent.FORGING_HAMMER.get()), AkaishiForbiddenCreativeTabs::addEquipmentToolsItems);
        registerTab(tabs, FAMILIARS_TAB_ID, "familiars", id(EQUIPMENT_TOOLS_TAB_ID),
                () -> new ItemStack(FamiliarContent.FAMILIAR_CONTRACT.get()), AkaishiForbiddenCreativeTabs::addFamiliars);
        registerTab(tabs, NETHER_TAB_ID, "nether", id(FAMILIARS_TAB_ID),
                () -> new ItemStack(NetherBuildingBlocks.CINDER_BRICKS.get()), AkaishiForbiddenCreativeTabs::addNetherItems);
    }

    private static void registerTab(Registrar<CreativeModeTab> tabs, String name, String title,
                                    ResourceLocation previous, Supplier<ItemStack> icon,
                                    Consumer<CreativeModeTab.Output> items) {
        tabs.register(id(name), () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.forbidden_hex." + title))
                .icon(icon)
                .withTabsBefore(previous)
                .displayItems((params, output) -> items.accept(output))
                .build());
    }

    private static ResourceLocation id(String name) {
        return new ResourceLocation(AkaishiMod.MOD_ID, name);
    }

    private static void addSourceMagicItems(CreativeModeTab.Output output) {
        accept(output, AkaishiCodexItems.forbiddenCodex);
        accept(output, AkaishiCodexItems.knowledgeFragment);
        accept(output, AkaishiCodexItems.knowledgeTest);
        accept(output, AkaishiForbiddenBlocks.INSCRIPTION_TABLE);
        accept(output, AkaishiMagicItems.magicBrush);
        accept(output, AkaishiMagicItems.inkBottle);
        AkaishiMagicItems.inks().values().forEach(ink -> accept(output, ink));
        accept(output, AkaishiWandItems.wand);
        AkaishiWandItems.parts().values().forEach(part -> accept(output, part));
        accept(output, AkaishiMagicItems.blankMagicCore);
        for (MagicSource source : MagicSource.values()) output.accept(MagicCoreItem.blank(source));
        for (AncientSpell spell : AncientSpell.values()) {
            ItemStack core = new ItemStack(AkaishiWandItems.ancientSpellCore.get());
            core.getOrCreateTag().putString(AncientSpellCoreItem.SPELL_TAG, spell.id());
            output.accept(core);
        }
    }

    private static void addHerbsBrewingItems(CreativeModeTab.Output output) {
        accept(output, BrewingBlocks.OVEN);
        accept(output, BrewingBlocks.CRUCIBLE);
        accept(output, BrewingItems.WOOD_ASH);
        accept(output, BrewingItems.GRASS_ASH);
        BrewingItems.addCreativeItems(output);
        accept(output, ForbiddenMaterialItems.duskrootSporeSac);
        UpperFarmContent.addCreativeItems(output);
        accept(output, ForbiddenMaterialItems.goldenMelonSlice);
        accept(output, AkaishiSanityItems.sanityTonic);
        accept(output, AkaishiSanityItems.greaterSanityTonic);
    }

    private static void addRitualItems(CreativeModeTab.Output output) {
        SourceAltarContent.addCreativeItems(output);
        output.accept(SourceWorkbenchContent.BLOCK.get());
        RitualContent.addCreativeItems(output);
        accept(output, AkaishiMotherAltarBlocks.CHISHI_MOTHER_ALTAR);
        accept(output, AkaishiMotherAltarBlocks.CHISHI_ALTAR_STONE);
        accept(output, AkaishiMotherAltarBlocks.CRYING_OBSIDIAN_RED);
        accept(output, AkaishiMotherAltarBlocks.CHISHI_ESSENCE_BLOCK);
    }

    private static void addAlchemyItems(CreativeModeTab.Output output) {
        AlchemyContent.addCreativeItems(output);
        accept(output, LifeFurnaceContent.BLOCK_ITEM);
        accept(output, BiomassConverterContent.ITEM);
        accept(output, ActivationInfuserContent.ITEM);
        accept(output, SourceTransmutationFurnaceContent.ITEM);
        accept(output, ForbiddenMaterialItems.sculkLifeform);
        accept(output, LifeFurnaceContent.BIOMASS);
        accept(output, LifeFurnaceContent.COMPRESSED_BIOMASS);
        accept(output, LifeFurnaceContent.ULTIMATE_BIOMASS);
        RedMaterialItems.items().values().forEach(item -> accept(output, item));
    }

    private static void addMaterials(CreativeModeTab.Output output) {
        ForbiddenOres.addCreativeItems(output);
        NetherTerrainBlocks.ores().forEach(ore -> accept(output, ore));
        UpperMiningContent.addMaterials(output);
        accept(output, ForbiddenMaterialItems.witherCharm);
        accept(output, ChimeraDropItems.HIDE);
        var familyOrder = Comparator.comparing(MaterialCatalog.Entry::category)
                .thenComparing(MaterialCatalog.Entry::tier)
                .thenComparing(MaterialCatalog.Entry::dossierId);
        var sortedMaterials = FamiliarMaterialItems.definitions().values().stream()
                .sorted(Comparator.comparing((FamiliarMaterialItems.Definition material) ->
                                MaterialCatalog.familyForItem(material.item().getId()), Comparator.nullsLast(familyOrder))
                        .thenComparing(FamiliarMaterialItems.Definition::id))
                .toList();
        var activated = new ArrayList<ItemStack>();
        for (var material : sortedMaterials) {
            var base = new ItemStack(material.item().get());
            var family = MaterialCatalog.familyForItem(material.item().getId());
            if (family != null && family.activated()) {
                // Living vine thread is already active in its original, untagged form.
                activated.add(base);
                continue;
            }
            output.accept(base);
            ItemStack result = FamiliarMaterialItems.activatedCopy(base);
            if (!result.isEmpty()) activated.add(result);
        }
        activated.forEach(output::accept);
    }

    private static void addEquipmentToolsItems(CreativeModeTab.Output output) {
        ArmorForgeContent.addCreativeItems(output);
        UpperMiningContent.addTools(output);
    }

    private static void addFamiliars(CreativeModeTab.Output output) {
        accept(output, FamiliarContent.FAMILIAR_CONTRACT);
        accept(output, FamiliarWorkbenchContent.ITEM);
        accept(output, FamiliarRefitterContent.ITEM);
        accept(output, ChimeraFurnaceContent.ITEM);
        accept(output, SoulContent.SOUL_FRAGMENT);
        accept(output, SoulContent.SOUL_CRYSTAL);
        accept(output, FamiliarContent.CHIMERA_CORE);
        accept(output, ChimeraDropItems.HEART);
        for (FamiliarTemplateId template : FamiliarTemplateId.values()) {
            if (template.isConfigured()) accept(output, FamiliarTemplateItems.item(template));
        }
        for (var part : FamiliarPartSlot.ORDER) output.accept(part.templateItem());
        for (FamiliarBookSkill skill : FamiliarBookSkill.values()) output.accept(skill.item());
    }

    private static void addNetherItems(CreativeModeTab.Output output) {
        NetherTerrainBlocks.all().forEach(block -> accept(output, block));
        NetherBuildingBlocks.addCreativeItems(output);
        com.example.akaishi.forbidden.ember.EmberMasonry.addCreativeItems(output);
        com.example.akaishi.forbidden.ember.EmberCourtBlocks.addCreativeItems(output);
        NetherVegetation.addCreativeItems(output);
        NetherGroundcover.addCreativeItems(output);
        NetherScrub.addCreativeItems(output);
        UpperSettlementContent.addCreativeItems(output);
        output.accept(UpperFluidContent.BUCKET.get());
        output.accept(UpperWeatherContent.RAIN_CISTERN.get());
        output.accept(UpperWeatherContent.STONE_GUTTER.get());
        accept(output, ForbiddenMaterialItems.remnantOldToken);
        accept(output, AgaitolosRewards.CROWN_FRAGMENT);
    }

    /** 判空后把注册内容（物品/方块，均实现 ItemLike）放入创造标签（注册完成前为 null，防御性跳过） */
    private static void accept(CreativeModeTab.Output output, RegistrySupplier<? extends ItemLike> supplier) {
        if (supplier != null) {
            output.accept(new ItemStack(supplier.get()));
        }
    }
}
