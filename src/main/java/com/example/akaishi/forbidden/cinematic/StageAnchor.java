package com.example.akaishi.forbidden.cinematic;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** World position in blocks and the host's Minecraft yaw in degrees, captured at start. */
public record StageAnchor(Vec3 position, float yaw, boolean throneHall) {
    public StageAnchor(Vec3 position, float yaw) {
        this(position, yaw, false);
    }

    public double spacing() {
        return throneHall ? 1.0 : 0.4;
    }

    public Vec3 stagePoint(Vec3 offset) {
        return toWorld(offset.scale(spacing()));
    }

    public static StageAnchor lockFrom(Entity entity) {
        return new StageAnchor(entity.position(), entity.getYRot());
    }

    public Vec3 toWorld(Vec3 offset) {
        return position.add(offset.yRot((float) -Math.toRadians(yaw)));
    }
}
