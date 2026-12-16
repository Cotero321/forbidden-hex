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
        return effect.motif().primitive();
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
            case "guard_link", "cleansing_ring", "outlet_satellites", "counter_arc",
                    "safe_blink_path", "visible_scan", "conceal_ripple" -> 14;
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

    static boolean paint(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, float age, float detail,
                         Vec3 returnTip) {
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
        if (name.equals("contact_cone") && event.phase() == Phase.HIT) {
            strike(frame, buffers, cue, age, detail);
            return true;
        }
        if (name.equals("return_motes") && event.phase() == Phase.HIT) {
            siphon(frame, buffers, event, p, alpha, rgb, edge, returnTip);
            return true;
        }
        if (event.phase() != Phase.APPLIED) return false;
        if (name.equals("peel_down")) {
            InkStates.erosion(frame, buffers, cue, age, detail, false);
            return true;
        }
        if (name.equals("sever_cross")) {
            // On contact, cross two solid-edged strokes and then split both away from the cut.
            // Using the contact plane keeps the X clear of the body without disabling depth.
            float gap = .22f * FxEnvelope.smooth((p - .38f) / .62f);
            var cut = contactFace(frame, event);
            for (int i = 0; i < 2; i++) {
                float length = .26f + .31f * FxEnvelope.smooth((p + .16f - .11f * i) * 3);
                var line = new Matrix4f(cut).rotateZ(i == 0 ? .84f : -.84f);
                for (int arm = 0; arm < 2; arm++) {
                    line.rotateZ((float)Math.PI);
                    blade(buffers, line, gap, length, .068f * (1 - .58f * p), alpha, rgb, edge);
                    var out = InkBrush.paper(buffers);
                    InkBrush.curve(out, line, 7, edge, 0xFFF8D4, alpha, .013,
                            gap,0, length*.48,.076, length*.91,.023, length*1.26,-.081);
                    if (detail > .5f)
                        InkBrush.gem(out, line, length + gap*.48f, .095f*p,
                                .062f*(1-p),.014f, rgb,edge,alpha);
                }
            }
            InkBrush.light(buffers, cut, .53f, alpha*(1-p), rgb);
            return true;
        }
        if (name.equals("private_mark")) {
            // A mark is a private reference, not a public outline or a persistent tracking aid.
            var player = Minecraft.getInstance().player;
            if (player != null && event.casterId() == player.getId()) {
                var subject = event.targetId() < 0 ? null : frame.level().getEntity(event.targetId());
                boolean rim = cue.style().sustained() && (event.targetId() < 0
                        || subject != null && !subject.isInvisible() && !subject.isCrouching());
                // Leave room for the opening crescents, then lower the whole seal as they close.
                float r = .14f + (rim ? .06f : .18f) * (1 - ease);
                float clearance = rim ? .31f + .15f * (1 - ease) : .24f;
                float lift = 0;
                if (subject instanceof LivingEntity marked) {
                    float height = marked.getBbHeight();
                    // Broad heads and horns can rise above the collision box. Keep the paired
                    // border clear of them without floating it farther above a narrow figure.
                    if (rim) clearance += .18f * FxEnvelope.smooth((marked.getBbWidth() / Math.max(.1f, height) - .36f) / .28f);
                    lift = height * .5f + clearance;
                }
                var face = new Matrix4f(base).translate(0, lift, 0).rotate(frame.camera().rotation()).rotateZ(.7854f);
                if (rim) InkNib.sustain(buffers, face, cue.style(), r * 1.63f, p, alpha, detail);
                InkForces.mark(InkBrush.paper(buffers), face, r, alpha, rgb);
                if (detail > .5f) InkBrush.light(buffers, face, r*1.65f, alpha*.55f, rgb);
            }
            return true;
        }
        if (!followsTarget(cue.style(), event)) return false;
        if (!(frame.level().getEntity(event.targetId()) instanceof LivingEntity target)) return true;
        float half = Math.min(1.8f, target.getBbHeight() * .5f);
        float radius = Math.max(.27f, Math.min(1.45f, target.getBbWidth() * .72f + .055f));
        var face = new Matrix4f(base).rotate(frame.camera().rotation());
        // Only a successful, visible state onset can echo the outlet borders on the recipient.
        if (switch (name) {
            case "closing_cage" -> true;
            case "leg_helix", "armor_shards", "descending_chevrons" ->
                    cue.style().delivery().equals(WordKey.ATTACH.label());
            default -> false;
        } && !target.isInvisible() && !target.isCrouching()) {
            float drop = name.equals("leg_helix") ? .16f : .54f;
            var hem = new Matrix4f(base).translate(0, -half * drop, 0).rotateX(-1.31f);
            InkNib.sustain(buffers, hem, cue.style(), radius * 1.26f, p, alpha, detail);
        }
        switch (name) {
            case "leg_helix" -> bind(buffers, base, radius, half, p, alpha, detail, rgb);
            case "descending_chevrons", "inward_arrows" ->
                    InkForces.arrows(buffers, face, radius, half, p, alpha, detail, rgb, name.equals("descending_chevrons"));
            case "outward_half_wave" -> InkForces.push(buffers, base, radius, half, p, alpha, detail, rgb);
            case "armor_shards" -> InkForces.chip(buffers, face, radius, p, alpha, detail, rgb);
            case "closing_cage" -> InkForces.seal(buffers, base, radius, half, p, alpha, detail, rgb);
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

    /** A direct receipt can be inside the body. Lift only its flat mark onto the near skin. */
    private static Matrix4f contactFace(Frame frame, ReworkCastFx event) {
        return contactFace(frame, event, event.b());
    }

    static Matrix4f contactFace(Frame frame, ReworkCastFx event, Vec3 at) {
        var face = new Matrix4f(frame.poseStack().last().pose());
        if (frame.level().getEntity(event.targetId()) instanceof LivingEntity target
                && !target.isInvisible() && !target.isCrouching() && !target.isRemoved()) {
            // Held arms can extend slightly beyond a humanoid's collision box.
            var bounds = target.getBoundingBox().inflate(Math.min(.23f, target.getBbWidth() * .34f));
            var eye = frame.camera().getPosition();
            if (bounds.contains(at) && !bounds.contains(eye)) {
                var near = bounds.clip(eye, at).orElse(at);
                var delta = near.subtract(at);
                if (delta.lengthSqr() > 1e-6 && delta.lengthSqr() <= 2.25
                        && frame.level().clip(new ClipContext(at, near, ClipContext.Block.COLLIDER,
                                ClipContext.Fluid.NONE, target)).getType() == HitResult.Type.MISS)
                    face.translate((float)delta.x, (float)delta.y, (float)delta.z)
                            .scale((float)(eye.distanceTo(near) / eye.distanceTo(at)));
            }
        }
        return face.rotate(frame.camera().rotation());
    }

    /** Only for a paid 击 HIT. A physical stop or pierce on its own cannot create these splinters. */
    private static void strike(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, float age, float detail) {
        var event = cue.event();
        var d = cue.style().descriptor();
        var shape = d.effects().get(event.effectIndex()).motif();
        boolean rain = InkFlight.rain(d);
        float weight = rain ? .64f * InkFlight.rainWeight(d, event.reason()) : 1;
        Vec3 view = frame.camera().getPosition().subtract(event.b());
        float size = weight * Math.min(1, (float)view.length() * .8f);
        if (size <= .01f) return;
        Vec3 axis = event.b().subtract(event.a()).normalize();
        // A point-blank receipt has no usable tangent. Draw only the contact flare.
        boolean directed = axis.lengthSqr() > .5;
        if (!directed) axis = view.normalize().scale(-1);
        Vec3 side = InkBrush.across(axis, view);
        Vec3 up = side.cross(axis);
        var paint = InkBrush.Paint.from(cue.style().ink());
        int count = detail < 1 || rain ? 3 : shape.count();
        double spread = Math.tan(Math.toRadians(shape.width() * .5));
        float p = age / cue.ticks();
        float burst = 1 - (1 - p) * (1 - p);
        float opacity = d.inks().containsKey(WordKey.RESTRAIN.word().id()) ? .5f : 1;
        float alpha = opacity * (1 - FxEnvelope.smooth((p - .38f) / .62f));
        var base = frame.poseStack().last().pose();
        var out = InkBrush.paper(buffers);
        float spin = (event.session().getLeastSignificantBits() & 255) * .025f;
        for (int i = 0; directed && i < count; i++) {
            double angle = spin + i * 2 * Math.PI / count;
            Vec3 radial = side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            Vec3 ray = radial.scale(.48 + spread).add(axis.scale(.75)).normalize();
            Vec3 cross = InkBrush.across(ray, view);
            float reach = (float)shape.size() * (1.4f + 3.15f * burst) * size * ((i & 1) == 0 ? 1 : .72f);
            Vec3 root = axis.scale(-.14 * size).add(ray.scale(reach * p));
            var line = new Matrix4f(base).translate((float)root.x, (float)root.y, (float)root.z);
            var shard = InkBrush.plane(line, ray, cross);
            InkBrush.leaf(out, shard, reach * (1 - p), size * .089f * (1 - p), alpha, paint);
            if (detail > .5f && !rain)
                InkBrush.gem(out, shard, reach * (1.16f-p), .03f, size*.088f, size*.014f,
                        paint.body(), paint.light(), alpha);
        }
        var plane = contactFace(frame, event).rotateZ(.32f + spin);
        float flash = opacity * (1 - FxEnvelope.smooth(p * 1.7f));
        float r = size * (.14f + .44f * burst);
        // Split the flat contact into an opening cut and two dry, curved wake lines.
        for (int i = 0; i < 2; i++) {
            plane.rotateZ((float)Math.PI);
            var hook = new Matrix4f(plane).rotateZ(.38f*burst).scale(r);
            InkBrush.curve(out, hook, 10, paint.bank(), paint.silk(), alpha, .119 * (1-p),
                    -.3, -.66, .41, -.9, .72, -.47, 1.28, .32);
            InkBrush.curve(out, hook, 8, paint.silk(), paint.light(), alpha, .039 * (1-p),
                    -.14, -.74, .7, -.91, .91, -.07, 1.52, .41);
        }
        InkBrush.glint(out, plane, 0, 0, size * (.42f + .39f * burst), flash, paint);
        if (detail > .5f) {
            InkBrush.light(buffers, plane, size * .72f, flash * .91f, paint.body());
            InkBrush.light(buffers, plane, size * .31f, flash, paint.light());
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

    /** The mouth opens at waist level, crosses at the ankles and unthreads. It is not a cage. */
    private static void bind(BufferSource buffers, Matrix4f base, float radius, float half, float p,
                             float alpha, float detail, int rgb) {
        var paint = InkBrush.Paint.from(rgb);
        var out = InkBrush.paper(buffers);
        float spread = FxEnvelope.smooth(p * 5);
        float fall = FxEnvelope.smooth((p - .07f) / .40f);
        float loose = FxEnvelope.smooth((p - .51f) / .47f);
        float clasp = fall * (1 - FxEnvelope.smooth((p - .53f) / .23f));
        float scale = Math.min(1.32f, Math.min(radius * 2, half * 1.6f));
        float r = radius * (1.17f + .16f * spread - .37f * fall + .35f * loose);
        float y = half * (-.04f - .63f * fall - .16f * loose);
        boolean fine = detail > .5f;
        // Two incomplete, counter-wound strokes. Their open ends pass at two different heights.
        for (int wing = 0; wing < 2; wing++) {
            float sign = wing == 0 ? 1 : -1;
            var pose = new Matrix4f(base).translate(0, y, 0).rotateY(wing * (float)Math.PI);
            float slip = FxEnvelope.smooth((p - .47f - wing*.087f) / .4f);
            for (int row = 0; row < (fine ? 3 : 1); row++) {
                int band = row;
                float lift = band == 2 ? loose*.56f : slip;
                float fade = band == 2 ? (1 - FxEnvelope.smooth((p - .77f) / .23f)) * Math.min(1, alpha*2.5f) : alpha;
                PathRibbon.emit(out, pose, fine ? 24 : 13, 1, 1, u -> {
                    double t = lift * .89 + (1 - lift * .89) * u;
                    double theta = -.66 + t * (1.84 + spread * 1.69 + .67 * fall)
                            - sign * (1 - fall) * .72 + .95 * lift;
                    double flex = Math.sin(3.8 * t - .34);
                    double height = (t - .5) * (.27 + .33 * (1 - fall)) + .077 * Math.sin(t * 8) - .11 * lift;
                    double distance = r * (.94 + .17 * flex + .18 * Math.pow(t, 5));
                    double x = Math.cos(theta), z = Math.sin(theta);
                    Vec3 normal = new Vec3(.38 * x, 1, .38 * z);
                    Vec3 at = new Vec3(x * distance, height * half, z * distance);
                    double w = scale * .061 * Math.sin(Math.PI * u) * (1 - lift);
                    if (band == 0) return InkBrush.stroke(at, normal.scale(w), paint.bank(),
                            fine ? paint.body() : paint.silk(), alpha);
                    if (band == 1) return InkBrush.stroke(at.add(normal.scale(w*.44)), normal.scale(w*.28),
                            paint.silk(), paint.light(), alpha);
                    return InkBrush.stroke(at.add(normal.scale(-w * (1.8 + .98 * lift) - .02*scale)),
                            normal.scale(w * (.15 + .29 * lift)), paint.body(), paint.silk(), .92f * fade);
                });
            }
            float mouth = 1 - FxEnvelope.smooth((p - .05f) / .24f);
            if (mouth > 0) {
                var start = new Matrix4f(pose).translate(r, 0, 0).rotateZ(.8f*spread + .25f).scale(scale);
                InkBrush.curve(out, start, 9, paint.bank(), paint.silk(), mouth * alpha, .056,
                        -.33, -.22, .31, -.08, .29, .19, -.18, .37);
                InkBrush.glint(out, start, 0, 0, .23f * mouth, alpha, paint);
            }
            var knot = new Matrix4f(pose).translate(0, 0, r * 1.16f).rotateZ(.76f + slip*.47f).scale(scale);
            if (clasp > 0) {
                if (fine) for (int i = 0; i < 2; i++) {
                    var hook = new Matrix4f(knot).rotateZ(i * 3.14159f);
                    InkBrush.curve(out, hook, 10, paint.bank(), paint.silk(), alpha * clasp, .027,
                            -.28, -.106, -.14, .296, .163, .18, .237, -.07);
                    InkBrush.curve(out, hook, 7, paint.body(), paint.light(), alpha * clasp, .012,
                            -.18, .124, -.02, .26, .259, .096, .153, -.143);
                }
                InkBrush.gem(out, knot, 0, 0, .15f, .076f, paint.bank(), paint.body(), alpha * clasp);
                InkBrush.glint(out, knot, 0, 0, .121f, alpha * clasp, paint);
            }
            if (fine) {
                for (int i = 0; i < 5; i++) {
                    float t = p + i * .13f;
                    float angle = i * 1.257f + fall * .85f + t;
                    var flake = new Matrix4f(pose).rotateY(angle).translate(0,
                            half * (.04f + .19f * (float)Math.sin(i * 4.3 + p * 5.2) + loose * .23f),
                            r * (1.17f + .22f * t)).rotateZ(.74f + t);
                    float length = scale * (i % 2 == 0 ? .079f : .041f) * (1 - loose);
                    InkBrush.gem(out, flake, 0, 0, length, .29f * length, paint.body(), paint.light(), alpha * spread);
                }
            }
        }
        if (fine) for (int s = -1; s <= 1; s += 2)
            InkBrush.light(buffers, new Matrix4f(base).translate(0, y, s * r * 1.16f), scale * .38f,
                    alpha * (.24f + .56f * clasp), rgb);
    }

    /** Paid impact accent only. The hit receipt carries no information about the target's equipment. */
    static void breach(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, float age, float detail) {
        float p = age / Math.min(5, cue.ticks());
        if (p >= 1) return;
        var d = cue.style().descriptor();
        boolean quiet = d.inks().containsKey(WordKey.RESTRAIN.word().id());
        boolean rain = InkFlight.rain(d);
        var event = cue.event();
        float size = Math.min(1, (float)frame.camera().getPosition().distanceTo(event.b()) * .8f);
        if (rain) size *= .64f * InkFlight.rainWeight(d, event.reason());
        if (size < .01f) return;
        // Start outside the hot core and let the three bevels separate as the hit flash subsides.
        // Use the same near-skin correction as the main cut, including its occlusion check.
        var plane = contactFace(frame, event).rotateZ(.38f + .34f*p).scale(size);
        var paint = InkBrush.Paint.from(InkFieldShapes.tint(cue.style(), WordKey.BREACH));
        var out = InkBrush.paper(buffers);
        float open = FxEnvelope.smooth(p * 1.64f);
        float fade = (quiet ? .5f : 1) * (1 - FxEnvelope.smooth((p - .51f) / .49f));
        for (int i = 0; i < 3; i++) {
            var shard = new Matrix4f(plane).rotateZ(i * 2.0944f)
                    .translate(.24f + .34f*open, 0, 0).rotateZ(-.44f + .87f*open);
            float length = (.15f + .061f*open) * (1 - p*p);
            InkBrush.gem(out, shard, 0, 0, length, .076f*(1-p*p), paint.bank(), paint.silk(), fade);
            InkBrush.gem(out, shard, length*.25f, .016f, length*.81f, .023f, paint.silk(), paint.light(), fade);
            if (detail > .5f && !quiet && !rain) {
                InkBrush.curve(out, shard, 7, paint.body(), paint.silk(), fade, .028*(1-p),
                        -.29, .07, -.24, .21, -.08, .14, .12, .095);
                InkBrush.gem(out, shard, .058f, -.16f*open, length*.37f, .033f, paint.body(), paint.light(), fade);
            }
        }
    }

    private static void siphon(Frame frame, BufferSource buffers, ReworkCastFx event,
                               float p, float alpha, int rgb, int edge, Vec3 returnTip) {
        var base = frame.poseStack().last().pose();
        var seal = contactFace(frame, event).rotateZ(p * 2.5f);
        float radius = .33f * (1 - p * p);
        var paint = InkBrush.Paint.from(rgb);
        var out = InkBrush.paper(buffers);
        for (int i = 0; i < 3; i++) {
            seal.rotateZ(2.0944f);
            var hook = new Matrix4f(seal).scale(radius);
            InkBrush.curve(out, hook, 10, paint.bank(), paint.body(), alpha, .194,
                    1.64, .11, .32, 1.18, -.79, .56, 0, 0);
            InkBrush.curve(out, hook, 9, paint.body(), paint.silk(), alpha, .055,
                    1.4, .33, .21, 1.1, -.49, .36, 0, 0);
        }
        InkBrush.glint(out, seal, 0, 0, radius*.56f, alpha, paint);
        if (event.reason() != ReworkCastFx.SIPHON_RESTORED
                || !(frame.level().getEntity(event.casterId()) instanceof LivingEntity owner)) return;
        // Return only what was actually restored, and never draw a shortcut through a wall after a bounce.
        Vec3 destination = returnTip != null ? returnTip : event.a();
        Vec3 path = destination.subtract(event.b());
        if (path.lengthSqr() < .25) return;
        // Bend toward the casting hand, then close onto the same tip used on release.
        Vec3 side = path.cross(Math.abs(path.normalize().y) < .98 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        boolean right = (owner.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT)
                == (event.hand() == net.minecraft.world.InteractionHand.MAIN_HAND);
        Vec3 bow = side.scale((right ? -.57 : .57) * Math.min(1, path.length() * .3)).add(0, -.24, 0);
        float t = Math.min(1, p * 1.34f);
        Vec3 head = path.scale(t).add(bow.scale(4 * t * (1 - t)));
        Vec3 at = event.b().add(head);
        if (frame.level().clip(new ClipContext(event.b(), at, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, owner)).getType() != HitResult.Type.MISS
                || frame.level().clip(new ClipContext(at, destination, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, owner)).getType() != HitResult.Type.MISS) return;
        Vec3 view = frame.camera().getPosition().subtract(event.b()).subtract(head);
        float scale = Math.min(1, (float)view.length() * .68f);
        var mote = new Matrix4f(base).translate((float)head.x, (float)head.y, (float)head.z);
        float back = Math.max(0, t - .28f);
        int life = VisualMath.mixRgb(rgb, 0x94FFE4, .74f);
        int bank = VisualMath.mixRgb(rgb, 0x18112E, .52f);
        // Follow the same arc as the returning light. Both edges taper to the last
        // sample instead of leaving a full-width cut across the target's skin.
        if (t > back) {
            Vec3 normal = InkBrush.across(path.add(bow.scale(4 * (1 - t - back))), view);
            for (int band = 0; band < 2; band++) {
                boolean core = band == 1;
                PathRibbon.emit(out, base, 12, 1, 0, u -> {
                    double s = back + (t - back) * u;
                    Vec3 center = path.scale(s).add(bow.scale(4 * s * (1 - s)));
                    // Narrow before fading below the material's alpha cutoff, even on bright ground.
                    double width = scale * u * u * (2.7 - 1.7 * u) * (core ? .022 : .059);
                    return InkBrush.stroke(center, normal.scale(width), core ? life : bank,
                            core ? 0xE0FFF8 : rgb, alpha * (.46f + .54f * (float)u));
                });
            }
        }
        mote.rotate(frame.camera().rotation());
        body(buffers, mote, "man", .15f * scale, alpha, life);
        dot(buffers, mote, .077f * scale, alpha, edge, false);
        mote.rotateZ(-3.4f * p);
        InkBrush.glint(InkBrush.paper(buffers), mote, 0, 0, .182f * scale, alpha, InkBrush.Paint.from(life));
        InkBrush.light(buffers, mote, .33f * scale, alpha * .77f, life);
    }
}
