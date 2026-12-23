package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkCastFx.TraceEnd;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor.Audience;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import net.minecraft.client.Minecraft;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.ArrayDeque;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.ReworkDirectVisuals.*;

/** A confirmed, client-only stroke per released pulse and branch. Never predicts impacts. */
final class InkProjectile {
    static final int MAX_LIFETIME = 8;
    private record Segment(ReworkFxDirector.Cue cue, int duration) {
        ReworkCastFx event() { return cue.event(); }

        Vec3 outlet(VisualPipelineFrame frame, float age) {
            return cue.launchTrace() == null ? null : cue.launchTrace().sample(frame, cue, age);
        }
    }

    private final ArrayDeque<Segment> segments = new ArrayDeque<>();
    private final ReworkFxDirector.Style style;
    private final InkBrush.Paint reachInk;
    private final int lifetime, cadence;
    private final float size, stretch, opacity;
    private final boolean slow, fast, heavy, far, quiet, fan, fork, guided, sustained;

    InkProjectile(ReworkFxDirector.Style style, ReworkCastFx event) {
        this.style = style;
        far = has(WordKey.REACH);
        reachInk = far ? InkBrush.Paint.from(InkFlight.accent(style.descriptor(), WordKey.REACH, style.ink())) : null;
        heavy = has(WordKey.WEIGHT);
        fast = has(WordKey.HASTE);
        slow = has(WordKey.LINGER);
        quiet = has(WordKey.RESTRAIN);
        sustained = style.sustained();
        boolean split = style.descriptor().effects().get(0).space().branches() == 3;
        fan = split && has(WordKey.SCATTER);
        fork = split && !fan && has(WordKey.FORK);
        guided = has(WordKey.GUIDE) && style.descriptor().words().stream().anyMatch(word ->
                word.audience() == Audience.OWNER && word.layer().primitive().equals("private_guides"));
        lifetime = far ? MAX_LIFETIME : 6;
        cadence = heavy || has(WordKey.GUIDE) ? 1 : 2;
        stretch = fast ? 1.3f : slow ? .85f : 1;
        opacity = quiet ? .52f : 1;
        update(event);
        size = InkFlight.projectileSize(segments.getFirst().cue()) * (heavy ? 1.24f : 1) * (quiet ? .82f : 1);
    }

    private boolean has(WordKey key) {
        return style.descriptor().inks().containsKey(key.word().id());
    }

    private long lastTick() { return segments.getLast().event().worldTick(); }

    boolean expired(long now) { return now - lastTick() >= lifetime; }

    void update(ReworkCastFx event) {
        var previous = segments.peekLast();
        if (previous != null) {
            if (event.worldTick() < lastTick()) return;
            // Do not bridge a missing packet or a gap in visibility. The reflected leg can
            // begin 0.01 blocks outside the wall.
            if (event.worldTick() - lastTick() > cadence || previous.event().b().distanceToSqr(event.a()) > .001)
                segments.clear();
        }
        int duration = segments.isEmpty() ? cadence : (int)Math.max(1, event.worldTick() - lastTick());
        segments.addLast(new Segment(new ReworkFxDirector.Cue(event, style, lifetime, 0), duration));
        while (segments.size() > MAX_LIFETIME + 2) segments.removeFirst();
    }

    void paint(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, double gameTime) {
        Segment front = null;
        double approach = 0;
        for (var segment : segments) {
            if (segment.event().worldTick() > gameTime) break;
            if (front != null) {
                var prior = front.event();
                if (prior.traceEnd() == TraceEnd.FLIGHT || prior.traceEnd() == TraceEnd.PIERCE)
                    approach += prior.a().distanceTo(prior.b());
                else approach = 0;
            }
            front = segment;
        }
        if (front == null) return;
        var event = front.event();
        float age = (float)(gameTime - event.worldTick());
        if (age >= lifetime) return;
        // A contact or turn has already taken place. Arrive in the same tick, even if an
        // effect was refused or a further hit is waiting for its own damage window.
        boolean settled = event.traceEnd() != TraceEnd.FLIGHT;
        float progress = settled ? 1 : Math.min(1, age / front.duration());
        var outlet = front.outlet(frame, age);
        var start = outlet == null ? event.a() : outlet;
        var head = start.lerp(event.b(), progress);
        float detail = ClientVisualBudget.detailScale(frame.level(), head);
        if (detail <= 0) return;

        var camera = frame.camera().getPosition();
        float tailOffset = 0;
        float nearHand = 0;
        Vec3 at = head.subtract(camera);
        Vec3 direction = event.b().subtract(start);
        for (var segment : segments) {
            var path = segment.event();
            float elapsed = (float)(gameTime - path.worldTick());
            if (elapsed < 0 || elapsed >= lifetime) continue;
            Vec3 hand = segment == front ? outlet : segment.outlet(frame, elapsed);
            float tip = segment == front ? progress : 1;
            float withdraw = Math.max(0, 1 - (lifetime - elapsed) / segment.duration());
            float tailLength = 1;
            if (hand != null) {
                // Retire the first-person projection before switching to world space. From
                // outside, both strokes share one projection, so keep half a tail at the join.
                boolean local = segment.cue().launchTrace().firstPerson();
                withdraw = tip * (local ? FxEnvelope.smooth((elapsed / cadence - .18f) / .8f)
                        : FxEnvelope.smooth((elapsed - .55f * cadence) / (lifetime - 1.1f * cadence)));
                // Ease the taper across the join as the last half of the launch stroke retracts.
                if (!local) tailLength = Math.min(1, (1 - withdraw) * 2);
                else if (!settled && elapsed < 3) {
                    // A steep first-person launch can project the back of a full-length nib
                    // over the hotbar. Shorten only its shoulders, never move the confirmed tip.
                    nearHand = (1 - FxEnvelope.smooth(((float)at.length() - 1.35f) / 1.95f))
                            * (1 - FxEnvelope.smooth((elapsed - 1.5f) / 1.5f));
                    // Ease the shoulder angle for one tick at the join of the two known
                    // segments. A bounce or return must still change direction immediately.
                    if (segment != front && age < 1 && path.traceEnd() == TraceEnd.FLIGHT
                            && path.b().distanceToSqr(event.a()) < 1e-8) {
                        var launch = path.b().subtract(hand);
                        if (launch.dot(direction) > 0)
                            direction = launch.normalize().lerp(direction.normalize(), FxEnvelope.smooth(age));
                    }
                }
            }
            Vec3 end = path.b().subtract(camera);
            // A return or bounce has two independent tapers meeting at the contact crease.
            // Keep the full width only across a straight packet join or a piercing passage.
            boolean fold = path.traceEnd() == TraceEnd.TURN || path.traceEnd().reflection() != null;
            if (tip > withdraw) {
                trail(frame, buffers, segment, hand == null ? path.a() : hand, end, tip, withdraw,
                        elapsed, detail, tailOffset, tailLength, fold ? end : at);
                tailOffset += tailLength;
            }
            if (fold) tailOffset = 0;
            if (elapsed < 4 && path.traceEnd() != TraceEnd.FLIGHT && path.traceEnd() != TraceEnd.CONTACT)
                junction(frame, buffers, path, end, elapsed, detail);
        }

        // Leave only the spent stroke for an impact. Let an unconfirmed continuation dissolve
        // in place instead of projecting a new position past a wall or an unloaded chunk.
        float alpha = opacity * (1 - FxEnvelope.smooth(settled ? age / 1.6f : (age - cadence) / 3f));
        if (alpha <= 0) return;
        float scale = size * (.65f + .35f * alpha) * nearScale(at) * (1 - .21f * nearHand);
        if (slow) scale *= 1 + .12f * (float)Math.sin((gameTime % 20) * Math.PI / 10);
        float phase = (float)((gameTime % 24) * Math.PI / 6 + event.traceCarrier() * 2.0944);
        var local = matrix(frame, at);
        var face = new Matrix4f(local).rotate(frame.camera().rotation());
        var ink = InkBrush.Paint.from(tint(event));
        // The head is built backwards from the confirmed tip. Grow into the first stroke.
        float emerge = front == segments.getFirst() ? FxEnvelope.smooth((float)start.distanceTo(head) * 1.6f) : 1;
        float width = scale * (.48f + .52f * emerge);
        float length = stretch * (.32f + .68f * emerge) * (1 - .36f * nearHand);
        // Newly launched heads and reflected heads have no earlier leg behind them.
        // Cap their leading facets and exhaust together until a full head fits.
        // Keep a shared origin while the three carriers separate in projection.
        if (fan || fork) {
            boolean flank = event.traceCarrier() != 1;
            width *= flank ? .72f : .83f;
            length *= flank ? .85f : 1;
        }
        float room = (float)(approach + head.distanceTo(start));
        float cap = Math.min(1, room / Math.max(.001f, width * length * 1.94f));
        length *= cap;
        width *= .42f + .58f * cap;
        if (!settled && direction.lengthSqr() > 1e-8 && width > .005f)
            fins(frame, buffers, event, local, face, direction.normalize(), at, ink, width, length,
                    phase, alpha * emerge, detail, age < cadence);
        InkNib.head(buffers, local, face, direction, at, ink,
                style.descriptor().effects().get(0).motif().primitive(), width, length, phase, alpha,
                quiet ? Math.min(.5f, detail) : detail);
        if (detail > .5f && !settled && !quiet)
            body(buffers, face, style.inkId(), .116f * scale, .79f * alpha, ink.body());
    }

    private void fins(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkCastFx event, Matrix4f local, Matrix4f face,
                      Vec3 axis, Vec3 view, InkBrush.Paint ink, float width, float length,
                      float phase, float alpha, float detail, boolean current) {
        if (alpha <= .01f) return;
        var player = Minecraft.getInstance().player;
        boolean owner = guided && current && !event.traceReturning() && player != null && player.isAlive()
                && !player.isSpectator() && player.getId() == event.casterId() && frame.camera().getEntity() == player;
        boolean fine = detail > .5f && !quiet;
        if (!owner && !(fine && (slow || fast || heavy || fan || fork || sustained))) return;
        var cross = InkBrush.across(axis, view);
        var spine = InkBrush.plane(local, axis, cross).scale(width * length, width, width);
        var out = InkBrush.paper(buffers);
        if (owner) {
            int accent = InkFlight.accent(style.descriptor(), WordKey.GUIDE, ink.body());
            float endOn = FxEnvelope.smooth((Math.abs((float)axis.dot(view.normalize())) - .78f) / .19f);
            InkFins.guide(out, spine, new Matrix4f(face).scale(width), InkBrush.Paint.from(accent),
                    phase, endOn, alpha);
        }
        if (!fine) return;
        if (fan || fork) {
            int accent = InkFlight.accent(style.descriptor(), fan ? WordKey.SCATTER : WordKey.FORK, ink.body());
            InkFins.branch(out, spine, fan, InkBrush.Paint.from(accent), phase, alpha);
        }
        // Keep a clear centre when several words share the same tip. Speed still sets
        // the nib length and the helix pitch under the branch or the paired rim.
        if (fast && !fan && !fork) InkFins.rush(out, spine, ink, alpha);
        if (slow && !sustained) InkFins.eddy(out, spine, ink, phase, alpha);
        if (heavy) InkFins.keel(out, spine, ink, -(float)cross.y, alpha);
        if (sustained) {
            var collar = new Matrix4f(spine).translate(-.62f, 0, 0).scale(.49f, 1, 1);
            InkNib.sustain(buffers, collar, style, .284f, .49f, alpha, detail);
        }
    }

    private int tint(ReworkCastFx event) {
        if (!event.traceReturning()) return style.ink();
        int edge = InkFlight.accent(style.descriptor(), WordKey.RETURN, style.ink());
        return VisualMath.mixRgb(edge, 0xFFDB94, .46f);
    }

    private static float nearScale(Vec3 relative) {
        return (float)Math.min(1, relative.length() * 1.16);
    }

    private static Matrix4f matrix(VisualPipelineFrame frame, Vec3 at) {
        return new Matrix4f(frame.poseStack().last().pose()).translate((float)at.x, (float)at.y, (float)at.z);
    }

    /** The two samples at any shared join have the same passage time, width and opacity. */
    private void trail(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, Segment segment, Vec3 from, Vec3 end, float tip,
                       float withdraw, float age, float detail, float tailOffset, float tailLength, Vec3 head) {
        Vec3 full = from.subtract(segment.event().b());
        Vec3 span = full.scale(tip - withdraw);
        if (span.lengthSqr() < 1e-6) return;
        Vec3 at = end.add(full.scale(1 - tip));
        Vec3 side = InkBrush.across(span, at);
        Vec3 tipOffset = head.subtract(at);
        var matrix = matrix(frame, at);
        var p = InkBrush.Paint.from(tint(segment.event()));
        boolean star = style.inkId().equals("xing");
        boolean fine = detail > .5f && opacity > .6f;
        int slices = fine ? (cadence == 1 ? 7 : 11) : 5;
        int layers = fine && far ? 4 : 2;
        float width = (star ? .078f : .091f) * size * (quiet ? .71f : fast ? .83f : 1);
        // Phase follows time of passage, not the segment index. A new packet doesn't restart the curl.
        double phase = (segment.event().worldTick() % 48 + age) * (Math.PI / 12)
                + segment.event().traceCarrier() * 2.0944;
        // A wind-torn surface under the solid core. Its two ends cannot leave this confirmed leg.
        var sheet = InkLeaf.motion(buffers);
        int rows = fine ? 2 : 1;
        var shell = slow ? InkLeaf.SURGE : fast || fork ? InkLeaf.LANCE : InkLeaf.PLUME;
        shell.mesh(sheet,matrix,slices,rows,(u,v) -> {
            Vec3 point = span.scale(1 - u);
            float time = age + (1 - tip + (tip - withdraw) * (1 - u)) * segment.duration();
            float fresh = Math.max(0, Math.min(1, (lifetime - time) / (lifetime - cadence)));
            float taper = tailOffset >= 1 ? 1 : FxEnvelope.smooth((tailOffset + u * tailLength) * 1.65f);
            float air = FxEnvelope.smooth(((float)point.distanceTo(tipOffset) - .13f * size) / (.41f * size));
            double wave = (time - cadence) * (fast ? .91 : slow ? 2.44 : 2.08) - phase;
            double tilt = quiet || fork ? .1 : slow ? 1.48 : .87;
            double arc = heavy ? side.y * (1 - fresh) * 2.32 : tilt * Math.sin(wave + .41 * v);
            double half = (fast ? 1.65 : slow ? 3.49 : 2.91) * (.89 + .21 * Math.cos(wave - .25));
            double r = width * nearScale(at.add(point)) * (.24 + .76 * taper) * air * (.36 + .64 * fresh);
            var spot = point.add(side.scale(r * (arc + half * (1 - 2*v))));
            int hue = VisualMath.mixRgb(p.body(),p.silk(),.32f + .55f * (1 - v));
            return new PathRibbon.Edge(spot,hue,.83f * opacity * fresh * taper * air);
        });
        if (fine) {
            InkLeaf.DUST.mesh(sheet,matrix,slices,1,(u,v) -> {
                Vec3 point = span.scale(1 - u);
                float time = age + (1 - tip + (tip - withdraw) * (1 - u)) * segment.duration();
                float fresh = 1 - FxEnvelope.smooth((time - cadence) / (lifetime - cadence));
                double t = phase - time * 1.86;
                double r = width * nearScale(at.add(point)) * (fan || fork ? 2.62 : fast ? 2.8 : 4.53);
                var spot = point.add(side.scale(r * ((1 - 2*v) + .34 * Math.sin(t))));
                return new PathRibbon.Edge(spot,v > .5f ? p.body() : p.silk(),.68f * opacity * fresh);
            });
        }
        var surface = buffers;
        for (int layer = 0; layer < layers; layer++) {
            int band = layer;
            PathRibbon.emit(surface, matrix, slices, 1, 1, u -> {
                Vec3 point = span.scale(u);
                float time = age + (float)(1 - tip + (tip - withdraw) * u) * segment.duration();
                float fresh = Math.max(0, Math.min(1, (lifetime - time) / (lifetime - cadence)));
                float taper = tailOffset >= 1 ? 1 : FxEnvelope.smooth((tailOffset + (float)(1 - u) * tailLength) * 1.65f);
                float fade = opacity * fresh * taper;
                // Keep the same opening for the nib on both sides of a packet join.
                float eye = FxEnvelope.smooth(((float)point.distanceTo(tipOffset) - .24f * size) / (.40f * size));
                fade *= eye;
                float radius = width * nearScale(at.add(point)) * (.1f + .9f * taper) * eye;
                float live = 1 - FxEnvelope.smooth((time - cadence) / 1.85f);
                double theta = (time - cadence) * (fast ? .91 : slow ? 2.44 : 2.08) - phase;
                double swell = quiet || fork ? .89 : .7 + .3 * Math.cos(theta - 1);
                double pressure = radius * (.08 + .92 * fresh) * swell * (.78 + .21 * Math.sin(theta * 1.7));
                double curl = quiet || fast || fork ? .15 : slow ? 1.38 : .95 - .62 * live;
                double drop = heavy ? side.y * (1 - fresh) * 2.32 : 0;
                Vec3 center = point.add(side.scale(radius * (Math.sin(theta) * curl + drop)));
                if (band < 2) {
                    double flare = fan ? 1.46 : slow ? 1.35 : fast ? .92 : 1.15;
                    return InkBrush.facet(band == 1, center, side.scale(pressure * flare),
                            .32 + .19 * Math.cos(theta), p.bank(), p.body(), p.silk(),
                            star ? 0xFFEDCB : p.light(), fade);
                }
                // 杩?has one long backswing. Start it inside the main ribbon and unfold only after passage.
                float open = FxEnvelope.smooth((time - cadence) / 1.9f);
                double bow = Math.sin(.76 * (time - cadence) - .5 * phase);
                double reach = radius * bow * open * (2.84 + .87 * (1 - fresh));
                Vec3 arc = center.add(side.scale(reach));
                double half = radius * .73 * open * (.7 + .3 * fresh);
                float strength = opacity * taper * eye * FxEnvelope.smooth(fresh * 2.4f);
                return InkBrush.facet(band == 3, arc, side.scale(half), .3,
                        reachInk.bank(), reachInk.body(), reachInk.silk(), reachInk.light(), strength);
            });
        }
        PostComposite.sample(segment.event().traceEnd().name(), slices * (layers + rows + (fine ? 1 : 0)) * 4);
        if (fine) {
            float safe = Math.min(nearScale(at), nearScale(at.add(span)));
            float weight = (1 - age / lifetime) * safe * Math.min(1, (float)span.length() * 1.4f);
            InkFlight.flecks(frame, buffers, segment.cue(), matrix, span, age, detail,
                    size * safe, weight);
        }
    }

    /** Sheet of ink on the confirmed wall face, two returning hooks, or a through-ring. */
    private void junction(VisualPipelineFrame frame, com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink buffers, ReworkCastFx event, Vec3 end, float age, float detail) {
        var kind = event.traceEnd();
        boolean bounce = kind.reflection() != null;
        boolean turn = kind == TraceEnd.TURN;
        var key = bounce ? WordKey.BOUNCE : turn ? WordKey.RETURN : WordKey.PIERCE;
        var normal = bounce ? Vec3.atLowerCornerOf(kind.reflection().getNormal()) : event.a().subtract(event.b()).normalize();
        if (normal.lengthSqr() < .5) return;
        int accent = InkFlight.accent(style.descriptor(), key, style.ink());
        int ink = turn ? VisualMath.mixRgb(accent, 0xFFDB94, .52f) : accent;
        float p = age / 4;
        float fade = opacity * (1 - FxEnvelope.smooth((p - .36f) / .64f));
        boolean ue5 = turn ? ReworkFxDirector.hasAsset(ReworkFxDirector.FX_CAST_BLOOM)
                : ReworkFxDirector.hasAsset(ReworkFxDirector.FX_BARRIER_RIPPLE);
        if (ue5) fade *= .48f;
        float open = 1 - (1 - p) * (1 - p);
        float radius = (.142f + .158f * open) * nearScale(end);
        if (radius < .002f || fade < .005f) return;
        var paint = InkBrush.Paint.from(ink);
        var out = InkBrush.paper(buffers);
        var join = matrix(frame, bounce ? end.add(normal.scale(.014)) : end);
        var plane = new Matrix4f(join).rotate(new Quaternionf().rotationTo(0, 0, 1,
                (float)normal.x, (float)normal.y, (float)normal.z)).scale(radius);
        var axis = InkBrush.plane(join, normal, InkBrush.across(normal, end)).scale(radius);
        // The face turns edge-on in a side view. Use the same anchor for its shallow relief.
        // No segment is emitted beyond the receipt, even when the next one never comes.
        boolean fine = detail > .5f && !quiet;
        for (int i = 0; i < 2; i++) {
            float sign = i == 0 ? 1 : -1;
            var wing = new Matrix4f(axis).scale(1, sign, 1);
            var fold = new Matrix4f(plane).rotateZ((float)(i * Math.PI) + (turn ? 2.7f * p : .18f));
            if (turn) {
                float reach = .75f + 1.12f * open;
                InkBrush.cut(out, wing, fade, paint.bank(), ink, paint.silk(), paint.light(),
                        .02, .08, .49, 1.13, reach, .49, .31);
                InkBrush.cut(out, fold, fade, paint.bank(), ink, paint.silk(), paint.light(),
                        1.07, -.21, .32, .93, -.81, .42, .22);
            } else if (bounce) {
                // The contact ridge and every corner stay on the reported outside of the wall.
                InkBrush.cut(out, wing, fade, paint.bank(), ink, paint.silk(), paint.light(),
                        .12, .01, .41, .72, .08, 1.54, .244);
                InkBrush.cut(out, fold, fade, paint.bank(), ink, paint.silk(), paint.light(),
                        -.89, .11, .04, .81, .99, .11, .29);
                if (fine) InkBrush.gem(out, fold, 1.08f, 0, .53f, .163f, ink, paint.light(), fade);
            } else {
                InkBrush.cut(out, wing, fade, paint.bank(), ink, paint.silk(), paint.light(),
                        .04, .04, .26, 1.08, 1.21, 1.42, .23);
                InkBrush.crescent(out, fold, fine ? 12 : 7, .9f, .217f, 0, 2.99,
                        paint.bank(), paint.silk(), fade);
            }
        }
    }

    boolean submitOptics(VisualPipelineFrame frame, double gameTime) {
        if (quiet || segments.isEmpty()) return false;
        Segment front = null;
        for (var segment : segments) {
            if (segment.event().worldTick() > gameTime) break;
            front = segment;
        }
        if (front == null) return false;
        var event = front.event();
        float age = (float) (gameTime - event.worldTick());
        if (age >= lifetime) return false;
        boolean settled = event.traceEnd() != TraceEnd.FLIGHT;
        float alpha = opacity * (1 - FxEnvelope.smooth(settled ? age / 1.6f : (age - cadence) / 3f));
        if (alpha <= 0.04f) return false;
        float progress = settled ? 1 : Math.min(1, age / front.duration());
        var outlet = front.outlet(frame, age);
        var start = outlet == null ? event.a() : outlet;
        var head = start.lerp(event.b(), progress);
        if (ClientVisualBudget.detailScale(frame.level(), head) <= 0) return false;
        com.example.akaishi.forbidden.visual.api.client.post.SceneOptics.submit(frame,
                new com.example.akaishi.forbidden.visual.api.client.post.SceneOptics.Field(
                        head, 2.2f * Math.max(0.75f, size * 2.4f), age, tint(event),
                        alpha * 0.62f, alpha * 0.42f, alpha * 0.14f,
                        alpha * 0.24f, 0f, alpha * 0.18f));
        return true;
    }

}
