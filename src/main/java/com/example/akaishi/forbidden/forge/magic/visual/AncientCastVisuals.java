package com.example.akaishi.forbidden.forge.magic.visual;

import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualClock;
import com.example.akaishi.forbidden.magic.ancient.AncientCastFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.api.distmarker.Dist;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;

@Mod.EventBusSubscriber(modid = "forbidden_hex", value = Dist.CLIENT)
public final class AncientCastVisuals {
    private static final int CAPACITY = 96;
    private static final String CHANNEL = "ancient_cast";
    private static final ArrayDeque<Active> ACTIVE = new ArrayDeque<>();
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(4096));
    private static ClientLevel world;
    private static final java.util.Map<Integer, Long> REVEALED = new java.util.HashMap<>();

    private record Active(AncientCastFx effect, long start, AncientPrisonVisual prison) { }

    private AncientCastVisuals() { }

    public static void register() {
        AncientCastFx.listen(AncientCastVisuals::accept);
        PostComposite.registerWorld(new ResourceLocation("forbidden_hex", CHANNEL),
                () -> !ACTIVE.isEmpty() && world == Minecraft.getInstance().level, AncientCastVisuals::render);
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
        if (effect.instance() != 0) {
            var entries = ACTIVE.iterator();
            while (entries.hasNext()) {
                Active previous = entries.next();
                if (previous.effect().instance() != effect.instance()) continue;
                if (effect.kind() == AncientCastFx.Kind.PRISON) prison = previous.prison();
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
        ACTIVE.addLast(new Active(effect, level.getGameTime(), prison));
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

    private static void render(PostCompositeLayer.Frame event) {
        Vec3 camera = event.camera().getPosition();
        var pose = event.poseStack();
        try {
            for (Active value : ACTIVE) {
                var effect = value.effect();
                float detail = ClientVisualBudget.detailScale(world, effect.nearest(camera));
                if (detail <= 0) continue;
                float progress = (world.getGameTime() - value.start() + event.partialTick()) / effect.ticks();
                if (progress < 0 || progress >= 1) continue;
                if (value.prison() != null) {
                    value.prison().render(event, BUFFERS, effect, detail);
                    continue;
                }
                float red = (effect.rgb() >> 16 & 255) / 255f;
                float green = (effect.rgb() >> 8 & 255) / 255f;
                float blue = (effect.rgb() & 255) / 255f;
                if (effect.kind() == AncientCastFx.Kind.TREASURE) treasure(pose, camera, effect, red, green, blue);
                else if (effect.kind() == AncientCastFx.Kind.EXECUTION_MARK) executionMark(pose, camera, effect, red, green, blue);
                else if (effect.kind() == AncientCastFx.Kind.PLANE) plane(pose, camera, effect, progress, red, green, blue);
                else if (effect.kind() == AncientCastFx.Kind.FLASH || effect.kind() == AncientCastFx.Kind.TRACE
                        || effect.kind() == AncientCastFx.Kind.LINK || effect.kind() == AncientCastFx.Kind.PROJECTILE)
                    beam(pose, camera, effect, progress, red, green, blue);
                else ring(pose, camera, effect, progress, detail, red, green, blue);
            }
        } finally {
            BUFFERS.endBatch();
        }
    }

    private static void executionMark(PoseStack pose, Vec3 camera, AncientCastFx effect, float r, float g, float b) {
        Vec3 to = effect.to();
        Vec3 view = camera.subtract(to).multiply(1, 0, 1).normalize();
        if (view.lengthSqr() == 0) view = new Vec3(0, 0, 1);
        var side = new Vec3(0, 1, 0).cross(view);
        var relative = to.subtract(camera);
        var consumer = BUFFERS.getBuffer(EnergyGeometry.energyType());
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

    private static void markSegment(VertexConsumer out, Matrix4f matrix, Vec3 side, float left, float right,
                                    float bottom, float top, float r, float g, float b) {
        if (right <= left) return;
        float x = (float) side.x, z = (float) side.z;
        EnergyGeometry.vertex(out, matrix, x * left, bottom, z * left, 0, 1, r, g, b, 1);
        EnergyGeometry.vertex(out, matrix, x * right, bottom, z * right, 1, 1, r, g, b, 1);
        EnergyGeometry.vertex(out, matrix, x * right, top, z * right, 1, 0, r, g, b, 1);
        EnergyGeometry.vertex(out, matrix, x * left, top, z * left, 0, 0, r, g, b, 1);
    }

    private static void plane(PoseStack pose, Vec3 camera, AncientCastFx effect, float age, float r, float g, float b) {
        var target = effect.to().subtract(camera);
        Vec3 normal = effect.from().subtract(effect.to()).normalize();
        Vec3 side = normal.cross(Math.abs(normal.y) > .97 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 up = side.cross(normal);
        if (normal.lengthSqr() <= 0) return;
        var buf = BUFFERS.getBuffer(EnergyGeometry.energyType());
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

    private static void treasure(PoseStack pose, Vec3 camera, AncientCastFx effect, float r, float g, float b) {
        Vec3 relative = effect.to().subtract(camera);
        if (relative.lengthSqr() > 55 * 55 || relative.lengthSqr() < .3) return;
        // Ore packets use an inset radius. Put the outline outside the block so the ore itself does not entirely occlude it.
        float half = Math.max(.52f, effect.size());
        // Use the original two-pass survey after composition, with the main scene depth still intact.
        if (ClientShaderCompatibility.allowsCustomPrograms()
                || PostComposite.inScope() && !com.example.akaishi.forbidden.visual.api.client.VisualLibrary.settings().forceVanillaRendering()) {
            treasureEdges(pose, relative, half, TreasureLines.OCCLUDED, true, r, g, b);
            treasureEdges(pose, relative, half, TreasureLines.VISIBLE, false, r, g, b);
        } else {
            // Forced vanilla or unavailable compatibility state: visible bands only.
            treasureBands(pose, relative, half, r, g, b);
        }
    }

    private static void treasureBands(PoseStack pose, Vec3 relative, float half, float r, float g, float b) {
        var buffer = BUFFERS.getBuffer(EnergyGeometry.energyType());
        var matrix = pose.last().pose();
        float width = Math.max(.022f, (float) relative.length() * .0026f);
        for (int a = -1; a <= 1; a += 2) for (int c = -1; c <= 1; c += 2) {
            for (int axis = 0; axis < 3; axis++) {
                double cx = relative.x + half * (axis == 0 ? 0 : a);
                double cy = relative.y + half * (axis == 1 ? 0 : axis == 0 ? a : c);
                double cz = relative.z + half * (axis == 2 ? 0 : c);
                Vec3 along = new Vec3(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0);
                Vec3 side = along.cross(new Vec3(cx, cy, cz));
                if (side.lengthSqr() < 1e-6) continue;
                side = side.normalize();
                var at = new org.joml.Matrix4f(matrix).translate((float) cx, (float) cy, (float) cz);
                EnergyGeometry.texturedRibbon(buffer, at, (float) along.x, (float) along.y, (float) along.z,
                        (float) side.x, (float) side.y, (float) side.z, half + width, width, .92f, r, g, b);
            }
        }
    }

    private static void treasureEdges(PoseStack pose, Vec3 relative, float half, net.minecraft.client.renderer.RenderType layer,
                                      boolean occluded, float r, float g, float b) {
        var buffer = BUFFERS.getBuffer(layer);
        var matrix = pose.last().pose();
        for (int a = -1; a <= 1; a += 2) for (int c = -1; c <= 1; c += 2) {
            for (int axis = 0; axis < 3; axis++) {
                if (occluded) {
                    treasureVertex(buffer, matrix, relative, half, axis, a, c, -1, r, g, b, .76f);
                    treasureVertex(buffer, matrix, relative, half, axis, a, c, -.43f, r, g, b, .56f);
                    treasureVertex(buffer, matrix, relative, half, axis, a, c, .43f, r, g, b, .56f);
                    treasureVertex(buffer, matrix, relative, half, axis, a, c, 1, r, g, b, .76f);
                } else {
                    treasureVertex(buffer, matrix, relative, half, axis, a, c, -1, r, g, b, .88f);
                    treasureVertex(buffer, matrix, relative, half, axis, a, c, 1, r, g, b, .88f);
                }
            }
        }
    }

    private static void treasureVertex(com.mojang.blaze3d.vertex.VertexConsumer buffer, org.joml.Matrix4f matrix,
                                       Vec3 relative, float half, int axis, int a, int c, float along,
                                       float r, float g, float b, float alpha) {
        float x = (float) relative.x + half * (axis == 0 ? along : a);
        float y = (float) relative.y + half * (axis == 1 ? along : axis == 0 ? a : c);
        float z = (float) relative.z + half * (axis == 2 ? along : c);
        buffer.vertex(matrix, x, y, z).color(r, g, b, alpha).endVertex();
    }

    /** Only the private survey markers use the inverse depth test; neither pass writes depth. */
    private static final class TreasureLines extends net.minecraft.client.renderer.RenderType {
        private static final net.minecraft.client.renderer.RenderType OCCLUDED = lines("occluded", GREATER_DEPTH_TEST);
        private static final net.minecraft.client.renderer.RenderType VISIBLE = lines("visible", LEQUAL_DEPTH_TEST);
        private static net.minecraft.client.renderer.RenderType lines(String name, DepthTestStateShard depth) {
            return create("forbidden_hex_ancient_treasure_" + name,
                com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR,
                com.mojang.blaze3d.vertex.VertexFormat.Mode.DEBUG_LINES, 4096, false, false,
                CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setDepthTestState(depth).setWriteMaskState(COLOR_WRITE).createCompositeState(false));
        }
        private TreasureLines() {
            super("unused", com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR,
                    com.mojang.blaze3d.vertex.VertexFormat.Mode.DEBUG_LINES, 256, false, false, () -> {}, () -> {});
        }
    }

    private static void beam(PoseStack pose, Vec3 camera, AncientCastFx effect, float age, float red, float green, float blue) {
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
        var vertices = BUFFERS.getBuffer(dark ? EnergyRenderTypes.volume(false) : EnergyGeometry.energyType());
        pose.pushPose();
        pose.translate(position.x, position.y, position.z);
        for (Vec3 axis : new Vec3[]{wing, up}) {
            var matrix = pose.last().pose();
            EnergyGeometry.texturedRibbon(vertices, matrix, (float) direction.x, (float) direction.y, (float) direction.z,
                    (float) axis.x, (float) axis.y, (float) axis.z, (float) length * .5f,
                    width, (dark ? .72f : .54f) * remaining, red, green, blue);
        }
        vertices = BUFFERS.getBuffer(EnergyGeometry.energyType());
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
                             float red, float green, float blue) {
        boolean dark = darkInk(effect.rgb());
        var vertices = BUFFERS.getBuffer(dark ? EnergyRenderTypes.volume(false) : EnergyGeometry.energyType());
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
            vertices = BUFFERS.getBuffer(EnergyGeometry.energyType());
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
