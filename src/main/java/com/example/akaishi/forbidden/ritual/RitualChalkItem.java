package com.example.akaishi.forbidden.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 粉笔：右键地面，把粉笔线放进某个核心的 12 个合法槽位之一。非法位置不放置，因此粉笔本身不需要任何扫描。
 * 对着已有粉笔线使用会原位换色。
 */
public final class RitualChalkItem extends Item {
    private final RitualCategory category;

    public RitualChalkItem(RitualCategory category, Properties properties) {
        super(properties);
        this.category = category;
    }

    public RitualCategory category() {
        return category;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockState clicked = level.getBlockState(context.getClickedPos());
        BlockPos target = clicked.getBlock() instanceof RitualChalkBlock
                ? context.getClickedPos() : context.getClickedPos().relative(context.getClickedFace());
        if (level.isClientSide) return InteractionResult.SUCCESS;
        Player player = context.getPlayer();
        if (player != null && (!level.mayInteract(player, target) || !player.mayBuild())) return InteractionResult.FAIL;

        if (RitualStructure.findCoreForChalk(level, target) == null) {
            if (player != null) player.displayClientMessage(Component.translatable("ritual.forbidden_hex.chalk.invalid_slot"), true);
            return InteractionResult.FAIL;
        }
        BlockState existing = level.getBlockState(target);
        boolean replaceable = existing.isAir() || existing.getBlock() instanceof RitualChalkBlock;
        BlockState chalk = RitualContent.chalkBlock(category).defaultBlockState().setValue(RitualProperties.CATEGORY, category);
        if (!replaceable || !chalk.canSurvive(level, target)) return InteractionResult.FAIL;
        if (existing.getBlock() instanceof RitualChalkBlock && existing.getValue(RitualProperties.CATEGORY) == category) {
            return InteractionResult.CONSUME;
        }
        level.setBlock(target, chalk, 3);
        level.playSound(null, target, SoundEvents.SAND_PLACE, SoundSource.BLOCKS, 0.8F, 1.1F);
        if (player == null || !player.getAbilities().instabuild) context.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }
}
