package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.VisualFxRenderer;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.magic.ancient.AncientStanceBlade;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleFunction;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;

/** Client-only blade wake: bounded pose history and a depth-tested bevel mesh. */
final class AncientBladeTrail {
    // The section span comes from the baked blade in centered item coordinates.
    private static final float ROOT_Y = (float) AncientSpellbladeGeometry.bladeY(6);
    private static final float BLADE_HALF_WIDTH = .22f * AncientSpellbladeGeometry.WIDTH_SCALE;
    private static final double LIFE_TICKS = 4.0;
    private static final double CONTACT_TICKS = .82;
    private static final double MAX_SAMPLE_GAP_TICKS = 1.8;
    private static final int SAMPLE_LIMIT = 24;
    private static final int HOLDER_LIMIT = 20;
    // The 魔剑 palette; the detached blade wave reuses it so both wakes read as one blade.
    static final int INK = 0x3e125e;
    static final int PURPLE = 0x9842ee;
    static final int LILAC = 0xbe75f6;
    static final int CUT_EDGE = 0xdeafff;
    static final int FALLBACK_EDGE = 0xb664f1;
    static final int PEARL = 0xffebff;
    private static final Matrix4f IDENTITY = new Matrix4f();

    private static final Map<AbstractClientPlayer, Trace> WORLD = new LinkedHashMap<>(16, .75f, true);
    private static ClientLevel currentLevel;
    private static Entity cameraEntity;
    private static CameraType cameraType;
    private static Trace first;

    enum Motion { IDLE, SETTLE, GUARD, THRUST, THRUST_CONTACT, CUT, EXECUTION }

    /** Evaluates the cut pose at a fractional age, before recovery. */
    record CutReplay(double releaseAgo, double finishAgo, DoubleFunction<Matrix4f> atAge) { }

    private AncientBladeTrail() { }

    static void firstPerson(ClientLevel level, AbstractClientPlayer holder, InteractionHand hand,
                            PoseStack bladePose, MultiBufferSource buffers, Motion motion, CutReplay replay) {
        syncView(level);
        if (!cameraType.isFirstPerson() || cameraEntity != holder || !hasBlade(holder, hand)) return;
        if (first == null || !first.matches(holder, hand)) first = new Trace(holder, hand);
        float detail = ClientVisualBudget.detailScale(level, holder.position());
        double now = clock(level, Minecraft.getInstance().getFrameTime());
        Blade blade = sample(bladePose.last().pose());
        first.capture(blade, holder.position(), now, motion, detail);
        if (replay != null && detail > 0) first.replayCut(now, replay, null, Vec3.ZERO);
        if (!first.canDraw(now)) return;
        boolean custom = ClientVisualShaders.available(ForbiddenVisualShaders.EIKALANDU_EDGE);
        first.draw(buffers.getBuffer(EnergyGeometry.energyType()), IDENTITY, Vec3.ZERO, now, true, false, !custom);
        if (detail > .55f && custom)
            first.draw(buffers.getBuffer(VisualFxRenderer.material(ForbiddenVisualMaterials.EIKALANDU_EDGE, EnergyGeometry.WHITE)),
                    IDENTITY, Vec3.ZERO, now, true, true, false);
    }

    static void captureWorld(ClientLevel level, AbstractClientPlayer holder, InteractionHand hand,
                             PoseStack bladePose, Motion motion, CutReplay replay) {
        syncView(level);
        if (cameraType.isFirstPerson() && cameraEntity == holder || !hasBlade(holder, hand)) return;
        float detail = ClientVisualBudget.detailScale(level, holder.position());
        if (detail <= 0) return;
        Trace trace = WORLD.get(holder);
        if (trace == null || !trace.matches(holder, hand)) {
            if (trace == null && WORLD.size() >= HOLDER_LIMIT) WORLD.remove(WORLD.keySet().iterator().next());
            trace = new Trace(holder, hand);
            WORLD.put(holder, trace);
        }
        // The world camera rotation is removed at AFTER_PARTICLES, while its matrix and origin agree.
        trace.pending = new Pending(new Matrix4f(bladePose.last().pose()), clock(level, Minecraft.getInstance().getFrameTime()),
                motion, detail, replay);
    }

    static boolean hasTraces() {
        return first != null || !WORLD.isEmpty();
    }

    static void renderWorld(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        syncView(level);
        if (first != null && !first.matches(first.holder, first.hand)) first = null;
        if (WORLD.isEmpty()) return;
        float partial = frame.partialTick();
        double now = clock(level, partial);
        Matrix4f view = frame.poseStack().last().pose();
        Matrix4f inverse = new Matrix4f(view).invert();
        Vec3 camera = frame.camera().getPosition();
        WORLD.values().removeIf(trace -> {
            if (level.getEntity(trace.holder.getId()) != trace.holder || !trace.matches(trace.holder, trace.hand)) return true;
            Pending pending = trace.pending;
            trace.pending = null;
            if (pending != null && Math.abs(pending.time() - now) < .05 && inverse.isFinite()) {
                Blade blade = sample(new Matrix4f(inverse).mul(pending.matrix()));
                Vec3 holderPos = trace.holder.getPosition(partial);
                if (blade != null) {
                    blade = blade.move(camera);
                    // Exclude transforms from unrelated player previews and broken camera passes.
                    if (blade.root().distanceToSqr(holderPos) > 9 || blade.tip().distanceToSqr(holderPos) > 16) blade = null;
                }
                Vec3 previousPos = trace.lastHolderPosition;
                trace.capture(blade, holderPos, now, pending.motion(), pending.detail());
                // Only fill a sparse trace while the holder is effectively stationary. Normal world
                // trails keep their recorded world positions instead of following the owner.
                if (blade != null && pending.replay() != null && trace.samples.size() < 3
                        && previousPos != null && previousPos.distanceToSqr(holderPos) < .0144) {
                    trace.replayCut(now, pending.replay(), inverse, camera);
                }
            } else {
                trace.prune(now);
            }
            return trace.previous == null || now - trace.previous.time() >= LIFE_TICKS;
        });
        if (WORLD.values().stream().noneMatch(trace -> trace.canDraw(now))) return;
        boolean custom = ClientVisualShaders.available(ForbiddenVisualShaders.EIKALANDU_EDGE);
        VertexConsumer base = buffers.getBuffer(EnergyGeometry.energyType());
        for (Trace trace : WORLD.values()) trace.draw(base, view, camera, now, false, false, !custom);
        if (custom && WORLD.values().stream().anyMatch(trace -> trace.detail > .55f && trace.canDraw(now))) {
            VertexConsumer highlight = buffers.getBuffer(VisualFxRenderer.material(ForbiddenVisualMaterials.EIKALANDU_EDGE, EnergyGeometry.WHITE));
            for (Trace trace : WORLD.values()) if (trace.detail > .55f) trace.draw(highlight, view, camera, now, false, true, false);
        }
    }

    static void clear() {
        first = null;
        WORLD.clear();
        currentLevel = null;
        cameraEntity = null;
        cameraType = null;
    }

    private static void syncView(ClientLevel level) {
        Minecraft client = Minecraft.getInstance();
        Entity viewer = client.getCameraEntity();
        CameraType type = AncientExecutionCamera.activeFrame() ? CameraType.THIRD_PERSON_BACK : client.options.getCameraType();
        if (currentLevel == level && cameraEntity == viewer && cameraType == type) return;
        clear();
        currentLevel = level;
        cameraEntity = viewer;
        cameraType = type;
    }

    private static double clock(ClientLevel level, float partial) {
        return level.getGameTime() + (double) partial;
    }

    private static boolean hasBlade(AbstractClientPlayer holder, InteractionHand hand) {
        return holder.isAlive() && holder.getItemInHand(hand).getItem() instanceof AncientStanceBlade;
    }

    private static Blade sample(Matrix4f matrix) {
        Vector3f root = matrix.transformPosition(0, ROOT_Y, 0, new Vector3f());
        Vector3f tip = matrix.transformPosition(0, AncientSpellbladeGeometry.TIP_Y, 0, new Vector3f());
        Vector3f side = matrix.transformDirection(BLADE_HALF_WIDTH, 0, 0, new Vector3f());
        return root.isFinite() && tip.isFinite() && side.isFinite() ? new Blade(vector(root), vector(tip), vector(side)) : null;
    }

    private static Vec3 vector(Vector3f vector) {
        return new Vec3(vector.x, vector.y, vector.z);
    }

    private record Pending(Matrix4f matrix, double time, Motion motion, float detail, CutReplay replay) { }

    private record Blade(Vec3 root, Vec3 tip, Vec3 side) {
        Blade move(Vec3 shift) {
            return new Blade(root.add(shift), tip.add(shift), side);
        }

        double distanceTo(Blade other) {
            return Math.sqrt(Math.max(root.distanceToSqr(other.root), tip.distanceToSqr(other.tip)));
        }
    }

    private record Sample(Blade blade, double time, float strength, Motion motion) { }

    private static final class Trace {
        private final AbstractClientPlayer holder;
        private final InteractionHand hand;
        private final HumanoidArm dominantArm;
        private final List<Sample> samples = new ArrayList<>(SAMPLE_LIMIT + 1);
        private Sample previous;
        private Sample reference;
        private double contactAt = Double.NEGATIVE_INFINITY;
        private Vec3 lastHolderPosition;
        private Pending pending;
        private double safeSince = Double.NEGATIVE_INFINITY;
        private float detail;
        /** Tip arc length already trimmed from the tail; pins rune cells in place as the wake ages. */
        private double runeOrigin;

        Trace(AbstractClientPlayer holder, InteractionHand hand) {
            this.holder = holder;
            this.hand = hand;
            dominantArm = holder.getMainArm();
        }

        boolean matches(AbstractClientPlayer holder, InteractionHand hand) {
            return this.holder == holder && this.hand == hand && dominantArm == holder.getMainArm() && hasBlade(holder, hand);
        }

        boolean canDraw(double now) {
            return samples.size() >= 2 || contactStrength(now) > 0;
        }

        private float contactStrength(double now) {
            if (previous == null || previous.motion() != Motion.THRUST_CONTACT || now < contactAt) return 0;
            float left = clamp(1 - (now - contactAt) / CONTACT_TICKS);
            return left * left;
        }

        void prune(double now) {
            if (samples.removeIf(sample -> sample.time() > now)) runeOrigin = 0;
            while (!samples.isEmpty() && now - samples.get(0).time() >= LIFE_TICKS) dropOldest();
        }

        /** Trims the tail while keeping the inscription's travel coordinate fixed on the remaining wake. */
        private void dropOldest() {
            if (samples.size() > 1) runeOrigin += samples.get(0).blade().tip().distanceTo(samples.get(1).blade().tip());
            samples.remove(0);
        }

        /** Tip arc length at each sample; unlike ribbon centres it does not change as the wake fades. */
        private double[] pinnedTravel() {
            double[] along = new double[samples.size()];
            along[0] = runeOrigin;
            for (int i = 1; i < along.length; i++)
                along[i] = along[i - 1] + samples.get(i).blade().tip().distanceTo(samples.get(i - 1).blade().tip());
            return along;
        }

        void capture(Blade blade, Vec3 holderPosition, double now, Motion motion, float detail) {
            this.detail = detail;
            if (blade == null || detail <= 0 || !Double.isFinite(now)) {
                samples.clear();
                previous = reference = null;
                contactAt = Double.NEGATIVE_INFINITY;
                return;
            }
            Sample current = new Sample(blade, now, 0, motion);
            Sample last = previous;
            previous = current;
            Vec3 lastPosition = lastHolderPosition;
            lastHolderPosition = holderPosition;
            boolean discontinuity = last == null || now < last.time() || lastPosition.distanceToSqr(holderPosition) > 1.44
                    || blade.root().distanceToSqr(last.blade().root()) > 4.0;
            if (discontinuity || now - last.time() > MAX_SAMPLE_GAP_TICKS) {
                if (discontinuity) safeSince = now;
                samples.clear();
                contactAt = Double.NEGATIVE_INFINITY;
                reference = current;
                return;
            }
            if (now == last.time()) return;
            prune(now);
            if (motion == Motion.GUARD) {
                samples.clear();
                reference = current;
                return;
            }
            if (motion == Motion.THRUST_CONTACT) {
                if (last.motion() != motion) contactAt = now;
                reference = current;
                return;
            }
            if (motion == Motion.SETTLE || motion == Motion.IDLE) {
                reference = current;
                return;
            }
            if (motion != last.motion()) {
                // Neither the leading edge nor its afterimage may join two different movements.
                samples.clear();
                // The previous pose can still be gathering momentum in the opposite direction.
                reference = current;
                return;
            }
            double elapsed = now - reference.time();
            if (elapsed < (detail > .55f ? .12 : .26)) return;
            double distance = blade.distanceTo(reference.blade());
            if (distance < .025 || distance / elapsed < .072) {
                if (elapsed > .9) reference = current;
                return;
            }
            Vec3 oldEdge = reference.blade().tip().subtract(reference.blade().root());
            Vec3 newEdge = blade.tip().subtract(blade.root());
            double turn = oldEdge.distanceTo(newEdge) / elapsed;
            float strength = clamp(.23 + distance / elapsed * .22 + turn * .76);
            if (samples.isEmpty()) runeOrigin = 0;
            if (samples.isEmpty() || reference.time() - lastSample().time() > .7) {
                // A new move starts near its first visible position, not at the end of an earlier stroke.
                samples.add(new Sample(reference.blade(), reference.time(), 0, motion));
            }
            Sample marked = new Sample(blade, now, strength, motion);
            samples.add(marked);
            reference = marked;
            while (samples.size() > SAMPLE_LIMIT) dropOldest();
        }

        void replayCut(double now, CutReplay replay, Matrix4f inverse, Vec3 camera) {
            double from = Math.max(Math.max(now - replay.releaseAgo(), safeSince), now - LIFE_TICKS);
            double to = now - Math.max(0, replay.finishAgo());
            if (to - from <= .025) return;
            // Do not connect frame-dependent chords through the long blade swing. These points are
            // evaluations of the original pose curve in the same current hand render space.
            int segments = Math.min(SAMPLE_LIMIT - 1, (int)Math.ceil((to - from) / (detail > .55f ? .20 : .36)));
            samples.clear();
            runeOrigin = 0;
            Blade last = null;
            double stamp = from;
            for (int i = 0; i <= segments; i++) {
                double t = from + (to - from) * i / segments;
                Matrix4f pose = replay.atAge().apply(now - t);
                Blade current = sample(inverse == null ? pose : new Matrix4f(inverse).mul(pose));
                if (current == null) {
                    samples.clear();
                    return;
                }
                if (inverse != null) current = current.move(camera);
                float strength = 0;
                if (last != null) {
                    double interval = t - stamp;
                    double speed = current.distanceTo(last) / interval;
                    double turn = last.tip().subtract(last.root()).distanceTo(current.tip().subtract(current.root())) / interval;
                    strength = clamp(speed * .62 + turn * .61);
                }
                samples.add(new Sample(current, t, strength, Motion.CUT));
                last = current;
                stamp = t;
            }
        }

        private Sample lastSample() {
            return samples.get(samples.size() - 1);
        }

        void draw(VertexConsumer buffer, Matrix4f pose, Vec3 camera, double now, boolean firstPerson, boolean accent, boolean softened) {
            if (samples.size() >= 2) {
                int segments = samples.size() - 1;
                if (lastSample().motion() == Motion.THRUST) {
                    PathRibbon.emit(buffer, pose, segments, 1, 1.25, t ->
                            thrustWake(samples.get((int)Math.round(t * segments)), camera, now, firstPerson, accent));
                } else {
                    drawSweep(buffer, pose, camera, now, firstPerson, accent, softened);
                }
            }
            float contact = contactStrength(now);
            if (contact > 0) drawContact(buffer, pose, camera, previous.blade(), contact, accent);
        }
        private void drawSweep(VertexConsumer buffer, Matrix4f pose, Vec3 camera, double now,
                               boolean firstPerson, boolean accent, boolean softened) {
            int samplesSpan = samples.size() - 1;
            SweepSection[] raw = new SweepSection[samplesSpan + 1];
            for (int i = 0; i <= samplesSpan; i++) {
                raw[i] = wake(samples.get(i), camera, now, firstPerson);
            }
            // Straight chords between captured poses read as hard-edged plates; resample along a spline.
            int segments = Math.min(64, samplesSpan * SMOOTH_STEPS);
            SweepSection[] arc = new SweepSection[segments + 1];
            for (int i = 0; i <= segments; i++) arc[i] = sweepAt(raw, (double) i / segments);
            if (accent) {
                PathRibbon.emit(buffer, pose, segments, 1, 1.85, t -> arc[(int)Math.round(t * segments)].accent());
                // A hairline riding the cutting edge gives the wake one bright, readable spine.
                PathRibbon.emit(buffer, pose, segments, 1, 2.6, t -> arc[(int)Math.round(t * segments)].hairline());
                return;
            }
            // Connect the cutting edge to two raised bevels. Lower detail keeps one complete bevel.
            for (int face = 0; face < (detail > .55f ? 2 : 1); face++) {
                boolean front = face == 0;
                for (int strip = 0; strip < 3; strip++) {
                    int band = strip;
                    PathRibbon.emit(buffer, pose, segments, 1, 1.85, t ->
                            arc[(int)Math.round(t * segments)].strip(band, front, softened));
                }
            }
            // Runes are real quads in the base pass, so shader packs that block custom programs still show them.
            if (detail > .3f) drawRunes(buffer, pose, raw, pinnedTravel());
        }
    }

    private record SweepSection(Vec3 inner, Vec3 shoulder, Vec3 bevel, Vec3 edge,
                                Vec3 lift, float alpha, boolean execute) {
        private PathRibbon.Section strip(int band, boolean front, boolean softened) {
            Vec3 crest = front ? shoulder.add(lift) : shoulder.subtract(lift);
            Vec3 lip = front ? bevel.add(lift.scale(.26)) : bevel.subtract(lift.scale(.26));
            float a = front ? alpha : alpha * (softened ? .19f : .40f);
            int lipColor = softened ? PURPLE : LILAC;
            int edgeColor = softened ? FALLBACK_EDGE : (execute ? PEARL : front ? CUT_EDGE : LILAC);
            float lipAlpha = a * (softened ? .68f : .84f);
            return switch (band) {
                case 0 -> new PathRibbon.Section(new PathRibbon.Edge(inner, INK, 0),
                        new PathRibbon.Edge(crest, front ? PURPLE : INK, a * .75f));
                case 1 -> new PathRibbon.Section(new PathRibbon.Edge(crest, front ? PURPLE : INK, a * .75f),
                        new PathRibbon.Edge(lip, lipColor, lipAlpha));
                default -> new PathRibbon.Section(new PathRibbon.Edge(lip, lipColor, lipAlpha),
                        new PathRibbon.Edge(edge, edgeColor, softened ? a * .77f : a));
            };
        }

        private PathRibbon.Section accent() {
            return new PathRibbon.Section(new PathRibbon.Edge(inner.lerp(shoulder, .6).add(lift.scale(.68)), PURPLE, alpha * .24f),
                    new PathRibbon.Edge(bevel.add(lift.scale(.36)), PEARL, alpha * .60f));
        }

        private PathRibbon.Section hairline() {
            Vec3 from = bevel.lerp(edge, .55).add(lift.scale(.12));
            return new PathRibbon.Section(new PathRibbon.Edge(from, CUT_EDGE, alpha * .35f),
                    new PathRibbon.Edge(edge, PEARL, alpha * (execute ? .95f : .80f)));
        }
    }

    private static final int SMOOTH_STEPS = 4;
    /** Rune cells per block of tip travel; one cell holds one 5x7 pixel glyph. */
    private static final double RUNES_PER_BLOCK = 2.2;
    private static final int RUNE_LIMIT = 24;
    /** Branch strokes around a central stem on a 5x7 grid: x runs with the swing, y toward the hilt. */
    private static final float[][] RUNE_STROKES = {
            {2, 6, 4, 4}, {2, 6, 0, 4}, {2, 3, 4, 5}, {2, 3, 0, 5},
            {2, 3, 4, 1}, {2, 3, 0, 1}, {4, 0, 4, 6}, {0, 4, 4, 2}};

    /** Inverse of the pinned travel: the sweep parameter at which the tip has covered {@code x} blocks. */
    private static double travelToT(double[] along, double x) {
        int n = along.length - 1;
        for (int i = 0; i < n; i++) {
            if (x <= along[i + 1] || i == n - 1) {
                double span = along[i + 1] - along[i];
                double f = span > 1e-9 ? (x - along[i]) / span : 0;
                return (i + Math.max(0, Math.min(1, f))) / n;
            }
        }
        return 0;
    }

    /** Stamps one carved stave per travel cell; cells are pinned, so glyphs hold still while the wake fades. */
    private static void drawRunes(VertexConsumer buffer, Matrix4f pose, SweepSection[] raw, double[] along) {
        double first = along[0] * RUNES_PER_BLOCK, last = along[along.length - 1] * RUNES_PER_BLOCK;
        int drawn = 0;
        for (long cell = (long) Math.ceil(first - .5); cell + .5 <= last && drawn < RUNE_LIMIT; cell++) {
            double t = travelToT(along, (cell + .5) / RUNES_PER_BLOCK);
            SweepSection here = sweepAt(raw, t);
            float alpha = here.alpha() * .95f;
            if (alpha < .04f) continue;
            Vec3 radial = here.inner().subtract(here.edge());
            Vec3 motion = sweepAt(raw, Math.min(1, t + .03)).edge().subtract(sweepAt(raw, Math.max(0, t - .03)).edge());
            double reach = radial.length();
            if (reach < 1e-4) continue;
            Vec3 up = radial.scale(1 / reach);
            Vec3 sweep = motion.subtract(up.scale(motion.dot(up)));
            if (sweep.lengthSqr() < 1e-10) continue;
            Vec3 across = sweep.normalize();
            double pixel = Math.min(.30, reach * .48) / 7;
            Vec3 origin = here.edge().add(radial.scale(.36)).add(here.lift().scale(.55)).subtract(across.scale(pixel * 2));
            stampRune(buffer, pose, origin, across, up, pixel, cell, alpha);
            drawn++;
        }
    }

    /**
     * Stamps one carved stave on the 5x7 grid at {@code origin}: x runs along {@code across}, y along {@code up}.
     * The glyph depends only on {@code cell}. Shared with the detached blade wave.
     */
    static void stampRune(VertexConsumer buffer, Matrix4f pose, Vec3 origin, Vec3 across, Vec3 up, double pixel,
                          long cell, float alpha) {
        long hash = cell * 0x9E3779B97F4A7C15L;
        hash ^= hash >>> 29;
        hash *= 0xBF58476D1CE4E5B9L;
        hash ^= hash >>> 32;
        stroke(buffer, pose, origin, across, up, pixel, 2, 0, 2, 6, alpha);
        boolean branched = false;
        for (int k = 0; k < RUNE_STROKES.length; k++) {
            if ((hash >>> (k * 3) & 7) < 3) {
                float[] s = RUNE_STROKES[k];
                stroke(buffer, pose, origin, across, up, pixel, s[0], s[1], s[2], s[3], alpha);
                branched = true;
            }
        }
        if (!branched) {
            float[] s = RUNE_STROKES[(int) (hash >>> 40 & 7)];
            stroke(buffer, pose, origin, across, up, pixel, s[0], s[1], s[2], s[3], alpha);
        }
    }

    private static void stroke(VertexConsumer buffer, Matrix4f pose, Vec3 origin, Vec3 across, Vec3 up, double pixel,
                               float x0, float y0, float x1, float y1, float alpha) {
        double dx = x1 - x0, dy = y1 - y0, length = Math.sqrt(dx * dx + dy * dy);
        double ux = dx / length, uy = dy / length, half = .5;
        // Square caps of half a glyph pixel let crossing strokes meet without gaps.
        Vec3 a = grid(origin, across, up, pixel, x0 - ux * half, y0 - uy * half);
        Vec3 b = grid(origin, across, up, pixel, x1 + ux * half, y1 + uy * half);
        Vec3 side = across.scale(-uy * half * pixel).add(up.scale(ux * half * pixel));
        corner(buffer, pose, a.subtract(side), 0, 0, alpha);
        corner(buffer, pose, a.add(side), 0, 1, alpha);
        corner(buffer, pose, b.add(side), 1, 1, alpha);
        corner(buffer, pose, b.subtract(side), 1, 0, alpha);
    }

    private static Vec3 grid(Vec3 origin, Vec3 across, Vec3 up, double pixel, double x, double y) {
        return origin.add(across.scale(x * pixel)).add(up.scale(y * pixel));
    }

    private static void corner(VertexConsumer buffer, Matrix4f pose, Vec3 p, float u, float v, float alpha) {
        EnergyGeometry.vertex(buffer, pose, (float) p.x, (float) p.y, (float) p.z, u, v,
                (PEARL >> 16 & 255) / 255f, (PEARL >> 8 & 255) / 255f, (PEARL & 255) / 255f, alpha);
    }

    /** Uniform Catmull-Rom through the captured sections; endpoints are clamped. */
    private static SweepSection sweepAt(SweepSection[] arc, double t) {
        double x = t * (arc.length - 1);
        int i = Math.max(0, Math.min(arc.length - 2, (int) Math.floor(x)));
        double u = Math.max(0, Math.min(1, x - i));
        SweepSection a = arc[Math.max(0, i - 1)], b = arc[i], c = arc[i + 1], d = arc[Math.min(arc.length - 1, i + 2)];
        return new SweepSection(spline(a.inner(), b.inner(), c.inner(), d.inner(), u),
                spline(a.shoulder(), b.shoulder(), c.shoulder(), d.shoulder(), u),
                spline(a.bevel(), b.bevel(), c.bevel(), d.bevel(), u),
                spline(a.edge(), b.edge(), c.edge(), d.edge(), u),
                spline(a.lift(), b.lift(), c.lift(), d.lift(), u),
                (float) (b.alpha() + (c.alpha() - b.alpha()) * u), u < .5 ? b.execute() : c.execute());
    }

    private static Vec3 spline(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, double t) {
        double t2 = t * t, t3 = t2 * t;
        return p1.scale(2).add(p2.subtract(p0).scale(t))
                .add(p0.scale(2).subtract(p1.scale(5)).add(p2.scale(4)).subtract(p3).scale(t2))
                .add(p3.subtract(p0).add(p1.scale(3)).subtract(p2.scale(3)).scale(t3)).scale(.5);
    }

    private static SweepSection wake(Sample sample, Vec3 camera, double now, boolean firstPerson) {
        Blade blade = sample.blade();
        float fade = fade(now - sample.time());
        boolean execute = sample.motion() == Motion.EXECUTION;
        // A narrow wake hugging the edge keeps the thin blade's line; a wide band reads as a disc head-on.
        double band = (execute ? .52 : .46) * (.34 + .66 * fade) * (.22 + .78 * sample.strength());
        Vec3 edge = blade.tip().subtract(camera);
        Vec3 radial = blade.root().subtract(blade.tip());
        Vec3 lift = radial.cross(blade.side()).normalize()
                .scale(radial.length() * (execute ? .112 : .100) * fade * sample.strength());
        float alpha = fade * sample.strength() * (firstPerson ? .75f : .86f);
        return new SweepSection(edge.add(radial.scale(band)), edge.add(radial.scale(band * .46)),
                edge.add(radial.scale(band * .086)), edge, lift, alpha, execute);
    }

    private static PathRibbon.Section thrustWake(Sample sample, Vec3 camera, double now, boolean firstPerson, boolean accent) {
        Blade blade = sample.blade();
        float fade = fade((now - sample.time()) * 2.3);
        Vec3 width = blade.side().scale(.24 * fade * (accent ? .45 : 1));
        Vec3 center = blade.tip().lerp(blade.root(), .025).subtract(camera);
        float alpha = fade * sample.strength() * (firstPerson ? .33f : .46f) * (accent ? .65f : 1);
        return new PathRibbon.Section(new PathRibbon.Edge(center.subtract(width), PURPLE, alpha * .25f),
                new PathRibbon.Edge(center.add(width), accent ? PEARL : LILAC, alpha));
    }

    /** Two parallel-to-blade views of the same tiny point of light, depth tested like the rest of the sword. */
    private static void drawContact(VertexConsumer buffer, Matrix4f pose, Vec3 camera, Blade blade,
                                    float pulse, boolean accent) {
        Vec3 axis = blade.tip().subtract(blade.root()).normalize();
        Vec3 center = blade.tip().subtract(camera);
        Vec3 edge = blade.side().normalize();
        double scale = accent ? .58 : 1;
        for (int plane = 0; plane < 2; plane++) {
            Vec3 cross = (plane == 0 ? edge : axis.cross(edge)).scale(.042 * scale);
            PathRibbon.emit(buffer, pose, 4, 1, 0, t -> {
                double envelope = Math.max(0, 1 - Math.abs(2 * t - 1));
                Vec3 at = center.add(axis.scale((t - .5) * .18 * scale));
                Vec3 width = cross.scale(envelope * (.35 + .65 * pulse));
                float alpha = pulse * (float)envelope;
                return new PathRibbon.Section(new PathRibbon.Edge(at.subtract(width), PURPLE, alpha * .5f),
                        new PathRibbon.Edge(at.add(width), accent ? PEARL : LILAC, alpha));
            });
        }
    }

    private static float fade(double elapsed) {
        float fraction = clamp(1 - elapsed / LIFE_TICKS);
        return fraction * fraction;
    }

    private static float clamp(double value) {
        return (float) Math.max(0, Math.min(1, value));
    }
}
