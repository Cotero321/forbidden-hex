package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFieldBrush.side;

/** The server confirms the impact and each aftershock. Only the descent is interpolated. */
final class AncientMeteorVisual implements AncientFxDirector.Effect {
    private static final int DESCENT_TICKS = 20;
    private static final int CONTACT_WAIT = 2;
    private static final int IMPACT_TICKS = 11;
    private static final int AFTERSHOCK_TICKS = 8;
    private static final int AFTERSHOCK_INTERVAL = 20;
    private static final int AFTERSHOCK_COUNT = 4;
    private static final int EMBER = 0xc76845;
    private static final int HOT = 0xffa052;
    private static final int CORE = 0xffe3ac;
    private static final int[] BASALT = {0x604b44, 0x79594a, 0x69534a, 0x564541, 0x805e4c, 0x6f5144, 0x55443d};
    private static final Vec3 LIGHT = new Vec3(-.62, .74, -.27).normalize();
    private static final float[][] ROCK_WIDTH = {
            {.43f, .58f, .47f, .56f, .33f, .49f, .55f},
            {.66f, .74f, .57f, .69f, .63f, .71f, .62f},
            {.51f, .59f, .46f, .49f, .48f, .38f, .56f}
    };
    private static final float[][] ROCK_DEPTH = {
            {-.43f, -.56f, -.63f, -.44f, -.55f, -.51f, -.61f},
            {-.08f, .05f, -.14f, .18f, .11f, -.03f, .14f},
            {.46f, .38f, .47f, .40f, .59f, .37f, .43f}
    };

    private AncientSpellFx beat, pending;
    private Surface surface;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        if (next.phase() == AncientSpellFx.Phase.STOP || next.phase() == AncientSpellFx.Phase.END) {
            if (next.phase() == AncientSpellFx.Phase.END && isLastAftershock(pending != null ? pending : beat)) return;
            beat = pending = null;
            surface = null;
            return;
        }
        Cue cue = Cue.from(next.flags());
        switch (next.phase()) {
            case BEGIN, UPDATE -> {
                if (cue != Cue.FIELD || spellAge(next) >= next.p1() || next.p1() <= 0 || next.p0() <= 0) return;
            }
            case PULSE -> {
                int sinceImpact = spellAge(next) - (int) next.p1();
                if (cue != Cue.FIELD_PULSE || next.p0() <= 0 || next.p1() <= 0 || sinceImpact < 0
                        || sinceImpact > AFTERSHOCK_INTERVAL * AFTERSHOCK_COUNT
                        || sinceImpact % AFTERSHOCK_INTERVAL != 0) return;
            }
            default -> { return; }
        }
        advance(level);
        if (next.p0() > 5 || beat != null && next.worldTick() <= beat.worldTick() || pending != null) return;
        // Adjacent beats are twenty ticks apart. Early delivery must not erase the previous pose.
        if (next.worldTick() > level.getGameTime() + AFTERSHOCK_INTERVAL) return;
        pending = next;
        advance(level);
    }

    private void advance(ClientLevel level) {
        if (pending == null || pending.worldTick() > level.getGameTime()) return;
        beat = pending;
        pending = null;
        refreshSurface(level);
    }

    @Override
    public boolean fadeOnStop() {
        // onEvent has already cleared cancelled beats and all non-final ENDs.
        return beat != null || pending != null;
    }

    @Override
    public boolean tick(ClientLevel level) {
        advance(level);
        if (beat == null || level.getGameTime() - beat.worldTick() >= duration()) return pending != null;
        if (surface == null || beat.phase() != AncientSpellFx.Phase.PULSE && level.getGameTime() - surface.sampledAt >= 10)
            refreshSurface(level);
        return true;
    }

    private void refreshSurface(ClientLevel level) {
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, beat.nearest(camera));
        surface = detail <= 0 ? null : Surface.sample(level, beat.a(), beat.meteorSurface(), radius(), detail);
    }

    private float radius() {
        return beat.p0() * (beat.meteorSurface() == Direction.UP ? 1f : .44f);
    }

    private static boolean isLastAftershock(AncientSpellFx beat) {
        return beat != null && beat.phase() == AncientSpellFx.Phase.PULSE
                && spellAge(beat) == (int) beat.p1() + AFTERSHOCK_INTERVAL * AFTERSHOCK_COUNT;
    }

    private static int spellAge(AncientSpellFx event) {
        return event.flags() & 0xffff;
    }

    private boolean firstImpact() {
        return spellAge(beat) == (int) beat.p1();
    }

    private float duration() {
        // An early UPDATE must not advance the deadline. Hold the last pose briefly for a late PULSE.
        if (beat.phase() != AncientSpellFx.Phase.PULSE) return beat.p1() - spellAge(beat) + CONTACT_WAIT;
        return firstImpact() ? IMPACT_TICKS : AFTERSHOCK_TICKS;
    }

    @Override
    public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (beat == null || surface == null) return;
        float elapsed = level.getGameTime() - beat.worldTick() + frame.partialTick();
        if (elapsed < 0 || elapsed >= duration()) return;
        Vec3 camera = frame.camera().getPosition();
        Vec3 anchor = beat.a();
        float detail = ClientVisualBudget.detailScale(level, beat.nearest(camera));
        if (detail <= 0) return;
        float radius = radius();

        // AncientFxDirector already scopes the pose for each effect.
        PoseStack pose = frame.poseStack();
        pose.translate(anchor.x - camera.x, anchor.y - camera.y, anchor.z - camera.z);
        var brush = new AncientFieldBrush(pose, buffers, EMBER, detail, frame.camera().rotation());
        int seed = beat.instance();
        if (beat.phase() == AncientSpellFx.Phase.PULSE) {
            if (firstImpact()) impact(brush, surface, radius, elapsed, seed);
            else if (surface.grounded()) aftershock(brush, surface, radius, elapsed);
            else breakup(brush, surface, seed, 0, elapsed * 2 + 2);
            return;
        }
        float age = spellAge(beat) + elapsed;
        float progress = Mth.clamp((age - beat.p1() + DESCENT_TICKS) / DESCENT_TICKS, 0f, 1f);
        if (surface.grounded()) warning(brush, surface, radius, age, progress);
        if (progress > 0) falling(brush, beat.b().subtract(anchor), surface.normal, progress, seed);
    }

    private static void warning(AncientFieldBrush brush, Surface surface, float radius, float age, float progress) {
        float reveal = .35f + .65f * FxEnvelope.smooth(age / 14f);
        float emphasis = FxEnvelope.smooth(progress);
        surface.band(brush, radius, .13f + .04f * emphasis, 0, 1, EMBER, reveal * (.68f + .21f * emphasis));
        surface.band(brush, radius * .76f, .080f, 1, 2, EMBER, reveal * .44f);
        surface.band(brush, radius * .29f, .075f + .04f * emphasis, 2, 0, HOT, reveal * (.53f + .34f * emphasis));
    }

    private static void falling(AncientFieldBrush brush, Vec3 launch, Vec3 normal, float progress, int seed) {
        if (launch.lengthSqr() < 1e-5) return;
        Vec3 axis = launch.normalize();
        float show = FxEnvelope.smooth(progress * 9f + .18f);
        // Get the body into the normal aiming view early, then accelerate into the surface.
        float p = 1f - progress;
        double remaining = p * (1.0 - .37 * Math.sin(Math.PI * progress)) * (.92 + .08 * p);
        float scale = 1.36f + .36f * show;
        Vec3 center = launch.scale(remaining).add(normal.scale(.73 * scale * FxEnvelope.smooth(progress * 2f)));
        Vec3 cross = side(axis);
        Vec3 up = axis.cross(cross);
        Vec3 root = center.add(axis.scale(.34 * scale));
        wake(brush, root, axis, cross, up, progress, show);
        rock(brush, center, axis, cross, up, scale, seed * .73 + progress * 2.35, show);
    }

    private static void wake(AncientFieldBrush brush, Vec3 root, Vec3 axis, Vec3 side, Vec3 up,
                             float progress, float alpha) {
        float length = 2f + 3.1f * FxEnvelope.smooth(progress * 5f);
        int steps = brush.detail > .5f ? 6 : 4;
        Vec3 previous = root;
        for (int i = 1; i <= steps; i++) {
            float u = (i - 1f) / steps, v = i / (float) steps;
            Vec3 next = root.add(axis.scale(length * v)).add(side.scale(.31 * v * v * Math.sin(progress * 31 - 7 * v)))
                    .add(up.scale(.21 * v * v * Math.cos(progress * 24 - 5 * v)));
            brush.glowTube(previous, next, .60f * (1 - u) + .014f, .60f * (1 - v) + .014f,
                    i < 3 ? HOT : EMBER, alpha * (.65f - .56f * u));
            if (i <= steps / 2) brush.glowTube(previous, next, .18f * (1 - u), .18f * (1 - v),
                    CORE, alpha * (.83f - u));
            previous = next;
        }
    }

    private static void impact(AncientFieldBrush brush, Surface surface, float radius, float t, int seed) {
        float fade = 1f - FxEnvelope.smooth((t - 1f) / (IMPACT_TICKS - 1f));
        float p = t / IMPACT_TICKS;
        float reach = radius * (1 - .78f * (1 - p) * (1 - p));
        if (surface.grounded()) {
            surface.band(brush, reach, .26f + .09f * (1f - fade), 0, -1, HOT, fade * .97f);
            surface.band(brush, reach * .91f, .096f, 2, 1, CORE, fade * .76f);
        }
        breakup(brush, surface, seed, reach, t);
        debris(brush, surface, seed, t);
    }

    /** Fractured dome flattens as its rim opens. Only the seams depend on the sampled ground. */
    private static void breakup(AncientFieldBrush brush, Surface surface, int seed, float reach, float t) {
        if (t >= 9 || !surface.grounded() && t >= 5.5f) return;
        float open = 1 - FxEnvelope.smooth(t / 5.5f);
        float heat = 1 - FxEnvelope.smooth((t - 1) / 8);
        int count = brush.detail > .5f ? 12 : 6;
        Vec3 normal = surface.normal, center = surface.center;
        Vec3 crest = center.add(normal.scale(.12 + .87 * open));
        var out = brush.buffers.getBuffer(EnergyGeometry.energyType());
        Matrix4f m = brush.pose.last().pose();
        for (int i = 0; i < count; i++) {
            double angle = (i + .14 * Math.sin(i * 11.)) * 2 * Math.PI / count + seed * .91;
            Vec3 dir = surface.radial(angle), side = normal.cross(dir);
            double variation = .5 + .5 * Math.sin(i * 7.31 + seed);
            if (open > 0) {
                Vec3 base = center.add(dir.scale(.88 + .67 * (1 - open)));
                Vec3 span = side.scale(2.48 / count);
                Vec3 tip = base.add(dir.scale(.38 + .20 * t + variation * .69))
                        .add(normal.scale(open * (.46 + 1.12 * variation)));
                vertex(out, m, crest, CORE, .90f * open);
                vertex(out, m, base.subtract(span), HOT, .81f * open);
                vertex(out, m, tip, EMBER, .24f * open);
                vertex(out, m, base.add(span), HOT, .74f * open);
                if (i % 2 == 0 || brush.detail > .72f) {
                    Vec3 edge = base.add(normal.scale(.06));
                    strip(brush, edge, tip, side, .09f * open, .009f, CORE, open * .88f);
                }
            }
            if (!surface.grounded()) continue;
            int n = surface.supported.length;
            int index = Math.floorMod((int) Math.round(angle * n / (2 * Math.PI)), n);
            double end = Math.min(reach * (.56 + variation * .36), surface.supported[index] - .10);
            if (end <= .53) continue;
            Vec3 at = center.add(dir.scale(.26));
            Vec3 bend = center.add(dir.scale(end * .61)).add(side.scale(.11 * Math.sin(i * 3.6)));
            Vec3 point = center.add(dir.scale(end));
            strip(brush, at, bend, normal, .11f, .047f, HOT, heat * .81f);
            strip(brush, bend, point, normal, .047f, .008f, EMBER, heat * .85f);
        }
    }

    private static void aftershock(AncientFieldBrush brush, Surface surface, float radius, float t) {
        float v = t / AFTERSHOCK_TICKS;
        float fade = (1f - FxEnvelope.smooth(v)) * (.8f + .2f * FxEnvelope.smooth(t));
        float reach = radius * (.19f + .81f * (1f - (1f - v) * (1f - v)));
        surface.band(brush, reach, .18f, 1, -1, 0xe58247, fade * .91f);
        surface.band(brush, reach * .93f, .084f, 1, 0, HOT, fade * .64f);
    }

    private static void debris(AncientFieldBrush brush, Surface surface, int seed, float t) {
        int count = brush.detail > .72f ? 8 : brush.detail > .5f ? 6 : 3;
        for (int i = 0; i < count; i++) {
            double angle = 2 * Math.PI * i / count + seed * .37 + .18 * Math.sin(i * 7.0);
            Vec3 tangent = surface.radial(angle);
            float age = Math.max(0, t - (i % 3) * .22f);
            double lift = age * (.32 + (i % 4) * .057) - .055 * age * age;
            if (lift < 0 || t >= 8f) continue;
            Vec3 center = surface.center.add(tangent.scale(.44 + age * (.26 + (i % 4) * .060)))
                    .add(surface.normal.scale(.14 + lift));
            Vec3 axis = tangent.scale(.65).add(surface.normal.scale(.75)).normalize();
            Vec3 across = side(axis);
            float fade = 1f - FxEnvelope.smooth((t - 3.8f) / 4.2f);
            chip(brush, center, axis, across, axis.cross(across),
                    .16f + (i % 4) * .047f, i * 2.3 + age * .55, fade);
        }
        float dust = FxEnvelope.smooth(t / 1.1f) * (1f - FxEnvelope.smooth((t - 1.5f) / 5.5f));
        if (!surface.grounded() || dust <= 0 || brush.detail <= .5f) return;
        for (int i = 0; i < count; i++) {
            Vec3 tangent = surface.radial(i * 2.399963 + seed * .7);
            Vec3 center = surface.center.add(tangent.scale(.37 + t * (.14 + (i % 3) * .065)))
                    .add(surface.normal.scale(.05 + .052 * t));
            brush.glowTube(center, center.add(tangent.scale(.44 + .06 * t)), .12f + .022f * t,
                    .055f, 0xc8774a, dust * (.18f + (i % 3) * .048f));
        }
    }

    private static void chip(AncientFieldBrush brush, Vec3 center, Vec3 axis, Vec3 side, Vec3 up,
                             float scale, double roll, float alpha) {
        var stone = brush.buffers.getBuffer(EnergyRenderTypes.volume(false));
        Vec3 p = center.add(axis.scale(.90 * scale));
        Vec3 q = center.subtract(axis.scale(.56 * scale)).add(side.scale(.15 * scale));
        Vec3 first = center.add(side.scale(.6 * scale * Math.cos(roll))).add(up.scale(.6 * scale * Math.sin(roll)));
        Vec3 a = first;
        for (int i = 1; i <= 5; i++) {
            double angle = roll + i * (2 * Math.PI / 5);
            double r = ROCK_WIDTH[1][i] * scale;
            Vec3 b = i == 5 ? first : center.add(side.scale(r * Math.cos(angle))).add(up.scale(r * Math.sin(angle)));
            facet(brush.pose, stone, center, a, b, p, BASALT[i], alpha);
            facet(brush.pose, stone, center, b, a, q, BASALT[i - 1], alpha);
            a = b;
        }
    }

    private static void rock(AncientFieldBrush brush, Vec3 center, Vec3 axis, Vec3 side, Vec3 up,
                             float scale, double roll, float alpha) {
        if (alpha <= 0) return;
        int sides = BASALT.length;
        Vec3[][] rings = new Vec3[3][sides];
        for (int row = 0; row < rings.length; row++) {
            for (int i = 0; i < sides; i++) {
                double a = roll + i * (2 * Math.PI / sides) + .10 * Math.sin(i * 7.8) + row * .13;
                Vec3 radial = side.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
                rings[row][i] = center.add(radial.scale(ROCK_WIDTH[row][i] * scale))
                        .add(axis.scale(ROCK_DEPTH[row][i] * scale));
            }
        }
        var stone = brush.buffers.getBuffer(EnergyRenderTypes.volume(false));
        Vec3 nose = center.add(axis.scale(-.76 * scale)).add(up.scale(.14 * scale));
        Vec3 rear = center.add(axis.scale(.61 * scale)).subtract(side.scale(.10 * scale));
        for (int i = 0; i < sides; i++) {
            int j = (i + 1) % sides;
            facet(brush.pose, stone, center, nose, rings[0][j], rings[0][i], BASALT[j], alpha);
            for (int row = 0; row < 2; row++) {
                facet(brush.pose, stone, center, rings[row][i], rings[row][j], rings[row + 1][i], BASALT[i], alpha);
                facet(brush.pose, stone, center, rings[row][j], rings[row + 1][j], rings[row + 1][i],
                        BASALT[(row + i + 2) % sides], alpha);
            }
            facet(brush.pose, stone, center, rear, rings[2][i], rings[2][j], BASALT[i], alpha);
        }
        for (int i = 0; i < sides; i += 2) {
            Vec3 a = rings[0][i], b = rings[0][(i + 1) % sides], c = rings[1][i];
            Vec3 n = outward(center, a, b, c), bias = n.scale(.014);
            Vec3 p = a.lerp(b, .16).lerp(c, .12).add(bias);
            Vec3 q = a.lerp(b, .38).lerp(c, .41).add(bias);
            Vec3 r = a.lerp(b, .25).lerp(c, .83).add(bias);
            strip(brush, p, q, n, .009f * scale, .041f * scale, HOT, alpha * .82f);
            strip(brush, q, r, n, .041f * scale, .006f * scale, i % 4 == 0 ? CORE : HOT, alpha * .93f);
        }
    }

    private static void facet(PoseStack pose, VertexConsumer out, Vec3 center, Vec3 a, Vec3 b, Vec3 c,
                              int rgb, float alpha) {
        Vec3 n = b.subtract(a).cross(c.subtract(a)).normalize();
        if (n.dot(a.subtract(center)) < 0) {
            n = n.scale(-1);
            Vec3 swap = b;
            b = c;
            c = swap;
        }
        double shade = .70 + .42 * Math.max(0, n.dot(LIGHT));
        int color = ((int) ((rgb >> 16 & 255) * shade) << 16)
                | ((int) ((rgb >> 8 & 255) * shade) << 8) | (int) ((rgb & 255) * shade);
        stoneVertex(pose, out, a, n, color, alpha);
        stoneVertex(pose, out, b, n, color, alpha);
        stoneVertex(pose, out, c, n, color, alpha);
        stoneVertex(pose, out, c, n, color, alpha);
    }

    private static void stoneVertex(PoseStack pose, VertexConsumer out, Vec3 p, Vec3 n, int rgb, float alpha) {
        out.vertex(pose.last().pose(), (float) p.x, (float) p.y, (float) p.z)
                .color((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha)
                .uv(.5f, .5f).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                .normal(pose.last().normal(), (float) n.x, (float) n.y, (float) n.z).endVertex();
    }

    private static Vec3 outward(Vec3 center, Vec3 a, Vec3 b, Vec3 c) {
        Vec3 n = b.subtract(a).cross(c.subtract(a)).normalize();
        return n.dot(a.subtract(center)) < 0 ? n.scale(-1) : n;
    }

    private static void strip(AncientFieldBrush brush, Vec3 from, Vec3 to, Vec3 normal, float startWidth,
                              float endWidth, int rgb, float alpha) {
        Vec3 across = to.subtract(from).cross(normal).normalize();
        var out = brush.buffers.getBuffer(EnergyGeometry.energyType());
        Matrix4f m = brush.pose.last().pose();
        vertex(out, m, from.subtract(across.scale(startWidth)), rgb, alpha * .8f);
        vertex(out, m, to.subtract(across.scale(endWidth)), rgb, alpha);
        vertex(out, m, to.add(across.scale(endWidth)), rgb, alpha);
        vertex(out, m, from.add(across.scale(startWidth)), rgb, alpha * .8f);
    }

    private static void vertex(VertexConsumer out, Matrix4f m, Vec3 p, int rgb, float alpha) {
        EnergyGeometry.vertex(out, m, (float) p.x, (float) p.y, (float) p.z, .5f, .5f,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    /** Sample radial support along the confirmed face. Each strip needs support at both ends and its midpoint. */
    private record Surface(Vec3 normal, Vec3 x, Vec3 y, Vec3 center, float[] supported, long sampledAt) {
        private static final byte FLAT = 1, BLOCKED = 2, SHAPED = 3;
        private static final float[] NO_GROUND = new float[0];

        boolean grounded() { return supported.length > 0; }

        static Surface sample(ClientLevel level, Vec3 anchor, Direction face, float radius, float detail) {
            Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());
            Vec3 x = side(normal), y = normal.cross(x);
            Vec3 contact = contact(level, anchor, normal, face);
            // The field still resolves at the original point if the block is removed during the warning.
            if (contact == null) return new Surface(normal, x, y, Vec3.ZERO, NO_GROUND, level.getGameTime());
            int samples = detail > .5f ? 64 : 40;
            float[] reach = new float[samples];
            var surface = new Surface(normal, x, y, contact.subtract(anchor).add(normal.scale(.037)), reach, level.getGameTime());
            int steps = Math.max(1, Mth.ceil(radius / .45f));
            double plane = contact.dot(normal);
            // On a grid face, many spokes share the same two cells. Only partial shapes need individual clips.
            var cells = Math.abs(plane - Math.rint(plane)) < 1e-5 ? new Long2ByteOpenHashMap(100) : null;
            for (int i = 0; i < samples; i++) {
                Vec3 direction = surface.radial(i * 2 * Math.PI / samples);
                for (int j = 1; j <= steps; j++) {
                    float d = radius * j / steps;
                    Vec3 offset = direction.scale(d);
                    byte cell = cells == null ? SHAPED : support(level, cells, contact.add(offset), normal, face);
                    if (cell == BLOCKED) break;
                    if (cell == SHAPED) {
                        Vec3 hit = contact(level, anchor.add(offset), normal, face);
                        if (hit == null || Math.abs(hit.subtract(contact).dot(normal)) > .095) break;
                    }
                    reach[i] = d;
                }
            }
            return surface;
        }

        private static byte support(ClientLevel level, Long2ByteOpenHashMap cells, Vec3 point, Vec3 normal, Direction face) {
            BlockPos block = BlockPos.containing(point.subtract(normal.scale(.01)));
            long key = block.asLong();
            byte value = cells.get(key);
            if (value != 0) return value;
            BlockPos open = block.relative(face);
            if (!level.hasChunkAt(block) || !level.hasChunkAt(open)) value = BLOCKED;
            else {
                var base = level.getBlockState(block);
                var above = level.getBlockState(open);
                if (above.isCollisionShapeFullBlock(level, open)) value = BLOCKED;
                else if (!above.getCollisionShape(level, open).isEmpty()) value = SHAPED;
                else if (base.isCollisionShapeFullBlock(level, block)) value = FLAT;
                else value = base.getCollisionShape(level, block).isEmpty() ? BLOCKED : SHAPED;
            }
            cells.put(key, value);
            return value;
        }

        private static Vec3 contact(ClientLevel level, Vec3 base, Vec3 normal, Direction face) {
            Vec3 from = base.add(normal.scale(.065)), to = base.subtract(normal.scale(.22));
            if (!level.hasChunkAt(BlockPos.containing(from)) || !level.hasChunkAt(BlockPos.containing(to))) return null;
            var hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
            return hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == face ? hit.getLocation() : null;
        }

        Vec3 radial(double angle) {
            return x.scale(Math.cos(angle)).add(y.scale(Math.sin(angle)));
        }

        void band(AncientFieldBrush brush, float radius, float width, int pattern, int gap, int rgb, float alpha) {
            int n = supported.length;
            var out = brush.buffers.getBuffer(EnergyGeometry.energyType());
            Matrix4f m = brush.pose.last().pose();
            float inner = Math.max(0f, radius - width);
            for (int i = 0; i < n; i += 2) {
                int cap = (i + 2) % n;
                if (gap >= 0 && (i / 2 + pattern) % 4 == gap) continue;
                if (Math.min(supported[i + 1], Math.min(supported[i], supported[cap])) + .0001f < radius) continue;
                Vec3 a = radial(i * 2 * Math.PI / n), b = radial(cap * 2 * Math.PI / n);
                float gain = i % 8 < 4 ? alpha : alpha * .74f;
                vertex(out, m, center.add(a.scale(inner)), rgb, gain * .62f);
                vertex(out, m, center.add(a.scale(radius)), rgb, gain);
                vertex(out, m, center.add(b.scale(radius)), rgb, gain);
                vertex(out, m, center.add(b.scale(inner)), rgb, gain * .62f);
            }
        }
    }
}
