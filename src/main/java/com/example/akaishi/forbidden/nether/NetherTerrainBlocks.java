package com.example.akaishi.forbidden.nether;

import com.example.akaishi.block.AkaishiBlockRegistrar;
import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.ember.EmberConstruction;
import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.ArrayList;
import java.util.List;

/** G06 full terrain blocks. Thin ash, plants, crafting families and currency are later content stages. */
public final class NetherTerrainBlocks {
    public static RegistrySupplier<Block> ASH_SOIL, ASHEN_TURF, PACKED_ASH, CINDER_SAND, CINDERSTONE,
            BANDED_CINDERSTONE, POROUS_CINDERSTONE, SULFUR_CRUST, SOUL_SILT, PALE_SOULSTONE, OBSIDIAN_SCREE;
    /** Batch 2a nether-hosted ores. Kept out of ALL: the G06 surface test requires every ALL block to surface. */
    public static RegistrySupplier<Block> NETHER_SULFUR_ORE, QUARTZ_CINDERSTONE;
    /** Batch 2b stone with bone inclusions; registered via ore() so it also stays out of ALL (not a surface block). */
    public static RegistrySupplier<Block> FOSSIL_CINDERSTONE;
    private static final List<RegistrySupplier<Block>> ORES = new ArrayList<>();
    private static final List<RegistrySupplier<Block>> ALL = new ArrayList<>();

    private NetherTerrainBlocks() { }

    public static void register() {
        Registrar<Block> blocks = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.BLOCK);
        ASH_SOIL = add(blocks, "ash_soil", () -> new Pasture(MapColor.TERRACOTTA_BROWN));
        ASHEN_TURF = add(blocks, "ashen_turf", () -> new Pasture(MapColor.COLOR_GRAY));
        PACKED_ASH = earth(blocks, "packed_ash", MapColor.COLOR_GRAY);
        CINDER_SAND = add(blocks, "cinder_sand", () -> new FallingBlock(BlockBehaviour.Properties.of()
                .mapColor(MapColor.TERRACOTTA_ORANGE).strength(.5F).sound(SoundType.SAND)));
        CINDERSTONE = stone(blocks, "cinderstone", 1.5F, MapColor.STONE);
        BANDED_CINDERSTONE = stone(blocks, "banded_cinderstone", 1.5F, MapColor.STONE);
        POROUS_CINDERSTONE = stone(blocks, "porous_cinderstone", 1.5F, MapColor.STONE);
        SULFUR_CRUST = stone(blocks, "sulfur_crust", 1.5F, MapColor.TERRACOTTA_YELLOW);
        SOUL_SILT = earth(blocks, "soul_silt", MapColor.TERRACOTTA_CYAN);
        PALE_SOULSTONE = stone(blocks, "pale_soulstone", 2.5F, MapColor.COLOR_LIGHT_GRAY);
        OBSIDIAN_SCREE = stone(blocks, "obsidian_scree", 3F, MapColor.TERRACOTTA_PURPLE);
        NETHER_SULFUR_ORE = ore(blocks, "nether_sulfur_ore", () -> new Block(oreProperties()));
        QUARTZ_CINDERSTONE = ore(blocks, "quartz_cinderstone", () -> new DropExperienceBlock(oreProperties(), UniformInt.of(2, 5)));
        FOSSIL_CINDERSTONE = ore(blocks, "fossil_cinderstone", () -> new Block(BlockBehaviour.Properties.of()
                .mapColor(MapColor.STONE).strength(1.5F, 6F).sound(SoundType.STONE).requiresCorrectToolForDrops()));
    }

    private static RegistrySupplier<Block> earth(Registrar<Block> blocks, String name, MapColor color) {
        return add(blocks, name, () -> new Block(earthProperties(color)));
    }

    private static BlockBehaviour.Properties earthProperties(MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(.6F, .6F).sound(SoundType.GRAVEL);
    }

    /** Only grazed cells receive a scheduled tick. No random ticking across the entire biome. */
    public static final class Pasture extends Block {
        private Pasture(MapColor color) { super(earthProperties(color)); }

        @Override public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            if (level.dimension() != EmberGate.EMBER || !level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING))
                return;
            BlockPos plant = pos.above();
            if (!level.isEmptyBlock(plant) || !level.getWorldBorder().isWithinBounds(plant)
                    || level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) != plant.getY()
                    || EmberConstruction.nearby(level, plant)) return;
            BlockState grass = NetherVegetation.ASH_GRASS.get().defaultBlockState();
            if (grass.canSurvive(level, plant)) level.setBlockAndUpdate(plant, grass);
        }
    }

    private static RegistrySupplier<Block> stone(Registrar<Block> blocks, String name, float hardness, MapColor color) {
        return add(blocks, name, () -> new Block(BlockBehaviour.Properties.of()
                .mapColor(color).strength(hardness, 6F).sound(SoundType.STONE).requiresCorrectToolForDrops()));
    }

    private static RegistrySupplier<Block> add(Registrar<Block> blocks, String name, java.util.function.Supplier<Block> factory) {
        var block = AkaishiBlockRegistrar.registerMachineBlock(blocks, "forbidden_hex_" + name, factory);
        ALL.add(block);
        return block;
    }

    private static BlockBehaviour.Properties oreProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(3F, 3F)
                .sound(SoundType.NETHER_ORE).requiresCorrectToolForDrops();
    }

    private static RegistrySupplier<Block> ore(Registrar<Block> blocks, String name, java.util.function.Supplier<Block> factory) {
        var block = AkaishiBlockRegistrar.registerMachineBlock(blocks, "forbidden_hex_" + name, factory);
        ORES.add(block);
        return block;
    }

    public static List<RegistrySupplier<Block>> all() { return List.copyOf(ALL); }
    public static List<RegistrySupplier<Block>> ores() { return List.copyOf(ORES); }
}
