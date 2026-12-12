package com.example.akaishi.forbidden.nether.survival;

import com.example.akaishi.forbidden.ember.EmberMasonry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class HeartcapBlock extends Block {
    private static final IntegerProperty AGE = BlockStateProperties.AGE_3;
    private static final BooleanProperty INFESTED = BooleanProperty.create("infested");
    private static final VoxelShape[] SHAPES = {
            box(5,0,5,11,4,11), box(4,0,4,12,6,12),
            box(3,0,3,13,8,13), box(1,0,1,15,11,15)
    };

    HeartcapBlock() {
        super(Properties.copy(Blocks.BROWN_MUSHROOM).noCollission().randomTicks()
                .lightLevel(s -> s.getValue(INFESTED) ? 2 : 1 + 3*s.getValue(AGE)));
        registerDefaultState(defaultBlockState().setValue(AGE,0).setValue(INFESTED,false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AGE, INFESTED);
    }

    public BlockState wild(boolean infested) {
        return defaultBlockState().setValue(AGE,3).setValue(INFESTED,infested);
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(AGE)];
    }

    @Override public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        var soil = level.getBlockState(pos.below());
        return soil.is(UpperFarmContent.FARMLAND.get()) || soil.is(Blocks.RED_MUSHROOM_BLOCK)
                || soil.is(Blocks.WARPED_NYLIUM) || soil.is(Blocks.MUSHROOM_STEM);
    }

    @Override public BlockState updateShape(BlockState state, Direction face, BlockState neighbor,
                                             LevelAccessor level, BlockPos pos, BlockPos adjacent) {
        return face == Direction.DOWN && !canSurvive(state,level,pos) ? Blocks.AIR.defaultBlockState() : state;
    }

    @Override public boolean isRandomlyTicking(BlockState state) {
        return state.getValue(INFESTED) || state.getValue(AGE)<3;
    }

    @Override public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(INFESTED)) {
            if (random.nextInt(3)!=0 || !level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return;
            var next = pos.relative(Direction.Plane.HORIZONTAL.getRandomDirection(random));
            if (!level.hasChunkAt(next)) return;
            var host = level.getBlockState(next);
            if (host.is(this) && !host.getValue(INFESTED))
                level.setBlockAndUpdate(next,host.setValue(INFESTED,true));
            return;
        }
        if (state.getValue(AGE)>=3 || level.getBrightness(LightLayer.SKY,pos)>8) return;
        var soil = level.getBlockState(pos.below());
        boolean irrigated = soil.is(UpperFarmContent.FARMLAND.get()) && soil.getValue(FarmBlock.MOISTURE)>0;
        if (random.nextInt(irrigated ? 2 : 4)==0) level.setBlockAndUpdate(pos,state.cycle(AGE));
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                            InteractionHand hand, BlockHitResult hit) {
        var held = player.getItemInHand(hand);
        boolean infected = state.getValue(INFESTED);
        boolean salt = held.is(EmberMasonry.SALT.get().asItem());
        if (!held.isEmpty() && !(infected && salt)) return InteractionResult.PASS;
        if (!infected && state.getValue(AGE)<3) return InteractionResult.PASS;
        if (!player.mayBuild()) return InteractionResult.PASS;
        if (!level.isClientSide) {
            if (infected && salt) {
                if (level.setBlockAndUpdate(pos,state.setValue(INFESTED,false)) && !player.isCreative()) held.shrink(1);
            } else if (infected) {
                player.displayClientMessage(Component.translatable("message.forbidden_hex.heartcap_parasite"),true);
                if (!player.isCreative()) player.addEffect(new MobEffectInstance(MobEffects.HUNGER,160,1));
            } else if (level.setBlockAndUpdate(pos,state.setValue(AGE,0))) {
                popResource(level,pos,new ItemStack(asItem(),1+level.random.nextInt(2)));
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
