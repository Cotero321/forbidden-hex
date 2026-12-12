package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.ember.EmberGate;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "forbidden_hex", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class EmberGateColors {
    private EmberGateColors() {}

    @SubscribeEvent
    public static void colors(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, index) -> 0xff362b, EmberGate.FIRE.get());
        event.register((state, level, pos, index) -> 0xff4f29, EmberGate.PORTAL.get());
    }
}
