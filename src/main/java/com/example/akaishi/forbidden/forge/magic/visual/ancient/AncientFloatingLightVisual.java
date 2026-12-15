package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

final class AncientFloatingLightVisual {
    private AncientFloatingLightVisual() { }

    static boolean paint(MultiBufferSource buffers, Matrix4f view, Vec3 camera, Vec3 center, float age, float remaining,
                         float untilFade, float detail, int ink) {
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.PURGE_SWEEP)) return false;
        float scale = smooth(age / 5) * smooth(remaining / 10);
        if (scale <= 0) return true;
        float warning = untilFade < 60 ? .8f + .2f * (float) Math.cos(age * Math.PI / 10) : 1;
        boolean showOrbit = detail > .5f;
        VertexConsumer out = buffer(buffers, showOrbit ? ForbiddenVisualMaterials.FLOATING_LIGHT : ForbiddenVisualMaterials.PURGE_MOTE);
        facing(out, view, camera, center, (showOrbit ? .48f : .3f) * scale, -age * .02f,
                .9f * warning * scale, ink);
        return true;
    }
}
