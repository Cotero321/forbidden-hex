package com.example.akaishi.forbidden.wand;

import com.example.akaishi.forbidden.magic.ancient.AncientSpellCoreItem;
import com.example.akaishi.forbidden.state.ForbiddenPlayerState;
import com.example.akaishi.forbidden.magic.rework.ReworkCooldownLedger;
import com.example.akaishi.forbidden.magic.rework.ReworkPresentationProtocol;
import com.example.akaishi.forbidden.magic.rework.ReworkServerSessions;
import com.example.akaishi.forbidden.magic.rework.ReworkWandCasting;
import net.minecraft.server.level.ServerPlayer;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Main-thread, server-owned, single-use selections. Never writes a UI identifier onto items. */
public final class WandSelectionService {
    public static final int SESSION_TICKS = 600;
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static long nextToken;

    private record Session(long requestId, long token, Player owner, ResourceKey<Level> dimension, long expiresAt,
                           InteractionHand hand, int selectedSlot, ItemStack wand,
                           ItemStack wandContents, List<ItemStack> inventory, TimingWatch timing) { }

    /** Lives and expires with this one wheel. Send only on open or when a deadline/package changes. */
    private static final class TimingWatch {
        boolean enabled;
        ReworkCooldownLedger ledger;
        long revision, quote;
        void update(Session session) {
            if (!enabled || !(session.owner instanceof ServerPlayer server) || server.connection==null
                    || !server.connection.connection.isConnected()) return;
            if (server.getInventory().selected != session.selectedSlot || targetHand(server) != session.hand
                    || server.getItemInHand(session.hand) != session.wand) {
                enabled = false;
                return;
            }
            // MagicStates.state refreshes equipment capacity; opening a wheel must not touch pools.
            var ownerState = ForbiddenPlayerState.of(server);
            if (ownerState == null) return;
            var state = ownerState.magic();
            var current = state.reworkCooldowns();
            long next = state.reworkSessions().nextChannelQuote();
            if (ledger==current && revision==current.presentationRevision() && quote==next) return;
            long now = ReworkServerSessions.clock(server);
            var cd = current.snapshot();
            var active = cd.entries().stream().filter(entry -> entry.deadlineTick()>now).toList();
            WandSelectionNetwork.sendTiming(server,new WandSelectionNetwork.Timing(session.requestId,session.token,now,
                    cd.hasSharedLock() ? cd.sharedLockDeadlineTick() : 0,next>=0,Math.max(0,next),active));
            ledger = current;
            revision = current.presentationRevision();
            quote = next;
        }
    }

    static void watchTiming(ServerPlayer player, long token) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null || session.owner != player || session.token != token
                || !ReworkPresentationProtocol.supported(player)) return;
        session.timing.enabled = true;
        session.timing.update(session);
    }

    private WandSelectionService() { }

    /** Returns null when opening is not valid; even an empty candidate list is a valid snapshot. */
    public static WandSelectionNetwork.Snapshot open(Player player) {
        return open(player, 0);
    }

    public static WandSelectionNetwork.Snapshot open(Player player, long requestId) {
        clear(player);
        InteractionHand hand = targetHand(player);
        if (com.example.akaishi.forbidden.magic.ancient.AncientStanceBlade.locked(player) || !available(player) || hand == null) return null;
        if (player instanceof ServerPlayer server) ReworkWandCasting.cancelCharge(server);
        ItemStack wand = player.getItemInHand(hand);
        var inventory = player.getInventory();
        List<ItemStack> contents = new ArrayList<>(inventory.getContainerSize());
        List<WandSelectionNetwork.Candidate> candidates = new ArrayList<>();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            contents.add(inventoryContents(item));
            if (AncientSpellCoreItem.canSocket(item)) {
                candidates.add(new WandSelectionNetwork.Candidate(slot, item));
            }
        }
        long token = ++nextToken;
        // Zero is reserved for a failed opening response.
        if (token == 0) token = ++nextToken;
        SESSIONS.put(player.getUUID(), new Session(requestId, token, player, player.level().dimension(),
                player.level().getGameTime() + SESSION_TICKS, hand, inventory.selected, wand,
                stableWandContents(wand), List.copyOf(contents), new TimingWatch()));
        return new WandSelectionNetwork.Snapshot(requestId, token, hand, WandItem.spell(wand), candidates);
    }

    public static WandSelectionNetwork.Result confirm(Player player, long token, int inventorySlot) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null || session.token != token) return result(token, false, "stale");
        // Consume before checking: an invalid confirmation cannot be repaired and replayed.
        SESSIONS.remove(player.getUUID());
        if (com.example.akaishi.forbidden.magic.ancient.AncientStanceBlade.locked(player) || !available(player)) return result(session.requestId, token, false, "invalid_player");
        if (player.level().getGameTime() >= session.expiresAt) return result(session.requestId, token, false, "expired");
        var inventory = player.getInventory();
        if (session.owner != player || !session.dimension.equals(player.level().dimension())
                || inventory.selected != session.selectedSlot || targetHand(player) != session.hand
                || player.getItemInHand(session.hand) != session.wand
                || !same(stableWandContents(session.wand), session.wandContents)
                || inventory.getContainerSize() != session.inventory.size()) {
            return result(session.requestId, token, false, "stale");
        }
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack current = inventory.getItem(slot);
            if (!same(inventoryContents(current), session.inventory.get(slot))) {
                return result(session.requestId, token, false, "stale");
            }
        }
        if (inventorySlot == WandSelectionNetwork.REMOVE_SLOT) {
            ItemStack previous = WandItem.spell(session.wand);
            if (previous.isEmpty()) return result(session.requestId, token, false, "no_core");
            // Reserve a main-inventory slot before changing Spell. Never drop or overwrite the core.
            int free = inventory.getFreeSlot();
            if (free < 0) return result(session.requestId, token, false, "inventory_full");
            WandItem.setSpell(session.wand, ItemStack.EMPTY);
            inventory.setItem(free, previous);
            inventory.setChanged();
            player.inventoryMenu.broadcastChanges();
            return result(session.requestId, token, true, "removed");
        }
        if (inventorySlot < 0 || inventorySlot >= session.inventory.size()
                || !AncientSpellCoreItem.canSocket(session.inventory.get(inventorySlot))) {
            return result(session.requestId, token, false, "stale");
        }
        ItemStack picked = inventory.getItem(inventorySlot).copy();
        ItemStack previous = WandItem.spell(session.wand);
        // Both writes are on the same main thread. Only Spell changes on the live wand;
        // normal regeneration, casting costs and cooldown state are never restored from a snapshot.
        WandItem.setSpell(session.wand, picked);
        inventory.setItem(inventorySlot, previous);
        inventory.setChanged();
        player.inventoryMenu.broadcastChanges();
        return result(session.requestId, token, true, previous.isEmpty() ? "socketed" : "swapped");
    }

    public static void cancel(Player player, long token) {
        Session session = SESSIONS.get(player.getUUID());
        if (session != null && session.token == token) SESSIONS.remove(player.getUUID());
    }

    public static void clear(Player player) {
        SESSIONS.remove(player.getUUID());
    }

    /** Invoked by server lifecycle events; expiry also gets checked at confirmation. */
    public static void expire() {
        SESSIONS.values().removeIf(session -> !available(session.owner)
                || !session.dimension.equals(session.owner.level().dimension())
                || session.owner.level().getGameTime() >= session.expiresAt);
        for (var session : SESSIONS.values()) session.timing.update(session);
    }

    public static void clearAll() {
        SESSIONS.clear();
    }

    static WandSelectionNetwork.Result result(long token, boolean success, String reason) {
        return result(0, token, success, reason);
    }

    static WandSelectionNetwork.Result result(long requestId, long token, boolean success, String reason) {
        return new WandSelectionNetwork.Result(requestId, token, success,
                Component.translatable("gui.forbidden_hex.wand.selection." + reason));
    }

    private static boolean available(Player player) {
        return !player.level().isClientSide && player.isAlive() && !player.isRemoved()
                && !player.isSpectator() && player.containerMenu == player.inventoryMenu;
    }

    private static InteractionHand targetHand(Player player) {
        if (player.getMainHandItem().getItem() instanceof WandItem) return InteractionHand.MAIN_HAND;
        return player.getOffhandItem().getItem() instanceof WandItem ? InteractionHand.OFF_HAND : null;
    }

    private static boolean same(ItemStack left, ItemStack right) {
        return left.getCount() == right.getCount() && ItemStack.isSameItemSameTags(left, right);
    }

    private static ItemStack inventoryContents(ItemStack item) {
        // Existing regeneration visits every inventory wand, including the offhand and stored ones.
        return item.getItem() instanceof WandItem ? stableWandContents(item) : item.copy();
    }

    /** These existing fields are runtime accounts, not a different wand or a changed selection. */
    private static ItemStack stableWandContents(ItemStack wand) {
        ItemStack copy = wand.copy();
        copy.removeTagKey(WandItem.TAG_EXTRA_REGEN_AT);
        copy.removeTagKey(WandItem.TAG_COOLDOWN_SECONDS);
        copy.removeTagKey(WandItem.TAG_EXTRA_EXACT);
        for (MagicSource source : MagicSource.values()) copy.removeTagKey(WandItem.TAG_EXTRA_PREFIX + source.id());
        return copy;
    }
}
