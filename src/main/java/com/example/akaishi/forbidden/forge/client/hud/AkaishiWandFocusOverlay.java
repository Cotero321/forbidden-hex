package com.example.akaishi.forbidden.forge.client.hud;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.client.WandSocketKeybind;
import com.example.akaishi.forbidden.forge.client.visual.ClientWandVisuals;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.arc.AncientFlashVisual;
import com.example.akaishi.forbidden.magic.ClientMagicData;
import com.example.akaishi.forbidden.magic.ancient.AncientStanceBlade;
import com.example.akaishi.forbidden.magic.cast.MagicCastState;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.sanity.ClientSanityData;
import com.example.akaishi.forbidden.wand.WandItem;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Independent resource brackets converge with the existing cast presentation timeline. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT)
public final class AkaishiWandFocusOverlay implements IGuiOverlay {
    private LocalPlayer owner;
    private Object level;
    private int heldSlot = -2;
    private MagicSource lastSource;
    private static final float IDLE_OPACITY = .62f;
    /** Hotbar half-width (91) plus a 6-pixel gap; with the offhand slot or the hotbar attack indicator on the left. */
    private static final int LEFT_GAP = 97, OFFHAND_LEFT = 122, ATTACK_INDICATOR_LEFT = 117;
    private static final int FULL_EMBLEM = 44, FULL_TAG = 14, SMALL_EMBLEM = 28, SMALL_TAG = 12;
    private float previousTime = Float.NaN, lastActivity, convergence, displayedOpacity = IDLE_OPACITY;
    private float previousMain, previousExtra;

    private static boolean hudAllowed(Minecraft minecraft) {
        return minecraft.player != null && minecraft.player.isAlive() && !minecraft.player.isSpectator()
                && minecraft.screen == null && !minecraft.options.hideGui && !WandCoreSelector.isOpen();
    }

    @SubscribeEvent
    public static void replaceCrosshair(RenderGuiOverlayEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id()) && hudAllowed(minecraft)
                && AncientStanceBlade.heldBlade(minecraft.player).isEmpty() && !WandItem.heldWand(minecraft.player).isEmpty()
                && minecraft.options.getCameraType().isFirstPerson()) event.setCanceled(true);
    }

    @Override
    public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!hudAllowed(minecraft)) { previousTime = Float.NaN; convergence = 0f; return; }
        LocalPlayer player = minecraft.player;
        ItemStack blade = AncientStanceBlade.heldBlade(player);
        if (!blade.isEmpty()) {
            previousTime = Float.NaN;
            convergence = 0f;
            drawBladePool(graphics, minecraft, blade, screenWidth, screenHeight);
            return;
        }
        ItemStack wand = WandItem.heldWand(player);
        if (wand.isEmpty()) { previousTime = Float.NaN; convergence = 0f; return; }
        MagicSource source = WandItem.socketedSource(wand);
        boolean hasData = source == MagicSource.SAN ? ClientSanityData.hasData() : ClientMagicData.hasData();
        WandHudPainter.PoolRead pool = source != null && hasData ? WandHudPainter.read(wand, source) : null;
        float time = player.tickCount + partialTick;
        int slot = player.getMainHandItem() == wand ? player.getInventory().selected : -1;
        boolean reset = owner != player || level != minecraft.level || heldSlot != slot || lastSource != source
                || !Float.isFinite(previousTime) || time < previousTime;
        if (reset) {
            owner = player; level = minecraft.level; heldSlot = slot; lastSource = source;
            previousTime = time; lastActivity = time - 30f; convergence = 0f; displayedOpacity = IDLE_OPACITY;
            previousMain = pool == null ? 0 : pool.main(); previousExtra = pool == null ? 0 : pool.extra();
        }
        float elapsed = Mth.clamp(time - previousTime, 0f, 2f);
        previousTime = time;
        // Never reuse another hand stack's animation cache.
        boolean cached = ClientWandVisuals.wand() == wand;
        MagicCastState state = cached ? ClientWandVisuals.state() : MagicCastState.IDLE;
        boolean denied = cached && ClientWandVisuals.denied();
        boolean overloaded = ClientMagicData.hasData() && ClientMagicData.snapshot().overloaded();
        if (state.isActive() || denied || overloaded || pool != null
                && (pool.main() != previousMain || pool.extra() != previousExtra)) lastActivity = time;
        if (pool != null) { previousMain = pool.main(); previousExtra = pool.extra(); }
        float opacity = Mth.lerp(HudGlyphs.ease((time - lastActivity - 20f) / 10f), .91f, IDLE_OPACITY);
        if (denied || overloaded) opacity = .92f;
        displayedOpacity = HudGlyphs.approach(displayedOpacity, opacity, elapsed, 1.5f);
        opacity = displayedOpacity;
        float target = state == MagicCastState.CHARGING ? HudGlyphs.ease(ClientWandVisuals.chargeProgress(partialTick))
                : state.isActive() ? 1f : 0f;
        convergence = HudGlyphs.approach(convergence, target, elapsed, state.isActive() ? .7f : 2f);

        int color = source == null ? 0xb5b1aa : WandHudPainter.hudColor(source);
        int warning = denied || overloaded ? 0xe49a79 : color;
        drawCoreCard(graphics, minecraft, wand, screenWidth, screenHeight, warning, opacity);
        if (!minecraft.options.getCameraType().isFirstPerson()) return;
        int x = screenWidth / 2, y = screenHeight / 2;
        graphics.drawManaged(() -> {
            drawBracket(graphics, x, y, -1, pool == null ? 0 : pool.mainRatio(), pool != null,
                    convergence, warning, displayedOpacity);
            drawBracket(graphics, x, y, 1, pool == null ? 0 : pool.extraRatio(), pool != null && pool.extraCap() > 0,
                    convergence, WandHudPainter.brighten(warning, .22f), displayedOpacity);
        });
        if (AncientFlashVisual.isCharging(player, wand)) {
            graphics.fill(x - 13, y - 2, x + 14, y + 3, HudGlyphs.ink(0x38181c, .88f));
            graphics.fill(x - 12, y, x + 13, y + 1, HudGlyphs.ink(0xf13a36, .94f));
            graphics.fill(x - 1, y - 1, x + 2, y + 2, HudGlyphs.ink(0xfff0d5, .98f));
        } else {
            HudGlyphs.diamond(graphics, x, y, 2, HudGlyphs.ink(0x171a1e, .86f));
            graphics.fill(x, y, x + 1, y + 1, HudGlyphs.ink(0xf1eadc, .96f));
        }
        String status = overloaded ? "overload" : denied ? "denied" : source == null || cached && !ClientWandVisuals.valid() ? "unavailable" : "";
        if (!status.isEmpty()) {
            Component label = Component.translatable("hud.forbidden_hex.wand." + status);
            graphics.drawString(minecraft.font, label, x - minecraft.font.width(label) / 2, y + 20, HudGlyphs.ink(0xe4b48b, Math.max(.6f, opacity)));
        } else if (!state.isActive()) {
            float cooldown = player.getCooldowns().getCooldownPercent(wand.getItem(), partialTick);
            if (cooldown > 0f) WandHudPainter.ringArc(graphics, x, y + 22, 3, 0, cooldown, HudGlyphs.ink(0xd8bb7d, .8f), 1);
        }
    }

    private static void drawBladePool(GuiGraphics graphics, Minecraft minecraft, ItemStack blade, int width, int height) {
        MagicSource source = AncientStanceBlade.SOURCE;
        if (width < 90 || height < 96) return;
        var pool = WandHudPainter.readSource(source, AncientStanceBlade.extraBalance(blade), AncientStanceBlade.extraCapacity(blade));
        int room = width / 2 - LEFT_GAP - 4;
        boolean beside = room >= 60;
        int cardWidth = beside ? Math.min(148, room) : Math.min(148, width - 12);
        int x = beside ? width / 2 - LEFT_GAP - cardWidth : 6;
        int y = height - (beside ? 60 : 88);
        int color = 0xaa74e5;
        String label = Component.translatable("hud.forbidden_hex.wand.blade_pool", amount(pool.extra()), amount(pool.extraCap())).getString();
        graphics.drawManaged(() -> {
            HudGlyphs.plate(graphics, x, y, cardWidth, 28, color, .92f);
            WandHudPainter.drawPoolBar(graphics, x + 6, y + 15, cardWidth - 12, 3, pool);
        });
        HudGlyphs.clippedLabel(graphics, minecraft.font, label, x + 6, y + 4, cardWidth - 12, 0xfff4ecff);
    }

    private static String amount(float value) {
        if (value == (int) value) return Integer.toString((int) value);
        return String.format(java.util.Locale.ROOT, "%.1f", value);
    }

    private static void drawBracket(GuiGraphics graphics, int cx, int cy, int side, float ratio,
            boolean available, float closure, int rgb, float opacity) {
        int height = Math.round(Mth.lerp(closure, 14f, 4f));
        int previousX = 0, previousY = 0;
        int shadow = HudGlyphs.ink(0x11151b, .90f);
        int filledInk = HudGlyphs.ink(WandHudPainter.brighten(rgb, .30f), opacity);
        int emptyInk = HudGlyphs.ink(0xb3aaa1, opacity * .74f);
        int accent = HudGlyphs.ink(rgb, opacity * .92f);
        for (int dy = -height; dy <= height; dy++) {
            float u = Math.abs((float) dy / height);
            float bulge = Mth.lerp(closure, 6f * (1f - u * u), 4f * (1f - u));
            int x = cx + side * Math.round(Mth.lerp(closure, 17f, 0f) + bulge);
            int y = cy + dy;
            boolean filled = available && ratio > 0f && (height - dy) / (2f * height) <= ratio;
            if (dy > -height) {
                HudGlyphs.line(graphics, previousX + side, previousY, x + side, y, shadow);
                HudGlyphs.line(graphics, previousX, previousY, x, y, filled ? filledInk : emptyInk);
            }
            if (closure < .25f && Math.abs(dy) == height) {
                HudGlyphs.line(graphics, x - side * 2, y, x, y, available ? accent : emptyInk);
            }
            if (closure < .25f && available && (dy == 0 || Math.abs(dy) == height / 2)) {
                int markX = x + side * 2;
                graphics.fill(markX, y, markX + 1, y + 1, filled ? accent : emptyInk);
            }
            previousX = x; previousY = y;
        }
    }

    /** Mirrors the SAN reservation: the offhand slot sits left of the hotbar for a right-handed player. */
    private static int leftReserve(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        if (player.getMainArm() == HumanoidArm.RIGHT) return player.getOffhandItem().isEmpty() ? LEFT_GAP : OFFHAND_LEFT;
        return minecraft.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR ? ATTACK_INDICATOR_LEFT : LEFT_GAP;
    }

    /** Core emblem in the bottom-left corner, mirroring the SAN eye; its tag names the core and the selector key. */
    private static void drawCoreCard(GuiGraphics graphics, Minecraft minecraft, ItemStack wand, int width, int height,
                                     int color, float opacity) {
        ItemStack core = WandItem.spell(wand);
        Font font = minecraft.font;
        String name = core.isEmpty() ? Component.translatable("gui.forbidden_hex.wand.selection.no_core").getString() : core.getHoverName().getString();
        String hint = Component.translatable("gui.forbidden_hex.wand.selection.key_hint",
                WandSocketKeybind.mapping().getTranslatedKeyMessage()).getString();
        int room = width / 2 - leftReserve(minecraft);
        int textWidth = Math.max(font.width(name), font.width(hint));
        float ink = Math.max(.75f, opacity);
        if (room >= FULL_EMBLEM + FULL_TAG + textWidth) {
            int hx = 2, hy = height - 26;
            graphics.drawManaged(() -> {
                HudGlyphs.tag(graphics, hx + FULL_EMBLEM - 8, hx + FULL_EMBLEM + FULL_TAG + textWidth, hy + 2, 20, false, color, ink);
                HudGlyphs.hexEmblem(graphics, hx, hy, FULL_EMBLEM, 24, 8, color, ink);
                HudGlyphs.diamond(graphics, hx + FULL_EMBLEM / 2, hy + 12, 9, HudGlyphs.ink(color, .22f));
                graphics.fill(hx + 8, hy + 12, hx + 9, hy + 13, HudGlyphs.ink(color, .8f));
                graphics.fill(hx + FULL_EMBLEM - 9, hy + 12, hx + FULL_EMBLEM - 8, hy + 13, HudGlyphs.ink(color, .8f));
                if (core.isEmpty()) emptyCore(graphics, hx + FULL_EMBLEM / 2, hy + 12, color);
            });
            if (!core.isEmpty()) graphics.renderItem(core, hx + FULL_EMBLEM / 2 - 8, hy + 4);
            graphics.drawString(font, name, hx + FULL_EMBLEM + 4, hy + 4, 0xfff4ecda);
            graphics.drawString(font, hint, hx + FULL_EMBLEM + 4, hy + 13, HudGlyphs.ink(WandHudPainter.brighten(color, .40f), .95f));
        } else if (room >= SMALL_EMBLEM + SMALL_TAG + textWidth) {
            // Compact tier, mirroring the SAN card: small emblem with the core name and key hint still on its tag.
            int hx = 2, hy = height - 22;
            graphics.drawManaged(() -> {
                HudGlyphs.tag(graphics, hx + SMALL_EMBLEM - 6, hx + SMALL_EMBLEM + SMALL_TAG + textWidth, hy, 21, false, color, ink);
                HudGlyphs.hexEmblem(graphics, hx, hy, SMALL_EMBLEM, 20, 6, color, ink);
                if (core.isEmpty()) emptyCore(graphics, hx + SMALL_EMBLEM / 2, hy + 10, color);
            });
            if (!core.isEmpty()) graphics.renderItem(core, hx + SMALL_EMBLEM / 2 - 8, hy + 2);
            graphics.drawString(font, name, hx + SMALL_EMBLEM + 3, hy + 2, 0xfff4ecda);
            graphics.drawString(font, hint, hx + SMALL_EMBLEM + 3, hy + 11, HudGlyphs.ink(WandHudPainter.brighten(color, .40f), .95f));
        } else {
            // Too narrow for words: the emblem alone still shows which core is socketed.
            int hx = 2, hy = height - 22;
            graphics.drawManaged(() -> {
                HudGlyphs.hexEmblem(graphics, hx, hy, SMALL_EMBLEM, 20, 6, color, ink);
                if (core.isEmpty()) emptyCore(graphics, hx + SMALL_EMBLEM / 2, hy + 10, color);
            });
            if (!core.isEmpty()) graphics.renderItem(core, hx + SMALL_EMBLEM / 2 - 8, hy + 2);
        }
    }

    private static void emptyCore(GuiGraphics graphics, int cx, int cy, int color) {
        HudGlyphs.diamond(graphics, cx, cy, 4, HudGlyphs.ink(color, .74f));
        HudGlyphs.diamond(graphics, cx, cy, 2, HudGlyphs.ink(0x28242c, 1f));
    }
}
