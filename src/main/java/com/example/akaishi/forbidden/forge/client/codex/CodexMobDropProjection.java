package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.altar.SourceAltarContent;
import com.example.akaishi.forbidden.forge.client.codex.CodexGuideReferences.Drop;
import com.example.akaishi.forbidden.forge.client.codex.CodexGuideReferences.MobDrop;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.EntityPreviewRenderer;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One local specimen and the visible loot from its page. The specimen never enters the level's entity list. */
final class CodexMobDropProjection {
    private static final PreviewBuffers BUFFERS = new PreviewBuffers();
    private static final int TICKS_PER_DROP = 80;
    private static final double DISPLAY_DISTANCE = 3.2;

    private final LocalPlayer reader;
    private final InteractionHand hand;
    private final ItemStack book;
    private final CodexHeldNav.View spread;
    private final Vec3 anchor;
    private final float facing;
    private final float displayScale;
    private final long started;
    private LivingEntity specimen;
    private Drop drop;
    private ItemStack item = ItemStack.EMPTY;

    CodexMobDropProjection(LocalPlayer reader, InteractionHand hand) {
        this.reader = reader;
        this.hand = hand;
        book = reader.getItemInHand(hand);
        spread = CodexHeldBook.view();
        facing = 180 - reader.getYRot();
        Vec3 forward = Vec3.directionFromRotation(0, reader.getYRot());
        Vec3 eye = reader.getEyePosition();
        var wall = reader.level().clip(new ClipContext(eye, eye.add(forward.scale(DISPLAY_DISTANCE)),
                ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, reader));
        double distance = wall.getType() == HitResult.Type.MISS ? DISPLAY_DISTANCE
                : Math.max(0.15, eye.distanceTo(wall.getLocation()) * 0.78);
        displayScale = (float) (distance / DISPLAY_DISTANCE);
        anchor = eye.add(forward.scale(distance)).add(0, -0.85 * displayScale, 0);
        started = reader.level().getGameTime();
    }

    boolean stillReading(LocalPlayer player) {
        return player == reader && !player.isSleeping() && CodexHeldBook.isReading(player)
                && CodexHeldBook.bookHand(player) == hand && player.getItemInHand(hand) == book
                && spread.equals(CodexHeldBook.view()) && player.distanceToSqr(anchor) < 64 * 64;
    }

    /** Page rows are already ordered and knowledge-filtered. Requery them even when the reader stands still. */
    boolean refresh(ClientLevel level, List<MobDrop> sources) {
        int rows = 0;
        for (MobDrop source : sources) rows += Math.max(1, source.drops().size());
        if (rows == 0) return false;
        long age = Math.max(0, level.getGameTime() - started);
        int index = (int) (age / TICKS_PER_DROP % rows);
        for (MobDrop source : sources) {
            int span = Math.max(1, source.drops().size());
            if (index >= span) {
                index -= span;
                continue;
            }
            if (specimen == null || specimen.getType() != source.entity()) {
                if (!(source.entity().create(level) instanceof LivingEntity living)) return false;
                living.moveTo(anchor.x, anchor.y, anchor.z, 0, 0);
                living.yBodyRot = living.yBodyRotO = living.yHeadRot = living.yHeadRotO = 0;
                specimen = living;
            }
            specimen.tickCount = (int) Math.min(age, Integer.MAX_VALUE);
            if (source.drops().isEmpty()) {
                drop = null;
                item = ItemStack.EMPTY;
                return true;
            }
            Drop next = source.drops().get(index);
            if (next != drop) {
                drop = next;
                item = drop.stack();
                if (specimen instanceof Creeper creeper) {
                    boolean charged = item.is(SourceAltarContent.item("charged_creeper_heart"));
                    if (creeper.isPowered() != charged) {
                        CompoundTag state = creeper.saveWithoutId(new CompoundTag());
                        state.putBoolean("powered", charged);
                        creeper.readAdditionalSaveData(state);
                    }
                }
            }
            return !item.isEmpty();
        }
        return false;
    }

    void draw(PoseStack poses, Vec3 camera, float partialTick,
            VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        float age = specimen.tickCount + partialTick;
        boolean hasDrop = drop != null && !item.isEmpty();
        float specimenX = hasDrop ? -0.54f : 0f;
        poses.pushPose();
        try {
            poses.translate(anchor.x - camera.x, anchor.y - camera.y, anchor.z - camera.z);
            poses.mulPose(Axis.YP.rotationDegrees(facing));
            poses.scale(displayScale, displayScale, displayScale);
            drawSpecimen(poses, specimenX, partialTick, pass);
            if (hasDrop) drawDrop(poses, age);
            poses.translate(specimenX, 1.64, 0.06);
            poses.scale(0.0105f, -0.0105f, 0.0105f);
            caption(Minecraft.getInstance().font, poses, specimen.getType().getDescription(), 0, 0xFFE0F5FF);
        } finally {
            poses.popPose();
            BUFFERS.endBatch();
        }
    }

    private void drawSpecimen(PoseStack poses, float offsetX, float partialTick,
            VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        poses.pushPose();
        try {
            poses.translate(offsetX, 0, 0);
            poses.mulPose(Axis.YP.rotationDegrees(20));
            float scale = Math.min(1.0f, Math.min(1.15f / specimen.getBbWidth(), 1.4f / specimen.getBbHeight()));
            poses.pushPose();
            try {
                poses.mulPose(Axis.XN.rotationDegrees(90));
                if (pass != null) GeometryPass.tryEffect(pass, VisualMaterials.EMISSIVE,
                        EnergyGeometry.WHITE, Map.of(), false, out ->
                        EnergyGeometry.ringBand(out, poses.last().pose(), 0.56f, 0.58f, 48, 0, 360,
                                0.62f, 0.75f, 0.45f, 0.82f, 1f));
            } finally {
                poses.popPose();
            }
            poses.scale(scale, scale, scale);
            EntityPreviewRenderer.render(specimen, new EntityPreviewRenderer.Context(
                    poses, BUFFERS, partialTick, LightTexture.FULL_BRIGHT, 0xDCE0F5FF));
        } finally {
            poses.popPose();
        }
    }

    private void drawDrop(PoseStack poses, float age) {
        Minecraft client = Minecraft.getInstance();
        poses.pushPose();
        try {
            poses.translate(0.80, 0.95 + 0.025f * Mth.sin(age * 0.08f), 0.05);
            poses.mulPose(Axis.YP.rotationDegrees(8 * Mth.sin(age * 0.04f)));
            poses.scale(0.58f, 0.58f, 0.58f);
            client.getItemRenderer().renderStatic(item, ItemDisplayContext.FIXED, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, poses, BUFFERS, specimen.level(), 0);
        } finally {
            poses.popPose();
        }
        poses.pushPose();
        try {
            poses.translate(0.80, 0.58, 0.06);
            poses.scale(0.0105f, -0.0105f, 0.0105f);
            int y = caption(client.font, poses, item.getHoverName(), 0, 0xFFFFFFFF);
            y = caption(client.font, poses, drop.amount(), y, 0xFFBDEAFF);
            caption(client.font, poses, drop.condition(), y, 0xFFF7E5BC);
        } finally {
            poses.popPose();
        }
    }

    private static int caption(Font font, PoseStack poses, Component text, int y, int color) {
        if (text == null) return y;
        for (FormattedCharSequence line : font.split(text, 124)) {
            font.drawInBatch(line, -font.width(line) * 0.5f, y, color, false, poses.last().pose(),
                    BUFFERS, Font.DisplayMode.NORMAL, 0x900C1420, LightTexture.FULL_BRIGHT);
            y += font.lineHeight + 1;
        }
        return y;
    }

    /** A foil item can write to both its material and its glint in the same vertex call. */
    private static final class PreviewBuffers implements MultiBufferSource {
        private static final Set<RenderType> GLINTS = Set.of(RenderType.glint(), RenderType.glintDirect(),
                RenderType.glintTranslucent(), RenderType.entityGlint(), RenderType.entityGlintDirect(),
                RenderType.armorGlint(), RenderType.armorEntityGlint());
        private final BufferSource models = MultiBufferSource.immediate(new BufferBuilder(16384));
        private final BufferSource glint = MultiBufferSource.immediate(new BufferBuilder(1024));
        private final Map<RenderType, RenderType> colorLayers = new IdentityHashMap<>();

        @Override
        public VertexConsumer getBuffer(RenderType layer) {
            RenderType target = PostComposite.inScope() ? colorLayers.computeIfAbsent(layer, ColorLayer::new) : layer;
            return (GLINTS.contains(layer) ? glint : models).getBuffer(target);
        }

        void endBatch() {
            try {
                models.endBatch();
                glint.endBatch();
            } finally {
                // Animated material renderers can request a new layer on every frame.
                colorLayers.clear();
            }
        }
    }

    /** Keep the registered renderer's shader and texture while preserving the composited world's depth. */
    private static final class ColorLayer extends RenderType {
        ColorLayer(RenderType layer) {
            super("codex_drop_projection", layer.format(), layer.mode(), layer.bufferSize(), false,
                    layer.mode() == VertexFormat.Mode.QUADS, () -> {
                        layer.setupRenderState();
                        COLOR_WRITE.setupRenderState();
                        // The base model did not write depth; the foil must also test against the scene.
                        if (PreviewBuffers.GLINTS.contains(layer)) LEQUAL_DEPTH_TEST.setupRenderState();
                    }, () -> {
                        COLOR_WRITE.clearRenderState();
                        layer.clearRenderState();
                    });
        }
    }
}
