package com.example.akaishi.forbidden.nether.survival;

import net.minecraft.core.BlockPos;
import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.ember.EmberMasonry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

class WildUpperCropBlock extends BushBlock {
    private final UpperFarmContent.CropKind kind;
    private static final TagKey<Block> TERRAIN = BlockTags.create(new ResourceLocation(AkaishiMod.MOD_ID, "nether_terrain"));

    WildUpperCropBlock(UpperFarmContent.CropKind kind) {
        super(BlockBehaviour.Properties.copy(Blocks.FERN)
                .lightLevel(state -> kind == UpperFarmContent.CropKind.FRUIT ? 4 : 0));
        this.kind = kind;
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        var soil = level.getBlockState(pos.below());
        if (soil.is(TERRAIN)) return true;
        if (kind != UpperFarmContent.CropKind.POTATO || !soil.is(EmberMasonry.BRECCIA.get())) return false;
        return level instanceof Level world ? world.dimension() == EmberGate.EMBER
                : level instanceof ServerLevelAccessor region && region.getLevel().dimension() == EmberGate.EMBER;
    }
}
