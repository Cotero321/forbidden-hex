package com.example.akaishi.forbidden.magic.ancient;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class AncientMinions {
    private static final Map<Mob, Order> ORDERS = new IdentityHashMap<>();
    private static final Map<ServerPlayer, Bond> SUMMONS = new IdentityHashMap<>();
    private static boolean choosing;

    static void clearServerState() {
        ORDERS.clear();
        SUMMONS.clear();
        choosing = false;
    }

    /** 恶意收购 +50% 攻速：原版近战 20 tick → 13 tick（与 attack() 门槛一致）。 */
    public static final int FRENZY_ATTACK_INTERVAL = 13;

    private AncientMinions() { }

    public static boolean frenzied(Mob mob) {
        var order = ORDERS.get(mob);
        return order != null && order.spell == AncientSpell.FRENZY_WAVE && order.expiry > mob.level().getGameTime();
    }

    private static final class Order {
        final ServerPlayer owner;
        final AncientSpell spell;
        final long expiry;
        final float power;
        final int visual;
        final int tether;
        final InteractionHand hand;
        final LivingEntity original;
        long ready;
        LivingEntity forced;
        Order(ServerPlayer owner, AncientSpell spell, Mob actor, long expiry, float power, InteractionHand hand) {
            this.owner = owner; this.spell = spell; this.expiry = expiry; this.power = power;
            this.original = actor.getTarget();
            this.visual = AncientSpellFx.nextInstance();
            this.tether = spell == AncientSpell.IMPERIUS ? AncientSpellFx.nextInstance() : 0;
            this.hand = hand;
        }
    }

    private record Bond(long expires, List<Vex> vexes) { }

    static boolean controllable(Mob mob) {
        return !(mob instanceof Vex && ORDERS.containsKey(mob)) && !AncientFields.boss(mob)
                && !mob.isNoAi() && mob instanceof net.minecraft.world.entity.monster.Enemy;
    }

    static void control(ServerPlayer owner, AncientSpell spell, Mob actor, float power, int ticks) {
        control(owner, spell, actor, power, ticks, InteractionHand.MAIN_HAND);
    }

    static void control(ServerPlayer owner, AncientSpell spell, Mob actor, float power, int ticks, InteractionHand hand) {
        var previous = ORDERS.remove(actor);
        if (previous != null) {
            stopVisual(actor, previous);
            if (previous.spell == AncientSpell.IMPERIUS) AncientCastRuntime.endCooldown(previous.owner, previous.spell);
        }
        var order = new Order(owner, spell, actor, owner.level().getGameTime() + ticks, power, hand);
        ORDERS.put(actor, order);
        assign(actor, order);
        orderVisual(actor, order, AncientSpellFx.Phase.BEGIN);
    }

    private static void orderVisual(Mob actor, Order order, AncientSpellFx.Phase phase) {
        Vec3 head = actor.getEyePosition();
        // IV11：魂魄出窍在 p0 携带剩余控制 tick，供客户端到期预警；其他法术保持 0，玩法不变。
        // p0 受 AncientSpellFx 校验 |p0| ≤ 64 限制，封顶 64；UPDATE 每 8 tick 一次，客户端只在最后 20 tick 用它，封顶不影响预警。
        float remaining = order.spell == AncientSpell.IMPERIUS ? Math.min(64, Math.max(1, order.expiry - actor.level().getGameTime())) : 0;
        AncientStatusFx.emit(actor, order.spell, phase, order.visual, head, head, -1, remaining, 0, 12);
        if (order.tether != 0) tether(actor, order, phase);
    }

    private static void tether(Mob actor, Order order, AncientSpellFx.Phase phase) {
        if (order.owner.level() != actor.level() || order.owner.hasDisconnected()) return;
        Vec3 head = actor.getEyePosition(), outlet = order.owner.getEyePosition();
        new AncientSpellFx(order.spell, phase, order.tether, actor.level().getGameTime(), order.owner.getId(), order.hand,
                outlet.distanceToSqr(head) <= 128 * 128 ? outlet : head, head, actor.getId(),
                Math.min(64, Math.max(1, order.expiry - actor.level().getGameTime())), 1,
                AncientStatusFx.SIGNATURE | 12).sendTo(order.owner);
    }

    private static void stopVisual(Mob actor, Order order) {
        AncientStatusFx.stop(actor, order.spell, order.visual);
        if (order.tether != 0) tether(actor, order, AncientSpellFx.Phase.STOP);
    }

    private static void smoke(Mob actor, Order order) {
        Vec3 point = actor.getBoundingBox().getCenter();
        AncientStatusFx.burst(actor, order.spell, AncientSpellFx.Phase.RESIST, point, point, -1, .7f, 8);
    }

    static boolean canSummon(ServerPlayer player) {
        return !SUMMONS.containsKey(player) && SUMMONS.size() < 48;
    }

    static void summon(ServerPlayer player, float power) {
        if (!canSummon(player)) return;
        List<Vex> created = new ArrayList<>();
        Vec3 look = player.getLookAngle();
        Vec3 side = look.cross(new Vec3(0, 1, 0)).normalize();
        var world = player.serverLevel();
        for (int lane : new int[]{-1, 1}) {
            Vex vex = EntityType.VEX.create(world);
            if (vex == null) continue;
            Vec3 point = player.position().add(side.scale(.8 * lane)).add(0, 1, 0);
            vex.moveTo(point.x, point.y, point.z, player.getYRot(), 0);
            vex.setBoundOrigin(player.blockPosition());
            vex.setLimitedLife(300);
            vex.getPersistentData().putBoolean("ForbiddenHexTemporaryVex", true);
            // Empty vanilla sword slot; damage is authored by the ink packet below.
            if (world.addFreshEntity(vex)) {
                created.add(vex);
                control(player, AncientSpell.VEX_SUMMON, vex, power, 300);
                AncientStatusFx.burst(vex, AncientSpell.VEX_SUMMON, AncientSpellFx.Phase.COMMIT, point, point, -1, .7f, 16);
            }
        }
        if (created.isEmpty()) AncientCastRuntime.endCooldown(player, AncientSpell.VEX_SUMMON);
        else SUMMONS.put(player, new Bond(world.getGameTime() + 300, List.copyOf(created)));
    }

    @SubscribeEvent
    public static void removeInterruptedSummon(net.minecraftforge.event.entity.EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && event.getEntity() instanceof Vex vex && vex.getPersistentData().getBoolean("ForbiddenHexTemporaryVex")) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void redirect(LivingChangeTargetEvent event) {
        if (choosing || !(event.getEntity() instanceof Mob mob)) return;
        var order = ORDERS.get(mob);
        if (order != null && event.getNewTarget() != order.forced) event.setNewTarget(order.forced);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void attack(LivingAttackEvent event) {
        if (!(event.getSource().getEntity() instanceof Mob mob)) return;
        var order = ORDERS.get(mob);
        if (order == null || !(mob.level() instanceof ServerLevel level)) return;
        if (event.getEntity() != order.forced) { event.setCanceled(true); return; }
        long now = level.getGameTime();
        if (order.spell == AncientSpell.FRENZY_WAVE) {
            if (order.ready > now) { event.setCanceled(true); return; }
            order.ready = now + FRENZY_ATTACK_INTERVAL;
        } else if (order.spell == AncientSpell.VEX_SUMMON) {
            event.setCanceled(true);
            if (order.ready > now || !AncientFields.visible(order.owner, mob.getEyePosition(), event.getEntity().getEyePosition())) return;
            order.ready = now + 30;
            AncientFields.hit(order.owner, event.getEntity(), AncientSpell.VEX_SUMMON, 3 * order.power);
            AncientStatusFx.burst(event.getEntity(), AncientSpell.VEX_SUMMON, AncientSpellFx.Phase.HIT,
                    mob.getEyePosition(), event.getEntity().getEyePosition(), mob.getId(), .04f, 7);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void frenzySwing(LivingAttackEvent event) {
        if (event.isCanceled() || !(event.getSource().getDirectEntity() instanceof Mob actor) || actor.level().isClientSide()) return;
        var order = ORDERS.get(actor);
        if (order != null && order.spell == AncientSpell.FRENZY_WAVE && order.forced == event.getEntity())
            AncientStatusFx.burst(actor, order.spell, AncientSpellFx.Phase.HIT, actor.getEyePosition(), event.getEntity().getEyePosition(), actor.getId(), .5f, 4);
    }

    private static void assign(Mob mob, Order order) {
        Vec3 center = mob.position();
        order.forced = AncientFields.targets(order.owner, center, 12, 1, other -> {
            if (other == mob || AncientFields.boss(other) || !(other instanceof Mob target)
                    || !AncientFields.visible(order.owner, mob.getEyePosition(), other.getEyePosition())) return false;
            var ally = ORDERS.get(target);
            if (order.spell == AncientSpell.FRENZY_WAVE) return target.getType() == mob.getType()
                    || mob.getTeam() != null && mob.getTeam() == target.getTeam();
            return AncientTargeting.hostile(order.owner, target) && target instanceof net.minecraft.world.entity.monster.Enemy
                    && (ally == null || ally.spell == AncientSpell.FRENZY_WAVE || ally.owner != order.owner);
        }).stream().findFirst().orElse(null);
        setTarget(mob, order.forced);
    }

    private static void setTarget(Mob mob, LivingEntity target) {
        choosing = true;
        try { mob.setTarget(target); }
        finally { choosing = false; }
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        for (var mob : List.copyOf(ORDERS.keySet())) {
            var order = ORDERS.get(mob);
            if (order == null || mob.level() != level) continue;
            if (order.expiry <= now || !mob.isAlive() || !order.owner.isAlive() || order.owner.level() != level || order.owner.hasDisconnected()) {
                ORDERS.remove(mob);
                stopVisual(mob, order);
                if (order.spell == AncientSpell.VEX_SUMMON) { smoke(mob, order); mob.discard(); }
                else if (mob.isAlive()) setTarget(mob, order.original != null && order.original.isAlive() && order.original.level() == level ? order.original : null);
                if (order.spell == AncientSpell.IMPERIUS) AncientCastRuntime.endCooldown(order.owner, order.spell);
            } else {
                if (now % 5 == 0 || order.forced != null && !order.forced.isAlive()) assign(mob, order);
                if (now % 8 == 0) orderVisual(mob, order, AncientSpellFx.Phase.UPDATE);
            }
        }
        for (var caster : List.copyOf(SUMMONS.keySet())) {
            var bond = SUMMONS.get(caster);
            if (bond == null || caster.level() != level && bond.vexes().stream().noneMatch(vex -> vex.level() == level)) continue;
            if (bond.expires() <= now || bond.vexes().stream().noneMatch(Vex::isAlive) || !caster.isAlive() || caster.level() != level || caster.hasDisconnected()) {
                SUMMONS.remove(caster);
                bond.vexes().forEach(Vex::discard);
                AncientCastRuntime.endCooldown(caster, AncientSpell.VEX_SUMMON);
            }
        }
    }

    @SubscribeEvent
    public static void leave(net.minecraftforge.event.entity.EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof Mob mob) {
            var order = ORDERS.remove(mob);
            if (order != null) {
                stopVisual(mob, order);
                if (order.spell == AncientSpell.VEX_SUMMON && mob.getRemovalReason() != null && mob.getRemovalReason().shouldDestroy()) smoke(mob, order);
            }
            if (order != null && order.spell == AncientSpell.IMPERIUS) AncientCastRuntime.endCooldown(order.owner, order.spell);
        }
    }
}
