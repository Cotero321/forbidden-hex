package com.example.akaishi.forbidden.magic.visual;

import com.example.akaishi.forbidden.engine.EngineNetwork;
import com.example.akaishi.forbidden.magic.cast.MagicCastSession;
import com.example.akaishi.forbidden.wand.WandItem;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import org.slf4j.LoggerFactory;

/** A launch cue sent after a wand delivery is accepted, independent of the audio setting. */
public final class WandReleaseVisual {
    private static final ResourceLocation CHANNEL = new ResourceLocation("forbidden_hex", "wand_release_visual_v1");
    private static long nextLog;

    public record Event(ResourceLocation dimension, int caster, InteractionHand hand, long tick, int ink, int source) { }

    private WandReleaseVisual() { }

    public static void registerClient(Consumer<Event> receiver) {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, CHANNEL, (buffer, context) -> {
            var event = new Event(buffer.readResourceLocation(), buffer.readVarInt(),
                    buffer.readEnum(InteractionHand.class), buffer.readLong(), buffer.readInt(), buffer.readInt());
            context.queue(() -> receiver.accept(event));
        });
    }

    public static void emit(ServerPlayer caster, MagicCastSession session) {
        var hand = session.carrierHand();
        if (hand == null || !(caster.getItemInHand(hand).getItem() instanceof WandItem)) return;
        try {
            var visual = SpellVisual.from(session.context());
            if (visual == null) return;
            var level = caster.serverLevel();
            for (var observer : level.players()) {
                if (observer.distanceToSqr(caster) > 64d * 64d) continue;
                if (!NetworkManager.canPlayerReceive(observer, CHANNEL)) continue;
                var buffer = new FriendlyByteBuf(Unpooled.buffer());
                buffer.writeResourceLocation(level.dimension().location());
                buffer.writeVarInt(caster.getId());
                buffer.writeEnum(hand);
                buffer.writeLong(level.getGameTime());
                buffer.writeInt(visual.inkRgb());
                buffer.writeInt(visual.sourceRgb());
                EngineNetwork.sendToPlayer(observer, CHANNEL, buffer);
            }
        } catch (RuntimeException error) {
            long now = System.nanoTime();
            if (nextLog == 0L || now - nextLog >= 0L) {
                nextLog = now + 30_000_000_000L;
                LoggerFactory.getLogger(WandReleaseVisual.class).warn("Could not send wand release visual", error);
            }
        }
    }
}
