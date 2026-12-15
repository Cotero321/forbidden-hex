package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVisualPainter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

final class AncientTerrainRecipes {
    private static final int ICE_EDGE = 0x82889B;

    private AncientTerrainRecipes() { }

    static void light(AncientFieldBrush brush, float age, float remaining, float untilFade) {
        float scale = FxEnvelope.smooth(age / 5f) * FxEnvelope.smooth(remaining / 10f);
        if (scale <= 0) return;
        float warning = untilFade < 60 ? .8f + .2f * (float)Math.cos(age * Math.PI / 10) : 1;
        if (brush.detail > .5f) SpellVisualPainter.flatQuad(brush.buffers, brush.pose, SpellVfx.HALO,
                brush.facing, .55f * scale, .22f * warning * scale, brush.ink);
        brush.orb(Vec3.ZERO, .18f * scale, .18f * scale, age / 20f, .82f * warning * scale, brush.ink);
    }

    static void frost(AncientFieldBrush brush, BlockPos origin, List<BlockPos> cells, int visible, float age, float remaining) {
        float outline = remaining <= 40 ? .5f + .2f * (float)Math.cos(remaining * Math.PI / 5) : .5f;
        for (int index = 0; index < cells.size(); index++) {
            if ((visible & (1 << index)) == 0) continue;
            BlockPos cell = cells.get(index);
            float alpha = outline * FxEnvelope.smooth((age - Math.min(index, 6)) / 2);
            if (alpha <= .01f) continue;
            Vec3 top = new Vec3(cell.getX() - origin.getX(), cell.getY() - origin.getY() + .51, cell.getZ() - origin.getZ());
            Vec3[] corners = {top.add(-.48, 0, -.48), top.add(.48, 0, -.48), top.add(.48, 0, .48), top.add(-.48, 0, .48)};
            for (int edge = 0; edge < corners.length; edge++) {
                brush.tube(corners[edge], corners[(edge + 1) % corners.length], .02f, .02f, ICE_EDGE, alpha);
                if (brush.detail > .5f) brush.crystal(corners[edge].lerp(top, .1), .025f, .10f, edge * 90, ICE_EDGE, alpha);
            }
        }
    }
}
