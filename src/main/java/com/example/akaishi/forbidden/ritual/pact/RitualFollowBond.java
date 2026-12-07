package com.example.akaishi.forbidden.ritual.pact;

import com.example.akaishi.forbidden.ritual.RitualTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** The pact names the destination. Only the creature selected on opening can move. */
public final class RitualFollowBond {
    private static final int LANDING_RADIUS = 3;

    private RitualFollowBond() {}

    @FunctionalInterface
    public interface LandingSafety {
        boolean test(ServerLevel level, Player actor, LivingEntity moving, Vec3 landing);
    }

    public record Check(@Nullable RitualTravel.Quote quote, @Nullable LivingEntity target,
                        @Nullable Component refusal) {
        private static Check refuse(Component reason) {
            return new Check(null, null, reason);
        }
    }

    public static Check check(ServerLevel level, BlockPos core, Player actor, LifePact.Identity pact,
                              @Nullable RitualTravel.Quote locked, LandingSafety safety) {
        if (locked != null && !pact.equals(locked.pact())) return Check.refuse(message("travel_changed"));
        LifePact.Resolution resolved = LifePact.resolve(level, actor.getUUID(), pact, false);
        if (resolved.status() != LifePact.Status.OK || resolved.target() == null) {
            return Check.refuse(resolved.status().message());
        }
        LivingEntity anchor = resolved.target();
        if (!level.hasChunkAt(anchor.blockPosition())) {
            return Check.refuse(LifePact.Status.TARGET_UNLOADED.message());
        }
        if (!level.getWorldBorder().isWithinBounds(anchor.blockPosition())
                || !level.mayInteract(actor, anchor.blockPosition())) {
            return Check.refuse(message("travel_permission"));
        }

        Vec3 pricePoint = anchor.position();
        int multiplier = RitualTravel.multiplier(Vec3.atCenterOf(core), pricePoint, RitualTravel.PRICE_THRESHOLD);
        if (locked != null && multiplier != locked.multiplier()) {
            return Check.refuse(message("follow_price_changed"));
        }

        Vec3 center = Vec3.atCenterOf(core);
        AABB circle = new AABB(center.subtract(4.5d, 2d, 4.5d), center.add(4.5d, 2d, 4.5d));
        LivingEntity moving;
        if (locked == null) {
            List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class, circle,
                    entity -> eligible(entity, actor.getUUID(), circle));
            if (candidates.isEmpty()) return Check.refuse(message("follow_no_subject"));
            if (candidates.size() != 1) {
                MutableComponent types = Component.empty();
                candidates.stream().map(entity -> entity.getType().getDescriptionId()).distinct().sorted()
                        .limit(8).forEach(id -> {
                            if (!types.getSiblings().isEmpty()) types.append(", ");
                            types.append(Component.translatable(id));
                        });
                return Check.refuse(message("follow_many_subjects", candidates.size(), types));
            }
            moving = candidates.get(0);
        } else {
            Entity original = level.getEntity(locked.target());
            if (!(original instanceof LivingEntity entity) || !eligible(entity, actor.getUUID(), circle)) {
                return Check.refuse(message("follow_subject_changed"));
            }
            moving = entity;
        }
        if (moving.getUUID().equals(anchor.getUUID())) return Check.refuse(message("follow_self_destination"));
        if (!level.hasChunkAt(moving.blockPosition()) || !level.mayInteract(actor, moving.blockPosition())) {
            return Check.refuse(message("travel_permission"));
        }

        Vec3 landing = landingNear(level, actor, moving, pricePoint, safety);
        if (landing == null) return Check.refuse(message("travel_no_landing"));
        RitualTravel.Quote quote = new RitualTravel.Quote(moving.getUUID(), level.dimension().location(),
                pricePoint, landing, RitualTravel.PRICE_THRESHOLD, multiplier, pact, moving.getDisplayName().getString());
        return new Check(quote, moving, null);
    }

    private static boolean eligible(LivingEntity entity, UUID owner, AABB circle) {
        return circle.contains(entity.position()) && LifePact.checkTarget(entity, owner, false) == LifePact.Status.OK;
    }

    @Nullable
    private static Vec3 landingNear(ServerLevel level, Player actor, LivingEntity moving, Vec3 anchor,
                                    LandingSafety safety) {
        BlockPos feet = BlockPos.containing(anchor);
        return BlockPos.betweenClosedStream(feet.offset(-LANDING_RADIUS, -LANDING_RADIUS, -LANDING_RADIUS),
                        feet.offset(LANDING_RADIUS, LANDING_RADIUS, LANDING_RADIUS))
                .map(Vec3::atBottomCenterOf)
                .filter(point -> point.distanceToSqr(anchor) <= LANDING_RADIUS * LANDING_RADIUS)
                .sorted(Comparator.comparingDouble(point -> point.distanceToSqr(anchor)))
                .filter(point -> safety.test(level, actor, moving, point))
                .findFirst().orElse(null);
    }

    private static Component message(String key, Object... arguments) {
        return Component.translatable("ritual.forbidden_hex.run." + key, arguments);
    }
}
