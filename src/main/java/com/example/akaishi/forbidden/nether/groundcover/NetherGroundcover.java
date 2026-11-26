package com.example.akaishi.forbidden.nether.groundcover;

import com.example.akaishi.block.AkaishiBlockRegistrar;
import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/** G11d decoration only: no crop, bonemeal, fuel, food or random-tick production. */
public final class NetherGroundcover {
    public static RegistrySupplier<Block> THIN_ASH_LAYER, SCREE_RUBBLE, DARK_CRUST_LICHEN, DRY_GRASS_TUFT;
    private static final List<RegistrySupplier<Block>> ALL = new ArrayList<>();

    private NetherGroundcover() { }

    public static void register() {
        Registrar<Block> blocks = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.BLOCK);
        THIN_ASH_LAYER = add(blocks, "thin_ash_layer", GroundcoverBlock.Kind.ASH,
                BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(.1F).sound(SoundType.SAND).noOcclusion());
        SCREE_RUBBLE = add(blocks, "scree_rubble", GroundcoverBlock.Kind.RUBBLE,
                BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_PURPLE).strength(.5F).sound(SoundType.STONE).noOcclusion());
        DARK_CRUST_LICHEN = add(blocks, "dark_crust_lichen", GroundcoverBlock.Kind.LICHEN,
                BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(0F).sound(SoundType.MOSS).noCollission().noOcclusion());
        DRY_GRASS_TUFT = add(blocks, "dry_grass_tuft", GroundcoverBlock.Kind.GRASS,
                BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_BROWN).strength(0F).sound(SoundType.GRASS).noCollission().noOcclusion());
    }

    private static RegistrySupplier<Block> add(Registrar<Block> blocks, String name, GroundcoverBlock.Kind kind,
                                                BlockBehaviour.Properties properties) {
        var block = AkaishiBlockRegistrar.registerMachineBlock(blocks, "forbidden_hex_" + name,
                () -> kind == GroundcoverBlock.Kind.ASH ? new AshLayerBlock(properties) : new GroundcoverBlock(kind, properties));
        ALL.add(block);
        return block;
    }

    public static List<RegistrySupplier<Block>> all() { return List.copyOf(ALL); }
    public static void addCreativeItems(CreativeModeTab.Output output) { ALL.forEach(b -> output.accept(b.get())); }
}
