package com.example.akaishi.forbidden.forge;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.altar.SourceAltarBlockEntity;
import com.example.akaishi.forbidden.api.sanity.SanityCallbacks;
import com.example.akaishi.forbidden.api.sanity.SanityStat;
import com.example.akaishi.forbidden.armor.ForgedArmorItem;
import com.example.akaishi.forbidden.block.entity.AkaishiMotherAltarBlockEntity;
import com.example.akaishi.forbidden.boss.agaitolos.arena.ThroneHall;
import com.example.akaishi.forbidden.brewing.BrewingFumeItem;
import com.example.akaishi.forbidden.brewing.BrewingFumes;
import com.example.akaishi.forbidden.brewing.BrewingPotionData;
import com.example.akaishi.forbidden.codex.CodexGates;
import com.example.akaishi.forbidden.codex.CodexNode;
import com.example.akaishi.forbidden.codex.CodexNodeState;
import com.example.akaishi.forbidden.codex.CodexTable;
import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.ember.EmberKnowledge;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.item.MagicCoreItem;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import com.example.akaishi.forbidden.nether.worldgen.EmberSettlement;
import com.example.akaishi.forbidden.nether.worldgen.IncinerationRuinPiece;
import com.example.akaishi.forbidden.nether.worldgen.PalaceProtection;
import com.example.akaishi.forbidden.nether.worldgen.T1PassagePiece;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.sanity.SanityState;
import com.example.akaishi.forbidden.sanity.SanityThresholds;
import com.example.akaishi.forbidden.sanity.content.SanityBuiltinFirstEncounters;
import com.example.akaishi.forbidden.sanity.content.SanityBuiltinRules;
import com.example.akaishi.forbidden.soul.SoulCrystalData;
import com.example.akaishi.forbidden.unnameable.UnnameableSources;
import com.example.akaishi.forbidden.wand.WandPartCatalog;
import com.example.akaishi.forbidden.wand.WandPartItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Server-side observations and revealed reading stages. Research rewards remain in CodexService. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID)
public final class CodexReadingProgress {
    private static final String PREFIX = "forbidden_hex:codex/reading/";
    private static final List<String> BEASTS = List.of("withered_pig", "withered_cow", "withered_sheep",
            "withered_hoglin", "withered_zoglin", "withered_zombified_piglin", "withered_mountain_horse");
    private static final List<String> FAUNA = List.of("graytail_rock_rat", "ash_beetle", "ember_moth",
            "cinder_feather_crow", "gray_mane_hunter", "obsidian_ambush_lizard");
    private static final Set<String> EMBER_WILDLIFE = Set.of("ash_deer", "sinking_ray", "lava_whale",
            "crystal_crab", "lost_towner");
    private static final Set<String> EMBER_PREDATORS = Set.of("lightless", "moltspine",
            "ember_hound", "moon_hound", "scorch_lizard");
    private static final List<String> TREES = List.of("hawthorn", "rowan", "alder", "elder", "willow");
    private static final Set<String> LOST_WITNESSES = Set.of("withered_remnant", "agaitolos", "chimera");
    private static final List<String> OVERWORLD_RUINS = List.of("woodland_altar", "ruined_herbalist_hut",
            "abandoned_woodland_camp", "ruined_wayside_well");

    private CodexReadingProgress() {}

    static void register() {
        SanityCallbacks.registerValueListener((player, stat, before, after, source) -> {
            if (stat == SanityStat.SAN && after < before && player instanceof ServerPlayer server) mark(server, "san_loss");
        });
        SanityCallbacks.registerThresholdListener((player, threshold, entering) -> {
            if (entering && threshold <= 80 && player instanceof ServerPlayer server) mark(server, "low_sanity");
        });
    }

    public static void mark(ServerPlayer player, String fact) {
        SanityState state = SanityServiceImpl.state(player);
        if (state != null) mark(state, fact);
    }

    public static void observeUnnameable(SanityState state, ResourceLocation source) {
        boolean ritualSource = UnnameableSources.MOTHER_ALTAR.equals(source)
                || UnnameableSources.RITUAL_COMPLETE.equals(source);
        if (ritualSource && seen(state, "unnameable") && state.unnameableSources().remainingTicks(source) <= 0) {
            mark(state, "unnameable_ritual");
        }
        mark(state, "unnameable");
    }

    private static void mark(SanityState state, String fact) {
        state.markCodexUnlock(PREFIX + fact);
    }

    static boolean seen(SanityState state, String fact) {
        return state.hasCodexUnlock(PREFIX + fact);
    }

    private static long witnessed(SanityState state, List<String> ids) {
        return ids.stream().filter(id -> seen(state, "entity/" + id)).count();
    }

    static void updateKnowledge(ServerPlayer player, SanityState state) {
        if (state == null || player.isSpectator() || player instanceof FakePlayer) return;
        boolean baseline = state.codexKnowledgeNeedsBaseline();
        for (CodexNode node : CodexTable.all()) {
            String id = node.id().toString();
            int previous = state.codexNotifiedStage(id);
            int visible = visibleStages(player, state, node);
            if (visible <= previous) continue;
            state.recordCodexKnowledge(id, visible);
            var topic = com.example.akaishi.forbidden.codex.CodexTopics.get(node.id());
            if (topic != null && !topic.experience()) {
                if (baseline || previous == 0 && !state.hasUnreadCodexKnowledge(topic.parentId().toString(), visible)) {
                    state.markCodexKnowledgeRead(id, visible);
                }
                continue;
            }
            if (baseline) {
                state.markCodexKnowledgeRead(id, visible);
            } else {
                String stages = IntStream.rangeClosed(previous + 1, visible).mapToObj(Integer::toString)
                        .collect(Collectors.joining(", "));
                player.sendSystemMessage(Component.translatableWithFallback(
                        "message.forbidden_hex.codex.knowledge_unlocked",
                        "New knowledge: %1$s / %2$s (stage %3$s)",
                        Component.translatable("codex.forbidden_hex.family." + node.family()),
                        Component.translatable(node.nameKey()), stages));
            }
        }
        state.initializeCodexKnowledge();
    }

    static int visibleStages(ServerPlayer player, SanityState state, CodexNode node) {
        var topic = com.example.akaishi.forbidden.codex.CodexTopics.get(node.id());
        if (topic != null) {
            int inherited = visibleStages(player, state, CodexTable.get(topic.parentId()));
            if (inherited < topic.firstStage()) return 0;
            if (topic.experience()) return CodexExperienceNotes.visibleStages(state, topic);
            String fact = topic.fact();
            if (fact.startsWith("ancient/") && !state.hasCodexUnlock(CodexMaterials.savedKey(fact))) return 0;
            var magic = MagicStates.state(player);
            if (fact.startsWith("ink/") && (magic == null || magic.level()
                    < com.example.akaishi.forbidden.magic.table.MagicInkTable.requiredLevel(Integer.parseInt(fact.substring(4))))) return 0;
            if (fact.startsWith("category/") && ReworkWordCatalog.all().stream().noneMatch(word ->
                    word.category().name().equalsIgnoreCase(fact.substring(9))
                            && (ReworkWordCatalog.isTargetWord(word.id()) || magic != null && magic.hasWord(word.id())))) return 0;
            return Math.min(inherited, topic.lastStage());
        }
        if (CodexGates.nodeState(state, node) == CodexNodeState.LOCKED) return 0;
        String path = node.id().getPath();
        boolean known = state.hasCodexNode(node.id().toString());
        float cog = state.cog();
        if (!known && cog < node.cog()) return 0;
        boolean learnedWord = state.hasFirstSeen("forbidden_hex:first_word");
        boolean firstRitual = seen(state, "ritual_success");
        boolean[] passes = switch (path) {
            case "forbidden_codex" -> stages(known, seen(state, "fragment") || learnedWord);
            case "sanity" -> stages(known || seen(state, "san_loss"), seen(state, "sanity_potion"), seen(state, "low_sanity"));
            case "shadows" -> stages(seen(state, "shadow_hit"), cog >= 40);
            case "unnameable" -> stages(seen(state, "unnameable"), cog >= 50, seen(state, "unnameable_ritual"));
            case "ember_nether" -> stages(state.hasFirstSeen(SanityBuiltinFirstEncounters.THE_NETHER.toString()),
                    biomeCount(state) >= 4, biomeCount(state) >= 8);
            case "ember_gate" -> stages(known || state.hasFirstSeen(EmberKnowledge.CORE),
                    known || state.hasFirstSeen(EmberKnowledge.SAMPLE));
            case "ember_realm" -> stages(known || seen(state, "entered_ember"),
                    seen(state, "ember_ward") || seen(state, "ember_deep"));
            case "ember_omens" -> stages(known || seen(state, "entered_ember"),
                    seen(state, "ember_deep") || seen(state, "ember_ward") || seen(state, "ember_predator_seen"));
            case "ember_depths" -> stages(known || seen(state, "entered_ember"),
                    seen(state, "red_fire_essence") || seen(state, "ember_deep"));
            case "ember_craft" -> stages(known || seen(state, "entered_ember"),
                    seen(state, "ancient_alloy_scrap") || seen(state, "ember_salt")
                            || seen(state, "heartcap") || seen(state, "harbor_pattern"));
            case "ember_wildlife" -> stages(known || seen(state, "entered_ember"),
                    seen(state, "ember_wildlife_seen"));
            case "ember_predators" -> stages(known || seen(state, "entered_ember"),
                    seen(state, "ember_predator_seen"));
            case "ember_harbor" -> stages(known || seen(state, "entered_ember"),
                    seen(state, "ember_harbor_bell") || seen(state, "harbor_pattern") || seen(state, "ember_deep"));
            case "nether_ores" -> stages(seen(state, "mined_ore"), seen(state, "metal_dust"), seen(state, "fine_dust"));
            case "withered_beasts" -> {
                long count = witnessed(state, BEASTS);
                yield stages(count >= 1, count >= 4, seen(state, "ride_mountain_horse"));
            }
            case "ash_fauna" -> {
                long count = witnessed(state, FAUNA);
                yield stages(count >= 1, count >= 3, count >= 6);
            }
            case "withered_remnant" -> stages(seen(state, "entity/withered_remnant"), seen(state, "ember_gem"));
            case "incineration" -> stages(seen(state, "incineration"), seen(state, "incineration_cinder"));
            case "ember_court" -> stages(seen(state, "ember_court"), cog >= 60, seen(state, "throne_hall"));
            case "agaitolos" -> stages(seen(state, "entity/agaitolos"), state.hasDamageSeen("forbidden_hex:doom"),
                    seen(state, "agaitolos_crown_fragment"));
            case "source_energy" -> stages(true, seen(state, "source_altar"), seen(state, "source_altar_full"));
            case "candles" -> stages(true, seen(state, "candelabrum"), seen(state, "large_candelabrum"));
            case "altar_implements" -> stages(true, seen(state, "chalice"), seen(state, "immortality_chalice"));
            case "black_goat_mother" -> stages(true, seen(state, "mother_altar"), seen(state, "mother_altar_tier_three"));
            case "soul_crystal" -> stages(true, seen(state, "soul_fragment"), seen(state, "soul_crystal_three"));
            case "words" -> wordStages(player, known || learnedWord, cog);
            case "inscription" -> stages(true, seen(state, "inscription_table"), cog >= 25 && seen(state, "four_words"));
            case "inks" -> stages(true, seen(state, "ink"));
            case "magic_cores" -> stages(true, seen(state, "magic_core_blank"), cog >= 30
                    && seen(state, "core/san") && seen(state, "core/life") && seen(state, "core/dark") && seen(state, "core/white"));
            case "wand" -> stages(true, seen(state, "wand"));
            case "wand_parts" -> stages(true, seen(state, "part/tip") && seen(state, "part/handle") && seen(state, "part/core"));
            case "wand_refined" -> stages(true, seen(state, "part_refined"));
            case "ancient_spells" -> stages(seen(state, "ancient_core"), seen(state, "ancient_cast"));
            case "crushing" -> stages(true, seen(state, "manual_crusher"), seen(state, "fine_dust"));
            case "distilling" -> stages(true, seen(state, "distiller"), seen(state, "refined_fume"));
            case "source_machines" -> stages(true, seen(state, "source_crusher") || seen(state, "source_distiller"),
                    seen(state, "refining_product"));
            case "transmutation" -> stages(true, seen(state, "source_transmutation_furnace"),
                    seen(state, "activated_material"), seen(state, "philosophers_stone"));
            case "life_fusion" -> stages(true, seen(state, "life_furnace"), seen(state, "ultimate_biomass"));
            case "armor_forge" -> stages(true, seen(state, "armor_forge"), seen(state, "forged_armor"));
            case "familiar" -> stages(true, seen(state, "familiar_contract"), seen(state, "skill_book"));
            case "chimera" -> stages(true, seen(state, "chimera_core"), seen(state, "chimera_heart"));
            case "crucible" -> stages(true, seen(state, "crucible"));
            case "oven" -> stages(true, seen(state, "witch_oven"), seen(state, "fume"));
            case "herbs" -> stages(true, seen(state, "herb_seeds"),
                    TREES.stream().filter(tree -> seen(state, "tree/" + tree)).count() >= 3);
            case "fume" -> stages(true, seen(state, "fume"), seen(state, "refined_fume"));
            case "brewing" -> stages(true, seen(state, "brewed_potion"), seen(state, "three_effect_potion"));
            case "ritual" -> stages(true, seen(state, "ritual_core"), firstRitual);
            case "summon_chimera" -> stages(true, seen(state, "entity/chimera"), seen(state, "kill_chimera"));
            default -> stages(true);
        };
        int visible = 0;
        for (boolean pass : passes) {
            if (!pass) break;
            visible++;
        }
        return visible;
    }

    private static boolean[] stages(boolean... passes) {
        return passes;
    }

    private static boolean[] wordStages(ServerPlayer player, boolean firstWord, float cog) {
        var magic = MagicStates.state(player);
        int words = 0;
        var categories = EnumSet.noneOf(ReworkWordCatalog.Category.class);
        if (magic != null) {
            for (var word : ReworkWordCatalog.all()) {
                if (!ReworkWordCatalog.isTargetWord(word.id()) && magic.hasWord(word.id())) {
                    words++;
                    categories.add(word.category());
                }
            }
        }
        return stages(firstWord, cog >= 10 && words >= 5, cog >= 25 && categories.size() >= 5);
    }

    static void observe(ServerPlayer player, ItemStack stack, String itemId) {
        SanityState state = SanityServiceImpl.state(player);
        if (state == null) return;
        if (EmberKnowledge.SAMPLE.equals(itemId)) state.markFirstSeen(EmberKnowledge.SAMPLE);
        if (itemId.startsWith("forbidden_hex:")) {
            String path = itemId.substring("forbidden_hex:".length());
            String name = path.startsWith("forbidden_hex_") ? path.substring("forbidden_hex_".length()) : path;
            switch (name) {
                case "knowledge_fragment" -> mark(state, "fragment");
                case "ember_gem", "incineration_cinder", "agaitolos_crown_fragment", "source_altar", "candelabrum",
                        "large_candelabrum", "chalice", "immortality_chalice", "mother_altar", "soul_fragment",
                        "inscription_table", "magic_core_blank", "wand", "manual_crusher", "distiller", "source_crusher",
                        "source_distiller", "source_transmutation_furnace", "philosophers_stone", "life_furnace",
                        "ultimate_biomass", "armor_forge", "familiar_contract", "chimera_core", "chimera_heart",
                        "crucible", "witch_oven", "ritual_core", "red_fire_essence", "ember_ward",
                        "ancient_alloy_scrap", "ember_salt", "harbor_pattern", "heartcap", "mine_hoist" -> mark(state, name);
                case "moon_spring", "sulfuric_acid" -> mark(state, "refining_product");
                case "soul_crystal" -> {
                    mark(state, "soul_crystal");
                    if (stack.hasTag() && SoulCrystalData.read(stack.getTag()).resonanceTier() >= 3) {
                        mark(state, "soul_crystal_three");
                    }
                }
                default -> {
                    if (name.startsWith("ink_") && !name.equals("ink_bottle")) mark(state, "ink");
                    if (name.startsWith("familiar_skill_book_")) mark(state, "skill_book");
                    if (name.endsWith("_seeds")) mark(state, "herb_seeds");
                    if (name.endsWith("_sapling")) mark(state, "tree/" + name.substring(0, name.length() - 8));
                    if (name.endsWith("_dust")) {
                        if (name.startsWith("fine_")) mark(state, "fine_dust");
                        if (name.startsWith("fine_") || name.startsWith("crude_")) mark(state, "metal_dust");
                    }
                }
            }
            if (FamiliarMaterialItems.isActivated(stack)) mark(state, "activated_material");
        }
        if (stack.getItem() instanceof MagicCoreItem core) {
            mark(state, "core/" + core.source().id());
            int words = 0;
            for (int i = 0; i < MagicCoreItem.SLOTS; i++) {
                if (!MagicCoreItem.rawWord(stack, i).isEmpty()) words++;
            }
            if (words >= 4) mark(state, "four_words");
        } else if (stack.getItem() instanceof WandPartItem part) {
            mark(state, "part/" + part.def().kind().name().toLowerCase(java.util.Locale.ROOT));
            var catalog = WandPartCatalog.all().get(part.def().id());
            if (catalog != null && isRefined(catalog.tier())) mark(state, "part_refined");
        } else if (stack.getItem() instanceof BrewingFumeItem) {
            var kind = BrewingFumeItem.kind(stack);
            if (BrewingFumes.isAllowed(kind)) mark(state, "fume");
            if (kind != null && BrewingFumes.REFINED.contains(kind)) {
                mark(state, "refined_fume");
                mark(state, "refining_product");
            }
        } else if (stack.getItem() instanceof PotionItem) {
            var potion = BuiltInRegistries.POTION.getKey(PotionUtils.getPotion(stack));
            if (potion != null && potion.getNamespace().equals(AkaishiMod.MOD_ID)
                    && potion.getPath().endsWith("sanity_restore")) mark(state, "sanity_potion");
        } else if (stack.getItem() instanceof ForgedArmorItem) {
            mark(state, "forged_armor");
        }
        if (stack.hasTag() && stack.getTag().contains(BrewingPotionData.TAG)) {
            BrewingPotionData.read(stack).ifPresent(data -> {
                mark(state, "brewed_potion");
                if (data.customEffects().size() + data.effects().size() >= 3) mark(state, "three_effect_potion");
            });
        }
    }

    private static boolean isRefined(String tier) {
        return tier.equals("advanced") || tier.equals("ultimate") || tier.equals("apex");
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || !event.getState().requiresCorrectToolForDrops()
                || !player.hasCorrectToolForDrops(event.getState())) return;
        var block = BuiltInRegistries.BLOCK.getKey(event.getState().getBlock());
        if (block.getNamespace().equals(AkaishiMod.MOD_ID) && block.getPath().endsWith("_ore")) mark(player, "mined_ore");
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getAmount() <= 0) return;
        var source = event.getSource();
        if (source.getEntity() != null && entityPath(source.getEntity()).equals("shadow")) mark(player, "shadow_hit");
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onKill(LivingDeathEvent event) {
        if (!entityPath(event.getEntity()).equals("chimera")) return;
        if (event.getSource().getEntity() instanceof ServerPlayer player && personalKill(event.getSource(), player)) {
            if (inSight(player, event.getEntity())) mark(player, "entity/chimera");
            mark(player, "kill_chimera");
        }
    }

    static boolean personalKill(DamageSource source, ServerPlayer player) {
        if (player instanceof FakePlayer) return false;
        var direct = source.getDirectEntity();
        return direct == player && source.is(DamageTypes.PLAYER_ATTACK)
                || direct instanceof Projectile projectile && projectile.getOwner() == player;
    }

    @SubscribeEvent
    public static void onAltarInspect(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var block = player.serverLevel().getBlockEntity(event.getPos());
        if (block instanceof SourceAltarBlockEntity altar) {
            mark(player, "source_altar");
            SourceAltarBlockEntity controller = altar.controller();
            if (controller != null && controller.isOperational() && controller.receiveCapacity() == 0) {
                mark(player, "source_altar_full");
            }
        } else if (block instanceof AkaishiMotherAltarBlockEntity altar) {
            mark(player, "mother_altar");
            if (altar.getStructureTier() >= 3) mark(player, "mother_altar_tier_three");
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player.isSpectator() || player instanceof FakePlayer) return;
        SanityState state = SanityServiceImpl.state(player);
        if (state == null) return;
        // Login listeners have now delivered the book and scanned existing possessions.
        if (!state.codexKnowledgeInitialized()) updateKnowledge(player, state);
        if (player.tickCount % 20 != 0) return;
        if (state.san() < state.effectiveMax()) mark(state, "san_loss");
        if (SanityThresholds.percentOf(state) <= 80) mark(state, "low_sanity");
        if (SanityBuiltinRules.hasUnnameable(player)) mark(state, "unnameable");
        if (player.getVehicle() != null && entityPath(player.getVehicle()).equals("withered_mountain_horse")) {
            mark(state, "ride_mountain_horse");
        }

        var level = player.serverLevel();
        var pos = player.blockPosition();
        boolean inNether = level.dimension() == Level.NETHER;
        boolean inEmber = level.dimension() == EmberGate.EMBER;
        if (inNether) {
            level.getBiome(pos).unwrapKey().filter(key -> key.location().getNamespace().equals(AkaishiMod.MOD_ID))
                    .ifPresent(key -> {
                        String path = key.location().getPath();
                path = path.substring(path.lastIndexOf('/') + 1);
                        if (NETHER_BIOMES.contains(path)) mark(state, "biome/" + path);
                    });
            observeNetherStructures(player, state, pos);
        } else if (inEmber) {
            mark(state, "entered_ember");
            if (pos.getY() <= -120 || EmberSettlement.deepExposure(level, pos) >= 1) mark(state, "ember_deep");
            observeNetherStructures(player, state, pos);
        }
        if (level.dimension() == Level.OVERWORLD) observeOverworldStructures(player, state);
        boolean scanNether = (inNether || inEmber) && (witnessed(state, BEASTS) < 4
                || !seen(state, "entity/withered_cow")
                || !seen(state, "entity/withered_sheep") || !seen(state, "entity/withered_mountain_horse")
                || witnessed(state, FAUNA) < FAUNA.size() || !seen(state, "entity/withered_remnant")
                || seen(state, "ember_court") && !seen(state, "entity/agaitolos")
                || inEmber && (!seen(state, "ember_wildlife_seen") || !seen(state, "ember_predator_seen")));
        boolean scanChimera = level.dimension() == Level.OVERWORLD && !seen(state, "entity/chimera");
        if (scanNether || scanChimera) {
            for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(24),
                    candidate -> candidate.isAlive() && candidate != player)) {
                String path = entityPath(entity);
                boolean emberNative = inEmber && EMBER_WILDLIFE.contains(path);
                boolean emberPredator = inEmber && EMBER_PREDATORS.contains(path);
                boolean relevant = path.equals("chimera") ? scanChimera
                        : scanNether && (emberNative || emberPredator || LOST_WITNESSES.contains(path) || BEASTS.contains(path) || FAUNA.contains(path));
                if (!relevant) continue;
                if (inSight(player, entity)) {
                    if (!seen(state, "entity/" + path)) mark(state, "entity/" + path);
                    if (emberNative) mark(state, "ember_wildlife_seen");
                    if (emberPredator) mark(state, "ember_predator_seen");
                }
            }
        }
        updateKnowledge(player, state);
        CodexReadingSync.refreshKnowledgeView(player);
    }

    private static boolean inSight(ServerPlayer player, LivingEntity entity) {
        var direction = entity.getEyePosition().subtract(player.getEyePosition()).normalize();
        return player.getLookAngle().dot(direction) >= 0.65 && player.hasLineOfSight(entity);
    }

    static long exploredStructures(SanityState state) {
        return OVERWORLD_RUINS.stream().filter(path -> seen(state, "experience/exploration/" + path)).count()
                + (seen(state, "incineration") ? 1 : 0) + (seen(state, "ember_court") ? 1 : 0);
    }

    /** Inspect only already loaded chunks. Never locate, generate or load a distant structure start. */
    private static void observeOverworldStructures(ServerPlayer player, SanityState state) {
        if (!player.isAlive() || exploredStructures(state) >= 2) return;
        var level = player.serverLevel();
        var pos = player.blockPosition();
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return;
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var entry : chunk.getAllReferences().entrySet()) {
            var id = registry.getKey(entry.getKey());
            if (id == null || !id.getNamespace().equals(AkaishiMod.MOD_ID) || !OVERWORLD_RUINS.contains(id.getPath())) continue;
            String fact = "experience/exploration/" + id.getPath();
            if (seen(state, fact)) continue;
            for (long reference : entry.getValue()) {
                var origin = level.getChunkSource().getChunkNow(ChunkPos.getX(reference), ChunkPos.getZ(reference));
                if (origin == null) continue;
                var start = origin.getStartForStructure(entry.getKey());
                if (start != null && start.isValid() && start.getPieces().stream()
                        .anyMatch(piece -> piece.getBoundingBox().isInside(pos))) {
                    mark(state, fact);
                    break;
                }
            }
        }
    }

    private static void observeNetherStructures(ServerPlayer player, SanityState state, BlockPos pos) {
        var level = player.serverLevel();
        if (seen(state, "incineration") && seen(state, "throne_hall") || !level.hasChunkAt(pos)) return;
        var palace = PalaceProtection.partitionAt(level, pos);
        if (palace.isPresent()) {
            mark(state, "ember_court");
            if (ThroneHall.of(palace.get()).inNave(pos)) mark(state, "throne_hall");
        }
        var structures = level.structureManager();
        for (var structure : structures.getAllStructuresAt(pos).keySet()) {
            var start = structures.getStructureWithPieceAt(pos, structure);
            if (!start.isValid()) continue;
            for (var piece : start.getPieces()) {
                if (!piece.getBoundingBox().isInside(pos)) continue;
                if (piece instanceof IncinerationRuinPiece) mark(state, "incineration");
                if (piece instanceof T1PassagePiece) mark(state, "ember_court");
            }
        }
    }

    private static String entityPath(net.minecraft.world.entity.Entity entity) {
        var key = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        return key.getNamespace().equals(AkaishiMod.MOD_ID) ? key.getPath() : "";
    }

    private static final List<String> NETHER_BIOMES = List.of(
            "ashen_meadow", "duskroot_woodland", "cinder_hills", "soullight_hollows",
            "obsidian_tables", "ash_caverns", "sulfur_rifts", "rootbound_caves");

    private static long biomeCount(SanityState state) {
        return NETHER_BIOMES.stream().filter(path -> seen(state, "biome/" + path)).count();
    }
}
