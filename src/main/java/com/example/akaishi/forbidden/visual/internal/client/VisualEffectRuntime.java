package com.example.akaishi.forbidden.visual.internal.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.renderer.MultiBufferSource;
import com.mojang.blaze3d.vertex.PoseStack;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph.PassContext;
import java.util.function.Consumer;
import com.mojang.math.Axis;
import com.example.akaishi.forbidden.visual.api.client.effect.VisualEffectAssets;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.render.VisualRenderTypes;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.post.SoftIntersection;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualBudgets;
import com.example.akaishi.forbidden.visual.api.effect.VisualEffectAsset;
import com.example.akaishi.forbidden.visual.api.effect.VisualEffectAsset.Layer;
import net.minecraft.client.multiplayer.ClientLevel;
import java.util.LinkedHashMap;
import static com.example.akaishi.forbidden.visual.internal.client.EffectMotion.*;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/** Client-owned instance clock and renderer for versioned visual-effect resources. */
@Mod.EventBusSubscriber(modid = "forbidden_hex", value = Dist.CLIENT)
public final class VisualEffectRuntime {
    private static final int MAX_INSTANCES = 64;
    private static final int MAX_LAYERS_PER_FRAME = 192;
    private static final String CHANNEL = "effect_runtime";
    static final ResourceLocation ID = ResourceLocation.tryBuild("forbidden_hex", CHANNEL);
    private static final int MAX_TRACKED_EMITTER_PARTICLES = 64;
    private static final int MAX_VERTICES_PER_FRAME = 65_536;
    private static final int MAX_BUFFER_BYTES = 1 << 20;
    private static final AtomicLong NEXT_HANDLE = new AtomicLong(1L);
    private static final List<Instance> ACTIVE = new ArrayList<>();
    private static MultiBufferSource.BufferSource frameBuffers;
    private static boolean registered;

    private record Instance(long handle, VisualEffectAsset asset, Vec3 origin, ClientLevel level,
                            long startTick, Map<Layer, EmitterTrack> emitters) {
        Instance(long handle, VisualEffectAsset asset, Vec3 origin, ClientLevel level) {
            this(handle, asset, origin, level, level.getGameTime(), new LinkedHashMap<>());
            for (Layer layer : asset.layers()) {
                if (layer.visible() && layer.kind() == VisualEffectAsset.Kind.EMITTER) {
                    emitters.put(layer, new EmitterTrack(asset, layer));
                }
            }
            advanceEmitters(0);
        }

        void advanceEmitters(int age) {
            for (var track : emitters.values()) track.advance(this, age);
        }
    }

    private static final class EmitterTrack {
        final List<Particle> live = new ArrayList<>();
        final Layer layer;
        final Layer sprite;
        final int seed;
        int lastTick = -1;

        EmitterTrack(VisualEffectAsset asset, Layer layer) {
            this.layer = layer;
            String id = layer.text("sprite");
            sprite = id.isEmpty() ? null : asset.layers().stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow();
            int hash = asset.seed();
            for (int j = 0; j < layer.id().length(); j++) hash = 31 * hash + layer.id().charAt(j);
            seed = hash;
        }

        void advance(Instance instance, int age) {
            int tick = age - layer.startTick();
            if (tick <= lastTick) return;
            lastTick = tick;
            int life = layer.lifetime();
            live.removeIf(p -> tick - p.born() >= life);
            // A late client tick skips missed births. Never charge the current tick for past demand.
            if (tick >= layer.emissionTicks() || live.size() >= MAX_TRACKED_EMITTER_PARTICLES) return;
            long first = layer.birthOffset(tick), end = layer.birthOffset(tick + 1);
            if (first == end) return;
            Vec3 base = center(instance.asset(), layer, age);
            if (ClientVisualBudget.detailScale(instance.level(), instance.origin().add(base)) <= 0) return;
            for (long index = first; index < end && live.size() < MAX_TRACKED_EMITTER_PARTICLES; index++) {
                if (!ForbiddenVisualBudgets.SPELL.reserve(instance.level(), 1)) break;
                live.add(spawn(layer, seed, tick, index, base));
            }
        }
    }

    private static final VisualRenderGraph<VisualPipelineFrame> GRAPH = VisualRenderGraph.<VisualPipelineFrame>builder()
            .resource(VisualRenderGraph.HOST_OUTPUT, VisualRenderGraph.ResourceKind.EXTERNAL)
            .pass("effect_instances", VisualEffectRuntime::renderPass,
                    VisualRenderGraph.ResourceUse.write(VisualRenderGraph.HOST_OUTPUT))
            .compile();

    private VisualEffectRuntime() { }

    public static void registerWorld() {
        RenderSystem.assertOnRenderThreadOrInit();
        if (registered) return;
        registered = true;
        VisualPipeline.registerWorld(ID, () -> !ACTIVE.isEmpty(),
                frame -> VisualBloomProbe.select(GRAPH), VisualEffectRuntime::render);
    }

    public static long play(ResourceLocation effectId, Vec3 worldOrigin) {
        RenderSystem.assertOnRenderThreadOrInit();
        if (effectId == null || worldOrigin == null || !finite(worldOrigin)) return -1L;
        Minecraft minecraft = Minecraft.getInstance();
        var level = minecraft.level;
        if (level == null || ACTIVE.size() >= MAX_INSTANCES) return -1L;
        VisualEffectAsset asset = VisualEffectAssets.get(effectId).orElse(null);
        if (asset == null || !ClientVisualBudget.admitEffect(CHANNEL)) return -1L;
        long handle = NEXT_HANDLE.getAndIncrement();
        ACTIVE.add(new Instance(handle, asset, worldOrigin, level));
        return handle;
    }

    public static boolean stop(long handle) {
        RenderSystem.assertOnRenderThreadOrInit();
        boolean removed = ACTIVE.removeIf(instance -> instance.handle() == handle);
        ClientVisualBudget.reportActive(CHANNEL, ACTIVE.size());
        return removed;
    }

    public static void stopAll() {
        RenderSystem.assertOnRenderThreadOrInit();
        ACTIVE.clear();
        VisualBloomProbe.stop();
        ClientVisualBudget.reportActive(CHANNEL, 0);
    }

    /** Drops instances that retain the previous resource-pack generation before its textures are released. */
    public static void onAssetsReloaded() {
        stopAll();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var level = Minecraft.getInstance().level;
        if (ACTIVE.isEmpty()) return;
        ACTIVE.removeIf(instance -> {
            if (instance.level() != level) return true;
            long age = level.getGameTime() - instance.startTick();
            if (age < 0 || age >= instance.asset().durationTicks()) return true;
            instance.advanceEmitters((int) age);
            return false;
        });
        ClientVisualBudget.reportActive(CHANNEL, ACTIVE.size());
    }

    static void renderPass(PassContext<VisualPipelineFrame> pass) {
        boolean legacy = Boolean.getBoolean("forbidden_hex.legacyEffectInstances")
                || Boolean.getBoolean("forbidden_hex.legacyWorldRenderLayers");
        render(pass.frame(), legacy ? null : pass);
    }

    static void render(VisualPipelineFrame frame) {
        render(frame, null);
    }

    private static void render(VisualPipelineFrame frame, PassContext<VisualPipelineFrame> pass) {
        if (frame.level() != Minecraft.getInstance().level || ACTIVE.isEmpty()) return;
        var batches = new Batches(pass);
        for (var instance : ACTIVE) {
            if (instance.level() != frame.level()) continue;
            float age = frame.level().getGameTime() - instance.startTick() + frame.partialTick();
            for (var layer : instance.asset().layers()) {
                if (layer.kind() == VisualEffectAsset.Kind.FLOW && layer.visible()
                        && age >= layer.startTick() && age < layer.endTick()) {
                    // All effects are color-only. One snapshot remains valid for every flow in this view.
                    SoftIntersection.flush(VisualMaterials.ASTRAL_FLOW, ClientVisualShaders.ASTRAL_FLOW,
                            frame.projection(), .28f, () -> renderLayers(frame, batches));
                    return;
                }
            }
        }
        renderLayers(frame, batches);
    }

    private static void renderLayers(VisualPipelineFrame frame, Batches batches) {
        PoseStack pose = frame.poseStack();
        int layers = 0, vertices = 0;
        try {
            instances: for (Instance instance : ACTIVE) {
                if (instance.level() != frame.level()) continue;
                float age = frame.level().getGameTime() - instance.startTick() + frame.partialTick();
                if (age < 0 || age >= instance.asset().durationTicks()) continue;
                Vec3 origin = instance.origin().subtract(frame.camera().getPosition());
                for (Layer layer : instance.asset().layers()) {
                    if (!layer.visible() || age < layer.startTick() || age >= layer.endTick()) continue;
                    float local = age - layer.startTick();
                    var key = layer.sample(local);
                    if (key.alpha() <= 0 || key.scale() <= 0) continue;
                    EmitterTrack emitter = instance.emitters().get(layer);
                    int cost = vertexLimit(layer, emitter);
                    if (cost == 0 || vertices + cost > MAX_VERTICES_PER_FRAME) continue;
                    if (++layers > MAX_LAYERS_PER_FRAME) break instances;
                    vertices += cost;
                    pose.pushPose();
                    try {
                        pose.translate(origin.x, origin.y, origin.z);
                        if (emitter != null) {
                            drawEmitter(batches, frame, pose, emitter, age, local, key);
                        } else {
                            drawLayer(batches, frame, pose, instance.asset(), layer, age, local, key);
                        }
                    } finally {
                        pose.popPose();
                    }
                }
            }
        } catch (RuntimeException failure) {
            // Never replay a partial quad on the next view.
            frameBuffers = null;
            throw failure;
        }
    }

    private static int vertexLimit(Layer layer, EmitterTrack emitter) {
        return switch (layer.kind()) {
            case RING -> layer.integer("segments") * 4;
            case PROJECTILE -> (12 + 24) * 4;
            case BEAM -> 8;
            case BURST -> layer.integer("count") * 4;
            case EMITTER -> emitter.live.size() * (layer.number("stretch") > 0 ? 8 : 4);
            case FLOW, SHEET -> 4;
        };
    }

    private static void drawLayer(Batches batches, VisualPipelineFrame frame, PoseStack pose, VisualEffectAsset asset, Layer layer,
                                  float age, float local, VisualEffectAsset.Sample key) {
        float progress = local / layer.durationTicks();
        if (layer.kind() != VisualEffectAsset.Kind.PROJECTILE && layer.kind() != VisualEffectAsset.Kind.BEAM) {
            Vec3 anchor = center(asset, layer, age);
            pose.translate(anchor.x, anchor.y, anchor.z);
        }
        float alpha = key.alpha();
        int color = interpolateColor(layer.color(), layer.accent(), progress);
        float r = red(color), g = green(color), b = blue(color);
        switch (layer.kind()) {
            case RING -> {
                orient(frame, pose, layer, key.spin(), false);
                boolean fixed = layer.flag("fixed");
                float radius = layer.number("radius") * key.scale()
                        * (fixed ? 1 : 1 - .88f * (1 - progress) * (1 - progress));
                float opacity = fixed ? alpha : alpha * (1 - smooth(progress));
                float width = Math.min(layer.number("width") * key.scale(), radius * .8f);
                batches.energy(layer, out -> EnergyGeometry.ringBand(out, pose.last().pose(), radius - width, radius,
                        layer.integer("segments"), 0, 360, opacity, opacity * .15f, r, g, b));
            }
            case FLOW -> {
                orient(frame, pose, layer, key.spin(), layer.text("facing").equals("camera"));
                float start = layer.number("dissolve_at");
                float dissolve = start == 1 ? 0 : smooth((progress - start) / (1 - start));
                float opacity = ClientVisualShaders.available(ClientVisualShaders.ASTRAL_FLOW)
                        ? alpha : alpha * (1 - dissolve);
                batches.draw(VisualMaterials.ASTRAL_FLOW, VEIL,
                        Map.of("Phase", local * .05f, "Strength", 1 + .5f * layer.glow(),
                                "Dissolve", dissolve, "NoiseStrength", layer.number("noise"),
                                "FlowSpeed", layer.number("flow_speed")), false,
                        out -> EnergyGeometry.texturedQuad(out, pose.last().pose(),
                                layer.number("radius") * key.scale(), opacity, r, g, b));
            }
            case PROJECTILE -> batches.energy(layer, out -> {
                Vec3 head = tip(layer, age), previous = head;
                float length = Math.min(local, layer.number("tail_ticks"));
                float radius = layer.number("radius") * key.scale();
                for (int step = 1; step <= 24 && length > 0; step++) {
                    Vec3 point = tip(layer, age - length * step / 24f);
                    float w = 1 - step / 25f;
                    ribbon(pose, out, previous, point, radius * w, alpha * w, color, false);
                    previous = point;
                }
                pose.translate(head.x, head.y, head.z);
                pose.mulPose(frame.camera().rotation());
                pose.mulPose(Axis.ZP.rotationDegrees(key.spin()));
                EnergyGeometry.disc(out, pose.last().pose(), radius * 1.8f, 12, alpha, alpha * .05f, r, g, b);
            });
            case BEAM -> {
                float opacity = layer.flag("fixed") ? alpha : alpha * smooth(progress * 6) * smooth((1 - progress) * 5);
                batches.energy(layer, out -> ribbon(pose, out, layer.vector("from").add(key.offset()), tip(layer, age),
                        layer.number("width") * key.scale(), opacity, color, true));
            }
            case BURST -> batches.energy(layer, out -> drawBurst(layer, local, key, alpha, r, g, b, pose, out));
            case SHEET -> {
                int cell = layer.frameCell(local, age);
                if (cell < 0) return;
                orient(frame, pose, layer, key.spin(), layer.text("facing").equals("camera"));
                batches.sprite(layer, out -> sheet(pose, out, layer, cell, layer.number("width") * key.scale(), alpha, color));
            }
            case EMITTER -> throw new IllegalStateException("Missing emitter track");
        }
    }

    private static final ResourceLocation VEIL = ResourceLocation.tryBuild("forbidden_hex", "textures/visual/astral_flow.png");

    /** Submit in asset order. No deferred host buffer may straddle a direct stream draw. */
    private record Batches(PassContext<VisualPipelineFrame> pass) {
        void energy(Layer layer, Consumer<Sink> emit) {
            var overrides = new LinkedHashMap<>(layer.energy());
            overrides.put("GlowStrength", 1f + layer.glow() * .5f);
            draw(layer.energy().isEmpty() ? VisualMaterials.GLOW : VisualMaterials.FLOW_ACCENT,
                    EnergyGeometry.WHITE, overrides, false, emit);
        }

        void sprite(Layer layer, Consumer<Sink> emit) {
            boolean additive = layer.text("blend").equals("add");
            draw(additive ? VisualMaterials.GLOW : VisualMaterials.PULSE_FRONT, layer.texture(),
                    Map.of("EdgeSoftness", 0f, "GlowStrength", 1f + .5f * layer.glow()),
                    layer.text("sampling").equals("smooth"), emit);
        }

        void draw(ResourceLocation id, ResourceLocation texture, Map<String, Float> overrides,
                  boolean smooth, Consumer<Sink> emit) {
            if (pass != null && GeometryPass.tryEffect(pass, id, texture, overrides, smooth, emit::accept)) return;
            if (frameBuffers == null) frameBuffers = MultiBufferSource.immediate(new BufferBuilder(MAX_BUFFER_BYTES));
            var type = VisualRenderTypes.effect(id, texture, overrides, smooth);
            emit.accept(EnergyGeometry.host(frameBuffers.getBuffer(type)));
            frameBuffers.endBatch();
        }
    }

    private static void orient(VisualPipelineFrame frame, PoseStack pose, Layer layer, float spin, boolean billboard) {
        if (billboard) pose.mulPose(frame.camera().rotation());
        else {
            Vec3 rotation = layer.vector("rotation");
            pose.mulPose(Axis.ZP.rotationDegrees((float) rotation.z));
            pose.mulPose(Axis.YP.rotationDegrees((float) rotation.y));
            pose.mulPose(Axis.XP.rotationDegrees((float) rotation.x));
        }
        pose.mulPose(Axis.ZP.rotationDegrees(spin));
    }

    private static void ribbon(PoseStack pose, Sink out, Vec3 from, Vec3 to,
                               float width, float alpha, int color, boolean crossed) {
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < 1e-5) return;
        Vec3 axis = delta.scale(1 / length);
        Vec3 side = axis.cross(Math.abs(axis.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        Vec3 at = from.lerp(to, .5);
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        for (int j = 0; j < (crossed ? 2 : 1); j++) {
            EnergyGeometry.texturedRibbon(out, pose.last().pose(), (float) axis.x, (float) axis.y, (float) axis.z,
                    (float) side.x, (float) side.y, (float) side.z, (float) length * .5f, width, alpha,
                    red(color), green(color), blue(color));
            if (crossed) side = axis.cross(side);
        }
        pose.popPose();
    }

    private static void drawBurst(Layer layer, float local, VisualEffectAsset.Sample sample,
                                  float alpha, float r, float g, float b, PoseStack pose, Sink consumer) {
        float progress = clamp(local / Math.max(1f, layer.durationTicks()), 0f, 1f);
        float reach = layer.number("reach") * sample.scale() * (0.15f + progress * 0.85f);
        int count = layer.integer("count");
        float width = layer.number("width") * sample.scale();
        for (int i = 0; i < count; i++) {
            double angle = Math.PI * 2d * i / count + sample.spin() * Math.PI / 180d;
            float dx = (float) Math.cos(angle), dz = (float) Math.sin(angle);
            float start = reach * 0.16f;
            pose.pushPose();
            pose.translate(dx * (reach + start) * 0.5f, 0f, dz * (reach + start) * 0.5f);
            EnergyGeometry.texturedRibbon(consumer, pose.last().pose(), dx, 0f, dz, 0f, 1f, 0f,
                    Math.max(0.01f, (reach - start) * 0.5f), width,
                    alpha * (1f - progress * 0.5f), r, g, b);
            pose.popPose();
        }
    }

    private static void drawEmitter(Batches batches, VisualPipelineFrame frame, PoseStack pose, EmitterTrack track,
                                    float age, float local, VisualEffectAsset.Sample key) {
        boolean stretch = track.layer.number("stretch") > 0;
        if (stretch || track.sprite == null) {
            batches.energy(track.layer, out -> {
                if (stretch) drawParticles(frame, pose, track, age, local, key, out, true);
                if (track.sprite == null) drawParticles(frame, pose, track, age, local, key, out, false);
            });
        }
        if (track.sprite != null) {
            batches.sprite(track.sprite, out -> drawParticles(frame, pose, track, age, local, key, out, false));
        }
    }

    private static void drawParticles(VisualPipelineFrame frame, PoseStack pose, EmitterTrack track,
                                      float age, float local, VisualEffectAsset.Sample key, Sink out, boolean tails) {
        Layer layer = track.layer, sprite = track.sprite;
        float stretch = layer.number("stretch"), fade = layer.number("fade");
        int life = layer.lifetime();
        for (Particle particle : track.live) {
            float dt = local - particle.born();
            if (dt < 0 || dt >= life) continue;
            int cell = sprite == null ? 0 : sprite.frameCell(dt, age);
            if (cell < 0) continue;
            float f = dt / life;
            float alpha = key.alpha() * smooth((dt + .35f) / Math.min(2, life * .35f))
                    * (fade > 0 ? smooth((1 - f) / fade) : 1);
            float radius = particle.radius() * key.scale() * (1 + (layer.number("end_size") - 1) * smooth(f));
            int color = interpolateColor(particle.color(), layer.accent(), layer.number("tint_end") * smooth(f));
            Vec3 at = particle.position(layer, dt, key.spin());
            if (tails) {
                Vec3 offset = particle.position(layer, Math.max(0, dt - stretch), key.spin()).subtract(at);
                Vec3 tail = at.add(offset.scale(Math.min(1, Math.max(.1, 18 * radius) / Math.max(1e-7, offset.length()))));
                ribbon(pose, out, tail, at, radius * .62f, alpha * .72f, color, false);
                continue;
            }
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            pose.mulPose(frame.camera().rotation());
            pose.mulPose(Axis.ZP.rotationDegrees(key.spin()));
            if (sprite != null) sheet(pose, out, sprite, cell, radius * 2, alpha, color);
            else EnergyGeometry.texturedQuad(out, pose.last().pose(), radius, alpha,
                    red(color), green(color), blue(color));
            pose.popPose();
        }
    }

    private static void sheet(PoseStack pose, Sink out, Layer layer, int cell,
                              float width, float alpha, int color) {
        int columns = layer.integer("columns"), rows = layer.integer("rows");
        float height = width * layer.imageHeight() / rows * columns / layer.imageWidth();
        float left = -width * layer.number("pivot_x"), top = height * layer.number("pivot_y");
        int x = cell % columns, y = cell / columns;
        float du = .5f / layer.imageWidth(), dv = .5f / layer.imageHeight();
        float u0 = (float) x / columns + du, u1 = (float) (x + 1) / columns - du;
        float v0 = (float) y / rows + dv, v1 = (float) (y + 1) / rows - dv;
        if (!layer.text("blend").equals("mask")) color = 0xffffff;
        alpha *= layer.number("opacity");
        float r = red(color), g = green(color), b = blue(color);
        var matrix = pose.last().pose();
        out.vertex(matrix, left, top - height, 0, u0, v1, r, g, b, alpha);
        out.vertex(matrix, left + width, top - height, 0, u1, v1, r, g, b, alpha);
        out.vertex(matrix, left + width, top, 0, u1, v0, r, g, b, alpha);
        out.vertex(matrix, left, top, 0, u0, v0, r, g, b, alpha);
    }

    private static float red(int color) { return (color >> 16 & 255) / 255f; }
    private static float green(int color) { return (color >> 8 & 255) / 255f; }
    private static float blue(int color) { return (color & 255) / 255f; }

    private static boolean finite(Vec3 vector) {
        return Double.isFinite(vector.x) && Double.isFinite(vector.y) && Double.isFinite(vector.z);
    }

    private static int interpolateColor(int first, int second, float t) {
        int r = Math.round(((first >>> 16) & 255) + (((second >>> 16) & 255) - ((first >>> 16) & 255)) * t);
        int g = Math.round(((first >>> 8) & 255) + (((second >>> 8) & 255) - ((first >>> 8) & 255)) * t);
        int b = Math.round((first & 255) + ((second & 255) - (first & 255)) * t);
        return r << 16 | g << 8 | b;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
