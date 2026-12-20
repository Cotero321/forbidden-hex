package com.example.akaishi.forbidden.forge.magic.visual;

import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.forge.client.hud.WandCoreSelector;
import com.example.akaishi.forbidden.forge.client.visual.ClientWandVisuals;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellCoreItem;
import com.example.akaishi.forbidden.magic.ancient.AncientTargeting;
import com.example.akaishi.forbidden.magic.exec.resolve.MagicResolvers;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import com.example.akaishi.forbidden.wand.WandItem;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.internal.client.VisualPipelineShaders;
import net.minecraft.world.phys.shapes.Shapes;
import org.joml.Matrix4f;

/** Client aiming references for supported wand deliveries; never a hit or permission grant. */
final class WandTargetPreview {
    private static final double MAX_RANGE = 64;
    private static final double PROJECTILE_ARM = .19;
    // Half-extent in normalized screen space; the complete mark spans at most about 9% of viewport height head-on.
    private static final double PROJECTILE_HALF_NDC = .09;
    private Player owner;
    private ItemStack wand = ItemStack.EMPTY;
    private List<LivingEntity> entities = List.of();
    private SurfaceMarker marker;
    private boolean neutralTarget;

    private enum Mark { PLACEMENT, PROJECTILE_REFERENCE }
    private record SurfaceMarker(Mark kind, BlockHitResult hit, BlockState original) { }

    void clear() {
        owner = null;
        wand = ItemStack.EMPTY;
        entities = List.of();
        marker = null;
        neutralTarget = false;
    }

    private static boolean visible(Minecraft mc) {
        return ForbiddenVisualConfig.WAND_TARGET_PREVIEW.get() && mc.player != null && mc.player.isAlive()
                && !mc.player.isSpectator() && !mc.options.hideGui && mc.screen == null && !WandCoreSelector.isOpen();
    }

    void tick() {
        var mc = Minecraft.getInstance();
        if (!visible(mc)) {
            clear();
            return;
        }
        var held = ClientWandVisuals.wand();
        if (!held.isEmpty()) {
            var ancient = AncientSpellCoreItem.spell(WandItem.spell(held));
            if (ancient != null) {
                clear();
                double range = ancient.aimedFieldRange();
                if (WandItem.parts(held).size() == 3) {
                    owner = mc.player;
                    wand = held;
                    var eye = owner.getEyePosition();
                    if (range > 0) {
                        setMarker(Mark.PLACEMENT, surface(owner, eye, range));
                    } else if (ancient.aimedTargetRange() > 0) {
                        var end = trace(owner, eye, ancient.aimedTargetRange()).getLocation();
                        var target = AncientTargeting.previewAimed(owner, eye, end);
                        if (target != null && owner.hasLineOfSight(target)) entities = List.of(target);
                    }
                }
                return;
            }
        }
        var plan = ClientWandVisuals.previewPlan();
        if (plan == null) {
            clear();
            return;
        }
        clear();
        // World-free geometry is only an aiming reference, never a target/permission/count prediction.
        var delivery = plan.syntax().mainDelivery();
        double range = plan.effects().stream().mapToDouble(effect -> {
            var distance = effect.spatial().range();
            return distance.numerator().doubleValue() / distance.denominator().doubleValue();
        }).min().orElse(0);
        if (!Double.isFinite(range) || range <= 0 || range > MAX_RANGE) return;
        owner = mc.player;
        wand = ClientWandVisuals.wand();
        var eye = owner.getEyePosition();
        if (delivery == ReworkWordCatalog.MainDelivery.PROJECT || delivery == ReworkWordCatalog.MainDelivery.CHANNEL) {
            // Reference the first block surface on the eye ray. Do not predict living hits or the bolt's future path.
            setMarker(Mark.PROJECTILE_REFERENCE, surface(owner, eye, range));
            return;
        }
        if (delivery == ReworkWordCatalog.MainDelivery.PLACE) {
            var hit = surface(owner, eye, range);
            if (hit == null || hit.getDirection() != Direction.UP) return;
            var level = owner.level();
            for (int dy = 1; dy <= 2; dy++) {
                var above = hit.getBlockPos().above(dy);
                if (!level.isLoaded(above) || level.isOutsideBuildHeight(above)
                        || !level.getWorldBorder().isWithinBounds(above)
                        || !level.getBlockState(above).getCollisionShape(level, above).isEmpty()) return;
            }
            setMarker(Mark.PLACEMENT, hit);
        } else if (delivery == ReworkWordCatalog.MainDelivery.ATTACH
                && plan.effects().stream().noneMatch(effect -> effect.word().key() == ReworkWordCatalog.WordKey.DECOY)) {
            var end = trace(owner, eye, range).getLocation();
            // Select the first physical body before filtering visibility, so a hidden body cannot reveal one behind it.
            var hit = ProjectileUtil.getEntityHitResult(owner, eye, end,
                    owner.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1),
                    entity -> entity instanceof LivingEntity && entity != owner && !entity.isSpectator() && entity.isPickable(),
                    eye.distanceToSqr(end));
            if (hit != null && hit.getEntity() instanceof LivingEntity target && target.isAlive()
                    && !MagicResolvers.hidden(target) && !target.isInvisibleTo(owner) && owner.hasLineOfSight(target)) {
                neutralTarget = true;
                entities = List.of(target);
            }
        }
    }

    private void setMarker(Mark kind, BlockHitResult hit) {
        if (hit != null && marker == null) marker = new SurfaceMarker(kind, hit, owner.level().getBlockState(hit.getBlockPos()));
    }

    /** Same collider/fluid rules as placement, but a preview never queries beyond the first unavailable chunk. */
    private static BlockHitResult surface(Player player, Vec3 eye, double range) {
        var hit = trace(player, eye, range);
        return hit.getType() == HitResult.Type.BLOCK && !hit.isInside() ? hit : null;
    }

    private static BlockHitResult trace(Player player, Vec3 eye, double range) {
        var level = player.level();
        Vec3 end = eye.add(player.getLookAngle().normalize().scale(Math.max(1d, range)));
        var clip = new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player);
        var miss = BlockHitResult.miss(end, Direction.getNearest(end.x - eye.x, end.y - eye.y, end.z - eye.z), BlockPos.containing(end));
        return BlockGetter.traverseBlocks(eye, end, clip, (ctx, pos) -> {
            if (level.isOutsideBuildHeight(pos)) return null;
            if (!level.isLoaded(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
                var edge = Shapes.block().clip(eye, end, pos);
                return BlockHitResult.miss(edge == null || edge.isInside() ? eye : edge.getLocation(),
                        miss.getDirection(), pos.immutable());
            }
            var state = level.getBlockState(pos);
            return level.clipWithInteractionOverride(eye, end, pos, ctx.getBlockShape(state, level, pos), state);
        }, ctx -> miss);
    }

    boolean hasTarget() {
        return owner != null && (marker != null || !entities.isEmpty());
    }

    void paint(PoseStack pose, VisualRenderGraph.PassContext<VisualPipelineFrame> pass,
            Vec3 camera, Matrix4f projection, float partial) {
        if (!hasTarget()) return;
        var mc = Minecraft.getInstance();
        if (mc.player != owner || !visible(mc) || owner.getMainHandItem() != wand && owner.getOffhandItem() != wand) return;
        var shader = VisualPipelineShaders.geometry();
        if (shader == null) return;
        GeometryPass.draw(shader, pass, GeometryPass.Primitive.LINES, GeometryPass.BlendMode.ALPHA,
                lines -> paint(lines, pose, camera, projection, partial));
    }

    private void paint(EnergyGeometry.Sink lines, PoseStack pose, Vec3 camera, Matrix4f projection, float partial) {
        for (var target : entities) {
            if (!target.isAlive() || target.level() != owner.level() || MagicResolvers.hidden(target)
                    || neutralTarget && target.isInvisibleTo(owner) || !owner.hasLineOfSight(target)) continue;
            var interpolated = target.getPosition(partial).subtract(target.position()).subtract(camera);
            var box = target.getBoundingBox().inflate(.025).move(interpolated);
            float color = neutralTarget ? .82f : 1f;
            emitBox(lines, pose.last().pose(), box, color, neutralTarget ? .82f : .44f,
                    neutralTarget ? .82f : .44f, .69f);
        }
        if (marker != null) {
            var pos = marker.hit().getBlockPos();
            if (owner.level().isLoaded(pos) && owner.level().getBlockState(pos) == marker.original())
                paintMarker(pose.last(), lines, camera, projection, marker);
        }
    }

    private static void emitBox(EnergyGeometry.Sink out, Matrix4f matrix,
            net.minecraft.world.phys.AABB box, float r, float g, float b, float alpha) {
        Vec3[] corners = new Vec3[8];
        for (int i = 0; i < 8; i++) corners[i] = new Vec3((i & 1) == 0 ? box.minX : box.maxX,
                (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ);
        for (int i = 0; i < 8; i++) for (int bit : new int[]{1, 2, 4}) if ((i & bit) == 0)
            line(out, matrix, corners[i], corners[i | bit], r, g, b, alpha);
    }

    private static void paintMarker(PoseStack.Pose pose, EnergyGeometry.Sink lines,
            Vec3 camera, Matrix4f projection, SurfaceMarker marker) {
        var face = marker.hit().getDirection();
        var normal = Vec3.atLowerCornerOf(face.getNormal());
        var u = face.getAxis() == Direction.Axis.X ? new Vec3(0, 0, 1) : new Vec3(1, 0, 0);
        var v = normal.cross(u);
        var center = marker.hit().getLocation().subtract(camera).add(normal.scale(.012));
        if (marker.kind() == Mark.PLACEMENT) {
            Vec3 a = center.add(u.scale(.29)), b = center.add(v.scale(.29));
            Vec3 c = center.subtract(u.scale(.29)), d = center.subtract(v.scale(.29));
            line(lines, pose.pose(), a, b, .29f, .91f, .91f, .82f);
            line(lines, pose.pose(), b, c, .29f, .91f, .91f, .82f);
            line(lines, pose.pose(), c, d, .29f, .91f, .91f, .82f);
            line(lines, pose.pose(), d, a, .29f, .91f, .91f, .82f);
        } else {
            var view = pose.pose();
            double depth = -(view.m02() * center.x + view.m12() * center.y + view.m22() * center.z + view.m32());
            double focal = Math.abs(projection.m11());
            if (!(depth > 0) || !Double.isFinite(depth) || !(focal > 0) || !Double.isFinite(focal)) return;
            double outer = Math.min(PROJECTILE_ARM, PROJECTILE_HALF_NDC * depth / focal);
            double inner = outer * (.05 / PROJECTILE_ARM);
            for (int a = -1; a <= 1; a += 2) for (int b = -1; b <= 1; b += 2) {
                var arm = u.scale(a).add(v.scale(b));
                line(lines, pose.pose(), center.add(arm.scale(inner)), center.add(arm.scale(outer)), 1f, .74f, .30f, .82f);
            }
        }
    }

    private static void line(EnergyGeometry.Sink lines, Matrix4f matrix,
            Vec3 a, Vec3 b, float r, float g, float blue, float alpha) {
        lines.vertex(matrix, (float) a.x, (float) a.y, (float) a.z, 0, 0, r, g, blue, alpha);
        lines.vertex(matrix, (float) b.x, (float) b.y, (float) b.z, 0, 0, r, g, blue, alpha);
    }
}

