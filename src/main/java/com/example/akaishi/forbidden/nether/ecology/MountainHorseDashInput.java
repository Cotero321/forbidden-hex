package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.engine.EngineNetwork;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public final class MountainHorseDashInput {
    private static final ResourceLocation CHANNEL = new ResourceLocation(AkaishiMod.MOD_ID, "mount_dash");
    private MountainHorseDashInput() { }

    public static void register() {
        EngineNetwork.registerC2S(CHANNEL, (payload, context) -> {
            if (payload.isReadable()) {
                EngineNetwork.rejectC2S(CHANNEL, "unexpected_payload");
                return;
            }
            context.queue(() -> {
                if (context.getPlayer() instanceof ServerPlayer player
                        && player.getVehicle() instanceof WitheredMountainHorseEntity horse) horse.requestDash(player);
            });
        });
    }

    public static void send() { EngineNetwork.sendToServer(CHANNEL, new FriendlyByteBuf(Unpooled.buffer(0))); }
}