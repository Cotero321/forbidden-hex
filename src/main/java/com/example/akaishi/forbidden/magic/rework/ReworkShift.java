package com.example.akaishi.forbidden.magic.rework;

import java.math.BigInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 折 first batch (2026-11-26, user Q1=A): self only, along the horizontal look (yaw) direction whatever the pitch.
 * The bounding box is walked in quarter-block steps (smaller than the 0.6 box, so no thin obstacle is skipped); the
 * walk stops at the last step whose box is in a loaded chunk, collision-free (blocks, border, solid entities) and not
 * in lava. Less than one whole block of legal travel resists before reservation. Only the distance actually travelled
 * is reserved; the remainder returns with the ledger. Purchased distance is already capped at 8 blocks by the compiler.
 */
public final class ReworkShift {
    public static final int STEPS_PER_BLOCK = 4, MAX_STEPS = 32;

    public record Destination(Vec3 from, Vec3 to, ExactValue blocks) {}

    private ReworkShift() {}

    /** Pure: null when no legal destination at least one block away exists. */
    public static Destination plan(ServerPlayer player, ExactValue budget) {
        if (player == null || budget == null || budget.signum() <= 0 || player.isPassenger() || player.isSleeping()) return null;
        ExactValue scaled = budget.multiply(STEPS_PER_BLOCK);
        int max = scaled.numerator().divide(scaled.denominator()).min(BigInteger.valueOf(MAX_STEPS)).intValueExact();
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        Vec3 dir = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
        Vec3 from = player.position();
        AABB box = player.getBoundingBox();
        ServerLevel level = player.serverLevel();
        int good = 0;
        for (int i = 1; i <= max; i++) {
            AABB moved = box.move(dir.scale(i / (double) STEPS_PER_BLOCK));
            if (!level.hasChunkAt(BlockPos.containing(moved.getCenter())) || !level.noCollision(player, moved) || lava(level, moved)) break;
            good = i;
        }
        if (good < STEPS_PER_BLOCK) return null;
        return new Destination(from, from.add(dir.scale(good / (double) STEPS_PER_BLOCK)), ExactValue.of(good, STEPS_PER_BLOCK));
    }

    private static boolean lava(ServerLevel level, AABB box) {
        return BlockPos.betweenClosedStream(box.deflate(1e-7)).anyMatch(pos -> level.getFluidState(pos).is(FluidTags.LAVA));
    }
}
