package com.example.akaishi.forbidden.mixin;

import net.minecraft.client.GuiMessage;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

/** Read-only view of the wrapped lines the vanilla chat HUD can actually draw. */
@Mixin(ChatComponent.class)
public interface CodexChatAccess {
    @Accessor("trimmedMessages")
    List<GuiMessage.Line> forbiddenHex$chatLines();

    @Accessor("chatScrollbarPos")
    int forbiddenHex$chatScroll();

    @Invoker("getLineHeight")
    int forbiddenHex$chatLineHeight();
}
