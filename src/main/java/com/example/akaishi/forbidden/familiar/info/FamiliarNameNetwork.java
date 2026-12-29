package com.example.akaishi.forbidden.familiar.info;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.engine.EngineNetwork;
import com.example.akaishi.forbidden.familiar.core.FamiliarData;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public final class FamiliarNameNetwork {
    private static final ResourceLocation RENAME = new ResourceLocation(AkaishiMod.MOD_ID, "familiar_rename");

    private FamiliarNameNetwork() {}

    static void register() {
        EngineNetwork.registerC2S(RENAME, (buffer, context) -> {
            int menuId = buffer.readVarInt();
            int entityId = buffer.readVarInt();
            String name = buffer.readUtf(FamiliarData.MAX_NAME_LENGTH);
            context.queue(() -> {
                if (context.getPlayer() instanceof ServerPlayer player
                        && player.containerMenu instanceof FamiliarInfoMenu menu
                        && menu.containerId == menuId && menu.familiarId() == entityId) {
                    menu.rename(player, name);
                }
            });
        });
    }

    public static void requestRename(FamiliarInfoMenu menu, String name) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        buffer.writeVarInt(menu.containerId);
        buffer.writeVarInt(menu.familiarId());
        buffer.writeUtf(name, FamiliarData.MAX_NAME_LENGTH);
        EngineNetwork.sendToServer(RENAME, buffer);
    }
}
