package com.example.akaishi.forbidden.forge.magic.visual;

import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.render.SurfaceLayers;
import com.example.akaishi.forbidden.forge.client.visual.ClientWandVisuals;
import com.example.akaishi.forbidden.item.MagicCoreItem;
import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellCoreItem;
import com.example.akaishi.forbidden.visual.api.compat.ShaderCompatibility;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.arc.AncientFlashVisual;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFxDirector;
import com.example.akaishi.forbidden.magic.rework.ReworkWandExit;
import com.example.akaishi.forbidden.magic.visual.WandReleaseVisual;
import com.example.akaishi.forbidden.wand.WandItem;
import com.example.akaishi.forbidden.mixin.WandHandCameraAccess;
import com.example.akaishi.forbidden.mixin.WandHandPoseAccess;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.VolumeGeometry;

/** Anchors drawn directly in the baked item's space, after the real hand pose and item transform. */
public final class WandTipEffects {
    private static final int RELEASE_TICKS = 7;
    private static final float CRYSTAL_Y = ReworkWandExit.CRYSTAL_Y;
    private static final int MAX_PULSES = 64;
    private record Key(UUID caster, InteractionHand hand) { }
    private record Pulse(long receipt, long serverTick, int ink, int source, ItemStack core, String assembly) { }
    private static final Map<Key, Pulse> PULSES = new LinkedHashMap<>();
    private record Tip(long frame, Vector3f crystal) { }
    private static long frame;
    private static final Map<Key, Tip> TIPS = new LinkedHashMap<>();
    private static ClientLevel world;
    private static ClientLevel tipWorld;
    private record HandProjection(ClientLevel level, Key key, String assembly, long frame,
                                  Vector3f crystal, ItemStack core) { }
    private static final HandProjection[] HAND_PROJECTIONS = new HandProjection[2];
    private static boolean samplingHand;
    private static Vector3f sampledPoint;
    private static final VertexConsumer NO_VERTICES = new VertexConsumer() {
        @Override public VertexConsumer vertex(double x, double y, double z) { return this; }
        @Override public VertexConsumer color(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer uv(float u, float v) { return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
        @Override public VertexConsumer uv2(int u, int v) { return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { return this; }
        @Override public void endVertex() { }
        @Override public void defaultColor(int r, int g, int b, int a) { }
        @Override public void unsetDefaultColor() { }
    };

    private WandTipEffects() { }

    static void beginFrame() { frame++; }

    static void clear() {
        PULSES.clear();
        TIPS.clear();
        java.util.Arrays.fill(HAND_PROJECTIONS, null);
        world = tipWorld = null;
    }

    static void accept(WandReleaseVisual.Event event) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(event.dimension())
                || !(level.getEntity(event.caster()) instanceof Player player)) return;
        long now = level.getGameTime();
        if (event.tick() < now - RELEASE_TICKS || event.tick() > now + 40) return;
        ItemStack stack = player.getItemInHand(event.hand());
        if (!assembled(stack)) return;
        if (world != level) {
            clear();
            world = level;
        }
        var key = new Key(player.getUUID(), event.hand());
        var old = PULSES.get(key);
        if (old != null && event.tick() <= old.serverTick()) return;
        PULSES.values().removeIf(pulse -> now - pulse.receipt() >= RELEASE_TICKS);
        if (PULSES.size() >= MAX_PULSES && old == null) PULSES.remove(PULSES.keySet().iterator().next());
        PULSES.put(key, new Pulse(now, event.tick(), event.ink(), event.source(), WandItem.spell(stack), assembly(stack)));
    }

    private static Vec3 shaderTip(ClientLevel level, UUID owner, InteractionHand hand,
            PoseStack view, Matrix4f projection, float distance) {
        Minecraft mc = Minecraft.getInstance();
        var sample = HAND_PROJECTIONS[hand.ordinal()];
        if (mc.player == null || mc.options.hideGui || sample == null || sample.level() != level
                || sample.frame() != frame || !sample.key().caster().equals(owner)) return null;
        ItemStack held = mc.player.getItemInHand(hand);
        if (!assembled(held) || !sample.assembly().equals(assembly(held))) return null;
        if (!ItemStack.matches(sample.core(), WandItem.spell(held))) return null;
        Vector3f point = sample.crystal();
        if (point == null || !point.isFinite() || Math.abs(point.x) >= 1.7f || Math.abs(point.y) >= 1.7f) return null;
        Vector3f tip = projectedTip(point, view.last().pose(), projection, distance);
        return tip == null ? null : new Vec3(tip);
    }

    /** Keep the hand pixel fixed even when view bob translates the camera.
     * Two points on its world ray suffice. Intersect that ray with the requested depth sphere. */
    private static Vector3f projectedTip(Vector3f point, Matrix4f view, Matrix4f projection, float distance) {
        var inverse = new Matrix4f(projection).mul(view).invert();
        var near = inverse.transformProject(new Vector3f(point.x, point.y, 0));
        var ray = inverse.transformProject(new Vector3f(point.x, point.y, .75f)).sub(near);
        if (!near.isFinite() || !ray.isFinite() || ray.lengthSquared() < 1e-10f) return null;
        ray.normalize();
        float along = near.dot(ray);
        float discriminant = distance * distance - near.lengthSquared() + along * along;
        if (!(discriminant >= 0)) return null;
        float t = (float) Math.sqrt(discriminant) - along;
        return t >= 0 && Float.isFinite(t) ? near.fma(t, ray) : null;
    }

    /** Project the actual crystal surface into this frame's world view before translating the pose. */
    public static Vec3 worldTip(ClientLevel level, UUID owner, InteractionHand hand,
            PoseStack view, Matrix4f projection, Vec3 camera, float partial) {
        var mc = Minecraft.getInstance();
        Vector3f point;
        if (mc.player != null && mc.getCameraEntity() == mc.player && mc.player.getUUID().equals(owner)
                && mc.options.getCameraType().isFirstPerson()) {
            // Shader packs can move the actual hand independently of the vanilla arm replay.
            if (ClientShaderCompatibility.state() == ShaderCompatibility.State.ACTIVE) {
                if (!canDrawFirstPerson(mc, hand)) return null;
                var core = WandItem.spell(mc.player.getItemInHand(hand));
                var ancient = AncientSpellCoreItem.spell(core);
                if (ancient != null || wordCore(core)) {
                    float depth = ancient == AncientSpell.WITHER_BOMB ? 1.38f : 1.08f;
                    Vec3 tip = shaderTip(level, owner, hand, view, projection, depth);
                    return tip == null ? null : camera.add(tip);
                }
            }
            point = sampleFirstPerson(mc, hand, partial);
            if (point == null) return null;
            new Matrix4f(projection).invert().transformProject(point);
        } else {
            if (tipWorld != level) return null;
            var tip = TIPS.get(new Key(owner, hand));
            if (tip == null || tip.frame() != frame) return null;
            point = new Vector3f(tip.crystal());
        }
        new Matrix4f(view.last().pose()).invert().transformPosition(point);
        return point.isFinite() && point.lengthSquared() < 96f * 96f
                ? camera.add(point.x, point.y, point.z) : null;
    }

    /** Existing spell renderers use this name for the same surface point. */
    public static Vec3 worldCrystalTip(ClientLevel level, UUID owner, InteractionHand hand,
            PoseStack view, Matrix4f projection, Vec3 camera, float partial) {
        return worldTip(level, owner, hand, view, projection, camera, partial);
    }

    /** The legacy wither bolt renderer scales this offset by 1.38 before adding the camera. */
    public static Vec3 shaderCrystalRay(ClientLevel level, UUID owner, InteractionHand hand,
            PoseStack view, Matrix4f projection) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || !canDrawFirstPerson(mc, hand)
                || AncientSpellCoreItem.spell(WandItem.spell(mc.player.getItemInHand(hand))) != AncientSpell.WITHER_BOMB)
            return null;
        Vec3 offset = shaderTip(level, owner, hand, view, projection, 1.38f);
        return offset == null ? null : offset.scale(1.0 / 1.38);
    }

    static boolean canDrawFirstPerson(Minecraft mc, InteractionHand hand) {
        var player = mc.player;
        if (player == null || mc.options.hideGui || player.isSleeping() || player.isSpectator()
                || !((WandHandCameraAccess) mc.gameRenderer).forbiddenHex$shouldRenderHand()) return false;
        var hands = (WandHandPoseAccess) mc.gameRenderer.itemInHandRenderer;
        var equipped = hand == InteractionHand.MAIN_HAND ? hands.forbiddenHex$mainHandItem() : hands.forbiddenHex$offHandItem();
        var held = player.getItemInHand(hand);
        return sameModel(equipped, held);
    }

    /** Sample just the familiar item transform before the world beam draws; no hand meshes, buffers or GL changes. */
    private static Vector3f sampleFirstPerson(Minecraft mc, InteractionHand hand, float partial) {
        var player = mc.player;
        var renderer = mc.gameRenderer;
        var cameraAccess = (WandHandCameraAccess) renderer;
        if (mc.getCameraEntity() != player || mc.options.hideGui || player.isSleeping() || player.isSpectator()
                || !cameraAccess.forbiddenHex$shouldRenderHand()) return null;
        if (player.isUsingItem() && player.getUsedItemHand() != hand && !assembled(player.getUseItem())) return null;
        var hands = (WandHandPoseAccess) renderer.itemInHandRenderer;
        boolean main = hand == InteractionHand.MAIN_HAND;
        ItemStack stack = main ? hands.forbiddenHex$mainHandItem() : hands.forbiddenHex$offHandItem();
        // Magic pool, heat and other live NBT can change while this assembly is still drawn.
        ItemStack held = player.getItemInHand(hand);
        if (!sameModel(stack, held)) return null;
        float equip = 1f - (main
                ? Mth.lerp(partial, hands.forbiddenHex$previousMainHeight(), hands.forbiddenHex$mainHeight())
                : Mth.lerp(partial, hands.forbiddenHex$previousOffHeight(), hands.forbiddenHex$offHeight()));
        float swing = (player.swingingArm == null ? InteractionHand.MAIN_HAND : player.swingingArm) == hand
                ? player.getAttackAnim(partial) : 0f;
        var pose = new PoseStack();
        cameraAccess.forbiddenHex$bobHurt(pose, partial);
        if (mc.options.bobView().get()) cameraAccess.forbiddenHex$bobView(pose, partial);
        pose.mulPose(Axis.XP.rotationDegrees(.1f * (player.getViewXRot(partial) - Mth.lerp(partial, player.xBobO, player.xBob))));
        pose.mulPose(Axis.YP.rotationDegrees(.1f * (player.getViewYRot(partial) - Mth.lerp(partial, player.yBobO, player.yBob))));
        samplingHand = true;
        try {
            hands.forbiddenHex$sampleArm(player, partial, Mth.lerp(partial, player.xRotO, player.getXRot()),
                    hand, swing, stack, equip, pose, WandTipEffects::ignoreBuffer, 0);
            if (sampledPoint == null) return null;
            double fov = cameraAccess.forbiddenHex$handFov(renderer.getMainCamera(), partial, false);
            return renderer.getProjectionMatrix(fov).transformProject(sampledPoint);
        } finally {
            sampledPoint = null;
            samplingHand = false;
        }
    }

    private static VertexConsumer ignoreBuffer(RenderType type) { return NO_VERTICES; }

    public static boolean capturePose(PoseStack pose) {
        if (!samplingHand) return false;
        sampledPoint = pose.last().pose().transformPosition(.5f, CRYSTAL_Y, .5f, new Vector3f());
        return true;
    }

    private static boolean assembled(ItemStack stack) {
        return stack.getItem() instanceof WandItem && WandItem.parts(stack).size() == 3;
    }

    private static boolean sameModel(ItemStack equipped, ItemStack held) {
        if (!assembled(equipped) || !assembled(held)) return false;
        if (equipped == held) return true;
        return assembly(equipped).equals(assembly(held))
                && java.util.Objects.equals(equipped.getTagElement(WandItem.TAG_SPELL), held.getTagElement(WandItem.TAG_SPELL));
    }

    private static boolean wordCore(ItemStack core) {
        return core.getItem() instanceof MagicCoreItem && MagicCoreItem.semanticVersion(core) == MagicCoreItem.REWORK_VERSION;
    }

    private static String assembly(ItemStack stack) {
        return WandItem.tipId(stack) + '/' + WandItem.handleId(stack) + '/' + WandItem.coreId(stack);
    }

    /** Both the held model and the floating focus call this after applying their own transforms. */
    public static void captureWorldTip(Player player, InteractionHand hand, ItemStack stack, PoseStack pose) {
        var level = Minecraft.getInstance().level;
        if (level == null || player.level() != level || !player.isAlive() || !sameModel(stack, player.getItemInHand(hand))
                || PostComposite.deferred() && ClientShaderCompatibility.shadowPass()) return;
        if (tipWorld != level) {
            TIPS.clear();
            tipWorld = level;
        }
        var key = new Key(player.getUUID(), hand);
        if (TIPS.size() >= MAX_PULSES && !TIPS.containsKey(key)) TIPS.remove(TIPS.keySet().iterator().next());
        var crystal = pose.last().pose().transformPosition(.5f, CRYSTAL_Y, .5f, new Vector3f());
        if (crystal.isFinite()) TIPS.put(key, new Tip(frame, crystal));
    }

    public static void paint(Player player, InteractionHand hand, ItemStack stack, PoseStack pose,
            MultiBufferSource buffers, boolean firstPerson) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || player.level() != mc.level || !player.isAlive()) return;
        if (!assembled(stack)) return;
        if (PostComposite.deferred() && ClientShaderCompatibility.shadowPass()) return;
        float partial = mc.getFrameTime();
        AncientFxDirector.paintSavingSigil(player, hand, pose, buffers, CRYSTAL_Y, partial, firstPerson);
        if (firstPerson && player == mc.player && ClientShaderCompatibility.state() == ShaderCompatibility.State.ACTIVE) {
            var core = WandItem.spell(stack);
            AncientSpell ancient = AncientSpellCoreItem.spell(core);
            HAND_PROJECTIONS[hand.ordinal()] = null;
            if (ancient != null || wordCore(core)) {
                var transform = pose.last().pose();
                var projection = RenderSystem.getProjectionMatrix();
                var crystal = projection.transformProject(transform.transformPosition(.5f, CRYSTAL_Y, .5f, new Vector3f()));
                HAND_PROJECTIONS[hand.ordinal()] = new HandProjection(mc.level, new Key(player.getUUID(), hand),
                        assembly(stack), frame, crystal, core);
            }
        }
        if (!firstPerson) captureWorldTip(player, hand, stack, pose);
        if (player == mc.player && player instanceof LocalPlayer local
                && AncientFlashVisual.releaseFlash(local, stack) > 0) return;
        var pulse = world == mc.level ? PULSES.get(new Key(player.getUUID(), hand)) : null;
        boolean charging = player.isUsingItem() && player.getUsedItemHand() == hand && (player != mc.player
                || ClientWandVisuals.valid() && ClientWandVisuals.state().isActive());
        if (pulse != null && (mc.level.getGameTime() - pulse.receipt() >= RELEASE_TICKS
                || !pulse.assembly().equals(assembly(stack)) || !ItemStack.matches(pulse.core(), WandItem.spell(stack)))) pulse = null;
        if (firstPerson && player == mc.player && pulse != null
                && AncientSpellCoreItem.spell(pulse.core()) == AncientSpell.WITHER_BOMB
                && ClientShaderCompatibility.state() == ShaderCompatibility.State.ACTIVE) {
            float releaseAge = mc.level.getGameTime() - pulse.receipt() + partial;
            if (releaseAge >= 0 && releaseAge < 2.8f) {
                float size = .059f * (1 - releaseAge / 2.8f);
                pose.pushPose();
                try {
                    pose.translate(.5, CRYSTAL_Y + releaseAge * .069, .5);
                    pose.mulPose(Axis.XP.rotationDegrees(-90));
                    WitherBombSkullVisual.render(pose, buffers, size * 2);
                } finally {
                    pose.popPose();
                }
            }
        }
        var launch = firstPerson && player == mc.player ? SpellVisualEventHandler.INSTANCE.firstPersonBolt(hand) : null;
        if (launch != null && !launch.isRemoved() && !launch.visual().effectId().isEmpty()) {
            float taper = launch.tickCount == 0 ? 1f : 1f - partial;
            if (taper > .05f) {
                var visual = launch.visual();
                pose.pushPose();
                try {
                    pose.translate(.5, CRYSTAL_Y, .5);
                    pose.mulPose(Axis.YP.rotationDegrees((launch.tickCount + partial) * 42f));
                    // The opaque hand pass must be able to write this even when a shader pack owns translucency.
                    VolumeGeometry.crystal(buffers.getBuffer(RenderType.entityCutoutNoCull(EnergyGeometry.WHITE)), pose,
                            .052f * taper, .10f * taper, 1f, visual.inkRgb(), visual.sourceRgb(), false);
                } finally {
                    pose.popPose();
                }
            }
        }
        if (!charging && pulse == null) return;
        boolean localWand = player == mc.player && ClientWandVisuals.wand() == stack;
        var source = localWand ? ClientWandVisuals.source() : WandItem.socketedSource(stack);
        if (source == null) return;
        float age = player.getTicksUsingItem() + partial;
        float gather = charging ? player == mc.player ? ClientWandVisuals.chargeProgress(partial)
                : Math.min(1f, age / 10f) : 0f;
        float flash = pulse == null ? 0f : Math.max(0f, 1f - (mc.level.getGameTime() - pulse.receipt() + partial) / RELEASE_TICKS);
        int ink = pulse != null ? pulse.ink() : localWand ? ClientWandVisuals.inkRgb()
                : WandItem.mainInkRgb(WandItem.spell(stack));
        int aura = pulse == null ? source.rgb() : pulse.source();
        // core_base reaches y=15.85. Model pivot/hand/camera transforms are already applied.
        pose.pushPose();
        try {
            pose.translate(.5, CRYSTAL_Y, .5);
            float radius = .030f + .026f * gather + .040f * flash;
            float opacity = Math.max(charging ? .48f + .38f * gather : 0f, .92f * flash);
            int lightInk = ((int)(((ink >> 16 & 255) * .72f + 71)) << 16)
                    | ((int)(((ink >> 8 & 255) * .72f + 71)) << 8) | (int)((ink & 255) * .72f + 71);
            SurfaceLayers.layers("wand_tip", buffers, layers -> {
                var glow = layers.energy();
                pose.mulPose(Axis.YP.rotationDegrees(age * 8f));
                VolumeGeometry.crystal(glow, pose, radius, radius * (1.5f + .9f * flash),
                        opacity, lightInk, aura, false);
                pose.mulPose(Axis.XP.rotationDegrees(90f));
                var matrix = pose.last().pose();
                EnergyGeometry.ringBand(glow, matrix, radius * 1.45f, radius * 1.68f, 20, age * 6f, 124f,
                        opacity * .66f, 0f, SpellVisualPainter.red(aura), SpellVisualPainter.green(aura), SpellVisualPainter.blue(aura));
                EnergyGeometry.ringBand(glow, matrix, radius * 1.45f, radius * 1.68f, 20, age * 6f + 180f, 124f,
                        opacity * .66f, 0f, SpellVisualPainter.red(aura), SpellVisualPainter.green(aura), SpellVisualPainter.blue(aura));
            });
        } finally {
            pose.popPose();
        }
    }
}
