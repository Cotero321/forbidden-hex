package com.example.akaishi.forbidden.ember;

import com.example.akaishi.block.AkaishiBlockRegistrar;
import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.GlassBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * <b>烬源王庭（Ember Court）专属建筑与华丽内饰方块套件</b>（20 项）。
 * <p>
 * 视觉体系：冷艳玄黑黑曜 + 暗金鎏边 + 苍灰大理石 + 深绯绒红 + 苍蓝魂焰。
 * 暂仅开放创造模式物品栏获取（位于余烬/下界建筑栏），生存中随王庭结构生成并受 {@code PalaceProtection} 保护。
 */
public final class EmberCourtBlocks {
    private static final List<RegistrySupplier<Block>> ALL = new ArrayList<>();

    // --- 皇家石材与柱式 (10) ---
    public static RegistrySupplier<Block> GILDED_COURT_BRICKS;
    public static RegistrySupplier<Block> GILDED_COURT_BRICKS_STAIRS;
    public static RegistrySupplier<Block> GILDED_COURT_BRICKS_SLAB;
    public static RegistrySupplier<Block> GILDED_COURT_BRICKS_WALL;
    public static RegistrySupplier<Block> CHISELED_COURT_CROWN;
    public static RegistrySupplier<Block> COURT_MARBLE;
    public static RegistrySupplier<Block> COURT_MARBLE_STAIRS;
    public static RegistrySupplier<Block> COURT_MARBLE_SLAB;
    public static RegistrySupplier<Block> FLUTED_COURT_PILLAR;
    public static RegistrySupplier<Block> ROYAL_MOSAIC_FLOOR;

    // --- 彩绘花窗与苍焰地灯 (4) ---
    public static RegistrySupplier<Block> SOUL_STAINED_GLASS;
    public static RegistrySupplier<Block> CRIMSON_STAINED_GLASS;
    public static RegistrySupplier<Block> GILDED_STAINED_GLASS;
    public static RegistrySupplier<Block> SOUL_LATTICE_LAMP;

    // --- 华丽内饰与定制 3D 灯具 (6) ---
    public static RegistrySupplier<Block> ROYAL_CRIMSON_CARPET;
    public static RegistrySupplier<Block> GILDED_BALUSTRADE;
    public static RegistrySupplier<Block> COURT_TAPESTRY;
    public static RegistrySupplier<Block> GILDED_CHANDELIER;
    public static RegistrySupplier<Block> ROYAL_CANDELABRA;
    public static RegistrySupplier<Block> COURT_BRAZIER;

    private EmberCourtBlocks() {
    }

    public static void register() {
        Registrar<Block> blocks = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.BLOCK);

        GILDED_COURT_BRICKS = add(blocks, "gilded_court_bricks", () -> new Block(courtStone(MapColor.COLOR_BLACK)));
        GILDED_COURT_BRICKS_STAIRS = add(blocks, "gilded_court_bricks_stairs",
                () -> new StairBlock(() -> GILDED_COURT_BRICKS.get().defaultBlockState(), courtStone(MapColor.COLOR_BLACK)));
        GILDED_COURT_BRICKS_SLAB = add(blocks, "gilded_court_bricks_slab",
                () -> new SlabBlock(courtStone(MapColor.COLOR_BLACK)));
        GILDED_COURT_BRICKS_WALL = add(blocks, "gilded_court_bricks_wall",
                () -> new WallBlock(courtStone(MapColor.COLOR_BLACK).forceSolidOn()));

        CHISELED_COURT_CROWN = add(blocks, "chiseled_court_crown", () -> new Block(courtStone(MapColor.GOLD)));
        COURT_MARBLE = add(blocks, "court_marble", () -> new Block(marbleStone()));
        COURT_MARBLE_STAIRS = add(blocks, "court_marble_stairs",
                () -> new StairBlock(() -> COURT_MARBLE.get().defaultBlockState(), marbleStone()));
        COURT_MARBLE_SLAB = add(blocks, "court_marble_slab", () -> new SlabBlock(marbleStone()));
        FLUTED_COURT_PILLAR = add(blocks, "fluted_court_pillar", () -> new RotatedPillarBlock(marbleStone()));
        ROYAL_MOSAIC_FLOOR = add(blocks, "royal_mosaic_floor", () -> new Block(courtStone(MapColor.COLOR_GRAY)));

        SOUL_STAINED_GLASS = add(blocks, "soul_stained_glass", () -> new GlassBlock(stainedGlass(MapColor.COLOR_CYAN)));
        CRIMSON_STAINED_GLASS = add(blocks, "crimson_stained_glass", () -> new GlassBlock(stainedGlass(MapColor.CRIMSON_NYLIUM)));
        GILDED_STAINED_GLASS = add(blocks, "gilded_stained_glass", () -> new GlassBlock(stainedGlass(MapColor.GOLD)));
        SOUL_LATTICE_LAMP = add(blocks, "soul_lattice_lamp", () -> new Block(
                courtStone(MapColor.COLOR_CYAN).lightLevel(state -> 15)));

        ROYAL_CRIMSON_CARPET = add(blocks, "royal_crimson_carpet", () -> new CarpetBlock(
                BlockBehaviour.Properties.copy(Blocks.RED_CARPET).mapColor(MapColor.CRIMSON_NYLIUM)));
        GILDED_BALUSTRADE = add(blocks, "gilded_balustrade", () -> new IronBarsBlock(
                BlockBehaviour.Properties.of().mapColor(MapColor.GOLD).strength(3.0F, 9.0F)
                        .sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion()));
        COURT_TAPESTRY = add(blocks, "court_tapestry", CourtTapestryBlock::new);
        GILDED_CHANDELIER = add(blocks, "gilded_chandelier", GildedChandelierBlock::new);
        ROYAL_CANDELABRA = add(blocks, "royal_candelabra", RoyalCandelabraBlock::new);
        COURT_BRAZIER = add(blocks, "court_brazier", CourtBrazierBlock::new);
    }

    public static List<RegistrySupplier<Block>> all() {
        return List.copyOf(ALL);
    }

    public static void addCreativeItems(CreativeModeTab.Output output) {
        ALL.forEach(entry -> output.accept(entry.get()));
    }

    private static BlockBehaviour.Properties courtStone(MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(4.0F, 12.0F)
                .sound(SoundType.DEEPSLATE_BRICKS).requiresCorrectToolForDrops();
    }

    private static BlockBehaviour.Properties marbleStone() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.QUARTZ).strength(2.5F, 8.0F)
                .sound(SoundType.STONE).requiresCorrectToolForDrops();
    }

    private static BlockBehaviour.Properties stainedGlass(MapColor color) {
        return BlockBehaviour.Properties.copy(Blocks.GLASS).mapColor(color)
                .strength(1.5F, 6.0F).lightLevel(state -> 3);
    }

    private static RegistrySupplier<Block> add(Registrar<Block> blocks, String id, Supplier<Block> factory) {
        var entry = AkaishiBlockRegistrar.registerMachineBlock(blocks, id, factory);
        ALL.add(entry);
        return entry;
    }

    // ---------------------------------------------------------------- Custom Interior Blocks

    /** 王庭垂挂织锦：贴墙纵向自动拼接上/中/下三段，无碰撞箱不阻碍战斗走位。 */
    public static final class CourtTapestryBlock extends Block {
        public enum Section implements StringRepresentable {
            SINGLE("single"), TOP("top"), MIDDLE("middle"), BOTTOM("bottom");
            private final String serialized;
            Section(String serialized) { this.serialized = serialized; }
            @Override public String getSerializedName() { return serialized; }
        }

        public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
        public static final EnumProperty<Section> SECTION = EnumProperty.create("section", Section.class);

        private static final VoxelShape NORTH_SHAPE = Block.box(1, 0, 14, 15, 16, 16);
        private static final VoxelShape SOUTH_SHAPE = Block.box(1, 0, 0, 15, 16, 2);
        private static final VoxelShape WEST_SHAPE = Block.box(14, 0, 1, 16, 16, 15);
        private static final VoxelShape EAST_SHAPE = Block.box(0, 0, 1, 2, 16, 15);

        CourtTapestryBlock() {
            super(BlockBehaviour.Properties.of().mapColor(MapColor.CRIMSON_NYLIUM)
                    .strength(0.8F).sound(SoundType.WOOL).noCollission().noOcclusion());
            registerDefaultState(defaultBlockState()
                    .setValue(FACING, Direction.SOUTH)
                    .setValue(SECTION, Section.SINGLE));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, SECTION);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            Direction facing = ctx.getClickedFace().getAxis().isHorizontal()
                    ? ctx.getClickedFace()
                    : ctx.getHorizontalDirection().getOpposite();
            return resolveSection(ctx.getLevel(), ctx.getClickedPos(),
                    defaultBlockState().setValue(FACING, facing));
        }

        @Override
        public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor,
                                      LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
            if (dir.getAxis().isVertical()) {
                return resolveSection(level, pos, state);
            }
            return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
        }

        private BlockState resolveSection(LevelAccessor level, BlockPos pos, BlockState state) {
            Direction facing = state.getValue(FACING);
            BlockState up = level.getBlockState(pos.above());
            BlockState down = level.getBlockState(pos.below());
            boolean hasUp = up.is(this) && up.getValue(FACING) == facing;
            boolean hasDown = down.is(this) && down.getValue(FACING) == facing;
            Section sec = hasUp && hasDown ? Section.MIDDLE
                    : hasUp ? Section.BOTTOM
                    : hasDown ? Section.TOP
                    : Section.SINGLE;
            return state.setValue(SECTION, sec);
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return switch (state.getValue(FACING)) {
                case NORTH -> NORTH_SHAPE;
                case WEST -> WEST_SHAPE;
                case EAST -> EAST_SHAPE;
                default -> SOUTH_SHAPE;
            };
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rot) {
            return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            return state.rotate(mirror.getRotation(state.getValue(FACING)));
        }
    }

    /** 皇家鎏金苍焰吊灯：悬吊于穹顶铁链末端，发光 15 并散发微弱苍蓝魂焰粒子。 */
    public static final class GildedChandelierBlock extends Block {
        private static final VoxelShape SHAPE = Shapes.or(
                Block.box(6, 11, 6, 10, 16, 10),
                Block.box(2, 5, 2, 14, 11, 14),
                Block.box(5, 2, 5, 11, 5, 11));

        GildedChandelierBlock() {
            super(BlockBehaviour.Properties.of().mapColor(MapColor.GOLD)
                    .strength(3.0F, 9.0F).sound(SoundType.METAL)
                    .lightLevel(state -> 15).noOcclusion().requiresCorrectToolForDrops());
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return SHAPE;
        }

        @Override
        public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
            if (random.nextInt(3) == 0) {
                double dx = (random.nextBoolean() ? 1 : -1) * 0.32;
                double dz = (random.nextBoolean() ? 1 : -1) * 0.32;
                level.addParticle(ParticleTypes.SOUL_FIRE_FLAME,
                        pos.getX() + 0.5 + dx, pos.getY() + 0.68, pos.getZ() + 0.5 + dz,
                        0.0, 0.008, 0.0);
            }
        }
    }

    /** 鎏金多臂烛台：落地式三叉鎏金苍焰烛台，发光 14。 */
    public static final class RoyalCandelabraBlock extends Block {
        private static final VoxelShape SHAPE = Shapes.or(
                Block.box(4, 0, 4, 12, 3, 12),
                Block.box(6, 3, 6, 10, 11, 10),
                Block.box(2, 10, 5, 14, 16, 11));

        RoyalCandelabraBlock() {
            super(BlockBehaviour.Properties.of().mapColor(MapColor.GOLD)
                    .strength(2.5F, 8.0F).sound(SoundType.METAL)
                    .lightLevel(state -> 14).noOcclusion().requiresCorrectToolForDrops());
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return SHAPE;
        }

        @Override
        public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
            if (random.nextInt(2) == 0) {
                double offset = (random.nextInt(3) - 1) * 0.28;
                level.addParticle(ParticleTypes.SOUL_FIRE_FLAME,
                        pos.getX() + 0.5 + offset, pos.getY() + 0.98, pos.getZ() + 0.5,
                        0.0, 0.006, 0.0);
            }
        }
    }

    /** 王庭苍焰巨盆：仪仗与王座台专用黑曜鎏金大盆，发光 15 并升起冷蓝魂焰。 */
    public static final class CourtBrazierBlock extends Block {
        private static final VoxelShape SHAPE = Shapes.or(
                Block.box(2, 0, 2, 14, 4, 14),
                Block.box(1, 4, 1, 15, 12, 15));

        CourtBrazierBlock() {
            super(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(4.0F, 12.0F).sound(SoundType.METAL)
                    .lightLevel(state -> 15).noOcclusion().requiresCorrectToolForDrops());
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return SHAPE;
        }

        @Override
        public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
            double x = pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.5;
            double z = pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.5;
            level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, x, pos.getY() + 0.85, z, 0.0, 0.015, 0.0);
            if (random.nextInt(3) == 0) {
                level.addParticle(ParticleTypes.SMOKE, x, pos.getY() + 0.95, z, 0.0, 0.02, 0.0);
            }
        }
    }
}
