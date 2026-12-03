package com.example.akaishi.forbidden.ritual;

import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

/** A donor may settle one paid pulse per rolling Minecraft second across both life rituals. */
public final class RitualDonorClaims {
    private static final String LAST_PULSE = "ForbiddenHexRitualDonorPulse";
    private static final int SECOND = 20;

    private RitualDonorClaims() {}

    public static boolean available(LivingEntity donor) {
        var data = donor.getPersistentData();
        if (!data.contains(LAST_PULSE)) return true;
        long age = donor.level().getGameTime() - data.getLong(LAST_PULSE);
        return age < 0L || age >= SECOND;
    }

    /** Acquire after identifying a viable donor, before taking Source. Release if the second is unpaid. */
    @Nullable
    public static Claim tryClaim(LivingEntity donor) {
        if (donor.level().isClientSide || !available(donor)) return null;
        long tick = donor.level().getGameTime();
        donor.getPersistentData().putLong(LAST_PULSE, tick);
        return new Claim(donor, tick);
    }

    public static final class Claim {
        private final LivingEntity donor;
        private final long tick;
        private boolean released;

        private Claim(LivingEntity donor, long tick) {
            this.donor = donor;
            this.tick = tick;
        }

        public void release() {
            if (released) return;
            released = true;
            var data = donor.getPersistentData();
            if (data.contains(LAST_PULSE) && data.getLong(LAST_PULSE) == tick) data.remove(LAST_PULSE);
        }
    }
}
