package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkCastFx.Phase;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer.Frame;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.ReworkDirectVisuals.*;

/** Brief receipts for detached words. No status is inferred from flight, and no effect outlives its cue. */
final class InkContact {
    private InkContact() {}

    private static String motif(ReworkFxDirector.Style style, ReworkCastFx e) {
        if (style.descriptor() == null || e.amountRatio() <= 0
                || e.phase() != Phase.HIT && e.phase() != Phase.APPLIED) return "";
        var effect = style.descriptor().effects().get(e.effectIndex());
        if (style.delivery().equals(WordKey.SWEEP.label()) && effect.word().equals(WordKey.SIPHON.word().id()))
            return effect.motif().primitive();
        return style.delivery().equals(WordKey.PROJECT.label()) ? effect.motif().primitive() : "";
    }

    static int ticks(ReworkFxDirector.Style style, ReworkCastFx event) {
        var name = motif(style, event);
        if (InkBlast.center(style, event)) return style.descriptor().effects().get(event.effectIndex()).motif().ticks();
        return switch (name) {
            case "return_motes", "descending_chevrons", "inward_arrows", "outward_half_wave",
                    "armor_shards", "closing_cage", "sever_cross" ->
                    style.descriptor().effects().get(event.effectIndex()).motif().ticks();
            case "leg_helix" -> 10; // onset, never a client-side estimate of remaining control
            case "private_mark" -> 7;
            default -> event.phase() == Phase.HIT ? 4 : 12;
        };
    }

    static boolean followsTarget(ReworkFxDirector.Style style, ReworkCastFx event) {
        if (event.phase() != Phase.APPLIED || event.targetId() < 0) return false;
        return switch (motif(style, event)) {
            case "leg_helix", "descending_chevrons", "inward_arrows", "outward_half_wave",
                    "armor_shards", "closing_cage", "private_mark" -> true;
            default -> false;
        };
    }

    static boolean paint(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, float age, float detail) {
        var event = cue.event();
        if (event.phase() == Phase.RESISTED && (cue.style().delivery().equals(WordKey.PROJECT.label())
                || cue.style().delivery().equals(WordKey.SWEEP.label()))) {
            deflect(frame, buffers, age / cue.ticks());
            return true;
        }
        String name = motif(cue.style(), event);
        if (name.isEmpty()) return false;
        float p = age / cue.ticks();
        float ease = 1 - (1 - p) * (1 - p);
        float alpha = 1 - FxEnvelope.smooth((p - .45f) / .55f);
        if (cue.style().descriptor().inks().containsKey(WordKey.RESTRAIN.word().id())) alpha *= .5f;
        int rgb = cue.style().ink();
        int edge = VisualMath.mixRgb(rgb, 0xFFF2CF, .69f);
        var base = frame.poseStack().last().pose();
        if (name.equals("return_motes") && event.phase() == Phase.HIT) {
            siphon(frame, buffers, event, p, alpha, rgb, edge);
            return true;
        }
        if (event.phase() != Phase.APPLIED) return false;
        if (name.equals("sever_cross")) {
            // On contact, cross two solid-edged strokes and then split both away from the cut.
            // Using the contact plane keeps the X clear of the body without disabling depth.
            float gap = .22f * FxEnvelope.smooth((p - .38f) / .62f);
            var cut = new Matrix4f(base).rotate(frame.camera().rotation());
            for (int i = 0; i < 2; i++) {
                float length = .26f + .31f * FxEnvelope.smooth((p + .16f - .11f * i) * 3);
                var line = new Matrix4f(cut).rotateZ(i == 0 ? .84f : -.84f);
                for (int arm = 0; arm < 2; arm++) {
                    line.rotateZ((float)Math.PI);
                    blade(buffers, line, gap, length, .068f * (1 - .58f * p), alpha, rgb, edge);
                }
            }
            return true;
        }
        if (name.equals("private_mark")) {
            // A mark is a private reference, not a public outline or a persistent tracking aid.
            var player = Minecraft.getInstance().player;
            if (player != null && event.casterId() == player.getId()) {
                float lift = frame.level().getEntity(event.targetId()) instanceof LivingEntity marked
                        ? marked.getBbHeight() * .5f + .24f : 0;
                var face = new Matrix4f(base).translate(0, lift, 0).rotate(frame.camera().rotation()).rotateZ(.7854f);
                float r = .14f + .18f * (1 - ease);
                for (int i = 0; i < 4; i++) arc(buffers, face, r, r * .74f, alpha, rgb, true, i * 90 - 24, 48);
            }
            return true;
        }
        if (!followsTarget(cue.style(), event)) return false;
        if (!(frame.level().getEntity(event.targetId()) instanceof LivingEntity target)) return true;
        float half = Math.min(1.8f, target.getBbHeight() * .5f);
        float radius = Math.max(.27f, Math.min(1.45f, target.getBbWidth() * .72f + .055f));
        var face = new Matrix4f(base).rotate(frame.camera().rotation());
        switch (name) {
            case "leg_helix" -> bind(buffers, base, radius, half, ease, alpha, detail, rgb, edge);
            case "descending_chevrons" -> {
                for (int i = 0; i < 3; i++) {
                    var arrow = new Matrix4f(face).translate(0, half + .51f + i * .16f - ease * .54f, radius * .7f);
                    chevron(buffers, arrow, .23f - i * .038f, alpha, rgb, edge);
                }
            }
            case "inward_arrows" -> {
                for (int i = 0; i < 3; i++) {
                    var arrow = new Matrix4f(face).rotateZ(i * 2.0944f + .36f * ease)
                            .translate(0, radius + .32f - .48f * ease, radius * .7f);
                    chevron(buffers, arrow, .185f, alpha, rgb, edge);
                }
            }
            case "outward_half_wave" -> {
                var floor = new Matrix4f(base).translate(0, -half * .66f, 0).rotateX((float)-Math.PI / 2);
                float r = radius + .56f * ease;
                for (int i = 0; i < 2; i++) {
                    arc(buffers, floor, r, r - .115f, alpha, rgb, true, i * 180 + 12, 156);
                    arc(buffers, floor, r, r - .027f, alpha, edge, false, i * 180 + 12, 156);
                }
            }
            case "armor_shards" -> {
                for (int i = 0; i < 4; i++) {
                    float side = (i & 1) == 0 ? -1 : 1;
                    var chip = new Matrix4f(face).translate(side * (radius * .83f + ease * (.32f + .08f * i)),
                            (i < 2 ? .28f : -.06f) + .23f * ease - .61f * p * p, radius * .6f)
                            .rotateZ(side * (i + p * 3));
                    blade(buffers, chip, -.115f, .13f, .064f, alpha, rgb, edge);
                    if (detail > .5f) body(buffers, chip, "rang", .16f, alpha, rgb);
                }
            }
            case "closing_cage" -> {
                var pose = frame.poseStack();
                pose.pushPose();
                try {
                    pose.scale(1, Math.max(1, half / radius), 1);
                    var surface = buffers.getBuffer(EnergyRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE));
                    EnergyGeometry.cage(surface, pose, radius * (1.45f - .4f * ease), .048f,
                            detail > .5f ? 24 : 12, alpha, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
                } finally {
                    pose.popPose();
                }
            }
            default -> { return false; }
        }
        return true;
    }

    /** One dark bank and one light edge. Keep both visible against a dark mob or a snowfield. */
    private static void blade(BufferSource buffers, Matrix4f pose, float start, float end, float width,
                              float alpha, int ink, int edge) {
        var surface = buffers.getBuffer(EnergyRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE));
        int bank = VisualMath.mixRgb(ink, 0x191229, .56f);
        PathRibbon.emit(surface, pose, 4, 1, 0, u -> {
            double x = start + u * (end - start);
            double half = width * (1 - u) * (.6 + 2.7 * u);
            return new PathRibbon.Section(new PathRibbon.Edge(new Vec3(x, -half, 0), bank, alpha),
                    new PathRibbon.Edge(new Vec3(x, half, 0), edge, alpha));
        });
    }

    /** Only for a paid 击 HIT. A physical stop or pierce on its own cannot create these splinters. */
    static void strike(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, float age, float detail) {
        var event = cue.event();
        Vec3 axis = event.b().subtract(event.a()).normalize();
        if (axis.lengthSqr() < .5 || event.amountRatio() <= 0) return;
        var side = axis.cross(Math.abs(axis.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        var up = side.cross(axis);
        var view = frame.camera().getPosition().subtract(event.b());
        float size = Math.min(1, (float)view.length() * .8f);
        int rgb = cue.style().ink();
        int bank = VisualMath.mixRgb(rgb, 0x171030, .43f);
        int edge = VisualMath.mixRgb(rgb, 0xFFF3D2, .84f);
        var shape = cue.style().descriptor().effects().get(event.effectIndex()).motif();
        int count = detail < 1 ? 3 : shape.count();
        double spread = Math.tan(Math.toRadians(shape.width() * .5));
        float p = age / cue.ticks();
        float alpha = 1 - FxEnvelope.smooth((p - .28f) / .72f);
        if (cue.style().descriptor().inks().containsKey(WordKey.RESTRAIN.word().id())) alpha *= .5f;
        var pose = frame.poseStack().last().pose();
        var surface = buffers.getBuffer(EnergyRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE));
        for (int i = 0; i < count; i++) {
            double angle = (event.session().getLeastSignificantBits() & 255) * .025 + i * 2 * Math.PI / count;
            Vec3 radial = side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            Vec3 ray = radial.scale(spread).add(axis);
            var cross = ray.cross(view).normalize();
            double reach = shape.size() * (1.1 + 2 * p) * size * ((i & 1) == 0 ? 1 : .77);
            // Keep the root in the air just ahead of the surface. The tips disappear into solid geometry.
            var root = axis.scale(-.18 * size);
            var width = cross.scale(.053 * size * (1 - .62 * p));
            float opacity = alpha;
            PathRibbon.emit(surface, pose, 3, 1, 0, u -> {
                var at = root.add(ray.scale(reach * (p + (1 - p) * u)));
                var half = width.scale(1 - Math.abs(u - .52) * 1.9);
                return new PathRibbon.Section(new PathRibbon.Edge(at.subtract(half), bank, opacity),
                        new PathRibbon.Edge(at.add(half), edge, opacity));
            });
        }
    }

    private static void deflect(Frame frame, BufferSource buffers, float p) {
        float ease = 1 - (1 - p) * (1 - p);
        float alpha = 1 - FxEnvelope.smooth((p - .32f) / .68f);
        var face = new Matrix4f(frame.poseStack().last().pose()).rotate(frame.camera().rotation());
        // Two dull, broken edges skid apart. Never draw the applied seal or a hit flash here.
        for (int i = 0; i < 2; i++) {
            var half = new Matrix4f(face).rotateZ(.42f + i * (float)Math.PI)
                    .translate(.24f * ease, .085f * ease, 0).rotateZ(-.55f * ease);
            float r = .245f + .06f * ease;
            arc(buffers, half, r, r - .084f, alpha, 0x514F61, true, -59, 98);
            arc(buffers, half, r, r - .028f, alpha, 0xDFDEE4, true, -59, 98);
            arc(buffers, half, r + .055f, r + .018f, alpha, 0x827F8F, true, 49, 36);
        }
    }

    private static void bind(BufferSource buffers, Matrix4f base, float radius, float half, float ease,
                             float alpha, float detail, int rgb, int edge) {
        var surface = buffers.getBuffer(EnergyRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE));
        PathRibbon.emit(surface, base, detail > .5f ? 32 : 18, .52 + .48 * ease, 0, u -> {
            double a = u * 3.6 * Math.PI + ease * 1.45;
            double r = radius + .17 * (1 - ease);
            var at = new Vec3(Math.cos(a) * r, half * (.13 + .65 * u - 1), Math.sin(a) * r);
            double width = .036 * Math.min(1, half * 2);
            return new PathRibbon.Section(new PathRibbon.Edge(at.add(0, -width, 0), rgb, alpha),
                    new PathRibbon.Edge(at.add(0, width, 0), edge, .83f * alpha));
        });
    }

    private static void chevron(BufferSource buffers, Matrix4f pose, float size, float alpha, int rgb, int edge) {
        var view = new Vec3(0, 0, 1);
        for (int side = -1; side <= 1; side += 2) {
            Vec3 arm = new Vec3(side * size, size * .67, 0);
            ribbon(buffers, pose, arm, view, rgb, alpha, .046f, true, EnergyGeometry.WHITE);
            ribbon(buffers, pose, arm, view, edge, alpha, .014f, true, EnergyGeometry.WHITE);
        }
    }

    private static void siphon(Frame frame, BufferSource buffers, ReworkCastFx event,
                               float p, float alpha, int rgb, int edge) {
        var base = frame.poseStack().last().pose();
        var seal = new Matrix4f(base).rotate(frame.camera().rotation()).rotateZ(p * 2.5f);
        float radius = .27f * (1 - p);
        for (int i = 0; i < 2; i++)
            arc(buffers, seal, radius, radius * .66f, alpha, rgb, true, i * 180, 128);
        if (event.reason() != ReworkCastFx.SIPHON_RESTORED
                || !(frame.level().getEntity(event.casterId()) instanceof LivingEntity owner)) return;
        // Return only what was actually restored, and never draw a shortcut through a wall after a bounce.
        Vec3 path = event.a().subtract(event.b());
        if (path.lengthSqr() < .25) return;
        // A straight line to the eye collapses to one pixel. Bend towards the casting hand.
        Vec3 side = path.cross(Math.abs(path.normalize().y) < .98 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        boolean right = (owner.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT)
                == (event.hand() == net.minecraft.world.InteractionHand.MAIN_HAND);
        Vec3 bow = side.scale((right ? -.57 : .57) * Math.min(1, path.length() * .3)).add(0, -.24, 0);
        float t = p * .90f;
        Vec3 head = path.scale(t).add(bow.scale(4 * t * (1 - t)));
        Vec3 at = event.b().add(head);
        if (frame.level().clip(new ClipContext(event.b(), at, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, owner)).getType() != HitResult.Type.MISS
                || frame.level().clip(new ClipContext(at, event.a(), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, owner)).getType() != HitResult.Type.MISS) return;
        Vec3 view = frame.camera().getPosition().subtract(event.b()).subtract(head);
        float scale = Math.min(1, (float)view.length() * .68f);
        var mote = new Matrix4f(base).translate((float)head.x, (float)head.y, (float)head.z);
        float back = Math.max(0, t - .28f);
        Vec3 tail = path.scale(back).add(bow.scale(4 * back * (1 - back)));
        int life = VisualMath.mixRgb(rgb, 0x94FFE4, .74f);
        int bank = VisualMath.mixRgb(rgb, 0x18112E, .52f);
        ribbon(buffers, mote, tail.subtract(head), view, bank, alpha, .047f * scale, true, EnergyGeometry.WHITE);
        ribbon(buffers, mote, tail.subtract(head), view, life, alpha, .019f * scale, true, EnergyGeometry.WHITE);
        mote.rotate(frame.camera().rotation());
        body(buffers, mote, "man", .15f * scale, alpha, life);
        dot(buffers, mote, .077f * scale, alpha, edge, false);
        mote.rotateZ(-3.4f * p);
        arc(buffers, mote, .089f * scale, .05f * scale, alpha, bank, true, 32, 235);
        arc(buffers, mote, .076f * scale, .043f * scale, alpha, life, true, 45, 202);
    }
}
