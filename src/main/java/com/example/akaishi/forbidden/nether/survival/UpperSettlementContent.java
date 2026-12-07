package com.example.akaishi.forbidden.nether.survival;

import com.example.akaishi.block.AkaishiBlockRegistrar;
import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BedItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public final class UpperSettlementContent {
    public static RegistrySupplier<Block> EMBER_WOOL_BED;
    private static RegistrySupplier<? extends BlockEntityType<?>> bedEntity;

    private UpperSettlementContent() {}

    public static void register() {
        var blocks = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.BLOCK);
        EMBER_WOOL_BED = AkaishiBlockRegistrar.registerMachineBlock(blocks, "ember_wool_bed",
                EmberWoolBedBlock::new, (block, props) -> new BedItem(block, props.stacksTo(1)));
        bedEntity = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID).get(Registries.BLOCK_ENTITY_TYPE)
                .register(new ResourceLocation(AkaishiForbiddenMod.MOD_ID, "ember_wool_bed"),
                        () -> BlockEntityType.Builder.of(UpperSettlementContent::bedEntity, EMBER_WOOL_BED.get()).build(null));
    }

    static BlockEntity bedEntity(BlockPos pos, BlockState state) {
        return new BlockEntity(bedEntity.get(), pos, state) {};
    }

    public static void addCreativeItems(CreativeModeTab.Output output) {
        output.accept(EMBER_WOOL_BED.get());
    }
}
