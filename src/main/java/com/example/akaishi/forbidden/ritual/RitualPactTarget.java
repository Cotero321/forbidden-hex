package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.ritual.pact.LifePact;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/** Reads the actual pedestal credential and rechecks the server-side target. */
public final class RitualPactTarget {
    private RitualPactTarget() {}

    record Credential(@Nullable LifePact.Identity identity, @Nullable Component refusal) {}

    public record Check(@Nullable LifePact.Identity identity, @Nullable LivingEntity target,
                        @Nullable Component refusal) {}

    static Credential read(ServerLevel level, BlockPos core, @Nullable LifePact.Identity lockedIdentity) {
        var pacts = RitualRuntime.pedestals(level, core).stream()
                .filter(pedestal -> LifePact.isPact(pedestal.offering())).toList();
        // The detailed travel conflict names two recipes. Only the permission-filtered layout check may show it.
        if (pacts.size() != 1) return new Credential(null, RitualRuntime.msg("travel_changed"));
        LifePact.ReadResult read = LifePact.read(pacts.get(0).offering());
        if (read.status() != LifePact.Status.OK) return new Credential(null, read.status().message());
        if (lockedIdentity != null && !lockedIdentity.equals(read.identity())) {
            return new Credential(null, RitualRuntime.msg("travel_changed"));
        }
        return new Credential(read.identity(), null);
    }

    public static Check check(ServerLevel level, BlockPos core, @Nullable Player actor,
                              @Nullable LifePact.Identity lockedIdentity, boolean allowPlayers, boolean requiresPvp) {
        if (!RitualRuntime.canAct(level, core, actor)) {
            return new Check(null, null, RitualRuntime.msg("travel_actor"));
        }
        Credential credential = read(level, core, lockedIdentity);
        if (credential.refusal() != null) return new Check(null, null, credential.refusal());
        LifePact.Resolution resolved = LifePact.resolve(level, actor.getUUID(), credential.identity(), allowPlayers);
        if (resolved.status() != LifePact.Status.OK) return new Check(null, null, resolved.status().message());

        LivingEntity target = resolved.target();
        if (!level.hasChunkAt(target.blockPosition())) {
            return new Check(null, null, LifePact.Status.TARGET_UNLOADED.message());
        }
        if (!level.getWorldBorder().isWithinBounds(target.blockPosition())
                || !level.mayInteract(actor, target.blockPosition())) {
            return new Check(null, null, RitualRuntime.msg("travel_permission"));
        }
        if (target instanceof ServerPlayer player && player != actor) {
            if (player.hasDisconnected()) return new Check(null, null, LifePact.Status.PLAYER_OFFLINE.message());
            if (requiresPvp && (!level.getServer().isPvpAllowed()
                    || !actor.canHarmPlayer(player) || !player.canHarmPlayer(actor))) {
                return new Check(null, null, RitualRuntime.msg("pact_pvp"));
            }
        }
        return new Check(credential.identity(), target, null);
    }
}
