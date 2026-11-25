package com.example.akaishi.forbidden.nether;

import com.example.akaishi.block.AkaishiBlockRegistrar;
import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.minecraft.world.level.material.MapColor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * P1 upper-nether building family (design catalog D01-D12 plus the derived stairs/slabs/walls list).
 * Stone pieces mirror their parent's property group (stone 1.5 / hard_stone 2.5 / scree 3.0, resistance 6,
 * correct tool required); duskroot pieces copy the vanilla oak behaviour and keep the planks' flammability.
 */
public final class NetherBuildingBlocks {
    public static RegistrySupplier<Block> CINDER_BRICKS, CRACKED_CINDER_BRICKS, CHISELED_CINDERSTONE, POLISHED_CINDERSTONE,
            PALE_SOUL_BRICKS, CHISELED_PALE_SOULSTONE, POLISHED_OBSIDIAN_SCREE,
            DUSKROOT_STAIRS, DUSKROOT_SLAB, DUSKROOT_DOOR, DUSKROOT_TRAPDOOR, DUSKROOT_FENCE, DUSKROOT_FENCE_GATE;
    private static final List<RegistrySupplier<Block>> ALL = new ArrayList<>();

    private NetherBuildingBlocks() { }

    public static void register() {
        Registrar<Block> blocks = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.BLOCK);
        CINDER_BRICKS = add(blocks, "cinder_bricks", () -> new Block(stone(1.5F, MapColor.STONE)));
        CRACKED_CINDER_BRICKS = add(blocks, "cracked_cinder_bricks", () -> new Block(stone(1.5F, MapColor.STONE)));
        CHISELED_CINDERSTONE = add(blocks, "chiseled_cinderstone", () -> new Block(stone(1.5F, MapColor.STONE)));
        POLISHED_CINDERSTONE = add(blocks, "polished_cinderstone", () -> new Block(stone(1.5F, MapColor.STONE)));
        PALE_SOUL_BRICKS = add(blocks, "pale_soul_bricks", () -> new Block(stone(2.5F, MapColor.COLOR_LIGHT_GRAY)));
        CHISELED_PALE_SOULSTONE = add(blocks, "chiseled_pale_soulstone", () -> new Block(stone(2.5F, MapColor.COLOR_LIGHT_GRAY)));
        POLISHED_OBSIDIAN_SCREE = add(blocks, "polished_obsidian_scree", () -> new Block(stone(3F, MapColor.TERRACOTTA_PURPLE)));

        family(blocks, "cinderstone", NetherTerrainBlocks.CINDERSTONE, 1.5F, MapColor.STONE);
        family(blocks, "banded_cinderstone", NetherTerrainBlocks.BANDED_CINDERSTONE, 1.5F, MapColor.STONE);
        family(blocks, "cinder_bricks", CINDER_BRICKS, 1.5F, MapColor.STONE);
        family(blocks, "polished_cinderstone", POLISHED_CINDERSTONE, 1.5F, MapColor.STONE);
        family(blocks, "pale_soulstone", NetherTerrainBlocks.PALE_SOULSTONE, 2.5F, MapColor.COLOR_LIGHT_GRAY);
        family(blocks, "pale_soul_bricks", PALE_SOUL_BRICKS, 2.5F, MapColor.COLOR_LIGHT_GRAY);
        family(blocks, "polished_obsidian_scree", POLISHED_OBSIDIAN_SCREE, 3F, MapColor.TERRACOTTA_PURPLE);

        DUSKROOT_STAIRS = add(blocks, "duskroot_stairs", () -> new StairBlock(
                () -> NetherVegetation.DUSKROOT_PLANKS.get().defaultBlockState(), BlockBehaviour.Properties.copy(Blocks.OAK_STAIRS)) {
            @Override public int getFlammability(BlockState s, BlockGetter l, BlockPos p, Direction f) { return 20; }
            @Override public int getFireSpreadSpeed(BlockState s, BlockGetter l, BlockPos p, Direction f) { return 5; }
        });
        DUSKROOT_SLAB = add(blocks, "duskroot_slab", () -> new SlabBlock(BlockBehaviour.Properties.copy(Blocks.OAK_SLAB)) {
            @Override public int getFlammability(BlockState s, BlockGetter l, BlockPos p, Direction f) { return 20; }
            @Override public int getFireSpreadSpeed(BlockState s, BlockGetter l, BlockPos p, Direction f) { return 5; }
        });
        DUSKROOT_DOOR = ALL_add(AkaishiBlockRegistrar.registerMachineBlock(blocks, "forbidden_hex_duskroot_door",
                () -> new DoorBlock(BlockBehaviour.Properties.copy(Blocks.OAK_DOOR), BlockSetType.OAK), DoubleHighBlockItem::new));
        DUSKROOT_TRAPDOOR = add(blocks, "duskroot_trapdoor",
                () -> new TrapDoorBlock(BlockBehaviour.Properties.copy(Blocks.OAK_TRAPDOOR), BlockSetType.OAK));
        DUSKROOT_FENCE = add(blocks, "duskroot_fence", () -> new FenceBlock(BlockBehaviour.Properties.copy(Blocks.OAK_FENCE)) {
            @Override public int getFlammability(BlockState s, BlockGetter l, BlockPos p, Direction f) { return 20; }
            @Override public int getFireSpreadSpeed(BlockState s, BlockGetter l, BlockPos p, Direction f) { return 5; }
        });
        DUSKROOT_FENCE_GATE = add(blocks, "duskroot_fence_gate",
                () -> new FenceGateBlock(BlockBehaviour.Properties.copy(Blocks.OAK_FENCE_GATE), WoodType.OAK) {
            @Override public int getFlammability(BlockState s, BlockGetter l, BlockPos p, Direction f) { return 20; }
            @Override public int getFireSpreadSpeed(BlockState s, BlockGetter l, BlockPos p, Direction f) { return 5; }
        });
    }

    private static BlockBehaviour.Properties stone(float hardness, MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(hardness, 6F).sound(SoundType.STONE)
                .requiresCorrectToolForDrops();
    }

    private static void family(Registrar<Block> blocks, String name, RegistrySupplier<Block> parent, float hardness, MapColor color) {
        add(blocks, name + "_stairs", () -> new StairBlock(() -> parent.get().defaultBlockState(), stone(hardness, color)));
        add(blocks, name + "_slab", () -> new SlabBlock(stone(hardness, color)));
        add(blocks, name + "_wall", () -> new WallBlock(stone(hardness, color).forceSolidOn()));
    }

    private static RegistrySupplier<Block> add(Registrar<Block> blocks, String name, Supplier<Block> factory) {
        return ALL_add(AkaishiBlockRegistrar.registerMachineBlock(blocks, "forbidden_hex_" + name, factory));
    }

    private static RegistrySupplier<Block> ALL_add(RegistrySupplier<Block> block) {
        ALL.add(block);
        return block;
    }

    public static List<RegistrySupplier<Block>> all() { return List.copyOf(ALL); }

    public static void addCreativeItems(CreativeModeTab.Output output) {
        ALL.forEach(block -> output.accept(block.get()));
    }
}
