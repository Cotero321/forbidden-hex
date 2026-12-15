package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkWorldAmounts;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer.Frame;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.ReworkDirectVisuals.*;

/** 投爆: the three rotating cuts on the shot contract, then break into a short, hollow shell. */
final class InkBlast {
    static final float SINGLE_RADIUS = .39f;
    private record Ray(Vec3 direction, float limit) {}
    private final float radius;
    private final boolean single;
    private Ray[][] bands;

    static boolean center(ReworkFxDirector.Style style, ReworkCastFx event) {
        return event.phase() == ReworkCastFx.Phase.HIT && event.targetId() == -1 && event.amountRatio() > 0
                && style.descriptor() != null && style.delivery().equals(WordKey.PROJECT.label())
                && style.descriptor().effects().get(event.effectIndex()).motif().primitive().equals("collapse_then_shell");
    }

    InkBlast(ReworkFxDirector.Style style, ReworkCastFx event) {
        var d = style.descriptor();
        single = d.singleTarget();
        // 你 still has a search radius on the server. It never splashes onto neighbours.
        radius = single ? SINGLE_RADIUS : ReworkWorldAmounts.hp(d.effects().get(event.effectIndex()).space().radius());
    }

    /** Clip once on first visibility, with gaps between arcs. Never draw a chord across a blocked ray. */
    private Ray[][] sample(Frame frame, ReworkCastFx event, float detail) {
        Vec3 center = event.b();
        Vec3 axis = event.a().subtract(center).normalize();
        if (axis.lengthSqr() < .5) axis = new Vec3(0, 0, 1);
        Vec3 side = axis.cross(Math.abs(axis.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        Vec3 up = side.cross(axis);
        int steps = detail < 1 ? 6 : 10;
        Ray[][] result = new Ray[detail <= .5f || single ? 3 : 6][steps + 1];
        for (int k = 0; k < result.length; k++) {
            boolean inner = k >= 3;
            for (int i = 0; i <= steps; i++) {
                double u = (double)i / steps;
                double angle = Math.toRadians(120 * k + 8 + (inner ? 64 : 0) + 97 * u);
                double lean = inner ? .28 + .78 * u : .24 * Math.sin((2 * u - 1) * Math.PI);
                Vec3 radial = side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
                Vec3 dir = radial.scale(Math.cos(lean)).add(axis.scale(Math.sin(lean)));
                Vec3 end = center.add(dir.scale(radius));
                if (!frame.level().hasChunkAt(BlockPos.containing(end))) continue;
                var hit = frame.level().clip(new ClipContext(center, end, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, frame.camera().getEntity()));
                float limit = hit.getType() == HitResult.Type.MISS ? radius : (float)hit.getLocation().distanceTo(center) - .012f;
                result[k][i] = new Ray(dir, limit);
            }
        }
        return result;
    }

    void paint(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, float age, float detail) {
        if (bands == null) bands = sample(frame, cue.event(), detail);
        int rgb = cue.style().ink();
        int bank = VisualMath.mixRgb(rgb, 0x160F2A, .48f);
        int rim = VisualMath.mixRgb(rgb, 0xFFF4CE, .78f);
        float opacity = cue.style().descriptor().inks().containsKey(WordKey.RESTRAIN.word().id()) ? .5f : 1;
        float gather = FxEnvelope.smooth(age / 1.45f);
        float open = Math.max(0, (age - 1.45f) / (cue.ticks() - 1.45f));
        float fade = opacity * (1 - FxEnvelope.smooth((open - .42f) / .58f));
        float travel = Math.min(1, open * 1.36f);
        float spread = 1 - (1 - travel) * (1 - travel);
        float reach = (.35f - .27f * gather) * (1 - spread) + radius * spread;
        var pose = frame.poseStack().last().pose();
        if (open < .48f) {
            float flare = (1 - FxEnvelope.smooth(open / .48f)) * opacity;
            var face = new Matrix4f(pose).rotate(frame.camera().rotation()).rotateZ(gather * 1.2f + open);
            float r = .08f + .17f * (1 - gather) + .45f * open;
            for (int i = 0; i < 3; i++)
                arc(buffers, face, r, r * .65f, .88f * flare, rgb, true, i * 120, 81);
            body(buffers, face, cue.style().inkId(), .14f + .21f * gather, flare, rim);
            dot(buffers, face, .07f + .1f * gather, flare, rim, false);
        }
        var surface = buffers.getBuffer(EnergyRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE));
        for (int k = 0; k < bands.length; k++) {
            boolean inner = k >= 3;
            if (inner && (open <= .05f || detail <= .5f)) continue;
            var rays = bands[k];
            float distance = reach * (inner ? .8f : 1);
            float strength = fade * (inner ? .66f : 1);
            float width = Math.min(distance * .38f, (.078f + .085f * spread) * (1 - .68f * open));
            PathRibbon.emit(surface, pose, rays.length - 1, 1, 0, u -> {
                var ray = rays[(int)Math.round(u * (rays.length - 1))];
                if (ray == null || distance > ray.limit()) return null;
                float taper = (float)Math.sin(u * Math.PI);
                float alpha = strength * (.24f + .76f * taper);
                return new PathRibbon.Section(
                        new PathRibbon.Edge(ray.direction().scale(distance - width * taper), bank, alpha),
                        new PathRibbon.Edge(ray.direction().scale(distance), inner ? rim : rgb, .84f * alpha));
            });
        }
        if (detail <= .5f || open <= 0 || single) return;
        // Twelve chips at most, sampled from the same rays as the three primary cuts.
        int count = detail < 1 ? 2 : 4;
        for (int k = 0; k < 3; k++) for (int i = 0; i < count; i++) {
            Ray ray = bands[k][(2 * i + 1) * (bands[k].length - 1) / (2 * count)];
            float at = reach * (.64f + .11f * i);
            if (ray == null || at >= ray.limit()) continue;
            var p = ray.direction().scale(at);
            var chip = new Matrix4f(pose).translate((float)p.x, (float)p.y, (float)p.z)
                    .rotate(frame.camera().rotation()).rotateZ(2.0944f * k + .46f * i + open * 1.7f);
            body(buffers, chip.scale(1.55f, .68f, 1), "rang", .1f * (1 - .6f * open), fade, i % 2 == 0 ? rgb : rim);
        }
    }
}
