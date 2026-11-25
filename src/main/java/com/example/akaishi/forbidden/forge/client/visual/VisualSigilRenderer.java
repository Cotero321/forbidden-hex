package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.forbidden.forge.magic.visual.RitualSigilGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.SpellGeometry;
import com.example.akaishi.forbidden.visual.VisualMaterial;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderType;

public final class VisualSigilRenderer {
    private VisualSigilRenderer() { }

    public static RenderType ringType() {
        return VisualFxRenderer.material(VisualMaterials.SIGIL_WEAVE, SpellGeometry.WHITE);
    }

    public static int paintRing(PoseStack pose, VertexConsumer vertices, float radius, float halfSize,
                                int count, float progress, float alpha, int rgb, float phase) {
        VisualMaterial material = VisualMaterials.get(VisualMaterials.SIGIL_WEAVE);
        boolean procedural = material.pipeline() == VisualMaterial.Pipeline.ENERGY_ADDITIVE
                && material.shader().equals(ClientVisualShaders.SIGIL_WEAVE)
                && ClientVisualShaders.available(ClientVisualShaders.SIGIL_WEAVE);
        return RitualSigilGeometry.paintRing(pose, vertices, radius, halfSize, count,
                progress, alpha, rgb, phase, procedural);
    }
}
