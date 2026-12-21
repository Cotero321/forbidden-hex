package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.MagicStates;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * 佑 (2026-11-26, user Q1=A): 附 one allied target (existing MagicResolvers.allied; a pet counts through its owner).
 *
 * <p>The link lives on the caster's transient {@code MagicState}; the protected target only carries a pointer
 * (caster UUID + cast intent) in its persistent data, which is ignored and dropped unless the caster's live link still
 * matches, so nothing resurrects from a save or clone.
 *
 * <p>Settlement runs after the protected target's own LivingDamage subscribers and personal ward (mixins on
 * actuallyHurt). Of the remaining life damage d, the caster carries min(30% of d, remaining capacity): first from its
 * own personal ward, the rest straight off its health while keeping at least 2 HP. What the caster cannot carry
 * returns to the victim's damage, never erased. The caster's share is applied with setHealth, not hurt, so it never
 * triggers 反/汲/佑/隐 exposure again: two mutual links cannot form a loop. Capacity drops by what was actually carried.
 * The link breaks when the caster is at or below 2 HP, leaves the level, dies or the lifetime ends.
 */
public final class ReworkGuardLink {
    public static final String KEY = "ForbiddenHexReworkGuardLink";
    public static final ExactValue RATIO = ExactValue.of(3, 10);
    public static final float CASTER_FLOOR = 2f;

    /** Live links' casters by UUID (server thread only); entries leave with {@link #clear()}. */
    private static final java.util.Map<UUID, ServerPlayer> CASTERS = new java.util.HashMap<>();

    static void clearServerState() {
        CASTERS.clear();
    }

    private long intent, until;
    private UUID target, casterId;
    private ExactValue remaining = ExactValue.ZERO;

    public boolean live(long now) { return target != null && now < until && remaining.signum() > 0; }
    public UUID target() { return target; }
    public ExactValue remaining() { return remaining; }
    public long until() { return until; }

    /** Equal or weaker capacity on a live link is refused (ward rule); never refreshes the old deadline. */
    public boolean canInstall(ServerPlayer caster, LivingEntity target, ExactValue capacity, int ticks, long now) {
        if (caster == null || target == null || target == caster || capacity == null || capacity.signum() <= 0
                || ticks < 1 || ticks > 200 || now < 0 || now > Long.MAX_VALUE - ticks) return false;
        if (caster.getHealth() <= CASTER_FLOOR) return false;
        return !(live(now) && capacity.compareTo(remaining) <= 0);
    }

    public boolean install(ServerPlayer caster, LivingEntity t, long castIntent, ExactValue capacity, int ticks, long now) {
        if (!canInstall(caster, t, capacity, ticks, now)) return false;
        intent = castIntent; until = now + ticks; target = t.getUUID(); remaining = capacity;
        casterId = caster.getUUID(); CASTERS.put(casterId, caster);
        CompoundTag s = new CompoundTag();
        s.putUUID("Caster", caster.getUUID());
        s.putLong("Intent", castIntent);
        t.getPersistentData().put(KEY, s);
        return true;
    }

    public void clear() {
        if (casterId != null) CASTERS.remove(casterId);
        casterId = null; target = null; until = 0; remaining = ExactValue.ZERO; intent = 0;
    }

    /** 断: the live link protecting {@code victim}, resolved and verified exactly like {@link #settle}; null otherwise. */
    static ReworkGuardLink protector(LivingEntity victim) {
        if (victim == null || !(victim.level() instanceof ServerLevel level)) return null;
        var data = victim.getPersistentData();
        if (!data.contains(KEY, 10)) return null;
        CompoundTag s = data.getCompound(KEY);
        if (!s.hasUUID("Caster")) return null;
        ServerPlayer caster = CASTERS.get(s.getUUID("Caster"));
        var server = level.getServer();
        if (caster == null && server != null) caster = server.getPlayerList().getPlayer(s.getUUID("Caster"));
        var state = caster == null ? null : MagicStates.state(caster);
        var link = state == null ? null : state.reworkGuardLink();
        if (link == null || !victim.getUUID().equals(link.target) || link.intent != s.getLong("Intent")
                || !link.live(ReworkServerSessions.clock(caster))) return null;
        return link;
    }

    /** 断 on the protected side: ends the protecting caster's link and drops the pointer. True when a live link ended. */
    static boolean severProtection(LivingEntity victim) {
        var link = protector(victim);
        if (link == null) return false;
        ReworkCastFx.sound((ServerLevel) victim.level(), victim.getBoundingBox().getCenter(), ReworkCastFx.Sound.GUARD_DISCONNECT);
        link.clear(); victim.getPersistentData().remove(KEY);
        return true;
    }

    /** 断 on the caster side: ends {@code caster}'s own live link; the target's pointer goes only if it is this caster's. */
    static boolean severOwn(ServerPlayer caster) {
        var state = caster == null ? null : MagicStates.state(caster);
        var link = state == null ? null : state.reworkGuardLink();
        if (link == null || !link.live(ReworkServerSessions.clock(caster))) return false;
        UUID t = link.target;
        if (t != null && caster.serverLevel().getEntity(t) instanceof LivingEntity e) {
            var data = e.getPersistentData();
            if (data.contains(KEY, 10) && data.getCompound(KEY).hasUUID("Caster")
                    && caster.getUUID().equals(data.getCompound(KEY).getUUID("Caster"))) data.remove(KEY);
        }
        ReworkCastFx.sound(caster.serverLevel(), caster.getBoundingBox().getCenter(), ReworkCastFx.Sound.GUARD_DISCONNECT);
        link.clear();
        return true;
    }

    /** Hook: victim's final life damage after its own ward. Returns the damage the victim still takes. */
    public static float settle(LivingEntity victim, DamageSource source, float damage) {
        if (!(damage > 0) || !Float.isFinite(damage) || !(victim.level() instanceof ServerLevel level)) return damage;
        var data = victim.getPersistentData();
        if (!data.contains(KEY, 10)) return damage;
        CompoundTag s = data.getCompound(KEY);
        if (!s.hasUUID("Caster")) { data.remove(KEY); return damage; }
        var server = level.getServer();
        ServerPlayer caster = CASTERS.get(s.getUUID("Caster"));
        if (caster == null && server != null) caster = server.getPlayerList().getPlayer(s.getUUID("Caster"));
        var state = caster == null ? null : MagicStates.state(caster);
        var link = state == null ? null : state.reworkGuardLink();
        long now = caster == null ? 0 : ReworkServerSessions.clock(caster);
        if (link == null || !victim.getUUID().equals(link.target) || link.intent != s.getLong("Intent") || !link.live(now)) {
            data.remove(KEY); return damage;
        }
        if (!caster.isAlive() || caster.isRemoved() || caster.level() != victim.level() || caster.getHealth() <= CASTER_FLOOR) {
            link.clear(); data.remove(KEY); return damage;
        }
        ExactValue in = ReworkWorldAmounts.binary(damage);
        ExactValue share = in.multiply(RATIO).min(link.remaining);
        float shareHp = ReworkWorldAmounts.hp(share);
        if (!(shareHp > 0)) return damage;
        // Caster's own ward first; the rest off health, keeping CASTER_FLOOR.
        float afterWard = com.example.akaishi.forbidden.magic.visual.WardVisualEvents.absorb(caster, state.reworkWard(), source, shareHp, now);
        float room = Math.max(0f, caster.getHealth() - CASTER_FLOOR);
        float taken = Math.min(afterWard, room);
        if (taken > 0) caster.setHealth(caster.getHealth() - taken);
        float carried = shareHp - (afterWard - taken);
        if (!(carried > 0)) return damage;
        ExactValue used = ReworkWorldAmounts.binary(carried).min(link.remaining);
        link.remaining = link.remaining.subtract(used);
        ReworkCastFx.sound(level, victim.getBoundingBox().getCenter(), ReworkCastFx.Sound.GUARD_TRANSFER_ALLY);
        ReworkCastFx.sound(caster, level, caster.getBoundingBox().getCenter(), ReworkCastFx.Sound.GUARD_TRANSFER_OWNER);
        if (link.remaining.signum() <= 0 || caster.getHealth() <= CASTER_FLOOR) {
            ReworkCastFx.sound(caster, level, caster.getBoundingBox().getCenter(), ReworkCastFx.Sound.GUARD_DISCONNECT);
            link.clear(); data.remove(KEY);
        }
        float out = damage - carried;
        return out < 0 ? 0 : out;
    }
}
