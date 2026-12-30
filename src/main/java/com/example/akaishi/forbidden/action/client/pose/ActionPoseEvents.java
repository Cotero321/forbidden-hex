package com.example.akaishi.forbidden.action.client.pose;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.client.cue.ActionCueDispatcher;
import com.example.akaishi.forbidden.action.client.cue.ActionCueFeedback;
import com.example.akaishi.forbidden.action.client.render.ActionAnchorSnapshot;
import com.example.akaishi.forbidden.action.client.render.ForgedWeaponWorldFx;
import com.example.akaishi.forbidden.action.net.ActionNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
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
        if (event.getLevel() instanceof ClientLevel level) {
            ActionNetwork.evictClientEntity(event.getEntity());
            if (level == Minecraft.getInstance().level) {
                ForgedWeaponWorldFx.evict(event.getEntity());
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel level
                && (level == lastClientLevel || ActionNetwork.hasClientStateFor(level))) {
            lastClientLevel = null;
            resetClientActionState();
        }
    }

    @SubscribeEvent
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        ActionCueFeedback.applyCamera(event);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != lastClientLevel) {
            // 正常换维在旧世界卸载时清空。新世界首个 END 前可能已收到 StartTracking 补发。
            if (lastClientLevel != null) {
                resetClientActionState();
            }
            lastClientLevel = mc.level;
        }
        if (mc.level != null) {
            ActionNetwork.pruneExpiredMirrors(mc.level.getGameTime());
            ForgedWeaponWorldFx.tick(mc.level);
            ActionCueDispatcher.tick(mc.level);
        }
    }

    public static void onLoggingOut() {
        lastClientLevel = null;
        resetClientActionState();
    }

    /** 切世界/切维度与登出时统一重置全部姿态层、网络镜像、动作锚点快照、统一 Cue 编排与锻造武器世界特效缓存。 */
    public static void resetClientActionState() {
        ActionPosePipeline.resetAll();
        ActionAnchorSnapshot.clear();
        ForgedWeaponWorldFx.clear();
        ActionCueDispatcher.clear();
        ActionCueFeedback.clear();
    }
}
