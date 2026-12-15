package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.SurfaceLayers;
import com.example.akaishi.forbidden.visual.api.client.geometry.VolumeGeometry;
import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

/** Ink clasp around the actual rendered wand tip. Only a paid cast can start the inward flash. */
final class AncientSavingSigilVisual implements AncientFxDirector.Effect {
    private static final int WINDOW = 160, SEAL = 9, SPEND = 9, FADE = 12;
    private static final int INK = 0x789ba8, SILVER = 0x9ed7de, LIGHT = 0xe9fff5;
    private enum Stage { READY, SPENT, EXPIRED, STOPPED }

    private int owner = -1;
    private InteractionHand hand;
    private long born, deadline, terminal, order;
    private Stage stage = Stage.READY;

    int owner() { return owner; }
    boolean newerThan(AncientSavingSigilVisual other) { return order >= other.order; }
    @Override public boolean fadeOnStop() { return true; }

    @Override public void onEvent(ClientLevel level, AncientSpellFx event) {
        if (stage != Stage.READY || event.casterId() < 0 || owner >= 0 && owner != event.casterId()) return;
        Cue cue = Cue.from(event.flags());
        long now = level.getGameTime();
        switch (event.phase()) {
            case BEGIN, UPDATE -> {
                if (cue != Cue.SIGIL) return;
                int remaining = Mth.clamp(Math.round(event.p1() * 20), 0, WINDOW);
                if (owner < 0) born = now - (WINDOW - remaining);
                deadline = event.worldTick() + remaining;
            }
            case PULSE -> {
                if (cue != Cue.SIGIL_SPENT) return;
                stage = Stage.SPENT;
                terminal = now;
            }
            case END -> {
                if (cue != Cue.SIGIL || owner < 0) return;
                stage = Stage.EXPIRED;
                terminal = Math.min(now, deadline);
            }
            case STOP -> {
                if (cue == Cue.SIGIL) stage = Stage.STOPPED;
                return;
            }
            default -> { return; }
        }
        owner = event.casterId();
        hand = event.hand();
        order = event.worldTick();
    }

    @Override public boolean tick(ClientLevel level) {
        if (owner < 0 || stage == Stage.STOPPED || !(level.getEntity(owner) instanceof Player player)
                || !player.isAlive()) return false;
        long now = level.getGameTime();
        return switch (stage) {
            case READY -> now < deadline + FADE;
            case SPENT -> now < terminal + SPEND;
            case EXPIRED -> now < terminal + FADE;
            default -> false;
        };
    }

    @Override public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        // The item renderer owns the pose in both hand passes.
    }

    void paint(ClientLevel level, Player player, InteractionHand drawnHand, PoseStack pose, MultiBufferSource buffers,
               float tipY, float partial, boolean firstPerson) {
        if (stage == Stage.STOPPED || hand != drawnHand) return;
        float detail = ClientVisualBudget.detailScale(level, player.position());
        if (detail <= 0) return;
        long now = level.getGameTime();
        float age = Math.max(0, now - born + partial);
        boolean spent = stage == Stage.SPENT;
        float finish = spent ? now - terminal + partial : stage == Stage.EXPIRED ? now - terminal + partial : now - deadline + partial;
        if (spent && finish >= SPEND || !spent && finish >= FADE) return;
        SurfaceLayers.layers("saving_sigil", buffers, layers ->
                draw(pose, layers, tipY, age, spent, finish, detail, firstPerson));
    }

    private static void draw(PoseStack pose, SurfaceLayers.Layers layers, float tipY, float age,
                             boolean spent, float finish, float detail, boolean firstPerson) {
        float closing = spent ? FxEnvelope.smooth(finish / 4.5f) : 0;
        float fade = finish <= 0 ? 1 : 1 - FxEnvelope.smooth(finish / (spent ? SPEND : FADE));
        float seal = spent ? 1 : FxEnvelope.smooth(age / SEAL);
        float alpha = fade * Mth.lerp(seal, .28f, .87f);
        float radius = (firstPerson ? .151f : .312f) * (spent ? Mth.lerp(closing, 1, .36f) : Mth.lerp(seal, 1.47f, 1));
        float restingHeight = firstPerson ? .028f : .062f;
        float height = spent ? Mth.lerp(closing, restingHeight, -.013f) : Mth.lerp(seal, restingHeight + .070f, restingHeight);
        float turn = (age * 1.8f + (1 - seal) * 49) % 360;

        pose.pushPose();
        try {
            pose.translate(.5, tipY, .5);
            if (spent && finish >= 2 && finish < 8) {
                float flash = 1 - Math.abs(finish - 4.5f) / 3.5f;
                pose.pushPose();
                pose.translate(0, .034 + finish * .012, 0);
                VolumeGeometry.crystal(layers.energy(), pose, .045f * flash,
                        .088f * flash, .93f * flash, LIGHT, SILVER, false);
                pose.popPose();
            }
            pose.translate(0, height, 0);
            pose.mulPose(Axis.YP.rotationDegrees(turn));
            Matrix4f matrix = pose.last().pose();
            VertexConsumer solid = layers.energy();
            float beat = .75f + .25f * Mth.cos(age * .16f);
            float plate = spent ? Mth.lerp(closing, 1, .26f) : 1;
            for (int i = 0; i < 4; i++) clasp(solid, matrix, radius, i, alpha, beat, plate, firstPerson);

            pose.pushPose();
            pose.translate(0, -.022, 0);
            pose.mulPose(Axis.XP.rotationDegrees(90));
            for (int i = 0; i < 4; i++) EnergyGeometry.ringBand(solid, pose.last().pose(),
                    radius * (firstPerson ? .91f : .79f), radius, 24, i * 90f + 26, 38,
                    alpha * (firstPerson ? .56f : .82f), alpha * (firstPerson ? .33f : .46f), .61f, .84f, .87f);
            pose.popPose();

            if (detail > .5f && closing < .72f) {
                VertexConsumer sheen = layers.getBuffer(VisualMaterials.FLOW_ACCENT, EnergyGeometry.WHITE);
                for (int i = 0; i < 4; i++) {
                    float a = i * Mth.HALF_PI + age * .033f;
                    float x = radius * Mth.cos(a), z = radius * Mth.sin(a);
                    band(sheen, matrix, x, z, a, .032f * plate, .012f * plate, .046f * plate, LIGHT, alpha * .43f);
                }
            }
        } finally {
            pose.popPose();
        }
    }

    private static void clasp(VertexConsumer out, Matrix4f m, float radius, int i, float alpha, float beat,
                              float shrink, boolean firstPerson) {
        float a = i * Mth.HALF_PI;
        float x = radius * Mth.cos(a), z = radius * Mth.sin(a);
        // Four upright ink plates make the mark legible even when viewed along the ring plane.
        float s = (firstPerson ? 1 : 1.72f) * shrink;
        band(out, m, x, z, a, .093f * s, .055f * s, .006f * s, INK, alpha * .81f);
        band(out, m, x * 1.012f, z * 1.012f, a, .049f * s, .021f * s, .011f * s, LIGHT, alpha * beat);
        band(out, m, x, z, a, .077f * s, (firstPerson ? .013f : .024f) * s, -.048f * s, SILVER, alpha * .81f);
    }

    private static void band(VertexConsumer out, Matrix4f m, float x, float z, float a,
                             float width, float height, float y, int rgb, float alpha) {
        float dx = -.5f * width * Mth.sin(a), dz = .5f * width * Mth.cos(a);
        float half = height * .5f;
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;
        // A tapered cut leaves a bevel rather than a rectangular billboard.
        EnergyGeometry.vertex(out, m, x - dx, y - half, z - dz, 0, 0, r, g, b, alpha * .72f);
        EnergyGeometry.vertex(out, m, x + dx * .72f, y - half, z + dz * .72f, 1, 0, r, g, b, alpha * .72f);
        EnergyGeometry.vertex(out, m, x + dx, y + half, z + dz, 1, 1, r, g, b, alpha);
        EnergyGeometry.vertex(out, m, x - dx * .72f, y + half, z - dz * .72f, 0, 1, r, g, b, alpha);
    }
}
