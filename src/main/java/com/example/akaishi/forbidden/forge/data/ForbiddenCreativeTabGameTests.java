package com.example.akaishi.forbidden.forge.data;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.alchemy.AlchemyContent;
import com.example.akaishi.forbidden.altar.SourceAltarContent;
import com.example.akaishi.forbidden.altar.workbench.SourceCrafting;
import com.example.akaishi.forbidden.altar.workbench.SourceWorkbenchContent;
import com.example.akaishi.forbidden.armor.ArmorForgeContent;
import com.example.akaishi.forbidden.armor.ArmorForgePart;
import com.example.akaishi.forbidden.armor.EmberNetherArmorContent;
import com.example.akaishi.forbidden.block.AkaishiForbiddenBlocks;
import com.example.akaishi.forbidden.block.AkaishiMotherAltarBlocks;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosRewards;
import com.example.akaishi.forbidden.brewing.BrewingBlocks;
import com.example.akaishi.forbidden.brewing.BrewingFumeItem;
import com.example.akaishi.forbidden.brewing.BrewingFumes;
import com.example.akaishi.forbidden.brewing.BrewingItems;
import com.example.akaishi.forbidden.ember.EmberCourtBlocks;
import com.example.akaishi.forbidden.ember.EmberMasonry;
import com.example.akaishi.forbidden.familiar.FamiliarContent;
import com.example.akaishi.forbidden.familiar.activation.ActivationInfuserContent;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.familiar.item.ChimeraDropItems;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.familiar.item.FamiliarTemplateItems;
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
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent;
import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import com.example.akaishi.forbidden.nether.survival.UpperMiningContent;
import com.example.akaishi.forbidden.nether.survival.UpperSettlementContent;
import com.example.akaishi.forbidden.nether.survival.UpperWeatherContent;
import com.example.akaishi.forbidden.ore.ForbiddenOres;
import com.example.akaishi.forbidden.ritual.RitualContent;
import com.example.akaishi.forbidden.soul.SoulContent;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import com.example.akaishi.forbidden.transmutation.source_furnace.SourceTransmutationFurnaceContent;
import com.example.akaishi.forbidden.wand.AkaishiWandItems;
import com.example.akaishi.forbidden.weapon.WeaponForgePart;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraftforge.common.CreativeModeTabRegistry;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ForbiddenCreativeTabGameTests {
    private static final List<String> TAB_IDS = List.of("forbidden_hex", "rituals", "herbs_brewing", "alchemy_crafting",
            "misc", "equipment_tools", "familiars", "nether");
    private static final List<String> TITLES = List.of("forbidden", "rituals", "herbs_brewing", "alchemy_crafting",
            "misc", "equipment_tools", "familiars", "nether");
    private static final List<FamiliarTemplateId> FAMILIAR_TEMPLATES = List.of(FamiliarTemplateId.WOLF,
            FamiliarTemplateId.CAT, FamiliarTemplateId.BAT, FamiliarTemplateId.FROG,
            FamiliarTemplateId.PARROT, FamiliarTemplateId.DRAGON);
    private static final List<String> FAMILIAR_MATERIALS = List.of("starfallen_iron", "flawless_silver",
            "molten_steel", "shadow_iron", "void_obsidian", "polar_silver", "moonshadow_silver",
            "storm_copper", "corroded_copper", "aurum", "sinking_lead", "fool_gold_block", "blood_iron",
            "star_mithril", "conductive_alloy", "source_superconducting_gold", "sage_alloy",
            "alchemical_white_salt", "moonlight_brocade", "windwhisper_thread",
            "hardened_leather", "abyssal_soft_hide", "soul_bone_block", "carbonized_flesh",
            "active_protoplasm", "resilient_vine_core", "dream_crystal", "antimagic_crystal",
            "abyssal_slime", "ice_frost_hide", "shriveled_eyeball", "shadow_beast_hide",
            "glow_hide", "bone_leather", "thunder_beast_hide", "pure_dragon_hide", "dream_skin",
            "strong_acid_soft_hide", "star_dragon_hide", "chimera_stitched_hide",
            "shadow_spider_silk", "thorn_fiber", "active_vine_silk", "phantom_fluff",
            "holy_light_thread", "extreme_cold_fiber", "thunder_thread", "corrupted_thread",
            "abyssal_soft_thread", "molten_fiber", "source_energy_fiber",
            "scorching_sun_brocade", "underworld_soul_silk", "antimagic_silk",
            "flourishing_brocade", "thunderlight_luo_silk", "soul_binding_band", "void_fine_silk",
            "dream_gauze", "frost_spun_silk", "source_silk", "source_superconducting_fabric",
            "source_weave", "sage_hide", "sage_brocade");

    private ForbiddenCreativeTabGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void creativeTabRegistration(GameTestHelper helper) {
        var registered = BuiltInRegistries.CREATIVE_MODE_TAB.keySet().stream()
                .filter(id -> id.getNamespace().equals(AkaishiMod.MOD_ID)).toList();
        helper.assertTrue(registered.size() == TAB_IDS.size(), "Unexpected Forbidden Hex tab count: " + registered.size());
        var sorted = CreativeModeTabRegistry.getSortedCreativeModeTabs().stream()
                .map(BuiltInRegistries.CREATIVE_MODE_TAB::getKey)
                .filter(id -> id.getNamespace().equals(AkaishiMod.MOD_ID))
                .map(ResourceLocation::getPath).toList();
        helper.assertTrue(sorted.equals(TAB_IDS), "Incorrect creative tab order: " + sorted);
        for (int i = 0; i < TAB_IDS.size(); i++) {
            CreativeModeTab tab = tab(TAB_IDS.get(i));
            helper.assertTrue(tab.getDisplayName().getContents() instanceof TranslatableContents title
                    && title.getKey().equals("itemGroup.forbidden_hex." + TITLES.get(i)), "Incorrect tab title");
            helper.assertTrue(!tab.getIconItem().isEmpty(), "Missing tab icon: " + TAB_IDS.get(i));
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void creativeTabCoverage(GameTestHelper helper) {
        Set<ItemStack> expected = expectedItems();
        for (boolean permissions : new boolean[]{false, true}) {
            rebuild(helper, permissions);
            Set<ItemStack> actual = ItemStackLinkedSet.createTypeAndTagSet();
            for (String name : TAB_IDS) {
                CreativeModeTab tab = tab(name);
                helper.assertTrue(!tab.getDisplayItems().isEmpty(), "Empty tab: " + name);
                for (ItemStack stack : tab.getDisplayItems()) {
                    helper.assertTrue(!stack.isEmpty() && stack.getCount() == 1, "Invalid creative stack: " + name);
                    helper.assertTrue(actual.add(stack), "Item appears in multiple tabs: " + stack);
                    helper.assertTrue(expected.contains(stack), "Unexpected creative item: " + stack);
                    helper.assertTrue(tab.getSearchTabDisplayItems().contains(stack), "Item missing from search: " + stack);
                }
                helper.assertTrue(tab.getDisplayItems().size() == tab.getSearchTabDisplayItems().size(),
                        "Parent/search contents differ: " + name);
                helper.assertTrue(tab.getDisplayItems().contains(tab.getIconItem()), "Tab icon absent from contents: " + name);
            }
            helper.assertTrue(actual.size() == expected.size(), "Creative item count changed");
            for (ItemStack stack : expected) helper.assertTrue(actual.contains(stack), "Lost creative item or NBT: " + stack);
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void creativeTabAssignmentsAndVariants(GameTestHelper helper) {
        rebuild(helper, false);
        Collection<ItemStack> magic = tab("forbidden_hex").getDisplayItems();
        member(helper, magic, new ItemStack(AkaishiCodexItems.knowledgeTest.get()));
        member(helper, magic, new ItemStack(AkaishiMagicItems.magicBrush.get()));
        helper.assertTrue(magic.contains(new ItemStack(AkaishiWandItems.wand.get())), "Wand must be in source/spells");
        AkaishiWandItems.parts().values().forEach(part -> member(helper, magic, new ItemStack(part.get())));
        AkaishiMagicItems.inks().values().forEach(ink -> member(helper, magic, new ItemStack(ink.get())));
        for (MagicSource source : MagicSource.values()) member(helper, magic, MagicCoreItem.blank(source));
        var ancientCores = magic.stream().filter(stack -> stack.is(AkaishiWandItems.ancientSpellCore.get())).toList();
        helper.assertTrue(ancientCores.size() == 64, "Expected all four tiers of ancient spell cores");
        helper.assertTrue(ancientCores.stream().map(AncientSpellCoreItem::spell).toList()
                .equals(List.of(AncientSpell.values())), "Ancient spell core NBT variants or order changed");
        for (ItemStack core : ancientCores) {
            helper.assertTrue(AncientSpellCoreItem.canSocket(core), "Creative ancient spell core cannot be socketed");
        }
        Collection<ItemStack> rituals = tab("rituals").getDisplayItems();
        SourceAltarContent.addCreativeItems((stack, visibility) -> member(helper, rituals, stack));
        member(helper, rituals, new ItemStack(SourceWorkbenchContent.BLOCK.get()));
        RitualContent.addCreativeItems((stack, visibility) -> member(helper, rituals, stack));
        member(helper, rituals, new ItemStack(AkaishiMotherAltarBlocks.CHISHI_MOTHER_ALTAR.get()));
        member(helper, rituals, new ItemStack(AkaishiMotherAltarBlocks.CHISHI_ALTAR_STONE.get()));
        member(helper, rituals, new ItemStack(AkaishiMotherAltarBlocks.CRYING_OBSIDIAN_RED.get()));
        member(helper, rituals, new ItemStack(AkaishiMotherAltarBlocks.CHISHI_ESSENCE_BLOCK.get()));

        Collection<ItemStack> alchemy = tab("alchemy_crafting").getDisplayItems();
        AlchemyContent.addCreativeItems((stack, visibility) -> member(helper, alchemy, stack));
        transmutationItems().forEach(stack -> member(helper, alchemy, stack));
        member(helper, alchemy, new ItemStack(ForbiddenMaterialItems.sculkLifeform.get()));

        Collection<ItemStack> materials = tab("misc").getDisplayItems();
        ForbiddenOres.addCreativeItems((stack, visibility) -> member(helper, materials, stack));
        UpperMiningContent.addMaterials((stack, visibility) -> member(helper, materials, stack));
        member(helper, materials, new ItemStack(ForbiddenMaterialItems.witherCharm.get()));
        member(helper, materials, new ItemStack(ChimeraDropItems.HIDE.get()));
        for (String id : FAMILIAR_MATERIALS) member(helper, materials, new ItemStack(FamiliarMaterialItems.item(id).get()));
        checkMaterialOrder(helper, materials);

        Collection<ItemStack> equipment = tab("equipment_tools").getDisplayItems();
        UpperMiningContent.addTools((stack, visibility) -> member(helper, equipment, stack));
        member(helper, equipment, new ItemStack(ArmorForgeContent.BLOCK_ITEM.get()));
        member(helper, equipment, new ItemStack(ArmorForgeContent.FORGING_HAMMER.get()));
        member(helper, equipment, new ItemStack(EmberNetherArmorContent.HELMET.get()));
        member(helper, equipment, new ItemStack(EmberNetherArmorContent.CHESTPLATE.get()));
        member(helper, equipment, new ItemStack(EmberNetherArmorContent.LEGGINGS.get()));
        member(helper, equipment, new ItemStack(EmberNetherArmorContent.BOOTS.get()));
        for (ArmorForgePart part : ArmorForgePart.values()) member(helper, equipment, new ItemStack(part.template()));
        for (WeaponForgePart part : WeaponForgePart.values()) member(helper, equipment, new ItemStack(part.template()));
        helper.assertTrue(equipment.size() == 8 + ArmorForgePart.values().length + WeaponForgePart.values().length,
                "Equipment contains unexpected items");

        Collection<ItemStack> familiars = tab("familiars").getDisplayItems();
        familiarItems().forEach(stack -> member(helper, familiars, stack));

        Collection<ItemStack> nether = tab("nether").getDisplayItems();
        terrainItems().forEach(stack -> {
            String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
            boolean ore = List.of("forbidden_hex_nether_sulfur_ore", "forbidden_hex_quartz_cinderstone",
                    "forbidden_hex_fossil_cinderstone").contains(path);
            member(helper, ore ? materials : nether, stack);
        });
        EmberMasonry.addCreativeItems((stack, visibility) -> member(helper, nether, stack));
        EmberCourtBlocks.addCreativeItems((stack, visibility) -> member(helper, nether, stack));
        UpperSettlementContent.addCreativeItems((stack, visibility) -> member(helper, nether, stack));
        member(helper, nether, new ItemStack(UpperFluidContent.BUCKET.get()));
        member(helper, nether, new ItemStack(UpperWeatherContent.RAIN_CISTERN.get()));
        member(helper, nether, new ItemStack(UpperWeatherContent.STONE_GUTTER.get()));
        member(helper, nether, new ItemStack(ForbiddenMaterialItems.remnantOldToken.get()));
        member(helper, nether, new ItemStack(AgaitolosRewards.CROWN_FRAGMENT.get()));

        Collection<ItemStack> brewing = tab("herbs_brewing").getDisplayItems();
        member(helper, brewing, new ItemStack(ForbiddenMaterialItems.goldenMelonSlice.get()));
        UpperFarmContent.addCreativeItems((stack, visibility) -> member(helper, brewing, stack));
        BrewingItems.addCreativeItems((stack, visibility) -> member(helper, brewing, stack));
        member(helper, brewing, new ItemStack(ForbiddenMaterialItems.duskrootSporeSac.get()));
        member(helper, brewing, new ItemStack(BrewingBlocks.OVEN.get()));
        member(helper, brewing, new ItemStack(BrewingBlocks.CRUCIBLE.get()));
        member(helper, brewing, new ItemStack(BrewingItems.WOOD_ASH.get()));
        member(helper, brewing, new ItemStack(BrewingItems.GRASS_ASH.get()));
        member(helper, brewing, new ItemStack(AkaishiSanityItems.sanityTonic.get()));
        member(helper, brewing, new ItemStack(AkaishiSanityItems.greaterSanityTonic.get()));
        List<ResourceLocation> fumes = new ArrayList<>(BrewingFumes.NON_EVIL);
        fumes.add(BrewingFumes.EVIL_BREATH);
        fumes.addAll(BrewingFumes.REFINED);
        var actualFumes = brewing.stream().filter(stack -> stack.is(BrewingItems.FUME.get()))
                .map(BrewingFumeItem::kind).toList();
        helper.assertTrue(fumes.size() == 36 && actualFumes.equals(fumes), "Fume NBT variants or order changed");
        List<List<ItemStack>> before = TAB_IDS.stream().map(name -> List.copyOf(tab(name).getDisplayItems())).toList();
        rebuild(helper, false);
        for (int i = 0; i < TAB_IDS.size(); i++) {
            var after = List.copyOf(tab(TAB_IDS.get(i)).getDisplayItems());
            helper.assertTrue(after.size() == before.get(i).size(), "Rebuilding changed creative contents");
            for (int j = 0; j < after.size(); j++) {
                helper.assertTrue(ItemStack.isSameItemSameTags(before.get(i).get(j), after.get(j)),
                        "Rebuilding changed creative order or NBT");
            }
        }
        helper.succeed();
    }

    private static void checkMaterialOrder(GameTestHelper helper, Collection<ItemStack> items) {
        List<String> ordinary = new ArrayList<>();
        List<String> activated = new ArrayList<>();
        var families = MaterialCatalog.families().stream()
                .sorted(java.util.Comparator.comparing(MaterialCatalog.Entry::category)
                        .thenComparing(MaterialCatalog.Entry::tier).thenComparing(MaterialCatalog.Entry::dossierId))
                .toList();
        for (var family : families) {
            String id = family.itemId().getPath();
            if (family.activated()) {
                activated.add(id);
            } else {
                ordinary.add(id);
                if (family.activationTarget() != null) activated.add(id);
            }
        }
        ordinary.addAll(List.of("alchemical_white_salt", "antimagic_crystal", "dream_crystal",
                "resilient_vine_core", "soul_bone_block", "void_obsidian"));
        List<ItemStack> slots = List.copyOf(items);
        int split = slots.size() - activated.size();
        helper.assertTrue(activated.size() == 56 && split >= ordinary.size(), "Missing activated material group");
        List<String> actualOrdinary = slots.subList(split - ordinary.size(), split).stream().map(stack -> {
            helper.assertTrue(!stack.hasTag(), "Unexpected NBT on an ordinary creative material");
            return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        }).toList();
        helper.assertTrue(actualOrdinary.equals(ordinary), "Incorrect ordinary material order");
        List<String> actualActivated = slots.subList(split, slots.size()).stream().map(stack -> {
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
            if (id.equals("active_vine_silk")) {
                helper.assertTrue(!stack.hasTag(), "Living vine thread must retain its intrinsic activation");
            } else {
                helper.assertTrue(FamiliarMaterialItems.isActivated(stack) && !FamiliarMaterialItems.isActivatable(stack),
                        "Invalid activated material: " + id);
            }
            return id;
        }).toList();
        helper.assertTrue(actualActivated.equals(activated), "Incorrect activated material order");

        var copperTip = (SourceCrafting) helper.getLevel().getRecipeManager().byKey(
                new ResourceLocation(AkaishiMod.MOD_ID, "wand_parts/tip_storm_copper_active")).orElseThrow();
        var copper = FamiliarMaterialItems.item("storm_copper").get();
        for (var stack : slots) {
            if (stack.is(copper)) helper.assertTrue(copperTip.acceptsCenter(stack) == FamiliarMaterialItems.isActivated(stack),
                    "Wand tip recipe must accept only the activated creative copper");
        }
    }

    private static void rebuild(GameTestHelper helper, boolean permissions) {
        var parameters = new CreativeModeTab.ItemDisplayParameters(helper.getLevel().enabledFeatures(), permissions,
                helper.getLevel().registryAccess());
        for (String name : TAB_IDS) tab(name).buildContents(parameters);
    }

    private static CreativeModeTab tab(String name) {
        return BuiltInRegistries.CREATIVE_MODE_TAB.getOptional(new ResourceLocation(AkaishiMod.MOD_ID, name))
                .orElseThrow(() -> new IllegalStateException("Missing creative tab: " + name));
    }

    private static void member(GameTestHelper helper, Collection<ItemStack> items, ItemStack stack) {
        helper.assertTrue(items.contains(stack), "Item in wrong category or missing NBT: " + stack);
    }

    /** Explicit new-item whitelist, independent of the production tab-population helper. */
    private static List<ItemStack> familiarItems() {
        List<ItemStack> items = new ArrayList<>();
        items.add(new ItemStack(FamiliarContent.FAMILIAR_CONTRACT.get()));
        items.add(new ItemStack(FamiliarContent.CHIMERA_CORE.get()));
        items.add(new ItemStack(ChimeraDropItems.HEART.get()));
        items.add(new ItemStack(com.example.akaishi.forbidden.familiar.chimera.ChimeraFurnaceContent.ITEM.get()));
        for (FamiliarTemplateId template : FAMILIAR_TEMPLATES) {
            items.add(new ItemStack(FamiliarTemplateItems.item(template).get()));
        }
        for (String id : List.of("eyes", "head", "body", "limbs", "trim")) {
            items.add(new ItemStack(BuiltInRegistries.ITEM.get(new ResourceLocation(AkaishiMod.MOD_ID, "familiar_part_template_" + id))));
        }
        for (var skill : com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill.values()) {
            items.add(new ItemStack(skill.item()));
        }
        items.add(new ItemStack(FamiliarWorkbenchContent.ITEM.get()));
        items.add(new ItemStack(com.example.akaishi.forbidden.familiar.refit.FamiliarRefitterContent.ITEM.get()));
        items.add(new ItemStack(SoulContent.SOUL_FRAGMENT.get()));
        items.add(new ItemStack(SoulContent.SOUL_CRYSTAL.get()));
        return items;
    }

    private static List<ItemStack> transmutationItems() {
        List<ItemStack> items = new ArrayList<>();
        RedMaterialItems.items().values().forEach(item -> items.add(new ItemStack(item.get())));
        items.add(new ItemStack(ActivationInfuserContent.ITEM.get()));
        items.add(new ItemStack(LifeFurnaceContent.BLOCK_ITEM.get()));
        items.add(new ItemStack(LifeFurnaceContent.BIOMASS.get()));
        items.add(new ItemStack(LifeFurnaceContent.COMPRESSED_BIOMASS.get()));
        items.add(new ItemStack(LifeFurnaceContent.ULTIMATE_BIOMASS.get()));
        items.add(new ItemStack(com.example.akaishi.forbidden.transmutation.biomass.BiomassConverterContent.ITEM.get()));
        items.add(new ItemStack(SourceTransmutationFurnaceContent.ITEM.get()));
        return items;
    }

    private static Set<ItemStack> expectedItems() {
        Set<ItemStack> expected = ItemStackLinkedSet.createTypeAndTagSet();
        CreativeModeTab.Output output = (stack, visibility) -> expected.add(stack);
        output.accept(AkaishiCodexItems.forbiddenCodex.get());
        output.accept(AkaishiCodexItems.knowledgeFragment.get());
        output.accept(AgaitolosRewards.CROWN_FRAGMENT.get());
        output.accept(AkaishiCodexItems.knowledgeTest.get());
        output.accept(AkaishiForbiddenBlocks.INSCRIPTION_TABLE.get());
        output.accept(BrewingBlocks.OVEN.get());
        output.accept(BrewingBlocks.CRUCIBLE.get());
        output.accept(BrewingItems.WOOD_ASH.get());
        output.accept(BrewingItems.GRASS_ASH.get());
        BrewingItems.addCreativeItems(output);
        UpperFarmContent.addCreativeItems(output);
        ForbiddenOres.addCreativeItems(output);
        terrainItems().forEach(output::accept);
        EmberMasonry.addCreativeItems(output);
        EmberCourtBlocks.addCreativeItems(output);
        AlchemyContent.addCreativeItems(output);
        UpperSettlementContent.addCreativeItems(output);
        UpperMiningContent.addMaterials(output);
        output.accept(UpperFluidContent.BUCKET.get());
        output.accept(UpperWeatherContent.RAIN_CISTERN.get());
        output.accept(UpperWeatherContent.STONE_GUTTER.get());
        SourceAltarContent.addCreativeItems(output);
        output.accept(SourceWorkbenchContent.BLOCK.get());
        RitualContent.addCreativeItems(output);
        output.accept(AkaishiMotherAltarBlocks.CHISHI_MOTHER_ALTAR.get());
        output.accept(AkaishiMotherAltarBlocks.CHISHI_ALTAR_STONE.get());
        output.accept(AkaishiMotherAltarBlocks.CRYING_OBSIDIAN_RED.get());
        output.accept(AkaishiSanityItems.sanityTonic.get());
        output.accept(AkaishiSanityItems.greaterSanityTonic.get());
        output.accept(ForbiddenMaterialItems.goldenMelonSlice.get());
        output.accept(ForbiddenMaterialItems.sculkLifeform.get());
        output.accept(ForbiddenMaterialItems.remnantOldToken.get());
        output.accept(ForbiddenMaterialItems.duskrootSporeSac.get());
        output.accept(ForbiddenMaterialItems.witherCharm.get());
        output.accept(AkaishiMotherAltarBlocks.CHISHI_ESSENCE_BLOCK.get());
        output.accept(AkaishiMagicItems.magicBrush.get());
        ArmorForgeContent.addCreativeItems(output);
        UpperMiningContent.addTools(output);
        output.accept(AkaishiMagicItems.blankMagicCore.get());
        for (MagicSource source : MagicSource.values()) output.accept(MagicCoreItem.blank(source));
        for (AncientSpell spell : AncientSpell.values()) {
            ItemStack core = new ItemStack(AkaishiWandItems.ancientSpellCore.get());
            core.getOrCreateTag().putString(AncientSpellCoreItem.SPELL_TAG, spell.id());
            output.accept(core);
        }
        output.accept(AkaishiMagicItems.inkBottle.get());
        AkaishiMagicItems.inks().values().forEach(ink -> output.accept(ink.get()));
        output.accept(AkaishiWandItems.wand.get());
        AkaishiWandItems.parts().values().forEach(part -> output.accept(part.get()));
        output.accept(ChimeraDropItems.HIDE.get());
        for (String material : FAMILIAR_MATERIALS) output.accept(FamiliarMaterialItems.item(material).get());
        for (var entry : MaterialCatalog.entries()) {
            if (entry.parentId() != null) {
                var raw = new ItemStack(FamiliarMaterialItems.item(entry.itemId().getPath()).get());
                output.accept(FamiliarMaterialItems.activatedCopy(raw));
            }
        }
        familiarItems().forEach(output::accept);
        transmutationItems().forEach(output::accept);
        return expected;
    }

    private static List<ItemStack> terrainItems() {
        return List.of("ash_soil", "ashen_turf", "packed_ash", "cinder_sand", "cinderstone", "banded_cinderstone",
                "porous_cinderstone", "sulfur_crust", "soul_silt", "pale_soulstone", "obsidian_scree", "nether_sulfur_ore", "quartz_cinderstone", "fossil_cinderstone",
                "duskroot_log", "stripped_duskroot_log", "duskroot_planks", "duskroot_foliage",
                "duskroot_sapling", "ash_grass", "soul_bell", "sulfur_bloom", "thin_ash_layer", "scree_rubble", "dark_crust_lichen", "dry_grass_tuft", "ash_thorn_shrub", "cinder_scrub", "weathered_root_remains", "ash_star_flower",
                // NetherBuildingBlocks (step 2, 2026-11-25)
                "cinder_bricks", "cracked_cinder_bricks", "chiseled_cinderstone", "polished_cinderstone", "pale_soul_bricks",
                "chiseled_pale_soulstone", "polished_obsidian_scree", "cinderstone_stairs", "cinderstone_slab", "cinderstone_wall",
                "banded_cinderstone_stairs", "banded_cinderstone_slab", "banded_cinderstone_wall", "cinder_bricks_stairs", "cinder_bricks_slab",
                "cinder_bricks_wall", "polished_cinderstone_stairs", "polished_cinderstone_slab", "polished_cinderstone_wall", "pale_soulstone_stairs",
                "pale_soulstone_slab", "pale_soulstone_wall", "pale_soul_bricks_stairs", "pale_soul_bricks_slab", "pale_soul_bricks_wall",
                "polished_obsidian_scree_stairs", "polished_obsidian_scree_slab", "polished_obsidian_scree_wall", "duskroot_stairs", "duskroot_slab",
                "duskroot_door", "duskroot_trapdoor", "duskroot_fence", "duskroot_fence_gate").stream()
                .map(name -> new ItemStack(BuiltInRegistries.ITEM.get(new ResourceLocation("forbidden_hex", "forbidden_hex_" + name)))).toList();
    }
}
