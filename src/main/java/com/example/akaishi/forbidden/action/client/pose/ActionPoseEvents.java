package com.example.akaishi.forbidden.action.client.pose;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.client.render.ActionAnchorSnapshot;
import com.example.akaishi.forbidden.action.client.render.ForgedWeaponWorldFx;
import com.example.akaishi.forbidden.action.net.ActionNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 动作姿态管线的 Forge 客户端事件挂接。
 */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ActionPoseEvents {
    private static ClientLevel lastClientLevel;

    private ActionPoseEvents() {
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        if (ActionPosePipeline.firstPerson(player, event.getHand(), event.getItemStack(), event.getSwingProgress(),
                event.getEquipProgress(), event.getPartialTick(), event.getPoseStack(), event.getMultiBufferSource(),
                event.getPackedLight())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            ActionNetwork.evictClientEntity(event.getEntity().getId());
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != lastClientLevel) {
            lastClientLevel = mc.level;
            ActionNetwork.clearClientMirrors();
            ForgedWeaponWorldFx.clear();
        }
        if (mc.level != null && (mc.level.getGameTime() & 15L) == 0L) {
            ActionNetwork.pruneExpiredMirrors(mc.level.getGameTime());
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        lastClientLevel = null;
        ActionPosePipeline.resetAll();
        ForgedWeaponWorldFx.clear();
    }
}
