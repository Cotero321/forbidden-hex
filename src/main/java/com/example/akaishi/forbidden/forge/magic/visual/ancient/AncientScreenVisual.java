package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

final class AncientScreenVisual implements AncientFxDirector.Effect {
    private AncientSpellFx state;
    private long born, end;
    private Vec3 previous, previousNormal;
    private AncientMirrorWaves mirrorWaves;
    private boolean paneContact;

    boolean noteMirrorContact(AncientSpellFx hit) {
        if (state == null || state.spell() != AncientSpell.MIRROR_WARD || state.phase() != AncientSpellFx.Phase.UPDATE
                || state.casterId() != hit.casterId() || hit.worldTick() < state.worldTick() || hit.worldTick() > end)
            return false;
        Vec3 normal = state.a().subtract(state.b()).normalize();
        if (normal.lengthSqr() < .01) return false;
        Vec3 right = mirrorRight(normal);
        Vec3 up = normal.cross(right);
        Vec3 offset = hit.a().subtract(state.b());
        if (mirrorWaves == null) mirrorWaves = new AncientMirrorWaves();
        mirrorWaves.add(hit, (float) offset.dot(right), (float) offset.dot(up));
        return true;
    }

    void usePaneContact() { paneContact = true; }

    private static Vec3 mirrorRight(Vec3 normal) {
        return (Math.abs(normal.y) >= .98 ? AncientFieldBrush.RIGHT : AncientFieldBrush.UP).cross(normal).normalize();
    }

    @Override public boolean fadeOnStop() { return true; }

    @Override public void onEvent(ClientLevel level, AncientSpellFx packet) {
        if (packet.phase() == AncientSpellFx.Phase.STOP) {
            end = Math.min(end, packet.worldTick());
            return;
        }
        previous = state == null ? packet.b() : state.b();
        previousNormal = state == null ? packet.a().subtract(packet.b()) : state.a().subtract(state.b());
        if (state == null) born = packet.worldTick();
        state = packet;
        end = packet.worldTick() + (packet.phase() == AncientSpellFx.Phase.HIT ? 8 : 7);
    }

    @Override public boolean tick(ClientLevel level) { return state != null && level.getGameTime() < end + 6; }

    @Override public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (state == null) return;
        float age = level.getGameTime() - born + frame.partialTick();
        float elapsed = level.getGameTime() - state.worldTick() + frame.partialTick();
        float exit = FxEnvelope.smooth((level.getGameTime() - end + frame.partialTick()) / 6);
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, state.nearest(camera));
        if (detail <= 0 || age < 0 || exit >= 1) return;
        int ink = MagicInkTable.get(state.spell().ink()).rgb();
        var pose = frame.poseStack();
        var brush = new AncientFieldBrush(pose, buffers, ink, detail);
        boolean mirror = state.spell() == AncientSpell.MIRROR_WARD;
        if (state.phase() == AncientSpellFx.Phase.HIT) {
            Vec3 hit = state.a().subtract(camera);
            pose.translate(hit.x, hit.y, hit.z);
            Vec3 delta = state.b().subtract(state.a());
            if (mirror) {
                mirrorHit(brush, age, delta);
                return;
            }
            var normal = new Quaternionf().rotationTo(0, 0, 1, (float)delta.x, (float)delta.y, (float)delta.z);
            SpellVisualPainter.flatQuad(buffers, pose, SpellVfx.RING_PULSE, normal, .25f + .65f * FxEnvelope.smooth(age / 8), .75f * FxEnvelope.pop(age, 1, 7), ink);
            return;
        }
        float interp = FxEnvelope.smooth(elapsed / 4f);
        Vec3 center = previous.lerp(state.b(), interp).subtract(camera);
        Vec3 normal = previousNormal.lerp(state.a().subtract(state.b()), interp).normalize();
        if (normal.lengthSqr() < .01) normal = state.a().subtract(state.b()).normalize();
        pose.translate(center.x, center.y, center.z);
        float fade = (.2f + .8f * FxEnvelope.smooth(age / 4)) * (1 - exit);
        if (mirror) {
            // Use the same plane basis as the server's square crossing test.
            Vec3 right = mirrorRight(normal);
            Vec3 up = normal.cross(right);
            pose.mulPose(new Quaternionf().setFromNormalized(new Matrix3f(
                    (float) right.x, (float) right.y, (float) right.z,
                    (float) up.x, (float) up.y, (float) up.z,
                    (float) normal.x, (float) normal.y, (float) normal.z)));
            mirrorSurface(brush, age, fade, level.getGameTime(), frame.partialTick());
            return;
        }
        pose.mulPose(new Quaternionf().rotationTo(0, 0, 1, (float)normal.x, (float)normal.y, (float)normal.z));
        var surface = buffers.getBuffer(EnergyGeometry.energyType());
        for (int row = -1; row <= 1; row++) for (int column = -1; column <= 1; column++) {
            var cell = new org.joml.Matrix4f(pose.last().pose()).translate(column * (1 + exit * .23f), row * (1 + exit * .23f) - exit * exit * .45f, exit * (column + row * .3f));
            EnergyGeometry.texturedRibbon(surface, cell, 0, 1, 0, 1, 0, 0, .47f, .47f,
                    .22f * fade, (ink >> 16 & 255) / 255f, (ink >> 8 & 255) / 255f, (ink & 255) / 255f);
        }
        Vec3[] corners = {new Vec3(-1.5,-1.5,0), new Vec3(-1.5,1.5,0), new Vec3(1.5,1.5,0), new Vec3(1.5,-1.5,0)};
        for (int edge = 0; edge < 4; edge++) brush.tube(corners[edge], corners[(edge + 1) % 4], .02f, .02f, brush.rim, .7f * fade);
    }

    private void mirrorSurface(AncientFieldBrush brush, float age, float fade, long tick, float partial) {
        var surface = brush.buffers.getBuffer(EnergyGeometry.energyType());
        var matrix = brush.pose.last().pose();
        // One low-opacity pane. The view through the mirror remains readable during combat.
        EnergyGeometry.texturedQuad(surface, matrix, 1.49f, .055f * fade, .59f, .81f, .96f);
        for (int quarter = 0; quarter < 4; quarter++) {
            var edge = new Matrix4f(matrix).rotateZ(quarter * (float) (Math.PI / 2));
            mirrorLine(surface, edge, -1.48f, 1.48f, 1.48f, 1.48f, .019f, 0x648594, .68f * fade);
            mirrorLine(surface, edge, -1.48f, 1.48f, -1.03f, 1.48f, .042f, 0xccecf4, .87f * fade);
            mirrorLine(surface, edge, -1.38f, 1.31f, -1.09f, 1.31f, .027f, 0x99c8db, .69f * fade);
        }
        AncientMirrorWaves.ambient(surface, matrix, age, fade, brush.detail);
        if (mirrorWaves != null) mirrorWaves.render(surface, matrix, tick, partial, fade, brush.detail);
        for (int slot = 0; slot < 3; slot++) {
            boolean charged = slot < (int) state.p0();
            float x = (slot - 1) * .32f;
            var bezel = new Matrix4f(matrix).translate(x, .94f, 0)
                    .rotateZ((float) (Math.PI / 4));
            EnergyGeometry.texturedQuad(surface, bezel, .082f, .74f * fade, .14f, .21f, .26f);
            for (int edge = 0; edge < 4; edge++) {
                var side = new Matrix4f(bezel).rotateZ(edge * (float) (Math.PI / 2));
                mirrorLine(surface, side, -.084f, .084f, .084f, .084f, .019f,
                        charged ? 0xd9f4ff : 0x6d8895, (charged ? .95f : .64f) * fade);
            }
            if (charged) EnergyGeometry.texturedQuad(surface, bezel, .055f, .91f * fade, .81f, .94f, 1);
        }
    }

    private void mirrorHit(AncientFieldBrush brush, float age, Vec3 outgoing) {
        float impact = 1 - FxEnvelope.smooth(age / 8);
        if (impact <= 0) return;
        if (state.p1() == 1 && outgoing.lengthSqr() > .01) {
            Vec3 direction = outgoing.normalize();
            float push = FxEnvelope.smooth(age / 5);
            Vec3 head = outgoing.scale(.48 + .52 * push);
            Vec3 tail = direction.scale(.26 * push);
            Vec3 side = AncientFieldBrush.side(direction);
            Vec3 up = direction.cross(side);
            Vec3 midpoint = tail.lerp(head, .5);
            var matrix = new Matrix4f(brush.pose.last().pose()).translate((float) midpoint.x, (float) midpoint.y, (float) midpoint.z);
            var rays = brush.buffers.getBuffer(EnergyGeometry.energyType());
            // Crossed emissive strokes keep the short return cue legible from either side in the dark.
            returnStroke(rays, matrix, direction, side, (float) tail.distanceTo(head) * .5f, impact);
            returnStroke(rays, matrix, direction, up, (float) tail.distanceTo(head) * .5f, .8f * impact);
            if (brush.detail > .5f) {
                for (int sign : new int[]{-1, 1}) {
                    Vec3 chip = head.scale(.52).add(side.scale(sign * (.09 + .17 * push)));
                    brush.crystal(chip, .034f, .066f, 45 + age * 14, 0xbfe6f6, .81f * impact);
                }
            }
        }
        // For a late tracker or older packet, keep the world-space contact flare when the pane could not receive it.
        if (paneContact) return;
        var facing = new Matrix4f(brush.pose.last().pose()).rotate(brush.facing);
        var surface = brush.buffers.getBuffer(EnergyGeometry.energyType());
        float radius = .075f + .31f * FxEnvelope.smooth(age / 6);
        for (int quarter = 0; quarter < 4; quarter++) {
            var edge = new Matrix4f(facing).rotateZ((float) (Math.PI / 4 + quarter * Math.PI / 2));
            mirrorLine(surface, edge, -radius * .7f, radius, radius * .7f, radius, .023f, 0xd5f6ff, .87f * impact);
        }
    }

    private static void returnStroke(VertexConsumer surface, Matrix4f matrix, Vec3 along, Vec3 across,
                                     float halfLength, float alpha) {
        EnergyGeometry.texturedRibbon(surface, matrix, (float) along.x, (float) along.y, (float) along.z,
                (float) across.x, (float) across.y, (float) across.z, halfLength, .021f, .83f * alpha,
                .77f, .93f, 1);
    }

    private static void mirrorLine(VertexConsumer surface, Matrix4f matrix,
                                   float x0, float y0, float x1, float y1, float width, int rgb, float alpha) {
        float dx = x1 - x0, dy = y1 - y0;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        float ux = dx / length, uy = dy / length;
        var center = new Matrix4f(matrix).translate((x0 + x1) * .5f, (y0 + y1) * .5f, 0);
        EnergyGeometry.texturedRibbon(surface, center, ux, uy, 0, -uy, ux, 0, length * .5f, width * .5f,
                alpha, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
    }
}
