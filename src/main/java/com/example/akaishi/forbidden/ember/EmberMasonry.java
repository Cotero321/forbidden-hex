package com.example.akaishi.forbidden.ember;

import com.example.akaishi.block.AkaishiBlockRegistrar;
import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.ToolActions;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public final class EmberMasonry {
    private static final List<RegistrySupplier<Block>> ALL = new ArrayList<>();
    public static RegistrySupplier<Block> CRUST, BRECCIA, TUFF, VEIN, SINTER, DEEP;
    public static RegistrySupplier<Block> AMBER_GLOWSTONE, JADE_GLOWSTONE, VIOLET_GLOWSTONE;
    public static RegistrySupplier<Block> BRICKS, STAIRS, SLAB, WALL, ERODED, CARVED, BEAM, MARKER;
    private static RegistrySupplier<Item> pattern;
    public static RegistrySupplier<Block> HOIST;
    public static RegistrySupplier<Block> GLASS, SALT, CLAY, SULFUR;

    private EmberMasonry() {}

    public static void register() {
        var manager = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID);
        var blocks = manager.get(Registries.BLOCK);
        GLASS = add(blocks, "volcanic_glass", () -> new GlassBlock(BlockBehaviour.Properties.copy(Blocks.GLASS).strength(1.2F)));
        SALT = rock(blocks, "ember_salt", Blocks.CALCITE);
        CLAY = add(blocks, "ash_clay", () -> new Block(BlockBehaviour.Properties.copy(Blocks.CLAY)));
        SULFUR = rock(blocks, "core_sulfur", Blocks.AMETHYST_BLOCK);
        CRUST = rock(blocks, "scorched_crust", Blocks.BASALT);
        BRECCIA = rock(blocks, "fault_breccia", Blocks.ANDESITE);
        TUFF = rock(blocks, "ash_tuff", Blocks.TUFF);
        VEIN = rock(blocks, "red_veinstone", Blocks.RED_TERRACOTTA);
        SINTER = rock(blocks, "ember_sinter", Blocks.BLACKSTONE);
        DEEP = rock(blocks, "deep_cinderstone", Blocks.DEEPSLATE);
        AMBER_GLOWSTONE = luminousRock(blocks, "amber_glowstone", 10);
        JADE_GLOWSTONE = luminousRock(blocks, "jade_glowstone", 9);
        VIOLET_GLOWSTONE = luminousRock(blocks, "violet_glowstone", 11);
        BRICKS = add(blocks, "deep_cinder_bricks", Bricks::new);
        STAIRS = add(blocks, "deep_cinder_bricks_stairs", () ->
                new StairBlock(() -> BRICKS.get().defaultBlockState(), stone()));
        SLAB = add(blocks, "deep_cinder_bricks_slab", () -> new SlabBlock(stone()));
        WALL = add(blocks, "deep_cinder_bricks_wall", () -> new WallBlock(stone().forceSolidOn()));
        ERODED = rock(blocks, "waterworn_bricks", Blocks.DEEPSLATE_BRICKS);
        CARVED = rock(blocks, "harbor_bricks", Blocks.DEEPSLATE_BRICKS);
        BEAM = add(blocks, "hoist_beam", () -> new RotatedPillarBlock(BlockBehaviour.Properties.copy(Blocks.WARPED_STEM)));
        HOIST = add(blocks, "mine_hoist", MineHoistBlock::new);
        MARKER = add(blocks, "waystone", WaystoneBlock::new);
        pattern = manager.get(Registries.ITEM).register(new ResourceLocation(AkaishiForbiddenMod.MOD_ID, "harbor_pattern"),
                () -> new Item(new Item.Properties().stacksTo(1)));
    }

    public static BlockState waystone(Direction heading, boolean returning) {
        return MARKER.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, heading)
                .setValue(WaystoneBlock.RETURN, returning);
    }

    public static void addCreativeItems(CreativeModeTab.Output output) {
        ALL.forEach(entry -> output.accept(entry.get()));
        output.accept(pattern.get());
        output.accept(EmberMineralContent.RESIN.get());
        output.accept(EmberMineralContent.ALLOY_SCRAP.get());
        output.accept(EmberMineralContent.CRYSTAL_CLUSTER.get());
        output.accept(EmberMineralContent.MOLTEN_NODULE.get());
    }

    private static BlockBehaviour.Properties stone() {
        return BlockBehaviour.Properties.copy(Blocks.DEEPSLATE_BRICKS).requiresCorrectToolForDrops();
    }

    private static RegistrySupplier<Block> rock(Registrar<Block> blocks, String id, Block base) {
        return add(blocks, id, () -> new Block(BlockBehaviour.Properties.copy(base).requiresCorrectToolForDrops()));
    }

    private static RegistrySupplier<Block> luminousRock(Registrar<Block> blocks, String id, int light) {
        return add(blocks, id, () -> new Block(BlockBehaviour.Properties.copy(Blocks.TUFF)
                .requiresCorrectToolForDrops().lightLevel(state -> light)));
    }

    private static RegistrySupplier<Block> add(Registrar<Block> blocks, String id, Supplier<Block> factory) {
        var entry = AkaishiBlockRegistrar.registerMachineBlock(blocks, id, factory);
        ALL.add(entry);
        return entry;
    }

    private static final class Bricks extends Block {
        private static final BooleanProperty SOAKED = BooleanProperty.create("soaked");

        Bricks() {
            super(stone());
            registerDefaultState(defaultBlockState().setValue(SOAKED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(SOAKED);
        }

        private boolean wet(Level level, BlockPos pos) {
            for (Direction dir : Direction.values()) {
                if (UpperFluidContent.isSinkingWater(level.getFluidState(pos.relative(dir)))) return true;
            }
            return false;
        }

        @Override
        public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
            if (!level.isClientSide && !old.is(this) && wet(level, pos)) level.scheduleTick(pos, this, 200);
        }

        @Override
        public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
            if (!level.isClientSide && !state.getValue(SOAKED) && wet(level, pos)) level.scheduleTick(pos, this, 200);
        }

        @Override
        public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            if (wet(level, pos)) level.setBlock(pos, state.setValue(SOAKED, true), 2);
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                     InteractionHand hand, BlockHitResult hit) {
            var stack = player.getItemInHand(hand);
            boolean carve = stack.is(pattern.get());
            if (!player.mayBuild() || !(carve || state.getValue(SOAKED) && stack.canPerformAction(ToolActions.PICKAXE_DIG)))
                return InteractionResult.PASS;
            if (!level.isClientSide && level.setBlockAndUpdate(pos, (carve ? CARVED : ERODED).get().defaultBlockState())) {
                if (!carve) stack.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
                level.levelEvent(2001, pos, Block.getId(state));
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
