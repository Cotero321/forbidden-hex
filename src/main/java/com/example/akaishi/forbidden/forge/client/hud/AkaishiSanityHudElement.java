package com.example.akaishi.forbidden.forge.client.hud;

import com.example.akaishi.config.ModConfig;
import com.example.akaishi.forbidden.api.sanity.SanityValues;
import com.example.akaishi.forbidden.effect.AkaishiForbiddenEffects;
import com.example.akaishi.forbidden.forge.client.UnnameableClientExposure;
import com.example.akaishi.forbidden.sanity.ClientSanityData;
import com.example.akaishi.forbidden.sanity.SanityPenalties;
import com.example.akaishi.forbidden.sanity.SanityThresholds;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Ritual eye in a hexagonal emblem at the bottom-right corner, with its reading on a slanted tag beside it.
 * All readings use the authoritative snapshot.
 */
public final class AkaishiSanityHudElement implements IGuiOverlay {
    /** Emblem sizes and the tag allowance (slant plus padding) of the full and compact layouts. */
    private static final int FULL_EMBLEM = 44, FULL_HEIGHT = 28, SMALL_EMBLEM = 28, SMALL_HEIGHT = 24;
    private static final int FULL_TAG = 14, SMALL_TAG = 12, ROOM_MAX = 160;
    private enum Layout { FULL, COMPACT, MINIMAL }
    private static final int HOTBAR_RIGHT = 97, ATTACK_INDICATOR_RIGHT = 117, OFFHAND_RIGHT = 122;
    private static final int[] COLORS = {0xe4ddcb, 0xd2c49b, 0xc7ac76, 0xc58b68, 0xce7566, 0xe28b79};
    private LocalPlayer owner;
    private Object level;
    private float previousTime = Float.NaN, previousSan, previousCap, previousCut, previousProtection;
    private float trail, trailUntil, recoveryUntil, attentionUntil;
    private String mainText = "", shortText = "";
    private int cachedSan = -1, cachedMax = -1;
    private int panelWidth, panelHeight, panelLeft, panelTop;
    private Layout layout = Layout.FULL;

    public AkaishiSanityHudElement() {
        // Draw details after the inventory screen, so its background cannot cover the tooltip.
        MinecraftForge.EVENT_BUS.register(this);
    }

    public boolean isVisible() {
        return ModConfig.sanityEnabled && ClientSanityData.hasData() && ClientSanityData.snapshot().sanc() > 0f;
    }

    @Override
    public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.player == null || minecraft.player.isSpectator() || !isVisible()) {
            previousTime = Float.NaN; return;
        }
        SanityValues values = ClientSanityData.snapshot();
        float cap = values.sanc(), san = Mth.clamp(values.san(), 0f, cap);
        float effectiveMax = values.effectiveMax();
        float time = minecraft.player.tickCount + partialTick;
        boolean reset = owner != minecraft.player || level != minecraft.level || !Float.isFinite(previousTime) || time < previousTime;
        if (reset) {
            owner = minecraft.player; level = minecraft.level;
            previousSan = san; previousCap = cap; previousCut = values.tempCut(); previousProtection = values.protection();
            trail = san; trailUntil = time; recoveryUntil = time; attentionUntil = time - 10f;
            cachedSan = -1; cachedMax = -1;
        }
        float elapsed = reset ? 0f : Mth.clamp(time - previousTime, 0f, 2f);
        previousTime = time;
        if (cap != previousCap) trail = san;
        if (!reset && (san != previousSan || cap != previousCap || values.tempCut() != previousCut || values.protection() != previousProtection)) {
            attentionUntil = time + 20f;
            if (san < previousSan && cap == previousCap) { trail = Math.max(trail, previousSan); trailUntil = time + 5f; }
            if (san > previousSan) recoveryUntil = time + 8f;
        }
        if (time > trailUntil) trail = HudGlyphs.approach(trail, san, elapsed, 4f);
        previousSan = san; previousCap = cap; previousCut = values.tempCut(); previousProtection = values.protection();
        int tier = SanityPenalties.tierOfPercent(SanityThresholds.percentOf(san, cap));
        int rgb = COLORS[tier];
        float opacity = .64f + .06f * tier;
        if (values.tempCut() > 0f) opacity = Math.max(.78f, opacity);
        int amplifier = UnnameableClientExposure.amplifier(minecraft.player);
        if (amplifier >= 0) opacity = Math.max(.9f, opacity);
        opacity = Mth.lerp(HudGlyphs.ease((time - attentionUntil) / 10f), .92f, opacity);
        if (tier >= SanityPenalties.TIER_20) opacity *= .96f + .04f * (float) Math.sin(time * .13f);

        int current = Math.round(san), maximum = Math.round(effectiveMax);
        if (cachedSan != current || cachedMax != maximum) {
            cachedSan = current; cachedMax = maximum;
            mainText = current + " / " + maximum;
            shortText = current + "/" + maximum;
        }
        Component status = amplifier >= 0 ? unnameableStatus(amplifier)
                : Component.translatable("hud.forbidden_hex.sanity.tier_" + tier);

        int hotbarRight = HOTBAR_RIGHT;
        if (minecraft.player.getMainArm() == HumanoidArm.LEFT) {
            if (!minecraft.player.getOffhandItem().isEmpty()) hotbarRight = OFFHAND_RIGHT;
        } else if (minecraft.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR) {
            hotbarRight = ATTACK_INDICATOR_RIGHT;
        }
        // Native-scale layouts chosen from real text widths: full eye emblem with a two-line tag, a small emblem whose
        // tag still names the tier, and the small emblem with the bare value when the hotbar leaves little room.
        Font font = minecraft.font;
        String statusText = status.getString();
        String valueText = Integer.toString(current);
        int room = Mth.clamp(screenWidth - (screenWidth / 2 + hotbarRight), 0, ROOM_MAX);
        int fullText = Math.max(font.width(mainText), font.width(statusText));
        String compactValue = font.width(shortText) + SMALL_EMBLEM + SMALL_TAG <= room ? shortText : valueText;
        int compactText = Math.max(font.width(compactValue), font.width(statusText));
        if (room >= FULL_EMBLEM + FULL_TAG + fullText) {
            layout = Layout.FULL; panelWidth = FULL_EMBLEM + FULL_TAG + fullText; panelHeight = FULL_HEIGHT;
        } else if (room >= SMALL_EMBLEM + SMALL_TAG + compactText) {
            layout = Layout.COMPACT; panelWidth = SMALL_EMBLEM + SMALL_TAG + compactText; panelHeight = SMALL_HEIGHT;
        } else {
            layout = Layout.MINIMAL; panelWidth = SMALL_EMBLEM + SMALL_TAG + font.width(valueText); panelHeight = SMALL_HEIGHT;
        }
        panelLeft = screenWidth - panelWidth;
        panelTop = screenHeight - panelHeight;

        float glyphOpacity = Math.max(.80f, opacity);
        float ratio = san / cap, capRatio = effectiveMax / cap, trailRatio = Math.min(1f, trail / cap);
        boolean recovering = time < recoveryUntil, guarded = values.protection() > 0f;
        int width = panelWidth;
        Layout mode = layout;
        int textColor = 0xf5f4ecda, tierColor = HudGlyphs.ink(rgb, .95f);
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(panelLeft, panelTop, 0);
            if (mode == Layout.FULL) {
                int hx = width - FULL_EMBLEM - 2, hy = 2;
                graphics.drawManaged(() -> {
                    HudGlyphs.tag(graphics, 0, hx + 8, hy + 2, 20, true, rgb, glyphOpacity);
                    HudGlyphs.hexEmblem(graphics, hx, hy, FULL_EMBLEM, 24, 8, rgb, glyphOpacity);
                    drawEye(graphics, hx + FULL_EMBLEM / 2, hy + 12, ratio, capRatio, trailRatio, recovering, tier, guarded, rgb, glyphOpacity);
                });
                graphics.drawString(font, mainText, hx - 4 - font.width(mainText), hy + 4, textColor);
                graphics.drawString(font, statusText, hx - 4 - font.width(statusText), hy + 13, tierColor);
            } else {
                int hx = width - SMALL_EMBLEM - 2, hy = 2;
                boolean twoLines = mode == Layout.COMPACT;
                graphics.drawManaged(() -> {
                    if (twoLines) HudGlyphs.tag(graphics, 0, hx + 6, hy, 21, true, rgb, glyphOpacity);
                    else HudGlyphs.tag(graphics, 0, hx + 6, hy + 4, 12, true, rgb, glyphOpacity);
                    HudGlyphs.hexEmblem(graphics, hx, hy, SMALL_EMBLEM, 20, 6, rgb, glyphOpacity);
                    drawMiniEye(graphics, hx + SMALL_EMBLEM / 2, hy + 9, ratio, rgb, glyphOpacity);
                });
                if (twoLines) {
                    graphics.drawString(font, compactValue, hx - 3 - font.width(compactValue), hy + 2, textColor);
                    graphics.drawString(font, statusText, hx - 3 - font.width(statusText), hy + 11, tierColor);
                } else {
                    graphics.drawString(font, valueText, hx - 3 - font.width(valueText), hy + 6, textColor);
                }
            }
        } finally {
            graphics.pose().popPose();
        }
    }

    /** Compact lens: same tier colour, a five-step iris rim and the stable diamond pupil. */
    private static void drawMiniEye(GuiGraphics graphics, int cx, int cy, float ratio, int rgb, float opacity) {
        int lastTop = cy, lastBottom = cy;
        for (int dx = -6; dx <= 6; dx++) {
            int half = Math.round(4f * (1f - dx * dx / 36f));
            graphics.fill(cx + dx, cy - half, cx + dx + 1, cy + half + 1, HudGlyphs.ink(0x10131b, .95f));
            if (dx > -6) {
                HudGlyphs.line(graphics, cx + dx - 1, lastTop, cx + dx, cy - half, HudGlyphs.ink(rgb, opacity));
                HudGlyphs.line(graphics, cx + dx - 1, lastBottom, cx + dx, cy + half, HudGlyphs.ink(rgb, opacity * .60f));
            }
            lastTop = cy - half; lastBottom = cy + half;
        }
        // Five iris pips under the lens read the same SAN fraction as the full eye.
        for (int i = 0; i < 5; i++) {
            boolean lit = ratio > i / 5f;
            graphics.fill(cx - 5 + i * 2 + (i > 2 ? 1 : 0), cy + 7, cx - 4 + i * 2 + (i > 2 ? 1 : 0), cy + 8,
                    lit ? HudGlyphs.ink(rgb, opacity) : HudGlyphs.ink(0x6c7278, opacity * .55f));
        }
        HudGlyphs.diamond(graphics, cx, cy, 1, HudGlyphs.ink(rgb, opacity * .9f));
        graphics.fill(cx, cy, cx + 1, cy + 1, HudGlyphs.ink(0xf0e6d2, opacity));
    }

    private static void drawEye(GuiGraphics graphics, int cx, int cy, float ratio, float capRatio,
            float trailRatio, boolean recovering, int tier, boolean protectedSanity, int rgb, float opacity) {
        // Almond silhouette: a dark interior only inside the symbol, no rectangular backing panel.
        int lastTop = 0, lastBottom = 0;
        for (int dx = -16; dx <= 16; dx++) {
            int half = Math.round(7f * (1f - dx * dx / 256f));
            graphics.fill(cx + dx, cy - half, cx + dx + 1, cy + half + 1, HudGlyphs.ink(0x10131b, .95f));
            if (dx > -16) {
                HudGlyphs.line(graphics, cx + dx - 1, lastTop, cx + dx, cy - half, HudGlyphs.ink(rgb, opacity));
                HudGlyphs.line(graphics, cx + dx - 1, lastBottom, cx + dx, cy + half, HudGlyphs.ink(rgb, opacity * .60f));
            }
            lastTop = cy - half; lastBottom = cy + half;
        }
        HudGlyphs.line(graphics, cx - 19, cy, cx - 16, cy, HudGlyphs.ink(rgb, opacity * .7f));
        HudGlyphs.line(graphics, cx + 16, cy, cx + 19, cy, HudGlyphs.ink(rgb, opacity * .7f));
        // Five separated iris sectors share the server's SAN / BASE-capacity risk scale.
        for (int dy = -6; dy < 6; dy++) for (int dx = -6; dx < 6; dx++) {
            double squared = (dx + .5d) * (dx + .5d) + (dy + .5d) * (dy + .5d);
            if (squared < 16d || squared >= 36d) continue;
            double angle = Math.atan2(dx + .5d, -(dy + .5d)) / (Math.PI * 2d);
            float fraction = (float) (angle - Math.floor(angle));
            if (fraction % .2f > .176f) continue;
            boolean locked = fraction >= capRatio;
            int color = locked ? HudGlyphs.ink((dx + dy & 1) == 0 ? 0xd6ae74 : 0x5c4939, opacity)
                    : fraction < ratio ? HudGlyphs.ink(recovering ? 0xf0e7ce : rgb, opacity)
                    : fraction < trailRatio ? HudGlyphs.ink(0xbea181, opacity * .55f)
                    : HudGlyphs.ink(0x6c7278, opacity * .43f);
            graphics.fill(cx + dx, cy + dy, cx + dx + 1, cy + dy + 1, color);
        }
        // The pupil narrows by tier (diamond, tall diamond, slit, broken slit) and veins creep in from the corners;
        // the light centre pixel stays at every tier so the eye still reads at zero SAN.
        int group = tier <= 1 ? 0 : tier <= 3 ? 1 : tier == 4 ? 2 : 3;
        if (group > 0) {
            int vein = HudGlyphs.ink(0xc23a48, Math.max(.9f, opacity));
            HudGlyphs.line(graphics, cx - 15, cy, cx - 10, cy - 2, vein);
            if (group >= 2) HudGlyphs.line(graphics, cx + 15, cy + 1, cx + 10, cy + 3, vein);
        }
        int pupil = HudGlyphs.ink(rgb, opacity * .9f);
        switch (group) {
            case 0 -> {
                HudGlyphs.line(graphics, cx, cy - 2, cx + 2, cy, pupil);
                HudGlyphs.line(graphics, cx + 2, cy, cx, cy + 2, pupil);
                HudGlyphs.line(graphics, cx, cy + 2, cx - 2, cy, pupil);
                HudGlyphs.line(graphics, cx - 2, cy, cx, cy - 2, pupil);
            }
            case 1 -> {
                HudGlyphs.line(graphics, cx, cy - 3, cx + 1, cy, pupil);
                HudGlyphs.line(graphics, cx + 1, cy, cx, cy + 3, pupil);
                HudGlyphs.line(graphics, cx, cy + 3, cx - 1, cy, pupil);
                HudGlyphs.line(graphics, cx - 1, cy, cx, cy - 3, pupil);
            }
            case 2 -> graphics.fill(cx, cy - 3, cx + 1, cy + 4, pupil);
            default -> {
                graphics.fill(cx + 1, cy - 3, cx + 2, cy, pupil);
                graphics.fill(cx, cy, cx + 1, cy + 4, pupil);
            }
        }
        graphics.fill(cx, cy, cx + 1, cy + 1, HudGlyphs.ink(0xf0e6d2, opacity));
        if (capRatio < 1f) {
            double angle = Math.PI * 2 * capRatio;
            int dx = (int) Math.round(Math.sin(angle) * 8), dy = (int) Math.round(-Math.cos(angle) * 8);
            graphics.fill(cx + dx, cy + dy, cx + dx + 1, cy + dy + 2, HudGlyphs.ink(0xe0bb80, opacity));
        }
        if (tier >= SanityPenalties.TIER_20) {
            HudGlyphs.line(graphics, cx - 12, cy - 5, cx - 10, cy - 2, HudGlyphs.ink(rgb, opacity));
            HudGlyphs.line(graphics, cx + 11, cy + 3, cx + 13, cy + 6, HudGlyphs.ink(rgb, opacity));
        }
        if (protectedSanity) {
            int ink = HudGlyphs.ink(0xc8d9ca, opacity);
            HudGlyphs.line(graphics, cx - 11, cy - 6, cx - 9, cy - 8, ink);
            HudGlyphs.line(graphics, cx - 9, cy - 8, cx - 7, cy - 6, ink);
            HudGlyphs.line(graphics, cx - 7, cy - 6, cx - 9, cy - 4, ink);
            HudGlyphs.line(graphics, cx - 9, cy - 4, cx - 11, cy - 6, ink);
        }
    }

    @SubscribeEvent
    public void details(ScreenEvent.Render.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!(event.getScreen() instanceof AbstractContainerScreen<?>) || minecraft.options.hideGui
                || minecraft.player == null || minecraft.player.isSpectator() || !isVisible() || !Float.isFinite(previousTime)) return;
        int mouseX = event.getMouseX(), mouseY = event.getMouseY();
        if (mouseX < panelLeft || mouseX >= panelLeft + panelWidth
                || mouseY < panelTop || mouseY >= panelTop + panelHeight) return;
        SanityValues values = ClientSanityData.snapshot();
        List<Component> lines = new ArrayList<>(List.of(
                Component.translatable("hud.forbidden_hex.sanity.detail.current", Math.round(values.san()), Math.round(values.effectiveMax())),
                Component.translatable("hud.forbidden_hex.sanity.detail.base", Math.round(values.sanc())),
                Component.translatable("hud.forbidden_hex.sanity.detail.cognition", Math.round(values.cog())),
                Component.translatable("hud.forbidden_hex.sanity.detail.protection", Math.round(values.protection())),
                Component.translatable("hud.forbidden_hex.sanity.detail.cut", Math.round(values.tempCut())),
                Component.translatable("hud.forbidden_hex.sanity.detail.risk", Math.round(SanityThresholds.percentOf(values.san(), values.sanc())))));
        int seconds = unnameableSeconds();
        int naturalGrade = UnnameableClientExposure.resolved().lowSanityGrade();
        int amplifier = UnnameableClientExposure.amplifier(minecraft.player);
        if (naturalGrade > 0 && amplifier >= 0) lines.add(unnameableStatus(amplifier));
        if (seconds > 0) lines.add(Component.translatable("hud.forbidden_hex.sanity.unnameable_seconds", seconds));
        GuiGraphics graphics = event.getGuiGraphics();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400);
        try {
            graphics.renderComponentTooltip(minecraft.font, lines, mouseX, mouseY);
        } finally { graphics.flush(); graphics.pose().popPose(); }
    }

    private static Component unnameableStatus(int amplifier) {
        int grade = amplifier + 1;
        return Component.translatable("hud.forbidden_hex.sanity.unnameable")
                .append(" ").append(Component.translatableWithFallback("enchantment.level." + grade, Integer.toString(grade)));
    }

    private static int unnameableSeconds() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || AkaishiForbiddenEffects.UNNAMEABLE == null) return 0;
        MobEffectInstance instance = player.getEffect(AkaishiForbiddenEffects.UNNAMEABLE.get());
        return instance == null ? 0 : (instance.getDuration() + 19) / 20;
    }
}
