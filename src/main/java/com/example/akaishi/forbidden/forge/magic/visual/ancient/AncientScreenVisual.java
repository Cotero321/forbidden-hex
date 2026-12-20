package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

final class AncientScreenVisual implements AncientFxDirector.GraphEffect {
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

    @Override public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        if (state == null) return;
        float age = level.getGameTime() - born + frame.partialTick();
        float elapsed = level.getGameTime() - state.worldTick() + frame.partialTick();
        float exit = FxEnvelope.smooth((level.getGameTime() - end + frame.partialTick()) / 6);
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, state.nearest(camera));
        if (detail <= 0 || age < 0 || exit >= 1) return;
        int ink = MagicInkTable.get(state.spell().ink()).rgb();
        boolean mirror = state.spell() == AncientSpell.MIRROR_WARD;
        if (state.phase() == AncientSpellFx.Phase.HIT) {
            Vec3 hit = state.a().subtract(camera), delta = state.b().subtract(state.a());
            Matrix4f matrix = new Matrix4f(frame.poseStack().last().pose()).translate((float) hit.x, (float) hit.y, (float) hit.z);
            if (mirror) {
                pass.material(ForbiddenVisualMaterials.GALE_RIPPLE, out -> mirrorHit(out, matrix, age, delta));
            } else {
                pass.material(ForbiddenVisualMaterials.GALE_RIPPLE, out -> {
                    Vec3 normal = delta.lengthSqr() < .01 ? UP : delta.normalize();
                    quad(out, matrix, Vec3.ZERO, Vec3.ZERO, normal,
                            (.25f + .65f * FxEnvelope.smooth(age / 8)) / .82f, 0,
                            .75f * FxEnvelope.pop(age, 1, 7), ink);
                });
            }
            return;
        }
        float interp = FxEnvelope.smooth(elapsed / 4f);
        Vec3 center = previous.lerp(state.b(), interp).subtract(camera);
        Vec3 normal = previousNormal.lerp(state.a().subtract(state.b()), interp);
        if (normal.lengthSqr() < .01) normal = state.a().subtract(state.b());
        normal = normal.normalize();
        float fade = (.2f + .8f * FxEnvelope.smooth(age / 4)) * (1 - exit);
        Matrix4f matrix = new Matrix4f(frame.poseStack().last().pose()).translate((float) center.x, (float) center.y, (float) center.z);
        if (mirror) {
            Vec3 right = mirrorRight(normal), up = normal.cross(right);
            matrix.mul(new Matrix4f(new Matrix3f((float) right.x, (float) right.y, (float) right.z,
                    (float) up.x, (float) up.y, (float) up.z, (float) normal.x, (float) normal.y, (float) normal.z)));
            pass.material(ForbiddenVisualMaterials.GALE_PANE,
                    out -> mirrorSurface(out, matrix, age, fade, level.getGameTime(), frame.partialTick(), detail));
            pass.facets(out -> AncientAegis.mirror(new AncientInlay(out, matrix, Vec3.ZERO, detail),
                    (int) state.p0(), age, fade));
            return;
        }
        pass.material(ForbiddenVisualMaterials.GALE_PANE, out -> {
            for (int row = -1; row <= 1; row++) for (int column = -1; column <= 1; column++) {
                Matrix4f cell = new Matrix4f(matrix).translate(column * (1 + exit * .23f),
                        row * (1 + exit * .23f) - exit * exit * .45f, exit * (column + row * .3f));
                EnergyGeometry.texturedRibbon(out, cell, 0, 1, 0, 1, 0, 0, .47f, .47f, .22f * fade,
                        red(ink), green(ink), blue(ink));
            }
            Vec3[] corners = {new Vec3(-1.5, -1.5, 0), new Vec3(-1.5, 1.5, 0), new Vec3(1.5, 1.5, 0), new Vec3(1.5, -1.5, 0)};
            for (int edge = 0; edge < 4; edge++)
                line(out, matrix, camera, corners[edge], corners[(edge + 1) % 4], 4, .02f, .7f * fade, ink);
        });
    }
    private void mirrorSurface(EnergyGeometry.Sink out, Matrix4f matrix, float age, float fade, long tick,
                               float partial, float detail) {
        EnergyGeometry.texturedQuad(out, matrix, 1.49f, .055f * fade, .59f, .81f, .96f);
        for (int quarter = 0; quarter < 4; quarter++) {
            Matrix4f edge = new Matrix4f(matrix).rotateZ(quarter * (float) (Math.PI / 2));
            mirrorLine(out, edge, -1.48f, 1.48f, 1.48f, 1.48f, .019f, 0x648594, .68f * fade);
            mirrorLine(out, edge, -1.48f, 1.48f, -1.03f, 1.48f, .042f, 0xccecf4, .87f * fade);
            mirrorLine(out, edge, -1.38f, 1.31f, -1.09f, 1.31f, .027f, 0x99c8db, .69f * fade);
        }
        AncientMirrorWaves.ambient(out, matrix, age, fade, detail);
        if (mirrorWaves != null) mirrorWaves.render(out, matrix, tick, partial, fade, detail);
        for (int slot = 0; slot < 3; slot++) {
            boolean charged = slot < (int) state.p0();
            float x = (slot - 1) * .32f;
            Matrix4f bezel = new Matrix4f(matrix).translate(x, .94f, 0).rotateZ((float) (Math.PI / 4));
            EnergyGeometry.texturedQuad(out, bezel, .082f, .74f * fade, .14f, .21f, .26f);
            if (charged) EnergyGeometry.texturedQuad(out, bezel, .055f, .91f * fade, .81f, .94f, 1);
        }
    }

    private void mirrorHit(EnergyGeometry.Sink out, Matrix4f matrix, float age, Vec3 outgoing) {
        float impact = 1 - FxEnvelope.smooth(age / 8);
        if (impact <= 0 || paneContact) return;
        if (state.p1() == 1 && outgoing.lengthSqr() > .01) {
            Vec3 direction = outgoing.normalize(), side = AncientFieldBrush.side(direction), up = direction.cross(side);
            float push = FxEnvelope.smooth(age / 5);
            Vec3 head = outgoing.scale(.48 + .52 * push), tail = direction.scale(.26 * push);
            Vec3 midpoint = tail.lerp(head, .5);
            Matrix4f ray = new Matrix4f(matrix).translate((float) midpoint.x, (float) midpoint.y, (float) midpoint.z);
            returnStroke(out, ray, direction, side, (float) tail.distanceTo(head) * .5f, impact);
            returnStroke(out, ray, direction, up, (float) tail.distanceTo(head) * .5f, .8f * impact);
            return;
        }
        float radius = .075f + .31f * FxEnvelope.smooth(age / 6);
        for (int quarter = 0; quarter < 4; quarter++) {
            Matrix4f edge = new Matrix4f(matrix).rotateZ((float) (Math.PI / 4 + quarter * Math.PI / 2));
            mirrorLine(out, edge, -radius * .7f, radius, radius * .7f, radius, .023f, 0xd5f6ff, .87f * impact);
        }
    }

    private static void returnStroke(EnergyGeometry.Sink out, Matrix4f matrix, Vec3 along, Vec3 across,
                                     float halfLength, float alpha) {
        EnergyGeometry.texturedRibbon(out, matrix, (float) along.x, (float) along.y, (float) along.z,
                (float) across.x, (float) across.y, (float) across.z, halfLength, .021f, .83f * alpha,
                .77f, .93f, 1);
    }

    private static void mirrorLine(EnergyGeometry.Sink out, Matrix4f matrix, float x0, float y0, float x1, float y1,
                                   float width, int rgb, float alpha) {
        float dx = x1 - x0, dy = y1 - y0;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        if (length < 1e-5f) return;
        float ux = dx / length, uy = dy / length;
        Matrix4f center = new Matrix4f(matrix).translate((x0 + x1) * .5f, (y0 + y1) * .5f, 0);
        EnergyGeometry.texturedRibbon(out, center, ux, uy, 0, -uy, ux, 0, length * .5f, width * .5f,
                alpha, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
    }

    private static float red(int rgb) { return (rgb >> 16 & 255) / 255f; }
    private static float green(int rgb) { return (rgb >> 8 & 255) / 255f; }
    private static float blue(int rgb) { return (rgb & 255) / 255f; }
}
