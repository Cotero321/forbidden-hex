package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.client.visual.SpellLightNodes;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVisualEventHandler;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter;
import com.example.akaishi.forbidden.magic.particle.MagicInkStyle;
import com.example.akaishi.forbidden.magic.projectile.SpellProjectile;
import com.example.akaishi.forbidden.magic.table.MagicIds;
import com.example.akaishi.forbidden.magic.visual.SpellCarrierForm;
import com.example.akaishi.forbidden.magic.visual.SpellVisual;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 法术弹体渲染器（设计记忆 §19.3 X2 / §7）。
 *
 * <p><b>为什么不再复用原版凋零头渲染器</b>：那是上一轮的临时占位。
 * 凋零头是一个<b>固定模型</b> —— 它无法表达"这一发是火墨的尖刺还是渊墨的涡旋"。
 * 现在弹体的外观同样走 {@link SpellVisualPainter} 的组装：
 * 形态由核心 E 决定、配色由源与墨决定、体积由威力决定。
 */
public class SpellProjectileRenderer extends EntityRenderer<SpellProjectile> {
    /** 环绕微光的颗数（绕弹体旋转的小光点） */
    private static final int ORBIT_MOTES = 3;
    public static final int WAND_LAUNCH_TICKS = 2;
    // At arm's length the billboard's accent can subtend most of the screen. These are camera distances, in blocks.
    private static final float CLOSE_END = 0.85f;
    private static final float FULL_DETAIL_DISTANCE = 3.25f;
    private static final float CLOSE_DECORATION_SCALE = 0.30f;
    private static final float CLOSE_DECORATION_ALPHA = 0.30f;

    /** 墨 id → 该墨的「核心」形态粒子贴图（按墨缓存，避免每帧 new ResourceLocation） */
    private final Map<String, ResourceLocation> orbTextures = new ConcurrentHashMap<>();

    public SpellProjectileRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    /**
     * 该墨的「核心」形态粒子贴图（= 尾迹粒子用的同一张）。
     *
     * <p><b>为什么用粒子图当彗头而不是另找一张 vfx</b>：头与尾同一套图才像"一个东西在飞"；
     * 混两种美术语言会读成"贴了两个互不相干的物件"。
     *
     * <p>贴图路径可直连：{@code entityTranslucentEmissive} 绑定的是<b>独立贴图</b>（按需加载），
     * 不需要进图集。
     */
    private ResourceLocation orbTexture(String inkId) {
        if (inkId == null || inkId.isEmpty()) {
            return SpellVfx.COMET; // 无墨：退回通用彗头
        }
        return orbTextures.computeIfAbsent(inkId, id -> new ResourceLocation(AkaishiMod.MOD_ID,
                "textures/particle/spell_mote_" + id + "_orb.png"));
    }

    /** 尾带的滚动速度（rad/s）：按墨的旋性换算 —— 零旋性也留一点底速，免得尾带像死物 */
    private static float rollSpeed(String inkId) {
        return 0.4f + MagicInkStyle.get(inkId).swirl() * 0.5f;
    }

    /** 环绕微光：绕弹体旋转的小光点（面朝相机）—— "这一发是活的" */
    private static void paintOrbitMotes(PoseStack poseStack, SpellVisual visual,
            com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph.PassContext<com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame> pass,
            Vec3 motion, org.joml.Quaternionf billboard, ResourceLocation head,
            float size, float bright, float time) {
        Vec3 dir = motion.normalize();
        Vec3 up = Math.abs(dir.y) > 0.9d ? new Vec3(1d, 0d, 0d) : new Vec3(0d, 1d, 0d);
        Vec3 side = dir.cross(up).normalize();
        Vec3 vert = side.cross(dir).normalize();
        float orbit = Math.max(0.10f, size * 0.60f);
        float moteSize = Math.max(0.06f, size * 0.28f);
        double spin = time * (3.0d + Math.abs(rollSpeed(visual.inkId())));
        for (int i = 0; i < ORBIT_MOTES; i++) {
            double angle = spin + i * (Math.PI * 2d / ORBIT_MOTES);
            double ox = Math.cos(angle) * orbit;
            double oy = Math.sin(angle) * orbit;
            poseStack.pushPose();
            poseStack.translate(side.x * ox + vert.x * oy, side.y * ox + vert.y * oy, side.z * ox + vert.z * oy);
            flatQuad(pass, poseStack, head, billboard, moteSize, bright * 0.80f, visual.inkRgb());
            poseStack.popPose();
        }
    }

    private static void flatQuad(
            com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph.PassContext<com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame> pass,
            PoseStack pose, ResourceLocation texture, org.joml.Quaternionf billboard,
            float size, float alpha, int rgb) {
        SpellVisualPainter.flatQuad(pass, pose, texture, billboard, size, alpha, rgb);
    }

    @Override
    public boolean shouldRender(SpellProjectile entity, Frustum frustum,
            double camX, double camY, double camZ) {
        if (ClientVisualBudget.detailScale(entity.distanceToSqr(camX, camY, camZ)) <= 0f) return false;
        SpellVisual visual = entity.visual();
        float bodySize = visual.baseSize() * visual.carrierSpec().sizeMul()
                * visual.body().sizeMul() * visual.modifier().sizeMul();
        float radius = Math.max(0.5f, Math.max(bodySize * 3f, visual.baseSize() * 2f));
        return frustum.isVisible(entity.getBoundingBox().inflate(radius));
    }

    @Override
    public void render(SpellProjectile entity, float entityYaw, float partialTick, PoseStack poseStack,
            MultiBufferSource buffers, int packedLight) {
        if (PostComposite.deferred() && ClientShaderCompatibility.shadowPass()) return;
        if (entity.wandVisualHand() != null && entity.tickCount < WAND_LAUNCH_TICKS) {
            // The launch already has a world pass. Never enqueue it from a shadow view as well.
            if (PostComposite.deferred() && ClientShaderCompatibility.shadowPass()) return;
            if (SpellVisualEventHandler.INSTANCE.deferWandBolt(entity)) return;
        }
        SpellVisualEventHandler.INSTANCE.queueProjectile(entity, partialTick);
    }

    public void paintAt(SpellProjectile entity, float partialTick, PoseStack poseStack,
            com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph.PassContext<com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame> pass,
            float releaseProgress, float visibility) {
        if (visibility <= 0.01f) return;
        SpellVisual visual = entity.visual();
        // 未武装（effectId 为空）说明这一发还没同步到视觉描述 —— 宁可不画，也不要画一团白球
        if (visual == null || visual.effectId().isEmpty()) {
            return;
        }
        Vec3 camera = Objects.requireNonNull(
                net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        double distanceSquared = entity.getPosition(partialTick).distanceToSqr(camera);
        float detail = ClientVisualBudget.detailScale(distanceSquared);
        if (detail <= 0f) return;
        detail = Math.min(detail, distanceSquared > 1024d ? 0.5f : distanceSquared > 256d ? 0.72f : 1f);
        float nearBlend = Mth.clamp(((float) Math.sqrt(distanceSquared) - CLOSE_END)
                / (FULL_DETAIL_DISTANCE - CLOSE_END), 0f, 1f);
        nearBlend = nearBlend * nearBlend * (3f - 2f * nearBlend);
        nearBlend = Math.min(nearBlend, releaseProgress);
        float decorationScale = Mth.lerp(nearBlend, CLOSE_DECORATION_SCALE, 1f);
        float decorationAlpha = Mth.lerp(nearBlend, CLOSE_DECORATION_ALPHA, 1f);
        float time = (entity.tickCount + partialTick) / 20f;
        Vec3 motion = entity.getDeltaMovement();
        org.joml.Quaternionf billboard = entityRenderDispatcher.cameraOrientation();
        poseStack.pushPose();
        poseStack.mulPose(billboard);
        if (motion.lengthSqr() > 1.0e-6d) {
            var direction = new org.joml.Vector3f((float) motion.x, (float) motion.y, (float) motion.z);
            new org.joml.Quaternionf(billboard).conjugate().transform(direction);
            if (direction.x * direction.x + direction.y * direction.y > 1.0e-6f) {
                poseStack.mulPose(Axis.ZP.rotation((float) Math.atan2(direction.y, direction.x) - (float) Math.PI / 2f));
            }
        }
        poseStack.scale(decorationScale, decorationScale, decorationScale);
        SpellVisualPainter.paint(pass, poseStack, visual, time, 0.88f * decorationAlpha * visibility, detail);
        poseStack.popPose();

        // 彗头和环绕微光按墨选形；历史轨迹由 ProjectileTrailEffects 绘制。
        float size = visual.baseSize();
        float bright = visual.brightness();
        String inkId = visual.inkId();
        ResourceLocation head = orbTexture(inkId);
        float haloSize = Math.max(0.26f, size * 1.10f) * decorationScale;
        float haloAlpha = Math.min(0.38f, bright * 0.30f) * decorationAlpha * visibility;
        float headSize = Math.max(0.15f, size * 0.58f) * Mth.lerp(nearBlend, 0.50f, 1f);
        float headAlpha = Math.min(0.72f, bright * 0.68f) * visibility;
        if (MagicIds.Ink.YAO.equals(inkId) && visual.carrier() == SpellCarrierForm.ORB) {
            SpellLightNodes.paint(pass, SpellLightNodes.Style.SOURCE_HALO, poseStack, Vec3.ZERO,
                    billboard, haloSize, 1f, haloAlpha, visual.sourceRgb());
            SpellLightNodes.paint(pass, SpellLightNodes.Style.NODE, poseStack, Vec3.ZERO,
                    billboard, headSize, 1f, headAlpha, visual.inkRgb());
        } else {
            flatQuad(pass, poseStack, SpellVfx.HALO, billboard, haloSize, haloAlpha, visual.sourceRgb());
            flatQuad(pass, poseStack, head, billboard, headSize, headAlpha, visual.inkRgb());
        }
        if (detail > 0.5f && nearBlend > 0.02f && motion.lengthSqr() > 1.0e-6d) {
            paintOrbitMotes(poseStack, visual, pass, motion, billboard, head, size * decorationScale,
                    bright * nearBlend * visibility, time);
        }

        if (detail > 0.72f && nearBlend > 0.02f) {
            poseStack.pushPose();
            poseStack.mulPose(billboard);
            SpellVisualPainter.paintWordRing(pass, poseStack, visual.slotWords(), visual.slotInks(),
                    visual.inkRgb(), Math.max(0.16f, size * 0.72f),
                    Math.max(0.065f, size * 0.13f), time * 9f, bright * 0.62f * nearBlend * visibility, 1f);
            poseStack.popPose();
        }
    }

    @Override
    public ResourceLocation getTextureLocation(SpellProjectile entity) {
        return EnergyGeometry.WHITE;
    }
}
