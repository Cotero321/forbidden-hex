package com.example.akaishi.forbidden.forge.magic.visual;

import com.example.akaishi.forbidden.brewing.BrewingPotionData;
import com.example.akaishi.forbidden.brewing.BrewingPotionProjectile;
import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.visual.api.particle.MoteOptions;
import com.example.akaishi.forbidden.magic.projectile.SpellProjectile;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.ParticleStatus;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.visual.api.trail.VisualTrail;

public final class ProjectileTrailEffects {
    public static final ProjectileTrailEffects INSTANCE = new ProjectileTrailEffects();
    private static final int BURST_TICKS = 16;
    private static final ResourceLocation LAYER_ID = ResourceLocation.tryBuild("forbidden_hex", "projectile_trails");
    private static final class Trail {
        private final Entity entity;
        private final VisualTrail path = new VisualTrail();
        private int coreRgb;
        private int auraRgb;
        private float width;
        private float alpha;
        private boolean brewing;

        private Trail(Entity entity) {
            this.entity = entity;
        }
    }

    private record Burst(Vec3 position, int rgb, long started) { }

    private final Map<UUID, Trail> trails = new LinkedHashMap<>();
    private final NativeTrailGeometry nativeTrailGeometry = new NativeTrailGeometry();
    private final List<Burst> bursts = new ArrayList<>();
    private final List<Burst> hexBursts = new ArrayList<>();
    private final MultiBufferSource.BufferSource buffers = MultiBufferSource.immediate(new BufferBuilder(8192));
    private ClientLevel world;

    private ProjectileTrailEffects() { }

    public void registerWorld() {
        var ready = (java.util.function.BooleanSupplier) () -> world == Minecraft.getInstance().level
                && (!trails.isEmpty() || !bursts.isEmpty() || !hexBursts.isEmpty());
        if (Boolean.getBoolean("forbidden_hex.legacyProjectileTrails")
                || Boolean.getBoolean("forbidden_hex.legacyWorldRenderLayers")) {
            VisualPipeline.registerLegacyWorld(LAYER_ID, ready, this::renderLegacy);
            return;
        }
        var graph = VisualRenderGraph.<VisualPipelineFrame>builder()
                .resource(VisualRenderGraph.HOST_OUTPUT, VisualRenderGraph.ResourceKind.EXTERNAL)
                .pass("projectile_trails", pass -> render(pass.frame(), pass),
                        VisualRenderGraph.ResourceUse.write(VisualRenderGraph.HOST_OUTPUT))
                .compile();
        VisualPipeline.registerWorld(LAYER_ID, ready, frame -> graph, this::renderLegacy);
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft minecraft = Minecraft.getInstance();
        syncWorld(minecraft.level);
        if (world == null || minecraft.isPaused()) return;
        long now = world.getGameTime();
        int lifetime = trailLifetime();
        for (Trail trail : trails.values()) trail.path.prune(now, lifetime);
        trails.values().removeIf(trail -> trail.path.isEmpty()
                || !ForbiddenVisualConfig.PROJECTILE_TRAILS.get()
                || trail.brewing && !ForbiddenVisualConfig.BREWING_EFFECTS.get());
        bursts.removeIf(burst -> now - burst.started() >= BURST_TICKS);
        hexBursts.removeIf(burst -> now - burst.started() >= BURST_TICKS);
        if (!ForbiddenVisualConfig.BREWING_EFFECTS.get()) bursts.clear();
        int limit = trailLimit();
        while (trails.size() > limit) trails.remove(trails.keySet().iterator().next());
        if (!ForbiddenVisualConfig.PROJECTILE_TRAILS.get() || limit == 0) return;
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        double range = ForbiddenVisualConfig.EFFECT_DISTANCE.get();
        for (Entity entity : world.entitiesForRendering()) {
            if (entity.isRemoved() || entity.position().distanceToSqr(camera) > range * range) continue;
            if (entity instanceof SpellProjectile projectile) {
                var visual = projectile.visual();
                if (visual == null || visual.effectId().isEmpty()) continue;
                observe(entity, visual.inkRgb(), visual.sourceRgb(),
                        Math.max(0.035f, Math.min(0.22f, visual.baseSize() * 0.13f)),
                        Math.min(0.85f, visual.brightness() * 0.65f), false, now, limit);
            } else if (entity instanceof com.example.akaishi.forbidden.boss.agaitolos.entity.AgaitolosHexOrb) {
                observe(entity, 0xDDB76A, 0x8963B8, 0.065f, 0.72f, false, now, limit);
            } else if (entity instanceof BrewingPotionProjectile projectile && ForbiddenVisualConfig.BREWING_EFFECTS.get()) {
                BrewingPotionData.read(projectile.getItem()).filter(data -> !data.hideParticles()).ifPresent(data ->
                        observe(entity, data.color(), 0xCFEEE4,
                                0.035f, 0.45f, true, now, limit));
            }
        }
    }

    private void observe(Entity entity, int core, int aura, float width, float alpha,
            boolean brewing, long now, int limit) {
        Trail trail = trails.get(entity.getUUID());
        if (trail == null || trail.entity != entity) {
            if (trails.size() >= limit) return;
            trail = new Trail(entity);
            trails.put(entity.getUUID(), trail);
            trail.path.add(new Vec3(entity.xOld, entity.yOld, entity.zOld), now - 1, trailLifetime());
        }
        trail.coreRgb = core;
        trail.auraRgb = aura;
        trail.width = width;
        trail.alpha = alpha;
        trail.brewing = brewing;
        trail.path.add(entity.position(), now, trailLifetime());
    }

    public void hexOrbBurst(com.example.akaishi.forbidden.boss.agaitolos.entity.AgaitolosHexOrb orb) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!(orb.level() instanceof ClientLevel level) || level != minecraft.level) return;
        syncWorld(level);
        int limit = Math.min(32, ForbiddenVisualConfig.MAX_BURSTS.get());
        if (limit <= 0 || com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget.detailScale(
                orb.position().distanceToSqr(minecraft.gameRenderer.getMainCamera().getPosition())) <= 0f) return;
        while (hexBursts.size() >= limit) hexBursts.remove(0);
        trails.remove(orb.getUUID());
        hexBursts.add(new Burst(orb.position(), 0xDDB76A, level.getGameTime()));
    }

    public void shatter(BrewingPotionProjectile projectile) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!(projectile.level() instanceof ClientLevel level) || level != minecraft.level
                || !ForbiddenVisualConfig.BREWING_EFFECTS.get()) return;
        syncWorld(level);
        BrewingPotionData.read(projectile.getItem()).filter(data -> !data.hideParticles()).ifPresent(data -> {
            Vec3 point = projectile.position();
            double range = ForbiddenVisualConfig.EFFECT_DISTANCE.get();
            if (point.distanceToSqr(minecraft.gameRenderer.getMainCamera().getPosition()) > range * range) return;
            int rgb = data.color();
            int limit = ForbiddenVisualConfig.MAX_BURSTS.get();
            if (limit > 0) {
                while (bursts.size() >= limit) bursts.remove(0);
                bursts.add(new Burst(point, rgb, level.getGameTime()));
            }
            int count = minecraft.options.particles().get() == ParticleStatus.MINIMAL ? 3 : 12;
            for (int i = 0; i < count && com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualBudgets.BREWING.reserve(level, 1); i++) {
                double angle = level.random.nextDouble() * Math.PI * 2d;
                double speed = 0.035d + level.random.nextDouble() * 0.07d;
                level.addParticle(com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles.moteType().options(1, rgb), point.x, point.y + 0.04d, point.z,
                        Math.cos(angle) * speed, 0.02d + level.random.nextDouble() * 0.04d, Math.sin(angle) * speed);
            }
        });
    }

    private void renderLegacy(VisualPipelineFrame event) {
        render(event, null);
    }

    private void render(VisualPipelineFrame event, VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        boolean nativeEnergy = pass != null && GeometryPass.supportsEnergy(VisualMaterials.GLOW);
        Map<ResourceLocation, List<Sprite>> groups = nativeEnergy && (!bursts.isEmpty() || !hexBursts.isEmpty())
                ? new LinkedHashMap<>() : null;
        NativeTrailGeometry nativeTrails = nativeEnergy
                && GeometryPass.supportsEnergy(VisualMaterials.FLOW) ? nativeTrailGeometry : null;
        if (nativeTrails != null) nativeTrails.clear();
        boolean legacyBatchEnded = false;
        try {
            draw(event, groups, nativeTrails);
            // Preserve the old material order: animated strips, photon core, then burst decals.
            if (nativeTrails != null && !nativeTrails.isEmpty()) {
                GeometryPass.drawEnergy(pass, VisualMaterials.FLOW, SpellVfx.FILAMENT,
                        writer -> nativeTrails.submit(writer));
            }
            buffers.endBatch();
            legacyBatchEnded = true;
            if (groups != null) {
                groups.forEach((texture, sprites) ->
                        GeometryPass.drawEnergy(pass, VisualMaterials.GLOW, texture, writer -> {
                            for (Sprite sprite : sprites) writer.quad(sprite.pose(), sprite.halfSize(), sprite.argb());
                        }));
            }
        } finally {
            if (!legacyBatchEnded) buffers.endBatch();
        }
    }

    private record Sprite(Matrix4f pose, float halfSize, int argb) { }

    private static final class NativeTrailGeometry {
        private float[] data = new float[0];
        private int[] colors = new int[0];
        private int vertices;
        private final Vector3f transformed = new Vector3f();

        void clear() { vertices = 0; }
        boolean isEmpty() { return vertices == 0; }

        void strip(Matrix4f pose, Vec3 from, Vec3 to, Vec3 sideFrom, Vec3 sideTo, float width,
                   float fadeFrom, float fadeTo, float alpha, int rgb, float u0, float u1) {
            Vec3 a = sideFrom.scale(width * Math.sqrt(fadeFrom));
            Vec3 b = sideTo.scale(width * Math.sqrt(fadeTo));
            vertex(pose, from.subtract(a), u0, 0f, rgb, alpha * fadeFrom);
            vertex(pose, from.add(a), u0, 1f, rgb, alpha * fadeFrom);
            vertex(pose, to.add(b), u1, 1f, rgb, alpha * fadeTo);
            vertex(pose, to.subtract(b), u1, 0f, rgb, alpha * fadeTo);
        }

        void submit(GeometryPass.Writer writer) {
            for (int i = 0; i < vertices; i++) {
                int p = i * 5;
                writer.vertex(data[p], data[p + 1], data[p + 2], data[p + 3], data[p + 4], colors[i]);
            }
        }

        private void vertex(Matrix4f pose, Vec3 point, float u, float v, int rgb, float alpha) {
            if (vertices >= 65_536) throw new IllegalStateException("Projectile trail geometry limit exceeded");
            if (vertices == colors.length) {
                int next = Math.min(65_536, Math.max(256, colors.length * 2));
                colors = java.util.Arrays.copyOf(colors, next);
                data = java.util.Arrays.copyOf(data, next * 5);
            }
            pose.transformPosition((float) point.x, (float) point.y, (float) point.z, transformed);
            int p = vertices * 5;
            data[p] = transformed.x;
            data[p + 1] = transformed.y;
            data[p + 2] = transformed.z;
            data[p + 3] = u;
            data[p + 4] = v;
            int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
            colors[vertices++] = (a << 24) | (rgb & 0xFFFFFF);
        }
    }

    private void sprite(Map<ResourceLocation, List<Sprite>> groups, PoseStack pose, ResourceLocation texture,
                        Quaternionf billboard, float halfSize, float alpha, int rgb) {
        if (groups == null) {
            SpellVisualPainter.flatQuad(buffers, pose, texture, billboard, halfSize, alpha, rgb);
            return;
        }
        if (halfSize <= 0f || alpha <= .01f) return;
        Matrix4f transform = new Matrix4f(pose.last().pose());
        if (billboard != null) transform.rotate(billboard);
        int color = ((int) (alpha * 255f) << 24) | (rgb & 0xFFFFFF);
        groups.computeIfAbsent(texture, ignored -> new ArrayList<>()).add(new Sprite(transform, halfSize, color));
    }

    private void draw(VisualPipelineFrame event, Map<ResourceLocation, List<Sprite>> groups, NativeTrailGeometry nativeTrails) {
        PoseStack pose = event.poseStack();
        Vec3 camera = event.camera().getPosition();
        double now = world.getGameTime() + event.partialTick();
        if (ForbiddenVisualConfig.PROJECTILE_TRAILS.get()) {
            for (Trail trail : trails.values()) {
                if (!trail.brewing || ForbiddenVisualConfig.BREWING_EFFECTS.get()) {
                    paintTrail(pose, camera, trail, now, event.partialTick(), nativeTrails);
                }
            }
        }
        if (ForbiddenVisualConfig.BREWING_EFFECTS.get()) {
            double range = ForbiddenVisualConfig.EFFECT_DISTANCE.get();
            double rangeSquared = range * range;
            for (Burst burst : bursts) {
                float age = (float) (now - burst.started()) / BURST_TICKS;
                if (age < 0f || age >= 1f || burst.position().distanceToSqr(camera) > rangeSquared) continue;
                pose.pushPose();
                pose.translate(burst.position().x - camera.x, burst.position().y - camera.y + 0.035d,
                        burst.position().z - camera.z);
                sprite(groups, pose, SpellVfx.BREWING_MIST, event.camera().rotation(),
                        0.2f + age * 0.65f, (1f - age) * (1f - age) * 0.35f, burst.rgb());
                pose.mulPose(Axis.XP.rotationDegrees(-90f));
                sprite(groups, pose, SpellVfx.BREWING_RIPPLE, null,
                        0.15f + age * 1.7f, (1f - age) * (1f - age) * 0.6f, burst.rgb());
                pose.popPose();
            }
        }
        for (Burst burst : hexBursts) {
            float age = (float) (now - burst.started()) / BURST_TICKS;
            float detail = com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget.detailScale(
                    burst.position().distanceToSqr(camera));
            if (age < 0f || age >= 1f || detail <= 0f) continue;
            float fade = (1f - age) * (1f - age);
            pose.pushPose();
            pose.translate(burst.position().x - camera.x, burst.position().y - camera.y,
                    burst.position().z - camera.z);
            sprite(groups, pose, SpellVfx.NOVA, event.camera().rotation(),
                    0.12f + age * 0.7f, fade * 0.8f, 0xFFF1C7);
            sprite(groups, pose, SpellVfx.RING_PULSE, event.camera().rotation(),
                    0.15f + age * 1.05f, fade * 0.65f, burst.rgb());
            if (detail > 0.5f) sprite(groups, pose, SpellVfx.WISP,
                    event.camera().rotation(), 0.2f + age * 0.8f, fade * 0.18f, 0x8963B8);
            pose.popPose();
        }
    }

    private void paintTrail(PoseStack pose, Vec3 camera, Trail trail, double now, float partialTick, NativeTrailGeometry nativeTrails) {
        List<VisualTrail.Sample> history = trail.path.samples();
        if (history.size() < 2) return;
        List<Vec3> points = new ArrayList<>(history.size());
        List<Float> fades = new ArrayList<>(history.size());
        int lifetime = trailLifetime();
        var material = com.example.akaishi.forbidden.magic.visual.SpellInkMaterial.get(
                !trail.brewing && trail.entity instanceof SpellProjectile projectile ? projectile.visual().inkId() : null);
        float width = trail.width * (trail.brewing ? 1f : material.trailWidth());
        Vec3 first = history.get(0).position();
        double range = ForbiddenVisualConfig.EFFECT_DISTANCE.get();
        boolean visible = false;
        for (VisualTrail.Sample sample : history) {
            double age = now - sample.tick();
            float fade = (float) Math.max(0d, 1d - age / lifetime);
            points.add(sample.position());
            float tail = com.example.akaishi.forbidden.magic.visual.SpellCircleAnimation.smooth(
                    (sample.tick() - history.get(0).tick()) / 2f);
            fades.add(trail.brewing ? fade * fade : (float) Math.pow(fade, material.fadePower()) * tail);
            visible |= sample.position().distanceToSqr(camera) <= range * range;
        }
        if (!visible) return;
        if (!trail.entity.isRemoved() && world.getEntity(trail.entity.getId()) == trail.entity) {
            Vec3 head = trail.entity.getPosition(partialTick);
            int last = points.size() - 1;
            if (head.distanceToSqr(points.get(Math.max(0, last - 1))) < 64d) points.set(last, head);
        }
        List<Vec3> sides = new ArrayList<>(points.size());
        for (int i = 0; i < points.size(); i++) {
            Vec3 tangent = points.get(Math.min(points.size() - 1, i + 1))
                    .subtract(points.get(Math.max(0, i - 1))).normalize();
            Vec3 side = tangent.cross(camera.subtract(points.get(i))).normalize();
            if (side.lengthSqr() < 1.0e-8d) {
                side = tangent.cross(Math.abs(tangent.y) > 0.9d ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
            }
            if (!sides.isEmpty() && side.dot(sides.get(sides.size() - 1)) < 0d) side = side.scale(-1d);
            sides.add(side);
        }
        pose.pushPose();
        pose.translate(first.x - camera.x, first.y - camera.y, first.z - camera.z);
        Matrix4f matrix = pose.last().pose();
        VertexConsumer consumer = nativeTrails == null
                ? buffers.getBuffer(EnergyRenderTypes.flow(SpellVfx.FILAMENT)) : null;
        for (int i = 1; i < points.size(); i++) {
            Vec3 from = points.get(i - 1);
            Vec3 to = points.get(i);
            float length = (float) from.distanceTo(to);
            if (length < 1.0e-4f) continue;
            float u0 = 0f;
            float u1 = 1f;
            if (EnergyRenderTypes.flowEnabled()) {
                u0 = (float) ((history.get(i - 1).tick() % 80L) / 4d);
                u1 = u0 + (history.get(i).tick() - history.get(i - 1).tick()) / 4f;
            }
            if (nativeTrails != null) {
                nativeTrails.strip(matrix, from.subtract(first), to.subtract(first), sides.get(i - 1), sides.get(i),
                        width * 2.4f, fades.get(i - 1), fades.get(i), trail.alpha * 0.2f,
                        trail.auraRgb, u0, u1);
                nativeTrails.strip(matrix, from.subtract(first), to.subtract(first), sides.get(i - 1), sides.get(i),
                        width, fades.get(i - 1), fades.get(i), trail.alpha, trail.coreRgb, u0, u1);
            } else {
                strip(consumer, matrix, from.subtract(first), to.subtract(first), sides.get(i - 1), sides.get(i),
                        width * 2.4f, fades.get(i - 1), fades.get(i), trail.alpha * 0.2f,
                        trail.auraRgb, u0, u1);
                strip(consumer, matrix, from.subtract(first), to.subtract(first), sides.get(i - 1), sides.get(i),
                        width, fades.get(i - 1), fades.get(i), trail.alpha, trail.coreRgb, u0, u1);
            }
        }
        double closest = Double.POSITIVE_INFINITY;
        for (Vec3 point : points) closest = Math.min(closest, point.distanceToSqr(camera));
        float detail = com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget.detailScale(closest);
        detail = Math.min(detail, closest > 1024d ? 0.5f : closest > 256d ? 0.72f : 1f);
        if (!trail.brewing && detail > 0.5f) {
            VertexConsumer core = buffers.getBuffer(java.util.Objects.requireNonNull(EnergyGeometry.energyType()));
            int photon = com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles.photonRgb(trail.coreRgb);
            for (int i = 1; i < points.size(); i++) {
                Vec3 from = points.get(i - 1).subtract(first);
                Vec3 to = java.util.Objects.requireNonNull(points.get(i).subtract(first));
                if (from.distanceToSqr(to) < 1.0e-8d) continue;
                strip(core, matrix, from, to, sides.get(i - 1), sides.get(i), width * 0.18f,
                        fades.get(i - 1), fades.get(i), trail.alpha * 0.65f, photon, 0f, 1f);
                if (detail > 0.72f) {
                    for (int sign = -1; sign <= 1; sign += 2) {
                        double phase0 = (now - history.get(i - 1).tick()) * material.flowSpeed() * 0.45d;
                        double phase1 = (now - history.get(i).tick()) * material.flowSpeed() * 0.45d;
                        double offset0 = sign * width * Math.sqrt(fades.get(i - 1))
                                * (0.62d + material.turbulence() * Math.sin(phase0));
                        double offset1 = sign * width * Math.sqrt(fades.get(i))
                                * (0.62d + material.turbulence() * Math.sin(phase1));
                        strip(core, matrix, from.add(java.util.Objects.requireNonNull(sides.get(i - 1).scale(offset0))),
                                to.add(java.util.Objects.requireNonNull(sides.get(i).scale(offset1))),
                                sides.get(i - 1), sides.get(i), width * 0.08f,
                                fades.get(i - 1), fades.get(i), trail.alpha * 0.32f, trail.auraRgb, 0f, 1f);
                    }
                }
            }
        }
        pose.popPose();
    }

    private static void strip(VertexConsumer consumer, Matrix4f matrix, Vec3 from, Vec3 to,
            Vec3 sideFrom, Vec3 sideTo, float width, float fadeFrom, float fadeTo,
            float alpha, int rgb, float u0, float u1) {
        Vec3 a = sideFrom.scale(width * Math.sqrt(fadeFrom));
        Vec3 b = sideTo.scale(width * Math.sqrt(fadeTo));
        point(consumer, matrix, from.subtract(a), u0, 0f, rgb, alpha * fadeFrom);
        point(consumer, matrix, from.add(a), u0, 1f, rgb, alpha * fadeFrom);
        point(consumer, matrix, to.add(b), u1, 1f, rgb, alpha * fadeTo);
        point(consumer, matrix, to.subtract(b), u1, 0f, rgb, alpha * fadeTo);
    }

    private static void point(VertexConsumer consumer, Matrix4f matrix, Vec3 point,
            float u, float v, int rgb, float alpha) {
        EnergyGeometry.vertex(consumer, matrix, (float) point.x, (float) point.y, (float) point.z, u, v,
                SpellVisualPainter.red(rgb), SpellVisualPainter.green(rgb), SpellVisualPainter.blue(rgb), alpha);
    }

    private static int trailLifetime() {
        int ticks = ForbiddenVisualConfig.TRAIL_TICKS.get();
        return Minecraft.getInstance().options.particles().get() == ParticleStatus.MINIMAL ? Math.min(ticks, 4) : ticks;
    }

    private static int trailLimit() {
        int limit = ForbiddenVisualConfig.MAX_TRAILS.get();
        return Minecraft.getInstance().options.particles().get() == ParticleStatus.MINIMAL ? Math.min(limit, 16) : limit;
    }

    private void syncWorld(ClientLevel level) {
        if (world == level) return;
        trails.clear();
        bursts.clear();
        hexBursts.clear();
        com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget.beginTick(level);
        world = level;
    }

    @SubscribeEvent
    public void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        syncWorld(null);
    }
}
