package com.example.akaishi.forbidden.magic.projectile;

import com.example.akaishi.forbidden.wand.WandItem;
import com.example.akaishi.forbidden.wand.WandSessionLinks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Server-side outlet for the ordinary wand; camera and item-model transforms never enter collision. */
public final class WandProjectileLaunch {
    private static final double SIDE = .32d, REACH = .48d, DROP = .28d;
    private static final double EPSILON = 1e-6d;

    private WandProjectileLaunch() { }

    public static InteractionHand castingHand(Entity caster) {
        if (!(caster instanceof ServerPlayer player) || !player.isUsingItem()) return null;
        var hand = player.getUsedItemHand();
        var stack = player.getItemInHand(hand);
        return stack == player.getUseItem() && stack == WandSessionLinks.original(player.getUUID())
                && stack.getItem() instanceof WandItem && WandItem.parts(stack).size() == 3 ? hand : null;
    }

    public static Vec3 outlet(ServerPlayer player, InteractionHand hand) {
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        double side = arm == HumanoidArm.RIGHT ? SIDE : -SIDE;
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        return player.getEyePosition().add(player.getLookAngle().scale(REACH))
                .add(-Mth.cos(yaw) * side, -DROP, -Mth.sin(yaw) * side);
    }

    /** Test the whole short exit corridor (including the bolt's size) before a bolt exists in the world. */
    public static boolean isClear(ServerLevel level, ServerPlayer player, SpellProjectile bolt, Vec3 outlet) {
        Vec3 eye = player.getEyePosition();
        AABB atEnd = bolt.getBoundingBox();
        AABB corridor = atEnd.expandTowards(eye.subtract(outlet));
        var border = level.getWorldBorder();
        // WorldBorder.isWithinBounds(AABB) tests overlap, so it would accept a partially outside bolt.
        if (corridor.minX < border.getMinX() || corridor.maxX > border.getMaxX()
                || corridor.minZ < border.getMinZ() || corridor.maxZ > border.getMaxZ()
                || corridor.minY < level.getMinBuildHeight() || corridor.maxY > level.getMaxBuildHeight()) return false;
        for (int x = Mth.floor(corridor.minX) - 1; x <= Mth.floor(corridor.maxX) + 1; x++) {
            for (int z = Mth.floor(corridor.minZ) - 1; z <= Mth.floor(corridor.maxZ) + 1; z++) {
                if (!level.hasChunkAt(new BlockPos(x, Mth.floor(outlet.y), z))) return false;
            }
        }
        double halfX = atEnd.getXsize() * .5d, halfZ = atEnd.getZsize() * .5d;
        double height = atEnd.getYsize();
        for (var shape : level.getBlockCollisions(bolt, corridor)) {
            for (AABB bounds : shape.toAabbs()) {
                // Minkowski sum for the bolt's bottom-centre position. Keep vanilla block shapes, including slabs.
                AABB expanded = new AABB(bounds.minX - halfX, bounds.minY - height, bounds.minZ - halfZ,
                        bounds.maxX + halfX, bounds.maxY, bounds.maxZ + halfZ).deflate(EPSILON);
                if (expanded.contains(eye) || expanded.contains(outlet) || expanded.clip(eye, outlet).isPresent()) return false;
            }
        }
        return true;
    }

    /** Aim at the first physical object under the crosshair. The projectile itself still resolves the actual hit. */
    public static Vec3 aimDirection(ServerLevel level, ServerPlayer player, SpellProjectile bolt, Vec3 outlet, double range) {
        Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
        Vec3 end = eye.add(look.scale(Math.max(1d, Math.min(range, 128d))));
        Vec3 aim = clipLoadedBlocks(level, new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        var hit = ProjectileUtil.getEntityHitResult(level, player, eye, aim, new AABB(eye, aim).inflate(1d),
                entity -> entity != player && bolt.canHitForAim(entity), 0.0f);
        if (hit != null) {
            // This ProjectileUtil overload selects the nearest box but returns the entity's position.
            aim = hit.getEntity().getBoundingBox().clip(eye, aim).orElse(aim);
        }
        Vec3 delta = aim.subtract(outlet);
        // At point-blank distance the crosshair can be behind the muzzle; don't turn a bolt back into its caster.
        return delta.dot(look) > EPSILON ? delta.normalize() : look;
    }

    /** Clip a server-side aim ray to the first collider or unloaded chunk boundary. */
    public static Vec3 clipLoadedBlocks(ServerLevel level, ClipContext context) {
        Vec3 from = context.getFrom(), to = context.getTo();
        // Vanilla clip can fetch/generate a chunk for a distant block read. Stop at the first missing chunk.
        return BlockGetter.traverseBlocks(from, to, context, (clip, pos) -> {
            var chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                    SectionPos.blockToSectionCoord(pos.getZ()));
            if (chunk == null) return new AABB(pos).clip(from, to).orElse(to);
            if (level.isOutsideBuildHeight(pos)) return null;
            var state = chunk.getBlockState(pos);
            var hit = level.clipWithInteractionOverride(from, to, pos, clip.getBlockShape(state, level, pos), state);
            return hit == null ? null : hit.getLocation();
        }, clip -> to);
    }
}
