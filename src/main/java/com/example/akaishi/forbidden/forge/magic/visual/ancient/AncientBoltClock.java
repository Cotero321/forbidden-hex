package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.visual.api.client.FxAnchor;
import com.example.akaishi.forbidden.visual.api.trail.VisualTrail;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.function.BiConsumer;

/** Keep the current leg visible while the local render clock catches up to server flight packets. */
public final class AncientBoltClock {
    private static final int MAX_FLIGHT = 40;
    private final ArrayDeque<AncientSpellFx> pending = new ArrayDeque<>(3);
    private final BiConsumer<ClientLevel, AncientSpellFx> apply;
    private AncientSpellFx latest;

    public AncientBoltClock(BiConsumer<ClientLevel, AncientSpellFx> apply) {
        this.apply = apply;
    }

    public void accept(ClientLevel level, AncientSpellFx next) {
        if (next.phase() == AncientSpellFx.Phase.STOP || next.phase() == AncientSpellFx.Phase.END) {
            pending.clear();
            latest = next;
            apply.accept(level, next);
            return;
        }
        if (next.phase() != AncientSpellFx.Phase.BEGIN && next.phase() != AncientSpellFx.Phase.UPDATE
                && !terminal(next)) return;
        promote(level);
        if (latest != null && (terminal(latest) || next.worldTick() < latest.worldTick()
                || next.phase() == AncientSpellFx.Phase.BEGIN
                || next.worldTick() == latest.worldTick() && next.phase() == latest.phase())) return;
        if (next.worldTick() > level.getGameTime() + MAX_FLIGHT) return;
        latest = next;
        // BEGIN and the first UPDATE are distinct even if they share a tick.
        if (next.worldTick() > level.getGameTime()) pending.addLast(next);
        else apply.accept(level, next);
    }

    public void promote(ClientLevel level) {
        while (!pending.isEmpty() && pending.getFirst().worldTick() <= level.getGameTime())
            apply.accept(level, pending.removeFirst());
    }

    public boolean waiting() {
        return !pending.isEmpty();
    }

    public static boolean continues(AncientSpellFx prior, AncientSpellFx next) {
        if (prior == null || next.phase() != AncientSpellFx.Phase.UPDATE
                || prior.casterId() != next.casterId() || prior.hand() != next.hand()
                || next.flags() != prior.flags() || next.p0() != prior.p0() + 1) return false;
        boolean first = prior.phase() == AncientSpellFx.Phase.BEGIN;
        if (next.worldTick() != prior.worldTick() + 1 && !(first && next.worldTick() == prior.worldTick())) return false;
        Vec3 previous = first ? prior.a() : prior.b();
        return previous.distanceToSqr(next.a()) < 1e-6;
    }

    /** p0 is the age at the end of the update. Interpolate from its start, as for the other bolts. */
    static Vec3 head(AncientSpellFx event, Vec3 launch, float elapsed) {
        if (event.phase() == AncientSpellFx.Phase.BEGIN) return launch == null ? event.a() : launch;
        float step = Mth.clamp(elapsed, 0, 1);
        Vec3 track = event.a().lerp(event.b(), step);
        return launch == null ? track : FxAnchor.bridge(launch, track, event.p0() - 1 + step);
    }

    static Vec3 history(AncientSpellFx event, VisualTrail.Sample sample, Vec3 launch) {
        float age = event.p0() - (event.worldTick() - sample.tick());
        return launch == null ? sample.position() : FxAnchor.bridge(launch, sample.position(), age);
    }

    // The crystal is a drawing endpoint, not an extra network sample in VisualTrail.
    static float rootFade(AncientSpellFx event, Vec3 launch, float elapsed) {
        return launch == null || event.p0() < 1 ? 0 : Math.max(0, 1 - (event.p0() + elapsed) / 6f);
    }

    public static boolean terminal(AncientSpellFx packet) {
        return switch (packet.phase()) {
            case HIT, RESIST, FAIL, END, STOP -> true;
            default -> false;
        };
    }
}
