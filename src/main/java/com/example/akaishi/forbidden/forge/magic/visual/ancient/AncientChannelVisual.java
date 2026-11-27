package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.ssakuracotero.umbralib.api.client.ClientVisualBudget;
import com.ssakuracotero.umbralib.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter;
import com.ssakuracotero.umbralib.api.client.geometry.VolumeGeometry;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.visual.SpellCarrierForm;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import com.ssakuracotero.umbralib.api.client.FxAnchor;
import com.ssakuracotero.umbralib.api.math.FxEnvelope;

final class AncientChannelVisual implements AncientFxDirector.Effect {
    private AncientSpellFx pulse;
    private Vec3 previousAxis;
    private long stop = Long.MAX_VALUE;
    private long emitted = Long.MIN_VALUE;
    private int ink;

    public boolean fadeOnStop() { return true; }

    public void onEvent(ClientLevel level, AncientSpellFx event) {
        if (event.phase() == AncientSpellFx.Phase.STOP || event.phase() == AncientSpellFx.Phase.END) {
            stop = Math.min(stop, event.worldTick());
        } else if (event.phase() == AncientSpellFx.Phase.PULSE && stop == Long.MAX_VALUE) {
            previousAxis = pulse == null ? null : pulse.b().subtract(pulse.a()).normalize();
            pulse = event;
            ink = MagicInkTable.get(event.spell().ink()).rgb();
        }
    }

    public boolean tick(ClientLevel level) {
        if (pulse == null) return false;
        long now = level.getGameTime();
        if (now >= expiry() + 6) return false;
        if (now >= expiry() || now < pulse.worldTick() || emitted == now) return true;
        emitted = now;
        boolean hit = (pulse.flags() & 1) != 0 && now - pulse.worldTick() <= 1;
        Vec3 point = pulse.b();
        float detail = ClientVisualBudget.detailScale(level, point);
        if (hit && now == pulse.worldTick()) {
            int count = detail <= .5f ? 0 : detail < 1 ? 2 : 4;
            AkaishiMagicParticles.trail(level, pulse.spell().source(), pulse.spell().ink(), SpellCarrierForm.BEAM,
                    ink, point.x, point.y, point.z, count, .12);
        }
        return true;
    }

    private long expiry() { return Math.min(stop, pulse.worldTick() + (int)pulse.p0() + 2); }

    public void render(ClientLevel level, RenderLevelStageEvent frame, MultiBufferSource.BufferSource buffers) {
        if (pulse == null) return;
        float partial = frame.getPartialTick();
        float age = level.getGameTime() - pulse.worldTick() + partial;
        float closing = Mth.clamp((level.getGameTime() - expiry() + partial) / 6f, 0, 1);
        Vec3 camera = frame.getCamera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, pulse.nearest(camera));
        if (age < 0 || closing >= 1 || detail <= 0) return;
        var pose = frame.getPoseStack();
        Vec3 source = level.getEntity(pulse.casterId()) instanceof LivingEntity caster
                ? FxAnchor.outlet(level, caster, pulse.hand(), pose, frame.getProjectionMatrix(), camera, partial) : pulse.a();
        Vec3 end = pulse.b();
        Vec3 delta = pulse.b().subtract(pulse.a());
        double length = delta.length();
        if (length < .002) return;
        Vec3 axis = delta.scale(1 / length);
        if (previousAxis != null) {
            double angle = Math.acos(Mth.clamp(previousAxis.dot(axis), -1d, 1d));
            double step = FxEnvelope.smooth(age / pulse.p0());
            if (angle > 1e-5 && angle < Math.PI - 1e-5) {
                Vec3 direction = previousAxis.scale(Math.sin((1 - step) * angle)).add(axis.scale(Math.sin(step * angle))).scale(1 / Math.sin(angle));
                end = pulse.a().add(direction.scale(length));
            }
        }
        delta = end.subtract(source).scale(1 - FxEnvelope.smooth((closing - .5f) * 2));
        if (delta.lengthSqr() < .000004) return;
        axis = delta.normalize();
        Vec3 side = axis.cross(Math.abs(axis.y) < .97 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        Vec3 up = axis.cross(side);
        Vec3 offset = source.subtract(camera);
        pose.translate(offset.x, offset.y, offset.z);
        float scale = 1 - FxEnvelope.smooth(closing);
        float brightness = 1 + .3f * (1 - FxEnvelope.smooth(age / 3));
        float width = .5f;
        tube(pose, buffers, delta, side, up, width * .8f * scale, width * scale, .6f, .65f * brightness * scale, ink, true);
        tube(pose, buffers, delta, side, up, width * .2f * scale, width * .2f * scale, .6f, .82f * scale, 0xFAF7E6, true);
        if (detail <= .5f || closing > 0 || (pulse.flags() & 1) == 0) return;
        pose.translate(delta.x, delta.y, delta.z);
        SpellVisualPainter.flatQuad(buffers, pose, SpellVfx.RING_PULSE, frame.getCamera().rotation(),
                .42f, .75f * FxEnvelope.pop(age, 1, 3), ink);
    }

    private static void tube(PoseStack pose, MultiBufferSource buffers, Vec3 end, Vec3 side, Vec3 up, float fromWidth,
                             float toWidth, float thickness, float alpha, int color, boolean glow) {
        VolumeGeometry.tube(buffers.getBuffer(EnergyRenderTypes.volume(glow)), pose, Vec3.ZERO, end, side, side, up, up,
                fromWidth, toWidth, thickness, alpha, alpha * .75f, color, AkaishiMagicParticles.photonRgb(color), glow, true, true);
    }
}
