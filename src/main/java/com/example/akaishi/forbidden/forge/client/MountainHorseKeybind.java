package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.forbidden.nether.ecology.MountainHorseDashInput;
import com.example.akaishi.forbidden.nether.ecology.WitheredMountainHorseEntity;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import org.lwjgl.glfw.GLFW;

public final class MountainHorseKeybind {
    private static final KeyMapping DASH = new KeyMapping("key.forbidden_hex.mount_dash", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, "key.category.forbidden_hex");
    private static boolean held;
    private MountainHorseKeybind() { }
    public static void registerKeyMapping(RegisterKeyMappingsEvent event) { event.register(DASH); }

    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        boolean clicked = false;
        while (DASH.consumeClick()) clicked = true;
        boolean down = DASH.isDown();
        boolean request = clicked && !held;
        held = down;
        var game = Minecraft.getInstance();
        if (request && game.screen == null && game.player != null && game.player.zza >= 0.15F
                && game.player.getVehicle() instanceof WitheredMountainHorseEntity horse
                && horse.isSaddled() && !horse.isDashing()) MountainHorseDashInput.send();
    }
}