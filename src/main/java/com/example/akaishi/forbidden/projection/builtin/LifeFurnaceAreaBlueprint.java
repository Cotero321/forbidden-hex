package com.example.akaishi.forbidden.projection.builtin;

import com.example.akaishi.forbidden.projection.ProjectionBlueprint;
import com.example.akaishi.forbidden.projection.ProjectionPlacement;
import com.example.akaishi.forbidden.transmutation.LifeFurnaceRules;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Edges of the life furnace's damage volume, which runs east, up and south from the furnace. */
final class LifeFurnaceAreaBlueprint implements ProjectionBlueprint {
    @Override
    public Component title() {
        return Component.translatable("projection.forbidden_hex.blueprint.life_furnace_area");
    }

    @Override
    public boolean rotatable() {
        return false;
    }

    @Override
    public boolean buildable() {
        return false;
    }

    @Override
    public ProjectionAnchor anchor(AnchorContext context) {
        if (context.level().getBlockState(context.clicked()).is(LifeFurnaceContent.BLOCK.get())) {
            return ProjectionAnchor.accept(context.clicked());
        }
        return ProjectionAnchor.accept(context.clicked().relative(context.face()));
    }

    @Override
    public AABB localBounds(int variant) {
        return new AABB(0, 0, 0, LifeFurnaceRules.STRUCTURE_WIDTH, LifeFurnaceRules.STRUCTURE_HEIGHT,
                LifeFurnaceRules.STRUCTURE_DEPTH);
    }

    @Override
    public List<BlockPos> markers(Level level, ProjectionPlacement placement) {
        int maxX = LifeFurnaceRules.STRUCTURE_WIDTH - 1;
        int maxY = LifeFurnaceRules.STRUCTURE_HEIGHT - 1;
        int maxZ = LifeFurnaceRules.STRUCTURE_DEPTH - 1;
        Set<BlockPos> edge = new LinkedHashSet<>();
        for (BlockPos offset : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(maxX, maxY, maxZ))) {
            boolean atX = offset.getX() == 0 || offset.getX() == maxX;
            boolean atY = offset.getY() == 0 || offset.getY() == maxY;
            boolean atZ = offset.getZ() == 0 || offset.getZ() == maxZ;
            if (atX && (atY || atZ) || atY && atZ) edge.add(placement.anchor().offset(offset).immutable());
        }
        return List.copyOf(edge);
    }
}
