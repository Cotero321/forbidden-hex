package com.example.akaishi.forbidden.ember;

import com.example.akaishi.forbidden.nether.survival.UpperMiningContent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** A pair of floor plates in a survey shaft. The entire shaft lies in one loaded chunk. */
final class MineHoistBlock extends Block {
    private static final BooleanProperty READY = BlockStateProperties.LIT;
    private static final int COST = 4;

    MineHoistBlock() {
        super(Properties.copy(Blocks.IRON_BLOCK).lightLevel(s -> s.getValue(READY) ? 8 : 0));
        registerDefaultState(defaultBlockState().setValue(READY, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(READY);
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                            InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer rider)) return InteractionResult.SUCCESS;
        if (rider.isSpectator() || !rider.isAlive()) return InteractionResult.FAIL;
        int bottom = pos.getY() == -147 ? -180 : -147;
        BlockPos other = pos.atY(bottom);
        BlockState peer = level.getBlockState(other);
        if (level.dimension() != EmberGate.EMBER || (pos.getY() != -147 && pos.getY() != -180)
                || !peer.is(this)) return notice(rider, "missing");
        if (!state.getValue(READY) || !peer.getValue(READY)) {
            var stack = rider.getMainHandItem();
            boolean salvage = stack.is(EmberMineralContent.ALLOY_SCRAP.get());
            int cost = salvage ? 1 : COST;
            if (!rider.mayBuild() || !level.mayInteract(rider, pos) || !level.mayInteract(rider, other)
                    || (!salvage && !stack.is(UpperMiningContent.EMBER_IRON_INGOT.get())) || stack.getCount() < cost)
                return notice(rider, "repair", COST);
            if (!repair(level, pos, state, other, peer)) return notice(rider, "missing");
            if (!rider.getAbilities().instabuild) stack.shrink(cost);
            return notice(rider, "ready");
        }
        if (!rider.getMainHandItem().isEmpty() || !rider.blockPosition().equals(pos.above())
                || !rider.onGround() || rider.isPassenger() || rider.isVehicle()) return notice(rider, "stand");
        for (int y = -179; y < -147; y++) {
            BlockPos shaft = pos.atY(y);
            if (!level.isEmptyBlock(shaft)) return notice(rider, "blocked");
        }
        Vec3 end = Vec3.atBottomCenterOf(other.above());
        // A crouching rider must still be able to stand up at the destination.
        var clearance = rider.getDimensions(Pose.STANDING).makeBoundingBox(end);
        if (!rider.serverLevel().areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(other))
                || !level.getWorldBorder().isWithinBounds(clearance) || !level.noCollision(rider, clearance)
                || level.containsAnyLiquid(clearance) || !level.isEmptyBlock(other.above())
                || !level.isEmptyBlock(other.above(2))
                || !level.getEntitiesOfClass(LivingEntity.class, clearance,
                        e -> e != rider && e.isAlive() && !e.isSpectator()).isEmpty())
            return notice(rider, "blocked");
        rider.teleportTo(end.x, end.y, end.z);
        rider.setDeltaMovement(Vec3.ZERO);
        rider.hurtMarked = true;
        rider.fallDistance = 0;
        return InteractionResult.CONSUME;
    }

    private static boolean repair(Level level, BlockPos pos, BlockState state, BlockPos other, BlockState peer) {
        BlockState local = state.setValue(READY, true);
        BlockState remote = peer.setValue(READY, true);
        if (level.getBlockState(pos) != state || level.getBlockState(other) != peer) return false;
        boolean wroteLocal = false, wroteRemote = false, complete = false;
        try {
            if (state != local) {
                wroteLocal = level.setBlockAndUpdate(pos, local);
                if (!wroteLocal) return false;
            }
            // Neighbor callbacks may have changed either endpoint.
            if (level.getBlockState(other) != peer) return false;
            if (peer != remote) {
                wroteRemote = level.setBlockAndUpdate(other, remote);
                if (!wroteRemote) return false;
            }
            complete = level.getBlockState(pos) == local && level.getBlockState(other) == remote;
            return complete;
        } finally {
            if (!complete) {
                if (wroteRemote && level.getBlockState(other) == remote) level.setBlockAndUpdate(other, peer);
                if (wroteLocal && level.getBlockState(pos) == local) level.setBlockAndUpdate(pos, state);
            }
        }
    }

    private static InteractionResult notice(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("message.forbidden_hex.hoist." + key, args), true);
        return InteractionResult.CONSUME;
    }
}
