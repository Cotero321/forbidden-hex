package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.motion.MotionSequence;
import com.example.akaishi.forbidden.visual.api.client.post.SceneOptics;
import com.example.akaishi.forbidden.visual.api.client.preview.FxPreviewScene;
import com.example.akaishi.forbidden.visual.api.client.post.SoftIntersection;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.render.VisualRenderTypes;
import com.example.akaishi.forbidden.visual.api.math.VisualColor;
import com.example.akaishi.forbidden.visual.api.timeline.FxCurve;
import com.example.akaishi.forbidden.visual.api.timeline.FxTimeline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.ArrayDeque;
import java.util.List;

/** A visual rig, never a spell. All anchor points are fixed in the world at launch. */
final class StarTide implements FxPreviewScene {
    private enum Part { IRIS, HEART, WAKE, BREAK, ECHO, SHARDS, VEIL, LIGHT }
    private static final ResourceLocation VEIL = new ResourceLocation(AkaishiMod.MOD_ID, "textures/visual/astral_flow.png");
    private static final FxTimeline<Part> ECHO = new FxTimeline.Builder<Part>().add(0, 3, 23, Part.ECHO).build();
    static final FxTimeline<Part> TRACK = new FxTimeline.Builder<Part>()
            .add(0, 0, 32, Part.IRIS).add(0, 1, 58, Part.HEART)
            .add(22, 2, 29, Part.WAKE).add(42, 3, 40, Part.BREAK)
            .child(43, ECHO, 3, 7).add(42, 4, MotionSequence.DURATION, Part.SHARDS)
            .add(0, 5, 87, Part.VEIL).add(0, 6, 100, Part.LIGHT).build();
    private static final FxCurve OPEN = FxCurve.of(new FxCurve.Key(0, 0), new FxCurve.Key(13, 1),
            new FxCurve.Key(21, .78f), new FxCurve.Key(32, 1.38f));
    private static final FxCurve FLIGHT = FxCurve.of(new FxCurve.Key(22, 0, FxCurve.Ease.BEZIER, .21f, .02f, .67f, .56f),
            new FxCurve.Key(42, 1));
    private final Vec3 start, end, right, forward;
    private final float yaw;
    private MotionSequence motion;
    private TidePreset preset;
    private FxCurve energy;
    private final ArrayDeque<TidePreset> edits = new ArrayDeque<>();

    StarTide(Vec3 center, Vec3 look, TidePreset preset) {
        forward = look;
        right = forward.cross(new Vec3(0, 1, 0)).normalize();
        yaw = (float) Math.atan2(-look.x, -look.z);
        start = center.add(right.scale(-1.95)).add(0, 1.53, 0);
        end = center.add(right.scale(1.65)).add(forward.scale(.45)).add(0, 1.18, 0);
        update(preset);
    }

    void update(TidePreset next) {
        if (motion == null || next.seed() != preset.seed()) {
            clear();
            motion = new MotionSequence(next.seed(), end, right.add(forward.scale(.3)).normalize(), ForbiddenVisualBudgets.SPELL);
        }
        preset = next;
        FxStudio.preset = next;
        energy = next.energy();
    }

    void replacePreset(TidePreset next) {
        if (preset.equals(next)) return;
        if (edits.size() >= 32) edits.removeLast();
        edits.push(preset);
        update(next);
    }

    @Override public FxPreviewScene.Editor editor() {
        return new FxPreviewScene.Editor() {
            private final String[] ids = {"tint", "size", "lift", "gain", "crest", "fall", "seed"};

            @Override public List<FxPreviewScene.Parameter> parameters() {
                return List.of(
                        parameter("tint", preset.tint(), 0, 3, 1),
                        parameter("size", preset.size(), 40, 160, 5),
                        parameter("lift", preset.lift(), 0, 200, 5),
                        parameter("gain", preset.gain(), 0, 150, 5),
                        parameter("crest", preset.crest(), 0, 150, 5),
                        parameter("fall", preset.fall(), 0, 150, 5),
                        parameter("seed", preset.seed(), 0, 9999, 1));
            }

            private FxPreviewScene.Parameter parameter(String id, int value, int min, int max, int step) {
                return new FxPreviewScene.Parameter(id, value, min, max, step);
            }

            @Override public boolean adjust(String id, int direction) {
                int index = index(id);
                if (index < 0 || direction == 0) return false;
                TidePreset next = preset.edit(index, direction);
                return replace(next);
            }

            @Override public boolean set(String id, int value) {
                int index = index(id);
                if (index < 0) return false;
                int current = preset.value(index);
                if (value == current) return false;
                TidePreset next = preset.withValue(index, value);
                return replace(next);
            }

            @Override public boolean undo() {
                if (edits.isEmpty()) return false;
                update(edits.pop());
                return true;
            }

            @Override public boolean reset() {
                if (preset.equals(TidePreset.DEFAULT)) return false;
                if (edits.size() >= 32) edits.removeLast();
                edits.push(preset);
                update(TidePreset.DEFAULT);
                return true;
            }

            private boolean replace(TidePreset next) {
                if (preset.equals(next)) return false;
                if (edits.size() >= 32) edits.removeLast();
                edits.push(preset);
                update(next);
                return true;
            }

            private int index(String id) {
                for (int i = 0; i < ids.length; i++) if (ids[i].equals(id)) return i;
                return -1;
            }
        };
    }

    @Override public String id() { return "star_tide"; }
    @Override public int duration() { return TRACK.duration(); }
    @Override public void clear() { if (motion != null) motion.clear(); }
    @Override public String diagnostics() { return motion.diagnostics(); }
    @Override public void tick(ClientLevel level, int age) { if (preset.visible(4)) motion.tick(level, age - 42); }

    private Vec3 path(float age) {
        float t = FLIGHT.value(age);
        return start.lerp(end, t).add(0, Math.sin(Math.PI * t) * preset.lift() * .009, 0);
    }

    private static float ramp(float t) { return FxCurve.Ease.SMOOTH.apply(Math.max(0, Math.min(1, t))); }

    @Override public void draw(PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffer, float age) {
        Vec3 origin = path(age);
        float detail = ClientVisualBudget.detailScale(frame.level(), origin);
        if (detail <= 0 || age >= TRACK.duration()) return;
        float power = Math.min(1f, energy.value(age) * preset.gain() * .01f);
        if (preset.visible(6) && power > .005f && detail >= .65f) {
            float burst = ramp((age - 41) / 2) * ramp((58 - age) / 14);
            SceneOptics.submit(frame, new SceneOptics.Field(origin, (1.45f + burst) * preset.scale(), age,
                    preset.color(), .85f * power, .7f * power, .4f * power, (.04f + burst * .12f) * power,
                    .33f * burst * power, .45f * burst * power));
            if (detail > .8f && age > 26 && age < 49) {
                float residue = ramp((age - 26) / 6) * ramp((49 - age) / 14);
                SceneOptics.submit(frame, new SceneOptics.Field(start, .97f * preset.scale(), age - 26,
                        0xffcf80, .18f * residue, .2f * residue, 0, .026f * residue, 0, 0));
            }
        }
        if (preset.visible(4)) motion.draw(frame, buffer, age - 42);
        PoseStack pose = frame.poseStack();
        Vec3 eye = frame.camera().getPosition();
        TRACK.sample(age, preset.layers(), preset.seed(), (cue, local, seed) -> {
            Part part = cue.data();
            if (part == Part.LIGHT || part == Part.SHARDS) return;
            Vec3 base = (part == Part.IRIS || part == Part.WAKE ? start : origin).subtract(eye);
            pose.pushPose();
            try {
                pose.translate(base.x, base.y, base.z);
                if (part == Part.WAKE) {
                    wake(pose, body(buffer), age, detail);
                    return;
                }
                pose.mulPose(Axis.YP.rotation(yaw));
                float s = preset.scale();
                pose.scale(s, s, s);
                switch (part) {
                    case IRIS -> iris(pose, body(buffer), local, detail);
                    case HEART -> heart(pose, body(buffer), age, power);
                    case BREAK -> fracture(pose, body(buffer), local, seed, detail);
                    case ECHO -> echo(pose, body(buffer), local, cue.tick());
                    case VEIL -> {
                        if (detail >= .65f && power > .01f && ClientVisualShaders.available(ClientVisualShaders.ASTRAL_FLOW)) {
                            buffer.endBatch();
                            SoftIntersection.flush(VisualMaterials.ASTRAL_FLOW, ClientVisualShaders.ASTRAL_FLOW,
                                    frame.projection(), .28f, () -> {
                                        try {
                                            veil(pose, buffer, age, power);
                                        } finally {
                                            buffer.endBatch();
                                        }
                                    });
                        }
                    }
                    default -> { }
                }
            } finally {
                pose.popPose();
            }
        });
    }

    private static VertexConsumer body(MultiBufferSource.BufferSource buffer) {
        return buffer.getBuffer(VisualRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE));
    }

    private void iris(PoseStack p, VertexConsumer v, float t, float detail) {
        float a = ramp(t / 9) * ramp((32 - t) / 11);
        float radius = .94f * OPEN.value(t);
        if (radius < .01f) return;
        p.mulPose(Axis.YP.rotationDegrees(-21 - ramp(t / 24) * 22));
        p.mulPose(Axis.ZP.rotationDegrees(2.5f * t));
        p.scale(radius, radius, radius);
        var m = p.last().pose();
        EnergyGeometry.spiralArms(v, m, .04f, .85f, 3, .55f, 32, -t * 8, a * .48f, .26f, .69f, 1);
        EnergyGeometry.ringBand(v, m, .61f, .82f, 64, 0, 360, .03f * a, .68f * a, .08f, .13f, .42f);
        EnergyGeometry.ringBand(v, m, .806f, .83f, 64, 0, 360, a, .34f * a, .46f, .98f, 1);
        for (int i = 0; i < 6; i++) {
            float theta = 60f * i - t * 4;
            EnergyGeometry.ringBand(v, m, .975f, 1, 72, theta, 40, a, a * .62f, 1, .78f, .39f);
            EnergyGeometry.ringBand(v, m, .911f, .92f, 72, theta + 8, 46, a, a, .6f, .88f, 1);
        }
        if (detail > .65f) EnergyGeometry.runeRing(v, m, "STAR-TIDE", .69f, .097f, 1.3f * t, a, 1, .88f, .55f);
    }

    private void heart(PoseStack p, VertexConsumer v, float age, float power) {
        float a = ramp(age / 10) * ramp((58 - age) / 14);
        float size = .72f + .38f * power + .68f * ramp((age - 41) / 2) * ramp((50 - age) / 7);
        p.scale(size, size, size);
        var m = p.last().pose();
        int tint = preset.color();
        EnergyGeometry.disc(v, m, .62f, 36, a * .74f, 0, red(tint), green(tint), blue(tint));
        EnergyGeometry.starBand(v, m, .071f, .55f, 4, age * 1.55f, 360, a, 1, .91f, .73f);
        p.mulPose(Axis.ZP.rotationDegrees(age * 3.4f));
        p.mulPose(Axis.YP.rotationDegrees(age * 7));
        EnergyGeometry.cage(v, p, .25f, .014f, 32, a, .72f, .96f, 1);
        EnergyGeometry.crystal(v, p, .101f, .236f, a, 1, .87f, .42f);
        EnergyGeometry.crystal(v, p, .059f, .182f, a, 1, 1, .96f);
    }

    private static float red(int c) { return (c >> 16 & 255) / 255f; }
    private static float green(int c) { return (c >> 8 & 255) / 255f; }
    private static float blue(int c) { return (c & 255) / 255f; }

    private void wake(PoseStack p, VertexConsumer v, float t, float detail) {
        float fade = ramp((51 - t) / 9);
        for (int strand = 0; strand < (detail > .65f ? 3 : 1); strand++) {
            int id = strand;
            int color = id == 2 ? 0xffdb87 : preset.color();
            PathRibbon.emit(v, p.last().pose(), 24, 1, 1, f -> {
                float age = Math.min(t, 42) - (float) (f * Math.min(9, t - 22));
                Vec3 center = path(age).subtract(start);
                double phase = age * .86 + Math.PI * id;
                double spread = id == 0 ? 0 : .135 * Math.sin(f * Math.PI);
                center = center.add(forward.scale(spread * Math.cos(phase))).add(0, spread * Math.sin(phase), 0);
                double half = (id == 0 ? .075 : .024) * (1 - f) * fade * preset.scale();
                float a = (float) (fade * (1 - f * f));
                return new PathRibbon.Section(new PathRibbon.Edge(center.add(0, -half, 0), color, a * .58f),
                        new PathRibbon.Edge(center.add(0, half, 0), VisualColor.mix(color, 0xfff6dd, .85f), a));
            });
        }
    }

    private void fracture(PoseStack p, VertexConsumer v, float t, long seed, float detail) {
        float a = ramp((40 - t) / 36);
        float length = .14f + 1.58f * FxCurve.Ease.OUT.apply(t / 40);
        p.mulPose(Axis.ZP.rotationDegrees(-19));
        var m = p.last().pose();
        EnergyGeometry.starBand(v, m, .12f, 1.35f, 6, 0, 360, ramp((15 - t) / 12), 1, .86f, .41f);
        int n = detail < .7f ? 7 : 13;
        for (int i = 0; i < n; i++) {
            p.pushPose();
            try {
                p.mulPose(Axis.ZP.rotationDegrees(i * 137.51f + (seed & 31) + 1.3f * t));
                p.mulPose(Axis.XP.rotationDegrees(38 * (float) Math.cos(i * 3.8)));
                float l = length * (.67f + .25f * (float) Math.sin(i * 17.4));
                p.translate(0, l, 0);
                EnergyGeometry.crystal(v, p, .038f * a, (.31f - .23f * t / 40), a,
                        i % 3 == 0 ? 1 : .46f, .86f, i % 3 == 0 ? .36f : 1);
            } finally {
                p.popPose();
            }
        }
    }

    private static void echo(PoseStack p, VertexConsumer v, float t, int start) {
        float r = .22f + 1.5f * FxCurve.Ease.OUT.apply(t / 23);
        float a = ramp((23 - t) / 19);
        p.mulPose(Axis.YP.rotationDegrees(54 - (start - 43) * 6));
        p.mulPose(Axis.XP.rotationDegrees(17 + (start - 43) * 3));
        var m = p.last().pose();
        EnergyGeometry.ringBand(v, m, r - .17f, r, 64, 0, 360, 0, a * .65f, .24f, .67f, 1);
        for (int i = 0; i < 3; i++)
            EnergyGeometry.ringBand(v, m, r, r + .024f, 64, 120 * i + t * 5, 83, a, .5f * a, 1, .94f, .68f);
    }

    private void veil(PoseStack p, MultiBufferSource.BufferSource buffer, float age, float power) {
        float dissolve = ramp((age - 47) / 40);
        VertexConsumer v = buffer.getBuffer(VisualRenderTypes.material(VisualMaterials.ASTRAL_FLOW, VEIL,
                Map.of("Dissolve", dissolve, "Phase", age * .05f, "Strength", power * 1.35f)));
        p.mulPose(Axis.ZP.rotationDegrees(age * 2.5f));
        int c = preset.color();
        EnergyGeometry.texturedQuad(v, p.last().pose(), .64f + .37f * power + .72f * ramp((age - 42) / 12),
                .75f * power, red(c), green(c), blue(c));
    }
}
