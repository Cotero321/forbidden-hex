package com.example.akaishi.forbidden.forge.magic.visual;

import com.example.akaishi.forbidden.magic.ancient.AncientCastFx;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientPrism;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** IV12. The gaps between the six claws are deliberate: the field is not a collision wall. */
final class AncientPrisonVisual {
    private static final int SECTORS = 6, STEPS = 4;
    private static final Vec3 DOWN = new Vec3(0, -1, 0);
    private static final int DUSK = 0x241632, VIOLET = 0xab58cd, EDGE = 0xe9b3ff;
    private final long birth;
    private boolean sampled;
    private final Vec3[][] foot = new Vec3[SECTORS][STEPS + 1];
    private final boolean[] open = new boolean[SECTORS];

    AncientPrisonVisual(long birth) {
        this.birth = birth;
    }

    void refresh(ClientLevel level, AncientCastFx effect) {
        sampled = false;
        ensureSampled(level, effect);
    }

    // At most once per lease, including a viewer entering range partway through.
    void ensureSampled(ClientLevel level, AncientCastFx effect) {
        if (sampled || ClientVisualBudget.detailScale(level, effect.to()) <= 0) return;
        sampled = true;
        Vec3 origin = effect.to();
        for (int i = 0; i < SECTORS; i++) {
            Vec3[] strip = foot[i];
            for (int j = 0; j <= STEPS; j++) {
                double angle = Math.toRadians(i * 60 + (j - 2) * 11);
                Vec3 flat = new Vec3(Math.cos(angle), 0, Math.sin(angle)).scale(effect.size() - .04);
                strip[j] = floor(level, origin, flat);
            }
            Vec3 root = strip[STEPS / 2];
            open[i] = false;
            if (root == null) continue;
            Vec3 base = origin.add(root);
            Vec3 high = base.add(0, 1.52, 0);
            open[i] = clear(level, base, high) && clear(level, high, high.add(inward(root).scale(.84)));
        }
    }

    private static Vec3 floor(ClientLevel level, Vec3 origin, Vec3 delta) {
        Vec3 probe = origin.add(delta);
        if (!level.hasChunkAt(BlockPos.containing(probe))) return null;
        var hit = level.clip(clip(probe.add(0, .60, 0), probe.add(0, -1.06, 0)));
        if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() != Direction.UP) return null;
        Vec3 point = hit.getLocation().add(0, .037, 0);
        double y = Math.max(origin.y, point.y) + .08;
        return clear(level, new Vec3(origin.x, y, origin.z), new Vec3(point.x, y, point.z))
                ? point.subtract(origin) : null;
    }

    private static boolean clear(ClientLevel level, Vec3 from, Vec3 to) {
        return level.clip(clip(from, to)).getType() == HitResult.Type.MISS;
    }

    private static ClipContext clip(Vec3 from, Vec3 to) {
        return new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null);
    }

    private static Vec3 inward(Vec3 at) {
        return new Vec3(-at.x, 0, -at.z).normalize();
    }

    /** Untextured dusk/violet facets: ground claws, raised hooks, and the central crystal seal. */
    void renderFacets(VisualPipelineFrame frame, EnergyGeometry.Sink out, AncientCastFx effect, float detail) {
        float age = frame.level().getGameTime() - birth + frame.partialTick();
        if (!sampled || age < 0) return;
        Vec3 relative = effect.to().subtract(frame.camera().getPosition());
        Matrix4f matrix = new Matrix4f(frame.poseStack().last().pose())
                .translate((float) relative.x, (float) relative.y, (float) relative.z);
        for (int pass = 0; pass < 2; pass++) {
            boolean light = pass == 1;
            for (int i = 0; i < SECTORS; i++) {
                Vec3[] strip = foot[i];
                float rise = FxEnvelope.smooth((age - i % 3 * 1.15f) / 6);
                float glow = .5f + .5f * (float) Math.cos(age * .16 - i * Math.PI / 3);
                float ground = FxEnvelope.smooth((age + .7f - i % 3 * .6f) / 3);
                if (ground <= .01f) continue;
                for (int j = 1; j <= STEPS; j++) {
                    Vec3 a = strip[j - 1], b = strip[j];
                    if (a == null || b == null || Math.abs(a.y - b.y) > .10) continue;
                    float left = (.25f - .10f * Math.abs(j - 3)) * ground;
                    float right = (.25f - .10f * Math.abs(j - 2)) * ground;
                    Vec3 p = a.add(inward(a).scale(left)), q = b.add(inward(b).scale(right));
                    if (light) {
                        quad(out, matrix, a, b, b.lerp(q, .24), a.lerp(p, .24),
                                VIOLET, ground * (.61f + .28f * glow));
                    } else {
                        quad(out, matrix, a, b, q, p, effect.rgb(), ground * .83f);
                    }
                }
                if (open[i] && rise > .01f && (detail > .5f || i % 3 == 0))
                    claw(out, matrix, strip[STEPS / 2], rise, glow, effect.rgb(), light);
            }
            // The dart emitter remains above the real field origin, including a mid-air impact.
            if (light) seal(out, matrix, age, detail);
        }
    }

    /** Cut-glass prism foil pieces sampled from AncientPrism.TEXTURE: hub wheel, clasps, and barbs. */
    void renderPrism(VisualPipelineFrame frame, EnergyGeometry.Sink foil, AncientCastFx effect, float detail) {
        if (detail <= .5f) return;
        float age = frame.level().getGameTime() - birth + frame.partialTick();
        if (!sampled || age < 0) return;
        Vec3 relative = effect.to().subtract(frame.camera().getPosition());
        Matrix4f matrix = new Matrix4f(frame.poseStack().last().pose())
                .translate((float) relative.x, (float) relative.y, (float) relative.z);
        float unfold = FxEnvelope.smooth(age / 6);
        float clear = FxEnvelope.smooth(((float) relative.add(0, .45, 0).length() - .5f) / 1.5f);
        Matrix4f hub = new Matrix4f(matrix).translate(0, .45f, 0);
        // The hub is suspended at the dart emitter. It can exist even if the spell landed in air.
        float size = (.83f + .05f * (float) Math.cos(age * .18)) * unfold;
        Matrix4f iris = new Matrix4f(hub).rotateX((float) Math.PI * .5f).rotateZ(age * -.055f);
        AncientPrism.WHEEL.stamp(foil, iris, size, .77f * unfold * clear, 0xCC99FF);
        AncientPrism.LATCH.stamp(foil, new Matrix4f(hub).rotate(frame.camera().rotation()).rotateZ(age * .08f),
                .39f * unfold, .92f * unfold * clear, 0xFFDF83);
        for (int i = 0; i < SECTORS; i++) {
            float angle = i * (float) Math.PI / 3 - age * .055f;
            Matrix4f barb = new Matrix4f(hub).rotateY(angle).translate(size * .89f, 0, 0)
                    .rotateX(.46f).rotateZ(-.95f);
            AncientPrism.CROOK.stamp(foil, barb, .30f * unfold, .86f * unfold * clear,
                    (i & 1) == 0 ? EDGE : 0xFFDE94);
        }
        for (int i = 0; i < SECTORS; i++) {
            if (!open[i]) continue;
            float rise = FxEnvelope.smooth((age - i % 3 * 1.15f) / 6);
            if (rise <= .01f) continue;
            Vec3 root = foot[i][STEPS / 2];
            Vec3 p = root.add(inward(root).scale(.074)).add(0, .78 * rise, 0);
            float near = FxEnvelope.smooth(((float) frame.camera().getPosition()
                    .distanceTo(effect.to().add(p)) - .5f) / 1.5f);
            Matrix4f clasp = new Matrix4f(matrix).translate((float) p.x, (float) p.y, (float) p.z)
                    .rotateY((float) (-i * Math.PI / 3 + Math.PI / 2));
            AncientPrism.LATCH.stamp(foil, clasp, .28f * rise, .95f * near * rise, 0xFFDF83);
        }
    }

    private static void claw(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 root, float rise, float glow,
                             int ink, boolean light) {
        Vec3 forward = inward(root);
        Vec3 side = new Vec3(-forward.z, 0, forward.x);
        Vec3 base = root.add(forward.scale(.115));
        Vec3 knee = base.subtract(forward.scale(.056)).add(0, .77 * rise, 0);
        Vec3 joint = knee.add(forward.scale(.247 * rise)).add(0, .54 * rise, 0);
        Vec3 tip = joint.add(forward.scale((.39 + .094 * glow) * rise)).add(0, -(.085 + .16 * glow) * rise, 0);
        Vec3 hook = forward.scale(.54).add(DOWN.scale(.88));
        edge(out, matrix, base, knee, side, forward, forward, .22, .145, ink, light, rise, glow);
        edge(out, matrix, knee, joint, side, forward, hook, .145, .15, ink, light, rise, glow);
        edge(out, matrix, joint, tip, side, hook, DOWN, .15, 0, ink, light, rise, glow);
        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 spur = knee.add(side.scale(.34 * sign * rise)).add(0, .19 * rise, 0);
            Vec3 fang = spur.add(forward.scale(.35 * rise)).add(0, .19 * rise, 0);
            edge(out, matrix, knee, spur, DOWN, forward, forward, .11, .096,
                    ink, light, rise, glow);
            edge(out, matrix, spur, fang, side, forward, hook, .095, 0,
                    ink, light, rise, glow);
        }
    }

    private static void edge(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 a, Vec3 b, Vec3 side,
                             Vec3 normalA, Vec3 normalB, double wa, double wb, int ink, boolean light, float alpha, float glow) {
        Vec3 ridgeA = a.add(normalA.scale(wa * .84)), ridgeB = b.add(normalB.scale(wb * .84));
        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 p = a.add(side.scale(wa * sign)), q = b.add(side.scale(wb * sign));
            if (light) {
                quad(out, matrix, ridgeA, ridgeB, ridgeB.lerp(q, .22), ridgeA.lerp(p, .22),
                        EDGE, alpha * (.67f + .3f * glow));
            } else {
                quad(out, matrix, ridgeA, ridgeB, q, p, sign < 0 ? ink : VisualMath.mixRgb(ink, VIOLET, .65f), .89f * alpha);
                quad(out, matrix, p, q, b.subtract(normalB.scale(wb * .57)), a.subtract(normalA.scale(wa * .57)),
                        sign < 0 ? DUSK : ink, .89f * alpha);
            }
        }
    }

    private static void seal(EnergyGeometry.Sink out, Matrix4f matrix, float age, float detail) {
        float alpha = FxEnvelope.smooth((age + .5f) / 3);
        Vec3 top = new Vec3(0, .72, 0), bottom = new Vec3(0, .18, 0);
        int teeth = detail <= .5f ? 2 : 4;
        for (int i = 0; i < teeth; i++) {
            double angle = i * Math.PI * 2 / teeth - age * .055;
            Vec3 axis = new Vec3(Math.cos(angle), 0, Math.sin(angle));
            Vec3 outcrop = axis.scale(.22).add(0, .45, 0);
            Vec3 inside = axis.scale(.128).add(0, .45, 0);
            int color = i % 2 == 0 ? EDGE : VIOLET;
            quad(out, matrix, top, outcrop, inside, top, color, .89f * alpha);
            quad(out, matrix, bottom, inside, outcrop, bottom, color, .89f * alpha);
        }
    }

    private static void quad(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int rgb, float alpha) {
        vertex(out, matrix, a, 0, 0, rgb, alpha);
        vertex(out, matrix, b, 1, 0, rgb, alpha);
        vertex(out, matrix, c, 1, 1, rgb, alpha);
        vertex(out, matrix, d, 0, 1, rgb, alpha);
    }

    private static void vertex(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 p, float u, float v, int rgb, float alpha) {
        EnergyGeometry.vertex(out, matrix, (float) p.x, (float) p.y, (float) p.z, u, v,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }
}
