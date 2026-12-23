package com.example.akaishi.forbidden.forge.magic.visual;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;

import com.example.akaishi.forbidden.forge.magic.particle.SpellParticleBursts;
import com.example.akaishi.forbidden.forge.magic.SpellProjectileRenderer;
import com.example.akaishi.forbidden.magic.projectile.SpellProjectile;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import com.example.akaishi.forbidden.magic.table.MagicIds;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.visual.SpellVisualEvent;
import com.example.akaishi.forbidden.magic.visual.SpellVisualEvents;
import com.example.akaishi.forbidden.magic.visual.LinkVisualEvent;
import com.example.akaishi.forbidden.magic.visual.LinkVisualEvents;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.example.akaishi.forbidden.visual.api.client.effect.VisualEffectPlayer;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualBudgets;

/**
 * 法术表现的三条主线程有界队列（仅客户端）：
 * <ol>
 *   <li>{@link WandTipEffects} —— <b>起手</b>：施法期间在实绘杖尖的蓄力表现（由状态机状态驱动，不占队列）；</li>
 *   <li>{@code active} —— <b>载体主体</b>：一条束 / 一枚核心 / 一个印记，存活 = 事件的 {@code lifeTicks}；</li>
 *   <li>{@code impacts} —— <b>命中冲击 + 余韵</b>：<b>比事件活得久</b>（1.2s vs 0.4s），
 *       这样才有"余韵"；若与事件同寿，一击打完世界立刻恢复原状，玩家会觉得没打着。</li>
 * </ol>
 * 三条队列都在"换世界 / 退出"时清空，各自有上限，避免刷屏与泄漏。
 */
public final class SpellVisualEventHandler {
    public static final SpellVisualEventHandler INSTANCE = new SpellVisualEventHandler();

    /** 单条队列上限（防刷屏 / 防泄漏） */
    private static final int MAX_ENTRIES = 128;
    private static final String CHANNEL_SPELL = "spell_visual";
    private static final String CHANNEL_LINK = "spell_link";
    static final ResourceLocation FX_SOURCE_IMPACT = ResourceLocation.tryBuild("forbidden_hex", "spell_source_impact");
    private static final ResourceLocation FX_CHAIN_ARC = ResourceLocation.tryBuild("forbidden_hex", "spell_chain_arc_burst");
    private static final java.util.Map<String, Float> LINK_FLOW_OVERRIDES = java.util.Map.of(
            "FlowSpeed", 2.6f,
            "PulseStrength", 0.35f,
            "PulseSpeed", 3.4f,
            "EdgeSoftness", 0.16f,
            "GlowStrength", 1.38f,
            "forbidden_hex_FlowHighlight", 1.35f,
            "forbidden_hex_FlowHighlightScale", 6.5f,
            "forbidden_hex_FlowHighlightWidth", 0.10f
    );
    /** 命中冲击（含余韵）存活刻数：与 {@code SpellImpactVfx.LINGER_SECONDS} 对齐 */
    private static final int IMPACT_LIFE_TICKS = Math.round(SpellImpactVfx.LINGER_SECONDS * 20f);

    private record Active(SpellVisualEvent event, long started) { }
    private record Impact(SpellVisualEvent event, long started) { }
    private record LinkPulse(LinkVisualEvent event, long started) { }
    private record ProjectileDraw(SpellProjectile bolt, float partialTick) { }

    private final List<Active> active = new ArrayList<>();
    private final List<Impact> impacts = new ArrayList<>();
    private final List<SpellProjectile> wandBolts = new ArrayList<>();
    private final List<ProjectileDraw> projectileDraws = new ArrayList<>();
    private final List<SpellProjectile> recentBolts = new ArrayList<>();
    private final SpellProjectile[] firstPersonBolts = new SpellProjectile[2];
    private final List<LinkPulse> links = new ArrayList<>();
    private final WandTargetPreview wandPreview = new WandTargetPreview();
    private final ReworkWardVisuals wards = new ReworkWardVisuals();
    private long lastDeclarativeTick = Long.MIN_VALUE;
    private int declarativeSpawnedThisTick;
    private ClientLevel world;

    private SpellVisualEventHandler() { }

    public void register() {
        SpellCircleRuneGraph.register();
        SpellCircleWorldGraph.register();
        wards.register();
        com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline.registerWorldGraphPass(new ResourceLocation("forbidden_hex", CHANNEL_SPELL),
                () -> world == Minecraft.getInstance().level && (!wandBolts.isEmpty() || !projectileDraws.isEmpty()
                        || !active.isEmpty() || !links.isEmpty() || !impacts.isEmpty()
                        || wandPreview.hasTarget()),
                this::render);
        com.example.akaishi.forbidden.magic.visual.WardVisualEvents.registerClient(value -> {
            ClientLevel level=Minecraft.getInstance().level;
            if(level==null) return;
            syncWorld(level);
            wards.accept(value);
        });
        AkaishiMagicParticles.setLocalParticleGate(ForbiddenVisualBudgets.SPELL::reserveLocal);
        com.example.akaishi.forbidden.magic.visual.WandReleaseVisual.registerClient(WandTipEffects::accept);
        LinkVisualEvents.registerClient(this::acceptLink);
        SpellVisualEvents.registerClient(this::accept);
    }

    public void accept(SpellVisualEvent event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        syncWorld(level);
        long now = level.getGameTime();
        // Global admission only gates the drawn effect; feedback below always runs.
        if (ClientVisualBudget.admitEffect(CHANNEL_SPELL)) {
            addBounded(active, new Active(event, now));
            addBounded(impacts, new Impact(event, now));
            ClientVisualBudget.reportActive(CHANNEL_SPELL, active.size());
            SpellParticleBursts.onEvent(level, event);
            if (reserveDeclarativeSlot(now)) {
                var visual = event.visual();
                Vec3 origin = anchor(level, event, 1f);
                Vec3 axis = event.to().subtract(event.from());
                int ink = visual.inkRgb();
                int accent = VisualMath.mixRgb(visual.sourceRgb(), 0xFFF5D8, 0.42f);
                float scale = Math.max(0.55f, Math.min(2.2f, visual.baseSize() * 1.15f));
                VisualEffectPlayer.play(FX_SOURCE_IMPACT, origin,
                        VisualEffectPlayer.Params.oriented(ink, accent, scale, 0.96f, axis, 14));
            }
        }
        com.example.akaishi.forbidden.forge.client.visual.ClientSpellFeedback.trigger(event);
    }

    private void acceptLink(LinkVisualEvent event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        syncWorld(level);
        long now = level.getGameTime();
        if (ClientVisualBudget.admitEffect(CHANNEL_LINK)) {
            addBounded(links, new LinkPulse(event, now));
            ClientVisualBudget.reportActive(CHANNEL_LINK, links.size());
            if (reserveDeclarativeSlot(now)) {
                Vec3 target = linkAnchor(level, event.toId(), event.to(), 1f);
                Vec3 from = event.fromId() < 0 ? target : linkAnchor(level, event.fromId(), event.from(), 1f);
                int ink = event.visual().inkRgb();
                int accent = VisualMath.mixRgb(event.visual().sourceRgb(), 0xFFF9E6, 0.55f);
                VisualEffectPlayer.play(FX_CHAIN_ARC, target,
                        VisualEffectPlayer.Params.oriented(ink, accent, 0.78f, 0.94f, target.subtract(from), 10));
            }
        }
    }

    private boolean reserveDeclarativeSlot(long now) {
        if (now != lastDeclarativeTick) {
            lastDeclarativeTick = now;
            declarativeSpawnedThisTick = 0;
        }
        if (declarativeSpawnedThisTick >= 4) return false;
        declarativeSpawnedThisTick++;
        return true;
    }

    private void syncWorld(ClientLevel level) {
        if (world == level) return;
        active.clear();
        impacts.clear();
        clearWandBolts();
        projectileDraws.clear();
        recentBolts.clear();
        links.clear();
        WandTipEffects.clear();
        wandPreview.clear();
        wards.clear();
        com.example.akaishi.forbidden.forge.client.visual.ClientSpellFeedback.clear();
        ClientVisualBudget.reportActive(CHANNEL_SPELL, 0);
        ClientVisualBudget.reportActive(CHANNEL_LINK, 0);
        ClientVisualBudget.beginTick(level);
        world = level;
    }

    @SubscribeEvent
    public void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        syncWorld(null);
    }

    private static <T> void addBounded(List<T> list, T value) {
        if (list.size() >= MAX_ENTRIES) {
            list.remove(0);
        }
        list.add(value);
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ClientLevel level = Minecraft.getInstance().level;
        syncWorld(level);
        if (level == null || Minecraft.getInstance().isPaused()) return;
        ClientVisualBudget.beginTick(level);
        wandPreview.tick();
        wards.tick(level);
        long now = level.getGameTime();
        active.removeIf(value -> now - value.started() >= value.event().lifeTicks());
        // 持续型载体（束 / 场 / 印记）在寿命内稀疏续发（形取载体 = "怎么在维持"）
        for (Active value : active) {
            SpellParticleBursts.onTick(level, value.event(), (int) (now - value.started()));
        }
        impacts.removeIf(value -> now - value.started() >= IMPACT_LIFE_TICKS);
        links.removeIf(link -> now - link.started() >= LinkVisualEvent.LIFE_TICKS);
        ClientVisualBudget.reportActive(CHANNEL_SPELL, active.size());
        ClientVisualBudget.reportActive(CHANNEL_LINK, links.size());
    }

    @SubscribeEvent
    public void trackLaunch(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ClientLevel level) || level != Minecraft.getInstance().level
                || !(event.getEntity() instanceof SpellProjectile bolt)) return;
        syncWorld(level);
        if (recentBolts.size() >= MAX_ENTRIES) recentBolts.remove(0);
        recentBolts.add(bolt); // Owner and visual hand are read once the spawn metadata arrives.
    }

    public void queueProjectile(SpellProjectile bolt, float partialTick) {
        if (world != Minecraft.getInstance().level || bolt.isRemoved() || bolt.visual().effectId().isEmpty()) return;
        for (ProjectileDraw draw : projectileDraws) if (draw.bolt() == bolt) return;
        addBounded(projectileDraws, new ProjectileDraw(bolt, partialTick));
    }

    @SubscribeEvent
    public void renderFrame(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        projectileDraws.clear();
        clearWandBolts();
        WandTipEffects.beginFrame();
        recentBolts.removeIf(bolt -> bolt.isRemoved() || bolt.tickCount >= SpellProjectileRenderer.WAND_LAUNCH_TICKS);
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.getCameraEntity() != mc.player || !mc.options.getCameraType().isFirstPerson()) return;
        // Some shader packs draw the solid hand before the world particle stage.
        for (SpellProjectile bolt : recentBolts) {
            if (bolt.getOwner() != mc.player || bolt.visual().effectId().isEmpty()) continue;
            var hand = bolt.wandVisualHand();
            if (hand != null && WandTipEffects.canDrawFirstPerson(mc, hand)) firstPersonBolts[hand.ordinal()] = bolt;
        }
    }

    private void clearWandBolts() {
        wandBolts.clear();
        Arrays.fill(firstPersonBolts, null);
    }

    SpellProjectile firstPersonBolt(InteractionHand hand) {
        return firstPersonBolts[hand.ordinal()];
    }

    /** Defer the first two ticks of flight until this frame's held-item model has drawn. */
    public boolean deferWandBolt(SpellProjectile bolt) {
        if (world != bolt.level() || wandBolts.size() >= MAX_ENTRIES) return false;
        wandBolts.add(bolt);
        return true;
    }

    @SubscribeEvent
    public void renderGui(net.minecraftforge.client.event.RenderGuiEvent.Post event) {
        wards.paintGui(event.getGuiGraphics(),event.getPartialTick());
    }

    private void render(VisualPipelineFrame event,
            com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        draw(event, pass);
    }

    private void draw(VisualPipelineFrame event,
            com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        var pose = event.poseStack();
        Vec3 camera = event.camera().getPosition();
        var rotation = event.camera().rotation();

        // Paint the same entity once, using only a bounded visual offset from the actual wand opening.
        float partial = event.partialTick();
        for (SpellProjectile bolt : wandBolts) {
            if (bolt.isRemoved()) continue;
            var hand = bolt.wandVisualHand();
            Vec3 path = bolt.getPosition(partial);
            Vec3 shown = path;
            float progress = Math.min(1f, (bolt.tickCount + partial) / SpellProjectileRenderer.WAND_LAUNCH_TICKS);
            var mc = Minecraft.getInstance();
            if (hand != null && bolt.getOwner() instanceof Player player) {
                boolean firstPerson = player == mc.getCameraEntity() && player == mc.player
                        && mc.options.getCameraType().isFirstPerson();
                if (firstPerson && firstPersonBolt(hand) == bolt && bolt.tickCount == 0) continue;
                Vec3 tip = firstPerson ? null : WandTipEffects.worldTip(world, player.getUUID(), hand, pose,
                        event.projection(), camera, partial);
                if (tip != null && tip.distanceToSqr(path) <= 9d) {
                    float blend = bolt.tickCount == 0 ? 0f : progress * progress * (3f - 2f * progress);
                    shown = tip.lerp(path, blend);
                }
            }
            if (Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(bolt) instanceof SpellProjectileRenderer renderer) {
                pose.pushPose();
                pose.translate(shown.x - camera.x, shown.y - camera.y, shown.z - camera.z);
                boolean handoff = hand != null && firstPersonBolts[hand.ordinal()] == bolt;
                renderer.paintAt(bolt, partial, pose, pass, progress, handoff ? partial : 1f);
                pose.popPose();
            }
        }
        wandBolts.clear();

        // EntityRenderer supplies visibility culling; actual spell geometry belongs to this world graph.
        for (ProjectileDraw draw : projectileDraws) {
            SpellProjectile bolt = draw.bolt();
            if (bolt.isRemoved() || bolt.level() != world) continue;
            float drawPartial = draw.partialTick();
            Vec3 position = bolt.getPosition(drawPartial);
            pose.pushPose();
            pose.translate(position.x - camera.x, position.y - camera.y, position.z - camera.z);
            if (Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(bolt)
                    instanceof SpellProjectileRenderer renderer) {
                renderer.paintAt(bolt, drawPartial, pose, pass, 1f, 1f);
            }
            pose.popPose();
        }
        projectileDraws.clear();

        // ① 起手：本地目标预览先于命中层，使用原版深度线框
        wandPreview.paint(pose, pass, camera, event.projection(), event.partialTick());

        // ② 载体主体
        for (Active value : active) {
            SpellVisualEvent spell = value.event();
            Vec3 to = anchor(world, spell, event.partialTick());
            var carrier = spell.visual().carrier();
            boolean beam = carrier == com.example.akaishi.forbidden.magic.visual.SpellCarrierForm.BEAM
                    || carrier == com.example.akaishi.forbidden.magic.visual.SpellCarrierForm.SALVO;
            Vec3 from = spell.from();
            if (beam && spell.wandOwner() != null) {
                Vec3 tip = WandTipEffects.worldTip(world, spell.wandOwner(), spell.wandHand(), pose,
                        event.projection(), camera, event.partialTick());
                from = tip != null ? tip : to;
            }
            Vec3 nearest = beam ? nearestPoint(camera, from, to) : to;
            float detail = ClientVisualBudget.detailScale(world, nearest);
            if (detail <= 0f) continue;
            float age = world.getGameTime() - value.started() + event.partialTick();
            float alpha = spell.alphaAt(age);
            pose.pushPose();
            pose.translate(to.x - camera.x, to.y - camera.y, to.z - camera.z);
            SpellVisualPainter.paintCarrier(pose, pass, spell.visual(), from.subtract(to),
                    age / 20f, alpha, rotation, detail);
            pose.popPose();
        }

        for (LinkPulse link : links) {
            float age = world.getGameTime() - link.started() + event.partialTick();
            if (age >= LinkVisualEvent.LIFE_TICKS) continue;
            paintLink(pose, pass, world, camera, link.event(), event.partialTick(), age);
        }

        // ③ 命中冲击 + 余韵（自有寿命，比事件活得久）
        for (Impact value : impacts) {
            SpellVisualEvent spell = value.event();
            Vec3 to = anchor(world, spell, event.partialTick());
            float detail = ClientVisualBudget.detailScale(world, to);
            if (detail <= 0f) continue;
            float age = world.getGameTime() - value.started() + event.partialTick();
            pose.pushPose();
            pose.translate(to.x - camera.x, to.y - camera.y, to.z - camera.z);
            SpellImpactVfx.paint(pose, pass, spell.visual(), age / 20f, rotation, detail);
            pose.popPose();
        }
    }

    private static void paintLink(com.mojang.blaze3d.vertex.PoseStack pose,
            com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph.PassContext<VisualPipelineFrame> pass,
            ClientLevel level, Vec3 camera, LinkVisualEvent link, float partialTick, float age) {
        Vec3 b = linkAnchor(level, link.toId(), link.to(), partialTick);
        Vec3 a = link.fromId() < 0 ? b : linkAnchor(level, link.fromId(), link.from(), partialTick);
        Vec3 d = b.subtract(a);
        Vec3 closest = nearestPoint(camera, a, b);
        float detail = ClientVisualBudget.detailScale(level, closest);
        if (detail <= 0f) return;
        float alpha = Math.max(0f, 1f - age / LinkVisualEvent.LIFE_TICKS);
        if (link.fromId() < 0 || d.lengthSqr() < 1.0e-6d) {
            pose.pushPose();
            pose.translate(b.x - camera.x, b.y - camera.y, b.z - camera.z);
            var rotation = Minecraft.getInstance().gameRenderer.getMainCamera().rotation();
            com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass.tryEffect(pass,
                    com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials.GLOW_ALPHA, SpellVfx.SPARK,
                    java.util.Map.of(), false, out -> {
                        emitLinkQuad(out, pose, rotation, 0.24f, alpha * 0.22f, link.visual().sourceRgb());
                        emitLinkQuad(out, pose, rotation, 0.12f, alpha,
                                AkaishiMagicParticles.photonRgb(link.visual().inkRgb()));
                    });
            pose.popPose();
            return;
        }
        Vec3 axis = d.normalize();
        Vec3 side = axis.cross(Math.abs(axis.y) > 0.9d ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 up = axis.cross(side).normalize();
        int steps = Math.max(4, Math.round(Math.min(16, (int) Math.ceil(d.length() * 2d)) * detail));
        double spread = Math.min(0.45d, d.length() * 0.09d);
        float cycle = age * 0.35f;
        long frame = (long) Math.floor(cycle);
        long seed = 31L * link.fromId() + link.toId() * 17L;
        var previous = new java.util.Random(seed + frame);
        var following = new java.util.Random(seed + frame + 1L);
        float blend = com.example.akaishi.forbidden.magic.visual.SpellCircleAnimation.smooth(cycle - frame);
        List<Vec3[]> segments = new ArrayList<>(steps);
        Vec3 last = a;
        for (int i = 1; i <= steps; i++) {
            double x = previous.nextDouble() * (1f - blend) + following.nextDouble() * blend - 0.5d;
            double y = previous.nextDouble() * (1f - blend) + following.nextDouble() * blend - 0.5d;
            double envelope = Math.sin(Math.PI * i / steps);
            Vec3 next = i == steps ? b : a.add(d.scale((double) i / steps))
                    .add(side.scale(x * spread * envelope))
                    .add(up.scale(y * spread * envelope));
            segments.add(new Vec3[]{last, next});
            last = next;
        }
        com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass.tryEffect(pass,
                com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials.FLOW_ACCENT, EnergyGeometry.WHITE,
                LINK_FLOW_OVERRIDES, false, out -> {
                    for (Vec3[] segment : segments) {
                        Vec3 line = segment[1].subtract(segment[0]);
                        pose.pushPose();
                        pose.translate(segment[0].x - camera.x, segment[0].y - camera.y, segment[0].z - camera.z);
                        emitLinkRibbon(out, pose, line, 0.055f, alpha * 0.18f, link.visual().sourceRgb());
                        emitLinkRibbon(out, pose, line, 0.028f, alpha * 0.30f, link.visual().inkRgb());
                        emitLinkRibbon(out, pose, line, 0.009f, alpha,
                                AkaishiMagicParticles.photonRgb(link.visual().inkRgb()));
                        pose.popPose();
                    }
                });
    }

    private static Vec3 nearestPoint(Vec3 camera, Vec3 from, Vec3 to) {
        Vec3 direction = to.subtract(from);
        double lengthSquared = direction.lengthSqr();
        if (lengthSquared < 1.0e-6d) return to;
        double t = Math.max(0d, Math.min(1d, camera.subtract(from).dot(direction) / lengthSquared));
        return from.add(direction.scale(t));
    }

    private static Vec3 linkAnchor(ClientLevel level, int id, Vec3 fallback, float partialTick) {
        var entity = level.getEntity(id);
        // 致死命中仍要闪；实体已移除时保留服务端发送的真实位置。
        return entity == null ? fallback : entity.getPosition(partialTick).add(0, entity.getBbHeight() * 0.5d, 0);
    }

    private static void emitLinkRibbon(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out,
            com.mojang.blaze3d.vertex.PoseStack pose, Vec3 line, float width, float alpha, int rgb) {
        double length = line.length();
        if (length < 1.0e-4d || width <= 0f || alpha <= 0.01f) return;
        Vec3 axis = line.scale(1d / length);
        Vec3 reference = Math.abs(axis.y) > 0.9d ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 first = axis.cross(reference).normalize();
        Vec3 second = axis.cross(first).normalize();
        pose.pushPose();
        pose.translate(line.x * 0.5d, line.y * 0.5d, line.z * 0.5d);
        var matrix = pose.last().pose();
        float halfLength = (float) (length * 0.5d);
        EnergyGeometry.texturedRibbon(out, matrix, (float) axis.x, (float) axis.y, (float) axis.z,
                (float) first.x, (float) first.y, (float) first.z, halfLength, width, alpha,
                ((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f);
        EnergyGeometry.texturedRibbon(out, matrix, (float) axis.x, (float) axis.y, (float) axis.z,
                (float) second.x, (float) second.y, (float) second.z, halfLength, width, alpha,
                ((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f);
        pose.popPose();
    }

    private static void emitLinkQuad(com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.Sink out,
            com.mojang.blaze3d.vertex.PoseStack pose, org.joml.Quaternionf rotation,
            float halfSize, float alpha, int rgb) {
        pose.pushPose();
        pose.mulPose(rotation);
        EnergyGeometry.texturedQuad(out, pose.last().pose(), halfSize, alpha,
                ((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f);
        pose.popPose();
    }

    /**
     * 表现锚点：附着类（X4）挂在目标身上，其余落在真实命中点 ——
     * 与粒子层的锚点保持<b>同一口径</b>，避免"图形贴在目标身上、粒子却掉在地上"。
     */
    private static Vec3 anchor(ClientLevel level, SpellVisualEvent event, float partialTick) {
        if (MagicIds.Delivery.ATTACH.equals(event.visual().deliveryId()) && event.targetId() > 0) {
            var target = level.getEntity(event.targetId());
            if (target != null) {
                return target.getPosition(partialTick).add(0, target.getBbHeight() * 0.5, 0);
            }
        }
        return event.to();
    }
}
