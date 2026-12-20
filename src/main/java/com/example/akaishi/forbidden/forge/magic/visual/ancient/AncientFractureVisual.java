package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFieldBrush.*;
import static com.example.akaishi.forbidden.magic.ancient.AncientSpell.CORE_ERUPTION;
import com.example.akaishi.forbidden.visual.api.client.FxAnchor;

/** Client geometry for wither erosion and the core warning/pulse. Coordinates are relative to the event. */
final class AncientFractureVisual {
    private static final int ASH = 0x353730, SHALE = 0x544b43;
    private static final int CHAR = 0x24291c, MOSS = 0x657037;
    private static final int LICHEN = 0xabc641, ACID = 0xe6f486;
    private static final int OCHRE = 0xdc7935, AMBER = 0xffbb64;
    private static final int WITHER_DURATION = 122;
    private static final int SPOKES = 8, NODES = 7;
    private static final double HALF_STEP = .51;
    private static final double FLOOR_OFFSET = .036;
    private final Vec3[][] seams = new Vec3[SPOKES][NODES];
    private final Vec3[] forks = new Vec3[SPOKES];
    private final boolean core;
    private final List<Scar> scars = new ArrayList<>(18);

    private record Scar(Vec3 root, Vec3 tip, Vec3 shoulder, Vec3 lip, int group, float delay) {}

    AncientFractureVisual(ClientLevel level, AncientSpellFx event) {
        float radius = event.p0();
        core = event.spell() == CORE_ERUPTION;
        Vec3 origin = event.a();
        // Keep the layout stable across terrain refreshes and the separate core warning and eruption.
        var shape = new Random(origin.hashCode() * 31L + event.casterId());
        double rotation = shape.nextDouble() * Math.PI * 2;
        Vec3 center = floor(level, origin, Vec3.ZERO, 0);
        if (center == null) return;
        if (!core) {
            buildScars(level, origin, center, radius, rotation, shape);
            return;
        }
        for (int i = 0; i < SPOKES; i++) {
            double angle = rotation + i * Math.PI * 2 / SPOKES + (shape.nextDouble() - .5) * .22;
            double reach = radius * (.80 + shape.nextDouble() * .19);
            Vec3[] path = seams[i];
            path[0] = center;
            for (int j = 1; j < NODES; j++) {
                Vec3 flat = radial(angle + (shape.nextDouble() - .5) * .19, reach * j / (NODES - 1), 0);
                path[j] = floor(level, origin, flat, path[j - 1].y);
                if (!joins(level, origin, path[j - 1], path[j])) {
                    path[j] = null;
                    break;
                }
            }
            if (path[3] != null) {
                Vec3 flat = path[3].add(radial(angle + (i % 2 == 0 ? .81 : -.81), .7, 0));
                if (flat.horizontalDistanceSqr() <= radius * radius) {
                    Vec3 branch = floor(level, origin, flat, path[3].y);
                    if (joins(level, origin, path[3], branch)) forks[i] = branch;
                }
            }
        }
    }

    private void buildScars(ClientLevel level, Vec3 origin, Vec3 center, float radius, double rotation, Random shape) {
        for (int group = 0; group < 6; group++) {
            double angle = rotation + group * 2.39996;
            double distance = group == 0 ? 0 : radius * (.36 + shape.nextDouble() * .43);
            Vec3 patch = center;
            // Walk the ground out from the hit so a patch cannot appear behind an obstruction.
            for (int sample = 1; sample <= 4 && patch != null; sample++) {
                Vec3 next = floor(level, origin, radial(angle, distance * sample / 4, 0), patch.y);
                patch = joins(level, origin, patch, next) ? next : null;
            }
            if (patch == null) continue;
            double direction = angle + 1.05 + shape.nextDouble() * .9;
            for (int fragment = 0; fragment < 3; fragment++) {
                Vec3 flat = patch.add(radial(direction + 2.1 * fragment, fragment * .19, 0));
                Vec3 root = scarPoint(level, origin, patch, flat, radius);
                if (root == null) continue;
                double slant = direction + (fragment - 1) * .48;
                double length = Math.min(radius * .36, .36 + shape.nextDouble() * .42) * (1 - fragment * .13);
                Vec3 tip = scarPoint(level, origin, root, root.add(radial(slant, length, 0)), radius);
                if (tip == null) continue;
                Vec3 shoulder = scarPoint(level, origin, root,
                        root.lerp(tip, .36).add(radial(slant + Math.PI / 2, length * .32, 0)), radius);
                Vec3 lip = scarPoint(level, origin, root,
                        root.lerp(tip, .68).add(radial(slant - Math.PI / 2, length * .19, 0)), radius);
                if (shoulder != null && lip != null && joins(level, origin, shoulder, tip)
                        && joins(level, origin, lip, tip)) {
                    scars.add(new Scar(root, tip, shoulder, lip, group, group * 1.6f + fragment * 2));
                }
            }
        }
    }

    private static Vec3 scarPoint(ClientLevel level, Vec3 origin, Vec3 from, Vec3 flat, float radius) {
        if (flat.horizontalDistanceSqr() > radius * radius) return null;
        Vec3 at = floor(level, origin, flat, from.y);
        return at != null && Math.abs(at.y - from.y) < .10 && joins(level, origin, from, at) ? at : null;
    }

    private static Vec3 floor(ClientLevel level, Vec3 origin, Vec3 flat, double previousY) {
        Vec3 at = origin.add(flat.x, previousY, flat.z);
        if (!level.hasChunkAt(BlockPos.containing(at))) return null;
        BlockHitResult hit = clip(level, at.add(0, .52, 0), at.add(0, -1.1, 0));
        if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() != net.minecraft.core.Direction.UP) return null;
        return hit.getLocation().subtract(origin).add(0, FLOOR_OFFSET, 0);
    }

    private static boolean joins(ClientLevel level, Vec3 origin, Vec3 a, Vec3 b) {
        if (b == null || Math.abs(a.y - b.y) > HALF_STEP) return false;
        double y = Math.max(a.y, b.y) + .025;
        return clear(level, origin.add(a.x, y, a.z), origin.add(b.x, y, b.z));
    }

    void render(AncientFieldBrush brush, float age, float elapsed, float warning, boolean pulse) {
        if (core) {
            if (pulse) erupt(brush, elapsed);
            else if (warning > 0 && age < warning) {
                float progress = Mth.clamp(age / warning, 0, 1);
                cracks(brush, .14f + .86f * smooth(progress), .65f + progress * .22f, OCHRE, AMBER);
            }
            return;
        }
        // The bolt owns the only explosion. The same scars persist through every field refresh.
        float strength = smooth(age / 5f) * smooth((WITHER_DURATION - age) / 13f);
        if (strength <= 0) return;
        corrosion(brush, age, strength, pulse ? elapsed : -1);
        for (int i = 0; i < scars.size(); i += brush.detail > .72f ? 3 : 6) {
            Scar scar = scars.get(i);
            float phase = ((age + i * 7) % 28) / 28;
            float scale = .084f * (1 - .45f * phase);
            float alpha = strength * smooth(phase * 7) * smooth((1 - phase) * 5);
            double height = .06 + .54 * (1 - phase * phase);
            rock(brush, scar.root.add(radial(i + phase, .13 * (1 - phase), height)), UP,
                    scale, .13f, age * .12 + i, ASH, alpha, LICHEN);
        }
    }

    private void corrosion(AncientFieldBrush brush, float age, float strength, float pulseAge) {
        Matrix4f matrix = brush.matrix();
        float ash = smooth((age - 101) / 17);
        EnergyGeometry.Sink out = brush.sink();
        for (int pass = 0; pass < 2; pass++) {
            boolean luminous = pass == 1;
            for (Scar scar : scars) {
                float open = smooth((age - scar.delay) / 8) * (1 - .55f * ash);
                if (open <= .01f) continue;
                // The front moves once, from root to lip, only on the actual field beat.
                float front = smooth((pulseAge - scar.delay * .39f) / 7);
                float lift = 4 * front * (1 - front) * (1 - ash);
                Vec3 end = scar.root.lerp(scar.tip, open);
                Vec3 shoulder = scar.root.lerp(scar.shoulder, open);
                Vec3 lip = scar.root.lerp(scar.lip, open);
                float alpha = strength * open;
                if (!luminous) {
                    face(out, matrix, scar.root, end, shoulder, CHAR, alpha * .94f);
                    face(out, matrix, scar.root, lip, end, ash > .66f ? ASH : MOSS, alpha * .86f);
                    Vec3 curl = lip.lerp(shoulder, .29).add(0, (.045 + .17 * lift) * alpha, 0);
                    face(out, matrix, lip, curl, end, LICHEN, alpha * (.58f + .35f * lift));
                    face(out, matrix, lip, scar.root, curl, ASH, alpha * .85f);
                    continue;
                }
                float shimmer = .70f + .13f * (float) Math.cos(age * .22 - scar.delay * .53);
                float edgeAlpha = alpha * (1 - ash) * shimmer;
                Vec3 root = scar.root.add(0, .009, 0);
                Vec3 edge = shoulder.lerp(end, .15).add(0, .009, 0);
                Vec3 point = end.add(0, .009, 0);
                line(out, matrix, root, edge, .047f, LICHEN, edgeAlpha, scar.delay * .18f);
                line(out, matrix, edge, point, .031f, LICHEN, edgeAlpha, scar.delay * .18f + .48f);
                if (lift > .01f && brush.detail > .5f) {
                    Vec3 at = edge.lerp(point, front);
                    line(out, matrix, edge.lerp(at, .43), at, .068f, ACID, alpha * lift, front);
                }
            }
        }
    }

    void particles(ClientLevel level, Vec3 origin, int age, int elapsed, boolean pulse) {
        if (core ? !pulse || elapsed < 2 || elapsed > 5 : age < 8 || age > 108 || age % 5 != 0) return;
        float detail = ClientVisualBudget.detailScale(level, origin);
        if (detail <= .5f) return;
        int count = core && detail > .72f ? 2 : 1;
        for (int index = 0; index < count; index++) {
            int spoke = (age * 3 + index * 5) % SPOKES;
            Vec3 floor = core ? seams[spoke][2 + (elapsed - 2) % 3 * 2]
                    : scars.isEmpty() ? null : scars.get((age / 5 + index) % scars.size()).root;
            if (floor == null) continue;
            Vec3 from = origin.add(floor).add(0, core ? .08 : .38, 0);
            if (!AkaishiMagicParticles.allowLocal(level, from.x, from.y, from.z)) continue;
            var velocity = radial(spoke * 2.39996, core ? .12 : .023, core ? .12 : -.052);
            var state = level.getBlockState(BlockPos.containing(origin.add(floor).add(0, -.08, 0)));
            var options = core && !state.isAir() ? new BlockParticleOption(ParticleTypes.BLOCK, state)
                    : new DustParticleOptions(new Vector3f(.49f, .57f, .23f), .68f);
            var mote = Minecraft.getInstance().particleEngine.createParticle(options, from.x, from.y, from.z,
                    velocity.x, velocity.y, velocity.z);
            if (mote != null) {
                mote.setParticleSpeed(velocity.x, velocity.y, velocity.z);
                mote.setLifetime(core ? 12 : 10);
            }
        }
    }

    private void cracks(AncientFieldBrush brush, float progress, float alpha, int color, int glint) {
        Matrix4f matrix = brush.matrix();
        EnergyGeometry.Sink vertices = brush.sink();
        for (int pass = 0; pass < 2; pass++) {
            boolean light = pass == 1;
            for (int i = 0; i < SPOKES; i++) {
                for (int j = 1; j < NODES; j++) {
                    Vec3 a = seams[i][j - 1], b = seams[i][j];
                    float open = Mth.clamp(progress * (NODES - 1) - (j - 1), 0, 1);
                    if (b == null || open <= 0) break;
                    float width = (core ? .114f : .077f) * (1 - .075f * j);
                    line(vertices, matrix, a, a.lerp(b, open), light ? width * .34f : width,
                            light ? glint : color, alpha * (light ? .84f : .83f), j * .48f);
                }
                if (forks[i] != null && progress > .5f) {
                    Vec3 root = seams[i][3];
                    line(vertices, matrix, root, root.lerp(forks[i], Mth.clamp((progress - .5) * 3, 0, 1)),
                            light ? .017f : .043f, light ? glint : color, alpha * .68f, 1.44f);
                }
            }
        }
    }

    private void erupt(AncientFieldBrush brush, float age) {
        float settle = smooth((19 - age) / 7);
        cracks(brush, 1, settle * (.38f + .42f * smooth((6 - age) / 6)), OCHRE, AMBER);
        for (int i = 0; i < SPOKES; i++) {
            for (int row = 2; row < NODES; row += 2) {
                if (row == 4 && brush.detail <= .5f || row == 6 && (i & 1) != 0) continue;
                Vec3 at = seams[i][row];
                if (at == null) continue;
                if (row == 4 && (i & 1) == 0) continue;
                float rise = smooth((age - (row - 2) * .64f - (i % 3) * .24f) / 2.2f);
                float retract = smooth((19 - age - (row - 2) * .65f) / 7);
                float height = (row == 2 ? (i % 3 == 0 ? 1.26f : .76f) : row == 4 ? .58f : .29f);
                float displacement = height * (rise * retract - 1);
                if (height + displacement < .018f) continue;
                Vec3 direction = at.subtract(seams[i][row - 1]);
                double strike = Math.atan2(direction.z, direction.x) + (i % 3 - 1) * .28;
                float width = (row == 2 ? .39f : .32f) + (i % 3) * .036f;
                stratum(brush, at.add(0, displacement, 0), strike, width, height, i);
            }
        }
        // Finish opaque stone before a single shared molten pass.
        AncientInlay heat = AncientCinder.local(brush);
        for (int i = 0; i < SPOKES; i++) {
            Vec3 at = seams[i][2];
            if (at == null) continue;
            Vec3 dir = at.subtract(seams[i][1]);
            double strike = Math.atan2(dir.z, dir.x) + (i % 3 - 1) * .28;
            float rise = smooth((age - (i % 3) * .24f) / 2.2f);
            AncientCinder.seam(heat, at, strike, .39f + (i % 3) * .036f, i % 3 == 0 ? 1.26f : .76f,
                    rise * settle * (.58f + .42f * smooth((10 - age) / 6)), i);
        }
    }

    private static void stratum(AncientFieldBrush brush, Vec3 at, double strike, float width, float height, int seed) {
        Matrix4f matrix = brush.matrix();
        EnergyGeometry.Sink out = brush.sink();
        Vec3[] base = new Vec3[5], ledge = new Vec3[5], crest = new Vec3[5];
        Vec3 lean = radial(strike - .45, height * .23, 0);
        for (int i = 0; i < base.length; i++) {
            double angle = i * Math.PI * 2 / base.length;
            Vec3 outline = radial(strike, Math.cos(angle) * width, 0)
                    .add(radial(strike + Math.PI / 2, Math.sin(angle) * width * .56, 0));
            base[i] = at.add(outline).add(0, -.21, 0);
            ledge[i] = at.add(outline.scale(1 - (i + seed) % 3 * .11)).add(lean.scale(.34))
                    .add(0, height * (.40 + (i + seed) % 3 * .09), 0);
            crest[i] = at.add(outline.scale(.62 + (i + seed) % 2 * .20)).add(lean)
                    .add(0, height * (.69 + (i * 3 + seed) % 4 * .10), 0);
        }
        for (int i = 0; i < base.length; i++) {
            int next = (i + 1) % base.length;
            float light = .74f + (i * 3 + seed) % 5 * .09f;
            face(out, matrix, base[i], base[next], ledge[next], shade(0x514239, light), 1);
            face(out, matrix, base[i], ledge[next], ledge[i], shade(0x584639, light), 1);
            face(out, matrix, ledge[i], ledge[next], crest[next], shade(SHALE, light * .91f), 1);
            face(out, matrix, ledge[i], crest[next], crest[i], shade(SHALE, light), 1);
        }
        for (int i = 1; i < crest.length - 1; i++) {
            face(out, matrix, crest[0], crest[i], crest[i + 1], shade(0x6b5a4c, .85f + i * .07f), 1);
        }
        Vec3 shoulder = ledge[seed % 5];
        Vec3 chip = shoulder.lerp(crest[seed % 5], .38).add(shoulder.subtract(at).multiply(.021, 0, .021));
        brush.tube(shoulder, chip, .012f, .005f, OCHRE, .66f);
    }

    static void bolt(AncientFieldBrush brush, ClientLevel level, AncientSpellFx event, Vec3 end, Vec3 outlet,
                     Vec3 camera, float elapsed, boolean shaderHandBridge) {
        Vec3 axis = end.normalize();
        if (axis.lengthSqr() == 0) return;
        if (event.phase() == AncientSpellFx.Phase.HIT || event.phase() == AncientSpellFx.Phase.RESIST) {
            impact(brush, level, event.a(), axis, elapsed, event.instance(), event.phase() == AncientSpellFx.Phase.RESIST);
            return;
        }
        boolean launch = event.phase() == AncientSpellFx.Phase.BEGIN;
        if (launch ? outlet == null : event.phase() != AncientSpellFx.Phase.UPDATE) return;
        float step = Mth.clamp(elapsed, 0, 1);
        Vec3 track = launch ? Vec3.ZERO : end.scale(step);
        float age = launch ? 0 : event.p0() - 1 + step;
        Vec3 head = outlet != null && (event.flags() & 1) == 0 ? FxAnchor.bridge(outlet, track, age) : track;
        if (head.distanceToSqr(track) > 1e-6) {
            BlockHitResult obstacle = clip(level, event.a().add(track), event.a().add(head));
            if (obstacle.getType() == HitResult.Type.BLOCK) head = obstacle.getLocation().subtract(event.a()).lerp(track, .05);
        }
        float emerge = smooth(age / 2.1f);
        // Projected size stays small as the shader fallback clears the camera near plane.
        float clearance = shaderHandBridge ? smooth((float) (head.distanceTo(camera) - .65) / .98f) : 1;
        if (clearance <= .02f) return;
        // A full cube can fill the hand corner during the short near-camera handoff.
        float width = Math.min((.108f + .302f * emerge) * clearance,
                (float) head.distanceTo(camera) * .24f);
        if (width <= .001f) return;
        skull(brush, head, axis, width);
        if (shaderHandBridge && outlet != null && age > .10f) {
            launchStreak(brush, level, event.a(), outlet, head, camera, age);
        }
        float shardFade = smooth((age - (shaderHandBridge ? 1.3f : .85f)) / 1.6f) * clearance;
        if (shardFade <= 0) return;
        Vec3 right = side(axis), up = axis.cross(right);
        for (int i = 0; i < 3; i++) {
            double turn = age * .31 + i * Math.PI * 2 / 3;
            double spread = (.072 + .208 * emerge) * clearance;
            Vec3 offset = right.scale(Math.cos(turn)).add(up.scale(Math.sin(turn))).scale(spread);
            Vec3 shard = head.add(offset).subtract(axis.scale((.11 + i * .07) * emerge));
            if ((!shaderHandBridge || shard.distanceToSqr(camera) > .65 * .65)
                    && clear(level, event.a().add(head), event.a().add(shard))) {
                rock(brush, shard, axis, (.031f + i * .008f) * clearance, .11f * clearance,
                        turn, ASH, .94f * shardFade, LICHEN);
            }
        }
    }

    private static void skull(AncientFieldBrush brush, Vec3 head, Vec3 axis, float width) {
        double yaw = Math.atan2(axis.x, axis.z);
        double pitch = -Math.atan2(axis.y, axis.horizontalDistance());
        Matrix4f pose = new Matrix4f(brush.matrix()).translate((float) head.x, (float) head.y, (float) head.z)
                .rotateY((float) yaw).rotateX((float) pitch).scale(width * 2.15f);
        AncientInlay skull = AncientInlay.local(brush.sink(), pose, brush.detail);
        Vec3 back = new Vec3(0, -.015, -.24), crown = new Vec3(0, .08, .11);
        skull.solid().gem(back, crown, new Vec3(.30, 0, 0), new Vec3(0, .25, 0), .42,
                0x24201f, 0x787268, .98f);
        for (int side : new int[]{-1, 1}) {
            Vec3 eye = new Vec3(side * .125, .025, .125);
            skull.solid().gem(eye, eye.add(0, 0, .018), new Vec3(side * .047, 0, 0), new Vec3(0, .035, 0), .12,
                    0x241712, 0x9ccf72, .92f);
        }
        skull.cut(new Vec3(-.09, -.11, .12), new Vec3(.09, -.11, .12), new Vec3(.012, 0, 0), .18,
                0x171414, 0x463c38, .84f);
    }

    private static void launchStreak(AncientFieldBrush brush, ClientLevel level, Vec3 origin,
                                     Vec3 outlet, Vec3 head, Vec3 camera, float age) {
        Vec3 tail = outlet.lerp(head, smooth((age - .65f) / 2.2f));
        if (tail.distanceToSqr(head) < .04 || tail.distanceToSqr(camera) < .88 * .88
                || !clear(level, origin.add(tail), origin.add(head))) return;
        Vec3 bend = tail.lerp(head, .54).add(0, .035, 0);
        if (bend.distanceToSqr(camera) < .88 * .88) return;
        float fade = smooth(age * 3) * smooth((3 - age) / 1.05f);
        brush.tube(tail, bend, .007f, .025f, MOSS, fade * .82f);
        brush.tube(bend, head, .025f, .012f, LICHEN, fade * .86f);
    }

    private static void impact(AncientFieldBrush brush, ClientLevel level, Vec3 origin, Vec3 normal,
                               float age, int seed, boolean resisted) {
        float fade = smooth((8 - age) / 8);
        brush.arc(normal.scale(.045), normal, .17f + age * .13f, .087f, seed % 360,
                resisted ? 164 : 276, fade, LICHEN);
        if (resisted) return;
        if (age < 4) {
            float recoil = smooth((4 - age) / 4);
            brush.arc(normal.scale(.063), normal, .18f + age * .10f, .09f,
                    seed % 360 + 64, 228, recoil * .84f, ACID);
            Vec3 seamRight = side(normal), seamUp = normal.cross(seamRight);
            AncientInlay blight = AncientCinder.local(brush);
            for (int i = 0; i < 5; i++) {
                double angle = seed * .11 + i * 2.39996;
                Vec3 base = normal.scale(.07);
                Vec3 crack = base.add(seamRight.scale(Math.cos(angle)).add(seamUp.scale(Math.sin(angle)))
                        .scale(.24 + (.12 + i * .017) * age));
                if (clear(level, origin.add(base), origin.add(crack))) {
                    AncientCinder.blight(blight, base, crack, normal, age / 4, recoil);
                }
            }
        }
        Vec3 right = side(normal), up = normal.cross(right);
        int count = brush.detail > .72f ? 11 : 6;
        for (int i = 0; i < count; i++) {
            double angle = i * 2.39996 + seed * .19;
            Vec3 direction = right.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            double speed = .072 + (i % 4) * .021;
            Vec3 start = normal.scale(.055);
            Vec3 next = start.add(normal.scale(age * .044)).add(direction.scale(age * speed))
                    .add(0, age * .045 - age * age * .009, 0);
            if (clear(level, origin.add(start), origin.add(next)))
                rock(brush, next, direction, .045f + (i % 3) * .017f, .15f, angle + age * .35, ASH, fade, LICHEN);
        }
    }

    private static void rock(AncientFieldBrush brush, Vec3 at, Vec3 axis, float width, float length,
                             double spin, int stone, float opacity, int seam) {
        if (opacity <= .01f) return;
        Matrix4f matrix = brush.matrix();
        EnergyGeometry.Sink faces = brush.sink();
        Vec3 shoulder = at.add(axis.scale(length * .08));
        Vec3 tip = at.add(axis.scale(length * .66));
        Vec3 heel = at.subtract(axis.scale(length * .40));
        Vec3 right = side(axis), up = axis.cross(right);
        Vec3[] middle = new Vec3[5];
        for (int i = 0; i < middle.length; i++) {
            double angle = spin + i * (Math.PI * 2 / middle.length);
            double stretch = width * (i % 2 == 0 ? 1 : .77);
            middle[i] = shoulder.add(right.scale(Math.cos(angle) * stretch)).add(up.scale(Math.sin(angle) * stretch));
        }
        for (int i = 0; i < middle.length; i++) {
            Vec3 a = middle[i], b = middle[(i + 1) % middle.length];
            face(faces, matrix, a, b, tip, shade(stone, 1.22f - (i % 3) * .22f), opacity);
            face(faces, matrix, b, a, heel, shade(stone, .84f - (i % 3) * .13f), opacity);
        }
        // Two short cuts on adjoining faces keep the shell dark and let the colour read through it.
        Vec3 corner = middle[0].lerp(middle[1], .27);
        Vec3 outward = corner.subtract(shoulder).scale(.038);
        Vec3 notch = corner.add(outward);
        Vec3 ridge = corner.lerp(tip, .52).add(outward);
        brush.tube(corner.lerp(heel, .31).add(outward), notch, width * .038f, width * .055f, seam, opacity * .78f);
        brush.tube(notch, ridge, width * .046f, width * .016f, LICHEN, opacity * .68f);
    }

    private static int shade(int rgb, float scale) {
        return (int) ((rgb >> 16 & 255) * scale) << 16 | (int) ((rgb >> 8 & 255) * scale) << 8
                | (int) ((rgb & 255) * scale);
    }

    private static void face(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 a, Vec3 b, Vec3 c, int rgb, float alpha) {
        vertex(out, matrix, a, 0, 0, rgb, alpha);
        vertex(out, matrix, b, 1, 0, rgb, alpha);
        vertex(out, matrix, c, 1, 1, rgb, alpha);
        vertex(out, matrix, c, 1, 1, rgb, alpha);
    }

    private static void line(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 a, Vec3 b, float width, int rgb, float alpha, float u) {
        Vec3 half = UP.cross(b.subtract(a)).normalize().scale(width * .5);
        if (Math.abs(a.y - b.y) > .10) {
            // Keep each shoulder at its own floor height. Depth clips the lower tip if it reaches the riser.
            Vec3 lowerTip = a.lerp(b, .26);
            Vec3 upperTip = a.lerp(b, .74);
            flatLine(out, matrix, a, new Vec3(lowerTip.x, a.y, lowerTip.z), half, rgb, alpha * .75f, u);
            flatLine(out, matrix, new Vec3(upperTip.x, b.y, upperTip.z), b, half, rgb, alpha * .75f, u + .35f);
            return;
        }
        flatLine(out, matrix, a, b, half, rgb, alpha, u);
    }

    private static void flatLine(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 a, Vec3 b, Vec3 half, int rgb, float alpha, float u) {
        vertex(out, matrix, a.subtract(half), u, 0, rgb, alpha);
        vertex(out, matrix, b.subtract(half), u + .48f, 0, rgb, alpha);
        vertex(out, matrix, b.add(half), u + .48f, 1, rgb, alpha);
        vertex(out, matrix, a.add(half), u, 1, rgb, alpha);
    }

    private static void vertex(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 point, float u, float v, int rgb, float alpha) {
        EnergyGeometry.vertex(out, matrix, (float) point.x, (float) point.y, (float) point.z, u, v,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    private static boolean clear(ClientLevel level, Vec3 a, Vec3 b) {
        return clip(level, a, b).getType() == HitResult.Type.MISS;
    }

    private static BlockHitResult clip(ClientLevel level, Vec3 a, Vec3 b) {
        return level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
    }

    private static float smooth(float t) {
        float x = Mth.clamp(t, 0, 1);
        return x * x * (3 - 2 * x);
    }
}
