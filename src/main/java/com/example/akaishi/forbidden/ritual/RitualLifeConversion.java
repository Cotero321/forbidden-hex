package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.altar.SourceAltarBlockEntity;
import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition.Outcome;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.Locale;
import java.util.UUID;

/** One paid pulse on the server thread. Both the donor and the receiving altar are checked before debit. */
final class RitualLifeConversion {
    record Target(BlockPos position, UUID identity) {
    }

    record Pulse(SourceAltarBlockEntity altar, Animal donor, int halfHp) {
    }

    private RitualLifeConversion() {
    }

    @Nullable
    static SourceAltarBlockEntity findAltar(ServerLevel level, BlockPos core, Player player, Outcome.LifeEnergy spec) {
        return SourceEnergyNetwork.receivingAltars(level, core).stream()
                .filter(altar -> altar.getBlockPos().distSqr(core) <= (double) spec.altarRadius() * spec.altarRadius())
                .filter(altar -> level.mayInteract(player, altar.getBlockPos()))
                .findFirst().orElse(null);
    }

    static Component describeTarget(BlockPos pos) {
        return Component.literal(pos.getX() + ", " + pos.getY() + ", " + pos.getZ());
    }

    @Nullable
    static Component checkStart(ServerLevel level, BlockPos core, Player player, Outcome.LifeEnergy spec,
                                @Nullable SourceAltarBlockEntity altar) {
        if (!RitualRuntime.canAct(level, core, player)) return RitualRuntime.msg("conversion_permission");
        if (altar == null) return RitualRuntime.msg("conversion_altar_missing");
        if (altar.receiveCapacity() < spec.unitsPerHalfHp()) {
            return RitualRuntime.msg("conversion_altar_full", describeTarget(altar.getBlockPos()));
        }
        Animal donor = donor(level, core, spec);
        return donor == null || !RitualDonorClaims.available(donor) ? RitualRuntime.msg("conversion_no_donor") : null;
    }

    @Nullable
    static Pulse plan(ServerLevel level, BlockPos core, @Nullable Player player, Outcome.LifeEnergy spec, RitualRun run) {
        Target target = run.conversionTarget;
        if (!RitualRuntime.canAct(level, core, player) || target == null
                || target.position().distSqr(core) > (double) spec.altarRadius() * spec.altarRadius()
                || !level.mayInteract(player, target.position())) {
            unavailable(run);
            return null;
        }
        SourceAltarBlockEntity altar = SourceEnergyNetwork.receivingAltar(level, core, target.position());
        if (altar == null || !altar.matchesRitualReceiver(target.identity())) {
            unavailable(run);
            return null;
        }
        RitualRuntime.setHold(run, RitualRun.Hold.CONVERSION_ALTAR, false);
        long capacity = altar.receiveCapacity() / spec.unitsPerHalfHp();
        RitualRuntime.setHold(run, RitualRun.Hold.CONVERSION_FULL, capacity == 0);
        Animal donor = donor(level, core, spec);
        RitualRuntime.setHold(run, RitualRun.Hold.CONVERSION_DONOR, donor == null);
        boolean busy = donor != null && !RitualDonorClaims.available(donor);
        RitualRuntime.setHold(run, RitualRun.Hold.DONOR_BUSY, busy);
        if (capacity == 0 || donor == null || busy) return null;
        int available = (int) Math.floor((donor.getHealth() - 1) * 2.0);
        return new Pulse(altar, donor, (int) Math.min(capacity, Math.min(available, spec.halfHpPerSecond())));
    }

    private static void unavailable(RitualRun run) {
        RitualRuntime.setHold(run, RitualRun.Hold.CONVERSION_ALTAR, true);
        RitualRuntime.setHold(run, RitualRun.Hold.CONVERSION_FULL, false);
        RitualRuntime.setHold(run, RitualRun.Hold.CONVERSION_DONOR, false);
        RitualRuntime.setHold(run, RitualRun.Hold.DONOR_BUSY, false);
    }

    @Nullable
    private static Animal donor(ServerLevel level, BlockPos core, Outcome.LifeEnergy spec) {
        Vec3 center = Vec3.atCenterOf(core);
        double radiusSquared = (double) spec.donorRadius() * spec.donorRadius();
        return level.getEntitiesOfClass(Animal.class, new AABB(core).inflate(spec.donorRadius()), animal ->
                        animal.isAlive() && !animal.isBaby() && !animal.isInvulnerable() && animal.getHealth() >= 1.5F
                                && (!(animal instanceof TamableAnimal tame) || !tame.isTame())
                                && animal.distanceToSqr(center) <= radiusSquared
                                && spec.donors().contains(BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType())))
                // Prefer an available donor. A busy one is only evidence for the shared 20-tick hold.
                .stream().min(Comparator.comparing((Animal animal) -> !RitualDonorClaims.available(animal))
                        .thenComparingDouble(animal -> animal.distanceToSqr(center))
                        .thenComparing(Animal::getUUID)).orElse(null);
    }

    static boolean convert(Pulse pulse, Outcome.LifeEnergy spec, RitualRun run) {
        Animal donor = pulse.donor();
        float before = donor.getHealth();
        long planned = (long) pulse.halfHp() * spec.unitsPerHalfHp();
        if (!donor.isAlive() || before - pulse.halfHp() * 0.5F < 1 || pulse.altar().receiveCapacity() < planned) return false;
        donor.setHealth(before - pulse.halfHp() * 0.5F);
        double actual = before - (double) donor.getHealth();
        long units = (long) Math.floor(actual * 2 * spec.unitsPerHalfHp());
        if (units <= 0 || units > planned || !pulse.altar().receive(units)) {
            if (actual > 0) donor.setHealth(before);
            return false;
        }
        run.conversionHp += actual;
        run.conversionUnits += units;
        return true;
    }

    static Component ledger(RitualRun run) {
        return RitualRuntime.msg("conversion_ledger", describeTarget(run.conversionTarget.position()),
                String.format(Locale.ROOT, "%.2f", run.conversionHp),
                String.format(Locale.ROOT, "%.1f", run.conversionUnits / 2d));
    }
}
