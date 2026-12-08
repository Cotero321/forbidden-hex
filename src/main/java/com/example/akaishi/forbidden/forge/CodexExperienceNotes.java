package com.example.akaishi.forbidden.forge;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.codex.CodexTopics;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.brewing.BrewingFumeItem;
import com.example.akaishi.forbidden.brewing.BrewingFumes;
import com.example.akaishi.forbidden.brewing.BrewingPlants;
import com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout;
import com.example.akaishi.forbidden.familiar.core.FamiliarData;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.sanity.SanityState;
import com.example.akaishi.forbidden.soul.SoulContent;
import com.example.akaishi.forbidden.soul.SoulCrystalData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

/** Small, passive field notes backed by the existing reading facts, without research rewards. */
public final class CodexExperienceNotes {
    private static final ResourceLocation SOURCE_SILK = new ResourceLocation(AkaishiMod.MOD_ID, "source_silk");
    private static final ResourceLocation SKIP_NIGHT = new ResourceLocation(AkaishiMod.MOD_ID, "white_skip_night");
    private static final String SILK = "experience/source_silk/";
    private static final String NIGHT = "experience/skip_night/";
    private static final String COW = "experience/withered_cow/";

    private CodexExperienceNotes() {}

    static int visibleStages(SanityState state, CodexTopics.Topic topic) {
        // A later practical observation also supplies the earlier general notes. It never
        // fabricates an earlier personal action or requires repeating actions in a set order.
        int visible = switch (topic.fact()) {
            case "experience/source_silk" -> seen(state, SILK + "activated") ? 3
                    : seen(state, SILK + "crafted") ? 2
                    : state.hasCodexUnlock(CodexMaterials.savedKey(SOURCE_SILK.toString()))
                    || state.hasCodexUnlock(CodexMaterials.savedKey(SOURCE_SILK + "/active")) ? 1 : 0;
            case "experience/skip_night" -> seen(state, NIGHT + "completed") ? 3
                    : seen(state, NIGHT + "powered") ? 2 : seen(state, NIGHT + "started") ? 1 : 0;
            case "experience/withered_cow" -> seen(state, COW + "milked") ? 3
                    : seen(state, COW + "fed") ? 2 : seen(state, "entity/withered_cow") ? 1 : 0;
            case "experience/materials" -> rank(CodexMaterials.hasTransmutationMaterial(state),
                    seen(state, "experience/materials/processed"), seen(state, "experience/materials/activated"));
            case "experience/crushing" -> rank(seen(state, "manual_crusher"),
                    seen(state, "experience/crushing/coarse"), seen(state, "experience/crushing/fine"));
            case "experience/distilling" -> rank(seen(state, "distiller"),
                    seen(state, "experience/distilling/distilled"), seen(state, "experience/distilling/refined"));
            case "experience/source_machines" -> rank(seen(state, "source_crusher") || seen(state, "source_distiller"),
                    seen(state, "experience/source_machines/crushed"), seen(state, "experience/source_machines/distilled"));
            case "experience/biomass" -> rank(seen(state, "life_furnace") || seen(state, "experience/biomass/compressed"),
                    seen(state, "experience/biomass/compressed"), seen(state, "experience/biomass/converted"));
            case "experience/fumes" -> rank(seen(state, "witch_oven"), seen(state, "fume"),
                    seen(state, "experience/fumes/refined"));
            case "experience/brewing" -> rank(seen(state, "crucible"), seen(state, "brewed_potion"),
                    seen(state, "experience/brewing/completed"));
            case "experience/source_energy" -> rank(seen(state, "source_altar"), seen(state, "source_altar_full"),
                    seen(state, "experience/source_energy/used"));
            case "experience/inscription" -> rank(seen(state, "inscription_table"), seen(state, "ink"),
                    seen(state, "experience/inscription/engraved"));
            case "experience/white_rituals", "experience/red_rituals", "experience/ender_rituals" ->
                    rank(seen(state, topic.fact() + "/started"), seen(state, topic.fact() + "/powered"),
                            seen(state, topic.fact() + "/completed"));
            case "experience/withered_sheep" -> rank(seen(state, "entity/withered_sheep"),
                    seen(state, "experience/withered_sheep/fed"), seen(state, "experience/withered_sheep/sheared"));
            case "experience/mountain_horse" -> rank(seen(state, "entity/withered_mountain_horse"),
                    seen(state, "ride_mountain_horse"), seen(state, "experience/mountain_horse/dashed"));
            case "experience/plants" -> rank(seen(state, "herb_seeds") || BrewingPlants.TREES.stream()
                    .anyMatch(tree -> seen(state, "tree/" + tree)), seen(state, "experience/plants/grown"),
                    seen(state, "experience/plants/converted"));
            case "experience/familiar" -> rank(seen(state, "familiar_contract"),
                    seen(state, "experience/familiar/established"), seen(state, "experience/familiar/refitted"));
            case "experience/wand" -> practicalStages(state, topic, seen(state, "wand"),
                    seen(state, "experience/wand/completed") || seen(state, "ancient_cast"));
            case "experience/armor" -> practicalStages(state, topic, seen(state, "armor_forge") || seen(state, "forged_armor"),
                    seen(state, "experience/armor/parts") || seen(state, "experience/armor/assembled"));
            case "experience/soul" -> practicalStages(state, topic, seen(state, "soul_fragment") || seen(state, "soul_crystal"),
                    seen(state, "experience/soul/upgraded"));
            case "experience/exploration" -> practicalStages(state, topic,
                    CodexReadingProgress.exploredStructures(state) >= 1, CodexReadingProgress.exploredStructures(state) >= 2);
            default -> 0;
        };
        return visible == 3 && topic.lastStage() == 4 && state.hasCodexNode(topic.parentId().toString()) ? 4 : visible;
    }

    private static int practicalStages(SanityState state, CodexTopics.Topic topic, boolean contact, boolean practice) {
        return practice ? state.hasCodexNode(topic.parentId().toString()) ? 3 : 2 : contact ? 1 : 0;
    }

    private static int rank(boolean contact, boolean observation, boolean practice) {
        return practice ? 3 : observation ? 2 : contact ? 1 : 0;
    }

    public static void sourceWorkbenchCompleted(Player operator, ItemStack output) {
        if (isSourceSilk(output) && !FamiliarMaterialItems.isActivated(output)) record(operator, SILK + "crafted");
        if (CodexMaterials.isTransmutationMaterial(output)) record(operator, "experience/materials/processed");
        if (output.is(SoulContent.SOUL_CRYSTAL.get()) && output.hasTag()
                && SoulCrystalData.read(output.getTag()).resonanceTier() >= 2) record(operator, "experience/soul/upgraded");
    }

    /** Called after growth has changed the world, including bonemeal growth. */
    public static void plantMatured(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)
                && BrewingPlants.HERBS.stream().anyMatch(herb -> state.is(BrewingPlants.crop(herb)))) {
            witness(level, pos, "experience/plants/grown");
        }
    }

    public static void treeGrown(ServerLevel level, BlockPos pos) { witness(level, pos, "experience/plants/grown"); }

    public static void plantConverted(ServerLevel level, BlockPos pos, java.util.List<ItemStack> outputs) {
        boolean plants = outputs.stream().filter(stack -> !stack.isEmpty()).anyMatch(stack ->
                BrewingPlants.HERBS.stream().anyMatch(herb -> stack.is(BrewingPlants.seed(herb)))
                || BrewingPlants.TREES.stream().anyMatch(tree -> stack.is(BrewingPlants.sapling(tree).asItem())));
        if (plants) witness(level, pos, "experience/plants/converted");
    }

    /** A completed session may have released a projectile or met resistance; it proves no hit. */
    public static void wandCompleted(Player caster) { record(caster, "experience/wand/completed"); }

    public static void familiarEstablished(ServerLevel level, FamiliarData result) {
        if (result.owner() != null) record(level.getServer().getPlayerList().getPlayer(result.owner()), "experience/familiar/established");
    }

    public static void familiarRefitted(Player operator) { record(operator, "experience/familiar/refitted"); }

    public static void armorCompleted(ServerLevel level, BlockPos pos, int finishedSlot) {
        if (level.getBlockEntity(pos) instanceof com.example.akaishi.forbidden.armor.ArmorForgeBlockEntity forge) {
            ItemStack result = forge.getItem(finishedSlot);
            if (result.getItem() instanceof com.example.akaishi.forbidden.weapon.ForgedWeaponItem
                    || com.example.akaishi.forbidden.weapon.WeaponForgePart.forPart(result) != null) return;
        }
        witness(level, pos, finishedSlot == ArmorForgeSlotLayout.PART_RESULT
                ? "experience/armor/parts" : "experience/armor/assembled");
    }

    public static void activationCompleted(ServerLevel level, BlockPos pos, ItemStack output) {
        if (!FamiliarMaterialItems.isActivated(output)) return;
        if (isSourceSilk(output)) witness(level, pos, SILK + "activated", "experience/materials/activated", "experience/source_energy/used");
        else if (CodexMaterials.isTransmutationMaterial(output)) witness(level, pos,
                "experience/materials/activated", "experience/source_energy/used");
    }

    public static void ritualStarted(ServerLevel level, BlockPos core, Player initiator, RitualDefinition ritual) {
        String fact = ritualFact(ritual, "started");
        record(initiator, fact);
        if (SKIP_NIGHT.equals(ritual.id())) {
            record(initiator, NIGHT + "started");
            witness(level, core, fact, NIGHT + "started");
        } else witness(level, core, fact);
    }

    public static void ritualPowered(ServerLevel level, BlockPos core, RitualDefinition ritual) {
        if (SKIP_NIGHT.equals(ritual.id())) witness(level, core,
                ritualFact(ritual, "powered"), NIGHT + "powered", "experience/source_energy/used");
        else witness(level, core, ritualFact(ritual, "powered"), "experience/source_energy/used");
    }

    public static void ritualCompleted(Player initiator, RitualDefinition ritual) {
        record(initiator, ritualFact(ritual, "completed"));
        if (SKIP_NIGHT.equals(ritual.id())) record(initiator, NIGHT + "completed");
    }

    private static String ritualFact(RitualDefinition ritual, String event) {
        String group = switch (ritual.category()) {
            case OVERWORLD -> "white";
            case NETHER -> "red";
            case END -> "ender";
        };
        return "experience/" + group + "_rituals/" + event;
    }

    public static void materialTransmuted(ServerLevel level, BlockPos pos) {
        witness(level, pos, "experience/materials/processed", "experience/source_energy/used");
    }

    public static void crushingCompleted(ServerLevel level, BlockPos pos, int mode, boolean sourcePowered) {
        String fact = "experience/crushing/" + (mode == 0 ? "coarse" : "fine");
        if (sourcePowered) witness(level, pos, fact, "experience/source_machines/crushed", "experience/source_energy/used");
        else witness(level, pos, fact);
    }

    public static void distillingCompleted(ServerLevel level, BlockPos pos, boolean refining, boolean sourcePowered, ItemStack output) {
        String fact = "experience/distilling/" + (refining ? "refined" : "distilled");
        var fume = BrewingFumeItem.kind(output);
        boolean refinedFume = output.getItem() instanceof BrewingFumeItem
                && fume != null && BrewingFumes.REFINED.contains(fume);
        if (refinedFume) witness(level, pos, fact, "experience/fumes/refined");
        else witness(level, pos, fact);
        if (sourcePowered) witness(level, pos, "experience/source_machines/distilled", "experience/source_energy/used");
    }

    public static void biomassCompleted(ServerLevel level, BlockPos pos, boolean lifeFurnace) {
        witness(level, pos, "experience/biomass/" + (lifeFurnace ? "converted" : "compressed"), "experience/source_energy/used");
    }

    public static void brewingCompleted(ServerLevel level, BlockPos pos) {
        witness(level, pos, "experience/brewing/completed");
    }

    public static void inscriptionCompleted(Player player) { record(player, "experience/inscription/engraved"); }

    public static void sheepFed(Player player) {
        record(player, "entity/withered_sheep");
        record(player, "experience/withered_sheep/fed");
    }

    public static void sheepSheared(Player player) {
        record(player, "entity/withered_sheep");
        record(player, "experience/withered_sheep/sheared");
    }

    public static void horseDashed(Player player) {
        record(player, "entity/withered_mountain_horse");
        record(player, "experience/mountain_horse/dashed");
    }

    public static void cowFed(Player player) {
        record(player, "entity/withered_cow");
        record(player, COW + "fed");
    }

    public static void cowMilked(Player player) {
        record(player, "entity/withered_cow");
        record(player, COW + "milked");
    }

    private static boolean isSourceSilk(ItemStack stack) {
        return !stack.isEmpty() && SOURCE_SILK.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    private static boolean seen(SanityState state, String fact) { return CodexReadingProgress.seen(state, fact); }

    private static void record(Player player, String fact) {
        if (player instanceof ServerPlayer server && server.isAlive() && !server.isSpectator()
                && !(server instanceof FakePlayer)) CodexReadingProgress.mark(server, fact);
    }

    /** Event-driven, eight-block observation; nearby players behind walls or looking away learn nothing. */
    private static void witness(ServerLevel level, BlockPos pos, String... facts) {
        Vec3 target = Vec3.atCenterOf(pos);
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator() || player instanceof FakePlayer
                    || player.getEyePosition().distanceToSqr(target) > 64) continue;
            SanityState state = SanityServiceImpl.state(player);
            if (state == null || java.util.Arrays.stream(facts).allMatch(fact -> seen(state, fact))) continue;
            Vec3 direction = target.subtract(player.getEyePosition());
            if (player.getLookAngle().dot(direction.normalize()) < 0.65) continue;
            var hit = level.clip(new ClipContext(player.getEyePosition(), target,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos)) {
                for (String fact : facts) record(player, fact);
            }
        }
    }
}
