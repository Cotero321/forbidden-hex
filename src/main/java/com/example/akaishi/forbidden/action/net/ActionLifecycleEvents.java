package com.example.akaishi.forbidden.action.net;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.core.ActionController;
import com.example.akaishi.forbidden.action.core.ActionInterruptPolicy;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 动作框架服务端生命周期钩子：
 * <ul>
 *   <li>迟到观察者（{@link PlayerEvent.StartTracking}）活跃快照补发；</li>
 *   <li>玩家控制器每 tick 推进，以及换主手武器（{@code ON_ITEM_SWAP}）、受击（{@code ON_HURT}）自动打断；</li>
 *   <li>死亡、跨维度、Clone、登出与停服时强制取消并清理，防止跨维度或重登残留攻击态。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ActionLifecycleEvents {
    private ActionLifecycleEvents() {
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer) {
            ActionNetwork.syncAllToPlayer(viewer, event.getTarget());
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer serverPlayer) {
            ActionNetwork.tickServerPlayer(serverPlayer);
        }
    }

    @SubscribeEvent
    public static void onEquipmentChange(LivingEquipmentChangeEvent event) {
        if (event.getEntity().level().isClientSide || event.getSlot() != EquipmentSlot.MAINHAND) {
            return;
        }
        if (ItemStack.isSameItem(event.getFrom(), event.getTo())) {
            return;
        }
        ActionController controller = ActionNetwork.peekServerController(event.getEntity());
        if (controller != null) {
            controller.interruptBy(ActionInterruptPolicy.ON_ITEM_SWAP);
        }
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide || event.getAmount() <= 0f) {
            return;
        }
        ActionController controller = ActionNetwork.peekServerController(event.getEntity());
        if (controller != null) {
            controller.interruptBy(ActionInterruptPolicy.ON_HURT);
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        ActionController controller = ActionNetwork.peekServerController(event.getEntity());
        if (controller != null) {
            controller.clearAll();
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            ActionNetwork.clearServerPlayer(serverPlayer);
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (event.getOriginal() instanceof ServerPlayer original) {
            ActionNetwork.clearServerPlayer(original);
        }
        if (event.getEntity() instanceof ServerPlayer clone) {
            ActionNetwork.clearServerPlayer(clone);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() != null) {
            ActionNetwork.removeServerPlayer(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ActionNetwork.clearAllServerPlayers();
    }
}
