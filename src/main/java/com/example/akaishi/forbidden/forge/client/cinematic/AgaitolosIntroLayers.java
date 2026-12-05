package com.example.akaishi.forbidden.forge.client.cinematic;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.example.akaishi.forbidden.cinematic.AgaitolosIntroStage;
import com.example.akaishi.forbidden.cinematic.StageAnchor;
import com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosRenderer;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ssakuracotero.umbralib.api.client.ClientVisualBudget;
import com.ssakuracotero.umbralib.api.client.geometry.EnergyGeometry;
import com.ssakuracotero.umbralib.api.client.render.VisualFxRenderer;
import com.ssakuracotero.umbralib.api.client.render.VisualMaterials;
import com.ssakuracotero.umbralib.api.material.VisualMaterial;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.Map;
import java.util.function.Consumer;

import static com.example.akaishi.forbidden.forge.client.cinematic.CinematicStageCamera.Marker.*;

public final class AgaitolosIntroLayers {
    private static final MultiBufferSource.BufferSource BUFFER = MultiBufferSource.immediate(new BufferBuilder(4096));
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final int TEAL = 0x329F9C;
    private static final int SILVER = 0xC1ECE9;
    private static final ResourceLocation FLAME_MATERIAL = id("agaitolos_intro_flame");
    private static final ResourceLocation COURT_FLAME_MATERIAL = id("agaitolos_intro_court_flame");
    private static final ResourceLocation SIDE_LIGHT = id("agaitolos_intro_side_light");
    private static final int BLADE_STEPS = 32;
    private static final int CROWN_STEPS = 16;
    private static final ResourceLocation[] BLADE_MATERIALS = new ResourceLocation[BLADE_STEPS + 1];
    private static final ResourceLocation[] CROWN_MATERIALS = new ResourceLocation[CROWN_STEPS + 1];
    private static final ResourceLocation FLAME = texture("soul_flame");
    private static final ResourceLocation REGALIA = texture("crown_regalia");
    private static final ResourceLocation BLADE_MASK = texture("blade_mask");
    private static final ResourceLocation WAVE = texture("wave_front");
    private static final ResourceLocation RIFT_MATERIAL = id("agaitolos_intro_rift");
    private static final FireRow[] ROWS = {
            new FireRow(5, 0, 1, 48, 309),
            new FireRow(9.9, -.5, 2.25, 28, 319),
            new FireRow(15, -1, 3.75, 8, 328)
    };

    private record FireRow(double width, double height, double depth, int lean, int bow) {}
    private static final int[] SIDES = {-1, 1};

    public static void registerMaterials() {
        VisualMaterials.register(FLAME_MATERIAL, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.ROYAL_FRACTURE, Map.of("GlowStrength", .92F,
                "forbidden_hex_FissureDensity", 7.5F, "forbidden_hex_FissureScroll", .42F,
                "forbidden_hex_CourtFlameMode", 1F)));
        VisualMaterials.register(COURT_FLAME_MATERIAL, new VisualMaterial(VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ForbiddenVisualShaders.ROYAL_FRACTURE, Map.of("GlowStrength", 1.15F,
                "forbidden_hex_FissureScroll", .42F, "forbidden_hex_CourtFlameMode", 2F)));
        VisualMaterials.register(RIFT_MATERIAL, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                ForbiddenVisualShaders.ROYAL_FRACTURE, Map.of("GlowStrength", .78F,
                "forbidden_hex_FissureDensity", 7.5F, "forbidden_hex_FissureScroll", .42F)));
        for (int i = 0; i <= BLADE_STEPS; i++) {
            float step = i / (float) BLADE_STEPS;
            float sweep = step <= .54F ? step / .54F * .72F : .72F + (step - .54F) / .46F * .33F;
            var id = BLADE_MATERIALS[i] = id("agaitolos_intro_blade_" + i);
            VisualMaterials.register(id, new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA,
                    ForbiddenVisualShaders.ROYAL_BLADE, Map.of("forbidden_hex_BladeGrain", .52F,
                    "forbidden_hex_BladeDrift", .76F, "forbidden_hex_BladeSweep", sweep,
                    "forbidden_hex_BladeConverge", Mth.clamp((step - .54F) / .46F, 0, 1))));
        }
        for (int i = 0; i <= CROWN_STEPS; i++) {
            var id = CROWN_MATERIALS[i] = id("agaitolos_intro_crown_" + i);
            VisualMaterials.register(id, regalia(Mth.lerp(i / (float) CROWN_STEPS, .15F, 1F)));
        }
        VisualMaterials.register(SIDE_LIGHT, regalia(.65F));
    }

    private static VisualMaterial regalia(float lock) {
        return new VisualMaterial(VisualMaterial.Pipeline.SHADER_ALPHA, ForbiddenVisualShaders.ROYAL_REGALIA,
                Map.of("forbidden_hex_RegaliaFlow", .72F, "forbidden_hex_CrownLock", lock));
    }

    private AgaitolosIntroLayers() {}

    static void renderPrelude(ClientLevel level, Camera camera, PoseStack pose, AgaitolosPrelude.Sample sample) {
        if (ClientVisualBudget.detailScale(level, sample.entry()) <= 0) return;
        begin(camera, pose);
        try {
            Vec3 side = new Vec3(sample.outward().z, 0, -sample.outward().x);
            Vec3 inward = sample.outward().scale(-1);
            for (int i = 0; i < 2; i++) {
                Vec3 base = sample.entry().add(inward.scale(i * 2.4));
                float strength = window(sample.age(), i * 10, 62, 12) * sample.opacity();
                for (int sign : SIDES) {
                    Vec3 step = surface(level, base.add(side.scale(sign * 2.4)));
                    if (step != null) fire(pose, step, side.scale(-sign), inward, 0.4, strength);
                }
            }
            Vec3 seam = surface(level, sample.entry().add(inward.scale(1.45)));
            if (seam != null) {
                float glow = window(sample.age(), 0, 46, 11) * sample.opacity() * .30F;
                ribbon(pose, VisualMaterials.EMISSIVE, EnergyGeometry.WHITE, seam.add(side.scale(-.76)),
                        seam.add(side.scale(.76)), inward.scale(.035), TEAL, SILVER, glow, glow);
            }
        } finally {
            finish(pose);
        }
    }

    static void render(ClientLevel level, Camera camera, PoseStack pose, CinematicClient.Frame frame,
                       float partialTick) {
        StageAnchor anchor = frame.start().anchor();
        double tick = frame.clipTick();
        Vec3 origin = anchor.position();
        Vec3 side = anchor.toWorld(new Vec3(1, 0, 0)).subtract(origin);
        Vec3 along = anchor.toWorld(new Vec3(0, 0, 1)).subtract(origin);
        begin(camera, pose);
        try {
            drawCourtFire(level, pose, anchor, side, along, tick);
            drawSummon(level, pose, frame, side, partialTick);
            if (tick >= AgaitolosIntroStage.WAVE_TICK && tick < 334) {
                if (anchor.throneHall()) drawCourtWave(pose, anchor, tick);
                else drawWave(level, pose, anchor, tick);
            }
            if (tick >= AgaitolosIntroStage.CATCH_TICK) {
                Vec3 crown = CinematicClient.marker(frame, CROWN);
                Vec3 eyes = CinematicClient.marker(frame, EYES);
                Vec3 grip = CinematicClient.marker(frame, GRIP);
                Vec3 blade = CinematicClient.marker(frame, BLADE);
                if (crown != null) crown(pose, crown, side, tick);
                if (grip != null && blade != null) blade(pose, grip, blade, side, tick, frame.start().stageScale());
                if (eyes != null) {
                    float light = window(tick, 348, 421, 12) * .16F;
                    Vec3 lightStart = eyes.add(side.scale(-.52)).add(along.scale(-.24));
                    ribbon(pose, SIDE_LIGHT, REGALIA, lightStart, lightStart.add(0, .64, 0),
                            along.scale(.07), TEAL, SILVER, light, 0);
                }
            }
        } finally {
            finish(pose);
        }
    }

    private static void drawCourtFire(ClientLevel level, PoseStack pose, StageAnchor anchor, Vec3 side,
                                      Vec3 along, double tick) {
        double spacing = anchor.spacing();
        for (FireRow row : ROWS) {
            double phase = tick - row.lean();
            double lean = phase < 0 ? Mth.clamp(.5 * (phase + 1), 0, .5)
                    : phase < 1 ? .5 + phase * .35 : Mth.clamp(.85 + (phase - 1) * .15, .85, 1);
            double bow = AgaitolosIntroStage.ease((tick - row.bow()) / 6);
            double standing = Mth.lerp(AgaitolosIntroStage.ease((tick - 80) / 24), .65, .36);
            double height = Mth.lerp(bow, standing, .12);
            float opacity = (float) ((.95 - .27 * bow) * (1 - AgaitolosIntroStage.ease((tick - 427) / 7)));
            for (int sign : SIDES) {
                Vec3 base = anchor.stagePoint(new Vec3(row.width() * sign, row.height(), row.depth()));
                Vec3 at = surface(level, base);
                if (at == null) continue;
                Vec3 inward = side.scale(-sign * spacing);
                if (anchor.throneHall()) {
                    // Resolve the actual half-block tread under the rotated fire seat. Keep
                    // the footprint inside that tread, including during the inward bow.
                    Vec3 width = inward.scale(.30).add(along.scale(.10));
                    double tilt = Mth.lerp(bow, .43 * lean, .60);
                    fireQuad(pose, at, at.add(0, height, 0).add(inward.scale(tilt)), width,
                            COURT_FLAME_MATERIAL, 0x56D5BE, opacity * .96F, opacity * .88F);
                } else {
                    fire(pose, at, inward, along.scale(spacing), height * spacing, .3575 * lean + bow * .18, opacity);
                }
            }
        }
    }

    private static void drawSummon(ClientLevel level, PoseStack pose, CinematicClient.Frame frame, Vec3 side, float partial) {
        double tick = frame.clipTick();
        if (tick < AgaitolosIntroStage.RIFT_TICK || tick >= AgaitolosIntroStage.CATCH_TICK) return;
        var stage = CinematicClient.stage(frame);
        if (stage == null) return;
        var anchor = frame.start().anchor();
        var endpoint = stage.markerPose(FLIGHT_GRIP, AgaitolosIntroStage.CATCH_TICK);
        Vec3 grip = stage.stageMarker(FLIGHT_GRIP, AgaitolosIntroStage.CATCH_TICK, AgaitolosIntroStage.GRIP);
        Vec3 rift = AgaitolosIntroStage.rift(grip, frame.closeCourt());
        Vec3 riftWorld = anchor.stagePoint(rift);
        double spacing = anchor.spacing();
        float opening = window(tick + 1, 160, 239, 25);
        for (int i = -1; i <= 1; i++) {
            Vec3 root = riftWorld.add(side.scale(i * .37 * spacing)).add(0, -2.5 * spacing, 0);
            Vec3 top = riftWorld.add(side.scale(-i * .78 * spacing)).add(0, 2.5 * spacing, 0);
            ribbon(pose, RIFT_MATERIAL, EnergyGeometry.WHITE, root, top, side.scale(.55 * spacing),
                    0x3B1C70, 0x93E1D4, opening * .74F, opening * .59F);
        }
        if (tick < AgaitolosIntroStage.FLIGHT_TICK || endpoint == null) return;
        Integer actorId = frame.start().actorIds().get("boss");
        if (actorId == null || !(level.getEntity(actorId) instanceof AgaitolosEntity boss)
                || !(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(boss) instanceof AgaitolosRenderer renderer)) return;
        Vec3 catchWorld = anchor.stagePoint(grip);
        // The radius encloses the entire rotating original weapon, including the short light trail.
        if (!CinematicScreenSpace.visible(new AABB(riftWorld, catchWorld).inflate(12 * spacing))) return;
        var endRotation = new Quaternionf(endpoint.orientation());
        float scale = (float) frame.start().stageScale();
        var mount = AgaitolosRenderer.introScytheMount(
                flightSocket(anchor, riftWorld, catchWorld, endRotation, scale, tick));
        pose.pushPose();
        try {
            pose.translate(anchor.position().x, anchor.position().y, anchor.position().z);
            renderer.renderFlyingScythe(boss, pose, BUFFER, mount, partial);
        } finally {
            pose.popPose();
        }
        var edge = renderer.introScytheEdge(mount, anchor.position());
        if (edge.size() != 2) return;
        Vec3 band = edge.get(1).subtract(edge.get(0)).cross(UP).normalize().scale(.075 * spacing);
        ribbon(pose, BLADE_MATERIALS[BLADE_STEPS], BLADE_MASK, edge.get(0), edge.get(1),
                band, 0xA686DB, 0x91E4DD, .38F, .22F);
        if (!com.ssakuracotero.umbralib.api.client.VisualLibrary.settings().forceVanillaRendering()
                && ClientVisualBudget.detailScale(level, edge.get(1)) >= .75F && tick < 238) {
            double tail = tick < 232 ? 4 : Mth.lerp((tick - 232) / 6, 4, 1);
            var previousSocket = flightSocket(anchor, riftWorld, catchWorld,
                    endRotation, scale, Math.max(AgaitolosIntroStage.FLIGHT_TICK, tick - tail));
            var previous = renderer.introScytheEdge(
                    AgaitolosRenderer.introScytheMount(previousSocket), anchor.position());
            for (int i = 0; i < previous.size(); i++) {
                ribbon(pose, BLADE_MATERIALS[BLADE_STEPS], BLADE_MASK, edge.get(i), previous.get(i),
                        UP.scale(.075 * spacing), 0x9574D7, 0x519EAA, .27F, 0);
            }
        }
    }

    private static Matrix4f flightSocket(StageAnchor anchor, Vec3 rift, Vec3 grip, Quaternionf end,
                                        float scale, double tick) {
        double progress = AgaitolosIntroStage.ease((tick - AgaitolosIntroStage.FLIGHT_TICK) / 52);
        Vec3 position = rift.lerp(grip, progress).subtract(anchor.position());
        double spin = 800 - 12 * AgaitolosIntroStage.ease((tick - 188) / 14)
                - 788 * AgaitolosIntroStage.ease((tick - 202) / 38);
        var rotation = new Quaternionf().rotateY((float) Math.toRadians(-anchor.yaw()))
                .rotateZ((float) Math.toRadians(spin)).mul(end);
        return new Matrix4f().translation((float) position.x, (float) position.y, (float) position.z)
                .rotate(rotation).scale(scale);
    }

    private static void drawCourtWave(PoseStack pose, StageAnchor anchor, double tick) {
        double head = AgaitolosCourtWave.distance(tick - AgaitolosIntroStage.WAVE_TICK);
        double tail = Math.max(0, head - 1.3);
        double crest = Mth.lerp(.74, tail, head);
        float strength = (float) (1 - AgaitolosIntroStage.ease((tick - 328) / 6));
        VertexConsumer out = BUFFER.getBuffer(VisualFxRenderer.material(VisualMaterials.PULSE_FRONT, EnergyGeometry.WHITE));
        Matrix4f matrix = pose.last().pose();
        Consumer<AgaitolosCourtWave.Quad> emit = quad -> {
            waveVertex(out, matrix, anchor, quad.a(), tail, crest, head, strength);
            waveVertex(out, matrix, anchor, quad.b(), tail, crest, head, strength);
            waveVertex(out, matrix, anchor, quad.c(), tail, crest, head, strength);
            waveVertex(out, matrix, anchor, quad.d(), tail, crest, head, strength);
        };
        AgaitolosCourtWave.band(tail, crest, emit);
        AgaitolosCourtWave.band(crest, head, emit);
    }

    private static void waveVertex(VertexConsumer out, Matrix4f matrix, StageAnchor anchor,
                                   AgaitolosCourtWave.Sample sample, double tail, double crest,
                                   double head, float strength) {
        double travel = sample.travel();
        float glow = (float) Mth.clamp(Math.min((travel - tail) / (crest - tail),
                (head - travel) / (head - crest)), 0, 1);
        int color = Mth.color(Mth.lerp(glow, .20F, .74F), Mth.lerp(glow, .60F, .99F),
                Mth.lerp(glow, .58F, .96F));
        vertex(out, matrix, anchor.stagePoint(sample.point()), .5F, .5F, color,
                strength * (.05F + .90F * glow));
    }

    private static void drawWave(ClientLevel level, PoseStack pose, StageAnchor anchor, double tick) {
        double age = tick - AgaitolosIntroStage.WAVE_TICK;
        double distance = AgaitolosCourtWave.distance(age);
        float strength = (float) (1 - AgaitolosIntroStage.ease((tick - 328) / 6));
        Vec3 previous = null;
        for (int i = 0; i <= 36; i++) {
            double angle = Math.PI * i / 36;
            Vec3 direction = new Vec3(Math.cos(angle), 0, Math.sin(angle));
            Vec3 nominal = anchor.stagePoint(direction.scale(distance));
            Vec3 point = surface(level, nominal);
            if (previous != null && point != null) {
                Vec3 radial = point.subtract(anchor.position()).multiply(1, 0, 1).normalize();
                ribbon(pose, VisualMaterials.EMISSIVE, WAVE, previous, point, radial.scale(.14 * anchor.spacing()),
                        TEAL, SILVER, strength * .6F, strength * .36F);
            }
            previous = point;
        }
    }

    private static void fire(PoseStack pose, Vec3 base, Vec3 inward, Vec3 along, double height, float strength) {
        fire(pose, base, inward, along, height, height * .55, strength);
    }

    private static void fire(PoseStack pose, Vec3 base, Vec3 inward, Vec3 along, double height, double lean, float strength) {
        if (strength <= 0) return;
        Vec3 end = base.add(0, height, 0).add(inward.scale(lean));
        Vec3 width = inward.scale(.19).add(along.scale(.10));
        fireQuad(pose, base, end, width, FLAME_MATERIAL, TEAL, strength * .68F, strength * .32F);
    }

    private static void fireQuad(PoseStack pose, Vec3 base, Vec3 end, Vec3 width,
                                 ResourceLocation material, int rootColor, float rootAlpha, float tipAlpha) {
        if (rootAlpha <= 0) return;
        var texture = present(FLAME);
        Matrix4f matrix = pose.last().pose();
        VertexConsumer out = BUFFER.getBuffer(VisualFxRenderer.material(
                texture.equals(EnergyGeometry.WHITE) ? VisualMaterials.EMISSIVE : material, texture));
        vertex(out, matrix, base.subtract(width), 0, 1, rootColor, rootAlpha);
        vertex(out, matrix, base.add(width), 1, 1, rootColor, rootAlpha);
        vertex(out, matrix, end.add(width.scale(.45)), 1, 0, SILVER, tipAlpha);
        vertex(out, matrix, end.subtract(width.scale(.45)), 0, 0, SILVER, tipAlpha);
    }

    private static Vec3 surface(ClientLevel level, Vec3 expected) {
        var pos = BlockPos.containing(expected).mutable().move(0, 1, 0);
        if (!level.hasChunkAt(pos) || !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) return null;
        for (int i = 0; i < 3; i++) {
            pos.move(0, -1, 0);
            var collision = level.getBlockState(pos).getCollisionShape(level, pos);
            double x = expected.x - pos.getX();
            double z = expected.z - pos.getZ();
            double top = collision.toAabbs().stream()
                    .filter(box -> box.minX <= x && box.maxX >= x && box.minZ <= z && box.maxZ >= z)
                    .mapToDouble(box -> box.maxY).max().orElse(Double.NaN);
            if (Double.isFinite(top)) return new Vec3(expected.x, pos.getY() + top + .06, expected.z);
        }
        return null;
    }

    private static void crown(PoseStack pose, Vec3 marker, Vec3 side, double tick) {
        float opacity = window(tick, 240, 288, 8) * .30F;
        double fall = Mth.clamp((tick - 240) / 40, 0, 1);
        Vec3 center = marker.add(0, .12 + 1.6 * (1 - fall * fall), 0);
        var material = CROWN_MATERIALS[(int) Math.round(fall * CROWN_STEPS)];
        Vec3 left = center.add(side.scale(-.58));
        Vec3 right = center.add(side.scale(.58));
        ribbon(pose, material, REGALIA, left, right, UP.scale(.065), TEAL, SILVER, opacity, opacity);
        for (int i = -2; i <= 2; i++) {
            Vec3 base = center.add(side.scale(i * .23));
            Vec3 tip = base.add(side.scale(i * .04)).add(0, .23 - Math.abs(i) * .045, 0);
            ribbon(pose, material, EnergyGeometry.WHITE, base, tip, side.scale(.055), TEAL, SILVER, opacity, 0);
        }
    }

    private static void blade(PoseStack pose, Vec3 grip, Vec3 blade, Vec3 side, double tick, double scale) {
        float opacity = window(tick, 240, 289, 8) * .65F;
        if (opacity <= 0) return;
        double sweep = Mth.clamp((tick - 240) / 49, 0, 1);
        Vec3 direction = blade.subtract(grip).normalize();
        if (direction.lengthSqr() < 0.5) return;
        Vec3 edge = direction.cross(UP).normalize();
        if (edge.lengthSqr() < 0.5) edge = side;
        var material = BLADE_MATERIALS[(int) Math.round(sweep * BLADE_STEPS)];
        var texture = present(BLADE_MASK);
        var matrix = pose.last().pose();
        var out = BUFFER.getBuffer(VisualFxRenderer.material(material, texture));
        Vec3 band = edge.scale(.062 * scale);
        Vec3 span = direction.scale(.22 * scale);
        bladeSegment(out, matrix, blade.subtract(span), blade, band, 0, .5F, sweep, opacity);
        bladeSegment(out, matrix, blade, blade.add(span), band, .5F, 1, sweep, opacity);
    }

    private static void bladeSegment(VertexConsumer out, Matrix4f matrix, Vec3 a, Vec3 b, Vec3 band,
                                     float start, float end, double sweep, float opacity) {
        float alphaA = (float) (opacity * (.18 + .82 * Math.max(0, 1 - Math.abs(sweep - start) * 2)));
        float alphaB = (float) (opacity * (.18 + .82 * Math.max(0, 1 - Math.abs(sweep - end) * 2)));
        vertex(out, matrix, a.subtract(band), start, 0, TEAL, alphaA);
        vertex(out, matrix, a.add(band), start, 1, SILVER, alphaA);
        vertex(out, matrix, b.add(band), end, 1, SILVER, alphaB);
        vertex(out, matrix, b.subtract(band), end, 0, TEAL, alphaB);
    }

    private static void begin(Camera camera, PoseStack pose) {
        pose.pushPose();
        Vec3 position = camera.getPosition();
        pose.translate(-position.x, -position.y, -position.z);
    }

    private static void finish(PoseStack pose) {
        try {
            BUFFER.endBatch();
        } finally {
            pose.popPose();
        }
    }

    private static void ribbon(PoseStack pose, ResourceLocation material, ResourceLocation texture, Vec3 a, Vec3 b, Vec3 halfWidth,
                               int near, int far, float alphaA, float alphaB) {
        if (alphaA <= 0 && alphaB <= 0) return;
        VertexConsumer out = BUFFER.getBuffer(VisualFxRenderer.material(material, present(texture)));
        Matrix4f matrix = pose.last().pose();
        vertex(out, matrix, a.subtract(halfWidth), 0, 0, near, alphaA);
        vertex(out, matrix, a.add(halfWidth), 0, 1, near, alphaA);
        vertex(out, matrix, b.add(halfWidth.scale(.17)), 1, 1, far, alphaB);
        vertex(out, matrix, b.subtract(halfWidth.scale(.17)), 1, 0, far, alphaB);
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, Vec3 at, float u, float v,
                               int rgb, float alpha) {
        EnergyGeometry.vertex(out, matrix, (float) at.x, (float) at.y, (float) at.z, u, v,
                ((rgb >>> 16) & 255) / 255F, ((rgb >>> 8) & 255) / 255F, (rgb & 255) / 255F, alpha);
    }

    private static float window(double tick, double first, double last, double fadeTicks) {
        return (float) Mth.clamp(Math.min((tick - first) / fadeTicks, (last - tick) / fadeTicks), 0, 1);
    }

    static ResourceLocation present(ResourceLocation texture) {
        return texture.equals(EnergyGeometry.WHITE)
                || Minecraft.getInstance().getResourceManager().getResource(texture).isPresent()
                ? texture : EnergyGeometry.WHITE;
    }

    private static ResourceLocation texture(String name) {
        return id("textures/visual/agaitolos_intro_" + name + ".png");
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation("forbidden_hex", path);
    }
}
