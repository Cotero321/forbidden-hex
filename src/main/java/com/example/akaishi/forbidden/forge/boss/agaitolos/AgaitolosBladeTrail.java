package com.example.akaishi.forbidden.forge.boss.agaitolos;

import com.ssakuracotero.umbralib.api.client.render.VisualFxRenderer;
import com.ssakuracotero.umbralib.api.client.render.VisualMaterials;
import com.ssakuracotero.umbralib.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;

/** 记录实际镰刃曲线而非身体朝向；瞬移、换招与时间倒退会断开轨迹。 */
final class AgaitolosBladeTrail {
    private static final double LIFE = 4.0;
    private static final int MAX_SAMPLES = 24;
    private static final int SILVER = 0xF6ECFF, LILAC = 0xB68BEA;
    private record Profile(double lip, double reach, double span, float opacity, int shadow, int face, float tailTaper) { }
    private static final Profile SWEEP = new Profile(.18, 1.34, .66, .96f, 0x40235F, 0xA679E1, .70f);
    private static final Profile CLEAVE = new Profile(.25, 1.86, .83, .99f, 0x472054, 0xCA83EB, .51f);
    private static final Profile THRUST = new Profile(.13, .78, .24, .96f, 0x51366C, 0xC8A5F2, .78f);
    private static final Profile HOOK = new Profile(.17, 1.16, .43, .94f, 0x3D225A, 0xAD74D2, .90f);
    private record Frame(double time, List<Vec3> edge) { }
    private final List<Frame> frames = new ArrayList<>();
    private String action = "";
    private double lastAge = -1;
    private long actionStart = Long.MIN_VALUE;
    private Vec3 lastOrigin;
    private double lastSeen;
    private int splitAt;

    void observe(String nextAction, long nextStart, double age, double time, Vec3 origin,
                 List<Vec3> edge, boolean active) {
        observe(nextAction, nextStart, age, time, origin, edge, 0, active);
    }

    void observe(String nextAction, long nextStart, double age, double time, Vec3 origin,
                 List<Vec3> edge, int split, boolean active) {
        if (!Double.isFinite(age) || !Double.isFinite(time) || !Double.isFinite(origin.lengthSqr()) || edge.size() < 2
                || split != 0 && (split < 2 || split > edge.size() - 2)
                || edge.stream().anyMatch(point -> !Double.isFinite(point.lengthSqr()))) {
            frames.clear();
            lastOrigin = null;
            return;
        }
        Frame previous = frames.isEmpty() ? null : frames.get(frames.size() - 1);
        if (!nextAction.equals(action) || nextStart != actionStart || age < lastAge || lastOrigin != null
                && (time < lastSeen || time - lastSeen > 2.5 || origin.distanceToSqr(lastOrigin) > 1.44)
                || previous != null && (splitAt != split || edge.size() != previous.edge().size() || movementSquared(previous.edge(), edge) > 16)) {
            frames.clear();
            previous = null;
        }
        action = nextAction;
        actionStart = nextStart;
        lastAge = age;
        lastSeen = time;
        lastOrigin = origin;
        splitAt = split;
        frames.removeIf(frame -> time - frame.time() > LIFE);
        if (!active) return;
        if (!frames.isEmpty() && previous != null
                && (time - previous.time() < 0.12 || movementSquared(previous.edge(), edge) < 0.0004)) return;
        frames.add(new Frame(time, List.copyOf(edge)));
        while (frames.size() > MAX_SAMPLES) frames.remove(0);
    }

    private static double movementSquared(List<Vec3> a, List<Vec3> b) {
        double distance = 0;
        for (int i = 0; i < a.size(); i++) distance = Math.max(distance, a.get(i).distanceToSqr(b.get(i)));
        return distance;
    }

    boolean expired(double now) {
        return frames.isEmpty() || !Double.isFinite(now)
                || now < frames.get(frames.size() - 1).time()
                || now - frames.get(frames.size() - 1).time() > LIFE;
    }

    void paint(PoseStack pose, MultiBufferSource buffers, Vec3 origin, double now, float detail) {
        if (frames.size() < 2) return;
        Profile style = switch (action) {
            case "q_chop", "boss_execution_cleave", "boss_stomp_cleave" -> CLEAVE;
            case "q_thrust" -> THRUST;
            case "q_hook" -> HOOK;
            default -> SWEEP;
        };
        Matrix4f matrix = pose.last().pose();
        // Submitting the same swept mesh through the library gives a vertex-color fallback.
        var wakeType = detail > .55f ? VisualFxRenderer.material(ForbiddenVisualMaterials.ROYAL_BLADE, EnergyGeometry.WHITE)
                : EnergyGeometry.energyType();
        VertexConsumer wake = buffers.getBuffer(wakeType);
        Frame head = frames.get(frames.size() - 1);
        Frame before = frames.get(frames.size() - 2);
        for (int i = 1; i < frames.size(); i++) {
            paintWake(wake, matrix, origin, frames.get(i - 1), frames.get(i), head, now, style, splitAt);
        }
        float alpha = fade(now - head.time()) * style.opacity();
        if (alpha <= .003f) return;
        // Sample a fixed span of action time, so the large cut does not shrink at high FPS.
        double referenceTime = Math.max(frames.get(0).time(), head.time() - 1.45);
        int referenceIndex = 0;
        while (frames.get(referenceIndex + 1).time() < referenceTime) referenceIndex++;
        Frame older = frames.get(referenceIndex), newer = frames.get(referenceIndex + 1);
        double fraction = (referenceTime - older.time()) / (newer.time() - older.time());
        double elapsed = head.time() - referenceTime;
        int count = head.edge().size();
        Cut[] cuts = new Cut[count];
        for (int j = 0; j < count; j++) {
            Vec3 point = head.edge().get(j);
            Vec3 previous = older.edge().get(j).lerp(newer.edge().get(j), fraction);
            boolean talon = splitAt != 0 && j >= splitAt;
            Vec3 fromRoot = point.subtract(head.edge().get(talon ? splitAt : 0));
            float u = edgeProgress(j, count, splitAt);
            Vec3 travel = point.subtract(previous);
            double speed = travel.length() / Math.max(elapsed, .12);
            double build = Math.min(1, elapsed / .68) * Math.min(1, speed / .14);
            double bell = Math.sin(Math.PI * (.17 + .83 * u));
            Vec3 outline = talon ? point : point.add(fromRoot.normalize().scale(style.span() * u * build));
            Vec3 back = travel.normalize().scale(-style.reach() * (.23 + bell * .77) * build * (talon ? .38 : 1));
            float weight = alpha * edgeWeight(j, count, splitAt) * (float) build;
            cuts[j] = new Cut(outline.subtract(origin), outline.add(back).subtract(origin), u, weight);
        }
        for (int j = 1; j < count; j++) {
            if (j == splitAt) continue;
            Cut a = cuts[j - 1], b = cuts[j];
            cutBand(wake, matrix, a, b, 0, .31, style.face(), style.face(), .78f, .86f);
            cutBand(wake, matrix, a, b, .31, 1, style.face(), style.shadow(), .86f, 0);
        }
        VertexConsumer core = buffers.getBuffer(EnergyGeometry.energyType());
        for (int j = 1; j < count; j++) {
            if (j == splitAt) continue;
            Cut a = cuts[j - 1], b = cuts[j];
            cutBand(core, matrix, a, b, 0, .105, SILVER, LILAC, .96f, 0);
            Vec3 edgeA = head.edge().get(j - 1).subtract(origin), edgeB = head.edge().get(j).subtract(origin);
            Vec3 backA = before.edge().get(j - 1).subtract(head.edge().get(j - 1)).normalize().scale(style.lip());
            Vec3 backB = before.edge().get(j).subtract(head.edge().get(j)).normalize().scale(style.lip());
            cutBand(core, matrix, new Cut(edgeA, edgeA.add(backA), a.u(), a.alpha()),
                    new Cut(edgeB, edgeB.add(backB), b.u(), b.alpha()), 0, 1, SILVER, LILAC, .8f, 0);
        }
        if (style == THRUST) {
            int tip = count - 1;
            thrustTip(core, matrix, origin, head.edge().get(tip),
                    older.edge().get(tip).lerp(newer.edge().get(tip), fraction), alpha, elapsed);
        }
    }

    private record Cut(Vec3 lip, Vec3 rear, float u, float alpha) { }

    private static void cutBand(VertexConsumer buffer, Matrix4f matrix, Cut a, Cut b,
                                double from, double to, int bright, int dark, float lightAlpha, float darkAlpha) {
        vertex(buffer, matrix, a.lip().lerp(a.rear(), from), a.u(), 1 - (float) from, bright, a.alpha() * lightAlpha);
        vertex(buffer, matrix, b.lip().lerp(b.rear(), from), b.u(), 1 - (float) from, bright, b.alpha() * lightAlpha);
        vertex(buffer, matrix, b.lip().lerp(b.rear(), to), b.u(), 1 - (float) to, dark, b.alpha() * darkAlpha);
        vertex(buffer, matrix, a.lip().lerp(a.rear(), to), a.u(), 1 - (float) to, dark, a.alpha() * darkAlpha);
    }

    private static void thrustTip(VertexConsumer core, Matrix4f matrix, Vec3 origin, Vec3 tip, Vec3 previous,
                                  float alpha, double elapsed) {
        Vec3 travel = tip.subtract(previous);
        double speed = travel.length() / Math.max(.12, elapsed);
        float size = (float) (Math.min(1, speed / .18) * Math.min(1, elapsed / .60));
        if (size < .03f) return;
        Vec3 axis = travel.normalize();
        Vec3 right = axis.cross(Math.abs(axis.y) > .9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 up = right.cross(axis);
        Vec3 nose = tip.add(axis.scale(.74 * size)).subtract(origin);
        Vec3 shoulder = tip.subtract(origin).subtract(axis.scale(.18 * size));
        Vec3 tail = tip.subtract(origin).subtract(axis.scale(1.48 * size));
        for (int i = 0; i < 2; i++) {
            Vec3 offset = (i == 0 ? right : up).scale(.23 * size);
            vertex(core, matrix, nose, .5f, 1, SILVER, alpha * .96f);
            vertex(core, matrix, shoulder.add(offset), 1, .65f, LILAC, alpha * .57f);
            vertex(core, matrix, tail, .5f, 0, 0x744EAA, 0);
            vertex(core, matrix, shoulder.subtract(offset), 0, .65f, LILAC, alpha * .57f);
        }
    }

    private static void paintWake(VertexConsumer buffer, Matrix4f matrix, Vec3 origin, Frame before, Frame after,
                                  Frame head, double now, Profile style, int split) {
        float life0 = fade(now - before.time()), life1 = fade(now - after.time());
        if (life0 <= 0 && life1 <= 0) return;
        float fresh0 = fade(head.time() - before.time()), fresh1 = fade(head.time() - after.time());
        int count = after.edge().size();
        for (int j = 1; j < count; j++) {
            if (j == split) continue;
            float u0 = edgeProgress(j - 1, count, split), u1 = edgeProgress(j, count, split);
            Vec3 a = tapered(before, edgeAnchor(j - 1, count, split), j - 1, fresh0, style).subtract(origin);
            Vec3 b = tapered(before, edgeAnchor(j, count, split), j, fresh0, style).subtract(origin);
            Vec3 c = tapered(after, edgeAnchor(j, count, split), j, fresh1, style).subtract(origin);
            Vec3 d = tapered(after, edgeAnchor(j - 1, count, split), j - 1, fresh1, style).subtract(origin);
            if (a.distanceToSqr(d) + b.distanceToSqr(c) < 1e-6) continue;
            float w0 = edgeWeight(j - 1, count, split), w1 = edgeWeight(j, count, split);
            float opacity = style.opacity() * .69f;
            vertex(buffer, matrix, a, u0, fresh0, tint(style, fresh0, u0), life0 * opacity * w0);
            vertex(buffer, matrix, b, u1, fresh0, tint(style, fresh0, u1), life0 * opacity * w1);
            vertex(buffer, matrix, c, u1, fresh1, tint(style, fresh1, u1), life1 * opacity * w1);
            vertex(buffer, matrix, d, u0, fresh1, tint(style, fresh1, u0), life1 * opacity * w0);
        }
    }

    private static int edgeAnchor(int index, int count, int split) {
        if (split == 0) return count - 1;
        return index < split ? split - 1 : count - 1;
    }

    private static Vec3 tapered(Frame frame, int anchor, int index, float fresh, Profile style) {
        return frame.edge().get(index).lerp(frame.edge().get(anchor), (1 - fresh) * style.tailTaper());
    }

    private static float edgeProgress(int index, int count, int split) {
        if (split == 0) return index / (count - 1f);
        return index < split ? index / (split - 1f) : (index - split) / (count - split - 1f);
    }

    private static float edgeWeight(int index, int count, int split) {
        float t = edgeProgress(index, count, split);
        float weight = count <= 2 ? 1f : Math.min(1f, 0.25f + t * 2.2f) * (1f - 0.17f * t * t);
        return split > 0 && index >= split ? weight * 0.65f : weight;
    }

    private static int tint(Profile style, float fresh, float edge) {
        int rgb = 0;
        float facet = (.32f + .68f * fresh) * (.58f + .42f * edge);
        for (int shift = 16; shift >= 0; shift -= 8) {
            int from = style.shadow() >> shift & 255;
            int to = style.face() >> shift & 255;
            rgb |= Math.round(from + (to - from) * facet) << shift;
        }
        return rgb;
    }

    private static float fade(double age) {
        float value = (float) Math.max(0, Math.min(1, 1 - age / LIFE));
        return value * value;
    }

    private static void vertex(VertexConsumer consumer, Matrix4f matrix, Vec3 point,
                               float u, float v, int rgb, float alpha) {
        EnergyGeometry.vertex(consumer, matrix, (float) point.x, (float) point.y, (float) point.z, u, v,
                SpellVisualPainter.red(rgb), SpellVisualPainter.green(rgb), SpellVisualPainter.blue(rgb), alpha);
    }
}
