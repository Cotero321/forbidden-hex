package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.exec.resolve.MagicResolvers;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * 佑隐感标 batch (2026-11-26, user decisions all A): transient 隐 and 感 states of one player, owned by
 * {@code MagicState} like the personal ward. Nothing is serialized; death/logout/dimension change clear it.
 *
 * <p>隐 (Q2=A): while live, a non-Boss mob that is not already targeting the player sees it with visibility x0.5
 * (Forge LivingVisibilityEvent), i.e. half detection range for NEW acquisitions only. Existing aggro continues.
 * It never hides the player from other players' spells. Attacking anything or taking effective damage exposes
 * (ends) it. A re-cast only lands when it would end later; it replaces the end tick, never adds.
 *
 * <p>感 (Q3=A): one pulse at commit. Up to the purchased C nearest living entities within 8 blocks of the caster's
 * eyes, in line of sight (no walls), that are in a supported concealment (vanilla invisibility, crouching, 隐) are
 * revealed to this caster for the compiled lifetime. While revealed, the caster's new rework spells may target
 * them despite that concealment. No target revealed: resisted before reservation, nothing spent. Only revealed
 * targets reserve their per-target share of the target*tick budget; the rest returns with the ledger.
 */
public final class ReworkStealth {
    public static final double SENSE_RANGE = 8;
    public static final float CONCEAL_VISIBILITY = .5f;

    private long concealIntent, concealUntil;
    private final Map<UUID, Long> revealed = new HashMap<>();

    // ---- 隐 ----
    public boolean concealed(long now) { return now < concealUntil; }
    public long concealUntil() { return concealUntil; }

    public boolean canInstallConceal(int ticks, long now) {
        return ticks >= 1 && ticks <= 200 && now >= 0 && now <= Long.MAX_VALUE - ticks && now + ticks > concealUntil;
    }

    public boolean installConceal(long intent, int ticks, long now) {
        if (!canInstallConceal(ticks, now)) return false;
        concealIntent = intent; concealUntil = now + ticks;
        return true;
    }

    /** Ends 隐 at once; true when it was live. */
    public boolean expose(long now) {
        boolean was = concealed(now);
        concealUntil = 0;
        return was;
    }

    // ---- 感 ----
    public boolean reveals(UUID target, long now) {
        Long until = revealed.get(target);
        return until != null && now < until;
    }

    public int revealedCount(long now) {
        revealed.values().removeIf(until -> until <= now);
        return revealed.size();
    }

    /** Replace-only-if-later per target; returns how many targets now have a later end tick. */
    public int installReveal(Collection<? extends LivingEntity> targets, int ticks, long now) {
        if (ticks < 1 || ticks > 120 || now < 0 || now > Long.MAX_VALUE - ticks) return 0;
        revealed.values().removeIf(until -> until <= now);
        int n = 0;
        for (var t : targets) {
            long until = now + ticks;
            Long old = revealed.get(t.getUUID());
            if (old == null || old < until) { revealed.put(t.getUUID(), until); n++; }
        }
        return n;
    }

    public void clear() { concealIntent = 0; concealUntil = 0; revealed.clear(); }

    // ---- static hooks ----
    private static ReworkStealth of(LivingEntity entity) {
        if (!(entity instanceof ServerPlayer player)) return null;
        var state = MagicStates.state(player);
        return state == null ? null : state.reworkStealth();
    }

    /** True while this entity is under a live rework 隐. */
    public static boolean concealed(LivingEntity entity) {
        var s = of(entity);
        return s != null && s.concealed(ReworkServerSessions.clock((ServerPlayer) entity));
    }

    /** Supported concealments 感 can see through. */
    public static boolean hiddenBySupportedConcealment(LivingEntity entity) {
        return MagicResolvers.hidden(entity) || concealed(entity);
    }

    /** Visibility multiplier for a looking mob (LivingVisibilityEvent). Bosses and current aggro are unaffected. */
    public static float visibility(LivingEntity target, Entity looker) {
        if (!(looker instanceof Mob mob) || mob.getTarget() == target || ReworkControl.boss(mob)) return 1f;
        return concealed(target) ? CONCEAL_VISIBILITY : 1f;
    }

    /** Attack or effective damage taken: 隐 ends. */
    public static void exposeIfConcealed(LivingEntity entity) {
        var s = of(entity);
        if (s != null && s.expose(ReworkServerSessions.clock((ServerPlayer) entity)))
            ReworkCastFx.sound(((ServerPlayer) entity).serverLevel(), entity.getBoundingBox().getCenter(), ReworkCastFx.Sound.CONCEAL_EXPOSED);
    }

    /** 感 candidates, nearest first, at most {@code capacity}. Pure: no state is touched. */
    public static List<LivingEntity> senseCandidates(ServerPlayer caster, int capacity, int ticks, long now) {
        if (capacity < 1 || capacity > 8) return List.of();
        var self = of(caster);
        var eye = caster.getEyePosition();
        var list = new ArrayList<LivingEntity>();
        for (var e : caster.serverLevel().getEntitiesOfClass(LivingEntity.class, caster.getBoundingBox().inflate(SENSE_RANGE),
                e -> e != caster && e.isAlive() && !e.isSpectator())) {
            if (e.getBoundingBox().distanceToSqr(eye) > SENSE_RANGE * SENSE_RANGE) continue;
            if (!caster.hasLineOfSight(e) || !hiddenBySupportedConcealment(e)) continue;
            // An already-revealed target that would not end later is not re-bought.
            if (self != null && self.revealed.getOrDefault(e.getUUID(), Long.MIN_VALUE) >= now + ticks) continue;
            list.add(e);
        }
        list.sort(Comparator.comparingDouble(e -> e.getBoundingBox().distanceToSqr(eye)));
        return list.size() <= capacity ? list : List.copyOf(list.subList(0, capacity));
    }

    /** True when the caster's live 感 sees through this target's concealment. */
    public static boolean revealedTo(ServerPlayer caster, LivingEntity target) {
        var s = of(caster);
        return s != null && target != null && s.reveals(target.getUUID(), ReworkServerSessions.clock(caster));
    }
}
