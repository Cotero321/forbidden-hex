package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import org.joml.Matrix4f;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

/** World-space fire tongues. Collision here only clips decorative geometry. */
final class AncientFlameBreathVisual implements AncientFxDirector.GraphEffect {
    private static final int FADE_TICKS = 6;
    private static final int HIT_TICKS = 6;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final double[] BEARINGS = {0, 2.65, 5.12, 1.37, 3.91};
    private static final ResourceLocation FIRE_A = new ResourceLocation("minecraft", "block/fire_0");
    private static final ResourceLocation FIRE_B = new ResourceLocation("minecraft", "block/fire_1");
    private static final float OUTER_STRIDE = 2.55f;
    private static final float CORE_STRIDE = 1.35f;
    private static final float FIRE_LIFETIME = 11.5f;

    private AncientSpellFx pulse;
    private FxFeedback.Assembly assembly;
    private AncientSpellFx hit;
    private long start;
    private long stop = Long.MAX_VALUE;
    private Vec3 mouth;
    private boolean sparks;

    @Override public boolean fadeOnStop() { return true; }

    @Override public void onEvent(ClientLevel level, AncientSpellFx event) {
        switch (event.phase()) {
            case PULSE -> {
                if (stop != Long.MAX_VALUE) return;
                if (pulse == null || event.worldTick() >= expiry() + FADE_TICKS || pulse.a().distanceToSqr(event.a()) > 16) {
                    start = event.worldTick();
                    mouth = null;
                    assembly = FxFeedback.Assembly.capture(level, event);
                }
                pulse = event;
            }
            case STOP, END -> stop = Math.min(stop, Math.min(event.worldTick(), level.getGameTime()));
            case HIT -> hit = event;
            default -> { }
        }
    }

    private long expiry() {
        return Math.min(stop, pulse.worldTick() + (int)pulse.p0() + 2);
    }

    @Override public boolean tick(ClientLevel level) {
        long now = level.getGameTime();
        if (hit == null) return pulse != null && now < expiry() + FADE_TICKS;
        long age = now - hit.worldTick() - (int)hit.p0();
        if (!sparks && age >= 0 && age < HIT_TICKS) {
            sparks = true;
            if (AncientDeclarativeFx.hasAsset(AncientDeclarativeFx.FX_IMPACT_BLOOM)) return age < HIT_TICKS;
            Vec3 point = hit.b();
            if (ClientVisualBudget.detailScale(level, point) > .5f) {
                Vec3 recoil = hit.a().subtract(point).normalize().scale(.036);
                for (int i = -1; i <= 1; i++)
                    AkaishiMagicParticles.photon(level, i == 0 ? 0xFFAA43 : 0xEA4818, point.x, point.y, point.z,
                            recoil.x + i * .028, recoil.y + .065, recoil.z - i * .019, .057f, 1f);
            }
        }
        return age < HIT_TICKS;
    }

    @Override public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        float partial = frame.partialTick();
        Vec3 camera = frame.camera().getPosition();
        if (hit != null) {
            renderHit(level, frame, pass, camera, level.getGameTime() - hit.worldTick() - hit.p0() + partial);
            return;
        }
        if (pulse == null || !(level.getEntity(pulse.casterId()) instanceof LivingEntity caster)) return;
        float age = level.getGameTime() - start + partial;
        float closing = (level.getGameTime() - expiry() + partial) / FADE_TICKS;
        float detail = ClientVisualBudget.detailScale(level, pulse.nearest(camera));
        if (age < 0 || closing >= 1 || detail <= 0) return;

        boolean feeding = stop == Long.MAX_VALUE && closing < 0;
        if (feeding) mouth = assembly == null ? null : assembly.sample(level, pulse, frame);
        if (mouth == null) return;
        Vec3 serverAxis = pulse.b().subtract(pulse.a());
        Vec3 span = pulse.b().subtract(mouth);
        double distance = span.length();
        if (distance < .06 || span.dot(serverAxis) <= .002) return;
        Vec3 eye = caster.getEyePosition(partial);
        if (clipFraction(level, caster, eye, mouth) < .96) return;
        Vec3 axis = span.scale(1 / distance);
        Vec3 side = axis.cross(Math.abs(axis.y) < .97 ? UP : new Vec3(1, 0, 0)).normalize();
        Vec3 up = side.cross(axis);
        Vec3 offset = mouth.subtract(camera);
        Matrix4f matrix = new Matrix4f(frame.poseStack().last().pose())
                .translate((float) offset.x, (float) offset.y, (float) offset.z);
        var atlas = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
        var first = atlas.apply(FIRE_A);
        var second = atlas.apply(FIRE_B);
        // Freeze the last eligible birth at shutdown. Partial ticks must not admit
        // a new ember on the boundary, even when STOP arrived ahead of the local clock.
        float lastEmission = feeding ? age : Math.nextDown((float) (expiry() - start));
        boolean detailed = detail > .5f;
        int count = detailed ? BEARINGS.length : 3;
        float surge = 1f - FxEnvelope.smooth((level.getGameTime() - pulse.worldTick() + partial) / 4);
        double[] throat = {0};

        pass.material(ForbiddenVisualMaterials.FLAME_BREATH, TextureAtlas.LOCATION_BLOCKS, fire -> {
        for (int lane = 0; lane < count; lane++) {
            double theta = BEARINGS[lane];
            Vec3 radial = side.scale(Math.cos(theta)).add(up.scale(Math.sin(theta)));
            boolean core = lane == 0;
            double spread = core ? .015 : lane == 1 ? .12 : .19;
            Vec3 reach = axis.add(radial.scale(spread)).scale(distance);
            double laneLength = distance * clipFraction(level, caster, mouth, mouth.add(reach));
            if (core) throat[0] = laneLength;
            float stride = core ? CORE_STRIDE : OUTER_STRIDE;
            int birth = Mth.floor((lastEmission - lane * .57f) / stride);
            int capacity = core ? 9 : 5;
            // Each virtual ember keeps the same birth time and shape seed as the frame rate varies.
            for (int i = 0; i < capacity && birth >= 0; i++, birth--) {
                float life = age - (birth * stride + lane * .57f);
                if (life < 0 || life >= FIRE_LIFETIME) continue;
                double phase = birth * 2.399963 + lane * 1.71;
                double x = life * (core ? .74 + .032 * Math.sin(phase) : .60 + .072 * Math.cos(phase));
                double remaining = laneLength - x;
                if (remaining < .08) continue;
                float evolve = life / FIRE_LIFETIME;
                float strength = (1f - FxEnvelope.smooth((evolve - .55f) / .45f))
                        * (1 - FxEnvelope.smooth(closing)) * (.88f + .12f * surge);
                double curl = evolve * evolve;
                double radialOffset = x * spread * (.58 + .42 * evolve)
                        + (.11 + .11 * evolve) * evolve * Math.sin(phase + life * .58);
                Vec3 base = axis.scale(x).add(radial.scale(radialOffset)).add(up.scale(curl * .38));
                Vec3 flameUp = axis.add(up.scale(.26 + curl * 1.05)).add(radial.scale(.16 * Math.cos(phase))).normalize();
                // Face the viewer around the flame's up axis. Its birth, thrust and curl remain world-space.
                Vec3 viewOffset = offset.add(base);
                Vec3 transverse = flameUp.cross(viewOffset).normalize();
                if (transverse.lengthSqr() < .001) transverse = side;
                Vec3 depth = flameUp.cross(transverse);
                double size = (core ? .19 + .32 * evolve : .19 + .38 * evolve) * (.92 + .16 * Math.sin(phase));
                double width = Math.min(size, .10 + Math.min(remaining, x) * .62);
                double height = Math.min((core ? .94 : .72) + .66 * evolve, remaining);
                float tint = core ? .86f + .14f * (1 - evolve) : .75f + .17f * (1 - evolve);
                float nearCamera = .72f + .28f * FxEnvelope.smooth(((float)viewOffset.length() - .45f) / 1.05f);
                float opacity = strength * (core ? .94f : .81f) * nearCamera;
                var sprite = ((birth + lane) & 1) == 0 ? first : second;
                double twist = .25 * Math.cos(phase + evolve * 2.4);
                Vec3 plate = transverse.scale(Math.cos(twist)).add(depth.scale(Math.sin(twist)));
                flameQuad(fire, matrix, sprite, base, flameUp.scale(height), plate.scale(width), tint, opacity);
                if (detailed && !core && evolve > .18 && ((birth + lane) & 1) == 0) {
                    Vec3 cross = flameUp.cross(plate);
                    flameQuad(fire, matrix, sprite == first ? second : first, base, flameUp.scale(height * .86),
                            cross.scale(width * .71), tint * .80f, opacity * .46f);
                }
            }
        }
        // A short physical flame attached to the crown while the stream is fed.
        if (feeding) {
            double height = laneTip(level, caster, axis, distance);
            if (height > .06) {
                float root = FxEnvelope.smooth((age + .6f) / 1.8f);
                Vec3 rootAxis = axis.add(up.scale(.12)).normalize().scale(height);
                Vec3 rootWidth = rootAxis.cross(offset).normalize();
                if (rootWidth.lengthSqr() < .001) rootWidth = side;
                flameQuad(fire, matrix, first, Vec3.ZERO, rootAxis, rootWidth.scale(.14), 1f, root);
                flameQuad(fire, matrix, second, Vec3.ZERO, rootAxis.scale(.74), up.scale(.09), .92f, .66f * root);
            }
        }
        });
        pass.facets(out -> AncientCinder.jet(AncientInlay.local(out, matrix, detail), axis, side, up, throat[0], age,
                lastEmission, (1 - FxEnvelope.smooth(closing)) * (.80f + .20f * surge)));
    }

    private double laneTip(ClientLevel level, LivingEntity caster, Vec3 axis, double distance) {
        double shortReach = Math.min(distance, .92);
        return shortReach * clipFraction(level, caster, mouth, mouth.add(axis.scale(shortReach)));
    }

    private void renderHit(ClientLevel level, VisualPipelineFrame frame, AncientPass pass, Vec3 camera, float age) {
        if (age < 0 || age >= HIT_TICKS) return;
        float detail = ClientVisualBudget.detailScale(level, hit.b());
        if (detail <= 0) return;
        Vec3 toward = hit.a().subtract(hit.b()).normalize();
        Vec3 anchor = hit.b().add(toward.scale(.25 + .023 * age));
        Vec3 p = anchor.subtract(camera);
        Matrix4f base = new Matrix4f(frame.poseStack().last().pose());
        pass.facets(out -> AncientCinder.kindle(AncientInlay.at(out, base, camera, anchor, detail),
                toward, age / HIT_TICKS, .53, hit.instance()));
        Matrix4f pose = new Matrix4f(base).translate((float) p.x, (float) (p.y + .03 * age), (float) p.z)
                .rotate(frame.camera().rotation());
        var atlas = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
        float glow = FxEnvelope.env(age + .5f, 1, 0, HIT_TICKS - 1);
        pass.material(ForbiddenVisualMaterials.FLAME_BREATH, TextureAtlas.LOCATION_BLOCKS, out -> {
            for (int i = -1; i <= 1; i++) {
                double spread = .045 * i * (1 + age);
                flameQuad(out, pose, atlas.apply(i == 0 ? FIRE_A : FIRE_B),
                        new Vec3(spread, -.12, 0), new Vec3(spread * .8, .29 + .038 * age - .05 * Math.abs(i), 0),
                        new Vec3(.11, 0, 0), i == 0 ? 1f : .77f, glow);
            }
        });
    }

    private static void flameQuad(EnergyGeometry.Sink out, Matrix4f matrix, TextureAtlasSprite sprite,
            Vec3 base, Vec3 glowAxis, Vec3 halfWidth, float heat, float opacity) {
        // Split at the feet of the flame so the animation retains its jagged outline without a square base.
        Vec3 shoulder = base.add(glowAxis.scale(.23));
        Vec3 tip = base.add(glowAxis);
        // Keep samples inside this animated sprite even when the shader filters over fractions of a texel.
        float du = (sprite.getU1() - sprite.getU0()) * .51f / sprite.contents().width();
        float dv = (sprite.getV1() - sprite.getV0()) * .51f / sprite.contents().height();
        float u0 = sprite.getU0() + du, u1 = sprite.getU1() - du;
        float v0 = sprite.getV0() + dv, v1 = sprite.getV1() - dv;
        float shoulderV = Mth.lerp(.77f, v0, v1);
        flameStrip(out, matrix, base, shoulder, halfWidth.scale(.64), halfWidth, u0, u1, v1, shoulderV, heat, 0, opacity);
        flameStrip(out, matrix, shoulder, tip, halfWidth, halfWidth.scale(.91), u0, u1, shoulderV, v0, heat, opacity, opacity * .82f);
    }

    private static void flameStrip(EnergyGeometry.Sink out, Matrix4f matrix,
            Vec3 a, Vec3 b, Vec3 wa, Vec3 wb, float u0, float u1, float va, float vb, float heat, float aa, float ab) {
        fireVertex(out, matrix, a.subtract(wa), u0, va, heat, aa);
        fireVertex(out, matrix, a.add(wa), u1, va, heat, aa);
        fireVertex(out, matrix, b.add(wb), u1, vb, heat, ab);
        fireVertex(out, matrix, b.subtract(wb), u0, vb, heat, ab);
    }

    private static void fireVertex(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 at, float u, float v, float heat, float alpha) {
        EnergyGeometry.vertex(out, matrix, (float)at.x, (float)at.y, (float)at.z, u, v,
                1, heat, heat * heat, alpha);
    }

    private static double clipFraction(ClientLevel level, LivingEntity caster, Vec3 from, Vec3 to) {
        var block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        if (block.getType() == HitResult.Type.MISS) return 1;
        double length = from.distanceTo(to);
        return length < .001 ? 0 : Mth.clamp((from.distanceTo(block.getLocation()) - .035) / length, 0, 1);
    }

}
