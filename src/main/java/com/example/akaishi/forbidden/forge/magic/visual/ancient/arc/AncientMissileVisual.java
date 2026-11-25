package com.example.akaishi.forbidden.forge.magic.visual.ancient.arc;

import com.example.akaishi.forbidden.forge.client.visual.ClientVisualBudget;
import com.example.akaishi.forbidden.forge.magic.visual.SpellGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.SpellImpactVfx;
import com.example.akaishi.forbidden.forge.magic.visual.SpellRenderTypes;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVolumeGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.VisualTrail;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFxDirector;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.FxAnchor;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.FxEnvelope;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.table.MagicIds;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.magic.visual.SpellCarrierForm;
import com.example.akaishi.forbidden.magic.visual.SpellVisual;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Quaternionf;

import java.util.List;

public final class AncientMissileVisual implements AncientFxDirector.Effect {
    public record Bolt(float radius, float width, int trailTicks, float impactRadius) {}

    private static final Bolt BOLT = new Bolt(.12f, .07f, 8, .5f);
    private static final int INK = 0xC64BC6, RIM = 0xDA8ADA, CORE = 0xFAF7E6;
    private static final Vec3 UP = new Vec3(0, 1, 0), RIGHT = new Vec3(1, 0, 0);
    private static final SpellVisual IMPACT = SpellVisual.assemble(null, MagicIds.Delivery.PROJECTILE,
            AncientSpell.HOMING_MISSILES.ink(), MagicSource.DARK.id(), 1, BOLT.impactRadius(), 1, List.of());

    private final VisualTrail trail = new VisualTrail();
    private AncientSpellFx event;
    private long born, received, lastTick = Long.MIN_VALUE, lastSample = Long.MIN_VALUE;
    private Vec3 start, end, outlet, direction = UP, normal = UP;

    @Override public void onEvent(ClientLevel level, AncientSpellFx next) {
        if (event != null && (terminal() || next.worldTick() < event.worldTick())) return;
        if (event == null) born = next.worldTick() - (long) next.p0();
        received = level.getGameTime();
        event = next;
        start = next.a();
        end = next.phase() == AncientSpellFx.Phase.UPDATE ? next.b() : start;
        Vec3 axis = next.b().subtract(start);
        if (axis.lengthSqr() > 1e-8) {
            if (contact()) normal = axis.normalize();
            else direction = axis.normalize();
        }
    }

    private boolean contact() {
        return event.phase() == AncientSpellFx.Phase.HIT || event.phase() == AncientSpellFx.Phase.RESIST;
    }

    private boolean terminal() {
        return contact() || missed() || event.phase() == AncientSpellFx.Phase.STOP;
    }

    private boolean missed() {
        return event.phase() == AncientSpellFx.Phase.FAIL || event.phase() == AncientSpellFx.Phase.END;
    }

    private int lifeAfterEvent() {
        return switch (event.phase()) {
            case HIT -> Math.round(20 * SpellImpactVfx.LINGER_SECONDS);
            case STOP -> 0;
            case RESIST, FAIL, END -> BOLT.trailTicks();
            default -> 4 + BOLT.trailTicks();
        };
    }

    @Override public boolean tick(ClientLevel level) {
        long now = level.getGameTime();
        if (event == null || now - event.worldTick() >= lifeAfterEvent()) return false;
        if (lastTick == now) return true;
        lastTick = now;
        trail.prune(now, BOLT.trailTicks());
        if (terminal() || now - event.worldTick() > 1 || lastSample == event.worldTick()) return true;
        lastSample = event.worldTick();
        trail.add(end, event.worldTick(), BOLT.trailTicks());
        float detail = ClientVisualBudget.detailScale(level, end);
        if (detail > .5f && (detail > .72f || ((now ^ event.instance()) & 1) == 0) && now - born >= 3) {
            AkaishiMagicParticles.trail(level, MagicSource.DARK, AncientSpell.HOMING_MISSILES.ink(),
                    SpellCarrierForm.ORB, INK, end.x, end.y, end.z, 1, 0);
        }
        return true;
    }

    private Vec3 bridged(Vec3 point, float age) {
        return outlet != null && age < 3 ? FxAnchor.bridge(outlet, point, age) : point;
    }

    @Override public void render(ClientLevel level, RenderLevelStageEvent frame, MultiBufferSource.BufferSource buffers) {
        if (event == null) return;
        long now = level.getGameTime();
        float partial = frame.getPartialTick();
        float elapsed = (now - event.worldTick()) + partial, age = (now - born) + partial;
        if (elapsed < 0 || elapsed >= lifeAfterEvent()) return;
        float detail = ClientVisualBudget.detailScale(level, end);
        if (detail <= 0) return;
        var pose = frame.getPoseStack();
        Vec3 camera = frame.getCamera().getPosition();
        if (age < 3 && outlet == null && (event.flags() & 1) == 0 && level.getEntity(event.casterId()) instanceof LivingEntity caster)
            outlet = FxAnchor.outlet(level, caster, event.hand(), pose, frame.getProjectionMatrix(), camera, partial);
        float progress = elapsed >= 2 ? 1 : Mth.clamp((now - received) + partial, 0, 1);
        Vec3 head = contact() ? FxAnchor.hit(end, normal) : bridged(start.lerp(end, progress), age);
        paintTrail(pose, buffers, camera, now, partial, head, detail);
        Vec3 local = head.subtract(camera);
        pose.translate(local.x, local.y, local.z);
        if (contact()) {
            paintContact(pose, buffers, elapsed, detail);
            return;
        }
        float decay = missed() ? elapsed : Math.max(0, elapsed - 4);
        float size = 1 - FxEnvelope.smooth(decay / 4);
        if (size <= 0) return;
        pose.mulPose(rotation(UP, direction));
        float radius = size * BOLT.radius();
        for (int pass = 0; pass < 2; pass++) {
            boolean glow = pass == 1;
            SpellVolumeGeometry.crystal(buffers.getBuffer(SpellRenderTypes.volume(glow)), pose, radius, 1.8f * radius,
                    .85f, INK, RIM, glow);
        }
    }

    private void paintContact(PoseStack pose, MultiBufferSource.BufferSource buffers, float elapsed, float detail) {
        Quaternionf facing = rotation(new Vec3(0, 0, 1), normal);
        if (event.phase() == AncientSpellFx.Phase.HIT) {
            SpellImpactVfx.paint(pose, buffers, IMPACT, elapsed / 20f, facing, detail);
            SpellVisualPainter.flatQuad(buffers, pose, SpellVfx.RING_PULSE, facing,
                    BOLT.impactRadius() * FxEnvelope.smooth(elapsed / 6), .7f * FxEnvelope.pop(elapsed, 1, 7), INK);
        } else {
            pose.mulPose(facing);
            float alpha = .5f * (1 - FxEnvelope.smooth(elapsed / 8));
            for (int arc = 0; arc < 3; arc++) SpellGeometry.ringBand(buffers.getBuffer(SpellGeometry.energyType()),
                    pose.last().pose(), .30f, .36f, 32, 120 * arc, 70, alpha, alpha, .62f, .62f, .62f);
        }
    }

    private void paintTrail(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, long now,
                            float partial, Vec3 head, float detail) {
        Vec3 previous = null;
        float previousAlpha = 0;
        for (VisualTrail.Sample sample : trail.samples()) {
            if (!terminal() && sample.tick() >= event.worldTick()) continue;
            float sampleAge = (now - sample.tick()) + partial;
            float alpha = trailAlpha(sampleAge);
            Vec3 point = bridged(sample.position(), sample.tick() - born);
            Vec3 tangent = previous == null ? direction : point.subtract(previous).normalize();
            double phase = (sample.tick() - born) * 1.7 + (event.instance() & 1023);
            point = point.add(side(tangent).scale(.06 * Math.sin(phase)));
            if (previous != null) strip(pose, buffers, camera, previous, point, previousAlpha, alpha, detail);
            previous = point;
            previousAlpha = alpha;
        }
        if (previous != null) strip(pose, buffers, camera, previous, head, previousAlpha,
                terminal() ? trailAlpha((now - event.worldTick()) + partial) : 1, detail);
    }

    private static float trailAlpha(float age) {
        return (float) Math.pow(Mth.clamp(1 - age / BOLT.trailTicks(), 0, 1), 1.5);
    }

    private static Vec3 side(Vec3 tangent) {
        return tangent.cross(Math.abs(tangent.y) < .96 ? UP : RIGHT).normalize();
    }

    private static Quaternionf rotation(Vec3 from, Vec3 to) {
        return new Quaternionf().rotationTo((float) from.x, (float) from.y, (float) from.z,
                (float) to.x, (float) to.y, (float) to.z);
    }

    private static void strip(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera, Vec3 from,
                              Vec3 to, float alphaFrom, float alphaTo, float detail) {
        Vec3 delta = to.subtract(from);
        if (delta.lengthSqr() < 1e-8 || delta.lengthSqr() > 64) return;
        Vec3 across = delta.cross(camera.subtract(from)).normalize();
        if (across.lengthSqr() < 1e-8) across = side(delta.normalize());
        Vec3 localFrom = from.subtract(camera), localTo = to.subtract(camera);
        ribbon(pose, buffers, localFrom, localTo, across, 2.4f, 0x1A1A1A, .25f, alphaFrom, alphaTo);
        ribbon(pose, buffers, localFrom, localTo, across, 1, INK, .70f, alphaFrom, alphaTo);
        if (detail > .5f) ribbon(pose, buffers, localFrom, localTo, across, .18f, CORE, .70f, alphaFrom, alphaTo);
    }

    private static void ribbon(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 from, Vec3 to,
                               Vec3 across, float width, int rgb, float opacity, float alphaFrom, float alphaTo) {
        var consumer = buffers.getBuffer(SpellRenderTypes.volume(false));
        Vec3 offset = across.scale(.5f * BOLT.width() * width);
        float red = ((rgb >> 16) & 255) / 255f, green = ((rgb >> 8) & 255) / 255f, blue = (rgb & 255) / 255f;
        for (int corner = 0; corner < 4; corner++) {
            boolean first = corner < 2;
            Vec3 point = first ? from : to;
            point = corner == 0 || corner == 3 ? point.subtract(offset) : point.add(offset);
            SpellGeometry.vertex(consumer, pose.last().pose(), (float) point.x, (float) point.y, (float) point.z,
                    first ? 0 : 1, corner == 1 || corner == 2 ? 1 : 0, red, green, blue, (first ? alphaFrom : alphaTo) * opacity);
        }
    }
}
