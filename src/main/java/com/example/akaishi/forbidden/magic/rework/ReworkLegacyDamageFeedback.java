package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.api.magic.exec.IPrimitiveExecutor;
import com.example.akaishi.forbidden.api.magic.exec.MagicContext;
import com.example.akaishi.forbidden.api.magic.exec.MagicExecRegistry;
import com.example.akaishi.forbidden.magic.exec.ExecSupport;
import com.example.akaishi.forbidden.magic.table.MagicIds;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;

public record ReworkLegacyDamageFeedback(IPrimitiveExecutor delegate) implements IPrimitiveExecutor {
    public static void register() {
        var damage = MagicExecRegistry.effect(MagicIds.Effect.DAMAGE);
        if (damage != null && !(damage instanceof ReworkLegacyDamageFeedback))
            MagicExecRegistry.register(new ReworkLegacyDamageFeedback(damage));
    }

    public String effectId() { return delegate.effectId(); }
    public boolean worksWithoutTarget() { return delegate.worksWithoutTarget(); }
    public boolean handlesWholeTargetSet() { return delegate.handlesWholeTargetSet(); }
    public void apply(MagicContext context, Entity target) { delegate.apply(context, target); }
    public void applyAll(MagicContext context, List<Entity> targets) { delegate.applyAll(context, targets); }
    public int applyAllResult(MagicContext context, List<Entity> targets) { return delegate.applyAllResult(context, targets); }

    public boolean applyResult(MagicContext context, Entity target) {
        boolean accepted = delegate.applyResult(context, target);
        if (!accepted && context != null && context.caster() instanceof ServerPlayer caster
                && target instanceof LivingEntity living && living.isAlive() && !living.isRemoved()
                && context.level() == caster.level() && living.level() == context.level()
                && context.snapshot() != null && context.snapshot().plan() != null && ExecSupport.power(context) > 0) {
            ReworkCastFx.resisted(caster, living);
        }
        return accepted;
    }
}
