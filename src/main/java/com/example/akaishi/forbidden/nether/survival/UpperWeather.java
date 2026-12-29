package com.example.akaishi.forbidden.nether.survival;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.ember.EmberConstruction;
import com.example.akaishi.forbidden.engine.EngineNetwork;
import com.example.akaishi.forbidden.engine.LevelTasks;
import com.example.akaishi.forbidden.nether.worldgen.EmberBasins;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.tags.FluidTags;
import java.util.LinkedHashMap;
import java.util.Optional;
import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import static net.minecraft.commands.Commands.literal;

public final class UpperWeather {
    public enum Phase { CLEAR, WIND, RAIN, STORM, DRIPPING }
    public static final ResourceLocation CHANNEL = UpperFluidContent.id("upper_weather");
    private static final String SAVE = "forbidden_hex_upper_weather";
    private UpperWeather() {}

    public static final class Forecast extends SavedData {
        // Per-level, bounded and deliberately absent from saved weather data.
        private final LinkedHashMap<ChunkPos, Optional<BlockPos>> vents = new LinkedHashMap<>(128, .75f, true);

        private void writeVents(ServerLevel level, BlockPos viewer, FriendlyByteBuf buf) {
            int countIndex = buf.writerIndex();
            buf.writeByte(0);
            if (level.dimension() != EmberGate.EMBER || viewer.getY() < 0) return;
            int count = 0;
            // At most two 320-block cells per axis. Never load a chunk for the skyline.
            for (int x = Math.floorDiv(viewer.getX()-160,320); x <= Math.floorDiv(viewer.getX()+160,320); x++) {
                for (int z = Math.floorDiv(viewer.getZ()-160,320); z <= Math.floorDiv(viewer.getZ()+160,320); z++) {
                    var key = new ChunkPos(x*20,z*20);
                    var candidate = vents.computeIfAbsent(key, cell -> EmberBasins.ventSurface(level, cell));
                    if (vents.size() > 128) vents.remove(vents.keySet().iterator().next());
                    if (candidate.isEmpty()) continue;
                    BlockPos p = candidate.get();
                    if (Math.hypot(p.getX()-viewer.getX(), p.getZ()-viewer.getZ()) > 160
                            || !level.hasChunkAt(p) || !level.getFluidState(p).is(FluidTags.LAVA)
                            || !exposed(level, p.above()) || EmberConstruction.nearby(level, p)) continue;
                    buf.writeBlockPos(p);
                    count++;
                }
            }
            buf.setByte(countIndex, count);
        }
        private Phase phase = Phase.CLEAR;
        private int remaining = 7200;
        private EmberDisturbance disturbance;

        private static Forecast load(CompoundTag tag) {
            var result = new Forecast();
            result.phase = Phase.values()[Math.floorMod(tag.getInt("Phase"), Phase.values().length)];
            result.remaining = Math.max(1, tag.getInt("Remaining"));
            for (var candidate : EmberDisturbance.values())
                if (candidate.name().equals(tag.getString("Disturbance"))) result.disturbance = candidate;
            return result;
        }

        @Override public CompoundTag save(CompoundTag tag) {
            tag.putInt("Phase", phase.ordinal());
            tag.putInt("Remaining", remaining);
            if (disturbance != null) tag.putString("Disturbance", disturbance.name());
            return tag;
        }

        private void set(Phase next, ServerLevel level) {
            if (disturbance != null) disturbance.finish(level);
            disturbance = null;
            phase = next;
            remaining = switch (next) {
                case CLEAR -> 9000 + level.random.nextInt(18001);
                case WIND -> 300 + level.random.nextInt(401);
                case RAIN -> 1800 + level.random.nextInt(3001);
                case STORM -> 1200 + level.random.nextInt(2401);
                case DRIPPING -> 200 + level.random.nextInt(201);
            };
            setDirty();
            sync(level, next);
        }
    }

    private static Forecast data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(Forecast::load, Forecast::new, SAVE);
    }

    public static void register() {
        LevelTasks.register("nether.upper_weather", UpperWeather::tick);
        MinecraftForge.EVENT_BUS.addListener(UpperWeather::commands);
    }

    private static void commands(RegisterCommandsEvent event) {
        var command = literal("fh_upper_weather").requires(s -> s.hasPermission(2));
        for (Phase phase : Phase.values()) {
            command.then(literal(phase.name().toLowerCase(java.util.Locale.ROOT)).executes(ctx -> {
                var level = ctx.getSource().getLevel();
                if (!supported(level)) return 0;
                data(level).set(phase, level);
                return 1;
            }));
        }
        event.getDispatcher().register(command);
    }

    private static boolean supported(ServerLevel level) {
        return NetherSurvivalRules.isUpperHabitat(level.dimension(), level.getChunkSource().getGenerator(), 128);
    }

    public static boolean exposed(Level level, BlockPos air) {
        return (level.dimension() == EmberGate.EMBER || air.getY() >= 128 && level.dimension() == Level.NETHER)
                && !level.isOutsideBuildHeight(air) && level.hasChunkAt(air)
                && level.getHeight(Heightmap.Types.MOTION_BLOCKING, air.getX(), air.getZ()) <= air.getY();
    }

    public static boolean rainingAt(Level level, BlockPos air) {
        if (!(level instanceof ServerLevel server) || !supported(server) || !exposed(level, air)) return false;
        Phase phase = data(server).phase;
        return phase == Phase.RAIN || phase == Phase.STORM;
    }

    static boolean windy(ServerLevel level) {
        return supported(level) && data(level).phase == Phase.WIND;
    }

    public static boolean thunderingAt(Level level, BlockPos air) {
        return level instanceof ServerLevel server && supported(server) && exposed(level, air)
                && data(server).phase == Phase.STORM;
    }

    static boolean receding(ServerLevel level, boolean molten) {
        if (level.dimension() != EmberGate.EMBER || !level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return false;
        var forecast = data(level);
        return forecast.disturbance == (molten ? EmberDisturbance.LAVA_TIDE : EmberDisturbance.HARBOR_TIDE)
                && forecast.remaining / 20 > 40;
    }

    private static void tick(ServerLevel level) {
        if (!supported(level)) return;
        var forecast = data(level);
        long now = level.getGameTime();
        var previous = forecast.disturbance;
        boolean cycling = level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE);
        if (!cycling && forecast.disturbance != null) {
            forecast.disturbance.finish(level);
            forecast.disturbance = null;
            forecast.setDirty();
        }
        if (now % 20 == 0 && cycling) {
            forecast.remaining -= 20;
            if (level.dimension() == EmberGate.EMBER && forecast.phase == Phase.CLEAR) {
                if (forecast.remaining / 20 == 120)
                    forecast.disturbance = EmberDisturbance.choose(level);
                if (forecast.disturbance != null) {
                    int seconds = forecast.remaining / 20 - 30;
                    if (seconds > 0 && forecast.disturbance.available(level)) forecast.disturbance.tick(level, seconds);
                    else {
                        forecast.disturbance.finish(level);
                        forecast.disturbance = null;
                    }
                }
            }
            forecast.setDirty();
            if (forecast.remaining <= 0) forecast.set(switch (forecast.phase) {
                case CLEAR -> Phase.WIND;
                case WIND -> Phase.RAIN;
                case RAIN -> level.random.nextInt(4) == 0 ? Phase.STORM : Phase.DRIPPING;
                case STORM -> Phase.DRIPPING;
                case DRIPPING -> Phase.CLEAR;
            }, level);
        }
        // Also catches joining, dimension changes and client world replacement.
        if (now % 40 == 0 || previous != forecast.disturbance
                || (forecast.disturbance != null && forecast.remaining / 20 == 100 && now % 20 == 0))
            sync(level, forecast.phase);
        if (forecast.phase == Phase.STORM && now % 20 == 0 && level.random.nextInt(35) == 0)
            strikeNearPlayer(level);
    }

    private static void sync(ServerLevel level, Phase phase) {
        var forecast = data(level);
        for (var player : level.players()) {
            var buf = new FriendlyByteBuf(Unpooled.buffer());
            buf.writeEnum(phase);
            buf.writeResourceLocation(level.dimension().location());
            buf.writeUtf(forecast.disturbance == null ? "" : forecast.disturbance.name(), 32);
            buf.writeByte(forecast.disturbance == null ? 0 : Math.max(0, forecast.remaining / 20 - 30));
            forecast.writeVents(level, player.blockPosition(), buf);
            EngineNetwork.sendToPlayer(player, CHANNEL, buf);
        }
    }

    private static void strikeNearPlayer(ServerLevel level) {
        var players = level.players().stream().filter(p -> !p.isSpectator()
                && (level.dimension() == EmberGate.EMBER ? exposed(level, p.blockPosition()) : p.getY() >= 128)).toList();
        if (players.isEmpty()) return;
        var center = players.get(level.random.nextInt(players.size())).blockPosition();
        var column = center.offset(level.random.nextInt(97) - 48, 0, level.random.nextInt(97) - 48);
        if (!level.hasChunkAt(column)) return;
        var surface = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);
        if (!exposed(level, surface)) return;
        var target = level.getPoiManager().findClosest(poi -> poi.is(PoiTypes.LIGHTNING_ROD),
                p -> exposed(level, p.above()), surface, 128, PoiManager.Occupancy.ANY)
                .map(BlockPos::above).orElse(surface);
        var bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null) {
            bolt.moveTo(Vec3.atBottomCenterOf(target));
            level.addFreshEntity(bolt);
        }
    }
}
