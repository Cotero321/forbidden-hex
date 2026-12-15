package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFieldBrush.radial;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFieldBrush.side;

/** Local cloud and electrical afterglow; only LIGHTNING provides the strike endpoint. */
final class AncientThundercloudVisual {
    private static final int VIOLET = 0x8657df;
    private static final int EDGE = 0xc8a5ff;
    private static final int WHITE = 0xf6ebff;
    private static final Vec3 CLOUD = new Vec3(0, 5, 0);
    private static final Vec3 GROUND = new Vec3(0, .05, 0);
    private static final int TRUNK_DEPTH = 4;
    static final int STRIKE_TICKS = 11;
    private static final int MERIDIANS = 32;
    private static final int LATITUDES = 12;
    private static final Lobe[] LOBES = {
            new Lobe(Vec3.ZERO, new Vec3(1.85, .46, 1.28)),
            new Lobe(new Vec3(-1.28, .29, -.22), new Vec3(.98, .65, .90)),
            new Lobe(new Vec3(-.48, .56, .30), new Vec3(.86, .81, .91)),
            new Lobe(new Vec3(.42, .75, -.44), new Vec3(.97, .83, .88)),
            new Lobe(new Vec3(1.25, .32, -.14), new Vec3(.99, .63, .91)),
            new Lobe(new Vec3(.74, .36, .79), new Vec3(.90, .70, .84)),
            new Lobe(new Vec3(-.82, .14, .89), new Vec3(.84, .52, .76))
    };
    private static final CloudPoint[][] SILHOUETTE = buildSilhouette();

    private AncientThundercloudVisual() { }

    static void field(AncientFieldBrush brush, float radius, float age, int seed) {
        // The first round fires at age 1. Subsequent rounds can charge visibly, but no target is known yet.
        float next = 1 + 20 * (float) Math.ceil((age - 1) / 20);
        float charge = next > 141 ? 0 : smooth((age - next + 4) / 4);
        float fade = 1 - smooth((age - 147) / 13);
        if (fade <= 0) return;
        float size = .62f + .38f * smooth(age / 12);
        double rotation = (seed & 255) * .071 + age * .012;
        brush.ring(GROUND, radius, .048f, (.22f + charge * .20f) * fade, EDGE);
        cloudShell(brush, size, age, rotation, fade, charge);
        if (charge > .01f) {
            Vec3 root = CLOUD.add(0, -.21, 0);
            brush.pose.pushPose();
            brush.pose.translate(root.x, root.y, root.z);
            SpellVisualPainter.flatQuad(brush.buffers, brush.pose, SpellVfx.GLOW, brush.facing,
                    .95f * size, .50f * charge * fade, VIOLET);
            brush.pose.popPose();
            Vec3[] arc = {root.add(radial(rotation, .94 * size, .38)),
                    root.add(radial(rotation + .6, .45 * size, -.13)),
                    root.add(radial(rotation + 1.7, .22 * size, -.21)),
                    root.add(radial(rotation + 2.7, .85 * size, .15))};
            bolt(brush, arc, 1, .032f, .92f * charge * fade, EDGE);
        }
    }

    private record CloudPoint(Vec3 position, Vec3 normal) { }

    private record Lobe(Vec3 center, Vec3 radius) {
        double exitDistance(Vec3 direction) {
            Vec3 axis = new Vec3(direction.x / radius.x, direction.y / radius.y, direction.z / radius.z);
            Vec3 offset = new Vec3(center.x / radius.x, center.y / radius.y, center.z / radius.z);
            double aa = axis.lengthSqr();
            double projection = axis.dot(offset);
            double discriminant = projection * projection - aa * (offset.lengthSqr() - 1);
            return discriminant > 0 ? (projection + Math.sqrt(discriminant)) / aa : -1;
        }
    }

    private static CloudPoint[][] buildSilhouette() {
        var mesh = new CloudPoint[LATITUDES + 1][MERIDIANS];
        for (int row = 0; row <= LATITUDES; row++) {
            double latitude = -Math.PI / 2 + row * Math.PI / LATITUDES;
            for (int i = 0; i < MERIDIANS; i++) {
                double angle = i * (Math.PI * 2 / MERIDIANS);
                Vec3 position = surface(angle, latitude);
                Vec3 normal;
                if (row == 0 || row == LATITUDES) normal = new Vec3(0, row == 0 ? -1 : 1, 0);
                else {
                    Vec3 vertical = surface(angle, latitude + .045).subtract(surface(angle, latitude - .045));
                    Vec3 around = surface(angle + .045, latitude).subtract(surface(angle - .045, latitude));
                    normal = vertical.cross(around).normalize();
                }
                mesh[row][i] = new CloudPoint(position, normal);
            }
        }
        return mesh;
    }

    private static Vec3 surface(double angle, double latitude) {
        Vec3 direction = radial(angle, Math.cos(latitude), Math.sin(latitude));
        double distance = 0;
        for (Lobe lobe : LOBES) {
            double exit = lobe.exitDistance(direction);
            double blend = Math.max(.20 - Math.abs(distance - exit), 0);
            distance = Math.max(distance, exit) + blend * blend / .80;
        }
        return direction.scale(distance);
    }

    private static void cloudShell(AncientFieldBrush brush, float size, float age, double rotation, float fade, float charge) {
        int step = brush.detail <= .5f ? 2 : 1;
        var vertices = brush.buffers.getBuffer(EnergyGeometry.energyType());
        brush.pose.pushPose();
        brush.pose.translate(CLOUD.x, CLOUD.y + .13, CLOUD.z);
        brush.pose.mulPose(Axis.YP.rotation((float) rotation));
        var matrix = brush.pose.last().pose();
        for (int row = 0; row < LATITUDES; row += step) {
            for (int i = 0; i < MERIDIANS; i += step) {
                int next = (i + step) % MERIDIANS;
                cloudVertex(vertices, matrix, SILHOUETTE[row][i], size, age, fade, charge);
                cloudVertex(vertices, matrix, SILHOUETTE[row + step][i], size, age, fade, charge);
                cloudVertex(vertices, matrix, SILHOUETTE[row + step][next], size, age, fade, charge);
                cloudVertex(vertices, matrix, SILHOUETTE[row][next], size, age, fade, charge);
            }
        }
        brush.pose.popPose();
    }

    private static void cloudVertex(VertexConsumer vertices, Matrix4f matrix, CloudPoint point,
                                    float size, float age, float fade, float charge) {
        Vec3 p = point.position(), n = point.normal();
        float light = Mth.clamp((float) (.44 + .35 * n.y + .18 * n.z - .15 * n.x), 0, 1);
        float flash = charge * (float) Math.pow(Math.max(0, -n.y), 2.5) * .65f;
        float billow = (float) Math.sin(age * .085 + p.x * 2.8 + p.z * 3.1);
        EnergyGeometry.vertex(vertices, matrix, (float) p.x * size, (float) (p.y + .09 * billow) * size,
                (float) p.z * size, .5f, .5f, .135f + .52f * light + flash * .39f,
                .135f + .48f * light + flash * .16f, .23f + .50f * light + flash * .56f, .96f * fade);
    }

    static final class Strike {
        private final Vec3[] trunk;
        private final Vec3[][] branches;
        private final Vec3[] contact;
        private final List<Vec3[]> spill;

        Strike(ClientLevel level, AncientSpellFx event) {
            Vec3 end = event.b().subtract(event.a());
            var random = new Random(0x7b9e12a56L ^ event.instance());
            trunk = path(Vec3.ZERO, end, TRUNK_DEPTH, Math.min(.84, end.length() * .15), random);
            branches = new Vec3[4][];
            for (int i = 0; i < branches.length; i++) {
                int root = 3 + i * 3;
                double angle = i * 2.4 + random.nextDouble();
                Vec3 from = trunk[root];
                Vec3 to = from.add(radial(angle, .66 + random.nextDouble() * .72, -.4 - random.nextDouble() * .65));
                branches[i] = path(from, to, 2, .24, random);
            }
            var ground = contact(level, event.b(), 2.65);
            if (ground == null) {
                contact = null;
                spill = List.of();
                return;
            }
            Vec3 local = ground.subtract(event.a());
            // Ground connection is subordinate to the strike and only exists for nearby dry support.
            contact = path(end, local, 2, .15, random);
            spill = new ArrayList<>(6);
            for (int ray = 0; ray < 6; ray++) {
                double angle = ray * (Math.PI / 3) + random.nextDouble() * .48;
                double length = .59 + random.nextDouble() * .93;
                var nodes = new ArrayList<Vec3>(4);
                nodes.add(local);
                for (int step = 1; step <= 3; step++) {
                    Vec3 guess = ground.add(radial(angle + (random.nextDouble() - .5) * .52, length * step / 3, 0));
                    var surface = contact(level, guess.add(0, .12, 0), .33);
                    if (surface == null) break;
                    nodes.add(surface.subtract(event.a()));
                }
                if (nodes.size() >= 2) spill.add(nodes.toArray(Vec3[]::new));
            }
        }

        void render(AncientFieldBrush brush, float age) {
            float decay = 1 - smooth((age - .85f) / 8.5f);
            float flicker = 1 - .26f * smooth((age - 1.1f) / 1.1f)
                    + .12f * (1 - smooth(Math.abs(age - 3) / 1.2f));
            float strength = decay * flicker;
            int step = brush.detail > .72f ? 1 : 2;
            bolt(brush, trunk, step, .144f * (.65f + .35f * decay), strength * .58f, VIOLET);
            bolt(brush, trunk, step, .052f, strength, WHITE);
            int branchCount = brush.detail <= .5f ? 1 : brush.detail <= .72f ? 2 : branches.length;
            for (int i = 0; i < branchCount; i++)
                bolt(brush, branches[i], step, .037f, strength * .85f, EDGE);
            if (contact != null) {
                bolt(brush, contact, step, .035f, strength * .72f, EDGE);
                float spread = smooth((age + 1) / 3);
                float groundFade = 1 - smooth((age - 1) / 8);
                int count = Math.min(spill.size(), brush.detail <= .5f ? 2 : brush.detail <= .72f ? 4 : 6);
                for (int i = 0; i < count; i++) creep(brush, spill.get(i), spread, groundFade);
            }
        }
    }

    private static Vec3 contact(ClientLevel level, Vec3 start, double reach) {
        var hit = level.clip(new ClipContext(start, start.add(0, -reach, 0), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.ANY, null));
        if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() != Direction.UP
                || !level.getFluidState(hit.getBlockPos()).isEmpty()) return null;
        return hit.getLocation().add(0, .038, 0);
    }

    private static Vec3[] path(Vec3 start, Vec3 end, int depth, double width, Random random) {
        var points = new Vec3[(1 << depth) + 1];
        points[0] = start;
        points[points.length - 1] = end;
        Vec3 axis = end.subtract(start).normalize();
        Vec3 side = side(axis), cross = axis.cross(side);
        subdivide(points, 0, points.length - 1, side, cross, width, random);
        return points;
    }

    private static void subdivide(Vec3[] points, int lo, int hi, Vec3 side, Vec3 cross, double width, Random random) {
        if (hi - lo < 2) return;
        int mid = (lo + hi) / 2;
        double angle = random.nextDouble() * Math.PI * 2;
        Vec3 displacement = side.scale(Math.cos(angle)).add(cross.scale(Math.sin(angle)))
                .scale(width * (.42 + random.nextDouble() * .58));
        points[mid] = points[lo].lerp(points[hi], .5).add(displacement);
        subdivide(points, lo, mid, side, cross, width * .53, random);
        subdivide(points, mid, hi, side, cross, width * .53, random);
    }

    private static void bolt(AncientFieldBrush brush, Vec3[] points, int step, float width, float alpha, int rgb) {
        if (alpha <= .015f) return;
        var view = brush.facing.transform(new Vector3f(0, 0, 1));
        Vec3 normal = new Vec3(view.x, view.y, view.z);
        int last = points.length - 1;
        Vec3 edge = ribbonSide(points[step].subtract(points[0]), normal);
        var vertices = brush.buffers.getBuffer(EnergyGeometry.energyType());
        var matrix = brush.pose.last().pose();
        for (int i = 0; i < last; i += step) {
            int j = Math.min(i + step, last);
            Vec3 axis = points[j].subtract(points[i]);
            Vec3 next = ribbonSide(points[Math.min(j + step, last)].subtract(points[i]), normal);
            if (next.dot(edge) < 0) next = next.scale(-1);
            if (axis.lengthSqr() > 1e-6) ribbon(vertices, matrix, points[i], points[j],
                    edge.scale(width * (1 - .68f * i / last)), next.scale(width * (1 - .68f * j / last)), rgb, alpha);
            edge = next;
        }
    }

    private static Vec3 ribbonSide(Vec3 tangent, Vec3 normal) {
        Vec3 axis = tangent.normalize();
        Vec3 edge = axis.cross(normal).normalize();
        return edge.lengthSqr() < 1e-6 ? side(axis) : edge;
    }

    private static void ribbon(VertexConsumer vertices, Matrix4f matrix, Vec3 from, Vec3 to,
                               Vec3 fromEdge, Vec3 toEdge, int rgb, float alpha) {
        var a = from.subtract(fromEdge);
        var b = from.add(fromEdge);
        var c = to.add(toEdge);
        var d = to.subtract(toEdge);
        vertex(vertices, matrix, a, rgb, alpha * .38f);
        vertex(vertices, matrix, from, rgb, alpha);
        vertex(vertices, matrix, to, rgb, alpha);
        vertex(vertices, matrix, d, rgb, alpha * .38f);
        vertex(vertices, matrix, from, rgb, alpha);
        vertex(vertices, matrix, b, rgb, alpha * .38f);
        vertex(vertices, matrix, c, rgb, alpha * .38f);
        vertex(vertices, matrix, to, rgb, alpha);
    }

    private static void vertex(VertexConsumer vertices, Matrix4f matrix, Vec3 p, int rgb, float alpha) {
        EnergyGeometry.vertex(vertices, matrix, (float) p.x, (float) p.y, (float) p.z, .5f, .5f,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    private static void creep(AncientFieldBrush brush, Vec3[] points, float spread, float fade) {
        if (fade <= .015f) return;
        float extent = (points.length - 1) * spread;
        var view = brush.facing.transform(new Vector3f(0, 0, 1));
        Vec3 normal = new Vec3(view.x, view.y, view.z);
        var vertices = brush.buffers.getBuffer(EnergyGeometry.energyType());
        var matrix = brush.pose.last().pose();
        for (int i = 0; i < points.length - 1 && i < extent; i++) {
            var end = points[i].lerp(points[i + 1], Math.min(1, extent - i));
            var axis = end.subtract(points[i]);
            if (axis.lengthSqr() < 1e-6) continue;
            Vec3 bank = ribbonSide(axis, normal);
            ribbon(vertices, matrix, points[i], end, bank.scale(.072 / (i + 1)), bank.scale(.041 / (i + 1)),
                    i == 0 ? WHITE : EDGE, .94f * fade);
        }
    }

    private static float smooth(float progress) {
        float x = Mth.clamp(progress, 0, 1);
        return x * x * (3 - 2 * x);
    }
}
