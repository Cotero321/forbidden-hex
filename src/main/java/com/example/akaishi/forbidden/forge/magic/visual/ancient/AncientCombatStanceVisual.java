package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.VisualFxRenderer;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.ancient.AncientStanceBlade;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.magic.ancient.AncientSpellFx.Phase.*;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

final class AncientCombatStanceVisual implements AncientFxDirector.GraphEffect {
    private static final int STEEL = 0x9567cf, ICE = 0xe1b8ff;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private AncientSpellFx packet;
    private double birth, deadline;
    private double poseBirth;
    private AncientCombatPose.PoseFrame poseStart;

    void capturePoseStart(ClientLevel level, AncientSpellFx event) {
        if (event.phase() != CHARGE && event.phase() != RESIST && event.phase() != COMMIT) return;
        if (!(level.getEntity(event.casterId()) instanceof LivingEntity holder)) return;
        float partial = Minecraft.getInstance().getFrameTime();
        poseStart = AncientCombatPose.beginCue(holder, event.hand(), partial);
        poseBirth = level.getGameTime() + (double)partial;
    }
    @Override public void onEvent(ClientLevel level, AncientSpellFx event) {
        double start = poseStart != null ? poseBirth : Math.min(level.getGameTime(), event.worldTick());
        if (packet == null) birth = start;
        packet = event;
        deadline = start + Mth.clamp(event.flags() & 255, 1, 18);
    }

    @Override public boolean tick(ClientLevel level) {
        return packet != null && level.getGameTime() < deadline && holder(level) != null;
    }

    private LivingEntity holder(ClientLevel level) {
        return level.getEntity(packet.casterId()) instanceof LivingEntity living && living.isAlive() ? living : null;
    }

    private static boolean armed(LivingEntity holder) {
        return holder.getMainHandItem().getItem() instanceof AncientStanceBlade
                || holder.getOffhandItem().getItem() instanceof AncientStanceBlade;
    }

    boolean belongsTo(LivingEntity holder) {
        return packet != null && holder.getId() == packet.casterId();
    }

    AncientCombatPose.Cue poseCue(LivingEntity holder, double now) {
        if (poseStart == null || !belongsTo(holder) || now >= deadline) return null;
        return switch (packet.phase()) {
            case CHARGE, RESIST, COMMIT -> new AncientCombatPose.Cue(packet.phase(), packet.hand(), (float)Math.max(0, now - birth), poseStart);
            default -> null;
        };
    }

    boolean isSupersededGuard(AncientSpellFx contact) {
        return packet != null && packet.phase() == CHARGE && packet.casterId() == contact.casterId()
                && packet.worldTick() <= contact.worldTick();
    }

    @Override public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        pass.facets(out -> renderWorld(level, frame, out));
    }

    private void renderWorld(ClientLevel level, VisualPipelineFrame frame, EnergyGeometry.Sink out) {
        LivingEntity holder = holder(level);
        if (holder == null || !armed(holder)) return;
        float partial = frame.partialTick();
        float age = (float)(level.getGameTime() + (double)partial - birth);
        Vec3 feet = holder.getPosition(partial);
        float detail = ClientVisualBudget.detailScale(level, feet);
        if (detail <= 0 || age < 0 || level.getGameTime() + partial >= deadline) return;
        var pose = frame.poseStack();
        Vec3 camera = frame.camera().getPosition();
        if (packet.phase() == BEGIN || packet.phase() == UPDATE) {
            Vec3 p = feet.subtract(camera);
            pose.translate(p.x, p.y + .035, p.z);
            pose.mulPose(Axis.XP.rotationDegrees(90));
            Matrix4f matrix = pose.last().pose();
            boolean opening = packet.phase() == BEGIN;
            float grow = opening ? FxEnvelope.smooth(age / 7f) : 1;
            float radius = opening ? .34f + packet.p0() * .71f * grow : packet.p0();
            float alpha = opening ? FxEnvelope.env(age, 1.5f, 3, 13.5f) : .34f;
            int segments = detail > .5f ? 48 : 24;
            for (int i = 0; i < 4; i++) {
                float angle = 45 + i * 90f;
                band(out, matrix, radius, opening ? .09f : .045f, segments, angle - 24, 48, STEEL, alpha * .84f);
                band(out, matrix, radius + .016f, .027f, segments, angle - 6, 12, ICE, alpha);
                if (opening) band(out, matrix, radius * .79f, .037f, segments, angle - 34, 68, ICE, alpha * .48f);
            }
            AncientSplinters.stance(AncientInlay.local(out, matrix, detail), radius, age, alpha, opening);
        } else if (packet.phase() == COMMIT) {
            Vec3 origin = packet.b().subtract(camera);
            pose.translate(origin.x, origin.y, origin.z);
            Vec3 direction = packet.b().subtract(packet.a()).normalize();
            Vec3 side = horizontalSide(direction);
            Vec3 up = side.cross(direction).normalize();
            // Bring the crest of the contact streak to the outward swing, after the recoil pose releases.
            float impactAge = age - 3.45f;
            float flash = FxEnvelope.env(impactAge, 0, 1.2f, 7.5f);
            if (flash > 0) for (int sign : new int[]{-1, 1}) {
                Vec3 line = side.scale(sign * .67).add(up.scale(.86)).normalize();
                Vec3 cross = direction.cross(line).normalize();
                PathRibbon.emit(out, pose.last().pose(), detail > .5f ? 18 : 10, 1, 2, t -> {
                    double u = t * 2 - 1;
                    Vec3 p = line.scale(u * (.63 + impactAge * .064)).add(direction.scale(.06 + u * u * .23));
                    double width = (1 - u * u) * (.082 + impactAge * .005);
                    return new PathRibbon.Section(new PathRibbon.Edge(p.subtract(cross.scale(width)), 0xaa47ed, flash * .29f),
                            new PathRibbon.Edge(p.add(cross.scale(width)), 0xffe0ff, flash * (float)(1 - u * u)));
                });
            }
            if (flash > 0) AncientSplinters.commit(AncientInlay.local(out, pose.last().pose(), detail),
                    direction, impactAge, flash);
        }
    }

    void paintHeld(ClientLevel level, PoseStack pose, MultiBufferSource buffers, boolean firstPerson) {
        if (packet.phase() != HIT && packet.phase() != RESIST) return;
        float partial = Minecraft.getInstance().getFrameTime();
        float age = (float)(level.getGameTime() + (double)partial - birth);
        float opacity = FxEnvelope.env(age, 0, contactTime(), packet.phase() == RESIST ? 6 : 3) * (packet.phase() == RESIST ? 1 : .53f);
        if (opacity <= 0 || level.getGameTime() + partial >= deadline) return;
        boolean contact = packet.phase() == RESIST;
        var surface = buffers.getBuffer(EnergyGeometry.energyType());
        if (contact) guardImpact(surface, pose.last().pose(), age, opacity, firstPerson);
        float progress = FxEnvelope.smooth(age / 5f);
        for (int side : new int[]{-1, 1})
            bladeEdge(surface, pose.last().pose(), side, opacity, progress, contact, false);
        if (!ClientVisualShaders.available(ClientVisualShaders.ENERGY)) return;
        var current = buffers.getBuffer(VisualFxRenderer.material(VisualMaterials.FLOW_ACCENT, EnergyGeometry.WHITE));
        for (int side : new int[]{-1, 1})
            bladeEdge(current, pose.last().pose(), side, opacity, progress, contact, true);
    }

    private float contactTime() { return packet.phase() == RESIST ? .68f : .8f; }

    private static void bladeEdge(VertexConsumer out, Matrix4f matrix, int sign, float alpha,
                                  float progress, boolean contact, boolean highlight) {
        // The crystal blade extends along local Y in the centered baked item model.
        PathRibbon.emit(out, matrix, 14, 1, 4, t -> {
            double y = AncientSpellbladeGeometry.bladeY(8 + 16 * (-.08 + t * 1.45));
            double width = Math.sin(t * Math.PI) * (.013 + progress * .028);
            double z = sign * AncientSpellbladeGeometry.DEPTH_SCALE * (highlight ? .097 : .091);
            double ridge = .04 * Math.sin(t * Math.PI);
            double wave = Math.abs(t - .24) - progress * .77;
            float impulse = contact ? (float)(.21 + .79 * Math.max(0, 1 - Math.abs(wave) * 7.5)) : 1;
            float falloff = (float)Math.sin(t * Math.PI) * alpha * impulse;
            Vec3 near = new Vec3(ridge + sign * width * (highlight ? .36 : .09), y, z);
            Vec3 far = new Vec3(ridge + sign * width * (highlight ? .69 : 1), y, z);
            return new PathRibbon.Section(new PathRibbon.Edge(near, contact ? 0xffd1ff : 0xffedff, falloff * (highlight ? .62f : .82f)),
                    new PathRibbon.Edge(far, contact ? 0xac4aff : 0xaf72ff, falloff * (highlight ? .17f : .05f)));
        });
    }

    private static void guardImpact(VertexConsumer out, Matrix4f matrix, float age, float alpha, boolean firstPerson) {
        Vec3 contact = new Vec3(0, AncientSpellbladeGeometry.bladeY(14.24), 0);
        float shock = FxEnvelope.env(age, .10f, .82f, 3.55f) * alpha;
        if (shock <= 0) return;
        double travel = FxEnvelope.smooth(age / 3.7f);
        // Two broken purple crests depart the strong of the blade. The center clears before the outer shards fade.
        for (int face = -1; face <= 1; face += 2) {
            double depth = face * (.121 + .23 * travel);
            for (int sign = -1; sign <= 1; sign += 2) {
                int side = sign;
                PathRibbon.emit(out, matrix, 10, 1, 0, t -> {
                    double wave = Math.sin(t * Math.PI);
                    double y = (t * 2 - 1) * (.26 + .43 * travel);
                    double edge = side * (.16 + .37 * travel + wave * (.17 + .11 * travel));
                    Vec3 top = contact.add(edge, y, depth);
                    Vec3 inner = top.add(-side * wave * (.185 - .109 * travel), 0, -depth * .21);
                    float opacity = shock * (float)wave * (firstPerson ? .92f : 1);
                    return new PathRibbon.Section(new PathRibbon.Edge(inner, 0x8d32f4, opacity * .65f),
                            new PathRibbon.Edge(top, 0xf0c8ff, opacity));
                });
            }
            int sparks = firstPerson ? 3 : 4;
            for (int i = 0; i < sparks; i++) {
                double angle = .56 + i * 2.37;
                double reach = .42 + .63 * travel;
                Vec3 along = new Vec3(Math.cos(angle), Math.sin(angle), 0);
                Vec3 across = new Vec3(-along.y, along.x, 0);
                Vec3 shard = contact.add(along.scale(reach)).add(0, 0, depth * 1.31);
                PathRibbon.emit(out, matrix, 3, 1, 0, t -> {
                    Vec3 p = shard.add(along.scale((t - .5) * (.18 - .081 * travel)));
                    Vec3 width = across.scale(Math.sin(t * Math.PI) * .022);
                    float opacity = shock * (float)Math.sin(t * Math.PI);
                    return new PathRibbon.Section(new PathRibbon.Edge(p.subtract(width), 0x9d4bff, opacity * .44f),
                            new PathRibbon.Edge(p.add(width), 0xf1c7ff, opacity));
                });
            }
        }
    }

    private static Vec3 horizontalSide(Vec3 look) {
        Vec3 result = look.cross(UP);
        return result.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : result.normalize();
    }

    private static void point(VertexConsumer out, Matrix4f matrix, Vec3 p, int rgb, float alpha) {
        EnergyGeometry.vertex(out, matrix, (float)p.x, (float)p.y, (float)p.z, 0, 0,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    private static void band(EnergyGeometry.Sink out, Matrix4f matrix, float radius, float width, int segments,
                             float start, float span, int rgb, float alpha) {
        EnergyGeometry.ringBand(out, matrix, radius - width, radius, segments, start, span, alpha * .45f, alpha,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
    }
}
