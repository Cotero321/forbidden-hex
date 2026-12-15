package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.VisualFxRenderer;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
import com.example.akaishi.forbidden.visual.api.trail.VisualTrail;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFieldBrush.UP;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFieldBrush.radial;
import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFieldBrush.side;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.FxAnchor;

final class AncientDragonBombVisual {
    private static final int DARK = 0x301744;
    private static final int VIOLET = 0x8738ba;
    private static final int MAGENTA = 0xe265d9;
    private static final int HOT = 0xffc1ef;
    private static final int SECTORS = 24;
    private static final int FIELD_TICKS = 102;
    private static final double TURN = Math.PI * 2;
    private static final double MAX_TAIL = 1.7;
    private static final double MAX_STEP = .52;
    private static final double[] RADII = {.08, .35, .61, .82, 1};
    private final Vec3[][] ground = new Vec3[RADII.length][SECTORS];
    private final Vec3[][] mistSurface = new Vec3[RADII.length][SECTORS];

    AncientDragonBombVisual(ClientLevel level, AncientSpellFx event) {
        Vec3 origin = event.a();
        for (int row = 0; row < RADII.length; row++) {
            for (int i = 0; i < SECTORS; i++) {
                Vec3 sample = origin.add(radial(i * TURN / SECTORS, event.p0() * RADII[row], 0));
                if (!level.hasChunkAt(BlockPos.containing(sample))) continue;
                // Probe from inside the spell's vertical reach. Do not paint across missing floors or up the wall.
                var hit = level.clip(new ClipContext(sample.add(0, .64, 0), sample.add(0, -2.05, 0),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
                if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() != Direction.UP) continue;
                Vec3 floor = hit.getLocation();
                if (floorVisible(level, origin, floor))
                    ground[row][i] = floor.subtract(origin).add(0, .042, 0);
            }
        }
        // Lift the low side of a step before interpolation. The fog can crest over a riser without cutting into it.
        for (int row = 0; row < RADII.length; row++) {
            for (int i = 0; i < SECTORS; i++) {
                Vec3 floor = ground[row][i];
                if (floor == null) continue;
                double lift = 0;
                for (int r = Math.max(0, row - 1); r <= Math.min(RADII.length - 1, row + 1); r++) {
                    for (int offset = -1; offset <= 1; offset++) {
                        Vec3 neighbor = ground[r][(i + offset + SECTORS) % SECTORS];
                        if (neighbor == null) continue;
                        double rise = neighbor.y - floor.y;
                        if (rise <= MAX_STEP) lift = Math.max(lift, rise);
                    }
                }
                mistSurface[row][i] = floor.add(0, lift * .96, 0);
            }
        }
    }

    private static boolean floorVisible(ClientLevel level, Vec3 origin, Vec3 floor) {
        Vec3 start = origin.add(0, .11, 0), end = floor.add(0, .20, 0);
        if (clear(level, start, end)) return true;
        if (Math.abs(floor.y - origin.y) > MAX_STEP) return false;
        // A straight ray can hit a half-block riser. A short path above it must still clear solid walls and ceilings.
        double lift = Math.max(origin.y, floor.y) + .16;
        Vec3 aboveOrigin = new Vec3(start.x, lift, start.z);
        Vec3 aboveFloor = new Vec3(end.x, lift, end.z);
        return clear(level, start, aboveOrigin) && clear(level, aboveOrigin, aboveFloor)
                && clear(level, aboveFloor, floor.add(0, .045, 0));
    }

    private static boolean clear(ClientLevel level, Vec3 start, Vec3 end) {
        return level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, null)).getType() == HitResult.Type.MISS;
    }


    static void bolt(AncientFieldBrush brush, ClientLevel level, AncientSpellFx event, VisualTrail trail,
                     Vec3 end, Vec3 outlet, Vec3 eye, float elapsed) {
        Vec3 axis = end.normalize();
        if (event.phase() == AncientSpellFx.Phase.HIT || event.phase() == AncientSpellFx.Phase.RESIST) {
            impact(brush, axis, elapsed, event.instance());
            return;
        }
        boolean launch = event.phase() == AncientSpellFx.Phase.BEGIN;
        if ((!launch && event.phase() != AncientSpellFx.Phase.UPDATE) || axis.lengthSqr() == 0) return;
        float step = Mth.clamp(elapsed, 0, 1);
        Vec3 track = launch ? Vec3.ZERO : end.scale(step);
        float age = launch ? 0 : event.p0() - 1 + step;
        Vec3 head = track;
        if ((event.flags() & 1) == 0 && age < 3 && !outlet.equals(Vec3.ZERO)) {
            head = FxAnchor.bridge(outlet, track, age);
            if (head.distanceToSqr(track) > 1e-6) {
                var hit = level.clip(new ClipContext(event.a().add(track), event.a().add(head),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
                if (hit.getType() == HitResult.Type.BLOCK)
                    head = hit.getLocation().subtract(event.a()).lerp(track, .05);
            }
        }
        float scale = .74f + .26f * Mth.clamp(age, 0, 1);
        drawShell(brush, head, axis, scale, age);
        if (!launch && age >= 3) tail(brush, event, trail.samples(), track, eye);
    }

    private static void drawShell(AncientFieldBrush brush, Vec3 head, Vec3 axis, float scale, float age) {
        var type = VisualFxRenderer.material(ForbiddenVisualMaterials.DRAGON_SHELL, EnergyGeometry.WHITE);
        var vertices = brush.buffers.getBuffer(type);
        var matrix = brush.pose.last().pose();
        Vec3 right = side(axis), up = axis.cross(right);
        int sides = brush.detail > .5f ? 10 : 6;
        double spin = age * .22;
        Vec3 back = head.subtract(axis.scale(.49 * scale));
        Vec3 shoulder = head.subtract(axis.scale(.12 * scale));
        Vec3 nose = head.add(axis.scale(.22 * scale));
        for (int i = 0; i < sides; i++) {
            float v = i / (float) sides, nextV = (i + 1f) / sides;
            Vec3 a = shellSide(right, up, v * TURN + spin);
            Vec3 b = shellSide(right, up, nextV * TURN + spin);
            Vec3 rearA = back.add(a.scale(.035 * scale)), rearB = back.add(b.scale(.035 * scale));
            Vec3 midA = shoulder.add(a.scale(.30 * scale)), midB = shoulder.add(b.scale(.30 * scale));
            int flank = i % 3 == 1 ? 0x492163 : 0x723195;
            vertex(vertices, matrix, rearA, 0, v, DARK, .94f);
            vertex(vertices, matrix, rearB, 0, nextV, DARK, .94f);
            vertex(vertices, matrix, midB, .58f, nextV, flank, .97f);
            vertex(vertices, matrix, midA, .58f, v, flank, .97f);
            vertex(vertices, matrix, midA, .58f, v, flank, .97f);
            vertex(vertices, matrix, midB, .58f, nextV, flank, .97f);
            vertex(vertices, matrix, nose, 1, nextV, MAGENTA, .98f);
            vertex(vertices, matrix, nose, 1, v, MAGENTA, .98f);
        }
        brush.arc(shoulder.add(axis.scale(.047)), axis, .277f * scale, .042f,
                age * 37, 134, .96f, MAGENTA);
        brush.arc(shoulder.add(axis.scale(.050)), axis, .276f * scale, .019f,
                age * 37 + 20, 68, .91f, HOT);
    }

    private static Vec3 shellSide(Vec3 right, Vec3 up, double angle) {
        return right.scale(Math.cos(angle)).add(up.scale(.84 * Math.sin(angle)));
    }

    private static void tail(AncientFieldBrush brush, AncientSpellFx event, List<VisualTrail.Sample> samples,
                             Vec3 head, Vec3 eye) {
        var path = new ArrayList<Vec3>(5);
        path.add(head);
        Vec3 last = head;
        double length = 0;
        for (int i = samples.size() - 1; i >= 0 && length < MAX_TAIL; i--) {
            var sample = samples.get(i);
            if (sample.tick() >= event.worldTick()) continue;
            if (event.worldTick() - sample.tick() > 3) break;
            Vec3 next = sample.position().subtract(event.a());
            double segment = next.distanceTo(last);
            // Missing samples or a discontinuity must not draw a shortcut between confirmed segments.
            if (segment > .9) break;
            if (segment < .015) continue;
            double step = Math.min(MAX_TAIL - length, segment);
            path.add(last.lerp(next, step / segment));
            length += step;
            last = next;
        }
        if (length < .12) return;
        double total = length;
        var type = VisualFxRenderer.material(VisualMaterials.FLOW_ACCENT, EnergyGeometry.WHITE);
        PathRibbon.emit(brush.buffers.getBuffer(type), brush.pose.last().pose(), brush.detail > .5f ? 10 : 5,
                1, 1.4, fraction -> {
                    double remaining = fraction * total;
                    for (int i = 1; i < path.size(); i++) {
                        Vec3 from = path.get(i - 1), to = path.get(i);
                        double span = from.distanceTo(to);
                        if (remaining > span && i < path.size() - 1) {
                            remaining -= span;
                            continue;
                        }
                        Vec3 at = from.lerp(to, Mth.clamp(remaining / span, 0, 1));
                        Vec3 direction = to.subtract(from).normalize();
                        Vec3 across = direction.cross(eye.subtract(at)).normalize();
                        if (across.lengthSqr() == 0) across = side(direction);
                        float fade = (float) (1 - fraction);
                        Vec3 half = across.scale(.142 * fade + .009);
                        return new PathRibbon.Section(new PathRibbon.Edge(at.subtract(half), VIOLET, .77f * fade),
                                new PathRibbon.Edge(at.add(half), MAGENTA, .87f * fade));
                    }
                    return null;
                });
    }

    private static void impact(AncientFieldBrush brush, Vec3 normal, float elapsed, int seed) {
        if (normal.lengthSqr() == 0) normal = UP;
        float progress = Mth.clamp(elapsed / 8, 0, 1);
        float fade = (1 - progress) * (1 - progress);
        Vec3 tangent = side(normal), bitangent = normal.cross(tangent);
        double rotation = (seed & 255) * .67;
        Vec3 sweep = tangent.scale(Math.cos(rotation)).add(bitangent.scale(Math.sin(rotation)));
        Vec3 drop = UP.scale(-1).add(normal.scale(normal.y));
        Vec3 scatter = drop.lengthSqr() > .09 ? drop.normalize().lerp(sweep, .23).normalize() : sweep;
        Vec3 cross = normal.cross(scatter);
        Vec3 longAxis = scatter.scale(.60).add(cross.scale(.80));
        Vec3 shortAxis = normal.cross(longAxis);
        Vec3 face = normal.scale(.085);
        float flash = 1 - smooth(elapsed / 4);
        if (flash > 0) {
            Vec3 width = longAxis.scale(.21 + .057 * elapsed);
            Vec3 height = shortAxis.scale(.115 + .025 * elapsed);
            var matrix = brush.pose.last().pose();
            var out = brush.buffers.getBuffer(VisualFxRenderer.material(VisualMaterials.EMISSIVE, SpellVfx.GLOW));
            vertex(out, matrix, face.subtract(width).subtract(height), 0, 0, HOT, .93f * flash);
            vertex(out, matrix, face.add(width).subtract(height), 1, 0, HOT, .93f * flash);
            vertex(out, matrix, face.add(width).add(height), 1, 1, MAGENTA, .89f * flash);
            vertex(out, matrix, face.subtract(width).add(height), 0, 1, MAGENTA, .89f * flash);
        }
        int sparks = brush.detail > .5f ? 5 : 3;
        for (int i = 0; i < sparks; i++) {
            float age = Mth.clamp(progress - i * .038f, 0, 1);
            if (age <= 0) continue;
            double lane = (i % 2 == 0 ? 1 : -1) * (.20 + .17 * i);
            double distance = .14 + (.23 + .052 * i) * age;
            Vec3 front = face.add(scatter.scale(distance))
                    .add(cross.scale(lane * (.085 + .26 * age)))
                    .add(normal.scale((.19 - .018 * i) * age * (1 - .45 * age)));
            Vec3 back = front.subtract(scatter.scale((.056 + .012 * i) * (1 - .50 * age)))
                    .subtract(cross.scale(lane * .04));
            brush.tube(back, front, .009f, .018f, i % 3 == 0 ? HOT : MAGENTA, .93f * fade);
        }
    }

    void render(AncientFieldBrush brush, float age, float elapsed, boolean pulse, int seed) {
        float settle = smooth((age + 2) / 9);
        float cooling = 1 - smooth((age - 88) / (FIELD_TICKS - 88f));
        float wave = Mth.clamp(elapsed / 8, 0, 1);
        boolean first = age - elapsed < 3;
        float strength = pulse ? (1 - smooth(wave)) * (first ? 1 : .69f) : settle * cooling;
        if (strength <= .001f) return;
        Matrix4f matrix = brush.pose.last().pose();
        if (pulse) {
            drawPulse(brush, matrix, wave, strength, first);
        } else {
            drawBasin(brush, matrix, age, strength, seed);
            drawBoundary(brush, matrix, strength);
        }
    }

    private void drawBasin(AncientFieldBrush brush, Matrix4f matrix, float age, float strength, int seed) {
        var sheet = brush.buffers.getBuffer(VisualFxRenderer.material(ForbiddenVisualMaterials.DRAGON_MIST, EnergyGeometry.WHITE));
        for (int row = 0; row < ground.length - 1; row++) {
            for (int i = 0; i < SECTORS; i++) {
                int next = (i + 1) % SECTORS;
                Vec3 a = ground[row][i], b = ground[row][next];
                Vec3 c = ground[row + 1][next], d = ground[row + 1][i];
                if (!continuous(a, b, c, d)) continue;
                basinVertex(sheet, matrix, row, i, age, strength, seed);
                basinVertex(sheet, matrix, row, next, age, strength, seed);
                basinVertex(sheet, matrix, row + 1, next, age, strength, seed);
                basinVertex(sheet, matrix, row + 1, i, age, strength, seed);
            }
        }
        var banks = brush.buffers.getBuffer(VisualFxRenderer.material(ForbiddenVisualMaterials.DRAGON_BANK, SpellVfx.BREWING_MIST));
        int bankCount = brush.detail > .5f ? 9 : 5;
        for (int bank = 0; bank < bankCount; bank++) {
            int row = bank % 3 == 0 ? 1 : 2;
            int i = (bank * SECTORS / bankCount + (seed & 15)) % SECTORS;
            int j = (i + 1) % SECTORS, k = (i + 2) % SECTORS;
            Vec3 a = ground[row][i], b = ground[row][j], c = ground[row][k];
            Vec3 aOuter = ground[row + 1][i], bOuter = ground[row + 1][j], cOuter = ground[row + 1][k];
            if (!continuous(a, b, bOuter, aOuter) || !continuous(b, c, cOuter, bOuter)) continue;
            double motion = .5 + .5 * Math.sin(age * .13 + bank * 2.38 + (seed & 63));
            Vec3 left = mistSurface[row][i].lerp(mistSurface[row + 1][i], .10 + .49 * motion);
            Vec3 middle = mistSurface[row][j].lerp(mistSurface[row + 1][j], .20 + .50 * motion);
            Vec3 right = mistSurface[row][k].lerp(mistSurface[row + 1][k], .12 + .36 * motion);
            double height = (.28 + .28 * motion) * (.85 + .15 * (bank % 3));
            float opacity = strength * (.35f + .27f * (float) motion);
            var crest = middle.add(0, height, 0);
            bankPatch(banks, matrix, left, middle, crest, left.add(0, height * .57, 0), opacity, 0, .5f);
            bankPatch(banks, matrix, middle, right, right.add(0, height * .72, 0), crest, opacity, .5f, 1);
        }
    }

    private void basinVertex(VertexConsumer out, Matrix4f matrix, int row, int i, float age,
                                    float strength, int seed) {
        double angle = i * TURN / SECTORS;
        double flow = .5 + .5 * Math.sin(angle * 3 + row * 1.2 - age * .18 + (seed & 31));
        double radius = RADII[row];
        double lift = (.075 + .18 * flow) * (1 - radius * .85);
        float alpha = strength * (.25f + (float) flow * .20f) * (float) (1 - radius * radius * .94);
        Vec3 at = mistSurface[row][i];
        alpha *= 1 - .30f * smooth((float) ((at.y - ground[row][i].y) / MAX_STEP));
        int color = row < 2 ? 0xa347b8 : 0xbd60c7;
        vertex(out, matrix, at.add(0, lift, 0), (float) at.x, (float) at.z, color, alpha);
    }

    private void drawPulse(AncientFieldBrush brush, Matrix4f matrix, float wave, float strength, boolean first) {
        var out = brush.buffers.getBuffer(VisualFxRenderer.material(ForbiddenVisualMaterials.DRAGON_BANK, SpellVfx.BREWING_MIST));
        double front = .17 + .82 * wave;
        int row = 0;
        while (row < RADII.length - 2 && front > RADII[row + 1]) row++;
        double along = (front - RADII[row]) / (RADII[row + 1] - RADII[row]);
        // Pulse position comes from the authoritative pulse event. Terrain and sight samples only clip its depiction.
        for (int i = 0; i < SECTORS; i++) {
            int j = (i + 1) % SECTORS;
            Vec3 a = ground[row][i], b = ground[row][j], c = ground[row + 1][j], d = ground[row + 1][i];
            if (!continuous(a, b, c, d)) continue;
            Vec3 left = mistSurface[row][i].lerp(mistSurface[row + 1][i], along);
            Vec3 right = mistSurface[row][j].lerp(mistSurface[row + 1][j], along);
            double height = (first ? .69 : .42) * (.70 + .30 * Math.sin(i * .91)) * (1 - wave * .70);
            int color = first ? 0xf997e0 : MAGENTA;
            float alpha = strength * (i % 3 == 0 ? .84f : .67f);
            vertex(out, matrix, left, 0, 1, color, alpha * .47f);
            vertex(out, matrix, right, 1, 1, color, alpha * .47f);
            vertex(out, matrix, right.add(0, height, 0), 1, 0, color, alpha);
            vertex(out, matrix, left.add(0, height, 0), 0, 0, color, alpha);
        }
    }

    private void drawBoundary(AncientFieldBrush brush, Matrix4f matrix, float strength) {
        var rim = brush.buffers.getBuffer(EnergyGeometry.energyType());
        var edge = ground[ground.length - 1];
        var surface = mistSurface[mistSurface.length - 1];
        for (int i = 0; i < SECTORS; i++) {
            int next = (i + 1) % SECTORS;
            Vec3 a = edge[i], b = edge[next];
            if (a == null || b == null || Math.abs(a.y - b.y) > MAX_STEP) continue;
            float alpha = strength * (i % 3 == 0 ? .63f : .34f);
            a = surface[i];
            b = surface[next];
            Vec3 inset = a.multiply(.977, 1, .977).add(0, .012, 0);
            Vec3 nextInset = b.multiply(.977, 1, .977).add(0, .012, 0);
            vertex(rim, matrix, inset, 0, 0, MAGENTA, alpha * .60f);
            vertex(rim, matrix, nextInset, 1, 0, MAGENTA, alpha * .60f);
            vertex(rim, matrix, b.add(0, .012, 0), 1, 1, MAGENTA, alpha);
            vertex(rim, matrix, a.add(0, .012, 0), 0, 1, MAGENTA, alpha);
        }
    }

    private static void bankPatch(VertexConsumer out, Matrix4f matrix, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                                  float opacity, float from, float to) {
        vertex(out, matrix, a, from, 1, VIOLET, opacity * .58f);
        vertex(out, matrix, b, to, 1, VIOLET, opacity * .58f);
        vertex(out, matrix, c, to, 0, MAGENTA, opacity);
        vertex(out, matrix, d, from, 0, MAGENTA, opacity);
    }

    private static boolean continuous(Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        return a != null && b != null && c != null && d != null
                && Math.max(Math.max(a.y, b.y), Math.max(c.y, d.y)) - Math.min(Math.min(a.y, b.y), Math.min(c.y, d.y)) <= MAX_STEP;
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, Vec3 at, float u, float v, int rgb, float alpha) {
        EnergyGeometry.vertex(out, matrix, (float) at.x, (float) at.y, (float) at.z, u, v,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    private static float smooth(float value) {
        float x = Mth.clamp(value, 0, 1);
        return x * x * (3 - 2 * x);
    }
}
