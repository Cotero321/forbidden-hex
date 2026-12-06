package com.example.akaishi.forbidden.forge.client.visual;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraftforge.client.extensions.common.IClientMobEffectExtensions;

/** Reuse the native effect sprite; the registered rite effect keeps its own tooltip and duration. */
public final class RitualStatusIcons {
    private RitualStatusIcons() {}

    public static IClientMobEffectExtensions reuse(MobEffect icon) {
        return new IClientMobEffectExtensions() {
            @Override
            public boolean renderInventoryIcon(MobEffectInstance effect, EffectRenderingInventoryScreen<?> screen,
                                               GuiGraphics graphics, int x, int y, int z) {
                var sprite = Minecraft.getInstance().getMobEffectTextures().get(icon);
                graphics.blit(x, y, z, 18, 18, sprite);
                return true;
            }

            @Override
            public boolean renderGuiIcon(MobEffectInstance effect, Gui gui, GuiGraphics graphics, int x, int y,
                                         float z, float alpha) {
                var sprite = Minecraft.getInstance().getMobEffectTextures().get(icon);
                graphics.blit(x, y, (int) z, 18, 18, sprite, 1f, 1f, 1f, alpha);
                return true;
            }
        };
    }
}
