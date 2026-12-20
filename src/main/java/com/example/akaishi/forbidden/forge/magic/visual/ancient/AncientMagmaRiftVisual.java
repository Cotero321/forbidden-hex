package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Random;

/** Samples dry collision surfaces at event time; the render step only animates the result. */
final class AncientMagmaRiftVisual {
    private static final int SECTIONS = 48;
    private static final int FIELD_TICKS = 100;
    private static final float MAX_HEIGHT_STEP = .14f;
    private static final int CRUST = 0x221413;
    private static final int LAVA = 0xb82f0c;
    private static final int HEAT = 0xff7c21;
    private static final int FLASH = 0xffcb69;
    private final Bank[] banks = new Bank[SECTIONS + 1];
    private final Branch[] branches = new Branch[9];
    // Only the first FIELD_PULSE samples the two gameplay corridor edges.
    private final Vec3[][] warningEdges;
    private final Vec3 warningAcross;

    private record Bank(Vec3 left, Vec3 center, Vec3 right) { }

    private record Branch(int section, Vec3 root, Vec3 bend, Vec3 tip) { }

    AncientMagmaRiftVisual(ClientLevel level, AncientSpellFx event) {
        Vec3 start = event.a();
        Vec3 axis = event.b().subtract(start);
        double length = axis.horizontalDistance();
        warningEdges = event.phase() == AncientSpellFx.Phase.PULSE && (event.flags() & 65535) == 1
                && length >= .01 && length <= 12.01 ? new Vec3[2][SECTIONS + 1] : null;
        warningAcross = length < .01 ? Vec3.ZERO : new Vec3(axis.z / length, 0, -axis.x / length);
        if (length < .01 || length > 12.01) return;
        Vec3 forward = new Vec3(axis.x / length, 0, axis.z / length);
        Vec3 across = warningAcross;
        // A fixed fractional wave keeps FIELD updates and FIELD_PULSE overlays registered.
        for (int i = 0; i <= SECTIONS; i++) {
            double along = length * i / SECTIONS;
            if (warningEdges != null) {
                Vec3 at = start.add(forward.scale(along));
                warningEdges[0][i] = surface(level, start, at.subtract(across), true);
                warningEdges[1][i] = surface(level, start, at.add(across), true);
            }
            double bend = Math.min(1, along * 1.8) * (.16 * Math.sin(i * .53) + .085 * Math.sin(i * 1.71));
            double width = .30 + .10 * Math.sin(i * 1.27) + .06 * Math.cos(i * .45);
            width *= .44 + .56 * Math.min(1, Math.min(along, length - along) * 1.7);
            Vec3 center = start.add(forward.scale(along)).add(across.scale(bend));
            Vec3 left = surface(level, start, center.add(across.scale(-width * (1 + .22 * Math.cos(i * .88)))));
            Vec3 middle = surface(level, start, center);
            Vec3 right = surface(level, start, center.add(across.scale(width * (1 + .28 * Math.sin(i * .87)))));
            if (left != null && middle != null && right != null && levelAt(left, middle, right))
                banks[i] = new Bank(left, middle, right);
        }
        for (int i = 0; i < branches.length; i++) {
            int section = 4 + i * 5;
            Bank bank = banks[section];
            if (bank == null) continue;
            double direction = i % 3 == 1 ? -1 : 1;
            Vec3 root = bank.center.lerp(direction > 0 ? bank.right : bank.left, .49);
            double reach = .28 + .18 * (1 + Math.cos(i * 2.72));
            Vec3 bend = surface(level, start, start.add(root).add(across.scale(direction * reach * .55))
                    .add(forward.scale(.20 + .14 * Math.sin(i * 1.9))));
            Vec3 tip = surface(level, start, start.add(root).add(across.scale(direction * reach))
                    .add(forward.scale(.55 + .17 * Math.cos(i * 1.5))));
            if (bend != null && tip != null && levelAt(root, bend, tip))
                branches[i] = new Branch(section, root, bend, tip);
        }
    }

    private static Vec3 surface(ClientLevel level, Vec3 origin, Vec3 point) {
        return surface(level, origin, point, false);
    }

    private static Vec3 surface(ClientLevel level, Vec3 origin, Vec3 point, boolean warning) {
        double y = origin.y;
        if (!level.hasChunkAt(BlockPos.containing(point.x, y, point.z))) return null;
        var hit = level.clip(new ClipContext(new Vec3(point.x, y + 1.15, point.z),
                new Vec3(point.x, y - 1.67, point.z), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, null));
        if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() != Direction.UP
                || !warning && !level.getFluidState(hit.getBlockPos()).isEmpty()) return null;
        return hit.getLocation().subtract(origin).add(0, warning ? .075 : .029, 0);
    }

    private static boolean levelAt(Vec3 a, Vec3 b, Vec3 c) {
        return Math.max(a.y, Math.max(b.y, c.y)) - Math.min(a.y, Math.min(b.y, c.y)) <= MAX_HEIGHT_STEP;
    }

    Vec3 mote(Random random) {
        int i = random.nextInt(SECTIONS);
        Bank a = banks[i], b = banks[i + 1];
        return a != null && b != null && Math.abs(a.center.y - b.center.y) <= MAX_HEIGHT_STEP ? a.center : null;
    }

    void render(AncientFieldBrush brush, float age, float elapsed, boolean pulse) {
        float reveal = smooth((age + 1) / 9);
        float cooling = 1 - smooth((age - 91) / (FIELD_TICKS - 91f));
        float pulseFade = 1 - smooth(elapsed / 6);
        if (cooling <= .01f || pulse && pulseFade <= .01f) return;
        Matrix4f matrix = brush.matrix();
        EnergyGeometry.Sink out = brush.sink();
        if (!pulse) {
            drawBranches(out, matrix, reveal, cooling, brush.detail);
            draw(out, matrix, age, reveal, cooling, elapsed, false, false);
            AncientInlay g = AncientCinder.local(brush);
            for (int i = 0; i < SECTIONS; i++) {
                float open = smooth((reveal - (float) i / SECTIONS) * 13);
                if (open <= .01f) break;
                Bank x = banks[i], y = banks[i + 1];
                if (!continuous(x, y)) continue;
                if (i % 3 != 1)
                    AncientCinder.bank(g, x.left, y.left, x.center, y.center, i, age, cooling * open);
                if (i % 3 != 0)
                    AncientCinder.bank(g, x.right, y.right, x.center, y.center, i + 2, age, cooling * open);
            }
        }
        if (pulse && warningEdges != null && elapsed < 5) {
            drawWarning(out, matrix, .77f * (1 - smooth(elapsed / 5)));
        }
        if (pulse || brush.detail > .5f)
            draw(out, matrix, age, reveal, cooling * (pulse ? pulseFade : 1), elapsed, true, pulse);
    }

    private void drawWarning(EnergyGeometry.Sink out, Matrix4f matrix, float alpha) {
        Vec3 halfWidth = warningAcross.scale(.064);
        for (Vec3[] edge : warningEdges) {
            for (int i = 0; i < SECTIONS; i += 2) {
                Vec3 a = edge[i], b = edge[i + 1];
                if (a == null || b == null || Math.abs(a.y - b.y) > MAX_HEIGHT_STEP) continue;
                quad(out, matrix, a.subtract(halfWidth), b.subtract(halfWidth), b.add(halfWidth), a.add(halfWidth),
                        0xf18b72, alpha, 0, 1);
            }
        }
    }

    private static boolean continuous(Bank a, Bank b) {
        return a != null && b != null && Math.abs(a.center.y - b.center.y) <= MAX_HEIGHT_STEP
                && Math.abs(a.left.y - b.left.y) <= MAX_HEIGHT_STEP && Math.abs(a.right.y - b.right.y) <= MAX_HEIGHT_STEP;
    }

    private void draw(EnergyGeometry.Sink out, Matrix4f matrix, float age, float reveal, float fade,
                      float elapsed, boolean accent, boolean pulse) {
        for (int i = 0; i < SECTIONS; i++) {
            Bank a = banks[i], b = banks[i + 1];
            if (!continuous(a, b)) continue;
            float u = (float) i / SECTIONS, v = (i + 1f) / SECTIONS;
            float opening = smooth((reveal - u) * 13);
            if (opening <= .01f) break;
            float flicker = .56f + .44f * (float) Math.sin(i * .71 - age * .48);
            if (accent) {
                float burst = pulse ? Math.max(0, 1 - Math.abs(u - Math.min(1, .21f * elapsed + .04f)) * 7) : flicker;
                float alpha = fade * opening * (pulse ? .85f * burst : .25f * burst);
                if (alpha <= .025f) continue;
                quad(out, matrix, inset(a, false, .51), inset(b, false, .51), inset(b, true, .48), inset(a, true, .48),
                        pulse ? FLASH : HEAT, alpha, u * 4, v * 4);
            } else {
                // Keep the angular outer bank dark; uneven hot edges and bright beads read as moving melt.
                float alpha = fade * opening;
                quad(out, matrix, a.left, b.left, b.right, a.right, CRUST, .91f * alpha, u, v);
                quad(out, matrix, inset(a, false, .62), inset(b, false, .62), inset(b, true, .66), inset(a, true, .66),
                        LAVA, .92f * alpha, u, v);
                double seam = .11 + flicker * .21;
                double nextSeam = .11 + (.56 + .44 * Math.sin((i + 1) * .71 - age * .48)) * .21;
                quad(out, matrix, inset(a, false, seam), inset(b, false, nextSeam), inset(b, true, nextSeam), inset(a, true, seam),
                        flicker > .86f ? FLASH : HEAT, (.68f + flicker * .3f) * alpha, u, v);
            }
        }
    }

    private void drawBranches(EnergyGeometry.Sink out, Matrix4f matrix, float reveal, float fade, float detail) {
        int step = detail <= .5f ? 2 : 1;
        for (int i = 0; i < branches.length; i += step) {
            Branch branch = branches[i];
            if (branch == null) continue;
            float opacity = fade * smooth((reveal - (float) branch.section / SECTIONS) * 10);
            if (opacity <= .02f) continue;
            fork(out, matrix, branch.root, branch.bend, .115, .055, CRUST, opacity);
            fork(out, matrix, branch.bend, branch.tip, .060, .006, CRUST, .95f * opacity);
            Vec3 lift = new Vec3(0, .012, 0);
            fork(out, matrix, branch.root.add(lift), branch.bend.add(lift).lerp(branch.tip.add(lift), .08),
                    .052, .010, HEAT, .76f * opacity);
        }
    }

    private static void fork(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 from, Vec3 to,
                             double startWidth, double endWidth, int color, float opacity) {
        Vec3 normal = new Vec3(to.z - from.z, 0, from.x - to.x).normalize();
        Vec3 a = normal.scale(startWidth), b = normal.scale(endWidth);
        quad(out, matrix, from.subtract(a), to.subtract(b), to.add(b), from.add(a), color, opacity, 0, 1);
    }

    private static Vec3 inset(Bank bank, boolean right, double width) {
        return bank.center.lerp(right ? bank.right : bank.left, width).add(0, .008 + (.60 - width) * .019, 0);
    }

    private static void quad(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                             int rgb, float alpha, float u, float v) {
        vertex(out, matrix, a, rgb, alpha, u, 0);
        vertex(out, matrix, b, rgb, alpha, v, 0);
        vertex(out, matrix, c, rgb, alpha, v, 1);
        vertex(out, matrix, d, rgb, alpha, u, 1);
    }

    private static void vertex(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 point, int rgb, float alpha, float u, float v) {
        EnergyGeometry.vertex(out, matrix, (float) point.x, (float) point.y, (float) point.z, u, v,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    private static float smooth(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }
}
