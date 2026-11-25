package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.magic.exec.resolve.MagicResolvers;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;

import java.util.Comparator;
import java.util.function.Predicate;

public final class AncientTargeting {
    private static final double FLASH_ORIGIN_OFFSET = .6;
    public static final double FLASH_HALF_WIDTH = 1.25;
    public static final float FLASH_WIDTH = (float)(FLASH_HALF_WIDTH * 2);
    record Beam(Vec3 from, Vec3 to, LivingEntity target, Vec3 wallPoint, Direction wallFace) { }
    private record RayEnd(Vec3 point, Direction face) { }

    private AncientTargeting() { }

    static LivingEntity aimed(ServerPlayer player, double range) {
        Vec3 from = player.getEyePosition();
        Vec3 aimed = from.add(player.getLookAngle().scale(range));
        Vec3 to = player.level().clip(new ClipContext(from, aimed, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getLocation();
        return nearestAimed(player, from, to, target -> hostile(player, target));
    }

    /** The caller supplies a ray bounded by known world data. PvP eligibility is server-only. */
    public static LivingEntity previewAimed(Player player, Vec3 from, Vec3 to) {
        if (from.distanceToSqr(to) < 1e-8) return null;
        var target = nearestAimed(player, from, to, candidate -> targetable(player, candidate));
        return target instanceof Player ? null : target;
    }

    private static LivingEntity nearestAimed(Player player, Vec3 from, Vec3 to, Predicate<LivingEntity> filter) {
        return player.level().getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(1), filter)
                .stream().filter(target -> target.getBoundingBox().inflate(.18).clip(from, to).isPresent())
                .min(Comparator.<LivingEntity>comparingDouble(target -> target.getBoundingBox().inflate(.18)
                        .clip(from, to).orElse(to).distanceToSqr(from)).thenComparingInt(LivingEntity::getId)).orElse(null);
    }

    static Beam flash(ServerPlayer player) {
        return beam(player, player.getLookAngle(), 60, FLASH_HALF_WIDTH, true, FLASH_ORIGIN_OFFSET);
    }

    static Beam flash(ServerPlayer player, Vec3 direction, boolean findTarget) {
        return beam(player, direction, 60, FLASH_HALF_WIDTH, findTarget, FLASH_ORIGIN_OFFSET);
    }

    static Beam flashPreview(ServerPlayer player, Vec3 direction) {
        return beam(player, direction, 60, FLASH_HALF_WIDTH, false, 0);
    }

    static Beam beam(ServerPlayer player, double distance, double halfWidth) {
        return beam(player, player.getLookAngle(), distance, halfWidth);
    }

    static Beam beam(ServerPlayer player, Vec3 direction, double distance, double halfWidth) {
        return beam(player, direction, distance, halfWidth, true);
    }

    private static Beam beam(ServerPlayer player, Vec3 direction, double distance, double halfWidth, boolean findTarget) {
        return beam(player, direction, distance, halfWidth, findTarget, 0);
    }

    private static Beam beam(ServerPlayer player, Vec3 direction, double distance, double halfWidth,
                             boolean findTarget, double originOffset) {
        Vec3 eye = player.getEyePosition();
        Vec3 axis = direction.normalize();
        Vec3 from = eye.add(axis.scale(originOffset));
        Vec3 side = axis.cross(Math.abs(axis.y) < .97 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        Vec3 up = axis.cross(side);
        double reach = distance;
        RayEnd wall = null;
        Vec3 displacement = axis.scale(distance);
        // Do not shorten later rays to an earlier hit: a ray ending on a block face
        // can visit the cell without reporting a shape intersection on that endpoint.
        for (int x = -1; x <= 1; ++x) for (int y = -1; y <= 1; ++y) {
            Vec3 lane = eye.add(side.scale(x * halfWidth * .99)).add(up.scale(y * halfWidth * .99));
            RayEnd edge = opaqueRay(player.serverLevel(), lane, lane.add(displacement));
            double projected = Math.max(0, edge.point().subtract(lane).dot(axis));
            if (projected < reach || projected == reach && edge.face() != null && (wall == null || x == 0 && y == 0))
                wall = edge.face() == null ? null : edge;
            reach = Math.min(reach, projected);
        }
        final double length = Math.max(0, reach - originOffset);
        Vec3 to = from.add(axis.scale(length));
        Vec3 wallPoint = wall == null ? null : wall.point();
        Direction wallFace = wall == null ? null : wall.face();
        if (length < .002 || !findTarget) return new Beam(from, to, null, wallPoint, wallFace);
        LivingEntity hit = player.level().getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(halfWidth * 1.42),
                        target -> hostile(player, target))
                .stream().filter(target -> beamIntersects(from, axis, side, up, length, halfWidth, target.getBoundingBox()))
                .filter(target -> {
                    Vec3 center = target.getBoundingBox().getCenter();
                    return opaqueEnd(player.serverLevel(), from, center).distanceToSqr(center) < 1e-6;
                })
                .min(Comparator.<LivingEntity>comparingDouble(target -> target.getBoundingBox().getCenter().subtract(from).dot(axis))
                        .thenComparingInt(LivingEntity::getId)).orElse(null);
        return new Beam(from, to, hit, wallPoint, wallFace);
    }

    static boolean beamIntersects(Vec3 from, Vec3 axis, Vec3 side, Vec3 up, double length, double halfWidth, AABB box) {
        Vec3 displacement = box.getCenter().subtract(from.add(axis.scale(length * .5)));
        Vec3 extents = new Vec3(box.getXsize() * .5, box.getYsize() * .5, box.getZsize() * .5);
        Vec3[] beamAxes = {axis, side, up};
        Vec3[] boxAxes = {new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1)};
        for (Vec3 beamAxis : beamAxes)
            if (separated(displacement, extents, axis, side, up, length, halfWidth, beamAxis)) return false;
        for (Vec3 boxAxis : boxAxes) {
            if (separated(displacement, extents, axis, side, up, length, halfWidth, boxAxis)) return false;
            for (Vec3 beamAxis : beamAxes)
                if (separated(displacement, extents, axis, side, up, length, halfWidth, beamAxis.cross(boxAxis))) return false;
        }
        return true;
    }

    private static boolean separated(Vec3 delta, Vec3 extents, Vec3 axis, Vec3 side, Vec3 up, double length, double halfWidth, Vec3 line) {
        if (line.lengthSqr() < 1e-12) return false;
        double a = Math.abs(axis.dot(line)) * length * .5 + halfWidth * (Math.abs(side.dot(line)) + Math.abs(up.dot(line)));
        double b = Math.abs(line.x) * extents.x + Math.abs(line.y) * extents.y + Math.abs(line.z) * extents.z;
        return Math.abs(delta.dot(line)) > a + b + 1e-8;
    }

    private static Vec3 opaqueEnd(ServerLevel level, Vec3 from, Vec3 to) {
        return opaqueRay(level, from, to).point();
    }

    private static RayEnd opaqueRay(ServerLevel level, Vec3 from, Vec3 to) {
        return BlockGetter.traverseBlocks(from, to, level, (world, position) -> {
            boolean loaded = world.hasChunkAt(position);
            if (loaded && !world.getBlockState(position).isSolidRender(world, position)) return null;
            var hit = Shapes.block().clip(from, to, position);
            // A traversed loaded cell is only an obstruction when the shape is actually hit.
            return hit == null ? (loaded ? null : new RayEnd(from, null)) : new RayEnd(hit.getLocation(), loaded ? hit.getDirection() : null);
        }, world -> new RayEnd(to, null));
    }

    static boolean hostile(ServerPlayer caster, LivingEntity target) {
        return targetable(caster, target) && (!(target instanceof Player player)
                || caster.getServer().isPvpAllowed() && caster.canHarmPlayer(player));
    }

    private static boolean targetable(Player caster, LivingEntity target) {
        if (target == caster || !target.isAlive() || target.isSpectator() || target.isAlliedTo(caster)
                || caster.isAlliedTo(target) || MagicResolvers.hidden(target)) return false;
        if (target instanceof Player) return true;
        if (target instanceof OwnableEntity owned && owned.getOwnerUUID() != null) return false;
        return !(target instanceof com.example.akaishi.forbidden.familiar.entity.FamiliarEntity);
    }
}
