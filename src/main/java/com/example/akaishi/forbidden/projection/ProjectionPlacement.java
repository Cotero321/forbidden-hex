package com.example.akaishi.forbidden.projection;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;

/**
 * Where and how one blueprint is laid into the world. Local offsets are mirrored first, then rotated about the
 * anchor, matching vanilla structure templates. {@code stage} is the highest cumulative display stage shown.
 */
public record ProjectionPlacement(ResourceLocation blueprint, int variant, int stage, BlockPos anchor,
                                  Rotation rotation, Mirror mirror) {
    private static final Rotation[] ROTATIONS = Rotation.values();
    private static final Mirror[] MIRRORS = Mirror.values();

    public ProjectionPlacement {
        Objects.requireNonNull(blueprint, "blueprint");
        anchor = anchor.immutable();
        rotation = rotation == null ? Rotation.NONE : rotation;
        mirror = mirror == null ? Mirror.NONE : mirror;
        variant = Math.max(0, variant);
        stage = Math.max(0, stage);
    }

    public static ProjectionPlacement of(ResourceLocation blueprint, BlockPos anchor) {
        return new ProjectionPlacement(blueprint, 0, 0, anchor, Rotation.NONE, Mirror.NONE);
    }

    public BlockPos world(BlockPos local) {
        return StructureTemplate.transform(local, mirror, rotation, BlockPos.ZERO).offset(anchor);
    }

    public Vec3 world(Vec3 local) {
        return StructureTemplate.transform(local, mirror, rotation, BlockPos.ZERO)
                .add(anchor.getX(), anchor.getY(), anchor.getZ());
    }

    /** Blueprint-frame state as it should stand in the world. */
    public BlockState worldState(BlockState local) {
        return local.mirror(mirror).rotate(rotation);
    }

    /** World state expressed in the blueprint frame, so orientation-aware matchers compare like with like. */
    public BlockState localState(BlockState world) {
        return world.rotate(inverse(rotation)).mirror(mirror);
    }

    /** Entity yaw in degrees (0 = south), transformed with the placement. */
    public float worldYaw(float localYaw) {
        float yaw = switch (mirror) {
            case LEFT_RIGHT -> 180 - localYaw;
            case FRONT_BACK -> -localYaw;
            default -> localYaw;
        };
        return yaw + switch (rotation) {
            case CLOCKWISE_90 -> 90;
            case CLOCKWISE_180 -> 180;
            case COUNTERCLOCKWISE_90 -> 270;
            default -> 0;
        };
    }

    public ProjectionPlacement withVariant(int value) {
        return new ProjectionPlacement(blueprint, value, stage, anchor, rotation, mirror);
    }

    public ProjectionPlacement withStage(int value) {
        return new ProjectionPlacement(blueprint, variant, value, anchor, rotation, mirror);
    }

    public ProjectionPlacement withAnchor(BlockPos value) {
        return new ProjectionPlacement(blueprint, variant, stage, value, rotation, mirror);
    }

    public ProjectionPlacement withRotation(Rotation value) {
        return new ProjectionPlacement(blueprint, variant, stage, anchor, value, mirror);
    }

    public ProjectionPlacement withMirror(Mirror value) {
        return new ProjectionPlacement(blueprint, variant, stage, anchor, rotation, value);
    }

    public static Rotation inverse(Rotation rotation) {
        return switch (rotation) {
            case CLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
            case COUNTERCLOCKWISE_90 -> Rotation.CLOCKWISE_90;
            default -> rotation;
        };
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(blueprint);
        buffer.writeVarInt(variant);
        buffer.writeVarInt(stage);
        buffer.writeBlockPos(anchor);
        buffer.writeByte(rotation.ordinal());
        buffer.writeByte(mirror.ordinal());
    }

    /** Reads a placement written by {@link #write}; out-of-range enum ordinals fall back to identity. */
    public static ProjectionPlacement read(FriendlyByteBuf buffer) {
        ResourceLocation id = buffer.readResourceLocation();
        int variant = buffer.readVarInt();
        int stage = buffer.readVarInt();
        BlockPos anchor = buffer.readBlockPos();
        int rotation = buffer.readUnsignedByte();
        int mirror = buffer.readUnsignedByte();
        return new ProjectionPlacement(id, variant, stage, anchor,
                rotation < ROTATIONS.length ? ROTATIONS[rotation] : Rotation.NONE,
                mirror < MIRRORS.length ? MIRRORS[mirror] : Mirror.NONE);
    }
}
