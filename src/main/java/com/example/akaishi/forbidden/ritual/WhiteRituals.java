package com.example.akaishi.forbidden.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.CropBlock;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;

public final class WhiteRituals implements ManuscriptRite {
    private static final Map<Item, String> BIOMES = Map.of(Items.CACTUS, "minecraft:desert",
            Items.SNOWBALL, "minecraft:snowy_plains", Items.OAK_SAPLING, "minecraft:forest");
    private static final Set<String> CLOCK = Set.of("white_change_moon_phase", "white_skip_day",
            "white_call_blood_moon", "white_dimension_haste", "white_dimension_slow");

    @Override
    public @Nullable Component prepare(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        if (!RitualRuntime.canAct(level, core, actor)) return RitualRuntime.msg("white_permission");
        var hand = actor.getOffhandItem();
        if (CLOCK.contains(type)) {
            state.putLong("Clock", WhiteRitualWorld.revision(level));
            if (type.equals("white_call_blood_moon")) state.putLong("Weather", RitualWeather.revision(level));
        }
        switch (type) {
            case "white_change_moon_phase" -> {
                if (!hand.is(Items.AMETHYST_SHARD) || hand.getCount() > 8 || hand.isEmpty())
                    return RitualRuntime.msg("white_select_moon");
                state.putInt("Phase", hand.getCount() - 1);
            }
            case "white_change_biome", "white_call_ore", "white_call_animals" -> {
                var options = switch (type) {
                    case "white_change_biome" -> BIOMES;
                    case "white_call_ore" -> WhiteRitualHarvest.ORES;
                    default -> WhiteRitualHarvest.FEEDS;
                };
                var selected = options.get(hand.getItem());
                if (selected == null) return RitualRuntime.msg(switch (type) {
                    case "white_change_biome" -> "white_select_biome";
                    case "white_call_ore" -> "white_select_ore";
                    default -> "white_select_animal";
                });
                state.putString("Choice", selected);
            }
            case "white_waystone_bearings" -> {
                var target = WaystoneTarget.find(level, core, actor);
                if (target == null || !target.valid(level)) return RitualRuntime.msg("white_waystone");
                state.put("Waystone", target.save());
            }
        }
        return validate(level, core, actor, type, state);
    }

    @Override
    public @Nullable Component check(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        if (!RitualRuntime.canAct(level, core, actor)) return RitualRuntime.msg("white_permission");
        if (CLOCK.contains(type)) return clock(level, type, state);
        if (type.equals("white_waystone_bearings") && !hasWaystone(level, core, actor, state))
            return RitualRuntime.msg("white_waystone");
        return null;
    }

    private static boolean hasWaystone(ServerLevel level, BlockPos core, Player actor, CompoundTag state) {
        var target = WaystoneTarget.read(state.getCompound("Waystone"));
        var now = WaystoneTarget.find(level, core, actor);
        return target != null && now != null && target.dimension().equals(now.dimension())
                && target.pos().equals(now.pos()) && target.stoneId().equals(now.stoneId()) && target.valid(level);
    }

    private static @Nullable Component clock(ServerLevel level, String type, CompoundTag state) {
        if (level != level.getServer().overworld() || !level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT))
            return RitualRuntime.msg("white_clock_dimension");
        if (WhiteRitualWorld.clockBusy(level) || WhiteRitualWorld.revision(level) != state.getLong("Clock"))
            return RitualRuntime.msg("white_clock_busy");
        if (type.equals("white_call_blood_moon")) {
            if (RitualWeather.revision(level) != state.getLong("Weather")) return RitualRuntime.msg("weather_superseded");
            if (!WhiteRitualWorld.night(level)) return RitualRuntime.msg("white_need_night");
        }
        if (type.equals("white_skip_day") && Math.floorMod(level.getDayTime(), 24000L) >= 13000)
            return RitualRuntime.msg("white_need_day");
        if (type.equals("white_change_moon_phase") && level.getMoonPhase() == state.getInt("Phase"))
            return RitualRuntime.msg("white_same_moon");
        return null;
    }

    private @Nullable Component validate(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        var refusal = check(level, core, actor, type, state);
        if (refusal != null) return refusal;
        String choice = state.getString("Choice");
        return switch (type) {
            case "white_change_biome" -> WhiteRitualBiomes.get(level).change(level, core, actor, choice, false)
                    ? null : RitualRuntime.msg("white_biome_area");
            case "white_call_ore" -> WhiteRitualHarvest.stones(level, core, actor).isEmpty()
                    ? RitualRuntime.msg("white_no_stone") : null;
            case "white_hasten_growth" -> WhiteRitualHarvest.crops(level, core, actor, 1).isEmpty()
                    ? RitualRuntime.msg("white_no_crops") : null;
            case "white_hasten_breeding" -> WhiteRitualHarvest.animals(level, core, actor).isEmpty()
                    ? RitualRuntime.msg("white_no_breeders") : null;
            case "white_call_animals" -> !WhiteRitualHarvest.ANIMALS.containsKey(choice)
                    || WhiteRitualHarvest.landing(level, core, actor, WhiteRitualHarvest.ANIMALS.get(choice)) == null
                    ? RitualRuntime.msg("white_no_landing") : null;
            case "white_restore_mana", "white_restore_sanity" ->
                    WhiteRitualHarvest.patients(level, core, type.equals("white_restore_mana")).isEmpty()
                            ? RitualRuntime.msg("white_no_patients") : null;
            case "white_local_haste", "white_local_slow" -> WhiteRitualWorld.get(level).fieldAvailable(level, core)
                    ? null : RitualRuntime.msg("white_field_overlap");
            default -> null;
        };
    }

    @Override
    public @Nullable Component describe(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        return switch (type) {
            case "white_change_moon_phase" -> RitualRuntime.msg("white_moon_preview", state.getInt("Phase") + 1,
                    Math.floorMod(state.getInt("Phase") - level.getMoonPhase(), 8));
            case "white_change_biome" -> RitualRuntime.msg("white_biome_preview",
                    Component.translatable("biome." + state.getString("Choice").replace(':', '.')));
            case "white_waystone_bearings" -> RitualRuntime.msg("white_bearings_preview");
            case "white_restore_mana" -> RitualRuntime.msg("white_mana_preview");
            case "white_hasten_breeding" -> RitualRuntime.msg("white_breeding_preview");
            case "white_call_ore" -> RitualRuntime.msg("white_ore_preview",
                    Component.translatable("block.minecraft." + state.getString("Choice") + "_ore"));
            case "white_local_haste", "white_local_slow" -> RitualRuntime.msg("white_local_preview");
            default -> null;
        };
    }

    @Override
    public @Nullable Component apply(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        Component refusal = validate(level, core, actor, type, state);
        if (refusal != null) return refusal;
        String choice = state.getString("Choice");
        switch (type) {
            case "white_change_moon_phase" -> {
                int days = Math.floorMod(state.getInt("Phase") - level.getMoonPhase(), 8);
                level.setDayTime(level.getDayTime() + days * 24000L);
                WhiteRitualWorld.advanceRevision(level);
            }
            case "white_skip_day" -> {
                level.setDayTime(level.getDayTime() + 13000L - Math.floorMod(level.getDayTime(), 24000L));
                WhiteRitualWorld.advanceRevision(level);
            }
            case "white_call_blood_moon" -> WhiteRitualWorld.get(level).startClock(level, 0);
            case "white_dimension_haste", "white_dimension_slow" ->
                    WhiteRitualWorld.get(level).startClock(level, type.equals("white_dimension_haste") ? 1 : -1);
            case "white_local_haste", "white_local_slow" ->
                    WhiteRitualWorld.get(level).addField(level, core, actor, type.equals("white_local_haste") ? 1 : -1);
            case "white_change_biome" -> {
                if (!WhiteRitualBiomes.get(level).change(level, core, actor, choice, true))
                    return RitualRuntime.msg("white_biome_area");
            }
            case "white_call_ore" -> {
                if (!WhiteRitualHarvest.ORES.containsValue(choice) || !WhiteRitualHarvest.formOre(level, core, actor, choice))
                    return RitualRuntime.msg("white_no_stone");
            }
            case "white_waystone_bearings" -> {
                var target = WaystoneTarget.read(state.getCompound("Waystone"));
                if (target == null) return RitualRuntime.msg("white_waystone");
                int dx = target.pos().getX() - core.getX();
                int dz = target.pos().getZ() - core.getZ();
                actor.displayClientMessage(RitualRuntime.msg("white_bearings", dx, dz, Math.round(Math.hypot(dx,dz))), false);
            }
            case "white_hasten_growth" -> {
                for (BlockPos pos : WhiteRitualHarvest.crops(level, core, actor, 8)) {
                    var crop = level.getBlockState(pos);
                    ((CropBlock) crop.getBlock()).growCrops(level, pos, crop);
                }
            }
            case "white_hasten_breeding" -> WhiteRitualHarvest.animals(level, core, actor)
                    .forEach(animal -> animal.setAge(Math.max(0, animal.getAge() - 1200)));
            case "white_call_animals" -> {
                if (!WhiteRitualHarvest.summon(level, core, actor, choice)) return RitualRuntime.msg("white_no_landing");
            }
            case "white_restore_sanity", "white_restore_mana" -> {
                boolean mana = type.equals("white_restore_mana");
                WhiteRitualHarvest.patients(level, core, mana).forEach(player -> WhiteRitualHarvest.recover(player, mana));
            }
            default -> { return RitualRuntime.msg("unknown"); }
        }
        return null;
    }
}
