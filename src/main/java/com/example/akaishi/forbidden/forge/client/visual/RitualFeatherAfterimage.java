package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
import com.example.akaishi.forbidden.ritual.pact.RitualFeather;
import com.mojang.blaze3d.vertex.PoseStack;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.trail.VisualTrail;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Movement echoes sampled from marked entities and drawn by the existing ritual scene. */
final class RitualFeatherAfterimage {
    private static final int LIFETIME = 9;
    private static final int MAX_SUBJECTS = 32;
    private static final float RED = 157 / 255f;
    private static final float GREEN = 112 / 255f;
    private static final float BLUE = 219 / 255f;
    private static final Map<LivingEntity, VisualTrail> TRAILS = new LinkedHashMap<>();

    private RitualFeatherAfterimage() {}

    static boolean isEmpty() {
        return TRAILS.isEmpty();
    }

    static void clear() {
        TRAILS.clear();
    }

    static void tick(ClientLevel level) {
        long now = level.getGameTime();
        TRAILS.keySet().removeIf(entity -> entity.level() != level
                || level.getEntity(entity.getId()) != entity || !marked(entity)
                || ClientVisualBudget.detailScale(level, entity.position()) <= 0f);
        for (Entity seen : level.entitiesForRendering()) {
            if (!(seen instanceof LivingEntity entity) || !marked(entity)
                    || ClientVisualBudget.detailScale(level, entity.position()) <= 0f) continue;
            VisualTrail trail = TRAILS.get(entity);
            if (trail == null) {
                if (TRAILS.size() >= MAX_SUBJECTS) continue;
                trail = new VisualTrail();
                if (now > 0) trail.add(anchor(entity, 0f), now - 1, LIFETIME);
                TRAILS.put(entity, trail);
            }
            trail.add(anchor(entity, 1f), now, LIFETIME);
        }
    }

    static void render(ClientLevel level, PoseStack pose, Camera camera, float partialTick,
                       VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        // The displayed entity is between the last two tick samples.
        double now = level.getGameTime() - 1d + partialTick;
        Vec3 cameraPosition = camera.getPosition();
        for (var entry : TRAILS.entrySet()) {
            LivingEntity entity = entry.getKey();
            if (entity.level() != level || entity == camera.getEntity() && !camera.isDetached()
                    || !marked(entity)) continue;
            Vec3 current = anchor(entity, partialTick);
            float detail = ClientVisualBudget.detailScale(level, current);
            if (detail <= 0f) continue;
            List<VisualTrail.Sample> samples = entry.getValue().samples();
            int emitted = 0;
            long last = Long.MAX_VALUE;
            for (int i = samples.size() - 1; i >= 0 && emitted < (detail < 0.7f ? 1 : 3); i--) {
                VisualTrail.Sample sample = samples.get(i);
                double age = now - sample.tick();
                if (age < 1d || age >= LIFETIME || last - sample.tick() < 2L
                        || sample.position().distanceToSqr(current) < 0.0144d) continue;
                float fade = (float) (1d - age / LIFETIME);
                Vec3 local = sample.position().subtract(cameraPosition);
                pose.pushPose();
                try {
                    pose.translate(local.x, local.y, local.z);
                    pose.mulPose(camera.rotation());
                    pose.scale(1f, 1.65f, 1f);
                    float size = entity.getBbWidth() * (0.43f + fade * 0.18f);
                    if (pass != null) GeometryPass.tryEffect(pass, VisualMaterials.PULSE_FRONT,
                            SpellVfx.GLOW, Map.of(), false, out ->
                                    EnergyGeometry.texturedQuad(out, pose.last().pose(), size, fade * 0.82f,
                                            RED, GREEN, BLUE));
                } finally {
                    pose.popPose();
                }
                last = sample.tick();
                emitted++;
            }
        }
    }

    private static boolean marked(LivingEntity entity) {
        return entity.isAlive() && !entity.isInvisible()
                && entity.getActiveEffects().stream().anyMatch(RitualFeather::active);
    }

    private static Vec3 anchor(LivingEntity entity, float partialTick) {
        return entity.getPosition(partialTick).add(0d, entity.getBbHeight() * 0.55d, 0d);
    }
}
