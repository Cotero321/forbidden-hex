package com.example.akaishi.forbidden.magic.rework;

import java.util.*;

/** World-free compiled contract. It contains no owner, permission, payment receipt or live target. */
public record ReworkCompiledPlan(int semanticVersion, String sourceId,
        ReworkSpellNormalizer.Result syntax, ReworkWandProfile wand,
        List<Effect> effects, ReworkPriceQuote.Quote price,
        int cooldownTicks, int windupTicks, ReworkCooldownLedger.GcdMode gcdMode,
        ExactValue weightedInkCooldown, int temporalSlots, int worstCaseNodes,
        Modifiers modifiers, List<String> requirements) {
    public ReworkCompiledPlan {
        effects=List.copyOf(effects);requirements=List.copyOf(requirements);
    }
    public record Effect(ReworkWordCatalog.Word word, int stage,
            ReworkWandProfile.EffectContext context, ReworkSpatialPlan.Spatial spatial,
            ReworkEffectPlan.Result output, ReworkSchedule.Schedule schedule, ExactValue impactBudgetShare,
            ReworkCooldownLedger.Key cooldownKey) {}
    /** Ratios and movement limits are frozen once; no extra damage/status is implied. */
    public record Modifiers(ExactValue chargeFactor, ExactValue armorIgnoreRatio,
            int maximumBounces, ExactValue bounceRemainingFactor, ExactValue returnPathLimit,
            ExactValue homingDegreesPerTick, ExactValue homingTotalDegrees,
            ExactValue gravityPerTickSquared, ExactValue impactBudgetShare,
            ExactValue alarmRadiusFactor, ExactValue perturbationFactor, ExactValue maximumInitialScatterDegrees,
            int triggerWindowTicks, int triggerArmingDelayTicks, boolean triggerRequiresExitBeforeEntry) {}
    public List<ReworkCooldownLedger.Key> cooldownKeys(){return effects.stream().map(Effect::cooldownKey).toList();}
    /** Creates amounts only, never proof of payment. A server session must buy this package first. */
    public List<ReworkBudgetLedger.Budget> budgetsForPackage(int packageIndex) {
        if(packageIndex<0||packageIndex>=price.packages().size())throw new IllegalArgumentException("Unknown package");
        return effects.stream().map(effect->{
            var schedule=effect.schedule();
            ExactValue base=effect.output().ledgerBudget().divide(schedule.totalAmountFactor());
            return new ReworkBudgetLedger.Budget(effect.word().id(),base.multiply(schedule.packages().get(packageIndex).effectCostFactor()));
        }).toList();
    }
    public boolean executable(){return false;}
    public boolean paymentExecuted(){return false;}
    public String executionStatus(){return "AWAITING_AUTHORIZED_WORLD_SESSION";}
}
