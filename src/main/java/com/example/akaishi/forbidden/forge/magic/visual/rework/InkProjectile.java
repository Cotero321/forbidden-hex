package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkCastFx.TraceEnd;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer.Frame;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.ArrayDeque;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.ReworkDirectVisuals.*;

/** One short-lived, client-only ink crystal per released pulse and branch. No hit prediction. */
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
    private final int lifetime, cadence;
    private final float size, stretch, opacity;
    private final boolean slow;

    InkProjectile(ReworkFxDirector.Style style, ReworkCastFx event) {
        this.style = style;
        lifetime = has(WordKey.REACH) ? MAX_LIFETIME : 6;
        cadence = has(WordKey.WEIGHT) || has(WordKey.GUIDE) ? 1 : 2;
        slow = has(WordKey.LINGER);
        stretch = has(WordKey.HASTE) ? 1.3f : 1;
        opacity = has(WordKey.RESTRAIN) ? .52f : 1;
        update(event);
        size = InkFlight.projectileSize(segments.getFirst().cue()) * (has(WordKey.WEIGHT) ? 1.24f : 1);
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
        segments.addLast(new Segment(new ReworkFxDirector.Cue(event, style, lifetime, null, 0), duration));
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
                float span = local ? .8f : 1.64f;
                withdraw = tip * FxEnvelope.smooth((elapsed / cadence - .18f) / span);
                // Ease the taper across the join as the last half of the launch stroke retracts.
                if (!local) tailLength = Math.min(1, (1 - withdraw) * 2);
            }
            Vec3 end = path.b().subtract(camera);
            if (tip > withdraw) {
                trail(frame, buffers, segment, hand == null ? path.a() : hand, end, tip, withdraw,
                        elapsed, detail, tailOffset, tailLength);
                tailOffset += tailLength;
            }
            if (elapsed < 4 && path.traceEnd() != TraceEnd.FLIGHT && path.traceEnd() != TraceEnd.CONTACT)
                junction(frame, buffers, path, end, elapsed, detail);
        }

        // Leave only the spent stroke for an impact. Let an unconfirmed continuation dissolve
        // in place instead of projecting a new position past a wall or an unloaded chunk.
        float alpha = opacity * (1 - FxEnvelope.smooth(settled ? age / 1.6f : (age - cadence) / 3f));
        if (alpha <= 0) return;
        Vec3 at = head.subtract(camera);
        float scale = size * (.65f + .35f * alpha) * nearScale(at);
        if (slow) scale *= 1 + .12f * (float)Math.sin((gameTime % 20) * Math.PI / 10);
        int ink = tint(event);
        InkFlight.crystal(frame, buffers, at, event.b().subtract(start), scale, stretch, alpha, ink);
        var nib = matrix(frame, at).rotate(frame.camera().rotation());
        body(buffers, nib, style.inkId(), .094f * scale, .84f * alpha, ink);
        if (detail > .5f && !settled) ornament(buffers, nib, gameTime, scale, alpha, ink);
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
                       float withdraw, float age, float detail, float tailOffset, float tailLength) {
        Vec3 full = from.subtract(segment.event().b());
        Vec3 span = full.scale(tip - withdraw);
        if (span.lengthSqr() < 1e-6) return;
        Vec3 at = end.add(full.scale(1 - tip));
        Vec3 normal = span.cross(at);
        if (normal.lengthSqr() < 1e-10)
            normal = span.cross(Math.abs(span.normalize().y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0));
        Vec3 side = normal.normalize();
        var matrix = matrix(frame, at);
        int ink = tint(segment.event());
        boolean star = style.inkId().equals("xing");
        int shade = VisualMath.mixRgb(ink, 0x171129, star ? .42f : .31f);
        int rim = VisualMath.mixRgb(ink, 0xFFF1D1, star ? .85f : .54f);
        float width = (star ? .055f : .065f) * size;
        int slices = detail > .5f ? 5 : 3;
        var surface = buffers.getBuffer(EnergyRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE));
        for (int layer = 0; layer < 2; layer++) {
            boolean thread = layer == 1;
            PathRibbon.emit(surface, matrix, slices, 1, 1, u -> {
                var point = span.scale(u);
                float passageAge = age + (float)(1 - tip + (tip - withdraw) * u) * segment.duration();
                float freshness = Math.min(1, (lifetime - passageAge) / (lifetime - cadence));
                float taper = tailOffset >= 1 ? 1 : FxEnvelope.smooth((tailOffset + (float)(1 - u) * tailLength) * 1.65f);
                float fade = opacity * freshness * taper;
                float radius = width * nearScale(at.add(point)) * (.12f + .88f * freshness) * (.07f + .93f * taper);
                // An off-centre hairline leaves a dark bank visible even against snow.
                return thread
                        ? new PathRibbon.Section(new PathRibbon.Edge(point.add(side.scale(radius * .04)), rim, .82f * fade),
                                new PathRibbon.Edge(point.add(side.scale(radius * .36)), rim, .97f * fade))
                        : new PathRibbon.Section(new PathRibbon.Edge(point.subtract(side.scale(radius)), shade, .93f * fade),
                                new PathRibbon.Edge(point.add(side.scale(radius)), ink, .82f * fade));
            });
        }
        if (detail > .5f && opacity > .6f) {
            float safe = Math.min(nearScale(at), nearScale(at.add(span)));
            InkFlight.flecks(frame, buffers, segment.cue(), matrix, span, age, detail,
                    size * safe, (1 - age / lifetime) * safe);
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

    /** Keep the moving motif small. Full-size result geometry belongs to the server's hit receipt. */
    private void ornament(BufferSource buffers, Matrix4f nib, double gameTime, float scale, float alpha, int ink) {
        String motif = style.descriptor().effects().get(0).motif().primitive();
        if (motif.equals("contact_cone")) return;
        float angle = (float)((gameTime % 20) * Math.PI / 10);
        float radius = .11f * scale;
        int rim = VisualMath.mixRgb(ink, 0xFFF2D8, .5f);
        switch (motif) {
            case "collapse_then_shell" -> {
                nib.rotateZ(angle);
                for (int i = 0; i < 3; i++)
                    arc(buffers, nib, radius * 1.23f, radius, alpha, ink, true, i * 120, 79);
            }
            case "inward_motes", "return_motes" -> {
                nib.rotateZ(motif.equals("inward_motes") ? angle : -angle);
                for (int i = 0; i < 3; i++) {
                    nib.rotateZ((float)(Math.PI * 2 / 3));
                    var mote = new Matrix4f(nib).translate(radius * (1.08f + .22f * (float)Math.sin(angle * 2)), 0, 0);
                    body(buffers, mote.scale(1.5f, .7f, 1), "rang", radius * .39f, alpha, rim);
                }
            }
            default -> {
                nib.rotateZ(-angle);
                arc(buffers, nib, radius * 1.04f, radius * .84f, .85f * alpha, ink, true, 0, 104);
                arc(buffers, nib, radius * 1.04f, radius * .84f, .85f * alpha, ink, true, 180, 104);
            }
        }
    }
}
