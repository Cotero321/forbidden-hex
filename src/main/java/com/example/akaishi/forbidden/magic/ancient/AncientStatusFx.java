package com.example.akaishi.forbidden.magic.ancient;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public final class AncientStatusFx {
    public static final int STASIS_TICKS = 50;
    public static final int SIGNATURE = 1 << 24;
    public static final int OUTLINE_ONLY = 1 << 23;

    private AncientStatusFx() {}

    public static double orbitPhase(double worldTick, float degreesPerTick) {
        double phase = worldTick * degreesPerTick % 360d;
        return phase < 0 ? phase + 360d : phase;
    }

    static AncientSpellFx packet(LivingEntity subject, AncientSpell spell, AncientSpellFx.Phase phase, int instance,
                                 Vec3 origin, Vec3 end, int sourceId, float first, float second, int flags) {
        Vec3 start = origin.distanceToSqr(end) <= 128 * 128 ? origin : end;
        return new AncientSpellFx(spell, phase, instance, subject.level().getGameTime(), sourceId,
                InteractionHand.MAIN_HAND, start, end, subject.getId(), first, second, SIGNATURE | flags);
    }

    static void emit(LivingEntity subject, AncientSpell spell, AncientSpellFx.Phase phase, int instance,
                     Vec3 origin, Vec3 end, int sourceId, float first, float second, int flags) {
        packet(subject, spell, phase, instance, origin, end, sourceId, first, second, flags).send((ServerLevel)subject.level());
    }

    static void stop(LivingEntity subject, AncientSpell spell, int instance) {
        emit(subject, spell, AncientSpellFx.Phase.STOP, instance, subject.position(), subject.position(), -1, 0, 0, 0);
    }

    static void burst(LivingEntity subject, AncientSpell spell, AncientSpellFx.Phase phase, Vec3 start, Vec3 end,
                      int sourceId, float size, int duration) {
        emit(subject, spell, phase, AncientSpellFx.nextInstance(), start, end, sourceId, size, 0, duration);
    }
}
