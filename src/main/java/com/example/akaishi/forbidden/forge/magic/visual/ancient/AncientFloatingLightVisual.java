package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

final class AncientFloatingLightVisual {
    private AncientFloatingLightVisual() { }

    static void paint(AncientPass pass, Matrix4f view, Vec3 camera,
                      Vec3 center, float age, float remaining, float untilFade, float detail, int ink) {
        var material = detail > .5f ? ForbiddenVisualMaterials.FLOATING_LIGHT : ForbiddenVisualMaterials.PURGE_MOTE;
        if (!GeometryPass.supportsMaterial(material) || !GeometryPass.supportsMaterial(VisualMaterials.EMISSIVE)) return;
        float scale = smooth(age / 5) * smooth(remaining / 10);
        if (scale <= 0) return;
        float warning = untilFade < 60 ? .8f + .2f * (float) Math.cos(age * Math.PI / 10) : 1;
        boolean showOrbit = detail > .5f;
        if (!pass.material(material, out ->
                facing(out, view, camera, center, (showOrbit ? .48f : .3f) * scale, -age * .02f,
                        .9f * warning * scale, ink))) return;
        pass.facets(out ->
                AncientZephyr.lamp(AncientInlay.at(out, view, camera, center, detail), age, scale, warning, ink));
    }
}
