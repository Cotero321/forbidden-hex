package com.example.akaishi.forbidden.forge.boss.agaitolos;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosIntroCueS2C;
import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 阿盖托洛丝出场一期的客户端表现（仅客户端，2026-12-01）：
 * <ul>
 *   <li><b>落地震屏</b>（40t）：hold 0、淡出 {@link #SHAKE_FADE_TICKS}t，强度按剩余时间与距离的平方衰减，
 *       只偏转 pitch/yaw（光影合成后图层不含 roll，避免与世界错位）；</li>
 *   <li><b>宣战横幅</b>（60~80t）：屏幕上方「幽冥女王 · 阿盖托洛丝」与称号「烬源王庭之主」，淡入—停留—淡出。</li>
 * </ul>
 * 两项各有客户端开关；服务端提示包丢失时直接不播，不影响玩法。
 */
public final class AgaitolosIntroClientFx {

    public static final AgaitolosIntroClientFx INSTANCE = new AgaitolosIntroClientFx();

    private static final float SHAKE_MAGNITUDE = 0.12F;
    private static final double SHAKE_RADIUS = 20.0D;
    private static final int SHAKE_FADE_TICKS = 12;
    private static final float SHAKE_MAX_DEGREES = 25.0F;

    private static final int BANNER_IN_TICKS = 10;
    private static final int BANNER_HOLD_TICKS = 6;
    private static final int BANNER_OUT_TICKS = 4;
    private static final int BANNER_TOTAL_TICKS = BANNER_IN_TICKS + BANNER_HOLD_TICKS + BANNER_OUT_TICKS;
    private static final int NAME_RGB = 0xBFEFFF;
    private static final int EPITHET_RGB = 0x8FB8C8;

    private Vec3 shakeOrigin;
    private int shakeAge = -1;
    private int bannerAge = -1;

    private AgaitolosIntroClientFx() {
    }

    public void onCue(int entityId, int cue, double x, double y, double z) {
        if (Minecraft.getInstance().level == null) {
            return;
        }
        if (cue == AgaitolosIntroCueS2C.CUE_LAND && ForbiddenVisualConfig.AGAITOLOS_INTRO_SHAKE.get()) {
            shakeOrigin = new Vec3(x, y, z);
            shakeAge = 0;
        } else if (cue == AgaitolosIntroCueS2C.CUE_BANNER && ForbiddenVisualConfig.AGAITOLOS_INTRO_BANNER.get()) {
            bannerAge = 0;
        }
    }

    public static void clearClientState() {
        INSTANCE.reset();
    }

    public void reset() {
        shakeOrigin = null;
        shakeAge = -1;
        bannerAge = -1;
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            reset();
            return;
        }
        if (minecraft.isPaused()) {
            return;
        }
        if (shakeAge >= 0 && ++shakeAge > SHAKE_FADE_TICKS) {
            shakeAge = -1;
            shakeOrigin = null;
        }
        if (bannerAge >= 0 && ++bannerAge > BANNER_TOTAL_TICKS) {
            bannerAge = -1;
        }
    }

    @SubscribeEvent
    public void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (shakeAge < 0 || shakeOrigin == null) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        float partial = (float) event.getPartialTick();
        float timeFrac = 1.0F - (shakeAge + partial) / (SHAKE_FADE_TICKS + 1.0F);
        if (timeFrac <= 0.0F) {
            return;
        }
        double distance = player.getEyePosition(partial).distanceTo(shakeOrigin);
        float distFrac = (float) Mth.clamp(1.0D - distance / SHAKE_RADIUS, 0.0D, 1.0D);
        float amplitude = SHAKE_MAGNITUDE * timeFrac * timeFrac * distFrac * distFrac;
        if (amplitude <= 0.0F) {
            return;
        }
        float time = player.tickCount + partial;
        event.setPitch(event.getPitch() + amplitude * SHAKE_MAX_DEGREES * Mth.sin(time * 2.9F));
        event.setYaw(event.getYaw() + amplitude * SHAKE_MAX_DEGREES * 0.7F * Mth.sin(time * 4.7F + 1.3F));
    }

    @SubscribeEvent
    public void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (bannerAge < 0 || minecraft.options.hideGui || minecraft.player == null) {
            return;
        }
        float t = bannerAge + event.getPartialTick();
        float alpha;
        if (t < BANNER_IN_TICKS) {
            alpha = t / BANNER_IN_TICKS;
        } else if (t < BANNER_IN_TICKS + BANNER_HOLD_TICKS) {
            alpha = 1.0F;
        } else {
            alpha = 1.0F - (t - BANNER_IN_TICKS - BANNER_HOLD_TICKS) / BANNER_OUT_TICKS;
        }
        alpha = Mth.clamp(alpha, 0.0F, 1.0F);
        // 字体在 alpha 高位几乎为 0 时会按不透明处理，低于此阈值直接不画
        if (alpha < 0.03F) {
            return;
        }
        int alphaBits = Mth.clamp((int) (alpha * 255.0F), 0, 255) << 24;
        GuiGraphics graphics = event.getGuiGraphics();
        Font font = minecraft.font;
        int centerX = graphics.guiWidth() / 2;
        int top = graphics.guiHeight() / 4;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(centerX, top, 0.0F);
        pose.scale(2.0F, 2.0F, 1.0F);
        graphics.drawCenteredString(font, Component.translatable("boss.forbidden_hex.agaitolos.intro_name"),
                0, 0, alphaBits | NAME_RGB);
        pose.popPose();
        graphics.drawCenteredString(font, Component.translatable("boss.forbidden_hex.agaitolos.intro_epithet"),
                centerX, top + 22, alphaBits | EPITHET_RGB);
    }
}
