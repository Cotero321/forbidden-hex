package com.example.akaishi.forbidden.forge.weapon;

import com.example.akaishi.forbidden.weapon.ForgedWeaponItem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.WeakHashMap;

/** Last five ticks of target movement near a forged weapon wielder. Only the target's own
 * locomotion can close the gap; walking up to a stationary target never earns a bonus. */
@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class WeaponApproach {
    private static final int WINDOW = 5;
    private static final Map<LivingEntity, History> HISTORY = new WeakHashMap<>();

    static void clearServerState() {
        HISTORY.clear();
    }
    private record Sample(long tick, Vec3 position, int walked, boolean active) {}
    private static final class History {
        final ArrayDeque<Sample> samples = new ArrayDeque<>(WINDOW + 1);
        long forcedUntil = Long.MIN_VALUE;
    }

    private WeaponApproach() {}

    @SubscribeEvent
    public static void sampleNearby(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        long tick = level.getGameTime();
        for (ServerPlayer player : level.players()) {
            if (!(player.getMainHandItem().getItem() instanceof ForgedWeaponItem)) continue;
            double radius = player.getEntityReach() + WINDOW;
            for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius),
                    e -> e != player && (e instanceof Mob || e instanceof ServerPlayer))) {
                History history = HISTORY.computeIfAbsent(entity, ignored -> new History());
                Sample last = history.samples.peekLast();
                if (last != null && last.tick == tick) continue;
                if (last != null && last.tick != tick - 1) history.samples.clear();
                Sample sample = sample(entity, tick, history, history.samples.peekLast());
                history.samples.addLast(sample);
                if (history.samples.size() > WINDOW + 1) history.samples.removeFirst();
            }
        }
    }

    private static Sample sample(LivingEntity entity, long tick, History history, Sample previous) {
        int walked = 0;
        if (entity instanceof ServerPlayer player) {
            var stats = player.getStats();
            walked = stats.getValue(Stats.CUSTOM, Stats.WALK_ONE_CM) + stats.getValue(Stats.CUSTOM, Stats.SPRINT_ONE_CM)
                    + stats.getValue(Stats.CUSTOM, Stats.CROUCH_ONE_CM) + stats.getValue(Stats.CUSTOM, Stats.SWIM_ONE_CM);
        }
        Vec3 pos = entity.position();
        boolean active = previous != null && tick > history.forcedUntil && !externallyMoved(entity);
        if (active) {
            double dx = pos.x - previous.position.x, dz = pos.z - previous.position.z;
            double distance = Math.hypot(dx, dz);
            // Reject position corrections/teleports even if a target has a simultaneous walk command.
            double maxStep = Math.max(.35, 3 * entity.getAttributeValue(Attributes.MOVEMENT_SPEED));
            if (entity instanceof ServerPlayer) {
                // Normal on-foot packets on 1.20.1 don't carry the player's forward/strafe keys.
                // Use the distance credited by the server's movement handler.
                active = distance <= maxStep && walked > previous.walked && distance <= (walked - previous.walked + 1) / 100D;
            } else {
                double yaw = Math.toRadians(entity.getYRot());
                double alongX = entity.xxa * Math.cos(yaw) - entity.zza * Math.sin(yaw);
                double alongZ = entity.zza * Math.cos(yaw) + entity.xxa * Math.sin(yaw);
                active = distance <= maxStep && dx * alongX + dz * alongZ > 0;
            }
        }
        return new Sample(tick, pos, walked, active);
    }

    private static boolean externallyMoved(LivingEntity entity) {
        return entity.isPassenger() || entity.hurtMarked || entity.hasImpulse || entity.isAutoSpinAttack()
                || entity.isFallFlying() || entity.isInWater() && entity.isPushedByFluid() && !entity.isSwimming();
    }

    static boolean approached(LivingEntity target, ServerPlayer player) {
        History history = HISTORY.get(target);
        long now = player.level().getGameTime();
        if (history == null || history.forcedUntil >= now || externallyMoved(target)) return false;
        Sample last = history.samples.peekLast();
        if (last == null || last.tick < now - 1 || last.tick > now) return false;
        Vec3 attacker = player.position();
        Sample previous = null;
        double closed = 0;
        for (Sample sample : history.samples) {
            if (sample.tick < now - WINDOW) continue;
            if (previous != null && sample.active) {
                closed += distance(previous.position, attacker) - distance(sample.position, attacker);
            }
            previous = sample;
        }
        if (previous != null && last.tick < now) {
            Sample current = sample(target, now, history, last);
            if (current.active) closed += distance(last.position, attacker) - distance(current.position, attacker);
        }
        return closed >= .5;
    }

    private static double distance(Vec3 a, Vec3 b) { return Math.hypot(a.x - b.x, a.z - b.z); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void teleport(EntityTeleportEvent event) {
        if (event.getEntity() instanceof LivingEntity living) invalidate(living);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void knockback(LivingKnockBackEvent event) { invalidate(event.getEntity()); }

    private static void invalidate(LivingEntity entity) {
        if (entity.level().isClientSide) return;
        History history = HISTORY.get(entity);
        if (history != null) {
            history.samples.clear();
            history.forcedUntil = entity.level().getGameTime() + WINDOW;
        }
    }
}
