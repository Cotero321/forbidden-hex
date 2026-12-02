package com.example.akaishi.forbidden.forge.boss.agaitolos;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 阿盖托洛丝战斗氛围（仅客户端，2026-12-01）：用户要求解除封闭场地后，改为“更改周边氛围渲染”。
 *
 * <p>本机玩家 {@link #RADIUS} 格内有交战中的女王时，地形雾收拢、雾色压向暗紫青，约 2 秒淡入/淡出。
 * 只改原版雾距与雾色，不用自定义着色器、不改方块、不参与结算；客户端开关
 * {@code visuals.agaitolosArenaAtmosphere}。优先级排在下界天幕之后，在其结果上再叠加。
 */
public final class AgaitolosAtmosphereHandler {

    public static final AgaitolosAtmosphereHandler INSTANCE = new AgaitolosAtmosphereHandler();

    private static final double RADIUS = 64.0D;
    private static final int SCAN_INTERVAL_TICKS = 10;
    /** 每 tick 强度步长：40 tick（2 秒）从无到满 */
    private static final float STEP = 0.025F;
    private static final float MIN_VISIBLE = 0.01F;
    private static final float NEAR_SHRINK = 0.7F;
    private static final float FAR_SHRINK = 0.45F;
    private static final float FOG_R = 0.07F;
    private static final float FOG_G = 0.05F;
    private static final float FOG_B = 0.11F;
    private static final float COLOR_WEIGHT = 0.75F;

    private float current;
    private float target;
    private int scanAge;

    private AgaitolosAtmosphereHandler() {
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            current = 0.0F;
            target = 0.0F;
            scanAge = 0;
            return;
        }
        if (minecraft.isPaused()) {
            return;
        }
        if (!ForbiddenVisualConfig.AGAITOLOS_ARENA_ATMOSPHERE.get()) {
            target = 0.0F;
        } else if (++scanAge >= SCAN_INTERVAL_TICKS) {
            scanAge = 0;
            target = queenEngagedNearby(player) ? 1.0F : 0.0F;
        }
        if (current < target) {
            current = Math.min(target, current + STEP);
        } else if (current > target) {
            current = Math.max(target, current - STEP);
        }
    }

    private static boolean queenEngagedNearby(LocalPlayer player) {
        double radiusSqr = RADIUS * RADIUS;
        return !player.level().getEntitiesOfClass(AgaitolosEntity.class, player.getBoundingBox().inflate(RADIUS),
                queen -> queen.isAlive() && !queen.isRemoved() && !queen.isDeadOrDying()
                        && !queen.isRestingAtThrone() && queen.distanceToSqr(player) <= radiusSqr).isEmpty();
    }

    /** 只改地形雾；雾距修改必须取消事件才会被采用（下界天幕可能已取消，故 receiveCanceled）。 */
    @SubscribeEvent(priority = EventPriority.LOW, receiveCanceled = true)
    public void onRenderFog(ViewportEvent.RenderFog event) {
        float level = current;
        if (level <= MIN_VISIBLE || event.getMode() != FogRenderer.FogMode.FOG_TERRAIN) {
            return;
        }
        event.setNearPlaneDistance(event.getNearPlaneDistance() * (1.0F - NEAR_SHRINK * level));
        event.setFarPlaneDistance(event.getFarPlaneDistance() * (1.0F - FAR_SHRINK * level));
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
        float level = current * COLOR_WEIGHT;
        if (level <= MIN_VISIBLE) {
            return;
        }
        event.setRed(event.getRed() + (FOG_R - event.getRed()) * level);
        event.setGreen(event.getGreen() + (FOG_G - event.getGreen()) * level);
        event.setBlue(event.getBlue() + (FOG_B - event.getBlue()) * level);
    }
}
