package com.example.akaishi.forbidden.forge;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.item.AkaishiCodexItem;
import com.example.akaishi.forbidden.multiblock.AkaishiGoatAltarTiersStructure;
import com.example.akaishi.forbidden.multiblock.AkaishiGoatAltarTiersStructure.GuideCell;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One-click build for the codex altar projection. The client only names the anchor and tier; the server
 * re-derives every cell, checks reach, permissions, obstructions and materials, then places blocks bottom-up
 * and spends one matching item per block from the player's inventory (creative players spend nothing).
 * An incomplete or cancelled placement leaves the inventory and the altar unchanged.
 */
public final class CodexProjectionBuild {
    private static final ResourceLocation CHANNEL = new ResourceLocation(AkaishiMod.MOD_ID, "codex_projection_build");
    private static final String MESSAGES = "codex.forbidden_hex.projection.";
    private static final double RANGE_SQUARED = 64.0 * 64.0;

    public enum Result { INVALID, TOO_FAR, NOT_LOADED, OBSTRUCTED, MISSING, ALREADY_COMPLETE, DENIED, BUILT }

    private record Planned(BlockPos position, GuideCell cell) {
    }

    private CodexProjectionBuild() {
    }

    public static void register() {
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, CHANNEL, (buf, context) -> {
            if (buf.readableBytes() != 9) {
                return;
            }
            BlockPos anchor = buf.readBlockPos();
            int tier = buf.readUnsignedByte();
            context.queue(() -> {
                if (context.getPlayer() instanceof ServerPlayer player) {
                    build(player, anchor, tier);
                }
            });
        });
    }

    /** Client side: ask the server to build the projected altar. */
    public static void send(BlockPos anchor, int tier) {
        if (NetworkManager.canServerReceive(CHANNEL)) {
            var buffer = new FriendlyByteBuf(Unpooled.buffer(9));
            buffer.writeBlockPos(anchor);
            buffer.writeByte(tier);
            NetworkManager.sendToServer(CHANNEL, buffer);
        }
    }

    public static Result build(ServerPlayer player, BlockPos anchor, int tier) {
        if (tier < 1 || tier > 3 || !player.isAlive() || player.isSpectator() || !holdsCodex(player)) {
            return Result.INVALID;
        }
        if (!player.mayBuild()) {
            message(player, "build_denied");
            return Result.DENIED;
        }
        if (player.distanceToSqr(Vec3.atCenterOf(anchor)) > RANGE_SQUARED) {
            message(player, "build_far");
            return Result.TOO_FAR;
        }
        ServerLevel level = player.serverLevel();
        if (level.captureBlockSnapshots || level.restoringBlockSnapshots) {
            message(player, "build_denied");
            return Result.DENIED;
        }
        List<Planned> plan = new ArrayList<>();
        for (GuideCell cell : AkaishiGoatAltarTiersStructure.placementGuide(tier)) {
            BlockPos pos = anchor.offset(cell.offset());
            if (level.isOutsideBuildHeight(pos) || !level.isLoaded(pos)) {
                message(player, "build_unloaded");
                return Result.NOT_LOADED;
            }
            BlockState current = level.getBlockState(pos);
            if (cell.accepts(current)) {
                continue;
            }
            if (!current.canBeReplaced() || current.hasBlockEntity() || !level.getWorldBorder().isWithinBounds(pos)
                    || !level.isUnobstructed(cell.previewState(), pos, CollisionContext.empty())) {
                message(player, "build_obstructed");
                return Result.OBSTRUCTED;
            }
            if (!level.mayInteract(player, pos)) {
                message(player, "build_denied");
                return Result.DENIED;
            }
            plan.add(new Planned(pos, cell));
        }
        if (plan.isEmpty()) {
            message(player, "complete");
            return Result.ALREADY_COMPLETE;
        }
        plan.sort(Comparator.comparingInt((Planned planned) -> planned.position().getY()));

        boolean free = player.getAbilities().instabuild;
        List<BlockState> states = new ArrayList<>(plan.size());
        Map<Item, Integer> spare = free ? Map.of() : inventoryCounts(player);
        Map<Item, Integer> costs = new HashMap<>();
        Map<Item, Integer> missing = new LinkedHashMap<>();
        for (Planned planned : plan) {
            List<BlockState> options = planned.cell().buildOptions();
            BlockState chosen = null;
            if (free) {
                chosen = options.get(0);
            } else {
                for (BlockState option : options) {
                    Item item = option.getBlock().asItem();
                    int left = spare.getOrDefault(item, 0);
                    if (left > 0) {
                        spare.put(item, left - 1);
                        costs.merge(item, 1, Integer::sum);
                        chosen = option;
                        break;
                    }
                }
            }
            if (chosen == null) {
                missing.merge(options.get(0).getBlock().asItem(), 1, Integer::sum);
            }
            states.add(chosen);
        }
        if (!missing.isEmpty()) {
            MutableComponent list = Component.empty();
            boolean first = true;
            for (Map.Entry<Item, Integer> entry : missing.entrySet()) {
                if (!first) {
                    list.append(", ");
                }
                first = false;
                list.append(entry.getKey().getDescription()).append(" ×" + entry.getValue());
            }
            player.displayClientMessage(Component.translatable(MESSAGES + "build_missing", list), false);
            return Result.MISSING;
        }

        if (!place(player, level, plan, states, costs)) {
            message(player, "build_denied");
            return Result.DENIED;
        }
        com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level,
                com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer.ritualCue(
                        SoundEvents.ENCHANTMENT_TABLE_USE, anchor, 1.0f, 0.8f, false));
        player.displayClientMessage(Component.translatable(MESSAGES + "build_done", plan.size()), true);
        return Result.BUILT;
    }

    private static boolean place(ServerPlayer player, ServerLevel level, List<Planned> plan,
                                 List<BlockState> states, Map<Item, Integer> costs) {
        // Follow Forge's item-placement protocol: defer placement callbacks until the event accepts the snapshots.
        List<BlockSnapshot> snapshots = new ArrayList<>(plan.size());
        int start = level.capturedBlockSnapshots.size();
        boolean committed = false;
        try {
            level.captureBlockSnapshots = true;
            boolean placed = true;
            try {
                for (int i = 0; i < plan.size(); i++) {
                    BlockPos pos = plan.get(i).position();
                    if (!level.setBlock(pos, states.get(i), Block.UPDATE_ALL)) {
                        placed = false;
                        break;
                    }
                }
            } finally {
                level.captureBlockSnapshots = false;
                var captured = level.capturedBlockSnapshots.subList(start, level.capturedBlockSnapshots.size());
                snapshots.addAll(captured);
                captured.clear();
            }
            if (!placed || snapshots.size() != plan.size()) {
                return false;
            }
            boolean cancelled = snapshots.size() == 1
                    ? ForgeEventFactory.onBlockPlace(player, snapshots.get(0), Direction.UP)
                    : ForgeEventFactory.onMultiBlockPlace(player, snapshots, Direction.UP);
            if (cancelled || !hasMaterials(player, costs)) {
                return false;
            }
            for (int i = 0; i < plan.size(); i++) {
                if (level.getBlockState(plan.get(i).position()) != states.get(i)) {
                    return false;
                }
            }
            costs.forEach((item, count) -> consume(player, item, count));
            committed = true;
        } finally {
            if (!committed) {
                level.restoringBlockSnapshots = true;
                try {
                    for (int i = snapshots.size() - 1; i >= 0; i--) {
                        snapshots.get(i).restore(true, false);
                    }
                } finally {
                    level.restoringBlockSnapshots = false;
                }
            }
        }
        for (BlockSnapshot snapshot : snapshots) {
            BlockPos pos = snapshot.getPos();
            BlockState oldState = snapshot.getReplacedBlock();
            BlockState state = level.getBlockState(pos);
            state.onPlace(level, pos, oldState, false);
            level.markAndNotifyBlock(pos, level.getChunkAt(pos), oldState, state, snapshot.getFlag(), 512);
        }
        player.getInventory().setChanged();
        return true;
    }

    private static boolean hasMaterials(ServerPlayer player, Map<Item, Integer> costs) {
        if (costs.isEmpty()) {
            return true;
        }
        Map<Item, Integer> counts = inventoryCounts(player);
        return costs.entrySet().stream().allMatch(entry -> counts.getOrDefault(entry.getKey(), 0) >= entry.getValue());
    }

    private static boolean holdsCodex(ServerPlayer player) {
        return player.getMainHandItem().getItem() instanceof AkaishiCodexItem
                || player.getOffhandItem().getItem() instanceof AkaishiCodexItem;
    }

    private static Map<Item, Integer> inventoryCounts(ServerPlayer player) {
        Map<Item, Integer> counts = new HashMap<>();
        for (NonNullList<ItemStack> list : List.of(player.getInventory().items, player.getInventory().offhand)) {
            for (ItemStack stack : list) {
                if (!stack.isEmpty()) {
                    counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
                }
            }
        }
        return counts;
    }

    private static void consume(ServerPlayer player, Item item, int count) {
        for (NonNullList<ItemStack> list : List.of(player.getInventory().items, player.getInventory().offhand)) {
            for (ItemStack stack : list) {
                if (!stack.isEmpty() && stack.is(item)) {
                    int removed = Math.min(count, stack.getCount());
                    stack.shrink(removed);
                    count -= removed;
                    if (count == 0) {
                        return;
                    }
                }
            }
        }
    }

    private static void message(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable(MESSAGES + key), true);
    }
}
