package com.example.akaishi.forbidden.nether.vegetation;

import com.example.akaishi.block.AkaishiBlockRegistrar;
import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import dev.architectury.registry.registries.*;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** G11c harvestable vegetation. Existing terrain and herb IDs remain untouched. */
public final class NetherVegetation {
    public static RegistrySupplier<Block> DUSKROOT_LOG, STRIPPED_DUSKROOT_LOG, DUSKROOT_PLANKS,
            DUSKROOT_FOLIAGE, DUSKROOT_SAPLING, ASH_GRASS, SOUL_BELL, SULFUR_BLOOM;
    private static final List<RegistrySupplier<Block>> ALL=new ArrayList<>();
    private NetherVegetation() { }
    public static void register() {
        var blocks=RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.BLOCK);
        STRIPPED_DUSKROOT_LOG=add(blocks,"stripped_duskroot_log",()->new DuskrootLogBlock(BlockBehaviour.Properties.copy(Blocks.STRIPPED_OAK_LOG),true));
        DUSKROOT_LOG=add(blocks,"duskroot_log",()->new DuskrootLogBlock(BlockBehaviour.Properties.copy(Blocks.OAK_LOG)));
        DUSKROOT_PLANKS=add(blocks,"duskroot_planks",()->new DuskrootPlanksBlock(BlockBehaviour.Properties.copy(Blocks.OAK_PLANKS)));
        DUSKROOT_FOLIAGE=add(blocks,"duskroot_foliage",()->new DuskrootLeavesBlock(BlockBehaviour.Properties.copy(Blocks.OAK_LEAVES)));
        DUSKROOT_SAPLING=add(blocks,"duskroot_sapling",()->new DuskrootSaplingBlock(BlockBehaviour.Properties.copy(Blocks.OAK_SAPLING)));
        ASH_GRASS=plant(blocks,"ash_grass",0);
        SOUL_BELL=plant(blocks,"soul_bell",7);
        SULFUR_BLOOM=plant(blocks,"sulfur_bloom",0);
    }
    private static RegistrySupplier<Block> plant(Registrar<Block> blocks,String name,int light) {
        return add(blocks,name,()->new NetherWildPlantBlock(name,BlockBehaviour.Properties.copy(Blocks.FERN).lightLevel(s->light)));
    }
    private static RegistrySupplier<Block> add(Registrar<Block> blocks,String name,java.util.function.Supplier<Block> factory) {
        var block=AkaishiBlockRegistrar.registerMachineBlock(blocks,"forbidden_hex_"+name,factory); ALL.add(block);return block;
    }
    public static List<RegistrySupplier<Block>> all(){return List.copyOf(ALL);}
    public static void addCreativeItems(CreativeModeTab.Output output){ALL.forEach(b->output.accept(b.get()));}
}
