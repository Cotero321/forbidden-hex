package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.altar.SourceAltarContent;
import com.example.akaishi.forbidden.forge.client.codex.CodexGuideReferences.Drop;
import com.example.akaishi.forbidden.forge.client.codex.CodexGuideReferences.MobDrop;
import com.example.akaishi.forbidden.forge.client.projection.ProjectionClient;
import com.example.akaishi.forbidden.forge.client.projection.SpecimenRenderer;
import com.example.akaishi.forbidden.projection.ProjectionSpecimen;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The creature and cycling loot of the drop page being read, standing in front of the reader. It follows the
 * spread: turning the page, stowing the book or walking away removes it; the lock key pins the creature in place.
 */
final class CodexMobDropSpecimen implements ProjectionClient.PageSpecimen {
    private static final int TICKS_PER_DROP = 80;
    private static final double DISPLAY_DISTANCE = 3.2;
    private static final float TWIST = 20;

    private final LocalPlayer reader;
    private final InteractionHand hand;
    private final ItemStack book;
    private final CodexHeldNav.View spread;
    private final Vec3 anchor;
    private final float facing;
    private final float readerYaw;
    private final float displayScale;
    private final long started;
    private List<MobDrop> sources = List.of();
    private LivingEntity specimen;
    private Drop drop;
    private ItemStack item = ItemStack.EMPTY;

    CodexMobDropSpecimen(LocalPlayer reader, InteractionHand hand) {
        this.reader = reader;
        this.hand = hand;
        book = reader.getItemInHand(hand);
        spread = CodexHeldBook.view();
        readerYaw = reader.getYRot();
        facing = 180 - readerYaw;
        Vec3 forward = Vec3.directionFromRotation(0, readerYaw);
        Vec3 eye = reader.getEyePosition();
        var wall = reader.level().clip(new ClipContext(eye, eye.add(forward.scale(DISPLAY_DISTANCE)),
                ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, reader));
        double distance = wall.getType() == HitResult.Type.MISS ? DISPLAY_DISTANCE
                : Math.max(0.15, eye.distanceTo(wall.getLocation()) * 0.78);
        displayScale = (float) (distance / DISPLAY_DISTANCE);
        anchor = eye.add(forward.scale(distance)).add(0, -0.85 * displayScale, 0);
        started = reader.level().getGameTime();
    }

    @Override
    public boolean valid(LocalPlayer player) {
        return player == reader && !player.isSleeping() && CodexHeldBook.isReading(player)
                && CodexHeldBook.bookHand(player) == hand && player.getItemInHand(hand) == book
                && spread.equals(CodexHeldBook.view()) && player.distanceToSqr(anchor) < 64 * 64;
    }

    @Override
    public boolean refresh(ClientLevel level) {
        return refresh(level, CodexHeldReferencePages.currentMobDrops());
    }

    /** Page rows are already ordered and knowledge-filtered. Requery them even when the reader stands still. */
    boolean refresh(ClientLevel level, List<MobDrop> rowsOnPage) {
        sources = rowsOnPage;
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
                SpecimenRenderer.face(living, 0);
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

    @Override
    public void draw(PoseStack poses, Vec3 camera, float partialTick,
                     VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        if (specimen == null) return;
        float age = specimen.tickCount + partialTick;
        boolean hasDrop = drop != null && !item.isEmpty();
        float specimenX = hasDrop ? -0.54f : 0f;
        var font = Minecraft.getInstance().font;
        poses.pushPose();
        try {
            poses.translate(anchor.x - camera.x, anchor.y - camera.y, anchor.z - camera.z);
            poses.mulPose(Axis.YP.rotationDegrees(facing));
            poses.scale(displayScale, displayScale, displayScale);
            drawSpecimen(poses, specimenX, partialTick, pass);
            if (hasDrop) drawDrop(poses, age);
            poses.translate(specimenX, 1.64, 0.06);
            poses.scale(0.0105f, -0.0105f, 0.0105f);
            SpecimenRenderer.caption(font, poses, specimen.getType().getDescription(), 0, 0xFFE0F5FF);
        } finally {
            poses.popPose();
            SpecimenRenderer.flush();
        }
    }

    private void drawSpecimen(PoseStack poses, float offsetX, float partialTick,
                              VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        poses.pushPose();
        try {
            poses.translate(offsetX, 0, 0);
            poses.mulPose(Axis.YP.rotationDegrees(TWIST));
            poses.scale(fit(), fit(), fit());
            SpecimenRenderer.drawEntity(poses, specimen, partialTick, 0.56f / fit(), pass);
        } finally {
            poses.popPose();
        }
    }

    private float fit() {
        return Math.min(1.0f, Math.min(1.15f / specimen.getBbWidth(), 1.4f / specimen.getBbHeight()));
    }

    private void drawDrop(PoseStack poses, float age) {
        Minecraft client = Minecraft.getInstance();
        poses.pushPose();
        try {
            poses.translate(0.80, 0.95 + 0.025f * Mth.sin(age * 0.08f), 0.05);
            poses.mulPose(Axis.YP.rotationDegrees(8 * Mth.sin(age * 0.04f)));
            poses.scale(0.58f, 0.58f, 0.58f);
            client.getItemRenderer().renderStatic(item, ItemDisplayContext.FIXED, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, poses, SpecimenRenderer.buffers(), specimen.level(), 0);
        } finally {
            poses.popPose();
        }
        poses.pushPose();
        try {
            poses.translate(0.80, 0.58, 0.06);
            poses.scale(0.0105f, -0.0105f, 0.0105f);
            int y = SpecimenRenderer.caption(client.font, poses, item.getHoverName(), 0, 0xFFFFFFFF);
            y = SpecimenRenderer.caption(client.font, poses, drop.amount(), y, 0xFFBDEAFF);
            SpecimenRenderer.caption(client.font, poses, drop.condition(), y, 0xFFF7E5BC);
        } finally {
            poses.popPose();
        }
    }

    /** Pinned copy faces the reader from where it stood, at the size it was shown. */
    @Override
    public ProjectionClient.Pin pin() {
        if (specimen == null) return null;
        CompoundTag nbt = new CompoundTag();
        if (specimen instanceof Creeper creeper && creeper.isPowered()) nbt.putBoolean("powered", true);
        ProjectionSpecimen pinned = ProjectionSpecimen.of(specimen.getType(), Vec3.ZERO)
                .withNbt(nbt)
                .withYaw(readerYaw + 180 - TWIST)
                .withScale(displayScale * fit())
                .withCaption(specimen.getType().getDescription());
        return new ProjectionClient.Pin(pinned, anchor);
    }
}
