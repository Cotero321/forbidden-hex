package com.example.akaishi.forbidden.forge.boss.agaitolos;

import com.example.akaishi.forbidden.visual.api.client.render.VisualRenderTypes;
import com.example.akaishi.forbidden.visual.api.client.render.SurfaceLayers;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosAnimations;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosLifecycle;
import com.example.akaishi.forbidden.cinematic.AgaitolosIntroStage;
import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.forge.client.cinematic.AgaitolosIntroLayers;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public class AgaitolosRenderer extends GeoEntityRenderer<AgaitolosEntity> {
    private static final float REGALIA_SCALE = 0.87f;
    // A slight tilt lets the shaft end and blade ornaments support the resting weapon together.
    private static final Quaternionf SCYTHE_REST_ROTATION = new Quaternionf()
            .rotateX((float) Math.toRadians(86)).rotateY((float) Math.toRadians(-8));
    private static final net.minecraft.resources.ResourceLocation REGALIA = new net.minecraft.resources.ResourceLocation("forbidden_hex", "geo/entity/agaitolos_regalia.geo.json");
    private static final net.minecraft.client.renderer.RenderType REGALIA_TYPE = net.minecraft.client.renderer.RenderType.entityCutoutNoCull(
            new net.minecraft.resources.ResourceLocation("forbidden_hex", "textures/entity/agaitolos_regalia.png"));
    private BakedGeoModel regalia;
    private float scytheRestHeight;
    private List<Vec3> crescent = List.of(), talon = List.of();

    // The regalia is rigid. Its blade locators are in model pixels, already mirrored on X by GeckoLib.
    private static List<Vec3> edge(BakedGeoModel model, String prefix, int first, int last) {
        var points = new ArrayList<Vec3>(last - first + 1);
        for (int i = first; i <= last; i++) {
            GeoBone point = model.getBone(prefix + (i < 10 ? "0" : "") + i).orElse(null);
            if (point == null) return List.of();
            points.add(new Vec3(point.getPivotX() / 16.0, point.getPivotY() / 16.0, point.getPivotZ() / 16.0));
        }
        return List.copyOf(points);
    }

    // In carry, the foot of the shaft angles forward from the skirt while its side-to-side angle stays near vertical.
    // The palm rests at shaft y -2.2, between collars 03 and 04. Strike frames retain the original mount.
    private static final Quaternionf CARRY_ROTATION = new Quaternionf(-0.4913882f, 0.2275931f, 0.1885374f, 0.8192635f).normalize();
    private static final float STRIKE_GRIP_Y = -3.8f, CARRY_GRIP_Y = 2.2f;

    static float gripOffsetY(float carry) {
        return STRIKE_GRIP_Y + (CARRY_GRIP_Y - STRIKE_GRIP_Y) * carry;
    }

    // Rotate about the palm first, then bring the chosen shaft section to it.
    static Matrix4f scytheMount(Matrix4f grip, float carry) {
        return new Matrix4f(grip).rotate(new Quaternionf().slerp(CARRY_ROTATION, carry)).scale(REGALIA_SCALE)
                .translate(0.205f / 16f, gripOffsetY(carry) / 16f, 0f);
    }

    @Override
    protected float getDeathMaxRotation(AgaitolosEntity boss) {
        return 0;
    }

    private record ReleasedScythe(long actionStart, Matrix4f held, Vec3 origin, Vec3 landing, float yaw) { }
    private final Map<AgaitolosEntity, ReleasedScythe> releasedScythes = new WeakHashMap<>();

    private Matrix4f fallingScythe(AgaitolosEntity boss, Vec3 origin, Matrix4f held, double age) {
        double release = AgaitolosAnimations.SCYTHE_RELEASE_TICK;
        ReleasedScythe released = releasedScythes.get(boss);
        if (released == null || released.actionStart() != boss.getVisualActionStart() || age <= release) {
            released = new ReleasedScythe(boss.getVisualActionStart(), new Matrix4f(held), origin,
                    AgaitolosLifecycle.scytheLanding(boss), boss.yBodyRot);
            releasedScythes.put(boss, released);
        }
        if (age <= release) return held;
        var from = released.held().getTranslation(new Vector3f());
        Vec3 offset = released.origin().subtract(origin);
        from.add((float) offset.x, (float) offset.y, (float) offset.z);
        float progress = (float) Math.min(1, (age - release) / (AgaitolosAnimations.SCYTHE_DROP_TICK - release));
        Vec3 landing = released.landing().subtract(origin);
        var rest = new Vector3f((float) landing.x, (float) landing.y + scytheRestHeight, (float) landing.z);
        var flat = new Quaternionf().rotateY((float) Math.toRadians(-released.yaw()) + 0.18f)
                .mul(SCYTHE_REST_ROTATION);
        var rotation = released.held().getUnnormalizedRotation(new Quaternionf()).slerp(flat, progress);
        from.lerp(rest, progress * progress);
        return new Matrix4f().translationRotateScale(from, rotation, new Vector3f(REGALIA_SCALE));
    }

    private static float lowestWeaponY(PoseStack pose, GeoBone bone) {
        pose.pushPose();
        software.bernie.geckolib.util.RenderUtils.prepMatrixForBone(pose, bone);
        float lowest = Float.POSITIVE_INFINITY;
        if (!bone.isHidden()) {
            for (var cube : bone.getCubes()) {
                pose.pushPose();
                software.bernie.geckolib.util.RenderUtils.translateToPivotPoint(pose, cube);
                software.bernie.geckolib.util.RenderUtils.rotateMatrixAroundCube(pose, cube);
                software.bernie.geckolib.util.RenderUtils.translateAwayFromPivotPoint(pose, cube);
                for (var quad : cube.quads()) {
                    if (quad == null) continue;
                    for (var vertex : quad.vertices()) {
                        lowest = Math.min(lowest, pose.last().pose()
                                .transformPosition(new Vector3f(vertex.position())).y);
                    }
                }
                pose.popPose();
            }
        }
        if (!bone.isHidingChildren()) {
            for (var child : bone.getChildBones()) lowest = Math.min(lowest, lowestWeaponY(pose, child));
        }
        pose.popPose();
        return lowest;
    }

    private static float carryLean(String action, double age) {
        return switch (action) {
            case "q_ground_idle", "q_ground_move", "q_hover_idle", "q_hover_move", "q_land", "q_lift" -> 1f;
            case "q_sweep" -> carryAtEnds(age, 11, 28, 40);
            case "q_chop" -> carryAtEnds(age, 5, 34, 50);
            case "q_thrust" -> carryAtEnds(age, 9, 23, 34);
            case "q_hook" -> carryAtEnds(age, 8, 25, 36);
            case "q_chain", "q_orb" -> carryAtEnds(age, 8, 30, 40);
            case "q_shift" -> carryAtEnds(age, 5, 25, 32);
            case "q_phase2" -> carryAtEnds(age, 6, 24, 30);
            case "q_phase3" -> carryAtEnds(age, 6, 25, 32);
            case "q_stagger" -> carryAtEnds(age, 4, 17, 24);
            case AgaitolosAnimations.DEATH -> 1f;
            default -> 0f;
        };
    }

    private static float carryAtEnds(double age, int settle, int recovery, int end) {
        double t = Math.max(0, Math.min(1, Math.max(1 - age / settle, (age - recovery) / (end - recovery))));
        return (float) (t * t * (3 - 2 * t));
    }

    private final Map<AgaitolosEntity, AgaitolosBladeTrail> trails = new WeakHashMap<>();
    private ClientLevel world;
    private final AgaitolosRoyalTelegraph royalTelegraph = new AgaitolosRoyalTelegraph();

    @Override
    public net.minecraft.client.renderer.RenderType getRenderType(AgaitolosEntity boss,
            net.minecraft.resources.ResourceLocation texture, MultiBufferSource buffers, float partialTick) {
        if (boss.isDeadOrDying()) return net.minecraft.client.renderer.RenderType.entityTranslucent(texture);
        return super.getRenderType(boss, texture, buffers, partialTick);
    }

    @Override
    public software.bernie.geckolib.core.object.Color getRenderColor(AgaitolosEntity boss, float partialTick, int light) {
        var color = super.getRenderColor(boss, partialTick, light);
        float departure = boss.isDeadOrDying() ? (float) Math.max(0, Math.min(1,
                (AgaitolosEntity.DEATH_TICKS - boss.getVisualActionAge(partialTick))
                        / (AgaitolosEntity.DEATH_TICKS - AgaitolosAnimations.SCYTHE_DROP_TICK))) : 1;
        return software.bernie.geckolib.core.object.Color.ofRGBA(color.getRedFloat(), color.getGreenFloat(),
                color.getBlueFloat(), color.getAlphaFloat() * departure);
    }

    @Override
    public int getPackedOverlay(AgaitolosEntity boss, float u, float partialTick) {
        return boss.isDeadOrDying() ? net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY
                : super.getPackedOverlay(boss, u, partialTick);
    }

    public AgaitolosRenderer(EntityRendererProvider.Context context) {
        super(context, new AgaitolosModel());
        addRenderLayer(new com.example.akaishi.forbidden.brewing.client.BrewingGeoTintLayer<>(this));
        shadowRadius = 0.65f;
    }

    @Override
    public boolean shouldRender(AgaitolosEntity boss, Frustum frustum, double x, double y, double z) {
        return AgaitolosModel.introFrame(boss, 0) != null || super.shouldRender(boss, frustum, x, y, z)
                || (boss.shouldRender(x, y, z) && (royalTelegraph.visible(boss, frustum)
                || (AgaitolosRenderer.bladeWindow(boss.getVisualAction(), boss.getVisualActionAge(0))
                    || boss.getVisualAction().startsWith("q_phase") || boss.isDeadOrDying())
                    && frustum.isVisible(boss.getBoundingBox().inflate(3))));
    }

    @Override
    protected void applyRotations(AgaitolosEntity boss, PoseStack pose, float age, float yaw, float partialTick) {
        var frame = AgaitolosModel.introFrame(boss, partialTick);
        if (frame == null) {
            super.applyRotations(boss, pose, age, yaw, partialTick);
            return;
        }
        float scale = (float) frame.start().stageScale();
        Vec3 offset = com.example.akaishi.forbidden.forge.client.cinematic.CinematicClient.actorOrigin(frame)
                .subtract(boss.getPosition(partialTick)).add(0, -.01 * scale, 0);
        pose.translate(offset.x, offset.y, offset.z);
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-frame.start().anchor().yaw()));
        pose.scale(scale, scale, scale);
    }

    @Override
    public void preRender(PoseStack pose, AgaitolosEntity boss, BakedGeoModel model,
                          MultiBufferSource buffers, VertexConsumer buffer, boolean reRender,
                          float partialTick, int light, int overlay, float r, float g, float b, float alpha) {
        model.getBone("RoyalGrip").ifPresent(bone -> bone.setTrackingMatrices(true));
        getGeoModel().getBone("LeftHandLocator").ifPresent(bone -> bone.setTrackingMatrices(true));
        getGeoModel().getBone("RightHandLocator").ifPresent(bone -> bone.setTrackingMatrices(true));
        getGeoModel().getBone("LeftFoot").ifPresent(bone -> bone.setTrackingMatrices(true));
        getGeoModel().getBone("RightFoot").ifPresent(bone -> bone.setTrackingMatrices(true));
        super.preRender(pose, boss, model, buffers, buffer, reRender, partialTick, light, overlay, r, g, b, alpha);
    }

    @Override
    public void renderFinal(PoseStack pose, AgaitolosEntity boss, BakedGeoModel model,
                            MultiBufferSource buffers, VertexConsumer buffer, float partialTick,
                            int light, int overlay, float r, float g, float b, float alpha) {
        super.renderFinal(pose, boss, model, buffers, buffer, partialTick, light, overlay, r, g, b, alpha);
        ClientLevel level = Minecraft.getInstance().level;
        if (world != level) {
            trails.clear();
            releasedScythes.clear();
            world = level;
        }
        if (level == null || boss.isInvisible()) {
            trails.remove(boss);
            releasedScythes.remove(boss);
            return;
        }
        var intro = AgaitolosModel.introFrame(boss, partialTick);
        if (intro != null && intro.clipTick() < AgaitolosIntroStage.CATCH_TICK) return;
        Vec3 origin = boss.getPosition(partialTick);
        String action = boss.getVisualAction();
        double age = boss.getVisualActionAge(partialTick);
        if (!boss.isDeadOrDying() && intro == null) {
            releasedScythes.remove(boss);
            SurfaceLayers.layers("royal_action", buffers, layers -> {
                royalTelegraph.paint(boss, pose, layers, origin, action, age);
                float detail = ClientVisualBudget.detailScale(level, origin);
                if (detail > 0f) {
                    double visualTime = action.startsWith("q_hover_") ? level.getGameTime() + partialTick : age;
                    AgaitolosRoyalVfx.gesture(pose, layers, action, visualTime, detail);
                    AgaitolosRoyalVfx.release(boss, origin, pose, layers, action, age, boss.royalTelegraphFacing(), detail);
                }
            });
        }
        BakedGeoModel weapon = software.bernie.geckolib.cache.GeckoLibCache.getBakedModels().get(REGALIA);
        GeoBone grip = model.getBone("RoyalGrip").orElse(null);
        if (weapon == null || grip == null) { trails.remove(boss); return; }
        if (regalia != weapon) {
            regalia = weapon;
            var restingPose = new PoseStack();
            restingPose.mulPose(SCYTHE_REST_ROTATION);
            restingPose.scale(REGALIA_SCALE, REGALIA_SCALE, REGALIA_SCALE);
            float lowest = Float.POSITIVE_INFINITY;
            for (GeoBone root : weapon.topLevelBones()) lowest = Math.min(lowest, lowestWeaponY(restingPose, root));
            scytheRestHeight = Float.isFinite(lowest) ? -lowest : 0f;
            crescent = edge(weapon, "Crescent_Plate_", 4, 11);
            talon = edge(weapon, "Talon_Plate_", 6, 13);
            trails.clear();
        }
        // GeckoLib 4.4.9 builds localSpaceMatrix via matrix addition, which can carry a non-unit W.
        // Start with the actual model-space socket and restore the model-to-entity transform instead.
        var socket = new Matrix4f(entityRenderTranslations).invert().mul(modelRenderTranslations)
                .mul(grip.getModelSpaceMatrix());
        var mount = intro == null ? scytheMount(socket, carryLean(action, age)) : introScytheMount(socket);
        if (AgaitolosAnimations.DEATH.equals(action)) mount = fallingScythe(boss, origin, mount, age);
        pose.pushPose();
        try {
            pose.last().pose().mul(mount);
            pose.last().normal().mul(new Matrix3f(mount).invert().transpose());
            var type = boss.isDeadOrDying() ? net.minecraft.client.renderer.RenderType.entityTranslucent(
                    new net.minecraft.resources.ResourceLocation("forbidden_hex", "textures/entity/agaitolos_regalia.png")) : REGALIA_TYPE;
            var tex = buffers.getBuffer(type);
            for (GeoBone root : weapon.topLevelBones()) renderRecursively(pose,boss,root,type,buffers,tex,true,partialTick,light,overlay,r,g,b,alpha);
        } finally { pose.popPose(); }
        // The solid model casts shadows. Only the visible view may advance the trail history.
        if (PostComposite.deferred() && ClientShaderCompatibility.shadowPass()) return;
        if (!boss.isDeadOrDying() && intro != null) {
            AgaitolosIntroLayers.captureHeldScythe(level, intro, boss.getId(), mount, origin);
        }
        if (boss.isDeadOrDying() || intro != null) { trails.remove(boss); return; }
        float detail = ClientVisualBudget.detailScale(origin.distanceToSqr(entityRenderDispatcher.camera.getPosition()));
        if (detail <= 0f) {
            trails.remove(boss);
            return;
        }
        double now = level.getGameTime() + partialTick;
        if (ForbiddenVisualConfig.PROJECTILE_TRAILS.get() && ForbiddenVisualConfig.MAX_TRAILS.get() > 0) {
            trails.entrySet().removeIf(entry -> !entry.getKey().isAlive() || entry.getKey().isInvisible()
                    || entry.getValue().expired(now));
            boolean active = bladeWindow(action, age);
            int limit = Math.min(16, ForbiddenVisualConfig.MAX_TRAILS.get());
            AgaitolosBladeTrail trail = active && trails.size() < limit
                    ? trails.computeIfAbsent(boss, ignored -> new AgaitolosBladeTrail()) : trails.get(boss);
            if (trail != null) {
                boolean hook = action.equals("q_hook");
                boolean bothEdges = (action.equals("q_sweep") || action.equals("q_chop"))
                        && !crescent.isEmpty() && !talon.isEmpty();
                var edge = new ArrayList<Vec3>(crescent.size() + talon.size());
                appendBladePoints(edge, hook ? talon : crescent, mount, origin);
                int split = bothEdges ? edge.size() : 0;
                if (bothEdges) appendBladePoints(edge, talon, mount, origin);
                trail.observe(action, boss.getVisualActionStart(), age, now, origin, edge, split, active);
                SurfaceLayers.layers("royal_trail", buffers, layers -> trail.paint(pose, layers, origin, now, detail));
            }
        } else {
            trails.clear();
        }
        if (action.startsWith("boss_")) {
            SurfaceLayers.layers("royal_cast", buffers, layers -> {
                paintCasting(pose, layers, boss, origin, partialTick, action, age, now, detail);
                paintActionReadability(pose, layers, boss, origin, partialTick, action, age, now, detail);
            });
        }
    }

    /** Mount for the intro's original scythe, shared by the mesh and its blade effects. */
    public static Matrix4f introScytheMount(Matrix4f grip) {
        return scytheMount(grip, 0);
    }

    /** Renders the existing regalia mesh inside the cinematic world pass. */
    public boolean renderFlyingScythe(AgaitolosEntity boss, PoseStack pose, MultiBufferSource buffers,
                                  Matrix4f mount, float partialTick) {
        BakedGeoModel weapon = software.bernie.geckolib.cache.GeckoLibCache.getBakedModels().get(REGALIA);
        if (weapon == null) return false;
        pose.pushPose();
        try {
            pose.last().pose().mul(mount);
            pose.last().normal().mul(new Matrix3f(mount).invert().transpose());
            var layer = VisualRenderTypes.compositedEntity(REGALIA_TYPE);
            var vertices = buffers.getBuffer(layer);
            for (GeoBone root : weapon.topLevelBones()) {
                renderRecursively(pose, boss, root, layer, buffers, vertices, true, partialTick,
                        net.minecraft.client.renderer.LightTexture.FULL_BRIGHT,
                        net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
            }
        } finally {
            pose.popPose();
        }
        return true;
    }

    /** 用低成本、低 detail 仍保留核心的局部信号强化快踢和瞬击。 */
    private void paintActionReadability(PoseStack pose, SurfaceLayers.Layers buffers, AgaitolosEntity boss,
                                        Vec3 origin, float partialTick, String action, double age,
                                        double now, float detail) {
        if (action.equals("boss_rapid_kick")) {
            GeoBone foot = getGeoModel().getBone("RightFoot").orElse(null);
            if (foot == null || !kickWindow(age)) return;
            Vec3 point = worldPoint(foot, Vec3.ZERO, boss, partialTick);
            float progress = (float) Math.max(0, Math.min(1, (age - 5) / 5.0));
            float fade = age > 12 ? (float) Math.max(0, 1 - (age - 12) / 4.0) : 1f;
            pose.pushPose();
            Vec3 local = point.subtract(origin);
            pose.translate(local.x, local.y + 0.08, local.z);
            AgaitolosEnergyVisuals.orb(pose, buffers, entityRenderDispatcher.cameraOrientation(),
                    0.16f + 0.16f * progress, (float) now / 14f, 0.78f * fade, detail);
            SpellVisualPainter.flatQuad(buffers, pose, SpellVfx.RING_PULSE,
                    entityRenderDispatcher.cameraOrientation(), 0.34f + 0.18f * progress,
                    0.58f * fade, AgaitolosEnergyVisuals.GOLD);
            pose.popPose();
            return;
        }
        if (action.equals("boss_blink_strike")) {
            if (!blinkReadabilityWindow(age)) return;
            float fade;
            if (age < 7) {
                fade = (float) Math.max(0, 1 - age / 7.0);
            } else if (age >= 14 && age <= 22) {
                fade = (float) Math.max(0, 1 - Math.abs(age - 17) / 5.0);
            } else {
                return;
            }
            pose.pushPose();
            pose.translate(0, 0.92f, 0);
            SpellVisualPainter.flatQuad(buffers, pose, SpellVfx.WISP,
                    entityRenderDispatcher.cameraOrientation(), 0.55f + 0.28f * fade,
                    0.42f * fade, AgaitolosEnergyVisuals.AURA);
            SpellVisualPainter.flatQuad(buffers, pose, SpellVfx.RING_PULSE,
                    entityRenderDispatcher.cameraOrientation(), 0.42f + 0.22f * fade,
                    0.56f * fade, AgaitolosEnergyVisuals.GOLD);
            pose.popPose();
        }
    }

    private void paintCasting(PoseStack pose, SurfaceLayers.Layers buffers, AgaitolosEntity boss, Vec3 origin,
                              float partialTick, String action, double age, double now, float detail) {
        float radius = 0f;
        float releaseGlow = 0f;
        boolean bothHands = false;
        switch (action) {
            case "boss_curse_reverse" -> {
                radius = 0.16f + 0.36f * (float) Math.min(1, age / 16.0);
                if (age > 216) radius *= (float) Math.max(0, (240 - age) / 24.0);
                bothHands = true;
            }
            case "boss_calamity" -> {
                radius = age < 10 ? 0.2f + (float) age * 0.04f
                        : 0.6f * (float) Math.max(0, 1 - (age - 10) / 7.0);
                bothHands = true;
            }
            case "boss_curse_break" -> {
                radius = age < 8 ? 0.18f + 0.05f * (float) age
                        : 0.58f * (float) Math.max(0, 1 - (age - 8) / 8.0);
                bothHands = true;
            }
            case "boss_summon_throw" -> {
                radius = age < 20 ? 0.13f + 0.25f * (float) Math.min(1, age / 16.0) : 0f;
                if (age >= 20 && age < 23) releaseGlow = (float) (1 - (age - 20) / 3);
            }
            case "boss_triple_throw" -> {
                double phase = age <= 6 ? age / 6 : age <= 12 ? (age - 6) / 6 : age <= 18 ? (age - 12) / 6 : 0;
                radius = phase > 0 ? 0.09f + (float) phase * 0.16f : 0;
            }
            case "boss_saturation_barrage" -> radius = 0.12f + 0.08f * (float) Math.sin(age * Math.PI / 20);
            default -> { }
        }
        GeoBone left = getGeoModel().getBone("LeftHandLocator").orElse(null);
        if (left == null) return;
        Vec3 point = worldPoint(left, Vec3.ZERO, boss, partialTick);
        if (bothHands) {
            GeoBone right = getGeoModel().getBone("RightHandLocator").orElse(null);
            if (right != null) point = point.add(worldPoint(right, Vec3.ZERO, boss, partialTick)).scale(0.5);
        }
        pose.pushPose();
        Vec3 local = point.subtract(origin);
        pose.translate(local.x, local.y + 0.08, local.z);
        if (action.equals("boss_block")) {
            SpellVisualPainter.flatQuad(buffers, pose, SpellVfx.RUNE, entityRenderDispatcher.cameraOrientation(),
                    0.38f, 0.28f, AgaitolosEnergyVisuals.GOLD);
        } else if (radius > 0.02f) {
            AgaitolosEnergyVisuals.orb(pose, buffers, entityRenderDispatcher.cameraOrientation(),
                    radius, (float) now / 20f, 0.85f, detail);
        }
        if (releaseGlow > 0f) {
            float alpha = releaseGlow * releaseGlow;
            SpellVisualPainter.flatQuad(buffers, pose, SpellVfx.RING_PULSE, entityRenderDispatcher.cameraOrientation(),
                    0.36f + 0.22f * (1 - releaseGlow), 0.42f * alpha, AgaitolosEnergyVisuals.GOLD);
            SpellVisualPainter.flatQuad(buffers, pose, SpellVfx.GLOW, entityRenderDispatcher.cameraOrientation(),
                    0.12f, 0.7f * alpha, AgaitolosEnergyVisuals.CORE);
        }
        pose.popPose();
    }

    private static void appendBladePoints(List<Vec3> edge, List<Vec3> points, Matrix4f mount, Vec3 origin) {
        // Same affine transform as the weapon mesh. Only the rendered camera origin is left out.
        var cursor = new Vector3f();
        for (Vec3 point : points) {
            mount.transformPosition((float) point.x, (float) point.y, (float) point.z, cursor);
            edge.add(origin.add(cursor.x, cursor.y, cursor.z));
        }
    }

    private static Vec3 worldPoint(GeoBone bone, Vec3 local, AgaitolosEntity boss, float partialTick) {
        Vector3f point = bone.getLocalSpaceMatrix().transformPosition((float) local.x, (float) local.y,
                (float) local.z, new Vector3f());
        return boss.getPosition(partialTick).add(point.x, point.y, point.z);
    }

    static boolean bladeWindow(String action, double age) {
        return switch (action) {
            case "q_sweep" -> age >= 14 && age <= 22;
            case "q_chop" -> age >= 17.5 && age <= 25;
            case "q_thrust" -> age >= 12 && age <= 17;
            case "q_hook" -> age >= 14 && age <= 20;
            case "boss_slash" -> age >= 9.39 && age <= 14.14;
            case "boss_dive_sweep" -> age >= 14 && age <= 22;
            case "boss_blink_strike" -> age >= 14 && age <= 21;
            case "boss_stomp_cleave" -> age >= 8 && age <= 14;
            case "boss_execution_cleave" -> age >= 10 && age <= 18;
            default -> false;
        };
    }

    static boolean kickWindow(double age) {
        return age >= 5 && age <= 16;
    }

    static boolean blinkReadabilityWindow(double age) {
        return age < 7 || age >= 14 && age <= 22;
    }
}
