package com.example.akaishi.forbidden.magic.rework;

import java.util.Random;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

/** The initial attack-direction scatter and native vibration cue for released v3 spells. */
public final class ReworkRestraint {
    private record Alarm(GameEvent.Context context, double radiusSquared) {}
    private static final ThreadLocal<Alarm> CURRENT_ALARM = new ThreadLocal<>();

    private ReworkRestraint() {}

    /** One sample per cast, before branch angles are added. The server has already frozen the source and SAN snapshot. */
    public static Vec3 initialDirection(ReworkCompiledPlan plan, long intent, UUID caster, Vec3 direction) {
        double maximum = ReworkWorldAmounts.hp(plan.modifiers().maximumInitialScatterDegrees());
        if (maximum <= 0) return direction;
        long seed = intent ^ caster.getMostSignificantBits() ^ Long.rotateLeft(caster.getLeastSignificantBits(), 32);
        var random = new Random(seed);
        double degrees = Math.sqrt(random.nextDouble()) * maximum;
        return ReworkChannels.deflect(direction, degrees, random.nextDouble() * 360);
    }

    /** Actual paid launch/channel start. Preserve the native event identity, source, and listener rules. */
    public static void castAlarm(ServerPlayer caster, ReworkCompiledPlan plan, Vec3 origin) {
        GameEvent event = GameEvent.PROJECTILE_SHOOT;
        var context = GameEvent.Context.of(caster);
        double factor = ReworkWorldAmounts.hp(plan.modifiers().alarmRadiusFactor());
        if (factor >= 1) {
            caster.serverLevel().gameEvent(event, origin, context);
            return;
        }
        double radius = event.getNotificationRadius() * factor;
        var previous = CURRENT_ALARM.get();
        CURRENT_ALARM.set(new Alarm(context, radius * radius));
        try {
            caster.serverLevel().gameEvent(event, origin, context);
        } finally {
            if (previous == null) CURRENT_ALARM.remove();
            else CURRENT_ALARM.set(previous);
        }
    }

    /** The dispatcher sphere applies only to the specific spell context, even if a listener emits another event. */
    public static double alarmRadiusSquared(GameEvent event, GameEvent.Context context) {
        Alarm active = CURRENT_ALARM.get();
        return active != null && event == GameEvent.PROJECTILE_SHOOT && context == active.context
                ? active.radiusSquared : Double.POSITIVE_INFINITY;
    }
}
