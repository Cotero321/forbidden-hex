package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.ember.EmberMineralContent;
import com.example.akaishi.forbidden.ember.EmberMasonry;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import net.minecraftforge.event.furnace.FurnaceFuelBurnTimeEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class NetherVegetationFuel {
    private NetherVegetationFuel() { }
    @SubscribeEvent public static void burnTime(FurnaceFuelBurnTimeEvent event) {
        var stack = event.getItemStack();
        if (stack.is(EmberMineralContent.MOLTEN_NODULE.get())) event.setBurnTime(6400);
        else if (stack.is(EmberMasonry.SULFUR.get().asItem())) event.setBurnTime(2400);
        if (stack.is(NetherVegetation.DUSKROOT_LOG.get().asItem())
                || stack.is(NetherVegetation.STRIPPED_DUSKROOT_LOG.get().asItem())
                || stack.is(NetherVegetation.DUSKROOT_PLANKS.get().asItem())) event.setBurnTime(300);
        else if (stack.is(NetherVegetation.DUSKROOT_SAPLING.get().asItem())) event.setBurnTime(100);
    }
}
