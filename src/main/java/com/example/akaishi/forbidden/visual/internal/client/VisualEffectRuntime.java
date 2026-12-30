package com.example.akaishi.forbidden.visual.internal.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph.PassContext;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import com.mojang.math.Axis;
import com.example.akaishi.forbidden.visual.api.client.effect.VisualEffectAssets;
import com.example.akaishi.forbidden.visual.api.client.effect.VisualEffectPlayer;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.ProceduralMeshGeometry;
import com.example.akaishi.forbidden.visual.api.client.particle.GpuParticles;
import com.example.akaishi.forbidden.visual.api.client.VisualLibrary;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.post.SceneOptics;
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
    private static final int MAX_VERTICES_PER_FRAME = GeometryPass.MAX_VERTICES;
    private static final AtomicLong NEXT_HANDLE = new AtomicLong(1L);
    private static final List<Instance> ACTIVE = new ArrayList<>();
    private record BloomContributor(BooleanSupplier active, Consumer<PassContext<VisualPipelineFrame>> draw) { }
    private static final Map<ResourceLocation, BloomContributor> BLOOM_CONTRIBUTORS = new LinkedHashMap<>();
    private static boolean registered;

    private record Instance(long handle, VisualEffectAsset asset, Vec3 origin, ClientLevel level,
                            long startTick, VisualEffectPlayer.Params params, Map<Layer, EmitterTrack> emitters) {
        Instance(long handle, VisualEffectAsset asset, Vec3 origin, ClientLevel level, VisualEffectPlayer.Params params) {
            this(handle, asset, origin, level, level.getGameTime(), params, new LinkedHashMap<>());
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

        Vec3 span() {
            return params.target() == null ? null : params.target().subtract(origin);
        }

        Vec3 liveOrigin(float partialTick) {
            int entityId = params.attachEntityId();
            if (entityId < 0) return origin;
            var entity = level.getEntity(entityId);
            if (entity == null || !entity.isAlive() || entity.isRemoved()) return origin;
            var localPlayer = Minecraft.getInstance().player;
            if (localPlayer != null && entity != localPlayer && (entity.isInvisible() || entity.isCrouching())) {
                return origin;
            }
            Vec3 offset = params.attachOffset();
            if (offset != null && offset.lengthSqr() > 1e-6) {
                return entity.getPosition(partialTick).add(offset);
            }
            return entity.getPosition(partialTick).add(0, entity.getBbHeight() * 0.5, 0);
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
            Vec3 span = instance.span();
            Vec3 base = center(instance.asset(), layer, age, span);
            if (ClientVisualBudget.detailScale(instance.level(), instance.origin().add(base)) <= 0) return;
            if (sprite == null && VisualLibrary.settings().gpuParticles()) {
                int rawCount = (int) Math.min(256L, end - first);
                if (rawCount > 0) {
                    emitToGpu(instance, layer, base, rawCount);
                }
                return;
            }
            for (long index = first; index < end && live.size() < MAX_TRACKED_EMITTER_PARTICLES; index++) {
                if (!ForbiddenVisualBudgets.SPELL.reserve(instance.level(), 1)) break;
                live.add(spawn(layer, seed, tick, index, base));
            }
        }

        private static void emitToGpu(Instance instance, Layer layer, Vec3 localBase, int rawCount) {
            float instScale = instance.params().scale();
            Vec3 worldOrigin = instance.liveOrigin(1f).add(localBase.scale(instance.span() != null ? 1d : instScale));
            Vec3 vel = layer.vector("velocity");
            float scaleVel = 20f * instScale;
            float spread = layer.number("spread") * 20f * instScale;
            float extent = layer.number("extent") * instScale;
            float lifeSec = Math.max(0.15f, layer.lifetime() / 20f);
            float startSize = Math.max(0.015f, layer.number("radius") * instScale * 1.15f);
            float endSize = Math.max(0.005f, startSize * layer.number("end_size"));
            int c0 = 0xFF000000 | resolveBaseColor(layer, instance.params());
            int c1 = 0xFF000000 | resolveAccentColor(layer, instance.params());
            float drag = Math.max(0.15f, layer.number("drag") * 20f);
            float gravity = layer.number("gravity") * 400f;
            float swirl = (float) Math.toRadians(layer.number("swirl")) * 20f;
            float stretch = layer.number("stretch");
            GpuParticles.Shape shape = switch (layer.text("shape")) {
                case "cone" -> GpuParticles.Shape.CONE;
                case "disc", "ring" -> GpuParticles.Shape.RING;
                case "shell" -> GpuParticles.Shape.SHELL;
                case "volume" -> GpuParticles.Shape.SPHERE;
                default -> GpuParticles.Shape.POINT;
            };
            GpuParticles.Mode mode = stretch > 0.35f ? GpuParticles.Mode.SPARK
                    : stretch > 0f ? GpuParticles.Mode.VELOCITY_STRETCH
                    : GpuParticles.Mode.BILLBOARD;
            Vec3 axis = instance.params().axis();
            float ax = axis != null ? (float) axis.x : (float) vel.x;
            float ay = axis != null ? (float) axis.y : (float) vel.y;
            float az = axis != null ? (float) axis.z : (float) vel.z;
            int boostedCount = Math.min(512, Math.max(rawCount, rawCount * 3));
            GpuParticles.emit(new GpuParticles.EmitRequest(
                    worldOrigin.x, worldOrigin.y, worldOrigin.z,
                    (float) vel.x * scaleVel, (float) vel.y * scaleVel, (float) vel.z * scaleVel,
                    spread, extent, Math.max(5f, layer.number("cone")),
                    ax, ay, az,
                    boostedCount, lifeSec * 0.7f, lifeSec,
                    startSize, endSize, c0, c1,
                    drag, gravity, 1.35f + layer.glow() * 1.1f, swirl,
                    1.0f + layer.glow() * 0.85f, stretch * 2.5f, shape, mode));
        }
    }

    private static final VisualRenderGraph<VisualPipelineFrame> GRAPH = VisualRenderGraph.<VisualPipelineFrame>builder()
            .resource(VisualRenderGraph.HOST_OUTPUT, VisualRenderGraph.ResourceKind.EXTERNAL)
            .pass("effect_instances", VisualEffectRuntime::renderPass,
                    VisualRenderGraph.ResourceUse.write(VisualRenderGraph.HOST_OUTPUT))
            .compile();

    private VisualEffectRuntime() { }

    public static void registerBloomContributor(ResourceLocation id, BooleanSupplier active,
                                                Consumer<PassContext<VisualPipelineFrame>> draw) {
        if (id == null || active == null || draw == null) return;
        BLOOM_CONTRIBUTORS.put(id, new BloomContributor(active, draw));
    }

    private static boolean hasActiveContributors() {
        for (var contributor : BLOOM_CONTRIBUTORS.values()) {
            if (contributor.active().getAsBoolean()) return true;
        }
        return false;
    }

    private static boolean hasBloomInstances() {
        for (var instance : ACTIVE) {
            if (instance.params().bloomTicks() > 0) return true;
        }
        return false;
    }

    public static void registerWorld() {
        RenderSystem.assertOnRenderThreadOrInit();
        if (registered) return;
        registered = true;
        GpuParticleRuntime.register();
        VisualPipeline.registerWorld(ID, () -> !ACTIVE.isEmpty() || hasActiveContributors(),
                frame -> VisualBloomProbe.select(GRAPH, hasActiveContributors() || hasBloomInstances()));
    }

    public static long play(ResourceLocation effectId, Vec3 worldOrigin) {
        return play(effectId, worldOrigin, VisualEffectPlayer.Params.DEFAULT);
    }

    public static long play(ResourceLocation effectId, Vec3 worldOrigin, VisualEffectPlayer.Params rawParams) {
        RenderSystem.assertOnRenderThreadOrInit();
        if (effectId == null || worldOrigin == null || !finite(worldOrigin)) return -1L;
        Minecraft minecraft = Minecraft.getInstance();
        var level = minecraft.level;
        if (level == null || ACTIVE.size() >= MAX_INSTANCES) return -1L;
        VisualEffectAsset asset = VisualEffectAssets.get(effectId).orElse(null);
        if (asset == null || !ClientVisualBudget.admitEffect(CHANNEL)) return -1L;
        VisualEffectPlayer.Params params = sanitize(rawParams);
        if (params.alpha() <= 0.004f) return -1L;
        long handle = NEXT_HANDLE.getAndIncrement();
        ACTIVE.add(new Instance(handle, asset, worldOrigin, level, params));
        if (params.opticsStrength() > 0.25f && VisualLibrary.settings().gpuParticles()) {
            float radius = clamp(2.6f * params.scale(), 2.0f, 10.0f);
            float radial = params.opticsStrength() * 7.5f;
            float swirl = params.opticsStrength() * 4.2f;
            GpuParticles.addForceField(new GpuParticles.ForceField(
                    worldOrigin.x, worldOrigin.y, worldOrigin.z,
                    radius, radial, swirl, 1.4f, Math.min(2.5f, asset.durationTicks() / 20f)));
        }
        if (params.bloomTicks() > 0) {
            VisualBloomProbe.activate(params.bloomTicks());
        }
        return handle;
    }

    private static VisualEffectPlayer.Params sanitize(VisualEffectPlayer.Params raw) {
        if (raw == null) return VisualEffectPlayer.Params.DEFAULT;
        int tint = raw.tintRgb() >= 0 ? (raw.tintRgb() & 0xFFFFFF) : -1;
        int accent = raw.accentRgb() >= 0 ? (raw.accentRgb() & 0xFFFFFF) : -1;
        float scale = Float.isFinite(raw.scale()) ? clamp(raw.scale(), 0.15f, 8f) : 1f;
        float alpha = Float.isFinite(raw.alpha()) ? clamp(raw.alpha(), 0f, 1f) : 1f;
        Vec3 axis = raw.axis() != null && finite(raw.axis()) && raw.axis().lengthSqr() > 1e-6
                ? raw.axis().normalize() : null;
        int bloom = Math.max(0, Math.min(60, raw.bloomTicks()));
        Vec3 target = raw.target() != null && finite(raw.target()) ? raw.target() : null;
        float optics = Float.isFinite(raw.opticsStrength()) ? clamp(raw.opticsStrength(), 0f, 1f) : 0f;
        int attachId = raw.attachEntityId();
        Vec3 attachOffset = raw.attachOffset() != null && finite(raw.attachOffset()) ? raw.attachOffset() : null;
        return new VisualEffectPlayer.Params(tint, accent, scale, alpha, axis, bloom, target, optics, attachId, attachOffset);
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
        GpuParticleRuntime.clearParticles();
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
        VisualPipelineFrame frame = pass.frame();
        if (frame.level() != Minecraft.getInstance().level) return;
        // 1) Draw unified continuous bloom contributors (word magic InkBatches + personal wards)
        for (var contributor : BLOOM_CONTRIBUTORS.values()) {
            if (contributor.active().getAsBoolean()) {
                contributor.draw().accept(pass);
            }
        }
        if (ACTIVE.isEmpty()) return;
        for (var instance : ACTIVE) {
            if (instance.level() != frame.level()) continue;
            float optics = instance.params().opticsStrength();
            if (optics <= 0.01f) continue;
            float age = frame.level().getGameTime() - instance.startTick() + frame.partialTick();
            if (age < 0 || age >= instance.asset().durationTicks()) continue;
            float progress = age / Math.max(1f, instance.asset().durationTicks());
            float envelope = smooth(age / 2.2f) * (1f - smooth((progress - 0.16f) / 0.84f));
            float strength = optics * instance.params().alpha() * envelope;
            if (strength > 0.01f) {
                int rgb = instance.params().tintRgb() >= 0 ? instance.params().tintRgb() : 0xA78BFA;
                float radius = clamp(2.15f * instance.params().scale(), 1.15f, 5.2f);
                Vec3 livePos = instance.liveOrigin(frame.partialTick());
                Vec3 opticsPos = instance.params().target() != null
                        ? livePos.lerp(instance.params().target(), 0.5)
                        : livePos;
                SceneOptics.submit(frame, new SceneOptics.Field(
                        opticsPos, radius, age, rgb,
                        strength * 0.88f, strength * 0.58f, strength * 0.24f,
                        strength * 0.52f, strength * 0.16f, strength * 0.40f));
            }
        }
        var batches = new Batches(pass);
        for (var instance : ACTIVE) {
            if (instance.level() != frame.level()) continue;
            float age = frame.level().getGameTime() - instance.startTick() + frame.partialTick();
            for (var layer : instance.asset().layers()) {
                if ((layer.kind() == VisualEffectAsset.Kind.FLOW || layer.kind() == VisualEffectAsset.Kind.MESH)
                        && layer.visible() && age >= layer.startTick() && age < layer.endTick()) {
                    // All effects are color-only. One snapshot remains valid for every flow/mesh in this view.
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
                Vec3 worldOrigin = instance.liveOrigin(frame.partialTick());
                Vec3 targetPos = instance.params().target();
                if (targetPos != null) {
                    if (!com.example.akaishi.forbidden.visual.api.client.pipeline.VisualCulling.isCapsuleVisible(
                            frame, worldOrigin.x, worldOrigin.y, worldOrigin.z,
                            targetPos.x, targetPos.y, targetPos.z,
                            Math.max(2.5, 3.0 * instance.params().scale()))) {
                        continue;
                    }
                } else if (!com.example.akaishi.forbidden.visual.api.client.pipeline.VisualCulling.isSphereVisible(
                        frame, worldOrigin.x, worldOrigin.y, worldOrigin.z,
                        Math.max(4.0, 8.0 * instance.params().scale()))) {
                    continue;
                }
                Vec3 origin = worldOrigin.subtract(frame.camera().getPosition());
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
                            drawEmitter(batches, frame, pose, instance.params(), instance.span(), emitter, age, local, key);
                        } else {
                            drawLayer(batches, frame, pose, instance.asset(), instance.params(), instance.span(), layer, age, local, key);
                        }
                    } finally {
                        pose.popPose();
                    }
                }
            }
        } catch (RuntimeException failure) {
            throw failure;
        }
    }

    private static int vertexLimit(Layer layer, EmitterTrack emitter) {
        return switch (layer.kind()) {
            case RING -> layer.integer("segments") * 4;
            case PROJECTILE -> (12 + 24) * 4;
            case BEAM -> 8;
            case BURST -> layer.integer("count") * 8;
            case EMITTER -> emitter.live.size() * (layer.number("stretch") > 0 ? 8 : 4);
            case FLOW, SHEET -> 4;
            case MESH -> ProceduralMeshGeometry.vertexCount(
                    ProceduralMeshGeometry.Primitive.valueOf(layer.text("primitive").toUpperCase(java.util.Locale.ROOT)),
                    layer.integer("segments"), layer.integer("rings"));
            case DECAL -> 128;
        };
    }

    private static int resolveBaseColor(Layer layer, VisualEffectPlayer.Params params) {
        if (params.tintRgb() < 0) return layer.color();
        int authored = layer.color();
        int r = (authored >>> 16) & 255, g = (authored >>> 8) & 255, b = authored & 255;
        // Preserve incandescent warm-white core layers by tinting them lightly toward the ink.
        if (Math.min(r, Math.min(g, b)) >= 232) {
            return interpolateColor(authored, params.tintRgb(), 0.24f);
        }
        return params.tintRgb();
    }

    private static int resolveAccentColor(Layer layer, VisualEffectPlayer.Params params) {
        if (params.tintRgb() < 0) return layer.accent();
        if (params.accentRgb() >= 0) return params.accentRgb();
        return interpolateColor(params.tintRgb(), 0xFFF2D0, 0.52f);
    }

    private static void drawLayer(Batches batches, VisualPipelineFrame frame, PoseStack pose, VisualEffectAsset asset,
                                  VisualEffectPlayer.Params params, Vec3 span, Layer layer,
                                  float age, float local, VisualEffectAsset.Sample key) {
        float progress = local / layer.durationTicks();
        float instScale = params.scale();
        if (layer.kind() != VisualEffectAsset.Kind.PROJECTILE && layer.kind() != VisualEffectAsset.Kind.BEAM) {
            Vec3 anchor = span != null ? center(asset, layer, age, span) : center(asset, layer, age, null).scale(instScale);
            pose.translate(anchor.x, anchor.y, anchor.z);
        }
        float alpha = key.alpha() * params.alpha();
        int baseColor = resolveBaseColor(layer, params);
        int accentColor = resolveAccentColor(layer, params);
        int color = interpolateColor(baseColor, accentColor, progress);
        float r = red(color), g = green(color), b = blue(color);
        float scale = key.scale() * instScale;
        switch (layer.kind()) {
            case RING -> {
                orient(frame, pose, layer, key.spin(), false, params.axis());
                boolean fixed = layer.flag("fixed");
                float radius = layer.number("radius") * scale
                        * (fixed ? 1 : 1 - .88f * (1 - progress) * (1 - progress));
                float opacity = fixed ? alpha : alpha * (1 - smooth(progress));
                float width = Math.min(layer.number("width") * scale, radius * .8f);
                batches.energy(layer, out -> EnergyGeometry.ringBand(out, pose.last().pose(), radius - width, radius,
                        layer.integer("segments"), 0, 360, opacity, opacity * .15f, r, g, b));
            }
            case FLOW -> {
                orient(frame, pose, layer, key.spin(), layer.text("facing").equals("camera"), params.axis());
                float start = layer.number("dissolve_at");
                float dissolve = start == 1 ? 0 : smooth((progress - start) / (1 - start));
                float opacity = ClientVisualShaders.available(ClientVisualShaders.ASTRAL_FLOW)
                        ? alpha : alpha * (1 - dissolve);
                batches.draw(VisualMaterials.ASTRAL_FLOW, VEIL,
                        Map.of("Phase", local * .05f, "Strength", 1 + .5f * layer.glow(),
                                "Dissolve", dissolve, "NoiseStrength", layer.number("noise"),
                                "FlowSpeed", layer.number("flow_speed")), false,
                        out -> EnergyGeometry.texturedQuad(out, pose.last().pose(),
                                layer.number("radius") * scale, opacity, r, g, b));
            }
            case PROJECTILE -> batches.energy(layer, out -> {
                Vec3 head = span != null ? tip(layer, age, span) : tip(layer, age, null).scale(instScale);
                Vec3 previous = head;
                float length = Math.min(local, layer.number("tail_ticks"));
                float radius = layer.number("radius") * scale;
                for (int step = 1; step <= 24 && length > 0; step++) {
                    Vec3 point = span != null
                            ? tip(layer, age - length * step / 24f, span)
                            : tip(layer, age - length * step / 24f, null).scale(instScale);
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
                Vec3 beamFrom = span != null ? key.offset() : layer.vector("from").add(key.offset()).scale(instScale);
                Vec3 beamTo = span != null ? tip(layer, age, span) : tip(layer, age, null).scale(instScale);
                batches.energy(layer, out -> ribbon(pose, out, beamFrom, beamTo, layer.number("width") * scale, opacity, color, true));
            }
            case BURST -> batches.energy(layer, out -> drawBurst(asset.seed(), layer, local, scale, key.spin(),
                    alpha, r, g, b, params.axis(), pose, out));
            case SHEET -> {
                int cell = layer.frameCell(local, age);
                if (cell < 0) return;
                orient(frame, pose, layer, key.spin(), layer.text("facing").equals("camera"), params.axis());
                batches.sprite(layer, out -> sheet(pose, out, layer, cell, layer.number("width") * scale,
                        alpha, color, params.tintRgb() >= 0));
            }
            case MESH -> {
                orient(frame, pose, layer, key.spin(), false, params.axis());
                float start = layer.number("dissolve_at");
                float dissolve = start >= 1f ? 0f : smooth((progress - start) / Math.max(1e-4f, 1f - start));
                float opacity = ClientVisualShaders.available(ClientVisualShaders.ASTRAL_FLOW)
                        ? alpha : alpha * (1f - dissolve);
                var prim = ProceduralMeshGeometry.Primitive.valueOf(layer.text("primitive").toUpperCase(java.util.Locale.ROOT));
                batches.draw(VisualMaterials.ASTRAL_FLOW, VEIL,
                        Map.of("Phase", local * .05f, "Strength", 1f + .55f * layer.glow(),
                                "Dissolve", dissolve, "NoiseStrength", layer.number("noise"),
                                "FlowSpeed", layer.number("flow_speed"),
                                "Polar", 0f, "Fresnel", layer.number("fresnel")), false,
                        out -> ProceduralMeshGeometry.emit(out, pose.last().pose(), prim,
                                layer.number("radius") * scale, layer.number("height") * scale,
                                layer.number("thickness") * scale, layer.integer("segments"),
                                layer.integer("rings"), layer.number("arc"), opacity, r, g, b));
            }
            case DECAL -> {
                orient(frame, pose, layer, key.spin(), false, params.axis());
                float start = layer.number("dissolve_at");
                float dissolve = start >= 1f ? 0f : smooth((progress - start) / Math.max(1e-4f, 1f - start));
                float decalRadius = layer.number("radius") * scale;
                float decalDepth = layer.number("depth") * scale;
                boolean drawn = DepthProjectedDecalRenderer.draw(frame, pose.last().pose(),
                        decalRadius, decalDepth, baseColor, accentColor, alpha,
                        local * 0.05f * Math.max(0.1f, Math.abs(layer.number("flow_speed"))),
                        dissolve, layer.number("noise"), 1f + 0.5f * layer.glow());
                if (!drawn) {
                    float fallbackAlpha = alpha * (1f - dissolve);
                    pose.pushPose();
                    pose.mulPose(Axis.XP.rotationDegrees(90f));
                    batches.energy(layer, out -> EnergyGeometry.ringBand(out, pose.last().pose(),
                            decalRadius * 0.65f, decalRadius, 32, 0, 360, fallbackAlpha, fallbackAlpha * 0.2f, r, g, b));
                    pose.popPose();
                }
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
            GeometryPass.tryEffect(pass, id, texture, overrides, smooth,
                    writer -> emit.accept((matrix, x, y, z, u, v, r, g, b, a) -> writer.vertex(matrix, x, y, z, u, v, r, g, b, a)));
        }
    }

    private static void orient(VisualPipelineFrame frame, PoseStack pose, Layer layer, float spin,
                               boolean billboard, Vec3 axis) {
        if (billboard) {
            pose.mulPose(frame.camera().rotation());
        } else {
            if (axis != null && layer.vector("rotation").lengthSqr() < 1e-4) {
                float yaw = (float) Math.toDegrees(Math.atan2(axis.x, axis.z));
                float pitch = (float) Math.toDegrees(-Math.asin(clamp((float) axis.y, -1f, 1f)));
                pose.mulPose(Axis.YP.rotationDegrees(yaw));
                pose.mulPose(Axis.XP.rotationDegrees(pitch));
            } else {
                Vec3 rotation = layer.vector("rotation");
                pose.mulPose(Axis.ZP.rotationDegrees((float) rotation.z));
                pose.mulPose(Axis.YP.rotationDegrees((float) rotation.y));
                pose.mulPose(Axis.XP.rotationDegrees((float) rotation.x));
            }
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

    private static void drawBurst(int seed, Layer layer, float local, float scale, float spin,
                                  float alpha, float r, float g, float b, Vec3 axis, PoseStack pose, Sink consumer) {
        float progress = clamp(local / Math.max(1f, layer.durationTicks()), 0f, 1f);
        float ease = 1f - (1f - progress) * (1f - progress);
        float baseReach = layer.number("reach") * scale * (0.14f + ease * 0.86f);
        int count = layer.integer("count");
        float baseWidth = layer.number("width") * scale * (1f - 0.55f * progress);
        float fade = alpha * (1f - smooth(progress * 0.92f));
        if (fade <= 0.004f || baseWidth <= 0.001f) return;
        int layerHash = seed * 31 + layer.id().hashCode();
        double spinRad = spin * Math.PI / 180d;
        for (int i = 0; i < count; i++) {
            // Deterministic 3D Fibonacci-like shell distribution with unequal spoke lengths for organic burst depth.
            int h = (layerHash + i * 73856093) ^ (i * 19349663);
            float jitter = ((h & 255) / 255f);
            double azimuth = i * 2.39996323 + spinRad + jitter * 0.35;
            double pitch = count <= 6 ? 0d : (((i + 0.5) / count) * 1.48 - 0.74) * Math.PI * 0.42;
            float cosP = (float) Math.cos(pitch);
            float dx = (float) (Math.cos(azimuth) * cosP);
            float dy = (float) Math.sin(pitch);
            float dz = (float) (Math.sin(azimuth) * cosP);
            if (axis != null) {
                // Gently bias rays forward along the impact/release axis for directional punch.
                double bx = dx + axis.x * 0.42;
                double by = dy + axis.y * 0.42;
                double bz = dz + axis.z * 0.42;
                double bl = Math.sqrt(bx * bx + by * by + bz * bz);
                if (bl > 1e-4) {
                    dx = (float) (bx / bl);
                    dy = (float) (by / bl);
                    dz = (float) (bz / bl);
                }
            }
            float reach = baseReach * (0.68f + 0.48f * jitter);
            float start = reach * (0.12f + 0.58f * progress * progress);
            float halfLen = Math.max(0.01f, (reach - start) * 0.5f);
            float mid = (reach + start) * 0.5f;
            float w = baseWidth * (0.75f + 0.45f * (1f - jitter));
            // Compute two orthogonal cross vectors so each spoke is volumetric from every angle.
            float ux = Math.abs(dy) < 0.9f ? 0f : 1f;
            float uy = Math.abs(dy) < 0.9f ? 1f : 0f;
            float s1x = dy * 0f - dz * uy;
            float s1y = dz * ux - dx * 0f;
            float s1z = dx * uy - dy * ux;
            float s1l = (float) Math.sqrt(s1x * s1x + s1y * s1y + s1z * s1z);
            if (s1l < 1e-5f) continue;
            s1x /= s1l; s1y /= s1l; s1z /= s1l;
            float s2x = dy * s1z - dz * s1y;
            float s2y = dz * s1x - dx * s1z;
            float s2z = dx * s1y - dy * s1x;
            pose.pushPose();
            pose.translate(dx * mid, dy * mid, dz * mid);
            var matrix = pose.last().pose();
            EnergyGeometry.texturedRibbon(consumer, matrix, dx, dy, dz, s1x, s1y, s1z, halfLen, w, fade, r, g, b);
            EnergyGeometry.texturedRibbon(consumer, matrix, dx, dy, dz, s2x, s2y, s2z, halfLen, w, fade * 0.85f, r, g, b);
            pose.popPose();
        }
    }

    private static void drawEmitter(Batches batches, VisualPipelineFrame frame, PoseStack pose,
                                    VisualEffectPlayer.Params params, Vec3 span, EmitterTrack track,
                                    float age, float local, VisualEffectAsset.Sample key) {
        boolean stretch = track.layer.number("stretch") > 0;
        if (stretch || track.sprite == null) {
            batches.energy(track.layer, out -> {
                if (stretch) drawParticles(frame, pose, params, span, track, age, local, key, out, true);
                if (track.sprite == null) drawParticles(frame, pose, params, span, track, age, local, key, out, false);
            });
        }
        if (track.sprite != null) {
            batches.sprite(track.sprite, out -> drawParticles(frame, pose, params, span, track, age, local, key, out, false));
        }
    }

    private static void drawParticles(VisualPipelineFrame frame, PoseStack pose, VisualEffectPlayer.Params params,
                                      Vec3 span, EmitterTrack track, float age, float local, VisualEffectAsset.Sample key,
                                      Sink out, boolean tails) {
        Layer layer = track.layer, sprite = track.sprite;
        float stretch = layer.number("stretch"), fade = layer.number("fade");
        float instScale = params.scale();
        float posScale = span != null ? 1f : instScale;
        int life = layer.lifetime();
        int overridePrimary = resolveBaseColor(layer, params);
        int overrideAccent = resolveAccentColor(layer, params);
        boolean tintOverride = params.tintRgb() >= 0;
        for (Particle particle : track.live) {
            float dt = local - particle.born();
            if (dt < 0 || dt >= life) continue;
            int cell = sprite == null ? 0 : sprite.frameCell(dt, age);
            if (cell < 0) continue;
            float f = dt / life;
            float alpha = key.alpha() * params.alpha() * smooth((dt + .35f) / Math.min(2, life * .35f))
                    * (fade > 0 ? smooth((1 - f) / fade) : 1);
            float radius = particle.radius() * key.scale() * instScale * (1 + (layer.number("end_size") - 1) * smooth(f));
            int startColor = tintOverride ? (particle.color() == layer.accent() ? overrideAccent : overridePrimary) : particle.color();
            int color = interpolateColor(startColor, overrideAccent, layer.number("tint_end") * smooth(f));
            Vec3 at = particle.position(layer, dt, key.spin()).scale(posScale);
            if (tails) {
                Vec3 offset = particle.position(layer, Math.max(0, dt - stretch), key.spin()).scale(posScale).subtract(at);
                Vec3 tail = at.add(offset.scale(Math.min(1, Math.max(.1, 18 * radius) / Math.max(1e-7, offset.length()))));
                ribbon(pose, out, tail, at, radius * .62f, alpha * .72f, color, false);
                continue;
            }
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            pose.mulPose(frame.camera().rotation());
            pose.mulPose(Axis.ZP.rotationDegrees(key.spin()));
            if (sprite != null) sheet(pose, out, sprite, cell, radius * 2, alpha, color, tintOverride);
            else EnergyGeometry.texturedQuad(out, pose.last().pose(), radius, alpha,
                    red(color), green(color), blue(color));
            pose.popPose();
        }
    }

    private static void sheet(PoseStack pose, Sink out, Layer layer, int cell,
                              float width, float alpha, int color, boolean tintOverride) {
        int columns = layer.integer("columns"), rows = layer.integer("rows");
        float height = width * layer.imageHeight() / rows * columns / layer.imageWidth();
        float left = -width * layer.number("pivot_x"), top = height * layer.number("pivot_y");
        int x = cell % columns, y = cell / columns;
        float du = .5f / layer.imageWidth(), dv = .5f / layer.imageHeight();
        float u0 = (float) x / columns + du, u1 = (float) (x + 1) / columns - du;
        float v0 = (float) y / rows + dv, v1 = (float) (y + 1) / rows - dv;
        String blend = layer.text("blend");
        if (!blend.equals("mask") && !blend.equals("add") && !tintOverride) color = 0xffffff;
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
