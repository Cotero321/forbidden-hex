package com.example.akaishi.forbidden.action.client.pose;

import com.example.akaishi.forbidden.action.client.render.ActionAnchorSnapshot;
import com.example.akaishi.forbidden.action.client.render.ForgedWeaponWorldFx;
import com.example.akaishi.forbidden.action.core.ActionChannel;
import com.example.akaishi.forbidden.visual.api.timeline.FxCurve;
import com.example.akaishi.forbidden.weapon.ForgedWeaponItem;
import com.example.akaishi.forbidden.weapon.WeaponForgeAssembly;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * 锻造武器（直剑 / 长矛 / 战锤）原生动作姿态层，直接接入 {@link ActionPosePipeline} 并复用 {@link FxCurve}。
 *
 * <p>三类武器差异化节奏：
 * <ul>
 *   <li>{@code SWORD}：左右交替斜斩连段（6–10 tick）。</li>
 *   <li>{@code SPEAR}：收杆蓄力 → 直线前刺 → 回拉（7–11 tick），副手协同托杆。</li>
 *   <li>{@code WARHAMMER}：双手高举蓄力 → 重砸下劈 → 顿挫回弹（10–15 tick），与服务端重击反馈对齐。</li>
 * </ul>
 */
public final class ForgedWeaponPoseLayer implements PoseLayer {
    private record SwingState(InteractionHand hand, WeaponForgeAssembly recipe, long startTick,
                              float durationTicks, int comboIndex) {
        float progress(LivingEntity entity, float partialTick) {
            return (float) ((entity.level().getGameTime() - startTick + partialTick) / durationTicks);
        }
    }

    private static final FxCurve SWORD_SWEEP = FxCurve.of(
            new FxCurve.Key(0f, 0f, FxCurve.Ease.OUT),
            new FxCurve.Key(0.22f, -0.35f, FxCurve.Ease.IN),
            new FxCurve.Key(0.55f, 1.0f, FxCurve.Ease.OUT),
            new FxCurve.Key(1.0f, 0f, FxCurve.Ease.SMOOTH));

    private static final FxCurve SPEAR_THRUST = FxCurve.of(
            new FxCurve.Key(0f, 0f, FxCurve.Ease.SMOOTH),
            new FxCurve.Key(0.28f, -0.45f, FxCurve.Ease.IN),
            new FxCurve.Key(0.50f, 1.0f, FxCurve.Ease.STEP),
            new FxCurve.Key(0.62f, 0.92f, FxCurve.Ease.OUT),
            new FxCurve.Key(1.0f, 0f, FxCurve.Ease.SMOOTH));

    private static final FxCurve HAMMER_SLAM = FxCurve.of(
            new FxCurve.Key(0f, 0f, FxCurve.Ease.SMOOTH),
            new FxCurve.Key(0.34f, -0.85f, FxCurve.Ease.IN),
            new FxCurve.Key(0.58f, 1.0f, FxCurve.Ease.OUT),
            new FxCurve.Key(0.74f, 0.88f, FxCurve.Ease.SMOOTH),
            new FxCurve.Key(1.0f, 0f, FxCurve.Ease.SMOOTH));

    private final Map<LivingEntity, SwingState> swings = new WeakHashMap<>();

    @Override
    public int priority() {
        return PRIORITY_WEAPON;
    }

    @Override
    public ActionChannel channel() {
        return ActionChannel.MAIN_HAND;
    }

    @Override
    public boolean isActive(LivingEntity entity, InteractionHand hand, ItemStack stack, float partialTick) {
        SwingState state = activeSwing(entity, partialTick);
        return state != null && state.hand() == hand;
    }

    @Override
    public void onSwingStart(PoseContext.SwingStart swing) {
        if (!(swing.stack().getItem() instanceof ForgedWeaponItem weapon)) {
            return;
        }
        WeaponForgeAssembly recipe = weapon.recipe();
        SwingState prev = swings.get(swing.entity());
        int nextCombo = (prev != null && prev.recipe() == recipe
                && swing.entity().level().getGameTime() - prev.startTick() <= 24L)
                ? (prev.comboIndex() + 1) % 2 : 0;
        float duration = switch (recipe) {
            case SWORD -> Mth.clamp(swing.durationTicks() * 1.25f, 7f, 10f);
            case SPEAR -> Mth.clamp(swing.durationTicks() * 1.35f, 8f, 11f);
            case WARHAMMER -> Mth.clamp(swing.durationTicks() * 1.8f, 11f, 15f);
        };
        swings.put(swing.entity(), new SwingState(swing.hand(), recipe, swing.entity().level().getGameTime(),
                duration, nextCombo));
    }

    @Override
    public boolean replacesVanillaSwing(LivingEntity entity, InteractionHand hand, ItemStack stack) {
        return stack.getItem() instanceof ForgedWeaponItem;
    }

    @Override
    public void poseModel(PoseContext.ModelPose pose) {
        SwingState state = activeSwing(pose.entity(), pose.partialTick());
        if (state == null) {
            return;
        }
        float p = Mth.clamp(state.progress(pose.entity(), pose.partialTick()), 0f, 1f);
        HumanoidArm mainArm = state.hand() == InteractionHand.MAIN_HAND
                ? pose.entity().getMainArm() : pose.entity().getMainArm().getOpposite();
        float sign = PoseMath.side(mainArm);
        HumanoidModel<?> model = pose.model();
        ModelPart primary = mainArm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        ModelPart support = mainArm == HumanoidArm.RIGHT ? model.leftArm : model.rightArm;

        switch (state.recipe()) {
            case SWORD -> {
                float arc = SWORD_SWEEP.value(p);
                float dir = state.comboIndex() == 0 ? 1f : -1f;
                float weight = envelope(p);
                PoseMath.blendDegrees(primary, -75f + 55f * arc, sign * dir * (-42f + 92f * arc),
                        sign * dir * (-20f + 35f * arc), weight);
                model.body.yRot = Mth.lerp(weight, model.body.yRot, sign * dir * 0.28f * arc);
            }
            case SPEAR -> {
                float thrust = SPEAR_THRUST.value(p);
                float weight = envelope(p);
                PoseMath.blendDegrees(primary, -82f - 10f * thrust, sign * (-8f + 16f * thrust),
                        sign * 8f, weight);
                PoseMath.blendDegrees(support, -62f - 12f * thrust, sign * 26f, -sign * 14f, weight * 0.85f);
                model.body.yRot = Mth.lerp(weight, model.body.yRot, -sign * 0.22f * thrust);
            }
            case WARHAMMER -> {
                float slam = HAMMER_SLAM.value(p);
                float weight = envelope(p);
                float pitch = slam < 0f ? (-95f + 65f * slam) : (-95f + 120f * slam);
                PoseMath.blendDegrees(primary, pitch, sign * -14f, sign * 10f, weight);
                PoseMath.blendDegrees(support, pitch + 8f, sign * 28f, -sign * 12f, weight * 0.9f);
                model.body.xRot = Mth.lerp(weight, model.body.xRot, 0.22f * Math.max(0f, slam));
            }
        }
        Minecraft mc = Minecraft.getInstance();
        if (pose.entity() != mc.player || !mc.options.getCameraType().isFirstPerson()) {
            captureWorldAnchor(pose.entity(), state, p, pose.partialTick());
        }
    }

    @Override
    public boolean renderFirstPerson(PoseContext.FirstPerson view) {
        SwingState state = activeSwing(view.player(), view.partialTick());
        if (state == null || state.hand() != view.hand()
                || !(view.stack().getItem() instanceof ForgedWeaponItem)) {
            return false;
        }
        float p = Mth.clamp(state.progress(view.player(), view.partialTick()), 0f, 1f);
        captureWorldAnchor(view.player(), state, p, view.partialTick());

        float weight = envelope(p);
        HumanoidArm arm = view.hand() == InteractionHand.MAIN_HAND
                ? view.player().getMainArm() : view.player().getMainArm().getOpposite();
        boolean right = arm == HumanoidArm.RIGHT;
        float sign = PoseMath.side(arm);
        PoseStack pose = view.pose();

        // 从原版第一人称静态基准位平滑插值进出，确保 p=0 与 p=1 衔接原版无跳变
        float x = sign * 0.56f;
        float y = -0.52f - view.equipProgress() * 0.6f;
        float z = -0.72f;

        switch (state.recipe()) {
            case SWORD -> {
                float arc = SWORD_SWEEP.value(p);
                float dir = state.comboIndex() == 0 ? 1f : -1f;
                float sweepX = arc < 0f ? (0.14f * -arc) : (-0.54f * arc);
                float sweepY = arc < 0f ? (0.16f * -arc) : (-0.14f * arc);
                float sweepZ = -0.18f * Math.max(0f, arc);
                pose.translate(x + sign * dir * sweepX * weight, y + sweepY * weight, z + sweepZ * weight);
                pose.mulPose(Axis.YP.rotationDegrees(sign * dir * (-24f + 78f * arc) * weight));
                pose.mulPose(Axis.ZP.rotationDegrees(sign * dir * (-32f + 68f * arc) * weight));
                pose.mulPose(Axis.XP.rotationDegrees((-18f - 46f * Math.max(0f, arc)) * weight));
            }
            case SPEAR -> {
                float thrust = SPEAR_THRUST.value(p);
                float pullOrPushZ = thrust < 0f ? (-0.24f * thrust) : (-0.46f * thrust);
                float centerShift = -0.16f * Math.max(0f, thrust);
                float liftY = thrust < 0f ? (-0.06f * -thrust) : (0.05f * thrust);
                pose.translate(x + sign * centerShift * weight, y + liftY * weight, z + pullOrPushZ * weight);
                pose.mulPose(Axis.XP.rotationDegrees((-54f - 14f * Math.max(0f, thrust)) * weight));
                pose.mulPose(Axis.YP.rotationDegrees(sign * 8f * weight));
                pose.mulPose(Axis.ZP.rotationDegrees(-sign * 6f * weight));
            }
            case WARHAMMER -> {
                float slam = HAMMER_SLAM.value(p);
                float heaveY = slam < 0f ? (0.38f * -slam) : (-0.36f * slam);
                float reachZ = slam < 0f ? (0.10f * -slam) : (-0.24f * slam);
                float centerShift = -0.22f;
                float pitchDeg = slam < 0f ? (30f * -slam) : (-76f * slam);
                pose.translate(x + sign * centerShift * weight, y + heaveY * weight, z + reachZ * weight);
                pose.mulPose(Axis.YP.rotationDegrees(sign * 10f * weight));
                pose.mulPose(Axis.XP.rotationDegrees(pitchDeg * weight));
                pose.mulPose(Axis.ZP.rotationDegrees(-sign * 8f * weight));
            }
        }

        Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(
                view.player(),
                view.stack(),
                right ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND,
                !right,
                pose,
                view.buffers(),
                view.packedLight());
        return true;
    }

    private static void captureWorldAnchor(LivingEntity entity, SwingState state, float progress, float partialTick) {
        if (progress < 0.18f || progress > 0.84f) {
            return;
        }
        float intensity = Mth.sin(Mth.clamp((progress - 0.18f) / 0.66f, 0f, 1f) * Mth.PI);
        if (intensity <= 0.02f) {
            return;
        }
        Vec3 root = entity.getPosition(partialTick).add(0.0, entity.getBbHeight() * 0.72, 0.0);
        Vec3 look = entity.getViewVector(partialTick);
        double reach = switch (state.recipe()) {
            case SWORD -> 1.95;
            case SPEAR -> 2.75;
            case WARHAMMER -> 2.15;
        };
        String anchorId = switch (state.recipe()) {
            case SWORD -> ForgedWeaponWorldFx.ANCHOR_SWORD;
            case SPEAR -> ForgedWeaponWorldFx.ANCHOR_SPEAR;
            case WARHAMMER -> ForgedWeaponWorldFx.ANCHOR_WARHAMMER;
        };
        HumanoidArm arm = state.hand() == InteractionHand.MAIN_HAND
                ? entity.getMainArm() : entity.getMainArm().getOpposite();
        int signedVariant = (arm == HumanoidArm.RIGHT ? 1 : -1) * (state.comboIndex() == 0 ? 1 : -1);
        ActionAnchorSnapshot.capture(entity.getUUID(), anchorId, new Matrix4f(),
                root, root.add(look.scale(reach)), entity.level().getGameTime(), partialTick,
                intensity, progress, signedVariant);
    }

    @Override
    public void reset() {
        swings.clear();
    }

    private SwingState activeSwing(LivingEntity entity, float partialTick) {
        SwingState state = swings.get(entity);
        if (state == null) {
            return null;
        }
        ItemStack held = entity.getItemInHand(state.hand());
        if (!(held.getItem() instanceof ForgedWeaponItem weapon) || weapon.recipe() != state.recipe()) {
            swings.remove(entity);
            return null;
        }
        float progress = state.progress(entity, partialTick);
        if (progress < 0f || progress >= 1f) {
            swings.remove(entity);
            return null;
        }
        return state;
    }

    private static float envelope(float progress) {
        float in = Mth.clamp(progress / 0.14f, 0f, 1f);
        float out = Mth.clamp((1f - progress) / 0.22f, 0f, 1f);
        float t = Math.min(in, out);
        return t * t * (3f - 2f * t);
    }
}
