package com.example.akaishi.forbidden.nether.survival;

import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.event.ForgeEventFactory;

import java.util.Optional;

public final class EmberWoolBedBlock extends BedBlock {
    public EmberWoolBedBlock() {
        super(DyeColor.BROWN, BlockBehaviour.Properties.copy(Blocks.BROWN_BED));
    }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return UpperSettlementContent.bedEntity(pos,state);
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                           InteractionHand hand, BlockHitResult hit) {
        if (!level.dimension().equals(Level.NETHER)) return super.use(state, level, pos, player, hand, hit);
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer sleeper)) return InteractionResult.SUCCESS;
        if (!NetherSurvivalRules.isUpperHabitat(server.dimension(), server.getChunkSource().getGenerator(), pos.getY()))
            return super.use(state, level, pos, player, hand, hit);
        BlockPos head = state.getValue(PART) == BedPart.HEAD ? pos : pos.relative(state.getValue(FACING));
        BlockState headState = level.getBlockState(head);
        if (!headState.is(this) || headState.getValue(PART) != BedPart.HEAD) return InteractionResult.CONSUME;
        var veto = ForgeEventFactory.onPlayerSleepInBed(player, Optional.of(head));
        if (veto != null) {
            if (veto.getMessage() != null) player.displayClientMessage(veto.getMessage(), true);
            return InteractionResult.CONSUME;
        }
        String reason = null;
        if (headState.getValue(OCCUPIED)) reason = "block.minecraft.bed.occupied";
        else if (!UpperSettlementClock.isNight(server)) reason = "block.minecraft.bed.no_sleep";
        else if (head.distToCenterSqr(player.position()) > 16) reason = "block.minecraft.bed.too_far_away";
        else if (!level.getBlockState(head.above()).getCollisionShape(level, head.above()).isEmpty())
            reason = "block.minecraft.bed.obstructed";
        else if (!player.isCreative() && !server.getEntitiesOfClass(Monster.class, new AABB(head).inflate(8,5,8),
                monster -> monster.isPreventingPlayerRest(player)).isEmpty()) reason = "block.minecraft.bed.not_safe";
        if (reason != null) player.displayClientMessage(Component.translatable(reason), true);
        else if (player.isAlive() && !player.isSleeping()) {
            sleeper.startSleeping(head);
            sleeper.awardStat(Stats.SLEEP_IN_BED);
            server.updateSleepingPlayerList();
        }
        return InteractionResult.CONSUME;
    }
}
