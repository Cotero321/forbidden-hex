package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.MagicStates;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * 断 first batch (2026-11-27, user Q1=A, Q2=B, Q4=A).
 *
 * <p>投/附/置断 on another entity: removal points walk the fixed priority 佑 -> 护 -> 屏 -> 隐 -> 标 -> 影 -> 封,
 * one point per item. Every present item whose cost still fits the remaining points is removed whole; an unaffordable
 * one is skipped, never partly removed. Only the points actually used are reserved. Nothing removable means the cast
 * resists before payment and spends nothing (the 净 rule). Bosses resist before payment.
 *
 * <p>Items as read in this batch (stated in the receipt):
 * <ul>
 *   <li>佑: a live guard link touching the target, either protecting it or (target is a player) cast by it.
 *       One point ends both sides.</li>
 *   <li>护/屏/隐/影: the target player's own personal ward, screen, concealment and decoy.</li>
 *   <li>标: every live mark any online player holds on this entity, as one item.</li>
 *   <li>封: the live seal in the target's persistent data.</li>
 * </ul>
 *
 * <p>我断 (self) ends the caster's own 屏, 影 and prepaid region triggers, without detonation, refund or removal points.
 */
public final class ReworkSever {
    public enum Item { GUARD_LINK, WARD, SCREEN, CONCEAL, MARK, DECOY, SEAL, TRAP }

    public static final List<Item> PRIORITY = List.of(Item.GUARD_LINK, Item.WARD, Item.SCREEN, Item.CONCEAL,
            Item.MARK, Item.DECOY, Item.SEAL);
    public static final ExactValue ITEM_COST = ExactValue.of(1);

    public record Plan(List<Item> removals, ExactValue cost) {}

    private ReworkSever() {}

    /** Pure: the removable items currently on {@code target}, in priority order. */
    public static Set<Item> present(LivingEntity target) {
        Set<Item> out = EnumSet.noneOf(Item.class);
        if (target == null || !target.isAlive() || ReworkControl.boss(target)) return out;
        ServerPlayer player = target instanceof ServerPlayer p ? p : null;
        var state = player == null ? null : MagicStates.state(player);
        long now = player == null ? 0 : ReworkServerSessions.clock(player);
        if (ReworkGuardLink.protector(target) != null
                || state != null && state.reworkGuardLink().live(now)) out.add(Item.GUARD_LINK);
        if (state != null) {
            if (state.reworkWard().snapshot(now).active()) out.add(Item.WARD);
            if (state.reworkScreen().live(now)) out.add(Item.SCREEN);
            if (state.reworkStealth().concealed(now)) out.add(Item.CONCEAL);
        }
        if (marked(target)) out.add(Item.MARK);
        if (state != null && state.reworkDecoys().live(player, now) != null) out.add(Item.DECOY);
        if (ReworkSeal.active(target)) out.add(Item.SEAL);
        return out;
    }

    /** Pure: null when nothing in the table can be removed with these points. */
    public static Plan plan(LivingEntity target, ExactValue points) {
        if (target == null || points == null || points.signum() <= 0) return null;
        Set<Item> present = present(target);
        ExactValue left = points, spent = ExactValue.ZERO;
        List<Item> out = new ArrayList<>();
        for (Item item : PRIORITY) {
            if (!present.contains(item) || ITEM_COST.compareTo(left) > 0) continue;
            left = left.subtract(ITEM_COST);
            spent = spent.add(ITEM_COST);
            out.add(item);
        }
        return out.isEmpty() ? null : new Plan(List.copyOf(out), spent);
    }

    /** Removes the planned items that are still present; returns how many actually ended. */
    public static int apply(LivingEntity target, Plan plan) {
        int removed = 0;
        ServerPlayer player = target instanceof ServerPlayer p ? p : null;
        var state = player == null ? null : MagicStates.state(player);
        long now = player == null ? 0 : ReworkServerSessions.clock(player);
        for (Item item : plan.removals()) {
            boolean done = switch (item) {
                case GUARD_LINK -> ReworkGuardLink.severProtection(target) | (player != null && ReworkGuardLink.severOwn(player));
                case WARD -> state != null && endWard(state.reworkWard(), now);
                case SCREEN -> state != null && endScreen(state.reworkScreen(), now);
                case CONCEAL -> state != null && state.reworkStealth().expose(now);
                case MARK -> unmarkAll(target);
                case DECOY -> state != null && endDecoy(state.reworkDecoys(), player, now);
                case SEAL -> ReworkSeal.lift(target);
                case TRAP -> false; // Region triggers are owner-only via 我断.
            };
            if (done) removed++;
        }
        return removed;
    }

    // ---- 我断 ----

    /** Pure: the caster's own 屏, 影 and region triggers that 我断 would end. */
    public static List<Item> selfItems(ServerPlayer caster) {
        var state = caster == null ? null : MagicStates.state(caster);
        if (state == null) return List.of();
        long now = ReworkServerSessions.clock(caster);
        List<Item> out = new ArrayList<>(3);
        if (state.reworkScreen().live(now)) out.add(Item.SCREEN);
        if (state.reworkDecoys().live(caster, now) != null) out.add(Item.DECOY);
        if (ReworkPlacements.hasTrap(caster, now)) out.add(Item.TRAP);
        return List.copyOf(out);
    }

    /** Ends the caster's own 屏, 影 and region triggers, and returns how many ended. */
    public static int selfApply(ServerPlayer caster) {
        var state = caster == null ? null : MagicStates.state(caster);
        if (state == null) return 0;
        long now = ReworkServerSessions.clock(caster);
        int removed = 0;
        if (endScreen(state.reworkScreen(), now)) removed++;
        if (endDecoy(state.reworkDecoys(), caster, now)) removed++;
        return removed + ReworkPlacements.severTraps(caster, now);
    }

    // ---- helpers ----

    private static boolean endWard(ReworkPersonalWard ward, long now) {
        if (!ward.snapshot(now).active()) return false;
        ward.clear(); return true;
    }
    private static boolean endScreen(ReworkScreen screen, long now) {
        if (!screen.live(now)) return false;
        screen.clear(); return true;
    }
    private static boolean endDecoy(ReworkDecoys decoys, ServerPlayer owner, long now) {
        if (decoys.live(owner, now) == null) return false;
        decoys.clear(); return true;
    }

    private static List<ServerPlayer> owners(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level) || level.getServer() == null) return List.of();
        return level.getServer().getPlayerList().getPlayers();
    }
    private static boolean marked(LivingEntity target) {
        for (ServerPlayer owner : owners(target)) {
            var s = MagicStates.state(owner);
            if (s != null && s.reworkMarks().marked(owner, target.getUUID(), ReworkServerSessions.clock(owner))) return true;
        }
        return false;
    }
    private static boolean unmarkAll(LivingEntity target) {
        boolean any = false;
        for (ServerPlayer owner : owners(target)) {
            var s = MagicStates.state(owner);
            if (s != null && s.reworkMarks().marked(owner, target.getUUID(), ReworkServerSessions.clock(owner)))
                any |= s.reworkMarks().unmark(target.getUUID());
        }
        return any;
    }
}
