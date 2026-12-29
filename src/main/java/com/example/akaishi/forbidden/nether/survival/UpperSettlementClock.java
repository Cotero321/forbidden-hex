package com.example.akaishi.forbidden.nether.survival;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.engine.EngineNetwork;
import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.SleepingTimeCheckEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import java.util.List;
import java.util.WeakHashMap;

/** The upper sky has its own dawn offset. Never write to the shared overworld time/weather. */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID)
public final class UpperSettlementClock extends SavedData {
    private static final ResourceLocation CHANNEL = new ResourceLocation(AkaishiForbiddenMod.MOD_ID, "upper_clock");
    private static final WeakHashMap<Level, Integer> CLIENT_OFFSETS = new WeakHashMap<>();
    private int offset;

    private static UpperSettlementClock data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(tag -> {
            UpperSettlementClock clock = new UpperSettlementClock();
            clock.offset = Math.floorMod(tag.getInt("Offset"), 24000);
            return clock;
        }, UpperSettlementClock::new, "forbidden_hex_upper_clock");
    }

    @Override public CompoundTag save(CompoundTag tag) { tag.putInt("Offset", offset); return tag; }

    public static long time(Level level) {
        // Ember has a real sky. Match its native day/night cycle and bed vote.
        if (level.dimension() == EmberGate.EMBER) return level.getDayTime();
        int shift = level instanceof ServerLevel server ? data(server).offset : CLIENT_OFFSETS.getOrDefault(level, 0);
        return level.getDayTime() + shift;
    }

    public static boolean isNight(Level level) { return Math.floorMod(time(level), 24000) >= 12542; }

    private static boolean sleepingHere(ServerPlayer player) {
        return player.isSleeping() && player.getSleepingPos().filter(p ->
                player.level().getBlockState(p).getBlock() instanceof EmberWoolBedBlock).isPresent();
    }

    @SubscribeEvent public static void sleepTime(SleepingTimeCheckEvent event) {
        var level = event.getEntity().level();
        if (level instanceof ServerLevel server && event.getSleepingLocation().filter(pos ->
                NetherSurvivalRules.isUpperHabitat(server.dimension(), server.getChunkSource().getGenerator(), pos.getY())
                && server.getBlockState(pos).getBlock() instanceof EmberWoolBedBlock).isPresent())
            event.setResult(isNight(level) ? Event.Result.ALLOW : Event.Result.DENY);
    }

    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)
                || level.dimension() != Level.NETHER || level.players().isEmpty()
                || level.getGameTime() % 5 != 0 || level.players().stream().noneMatch(UpperSettlementClock::sleepingHere)) return;
        List<ServerPlayer> upper = level.players().stream().filter(player -> !player.isSpectator()
                && NetherSurvivalRules.isUpperHabitat(level.dimension(), level.getChunkSource().getGenerator(), player.getBlockY())).toList();
        List<ServerPlayer> sleepers = upper.stream().filter(UpperSettlementClock::sleepingHere).toList();
        int percent = level.getGameRules().getInt(GameRules.RULE_PLAYERS_SLEEPING_PERCENTAGE);
        int required = Math.max(1, (int) Math.ceil(upper.size() * percent / 100.0));
        // Settle before vanilla's 100-tick full-level sleep vote.
        if (!isNight(level) || sleepers.stream().filter(p -> p.getSleepTimer() >= 80).count() < required) return;
        if (level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)) {
            var clock = data(level);
            clock.offset = Math.floorMod(-level.getDayTime(), 24000);
            clock.setDirty();
            level.players().forEach(UpperSettlementClock::sync);
        }
        sleepers.forEach(player -> player.stopSleepInBed(false, true));
    }

    private static void sync(ServerPlayer player) {
        if (player.level().dimension() != Level.NETHER) return;
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(data(player.serverLevel()).offset);
        EngineNetwork.sendToPlayer(player, CHANNEL, buf);
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) sync(p);
    }
    @SubscribeEvent public static void change(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) sync(p);
    }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) sync(p);
    }

    @Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Client {
        @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> NetworkManager.registerReceiver(NetworkManager.Side.S2C, CHANNEL, (buf, ctx) -> {
                int shift = buf.readVarInt();
                ctx.queue(() -> {
                    var player = ctx.getPlayer();
                    if (player == null) return;
                    var level = player.level();
                    if (level.dimension() == Level.NETHER) CLIENT_OFFSETS.put(level, shift);
                });
            }));
        }
    }
}
