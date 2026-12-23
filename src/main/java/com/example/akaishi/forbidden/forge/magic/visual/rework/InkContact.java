package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkCastFx.Phase;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import net.minecraft.client.Minecraft;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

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

    static boolean paint(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkFxDirector.Cue cue, float age, float detail,
                         Vec3 returnTip) {
        var event = cue.event();
        if (event.phase() == Phase.RESISTED && (cue.style().delivery().equals(WordKey.PROJECT.label())
                || cue.style().delivery().equals(WordKey.SWEEP.label()))) {
            if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_BARRIER_RIPPLE))
                deflect(frame, buffers, event, age / cue.ticks());
            return true;
        }
        String name = motif(cue.style(), event);
        if (name.isEmpty()) return false;
        float p = age / cue.ticks();
        float ease = 1 - (1 - p) * (1 - p);
        float alpha = 1 - FxEnvelope.smooth((p - .45f) / .55f);
        if (cue.style().descriptor().inks().containsKey(WordKey.RESTRAIN.word().id())) alpha *= .5f;
        int rgb = name.equals("private_mark")
                ? InkFlight.accent(cue.style().descriptor(), WordKey.MARK, cue.style().ink()) : cue.style().ink();
        int edge = VisualMath.mixRgb(rgb, 0xFFF2CF, .69f);
        var base = frame.poseStack().last().pose();
        if (name.equals("contact_cone") && event.phase() == Phase.HIT) {
            if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_IMPACT_BLOOM))
                strike(frame, buffers, cue, age, detail);
            return true;
        }
        if (name.equals("return_motes") && event.phase() == Phase.HIT) {
            if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_TETHER_SURGE)
                    || !ReworkFxDirector.hasAsset(ReworkFxDirector.FX_IMPACT_BLOOM))
                siphon(frame, buffers, event, p, alpha, rgb, edge, returnTip, detail);
            return true;
        }
        if (event.phase() != Phase.APPLIED) return false;
        if (name.equals("peel_down")) {
            if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_SEVER_EROSION))
                InkStates.erosion(frame, buffers, cue, age, detail, false);
            return true;
        }
        if (name.equals("sever_cross")) {
            if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_SEVER_EROSION))
                sever(buffers,contactFace(frame,event),p,alpha,rgb,detail);
            return true;
        }
        if (name.equals("private_mark")) {
            // A mark is a private reference, not a public outline or a persistent tracking aid.
            var player = Minecraft.getInstance().player;
            if (player != null && event.casterId() == player.getId()) {
                var subject = event.targetId() < 0 ? null : frame.level().getEntity(event.targetId());
                if (cue.style().descriptor().effects().size() > 1
                        && (subject == null || subject.isInvisible() || subject.isCrouching())) return true;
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
                InkForces.mark(buffers, face, r, alpha, rgb);
                if (detail > .5f && !ReworkFxDirector.hasAsset(ReworkFxDirector.FX_ASTRAL_SCAN))
                    InkBrush.light(buffers, face, r*1.65f, alpha*.55f, rgb);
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
            case "leg_helix" -> {
                if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_BIND_SNARE))
                    bind(buffers, base, radius, half, p, alpha, detail, rgb);
            }
            case "descending_chevrons", "inward_arrows" -> {
                if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_GRAVITY_CRUSH))
                    InkForces.arrows(buffers, face, radius, half, p, alpha, detail, rgb, name.equals("descending_chevrons"));
            }
            case "outward_half_wave" -> {
                if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_FORCE_SHOCKWAVE))
                    InkForces.push(buffers, base, radius, half, p, alpha, detail, rgb);
            }
            case "armor_shards" -> {
                if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_SEVER_EROSION))
                    InkForces.chip(buffers, face, radius, p, alpha, detail, rgb);
            }
            case "closing_cage" -> {
                if (!ReworkFxDirector.hasAsset(ReworkFxDirector.FX_BIND_SNARE))
                    InkForces.seal(buffers, base, radius, half, p, alpha, detail, rgb);
            }
            default -> { return false; }
        }
        return true;
    }

    /** The fastening opens along a diagonal. Only an accepted break releases the two ends. */
    private static void sever(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f face, float p, float alpha, int rgb, float detail) {
        var paint = InkBrush.Paint.from(rgb);
        float draw = FxEnvelope.smooth(p * 3.73f);
        float snap = FxEnvelope.smooth((p - .26f)*2.03f);
        var fold = new Matrix4f(face).rotateZ(.76f);
        var leaves = InkLeaf.relief(buffers);
        for (int i = 0; i < 2; i++) {
            float advance = FxEnvelope.smooth(p*3.57f+.32f-i*.61f);
            var part = new Matrix4f(fold).rotateZ(i * 1.5708f);
            for (int j = 0; j < 2; j++) {
                var tip = new Matrix4f(part).rotateZ(j*3.14159f)
                        .translate(.23f*advance+.39f*snap,0,0).rotateZ(.26f*snap);
                InkLeaf.CLEAVE.stamp(leaves,tip,.93f*advance,.37f*(1-.56f*snap),
                        paint.light(),paint.body(),alpha*advance);
            }
            var brace = new Matrix4f(face).rotateZ(3.14159f*i).translate(0,.27f+.32f*snap,0)
                    .rotateZ(.72f*snap);
            InkLeaf.PLATE.stamp(leaves,brace,.39f,.28f,paint.silk(),paint.body(),alpha*snap);
        }
        var breakage = InkLeaf.motion(buffers);
        InkLeaf.FLARE.stamp(breakage,fold,.97f,.86f,paint.light(),paint.silk(),alpha*(1-snap)*draw);
        if (detail > .5f) {
            float size = .93f+1.19f*snap;
            InkLeaf.SPRAY.stamp(breakage,fold,size,size*.71f,paint.light(),paint.body(),alpha*draw);
            InkBrush.light(buffers,face,.72f,alpha*(1-snap),rgb);
        }
    }

    /** A direct receipt can be inside the body. Lift only its flat mark onto the near skin. */
    private static Matrix4f contactFace(VisualPipelineFrame frame, ReworkCastFx event) {
        return contactFace(frame, event, event.b());
    }

    static Matrix4f contactFace(VisualPipelineFrame frame, ReworkCastFx event, Vec3 at) {
        var face = new Matrix4f(frame.poseStack().last().pose());
        if (frame.level().getEntity(event.targetId()) instanceof LivingEntity target
                && !target.isInvisible() && !target.isCrouching() && !target.isRemoved()) {
            // Held arms can extend slightly beyond a humanoid's collision box.
            var bounds = target.getBoundingBox().inflate(Math.min(.32f, target.getBbWidth() * .51f));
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

    /** Only for a paid 鍑?HIT. A physical stop or pierce on its own cannot create these splinters. */
    private static void strike(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkFxDirector.Cue cue, float age, float detail) {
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
        float spin = (event.session().getLeastSignificantBits() & 255) * .025f;
        boolean fine = detail > .5f && !rain;
        var surface = InkLeaf.motion(buffers);
        float flash = opacity * (1 - FxEnvelope.smooth(p * 1.76f));
        float reach = size * (float)shape.size() * (1.64f + 4.55f * burst);
        var face = contactFace(frame, event);
        var plane = new Matrix4f(face).rotateZ(.32f + spin);
        int warm = VisualMath.mixRgb(paint.body(), 0xFFAD51, .74f);
        int hot = VisualMath.mixRgb(paint.light(), 0xFFFFEC, .76f);

        // The incoming ink is folded back. Only an actual directed impact has a wake.
        if (directed) {
            var back = InkBrush.plane(base, axis.scale(-1), side);
            float width = reach * (float)(.62 + spread) * (.74f + .51f * p);
            var splash = new Matrix4f(back).translate(reach * (.48f + .38f * p),0,0);
            InkLeaf.JET.stamp(surface, splash, reach * 1.19f, width, paint.silk(), paint.body(), alpha);
            if (fine) {
                var ashes = new Matrix4f(back).translate(reach * (.53f + .42f * p),.08f * reach,0).rotateZ(.18f * burst);
                InkLeaf.DUST.stamp(surface, ashes, reach * 1.26f, width * .94f, warm, paint.body(), .56f * alpha * burst);
            }
        }
        float disk = size * (.51f + .83f * burst);
        float delay = FxEnvelope.smooth(p * 3.5f);
        if (fine) {
            InkLeaf.HAZE.stamp(surface, face, disk * 1.37f, disk * 1.18f, paint.bank(), paint.body(), .49f * alpha);
            var bloom = new Matrix4f(plane).rotateZ(.29f * burst);
            InkLeaf.RUPTURE.stamp(surface, bloom, disk, disk * .81f, warm, paint.body(), .67f * alpha * delay);
        }
        var spark = new Matrix4f(plane).rotateZ(-.35f * burst);
        InkLeaf.FLARE.stamp(surface, spark, disk * 1.27f, disk, hot, warm, flash);
        float width = size * (.38f + 1.79f * burst);
        InkLeaf.SPRAY.stamp(surface,plane,width,width * .9f,paint.silk(),warm,alpha * (.39f + .61f * burst));

        // Alternate the opening angle, size and lift so the tips peel off at different times.
        var out = InkBrush.paper(buffers);
        for (int i = 0; directed && i < count; i++) {
            double angle = spin + i * 2 * Math.PI / count + .26 * Math.sin(i * 7.2);
            Vec3 radial = side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            Vec3 ray = radial.scale(.54 + spread).subtract(axis.scale(.32 + .84 * (i % 3))).normalize();
            Vec3 cross = InkBrush.across(ray, view);
            float tip = reach * ((i & 1) == 0 ? 1.21f : .78f);
            Vec3 root = ray.scale(tip * (.13 + .75 * p * p));
            var line = new Matrix4f(base).translate((float)root.x, (float)root.y, (float)root.z);
            var shard = InkBrush.plane(line, ray, cross);
            float len = tip * (1 - p);
            float w = size * (.044f + .023f * (i % 3)) * (1 - p);
            InkBrush.cut(out,shard,alpha,paint.bank(),i % 2 == 0 ? paint.body() : warm,paint.silk(),hot,
                    0,0,len * .27f,w * .46f,len,w * .12f,w);
            if (fine)
                InkBrush.gem(out, shard, len + .16f * tip, .065f * size, size * .087f, size * .025f,
                        warm, hot, alpha);
        }
        InkBrush.glint(out, plane, 0, 0, size * (.28f + .23f * burst), flash, paint);
        if (detail > .5f) {
            InkBrush.light(buffers, face, size * .88f, flash * .78f, warm);
            InkBrush.light(buffers, face, size * .36f, flash, hot);
        }
    }

    private static void deflect(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkCastFx event, float t) {
        float skid = 1 - (1 - t) * (1 - t);
        float alpha = 1 - FxEnvelope.smooth((t - .32f) / .68f);
        var face = contactFace(frame,event);
        // Deflection skates along two shoulders of the contact. No central flash, lock or target tracking.
        var flat = InkLeaf.relief(buffers);
        for (int i = 0; i < 2; i++) {
            var wing = new Matrix4f(face).rotateZ(.61f+i*3.14159f)
                    .translate(.31f+.37f*skid,.12f*skid,0).rotateZ(.12f-.73f*skid);
            InkLeaf.CREST.stamp(flat,wing,.51f,.48f,0xE3E7F2,0x635E74,alpha);
        }
    }

    /** A short fastening gesture, attached to the moving body. It never assumes a floor or an expiry. */
    private static void bind(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Matrix4f base, float radius, float half, float p,
                             float alpha, float detail, int rgb) {
        var paint = InkBrush.Paint.from(rgb);
        var sheet = InkLeaf.motion(buffers);
        boolean fine = detail > .5f;
        float scale = Math.min(1.32f, Math.min(radius * 2, half * 1.6f));
        float open = FxEnvelope.smooth(p * 5);
        float fall = FxEnvelope.smooth((p - .08f) / .39f);
        float lock = FxEnvelope.smooth((p - .23f) * 4.75f);
        float slip = FxEnvelope.smooth((p - .62f) / .38f);
        float hook = FxEnvelope.smooth((p - .32f) * 6);
        float cinch = .18f * (float)Math.sin(hook * 3.14159);
        float y = half * (.13f - .72f * fall - .05f * slip);
        float r = radius * (1.12f + .31f * open - .33f * lock - cinch + .22f * slip);
        float bright = 1 - FxEnvelope.smooth((p - .05f) * 3.6f);
        int steel = VisualMath.mixRgb(paint.silk(), 0xD9EAFF, .43f);

        // Directional folds straddle the chest first. The same shoulders then travel to the ankles.
        for (int i = 0; i < 4; i++) {
            float a = i * (float)Math.PI / 2;
            var plane = new Matrix4f(base).rotateY(a);
            var chest = new Matrix4f(plane).translate(0, half * .12f, radius * 1.11f);
            if (bright > 0) {
                var flare = new Matrix4f(chest).rotateZ(.36f * open);
                InkLeaf.FLARE.stamp(sheet, flare, scale * (.49f + .69f * open), scale * (.63f + .25f * open),
                        steel, paint.light(), bright * alpha);
                InkLeaf.MANTLE.stamp(sheet, chest, scale * .78f, scale * .58f, paint.silk(), paint.body(), bright * alpha);
            }
            var spot = new Matrix4f(plane).translate(0, y, r * 1.17f);
            float close = lock * (1 - slip);
            if (fine) {
                var gust = new Matrix4f(spot).rotateZ(-1.46f).translate(-.22f * scale,0,0);
                InkLeaf.DUST.stamp(sheet, gust, scale * (.61f + .46f * fall), scale * .72f, paint.silk(),
                        paint.body(), alpha * open * (1 - hook) * .52f);
            }
            var latch = new Matrix4f(spot).translate(0, half * (.23f * (1 - hook) + .09f * slip),0);
            float clasp = scale * (.34f + .15f * hook);
            InkLeaf.CLASP.stamp(sheet, latch, clasp, clasp, paint.light(), paint.body(), alpha * close);
            var jaw = new Matrix4f(plane).rotateY(.7854f).translate(0, y + half * .04f, r * 1.1f)
                    .rotateX(.34f * (1 - hook)).scale(scale);
            InkLeaf.TALON.stamp(sheet, jaw, .28f, .19f + .23f * hook, steel, paint.body(), alpha * lock);
            if (fine) InkLeaf.SPRAY.stamp(sheet, jaw, .53f + .63f * hook, .82f, paint.light(), steel, alpha * hook);
        }

        // The fast twist settles into a level chain behind each clasp.
        for (int wing = 0; wing < 2; wing++) {
            float sign = wing == 0 ? 1 : -1;
            var pose = new Matrix4f(base).translate(0, y, 0).rotateY(wing * (float)Math.PI);
            float roll = .66f * (1 - fall) + .55f * slip;
            InkLeaf.PLUME.mesh(sheet,pose,fine ? 18 : 11,2,(u,v) -> {
                double a = roll + u * (1.47 + open * 2.31);
                double height = half * ((u - .5) * (.61 - lock * .39) + (.5 - v) * .47 + .095 * Math.sin(a * 2));
                var dir = new Vec3(Math.sin(a),0,Math.cos(a));
                Vec3 at = dir.scale(r * (1.11 - .15 * v)).add(0,height,0);
                return new PathRibbon.Edge(at, v < .5f ? paint.silk() : paint.body(), alpha * (.73f - .59f * hook));
            });
            int links = 4;
            for (int i = 0; i < links; i++) {
                float center = (i + .5f) / links;
                float theta = center * (float)Math.PI - sign * roll;
                float height = (float)Math.sin(2 * theta) * .12f * (1 - hook) * half;
                float angle = .19f * (float)Math.cos(2 * theta) * (1 - hook) + (i % 2 == 0 ? -.056f : .056f);
                var link = new Matrix4f(pose).rotateY(theta).translate(0,height,r * .96f).rotateZ(angle);
                InkLeaf.LINK.stamp(sheet, link, 1.08f * r, .21f * scale, steel, paint.body(), alpha * open);
            }
        }
        if (fine) for (int i = 0; i < 4; i++) {
            var glow = new Matrix4f(base).rotateY(i * 1.5708f).translate(0,y,r * 1.09f);
            InkBrush.light(buffers, glow, scale * .43f, alpha * (.33f + .57f * cinch + .39f * bright), rgb);
        }
    }

    /** Paid impact accent only. The hit receipt carries no information about the target's equipment. */
    static void breach(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkFxDirector.Cue cue, float age, float detail) {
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
        var inlay = InkLeaf.relief(buffers);
        float open = FxEnvelope.smooth(p*1.72f);
        float fade = (quiet ? .5f : 1)*(1-FxEnvelope.smooth((p-.49f)/.51f));
        for (int i = 0; i < 3; i++) {
            var shard = new Matrix4f(plane).rotateZ(i*2.0944f)
                    .translate(.29f+.41f*open,0,0).rotateZ(1.13f+1.51f*open);
            float span = (.31f+.08f*open)*(1-p*p);
            InkLeaf.PLATE.stamp(inlay,shard,span,span*1.17f,paint.silk(),paint.body(),fade);
        }
        if (detail > .5f && !quiet && !rain) {
            var fragments = InkLeaf.motion(buffers);
            float r = .93f+1.23f*open;
            InkLeaf.SPRAY.stamp(fragments,plane,r,r,paint.light(),paint.silk(),fade*open);
        }
    }

    private static void siphon(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkCastFx event,
                               float p, float alpha, int rgb, int edge, Vec3 returnTip, float detail) {
        var base = frame.poseStack().last().pose();
        var seal = contactFace(frame,event).rotateZ(.53f*(1-p));
        float pull = FxEnvelope.smooth(p*2.21f);
        float radius = .92f - .67f*pull;
        var paint = InkBrush.Paint.from(rgb);
        var sheets = InkLeaf.relief(buffers);
        for (int i = 0; i < 2; i++) {
            var cup = new Matrix4f(seal).rotateZ(3.14159f*i).translate(0,-radius*.23f,0);
            InkLeaf.SIPHON.stamp(sheets,cup,radius,radius*.79f,paint.light(),paint.body(),alpha);
        }
        var film = InkLeaf.motion(buffers);
        InkLeaf.HAZE.stamp(film,seal,radius*1.57f,radius*1.57f,paint.body(),paint.bank(),alpha);
        if (detail > .5f) InkLeaf.SPRAY.stamp(film,seal,radius*1.81f,radius*1.81f,
                paint.silk(),paint.body(),alpha*(1-pull));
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
        if (t > back) {
            Vec3 normal = InkBrush.across(path.add(bow.scale(4*(1-t-back))),view);
            float length = (float)path.length()*(t-back);
            float width = scale*Math.min(.59f,length*.73f);
            float taper = 1-FxEnvelope.smooth((p-.69f)*3.21f);
            InkLeaf.PLUME.mesh(film,base,detail > .5f ? 12 : 6,2,(u,v) -> {
                double s = back+(t-back)*u;
                var center = path.scale(s).add(bow.scale(4*s*(1-s)));
                double spread = width*(.21+.79*u)*(1.28-u*.48);
                return new PathRibbon.Edge(center.add(normal.scale((v-.5)*spread)),
                        v > .5f ? rgb : life,alpha*taper);
            });
            if (detail > .5f) {
                InkLeaf.DUST.mesh(film,base,7,2,(u,v) -> {
                    double s = back+(t-back)*u;
                    var center = path.scale(s).add(bow.scale(4*s*(1-s)));
                    return new PathRibbon.Edge(center.add(normal.scale((v-.5)*width*1.31)),life,alpha*taper);
                });
            }
            var out = InkBrush.paper(buffers);
            PathRibbon.emit(out,base,detail > .5f ? 11 : 6,1,0,u -> {
                double s = back + (t-back)*u;
                var center = path.scale(s).add(bow.scale(4*s*(1-s)));
                return InkBrush.stroke(center,normal.scale(width*.11*u),life,0xEAFFEF,alpha*taper);
            });
        }
        mote.rotate(frame.camera().rotation()).rotateZ(-3.4f*p);
        float size = (.43f-.16f*pull)*scale;
        InkLeaf.BLOOM.stamp(InkLeaf.relief(buffers),mote,size,size*1.24f,edge,life,alpha);
        InkBrush.glint(InkBrush.paper(buffers),mote,0,0,.21f*scale,alpha,InkBrush.Paint.from(life));
        if (detail > .5f) InkBrush.light(buffers,mote,.39f*scale,alpha*.77f,life);
    }
}
