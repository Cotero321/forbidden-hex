package com.example.akaishi.forbidden.forge;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.codex.CodexTopics;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.sanity.SanityState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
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
            default -> 0;
        };
        return visible == 3 && state.hasCodexNode(topic.parentId().toString()) ? 4 : visible;
    }

    public static void sourceWorkbenchCompleted(Player operator, ItemStack output) {
        if (isSourceSilk(output) && !FamiliarMaterialItems.isActivated(output)) record(operator, SILK + "crafted");
    }

    public static void activationCompleted(ServerLevel level, BlockPos pos, ItemStack output) {
        if (isSourceSilk(output) && FamiliarMaterialItems.isActivated(output)) witness(level, pos, SILK + "activated");
    }

    public static void ritualStarted(ServerLevel level, BlockPos core, Player initiator, ResourceLocation ritual) {
        if (!SKIP_NIGHT.equals(ritual)) return;
        record(initiator, NIGHT + "started");
        witness(level, core, NIGHT + "started");
    }

    public static void ritualPowered(ServerLevel level, BlockPos core, ResourceLocation ritual) {
        if (SKIP_NIGHT.equals(ritual)) witness(level, core, NIGHT + "powered");
    }

    public static void ritualCompleted(Player initiator, ResourceLocation ritual) {
        if (SKIP_NIGHT.equals(ritual)) record(initiator, NIGHT + "completed");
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
    private static void witness(ServerLevel level, BlockPos pos, String fact) {
        Vec3 target = Vec3.atCenterOf(pos);
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator() || player instanceof FakePlayer
                    || player.getEyePosition().distanceToSqr(target) > 64) continue;
            Vec3 direction = target.subtract(player.getEyePosition());
            if (player.getLookAngle().dot(direction.normalize()) < 0.65) continue;
            var hit = level.clip(new ClipContext(player.getEyePosition(), target,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos)) record(player, fact);
        }
    }
}
