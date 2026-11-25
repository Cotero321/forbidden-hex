package com.example.akaishi.forbidden.forge.magic.visual;

import com.example.akaishi.forbidden.api.magic.exec.MagicContext;
import com.example.akaishi.forbidden.api.magic.exec.MagicExecRegistry;
import com.example.akaishi.forbidden.api.magic.exec.MagicShape;
import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.forge.client.hud.WandCoreSelector;
import com.example.akaishi.forbidden.forge.client.visual.ClientWandVisuals;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellCoreItem;
import com.example.akaishi.forbidden.magic.ancient.AncientTargeting;
import com.example.akaishi.forbidden.magic.exec.MagicPipeline;
import com.example.akaishi.forbidden.magic.exec.effect.BreakExecutors;
import com.example.akaishi.forbidden.magic.exec.resolve.MagicResolvers;
import com.example.akaishi.forbidden.magic.formula.SpellPlanAdapter;
import com.example.akaishi.forbidden.magic.table.MagicIds;
import com.example.akaishi.forbidden.wand.WandItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.joml.Matrix4f;

/** Client aiming references for supported wand deliveries; never a hit or permission grant. */
final class WandTargetPreview {
    private static final int MAX_ENTITIES = 8;
    private static final int MAX_BLOCKS = 4;
    private static final double MAX_RANGE = 64;
    private static final double PROJECTILE_ARM = .19;
    // Half-extent in normalized screen space; the complete mark spans at most about 9% of viewport height head-on.
    private static final double PROJECTILE_HALF_NDC = .09;
    private Player owner;
    private ItemStack wand = ItemStack.EMPTY;
    private List<LivingEntity> entities = List.of();
    private List<BlockPos> blocks = List.of();
    private SurfaceMarker marker;

    private enum Mark { PLACEMENT, PROJECTILE_REFERENCE }
    private record SurfaceMarker(Mark kind, BlockHitResult hit, BlockState original) { }

    void clear() {
        owner = null;
        wand = ItemStack.EMPTY;
        entities = List.of();
        blocks = List.of();
        marker = null;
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
        var delivery = plan.delivery().deliveryId();
        double range = plan.delivery().range();
        if (MagicIds.Delivery.ECHO.equals(delivery) || !Double.isFinite(range) || range <= 0 || range > MAX_RANGE) {
            clear();
            return;
        }
        owner = mc.player;
        wand = ClientWandVisuals.wand();
        marker = null;
        var eye = owner.getEyePosition();
        if (MagicIds.Delivery.PROJECTILE.equals(delivery)) {
            // Reference the first block surface on the eye ray. Do not predict living hits or the bolt's future path.
            entities = List.of();
            blocks = List.of();
            setMarker(Mark.PROJECTILE_REFERENCE, surface(owner, eye, range));
            return;
        }
        boolean place = MagicIds.Delivery.PLACE.equals(delivery);
        var shape = place ? MagicShape.AREA : MagicShape.valueOf(plan.target().shape());
        var resolver = MagicExecRegistry.target(shape);
        if (resolver == null) {
            clear();
            return;
        }
        var living = new LinkedHashSet<LivingEntity>();
        var positions = new LinkedHashSet<BlockPos>();
        BlockHitResult hit = null;
        boolean traced = false;
        for (var operation : plan.operations()) {
            if (!Float.isFinite(operation.radius()) || operation.radius() > MAX_RANGE
                    || MagicExecRegistry.effect(operation.effectId()) == null) continue;
            var input = plan.input();
            var context = new MagicContext(owner, owner.level(), eye, input.sourceId(), input.mainInkId(),
                    input.wordInks(), input.words(), 0, SpellPlanAdapter.snapshot(plan, operation));
            boolean changesBlock = MagicIds.Effect.BREAK_UNLOCK.equals(operation.effectId())
                    || MagicIds.Effect.BREAK_SHIELD.equals(operation.effectId());
            if ((place || changesBlock) && !traced) {
                hit = surface(owner, eye, range);
                traced = true;
            }
            Vec3 origin = eye;
            if (place) {
                if (hit == null) continue;
                origin = hit.getLocation();
                setMarker(Mark.PLACEMENT, hit);
            } else if (changesBlock && hit != null && positions.size() < MAX_BLOCKS
                    && BreakExecutors.canAffectBlock(context, operation.effectId(), hit.getBlockPos())) {
                positions.add(hit.getBlockPos());
            }
            // Even spells that may penetrate must not reveal hidden entities in the preview.
            boolean allowPvp = mc.getSingleplayerServer() != null && mc.getSingleplayerServer().isPvpAllowed();
            var query = MagicPipeline.targetQuery(context, origin, operation.effectId(), allowPvp);
            for (var entity : resolver.resolve(context, query)) {
                if (living.size() >= MAX_ENTITIES) break;
                if (entity instanceof LivingEntity target && target != owner && !MagicResolvers.hidden(target)
                        && owner.hasLineOfSight(target)) living.add(target);
            }
        }
        entities = List.copyOf(living);
        blocks = List.copyOf(positions);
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

    void paint(PoseStack pose, MultiBufferSource buffers, Vec3 camera, Matrix4f projection, float partial) {
        if (owner == null || marker == null && entities.isEmpty() && blocks.isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (mc.player != owner || !visible(mc) || owner.getMainHandItem() != wand && owner.getOffhandItem() != wand) return;
        var lines = buffers.getBuffer(RenderType.lines());
        for (var target : entities) {
            if (target.isAlive() && target.level() == owner.level() && !MagicResolvers.hidden(target) && owner.hasLineOfSight(target)) {
                var interpolated = target.getPosition(partial).subtract(target.position()).subtract(camera);
                LevelRenderer.renderLineBox(pose, lines, target.getBoundingBox().inflate(.025).move(interpolated),
                        1f, .44f, .44f, .69f);
            }
        }
        for (var pos : blocks) {
            if (!owner.level().isLoaded(pos)) continue;
            var state = owner.level().getBlockState(pos);
            var shape = state.getShape(owner.level(), pos);
            if (shape.isEmpty()) continue;
            LevelRenderer.renderLineBox(pose, lines, shape.bounds().move(pos).inflate(.006).move(camera.scale(-1)),
                    1f, .53f, .53f, .63f);
        }
        if (marker != null) {
            var pos = marker.hit().getBlockPos();
            if (owner.level().isLoaded(pos) && owner.level().getBlockState(pos) == marker.original()) {
                paintMarker(pose.last(), lines, camera, projection, marker);
            }
        }
    }

    private static void paintMarker(PoseStack.Pose pose, VertexConsumer lines, Vec3 camera, Matrix4f projection, SurfaceMarker marker) {
        var face = marker.hit().getDirection();
        var normal = Vec3.atLowerCornerOf(face.getNormal());
        var u = face.getAxis() == Direction.Axis.X ? new Vec3(0, 0, 1) : new Vec3(1, 0, 0);
        var v = normal.cross(u);
        var center = marker.hit().getLocation().subtract(camera).add(normal.scale(.012));
        if (marker.kind() == Mark.PLACEMENT) {
            Vec3 a = center.add(u.scale(.29)), b = center.add(v.scale(.29));
            Vec3 c = center.subtract(u.scale(.29)), d = center.subtract(v.scale(.29));
            line(pose, lines, a, b, .29f, .91f, .91f);
            line(pose, lines, b, c, .29f, .91f, .91f);
            line(pose, lines, c, d, .29f, .91f, .91f);
            line(pose, lines, d, a, .29f, .91f, .91f);
        } else {
            // Cap the near-wall mark using the current world projection. Keep the original distant size,
            // the hit face and the center gap; the geometry still obeys world depth.
            var view = pose.pose();
            double depth = -(view.m02() * center.x + view.m12() * center.y + view.m22() * center.z + view.m32());
            double focal = Math.abs(projection.m11());
            if (!(depth > 0) || !Double.isFinite(depth) || !(focal > 0) || !Double.isFinite(focal)) return;
            double outer = Math.min(PROJECTILE_ARM, PROJECTILE_HALF_NDC * depth / focal);
            double inner = outer * (.05 / PROJECTILE_ARM);
            for (int a = -1; a <= 1; a += 2) {
                for (int b = -1; b <= 1; b += 2) {
                    var arm = u.scale(a).add(v.scale(b));
                    line(pose, lines, center.add(arm.scale(inner)), center.add(arm.scale(outer)), 1f, .74f, .30f);
                }
            }
        }
    }

    private static void line(PoseStack.Pose pose, VertexConsumer lines, Vec3 a, Vec3 b, float r, float g, float blue) {
        Vec3 direction = b.subtract(a).normalize();
        lines.vertex(pose.pose(), (float) a.x, (float) a.y, (float) a.z).color(r, g, blue, .82f)
                .normal(pose.normal(), (float) direction.x, (float) direction.y, (float) direction.z).endVertex();
        lines.vertex(pose.pose(), (float) b.x, (float) b.y, (float) b.z).color(r, g, blue, .82f)
                .normal(pose.normal(), (float) direction.x, (float) direction.y, (float) direction.z).endVertex();
    }
}

