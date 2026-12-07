package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.ritual.data.RitualDefinition.Outcome;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

/** Uses authoritative weather flags. The saved revision invalidates competing runs, including after a restart. */
final class RitualWeather extends SavedData {
    private static final String DATA_NAME = "forbidden_hex_ritual_weather";
    private long revision;

    private RitualWeather() {
    }

    private static RitualWeather load(CompoundTag tag) {
        RitualWeather data = new RitualWeather();
        data.revision = tag.getLong("Revision");
        return data;
    }

    static long revision(ServerLevel level) {
        return weatherData(level).revision;
    }

    private static RitualWeather weatherData(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(RitualWeather::load, RitualWeather::new, DATA_NAME);
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putLong("Revision", revision);
        return tag;
    }

    @Nullable
    static Component check(ServerLevel level, BlockPos core, @Nullable Player player, Outcome.Weather outcome) {
        // DerivedLevelData in the other dimensions does not own the vanilla weather timers.
        if (level != level.getServer().overworld() || !level.dimensionType().hasSkyLight()) {
            return RitualRuntime.msg("weather_dimension");
        }
        if (!RitualRuntime.canAct(level, core, player)
                || !level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE)) {
            return RitualRuntime.msg("weather_permission");
        }
        if (level.getLevelData().isRaining() == outcome.rain()) return RitualRuntime.msg("weather_changed");
        return null;
    }

    static Component preview(ServerLevel level, Outcome.Weather outcome) {
        var data = level.getLevelData();
        String current = data.isRaining() ? (data.isThundering() ? "thunder" : "rain") : "clear";
        return RitualRuntime.msg("weather_preview", state(current), state(outcome.rain() ? "rain" : "clear"),
                outcome.durationSeconds());
    }

    static void apply(ServerLevel level, Outcome.Weather outcome) {
        int duration = outcome.durationSeconds() * 20;
        level.setWeatherParameters(outcome.rain() ? 0 : duration, outcome.rain() ? duration : 0,
                outcome.rain(), false);
        RitualWeather data = weatherData(level);
        data.revision++;
        data.setDirty();
    }

    private static Component state(String id) {
        return RitualRuntime.msg("weather_" + id);
    }
}