package com.example.akaishi.forbidden.familiar.info;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public final class FamiliarBookNetwork {
    private static final ResourceLocation ACTION = new ResourceLocation(AkaishiMod.MOD_ID, "familiar_book_action");
    private FamiliarBookNetwork() {}

    static void register() {
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, ACTION, (buf, context) -> {
            int menuId = buf.readVarInt();
            int entityId = buf.readVarInt();
            FamiliarBookSkill skill = FamiliarBookSkill.byId(buf.readUtf(48));
            int slot = buf.readByte();
            String recipe = slot == -2 && skill == FamiliarBookSkill.CRAFT_SUPPLIES ? buf.readUtf(256) : "";
            context.queue(() -> {
                if (context.getPlayer() instanceof ServerPlayer player && player.containerMenu instanceof FamiliarInfoMenu menu
                        && menu.containerId == menuId && menu.familiarId() == entityId) menu.applyBookAction(player, skill, slot, recipe);
            });
        });
    }

    public static void request(FamiliarInfoMenu menu, FamiliarBookSkill skill, int slot) {
        request(menu,skill,slot,"");
    }

    public static void request(FamiliarInfoMenu menu, FamiliarBookSkill skill, int slot,String recipe) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(menu.containerId);
        buf.writeVarInt(menu.familiarId());
        buf.writeUtf(skill.id(), 48);
        buf.writeByte(slot);
        if (slot == -2 && skill == FamiliarBookSkill.CRAFT_SUPPLIES) buf.writeUtf(recipe,256);
        NetworkManager.sendToServer(ACTION, buf);
    }
}
