package com.example.akaishi.forbidden.projection;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * A display-only creature shown with a projection. It never joins the level's entity list.
 *
 * @param offset    blueprint-local position of the feet, relative to the anchor
 * @param yaw       blueprint-local facing in degrees (0 = south)
 * @param nbt       merged over the entity's default save data (variants, equipment, flags)
 * @param animation GeckoLib trigger as {@code controller/animation}; ignored by other entities
 */
public record ProjectionSpecimen(EntityType<?> type, CompoundTag nbt, Vec3 offset, float yaw, float scale,
                                 @Nullable Component caption, @Nullable Pose pose, @Nullable String animation,
                                 boolean walking, int stage) {
    public ProjectionSpecimen {
        nbt = nbt == null ? new CompoundTag() : nbt.copy();
        offset = offset == null ? Vec3.ZERO : offset;
        scale = scale > 0 && Float.isFinite(scale) ? Math.min(scale, 16f) : 1f;
        yaw = Float.isFinite(yaw) ? yaw : 0f;
        stage = Math.max(0, stage);
    }

    public static ProjectionSpecimen of(EntityType<?> type, Vec3 offset) {
        return new ProjectionSpecimen(type, new CompoundTag(), offset, 0, 1, null, null, null, false, 0);
    }

    public ProjectionSpecimen withNbt(CompoundTag value) {
        return new ProjectionSpecimen(type, value, offset, yaw, scale, caption, pose, animation, walking, stage);
    }

    public ProjectionSpecimen withYaw(float value) {
        return new ProjectionSpecimen(type, nbt, offset, value, scale, caption, pose, animation, walking, stage);
    }

    public ProjectionSpecimen withScale(float value) {
        return new ProjectionSpecimen(type, nbt, offset, yaw, value, caption, pose, animation, walking, stage);
    }

    public ProjectionSpecimen withCaption(@Nullable Component value) {
        return new ProjectionSpecimen(type, nbt, offset, yaw, scale, value, pose, animation, walking, stage);
    }

    public ProjectionSpecimen withPose(@Nullable Pose value) {
        return new ProjectionSpecimen(type, nbt, offset, yaw, scale, caption, value, animation, walking, stage);
    }

    public ProjectionSpecimen withAnimation(@Nullable String value) {
        return new ProjectionSpecimen(type, nbt, offset, yaw, scale, caption, pose, value, walking, stage);
    }

    public ProjectionSpecimen withWalking(boolean value) {
        return new ProjectionSpecimen(type, nbt, offset, yaw, scale, caption, pose, animation, value, stage);
    }

    public ProjectionSpecimen withStage(int value) {
        return new ProjectionSpecimen(type, nbt, offset, yaw, scale, caption, pose, animation, walking, value);
    }

    public ProjectionSpecimen withOffset(Vec3 value) {
        return new ProjectionSpecimen(type, nbt, value, yaw, scale, caption, pose, animation, walking, stage);
    }
}
