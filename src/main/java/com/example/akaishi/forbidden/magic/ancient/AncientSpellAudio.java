package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.engine.EngineNetwork;
import com.example.akaishi.forbidden.sound.AncientSpellSoundCatalog;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

/** One-shot feedback for confirmed actions that still use the legacy visual transport. */
public final class AncientSpellAudio {
    private static final ResourceLocation CHANNEL = new ResourceLocation("forbidden_hex", "ancient_spell_audio");
    public record Playback(ResourceLocation dimension, String cue, Vec3 position) { }

    private AncientSpellAudio() { }

    static void at(ServerLevel level, Vec3 position, String cue) {
        for (ServerPlayer player : level.players()) {
            if (player.position().distanceToSqr(position) <= 32d * 32d) send(player, position, cue);
        }
    }

    static void privateCue(ServerPlayer player, String cue) {
        send(player, player.position(), cue);
    }

    private static void send(ServerPlayer player, Vec3 at, String cue) {
        if (player.connection == null || !player.connection.connection.isConnected()) return;
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        buffer.writeResourceLocation(player.level().dimension().location()).writeUtf(cue, 64)
                .writeDouble(at.x).writeDouble(at.y).writeDouble(at.z);
        EngineNetwork.sendToPlayer(player, CHANNEL, buffer);
    }

    public static void registerClient(Consumer<Playback> receiver) {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, CHANNEL, (buffer, context) -> {
            ResourceLocation dimension = buffer.readResourceLocation();
            String cue = buffer.readUtf(64);
            Vec3 at = new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
            if (buffer.isReadable() || !AncientSpellSoundCatalog.cues().contains(cue)
                    || !Double.isFinite(at.x) || !Double.isFinite(at.y) || !Double.isFinite(at.z)) return;
            context.queue(() -> receiver.accept(new Playback(dimension, cue, at)));
        });
    }
}
