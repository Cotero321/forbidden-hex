package com.example.akaishi.forbidden.forge.magic.visual;

import com.example.akaishi.forbidden.forge.magic.particle.SpellParticleBursts;
import com.example.akaishi.forbidden.forge.magic.SpellProjectileRenderer;
import com.example.akaishi.forbidden.magic.projectile.SpellProjectile;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import com.example.akaishi.forbidden.magic.table.MagicIds;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.example.akaishi.forbidden.magic.visual.SpellVisualEvent;
import com.example.akaishi.forbidden.magic.visual.SpellVisualEvents;
import com.example.akaishi.forbidden.magic.visual.LinkVisualEvent;
import com.example.akaishi.forbidden.magic.visual.LinkVisualEvents;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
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
    /** 命中冲击（含余韵）存活刻数：与 {@code SpellImpactVfx.LINGER_SECONDS} 对齐 */
    private static final int IMPACT_LIFE_TICKS = Math.round(SpellImpactVfx.LINGER_SECONDS * 20f);

    private record Active(SpellVisualEvent event, long started) { }
    private record Impact(SpellVisualEvent event, long started) { }
    private record LinkPulse(LinkVisualEvent event, long started) { }

    private final List<Active> active = new ArrayList<>();
    private final List<Impact> impacts = new ArrayList<>();
    private final List<SpellProjectile> wandBolts = new ArrayList<>();
    private final List<SpellProjectile> recentBolts = new ArrayList<>();
    private final SpellProjectile[] firstPersonBolts = new SpellProjectile[2];
    private final List<LinkPulse> links = new ArrayList<>();
    private final WandTargetPreview wandPreview = new WandTargetPreview();
    private final ReworkWardVisuals wards = new ReworkWardVisuals();
    private ClientLevel world;
    private final MultiBufferSource.BufferSource visualBuffers = MultiBufferSource.immediate(new BufferBuilder(8192));

    private SpellVisualEventHandler() { }

    public void register() {
        PostComposite.registerWorld(new ResourceLocation("forbidden_hex", CHANNEL_SPELL),
                () -> world == Minecraft.getInstance().level && (!wandBolts.isEmpty() || !active.isEmpty() || !links.isEmpty() || !impacts.isEmpty()
                        || wandPreview.hasTarget() || wards.hasWorldEffects()),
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
        }
        com.example.akaishi.forbidden.forge.client.visual.ClientSpellFeedback.trigger(event);
    }

    private void acceptLink(LinkVisualEvent event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        syncWorld(level);
        if (ClientVisualBudget.admitEffect(CHANNEL_LINK)) {
            addBounded(links, new LinkPulse(event, level.getGameTime()));
            ClientVisualBudget.reportActive(CHANNEL_LINK, links.size());
        }
    }

    private void syncWorld(ClientLevel level) {
        if (world == level) return;
        active.clear();
        impacts.clear();
        clearWandBolts();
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

    @SubscribeEvent
    public void renderFrame(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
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

    private void render(PostCompositeLayer.Frame event) {
        try {
            draw(event);
        } finally {
            visualBuffers.endBatch();
        }
    }

    private void draw(PostCompositeLayer.Frame event) {
        var pose = event.poseStack();
        var buffers = visualBuffers;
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
                renderer.paintAt(bolt, partial, pose, buffers, progress, handoff ? partial : 1f);
                pose.popPose();
            }
        }
        wandBolts.clear();

        // ① 起手：本地目标预览先于命中层，使用原版深度线框
        wandPreview.paint(pose, buffers, camera, event.projection(), event.partialTick());
        wards.paint(pose, buffers, world, camera, event.partialTick());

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
            SpellVisualPainter.paintCarrier(pose, buffers, spell.visual(), from.subtract(to),
                    age / 20f, alpha, rotation, detail);
            pose.popPose();
        }

        for (LinkPulse link : links) {
            float age = world.getGameTime() - link.started() + event.partialTick();
            if (age >= LinkVisualEvent.LIFE_TICKS) continue;
            paintLink(pose, buffers, world, camera, link.event(), event.partialTick(), age);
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
            SpellImpactVfx.paint(pose, buffers, spell.visual(), age / 20f, rotation, detail);
            pose.popPose();
        }
    }

    private static void paintLink(com.mojang.blaze3d.vertex.PoseStack pose, MultiBufferSource buffers,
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
            SpellVisualPainter.flatQuad(buffers, pose, SpellVfx.SPARK, rotation,
                    0.24f, alpha * 0.22f, link.visual().sourceRgb());
            SpellVisualPainter.flatQuad(buffers, pose, SpellVfx.SPARK, rotation,
                    0.12f, alpha, AkaishiMagicParticles.photonRgb(link.visual().inkRgb()));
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
        Vec3 last = a;
        for (int i = 1; i <= steps; i++) {
            double x = previous.nextDouble() * (1f - blend) + following.nextDouble() * blend - 0.5d;
            double y = previous.nextDouble() * (1f - blend) + following.nextDouble() * blend - 0.5d;
            double envelope = Math.sin(Math.PI * i / steps);
            Vec3 next = i == steps ? b : a.add(d.scale((double) i / steps))
                    .add(side.scale(x * spread * envelope))
                    .add(up.scale(y * spread * envelope));
            paintBoltSegment(pose, buffers, camera, last, next, link, alpha);
            last = next;
        }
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

    private static void paintBoltSegment(com.mojang.blaze3d.vertex.PoseStack pose, MultiBufferSource buffers,
            Vec3 camera, Vec3 from, Vec3 to, LinkVisualEvent link, float alpha) {
        pose.pushPose();
        pose.translate(from.x - camera.x, from.y - camera.y, from.z - camera.z);
        Vec3 line = to.subtract(from);
        SpellVisualPainter.ribbon(buffers, pose, line, 0.055f, alpha * 0.18f,
                link.visual().sourceRgb(), EnergyGeometry.WHITE, 0f);
        SpellVisualPainter.ribbon(buffers, pose, line, 0.028f, alpha * 0.30f,
                link.visual().inkRgb(), EnergyGeometry.WHITE, 0f);
        SpellVisualPainter.ribbon(buffers, pose, line, 0.009f, alpha,
                AkaishiMagicParticles.photonRgb(link.visual().inkRgb()), EnergyGeometry.WHITE, 0f);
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
