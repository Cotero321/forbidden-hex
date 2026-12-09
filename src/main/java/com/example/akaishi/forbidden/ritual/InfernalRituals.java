package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.api.sanity.SanityChangeSource;
import com.example.akaishi.forbidden.magic.MagicState;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.ExactValue;
import com.example.akaishi.forbidden.magic.rework.LegacyResourceProjection;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

public final class InfernalRituals implements ManuscriptRite {
    static final String BLOOD = "red_blood_to_mana";
    static final String WAGER = "red_sanity_wager";
    static final String PACT = "red_death_pact";
    static final String HARVEST = "red_soul_harvest";
    static final String WARD = "red_flame_ward";
    static final String RAIN = "red_ember_rain";
    static final String SCORCH = "red_scorched_ground";
    static final String WRAITH = "red_summon_wraith";
    static final String BIND = "red_soul_subjugate";
    static final String SKELETON = "red_call_wither_skeleton";
    static final String METEOR = "red_meteor_strike";

    static Component message(String key, Object... arguments) {
        return Component.translatable("message.forbidden_hex.infernal." + key, arguments);
    }

    @Override
    public @Nullable Component prepare(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        return switch (type) {
            case BLOOD -> blood(actor, state, false);
            case WAGER -> InfernalRitualPacts.checkWager(actor);
            case PACT -> InfernalRitualPacts.checkPact(actor);
            case BIND -> InfernalRitualFollowers.bind(level, core, actor, state, false);
            case WRAITH, SKELETON -> InfernalRitualFollowers.summon(level, core, actor, type, false);
            case METEOR -> InfernalRitualMeteor.target(level, core, actor, state, true);
            default -> null;
        };
    }

    @Override
    public void started(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        if (type.equals(WAGER)) SanityServiceImpl.instance().debitInternal(actor, 15, SanityChangeSource.EXTERNAL);
    }

    @Override
    public @Nullable Component describe(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        return switch (type) {
            case BLOOD -> message("blood_quote", state.getInt("HalfHealth") * 0.5F, state.getInt("HalfHealth") * 5);
            case WAGER -> message("san_cost");
            case METEOR -> state.contains("StonePos") ? message("impact_at", BlockPos.of(state.getLong("StonePos")).toShortString()) : null;
            default -> null;
        };
    }

    @Override
    public @Nullable Component check(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        if (!type.equals(METEOR)) return null;
        Component problem = InfernalRitualMeteor.target(level, core, actor, state, false);
        if (problem == null && level.getBlockEntity(core) instanceof RitualCoreBlockEntity block
                && block.run() != null && block.run().stage() == 2) {
            InfernalRitualMeteor.warn(level, core, BlockPos.of(state.getLong("StonePos")), block.run().second(), state);
        }
        return problem;
    }

    @Override
    public @Nullable Component apply(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        return switch (type) {
            case BLOOD -> blood(actor, state, true);
            case WAGER -> InfernalRitualPacts.startWager(actor);
            case PACT -> InfernalRitualPacts.startPact(actor);
            case BIND -> InfernalRitualFollowers.bind(level, core, actor, state, true);
            case WRAITH, SKELETON -> InfernalRitualFollowers.summon(level, core, actor, type, true);
            case METEOR -> InfernalRitualMeteor.impact(level, core, actor, state);
            default -> null;
        };
    }

    private static @Nullable Component blood(Player actor, CompoundTag state, boolean apply) {
        MagicState magic = MagicStates.state(actor);
        if (magic == null) return message("mana_full");
        int pool = MagicStates.POOL_LIFE;
        var room = LegacyResourceProjection.importFiniteFloat(magic.poolCapacity(MagicStates.sourceOfPool(pool))).subtract(magic.poolExact(pool))
                .clamp(ExactValue.ZERO, ExactValue.of(40)).divide(5);
        int units = room.numerator().divide(room.denominator()).intValueExact();
        if (apply) units = Math.min(units, state.getInt("HalfHealth"));
        if (units <= 0) return message("mana_full");
        float hp = units * 0.5F;
        if (actor.getHealth() <= hp) return message("blood_low");
        if (apply) {
            actor.setHealth(actor.getHealth() - hp);
            magic.addPoolExact(pool, ExactValue.of(5L * units));
        } else {
            state.putInt("HalfHealth", units);
        }
        return null;
    }

    @Override
    public int sustainSeconds(String type, CompoundTag state) {
        return switch (type) {
            case HARVEST -> 300;
            case WARD -> 180;
            case RAIN -> 30;
            case SCORCH -> 1200;
            default -> 0;
        };
    }

    @Override
    public int sustainRate(String type, CompoundTag state) {
        return switch (type) {
            case HARVEST, SCORCH -> 1;
            case WARD -> 2;
            case RAIN -> 4;
            default -> 0;
        };
    }

    @Override
    public void pulse(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state, int elapsedSeconds) {
        InfernalRitualFields.paid(level, core, actor, type);
    }

    @Override
    public void stopped(ServerLevel level, BlockPos core, String type, CompoundTag state) {
        InfernalRitualFields.stopped(level, core);
        if (type.equals(METEOR)) InfernalRitualMeteor.clear(level, state);
    }
}
