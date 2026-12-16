package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkCastFx.TraceEnd;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor.Audience;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer.Frame;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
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

        Vec3 outlet(Frame frame, float age) {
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

    void paint(Frame frame, BufferSource buffers, double gameTime) {
        Segment front = null;
        for (var segment : segments) {
            if (segment.event().worldTick() > gameTime) break;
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
            if (tip > withdraw) {
                trail(frame, buffers, segment, hand == null ? path.a() : hand, end, tip, withdraw,
                        elapsed, detail, tailOffset, tailLength, at);
                tailOffset += tailLength;
            }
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
        if (!settled && direction.lengthSqr() > 1e-8 && width > .005f)
            fins(frame, buffers, event, local, face, direction.normalize(), at, ink, width, length,
                    phase, alpha * emerge, detail, age < cadence);
        InkNib.head(buffers, local, face, direction, at, ink,
                style.descriptor().effects().get(0).motif().primitive(), width, length, phase, alpha,
                quiet ? Math.min(.5f, detail) : detail);
        if (detail > .5f && !settled && !quiet)
            body(buffers, face, style.inkId(), .116f * scale, .79f * alpha, ink.body());
    }

    private void fins(Frame frame, BufferSource buffers, ReworkCastFx event, Matrix4f local, Matrix4f face,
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

    private static Matrix4f matrix(Frame frame, Vec3 at) {
        return new Matrix4f(frame.poseStack().last().pose()).translate((float)at.x, (float)at.y, (float)at.z);
    }

    /** The two samples at any shared join have the same passage time, width and opacity. */
    private void trail(Frame frame, BufferSource buffers, Segment segment, Vec3 from, Vec3 end, float tip,
                       float withdraw, float age, float detail, float tailOffset, float tailLength, Vec3 head) {
        Vec3 full = from.subtract(segment.event().b());
        Vec3 span = full.scale(tip - withdraw);
        if (span.lengthSqr() < 1e-6) return;
        Vec3 at = end.add(full.scale(1 - tip));
        Vec3 side = InkBrush.across(span, at);
        Vec3 depth = span.normalize().cross(side);
        Vec3 tipOffset = head.subtract(at);
        var matrix = matrix(frame, at);
        var p = InkBrush.Paint.from(tint(segment.event()));
        boolean star = style.inkId().equals("xing");
        boolean fine = detail > .5f && opacity > .6f;
        int slices = fine ? (cadence == 1 ? 7 : 11) : 5;
        int layers = fine ? 4 : 2;
        float width = (star ? .078f : .091f) * size * (quiet ? .71f : fast ? .83f : 1);
        // Phase follows time of passage, not the segment index. A new packet doesn't restart the curl.
        double phase = (segment.event().worldTick() % 48 + age) * (Math.PI / 12)
                + segment.event().traceCarrier() * 2.0944;
        var surface = buffers.getBuffer(EnergyRenderTypes.material(ForbiddenVisualMaterials.INK_TRACE, EnergyGeometry.WHITE));
        for (int layer = 0; layer < layers; layer++) {
            int band = layer;
            PathRibbon.emit(surface, matrix, slices, 1, 1, u -> {
                Vec3 point = span.scale(u);
                float time = age + (float)(1 - tip + (tip - withdraw) * u) * segment.duration();
                float fresh = Math.max(0, Math.min(1, (lifetime - time) / (lifetime - cadence)));
                float taper = tailOffset >= 1 ? 1 : FxEnvelope.smooth((tailOffset + (float)(1 - u) * tailLength) * 1.65f);
                float fade = opacity * fresh * taper;
                // Cut the same throat out of both strokes when the nib straddles a packet join.
                float eye = FxEnvelope.smooth(((float)point.distanceTo(tipOffset) - .24f * size) / (.40f * size));
                fade *= eye;
                float radius = width * nearScale(at.add(point)) * (.1f + .9f * taper) * eye;
                float live = 1 - FxEnvelope.smooth((time - cadence) / 1.85f);
                double theta = (time - cadence) * (fast ? .91 : slow ? 2.44 : 2.08) - phase;
                double swell = quiet || fork ? .89 : .7 + .3 * Math.cos(theta - 1);
                double pressure = radius * (.08 + .92 * fresh) * swell;
                double curl = quiet || fast || fork ? .15 : slow ? 1.38 : .95 - .62 * live;
                Vec3 center = point.add(side.scale(Math.sin(theta) * radius * curl));
                if (band == 0)
                    return InkBrush.stroke(center, side.scale(pressure), p.body(), p.bank(), fade * .92f);
                if (band == 1)
                    return InkBrush.stroke(center.add(side.scale(pressure * .31)), side.scale(pressure * .23),
                            p.silk(), star ? 0xFFEDCB : p.light(), fade * .97f);
                // Reuse the two outer threads for a single long, two-edged pen stroke.
                // Keep its dark bank readable after the short, bright core has tapered.
                if (far) {
                    float open = FxEnvelope.smooth((time - cadence) / 1.9f);
                    double bow = Math.sin(.76 * (time - cadence) - .5 * phase);
                    double reach = radius * bow * (.58 + open * (2.84 + .87 * (1 - fresh)));
                    Vec3 arc = point.add(side.scale(reach));
                    double half = radius * (.14 + .38 * open) * (.7 + .3 * fresh);
                    float strength = opacity * taper * eye * FxEnvelope.smooth(fresh * 2.4f);
                    if (band == 2)
                        return InkBrush.stroke(arc, side.scale(half), reachInk.bank(), reachInk.body(), strength);
                    return InkBrush.stroke(arc.add(side.scale(.42 * half)), side.scale(.25 * half),
                            reachInk.silk(), reachInk.light(), strength * .96f);
                }
                if (fork || fast) {
                    double lateral = (band == 2 ? 1 : -1) * radius * (fork ? 1.51 : 1.92);
                    double slice = fast ? .63 + .37 * Math.cos(time * 3.3 + band) : 1;
                    return InkBrush.stroke(center.add(side.scale(lateral)), side.scale(pressure * .205 * slice),
                            p.bank(), p.light(), fade * (float)slice);
                }
                double winding = band == 2 ? theta : theta + 3.39;
                double offset = radius * ((fan ? 2.27 : slow ? 2.04 : 1.52) + .74 * (1 - fresh));
                double lift = heavy ? side.y * radius * (1 - fresh) * 2.32 : 0;
                Vec3 thread = center.add(side.scale(Math.sin(winding) * offset + lift))
                        .add(depth.scale(Math.cos(winding) * offset * .77));
                float catchLight = (float)(.65 + .35 * Math.cos(winding - .84));
                return InkBrush.stroke(thread, side.scale(pressure * (band == 2 ? .214 : .142)),
                        band == 2 ? p.bank() : p.body(), band == 2 ? p.silk() : p.light(),
                        fade * (.46f + .54f * catchLight));
            });
        }
        PostComposite.sample(segment.event().traceEnd().name(), slices * layers * 4);
        if (fine) {
            float safe = Math.min(nearScale(at), nearScale(at.add(span)));
            float weight = (1 - age / lifetime) * safe * Math.min(1, (float)span.length() * 1.4f);
            if (weight > .1f) {
                var out = InkBrush.paper(buffers);
                for (int i = 0; i < (far ? 1 : 3); i++) {
                    double u = .24 + i * .29;
                    float sign = i % 2 == 0 ? 1 : -1;
                    Vec3 arc = span.scale(u).add(side.scale(sign * width * (1.43 + age * .26)
                            * Math.sin(phase + 2.04 * i + age * .43)));
                    Matrix4f glint = new Matrix4f(matrix).translate((float)arc.x, (float)arc.y, (float)arc.z)
                            .rotate(frame.camera().rotation()).rotateZ(.4f + sign * age * .13f);
                    InkBrush.glint(out, glint, 0, 0, (.073f - i * .013f) * size * weight, weight, p);
                }
            }
            InkFlight.flecks(frame, buffers, segment.cue(), matrix, span, age, detail,
                    size * safe, weight);
        }
    }

    /** Sheet of ink on the confirmed wall face, two returning hooks, or a through-ring. */
    private void junction(Frame frame, BufferSource buffers, ReworkCastFx event, Vec3 end, float age, float detail) {
        var kind = event.traceEnd();
        boolean bounce = kind.reflection() != null;
        boolean turn = kind == TraceEnd.TURN;
        var key = bounce ? WordKey.BOUNCE : turn ? WordKey.RETURN : WordKey.PIERCE;
        var normal = bounce ? Vec3.atLowerCornerOf(kind.reflection().getNormal()) : event.a().subtract(event.b()).normalize();
        var plane = matrix(frame, bounce ? end.add(normal.scale(.014)) : end)
                .rotate(new Quaternionf().rotationTo(0, 0, 1, (float)normal.x, (float)normal.y, (float)normal.z));
        int accent = InkFlight.accent(style.descriptor(), key, style.ink());
        int ink = turn ? VisualMath.mixRgb(accent, 0xFFDB94, .52f) : accent;
        int edge = VisualMath.mixRgb(ink, 0xFFF2D8, .65f);
        float p = age / 4;
        float fade = opacity * (1 - FxEnvelope.smooth(p));
        float radius = (.105f + .195f * (1 - (1 - p) * (1 - p))) * nearScale(end);
        // Keep the seam readable edge-on while the next confirmed segment is still in transit.
        // This mark rests on the previous tip and carries no result colour or hit flare.
        var paint = InkBrush.Paint.from(ink);
        var out = InkBrush.paper(buffers);
        var join = matrix(frame, bounce ? end.add(normal.scale(.014)) : end);
        var axis = InkBrush.plane(join, normal, InkBrush.across(normal, end)).scale(radius);
        float weight = fade * (1 - FxEnvelope.smooth(age / 2.8f));
        InkBrush.gem(out,axis,.21f,0,.21f,.22f,paint.bank(),paint.silk(),weight);
        if (detail > .5f) {
            for (int i=0;i<2;i++) {
                var wing = new Matrix4f(axis).scale(1,i==0 ? 1 : -1,1);
                InkBrush.curve(out,wing,7,ink,edge,fade,.103,
                        .04,.11,.04,.67, .12,1.12,turn ? 1.38 : .49,turn ? .73 : 1.47);
            }
        }
        if (turn) {
            plane.rotateZ(p * 2.7f);
            for (int i = 0; i < 2; i++) {
                plane.rotateZ((float)Math.PI);
                arc(buffers, plane, radius, radius * .77f, fade, ink, true, 0, 127);
                if (detail > .5f) dot(buffers, new Matrix4f(plane).translate(radius * .9f, 0, 0),
                        radius * .15f, fade, edge, false);
            }
        } else {
            ring(buffers, plane, radius, radius * (bounce ? .7f : .88f), fade, ink, true);
            if (detail <= .5f) return;
            if (bounce) {
                dot(buffers, plane, radius * .78f, .36f * fade, ink, false);
                for (int i = 0; i < 4; i++)
                    arc(buffers, plane, radius * 1.02f, radius * .91f, fade, edge, false, i * 90 + 16, 50);
            } else {
                ring(buffers, plane, radius * .72f, radius * .63f, .68f * fade, edge, false);
            }
        }
    }

}
