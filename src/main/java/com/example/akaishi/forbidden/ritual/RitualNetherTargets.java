package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.ritual.data.RitualDefinition;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition.Outcome;
import com.example.akaishi.forbidden.ritual.pact.LifePact;
import com.example.akaishi.forbidden.ritual.pact.RitualBoundWound;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

final class RitualNetherTargets {
    private static final long CONFIRM_TICKS = 200;

    record Confirmation(UUID actor, RitualDefinition definition, LifePact.Identity identity,
                        RitualBoundWound.Preview quote, long expires) {
        boolean matches(Confirmation next, long now) {
            return now <= expires && actor.equals(next.actor) && definition == next.definition
                    && identity.equals(next.identity) && quote.equals(next.quote);
        }
    }

    private RitualNetherTargets() {}

    static boolean hostilePact(Outcome outcome) {
        return outcome instanceof Outcome.BoundWound || outcome instanceof Outcome.WitheringCurse;
    }

    static RitualPactTarget.Check checkPact(ServerLevel level, BlockPos core, @Nullable Player actor,
                                            RitualDefinition def, @Nullable LifePact.Identity locked,
                                            @Nullable RitualTargetEvent.Phase phase) {
        var check = RitualPactTarget.check(level, core, actor, locked, true, true);
        if (check.refusal() != null) return check;
        Outcome outcome = def.outcomes().get(0);
        int radius = outcome instanceof Outcome.BoundWound wound ? wound.radius()
                : ((Outcome.WitheringCurse) outcome).radius();
        if (!RitualBoundWound.eligible(level, actor, check.target(), radius)) {
            return new RitualPactTarget.Check(null, null, RitualRuntime.msg("hostile_range"));
        }
        if (!allowed(level, core, def, actor, check.target(), phase)) {
            return new RitualPactTarget.Check(null, null, RitualRuntime.msg("hostile_refused"));
        }
        if (phase != null) return checkPact(level, core, actor, def, check.identity(), null);
        return check;
    }

    static boolean allowed(ServerLevel level, BlockPos core, RitualDefinition def, @Nullable Player actor,
                           LivingEntity target, @Nullable RitualTargetEvent.Phase phase) {
        if (!valid(level, core, actor, target)) return false;
        return phase == null || (!MinecraftForge.EVENT_BUS.post(new RitualTargetEvent(
                level, core, def.id(), actor, target, phase)) && valid(level, core, actor, target));
    }

    private static boolean valid(ServerLevel level, BlockPos core, @Nullable Player actor, LivingEntity target) {
        if (!RitualRuntime.canAct(level, core, actor) || target == actor || target.level() != level
                || actor.isCreative() || actor.isSpectator() || actor.isInvulnerable()
                || !level.hasChunkAt(target.blockPosition()) || !level.getWorldBorder().isWithinBounds(target.blockPosition())
                || !level.mayInteract(actor, target.blockPosition())
                || LifePact.checkTarget(target, actor.getUUID(), true) != LifePact.Status.OK) return false;
        if (!(target instanceof Player player)) return true;
        return !player.isCreative() && !(player instanceof ServerPlayer server && server.hasDisconnected())
                && level.getServer().isPvpAllowed() && actor.canHarmPlayer(player) && player.canHarmPlayer(actor);
    }

    @Nullable
    static RitualBoundWound.Preview confirm(ServerLevel level, RitualCoreBlockEntity core, Player actor,
                                            RitualDefinition def, LifePact.Identity identity,
                                            RitualBoundWound.Preview quote) {
        long now = level.getGameTime();
        var next = new Confirmation(actor.getUUID(), def, identity, quote, now + CONFIRM_TICKS);
        var previous = core.woundConfirmation;
        if (previous != null && previous.matches(next, now)) {
            core.woundConfirmation = null;
            return quote;
        }
        core.woundConfirmation = next;
        return null;
    }
}
