package com.example.akaishi.forbidden.forge;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.codex.CodexTable;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellCoreItem;
import com.example.akaishi.forbidden.wand.WandItem;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.sanity.SanityState;
import com.example.akaishi.forbidden.wand.WandPartCatalog;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Persistent first possession, including ordinary and activated forms of the same item. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID)
public final class CodexMaterials {
    private static final String PREFIX = "forbidden_hex:codex/seen_material/";
    private static final String ACTIVE_SUFFIX = "/active";
    // These material forms already occupy positions in the v1 identity and v3 research bitsets.
    private static final Map<String, ChapterStage> ORIGINAL_STAGES = originalStages();
    private static final Map<String, ChapterStage> CHAPTER_STAGES = chapterStages();
    private static final Set<String> MATERIALS = catalog();
    static final List<String> ORDER = List.copyOf(MATERIALS);

    private record ChapterStage(ResourceLocation chapter, int stage) {}

    private CodexMaterials() {}

    public static String key(String item, boolean activated) {
        return activated ? item + ACTIVE_SUFFIX : item;
    }

    public static boolean requiresChapter(String item) {
        return CHAPTER_STAGES.containsKey(item);
    }

    static boolean understands(SanityState state, String key) {
        String item = key.endsWith(ACTIVE_SUFFIX)
                ? key.substring(0, key.length() - ACTIVE_SUFFIX.length()) : key;
        ChapterStage requirement = CHAPTER_STAGES.get(item);
        if (requirement == null) return true;
        String chapter = requirement.chapter().toString();
        return state.hasCodexNode(chapter) && state.codexNotifiedStage(chapter) >= requirement.stage();
    }

    public static String appendixItem(String suffix) {
        String path = suffix.substring("appendix.".length());
        return AkaishiMod.MOD_ID + ":" + switch (path) {
            case "moon_salt", "sulfurous_acid", "quicklime", "philosophers_stone", "slaked_lime_bottle",
                    "wood_ash", "grass_ash", "transmutation_dust" -> "forbidden_hex_" + path;
            default -> path;
        };
    }

    private static Map<String, ChapterStage> chapterStages() {
        Map<String, ChapterStage> stages = new HashMap<>(ORIGINAL_STAGES);
        // Every appendix requires first possession and learning its chapter. Existing later stages take precedence.
        for (var chapter : CodexTable.all()) {
            for (var page : chapter.pages()) {
                if (page.suffix().startsWith("appendix.")) {
                    stages.putIfAbsent(appendixItem(page.suffix()),
                            new ChapterStage(chapter.id(), Math.max(1, page.stageIndex())));
                }
            }
        }
        return Map.copyOf(stages);
    }

    private static Map<String, ChapterStage> originalStages() {
        Map<String, ChapterStage> stages = new HashMap<>();
        require(stages, "transmutation", 1,
                "abyssal_slime", "abyssal_soft_hide", "alchemical_white_salt", "antimagic_crystal", "ash_crystal",
                "aurum", "blood_iron", "conductive_alloy", "corroded_copper", "dream_crystal", "flawless_silver",
                "fool_gold_block", "ice_frost_hide", "molten_fiber", "molten_steel", "moonshadow_silver",
                "polar_silver", "shadow_iron", "sinking_lead", "soul_bone_block", "source_energy_crystal",
                "source_energy_fiber", "source_silk", "source_superconducting_fabric", "source_superconducting_gold",
                "star_dragon_hide", "star_mithril", "starlight_stone", "storm_copper", "transmutation_core",
                "void_obsidian");
        require(stages, "transmutation", 2,
                "moonlight_brocade", "bone_leather", "strong_acid_soft_hide", "soul_binding_band", "void_fine_silk",
                "source_weave", "shadow_beast_hide", "thunder_beast_hide", "pure_dragon_hide", "glow_hide",
                "dream_skin", "holy_light_thread", "extreme_cold_fiber", "thunder_thread", "corrupted_thread",
                "active_vine_silk", "abyssal_soft_thread", "scorching_sun_brocade", "underworld_soul_silk",
                "antimagic_silk", "flourishing_brocade", "thunderlight_luo_silk", "dream_gauze", "frost_spun_silk");
        require(stages, "transmutation", 4, "philosophers_stone", "sage_alloy", "sage_brocade", "sage_hide");
        require(stages, "life_fusion", 1, "active_protoplasm", "red_material");
        require(stages, "life_fusion", 2, "biomass", "compressed_biomass", "ultimate_biomass");
        require(stages, "chimera", 1, "chimera_stitched_hide");
        return Map.copyOf(stages);
    }

    private static void require(Map<String, ChapterStage> stages, String chapter, int stage, String... materials) {
        ChapterStage requirement = new ChapterStage(new ResourceLocation(AkaishiMod.MOD_ID, chapter), stage);
        for (String material : materials) {
            stages.put(appendixItem("appendix." + material), requirement);
        }
    }

    private static Set<String> catalog() {
        Set<String> result = new TreeSet<>();
        for (var part : WandPartCatalog.all().values()) {
            result.add(key(part.materialItem(), part.activated()));
        }
        for (var node : CodexTable.all()) {
            for (var page : node.pages()) {
                if (page.suffix().startsWith("appendix.")) {
                    result.add(appendixItem(page.suffix()));
                }
            }
        }
        // Keep reserved variant bits stable. Actual new wand-material variants also enter through WandPartCatalog above.
        for (String item : ORIGINAL_STAGES.keySet()) {
            result.add(key(item, true));
        }
        for (AncientSpell spell : AncientSpell.values()) {
            result.add("ancient/" + spell.id());
        }
        return result;
    }

    static String savedKey(String material) {
        return PREFIX + material.replace(':', '/');
    }

    static boolean isTransmutationMaterial(ItemStack stack) {
        var entry = CHAPTER_STAGES.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        return !stack.isEmpty() && entry != null && entry.chapter().getPath().equals("transmutation");
    }

    static boolean hasTransmutationMaterial(SanityState state) {
        return CHAPTER_STAGES.entrySet().stream().anyMatch(entry -> entry.getValue().chapter().getPath().equals("transmutation")
                && (state.hasCodexUnlock(savedKey(entry.getKey())) || state.hasCodexUnlock(savedKey(key(entry.getKey(), true)))));
    }

    static void observe(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) return;
        String item = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        String key = key(item, FamiliarMaterialItems.isActivated(stack));
        var state = SanityServiceImpl.state(player);
        if (state == null) return;
        if (MATERIALS.contains(key)) state.markCodexUnlock(savedKey(key));
        ItemStack core = stack.getItem() instanceof WandItem ? WandItem.spell(stack) : stack;
        AncientSpell spell = AncientSpellCoreItem.spell(core);
        if (spell != null) {
            state.markCodexUnlock(savedKey("ancient/" + spell.id()));
            CodexReadingProgress.mark(player, "ancient_core");
        }
        CodexReadingProgress.observe(player, stack, item);
    }

    private static void watch(ServerPlayer player, AbstractContainerMenu menu) {
        menu.addSlotListener(new ContainerListener() {
            @Override
            public void slotChanged(AbstractContainerMenu changed, int slot, ItemStack stack) {
                if (changed.getSlot(slot).container == player.getInventory()) observe(player, stack);
            }

            @Override
            public void dataChanged(AbstractContainerMenu changed, int field, int value) {}
        });
    }

    private static void join(ServerPlayer player) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) observe(player, inventory.getItem(i));
        watch(player, player.inventoryMenu);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) join(player);
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) join(player);
    }

    @SubscribeEvent
    public static void openMenu(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player) watch(player, event.getContainer());
    }

    @SubscribeEvent
    public static void pickUp(PlayerEvent.ItemPickupEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) observe(player, event.getStack());
    }

    @SubscribeEvent
    public static void craft(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) observe(player, event.getCrafting());
    }
}
