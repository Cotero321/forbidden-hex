package com.example.akaishi.forbidden.forge.magic.visual;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;

import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientSurvey;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualClock;
import com.example.akaishi.forbidden.magic.ancient.AncientCastFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.api.distmarker.Dist;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;

@Mod.EventBusSubscriber(modid = "forbidden_hex", value = Dist.CLIENT)
public final class AncientCastVisuals {
    private static final int CAPACITY = 96;
    private static final String CHANNEL = "ancient_cast";
    private static final ArrayDeque<Active> ACTIVE = new ArrayDeque<>();
    private static ClientLevel world;
    private static final java.util.Map<Integer, Long> REVEALED = new java.util.HashMap<>();

    private record Active(AncientCastFx effect, long start, long firstSeen, AncientPrisonVisual prison) { }

    private AncientCastVisuals() { }

    public static void register() {
        AncientCastFx.listen(AncientCastVisuals::accept);
        var graph = VisualRenderGraph.<VisualPipelineFrame>builder()
                .resource(VisualRenderGraph.HOST_OUTPUT, VisualRenderGraph.ResourceKind.EXTERNAL)
                .pass("ancient_cast", pass -> render(pass.frame(), pass),
                        VisualRenderGraph.ResourceUse.write(VisualRenderGraph.HOST_OUTPUT))
                .compile();
        com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline.registerWorld(
                new ResourceLocation("forbidden_hex", CHANNEL),
                () -> !ACTIVE.isEmpty() && world == Minecraft.getInstance().level,
                frame -> graph);
    }

    private static void accept(AncientCastFx effect) {
        ClientLevel level = Minecraft.getInstance().level;
        sync(level);
        if (level == null) return;
        if (effect.kind() == AncientCastFx.Kind.REVEAL) {
            reveal(level, effect.instance(), level.getGameTime() + effect.ticks());
            return;
        }
        AncientPrisonVisual prison = null;
        long firstSeen = level.getGameTime();
        if (effect.instance() != 0) {
            var entries = ACTIVE.iterator();
            while (entries.hasNext()) {
                Active previous = entries.next();
                if (previous.effect().instance() != effect.instance()) continue;
                if (effect.kind() == AncientCastFx.Kind.PRISON) prison = previous.prison();
                // Survey refreshes extend the lease every 12 ticks. Do not replay the opening on each packet.
                if (effect.kind() == AncientCastFx.Kind.TREASURE && previous.effect().kind() == effect.kind()
                        && previous.effect().to().equals(effect.to())) firstSeen = previous.firstSeen();
                entries.remove();
                break;
            }
        }
        // Report after replacing the same instance so a refresh is not refused by its own stale count.
        ClientVisualBudget.reportActive(CHANNEL, ACTIVE.size());
        if (effect.kind() == AncientCastFx.Kind.STOP || !ClientVisualBudget.admitEffect(CHANNEL)) return;
        if (effect.kind() == AncientCastFx.Kind.PRISON) {
            if (prison == null) prison = new AncientPrisonVisual(level.getGameTime());
            prison.refresh(level, effect);
        }
        if (ACTIVE.size() >= CAPACITY) ACTIVE.removeFirst();
        ACTIVE.addLast(new Active(effect, level.getGameTime(), firstSeen, prison));
        ClientVisualBudget.reportActive(CHANNEL, ACTIVE.size());
        int count = effect.kind() == AncientCastFx.Kind.REBIRTH ? 10 : 4;
        if (effect.instance() != 0 || effect.kind() == AncientCastFx.Kind.WARNING || effect.kind() == AncientCastFx.Kind.REVEAL) return;
        for (int index = 0; index < count; index++) {
            double angle = 2d * Math.PI * index / count;
            Vec3 at = effect.to();
            AkaishiMagicParticles.photon(level, effect.rgb(), at.x, at.y + .12, at.z,
                    Math.cos(angle) * .075, .055, Math.sin(angle) * .075, 1f, 1f);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ClientLevel level = Minecraft.getInstance().level;
        sync(level);
        if (level != null) {
            ACTIVE.removeIf(value -> level.getGameTime() - value.start() >= value.effect().ticks());
            for (Active value : ACTIVE) {
                if (value.prison() != null) value.prison().ensureSampled(level, value.effect());
            }
            REVEALED.values().removeIf(expiry -> expiry <= level.getGameTime());
            ClientVisualBudget.reportActive(CHANNEL, ACTIVE.size());
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { sync(null); }

    public static boolean revealed(net.minecraft.world.entity.Entity entity) {
        return world != null && entity.level() == world && REVEALED.getOrDefault(entity.getId(), 0L) > world.getGameTime();
    }

    public static void reveal(ClientLevel level, int entityId, long until) {
        sync(level);
        if (REVEALED.size() < 96 || REVEALED.containsKey(entityId)) REVEALED.merge(entityId, until, Math::max);
    }

    private static void sync(ClientLevel level) {
        if (world == level) return;
        ACTIVE.clear();
        REVEALED.clear();
        ClientVisualBudget.reportActive(CHANNEL, 0);
        world = level;
    }

    private static void render(VisualPipelineFrame event, VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        Vec3 camera = event.camera().getPosition();
        var pose = event.poseStack();
        ArrayList<AncientSurvey> markers = new ArrayList<>();
        java.util.function.Consumer<EnergyGeometry.Sink> emit = out -> {
            for (Active value : ACTIVE) {
                var effect = value.effect();
                float detail = ClientVisualBudget.detailScale(world, effect.nearest(camera));
                if (detail <= 0) continue;
                float progress = (world.getGameTime() - value.start() + event.partialTick()) / effect.ticks();
                if (progress < 0 || progress >= 1) continue;
                if (value.prison() != null) {
                    value.prison().render(event, out, effect, detail);
                    continue;
                }
                if (effect.kind() == AncientCastFx.Kind.TREASURE) {
                    Vec3 relative = effect.to().subtract(camera);
                    if (relative.lengthSqr() > 55 * 55 || relative.lengthSqr() < .85 * .85) continue;
                    markers.add(new AncientSurvey(effect, relative, pose.last().pose(),
                            world.getGameTime() - value.firstSeen() + event.partialTick(),
                            (1 - progress) * effect.ticks(), detail));
                    continue;
                }
                float red = (effect.rgb() >> 16 & 255) / 255f;
                float green = (effect.rgb() >> 8 & 255) / 255f;
                float blue = (effect.rgb() & 255) / 255f;
                if (effect.kind() == AncientCastFx.Kind.EXECUTION_MARK) executionMark(pose, camera, effect, out, red, green, blue);
                else if (effect.kind() == AncientCastFx.Kind.PLANE) plane(pose, camera, effect, out, progress, red, green, blue);
                else if (effect.kind() == AncientCastFx.Kind.FLASH || effect.kind() == AncientCastFx.Kind.TRACE
                        || effect.kind() == AncientCastFx.Kind.LINK || effect.kind() == AncientCastFx.Kind.PROJECTILE)
                    beam(pose, camera, effect, progress, out, red, green, blue);
                else ring(pose, camera, effect, progress, detail, out, red, green, blue);
            }
            if (!markers.isEmpty()) {
                var view = pose.last().pose();
                for (var marker : markers) marker.draw(out, view, false);
            }
        };
        GeometryPass.drawEnergy(pass, VisualMaterials.GLOW, EnergyGeometry.WHITE,
                writer -> emit.accept(writer));
    }

    private static void executionMark(PoseStack pose, Vec3 camera, AncientCastFx effect, EnergyGeometry.Sink consumer, float r, float g, float b) {
        Vec3 to = effect.to();
        Vec3 view = camera.subtract(to).multiply(1, 0, 1).normalize();
        if (view.lengthSqr() == 0) view = new Vec3(0, 0, 1);
        var side = new Vec3(0, 1, 0).cross(view);
        var relative = to.subtract(camera);
        pose.pushPose();
        pose.translate(relative.x, relative.y, relative.z);
        var matrix = pose.last().pose();
        // Tile the face. Sorting overlapping translucent quads can put the dark backing over the fill.
        float fill = .54f * (2 * effect.size() - 1);
        // Only the server decides an execution. This notch shows its 15% threshold.
        float marker = .54f * (2 * .15f - 1);
        float notch = .021f;
        for (int i = 0; i < 2; i++) {
            float left = i == 0 ? -.54f : marker + notch;
            float right = i == 0 ? marker - notch : .54f;
            float split = Math.max(left, Math.min(right, fill));
            markSegment(consumer, matrix, side, left, split, -.039f, .039f, rTrim(r), rTrim(g), rTrim(b));
            markSegment(consumer, matrix, side, split, right, -.039f, .039f, .14f, .09f, .19f);
            markSegment(consumer, matrix, side, left, right, -.055f, -.039f, .08f, .05f, .12f);
            markSegment(consumer, matrix, side, left, right, .039f, .055f, .08f, .05f, .12f);
        }
        markSegment(consumer, matrix, side, marker - notch, marker + notch, -.087f, .087f, 1, .64f, .32f);
        pose.popPose();
    }

    private static void markSegment(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 side, float left, float right,
                                    float bottom, float top, float r, float g, float b) {
        if (right <= left) return;
        float x = (float) side.x, z = (float) side.z;
        EnergyGeometry.vertex(out, matrix, x * left, bottom, z * left, 0, 1, r, g, b, 1);
        EnergyGeometry.vertex(out, matrix, x * right, bottom, z * right, 1, 1, r, g, b, 1);
        EnergyGeometry.vertex(out, matrix, x * right, top, z * right, 1, 0, r, g, b, 1);
        EnergyGeometry.vertex(out, matrix, x * left, top, z * left, 0, 0, r, g, b, 1);
    }

    private static void plane(PoseStack pose, Vec3 camera, AncientCastFx effect, EnergyGeometry.Sink buf,
                              float age, float r, float g, float b) {
        var target = effect.to().subtract(camera);
        Vec3 normal = effect.from().subtract(effect.to()).normalize();
        Vec3 side = normal.cross(Math.abs(normal.y) > .97 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 up = side.cross(normal);
        if (normal.lengthSqr() <= 0) return;
        float width = effect.size() * .5f;
        pose.pushPose();
        pose.translate(target.x, target.y, target.z);
        var matrix = pose.last().pose();
        for (int i = -2; i <= 2; ++i) {
            float offset = i * width * .47f;
            float alpha = Math.abs(i) == 2 ? .8f : .35f;
            EnergyGeometry.texturedRibbon(buf, new org.joml.Matrix4f(matrix).translate((float)up.x * offset, (float)up.y * offset, (float)up.z * offset),
                    (float)side.x,(float)side.y,(float)side.z,(float)up.x,(float)up.y,(float)up.z, width,.04f,alpha,r,g,b);
            EnergyGeometry.texturedRibbon(buf, new org.joml.Matrix4f(matrix).translate((float)side.x * offset, (float)side.y * offset, (float)side.z * offset),
                    (float)up.x,(float)up.y,(float)up.z,(float)side.x,(float)side.y,(float)side.z, width,.04f,alpha,r,g,b);
        }
        pose.popPose();
    }

    private static void beam(PoseStack pose, Vec3 camera, AncientCastFx effect, float age,
                             EnergyGeometry.Sink out, float red, float green, float blue) {
        Vec3 line = effect.to().subtract(effect.from());
        double length = line.length();
        if (length < .002) return;
        Vec3 direction = line.scale(1 / length);
        Vec3 wing = direction.cross(Math.abs(direction.y) < .97 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        Vec3 up = direction.cross(wing);
        Vec3 position = effect.from().add(line.scale(.5)).subtract(camera);
        float remaining = effect.instance() != 0 ? .88f : 1 - age;
        float width = effect.size() * .5f;
        boolean dark = darkInk(effect.rgb());
        EnergyGeometry.Sink vertices = out;
        pose.pushPose();
        pose.translate(position.x, position.y, position.z);
        for (Vec3 axis : new Vec3[]{wing, up}) {
            var matrix = pose.last().pose();
            EnergyGeometry.texturedRibbon(vertices, matrix, (float) direction.x, (float) direction.y, (float) direction.z,
                    (float) axis.x, (float) axis.y, (float) axis.z, (float) length * .5f,
                    width, (dark ? .72f : .54f) * remaining, red, green, blue);
        }
        for (Vec3 axis : new Vec3[]{wing, up}) {
            var matrix = pose.last().pose();
            if (dark) {
                int rim = AkaishiMagicParticles.photonRgb(effect.rgb());
                for (int sign : new int[]{-1, 1}) {
                    Vec3 offset = axis.scale(sign * width * .97f);
                    var edge = new org.joml.Matrix4f(matrix).translate((float)offset.x, (float)offset.y, (float)offset.z);
                    EnergyGeometry.texturedRibbon(vertices, edge, (float)direction.x, (float)direction.y, (float)direction.z,
                            (float)axis.x, (float)axis.y, (float)axis.z, (float)length * .5f, width * .03f,
                            .6f * remaining, (rim >> 16 & 255) / 255f, (rim >> 8 & 255) / 255f, (rim & 255) / 255f);
                }
            }
            EnergyGeometry.texturedRibbon(vertices, matrix, (float) direction.x, (float) direction.y, (float) direction.z,
                    (float) axis.x, (float) axis.y, (float) axis.z, (float) length * .5f,
                    width * .19f, .88f * remaining, .98f, .97f, .9f);
        }
        if (effect.kind() == AncientCastFx.Kind.FLASH) {
            var matrix = pose.last().pose();
            float span = (float)length * .5f;
            for (Vec3 axis : new Vec3[]{wing, up}) {
                Vec3 other = axis == wing ? up : wing;
                for (int sign : new int[]{-1, 1}) {
                    Vec3 offset = other.scale(sign * width * .96f);
                    var panel = new org.joml.Matrix4f(matrix).translate((float)offset.x, (float)offset.y, (float)offset.z);
                    EnergyGeometry.texturedRibbon(vertices, panel, (float)direction.x,(float)direction.y,(float)direction.z,
                            (float)axis.x,(float)axis.y,(float)axis.z, span,width,.14f * remaining,red,green,blue);
                    Vec3 corner = offset.add(axis.scale(sign * width * .96f));
                    var edge = new org.joml.Matrix4f(matrix).translate((float)corner.x, (float)corner.y, (float)corner.z);
                    EnergyGeometry.texturedRibbon(vertices, edge, (float)direction.x,(float)direction.y,(float)direction.z,
                            (float)axis.x,(float)axis.y,(float)axis.z, span,.045f,.75f * remaining,red,green,blue);
                }
            }
        }
        pose.popPose();
    }

    private static float rTrim(float component) { return Math.min(1, component * .7f + .27f); }

    private static boolean darkInk(int rgb) {
        return switch (rgb) { case 0x1B2740, 0x5A2070, 0x8C6239, 0x7E8C2E -> true; default -> false; };
    }

    private static void ring(PoseStack pose, Vec3 camera, AncientCastFx effect, float age, float detail,
                             EnergyGeometry.Sink out, float red, float green, float blue) {
        boolean dark = darkInk(effect.rgb());
        EnergyGeometry.Sink vertices = out;
        Vec3 position = effect.to().subtract(camera);
        pose.pushPose();
        pose.translate(position.x, position.y + .055, position.z);
        var worldAxes = pose.last().pose();
        var ground = new org.joml.Matrix4f(worldAxes).rotateX((float)(Math.PI * .5));
        float radius = effect.instance() != 0 || effect.kind() == AncientCastFx.Kind.WARNING ? effect.size() : effect.size() * (.7f + .3f * age);
        float alpha = effect.instance() != 0 ? .69f : effect.kind() == AncientCastFx.Kind.WARNING ? .56f + age * .26f : .8f * (1 - age);
        if (effect.kind() == AncientCastFx.Kind.ORBIT) {
            int count = Math.max(1, Math.min(20, (int) Math.round(effect.from().y - effect.to().y)));
            float angle = (float)((ClientVisualClock.worldSeconds() * 20d * (effect.from().z - effect.to().z)) % 360d);
            for (int i = 0; i < count; i++) {
                float start = angle + 360f * i / count;
                EnergyGeometry.ringBand(vertices, ground, radius * .93f, radius, 6,
                        start - 12f, 24f, alpha, alpha * .8f, red, green, blue);
                double rad = Math.toRadians(start);
                float x = (float)Math.cos(rad), z = (float)Math.sin(rad);
                var panel = new org.joml.Matrix4f(worldAxes).translate(x * radius, .33f, z * radius);
                EnergyGeometry.texturedRibbon(vertices, panel, 0, 1, 0, -z, 0, x, .39f, .26f,
                        alpha * .58f, red, green, blue);
                EnergyGeometry.texturedRibbon(vertices, panel, 0, 1, 0, -z, 0, x, .43f, .042f,
                        alpha, 1, .97f, .84f);
            }
            pose.popPose();
            return;
        }
        int segments = detail <= .5f ? 12 : detail < 1f ? 20 : 32;
        float bodyAlpha = dark ? Math.min(.75f, alpha) : alpha;
        EnergyGeometry.ringBand(vertices, ground, radius * .87f, radius, segments,
                0f, 360f, bodyAlpha, bodyAlpha * .8f, red, green, blue);
        if (dark) {
            int rim = AkaishiMagicParticles.photonRgb(effect.rgb());
            EnergyGeometry.ringBand(vertices, ground, radius, radius * 1.018f, segments, 0, 360,
                    alpha * .75f, alpha * .6f, (rim >> 16 & 255) / 255f, (rim >> 8 & 255) / 255f, (rim & 255) / 255f);
        }
        boolean ritual = switch (effect.kind()) { case METEOR, CURSE, STORM, CIRCLE -> true; default -> false; };
        if (ritual && detail > .5f) {
            float phase = (float)((ClientVisualClock.worldSeconds() * 20d * (effect.kind() == AncientCastFx.Kind.STORM ? 4.5d : 1.7d)) % 360d);
            int seals = effect.kind() == AncientCastFx.Kind.CURSE ? 4 : 6;
            int samples = detail < .7f ? 4 : 8;
            for (int index = 0; index < seals; ++index) {
                float start = phase + index * (360f / seals);
                float edge = radius * .73f;
                EnergyGeometry.ringBand(vertices, ground, edge - .07f, edge, samples,
                        start, 22f, alpha, alpha * .6f, rTrim(red), rTrim(green), rTrim(blue));
                if (effect.kind() == AncientCastFx.Kind.STORM) {
                    double angle = Math.toRadians(start);
                    var pillar = new org.joml.Matrix4f(pose.last().pose()).translate((float)Math.cos(angle) * edge, .52f, (float)Math.sin(angle) * edge);
                    EnergyGeometry.texturedRibbon(vertices, pillar, 0, 1, 0, (float)Math.sin(angle), 0, -(float)Math.cos(angle),
                            .49f, .14f, alpha * .47f, red, green, blue);
                }
            }
            if (effect.kind() == AncientCastFx.Kind.METEOR && detail >= .7f) {
                var high = new org.joml.Matrix4f(worldAxes).translate(0, 2.7f, 0).rotateX((float)(Math.PI * .5));
                EnergyGeometry.ringBand(vertices, high, radius * .23f, radius * .26f, 14,
                        0, 360, alpha * .7f, alpha * .5f, red, green, blue);
            }
        }
        if (effect.kind() == AncientCastFx.Kind.REBIRTH) {
            var high = new org.joml.Matrix4f(worldAxes).translate(0, 1.3f * age, 0).rotateX((float)(Math.PI * .5));
            EnergyGeometry.ringBand(vertices, high, radius * .47f, radius * .51f, 16,
                    0f, 360f, alpha, alpha * .8f, red, green, blue);
        }
        pose.popPose();
    }
}
