package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.nether.worldgen.T1PassageStructure;
import net.minecraft.core.registries.Registries;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Predicted protected pieces depend on templates, so /reload must invalidate their bounded survey cache. */
@Mod.EventBusSubscriber(modid=AkaishiForbiddenMod.MOD_ID)
public final class NetherPassageReload {
    private NetherPassageReload() { }
    @SubscribeEvent public static void synchronizedData(OnDatapackSyncEvent event){
        if(event.getPlayer()!=null)return;
        event.getPlayerList().getServer().registryAccess().registryOrThrow(Registries.STRUCTURE).forEach(s->{
            if(s instanceof T1PassageStructure passage)passage.clearSurveyCache();
        });
    }
}
