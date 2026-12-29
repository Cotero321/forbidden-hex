package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.ritual.data.RitualDefinition;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition.Outcome;
import com.example.akaishi.forbidden.ritual.pact.LifePact;
import com.example.akaishi.forbidden.ritual.pact.RitualBoundWound;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Locale;
import java.util.UUID;

/**
 * 一次正在进行的仪式的运行状态，保存在核心方块实体里，只由服务端写。
 * 掷骰结果在开始时定下，之后不再改变（docs/ritual-runtime-flow.md §2）。
 * 宿主另行保留无法恢复的原始 Run，这类核心不运行，也不接受新实例。
 */
public final class RitualRun {
    /** HOLDING 的原因；每个原因各自计时（秒），任何一个超时就失败。 */
    public enum Hold {
        NO_ENERGY, STRUCTURE, CONDITION, NO_OFFERING, WEATHER, CONVERSION_ALTAR, CONVERSION_FULL, CONVERSION_DONOR, DRAIN_FULL, DONOR_BUSY, DESTINATION;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private final UUID initiator;
    private final boolean succeeds;
    private final double chance;
    /** 当前阶段下标（从 0 开始）。 */
    int stage;
    /** 本阶段已推进的秒数。 */
    int second;
    /** 本阶段的祭品是否已吞噬。 */
    boolean stageFed;
    /** 距上次复查限制条件的秒数。 */
    int conditionTimer;
    /** 秒内 tick 计数。所有仪式随账本存档。 */
    int subTick;
    final EnumMap<Hold, Integer> holds = new EnumMap<>(Hold.class);
    long weatherRevision;
    RitualLifeConversion.Target conversionTarget;
    double conversionHp;
    long conversionUnits;
    /** 开局或已验证快照中的唯一执行定义，不按 ID 重新绑定。 */
    final RitualDefinition definition;
    boolean commitPending;
    RitualSustain sustainPlan;
    RitualTravel.Quote travel;
    LifePact.Identity boundPact;
    UUID drainDonor;
    float drainedHp;
    float restoredHp;
    RitualBoundWound.Preview confirmedWound;
    RitualSustain sustain;
    String manuscript;
    CompoundTag riteState = new CompoundTag();
    boolean restored;

    ManuscriptRite handler() {
        return ManuscriptRites.handler(manuscript);
    }

    /** A chunk may resume ticking before the server has loaded the player's entity. */
    boolean needsInitiator() {
        if (manuscript != null || drainDonor != null || conversionTarget != null) return true;
        for (Outcome outcome : definition.outcomes()) {
            if (outcome instanceof Outcome.Teleport || outcome instanceof Outcome.Weather
                    || outcome instanceof Outcome.SummonChimera) return true;
        }
        return sustain == null && !stageFed && definition.stages().get(stage).offerings().stream()
                .anyMatch(RitualDefinition.Offering.Health.class::isInstance);
    }

    boolean settling; // server-thread reentrancy guard during protection/teleport callbacks
    private int[] rates;
    private int[] durations;
    /** Derive billing once from the same immutable definition and the run's own quoted state. */
    boolean lockSchedule() {
        int multiplier = travel == null ? 1 : travel.multiplier();
        rates = definition.stages().stream().mapToInt(step -> step.energyPerSecond() * multiplier).toArray();
        durations = definition.stages().stream().mapToInt(RitualDefinition.Stage::durationSeconds).toArray();
        if (manuscript != null) {
            var rite = handler();
            for (int i = 0; i < rates.length; i++) {
                rates[i] = rite.rate(manuscript, riteState, i, rates[i]);
                durations[i] = rite.duration(manuscript, riteState, i, durations[i]);
            }
            int seconds = rite.sustainSeconds(manuscript, riteState);
            if (seconds > 0) sustainPlan = new RitualSustain(1, seconds, rite.sustainRate(manuscript, riteState));
        } else if (definition.outcomes().get(0) instanceof Outcome.InfernalEmpower field) {
            sustainPlan = new RitualSustain(field.radius(), field.durationSeconds(), field.energyPerSecond());
        }
        for (int i = 0; i < rates.length; i++) {
            if (rates[i] < 0 || rates[i] > 128 || durations[i] < 1 || durations[i] > 3600) return false;
        }
        return definition.executionJson() != null;
    }

    public long paidHalfUnits() {
        long total = 0;
        for (int i = 0; i < stage && i < rates.length; i++) total += 2L * rates[i] * durations[i];
        if (stage >= 0 && stage < rates.length) total += 2L * rates[stage] * second;
        if (sustain != null) total += 2L * sustain.rate() * second;
        return total;
    }

    int rate(int index) {
        return rates[index];
    }

    int duration(int index) {
        return durations[index];
    }

    /**
     * 发起者实体的引用，不存档。玩家列表按 UUID 查不到时（例如 Forge 的假玩家）才用它，且只在实体未移除时有效；
     * 读档后为 null，只能按 UUID 找。
     */
    Player initiatorRef;

    RitualRun(UUID initiator, boolean succeeds, double chance, RitualDefinition definition) {
        this.initiator = initiator;
        this.succeeds = succeeds;
        this.chance = chance;
        this.definition = definition;
    }

    public ResourceLocation ritualId() {
        return definition.id();
    }

    public UUID initiator() {
        return initiator;
    }

    /** 掷骰结果：false 表示会在 fail_at_stage 终止。 */
    public boolean succeeds() {
        return succeeds;
    }

    public double chance() {
        return chance;
    }

    public int stage() {
        return stage;
    }

    public int second() {
        return second;
    }

    public boolean stageFed() {
        return stageFed;
    }

    public boolean isHolding() {
        return !holds.isEmpty();
    }

    public boolean holding(Hold reason) {
        return holds.containsKey(reason);
    }

    /** 该原因已等待的秒数；不在等待返回 -1。 */
    public int holdSeconds(Hold reason) {
        return holds.getOrDefault(reason, -1);
    }

    CompoundTag save() {
        CompoundTag tag = receipt();
        RitualSnapshot.seal(tag);
        return tag;
    }

    private CompoundTag receipt() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Id", ritualId().toString());
        tag.putUUID("Initiator", initiator);
        tag.putBoolean("Succeeds", succeeds);
        tag.putDouble("Chance", chance);
        tag.putInt("Stage", stage);
        tag.putInt("BillingVersion", RitualSnapshot.BILLING_VERSION);
        tag.putInt("RecipeVersion", RitualSnapshot.VERSION);
        tag.putByteArray("Recipe", definition.executionJson().getBytes(StandardCharsets.UTF_8));
        tag.putInt("SubTick", subTick);
        if (commitPending) tag.putBoolean("CommitPending", true);
        tag.putInt("FailAt", definition.failAtStage());
        tag.putInt("SanLoss", definition.sanLoss());
        tag.putInt("HoldTicks", definition.holdTicks());
        tag.putIntArray("Rates", rates.clone());
        tag.putIntArray("Durations", durations.clone());
        tag.putLong("PaidHalfUnits", paidHalfUnits());
        if (sustainPlan != null) tag.put("SustainPlan", sustainPlan.save());
        tag.putInt("Second", second);
        tag.putBoolean("StageFed", stageFed);
        tag.putInt("ConditionTimer", conditionTimer);
        if (manuscript != null) {
            tag.putString("Manuscript", manuscript);
            tag.put("RiteState", riteState.copy());
        }
        if (travel != null) tag.put("Travel", travel.save());
        if (boundPact != null) tag.put("BoundPact", boundPact.save());
        if (sustain != null) tag.put("Sustain", sustain.save());
        if (drainDonor != null) {
            tag.putUUID("DrainDonor", drainDonor);
            tag.putFloat("DrainedHp", drainedHp);
            tag.putFloat("RestoredHp", restoredHp);
        }
        if (confirmedWound != null) {
            CompoundTag wound = new CompoundTag();
            wound.putFloat("PlannedHp", confirmedWound.plannedHp());
            wound.putFloat("TargetHp", confirmedWound.targetAvailableHp());
            wound.putFloat("ActorHp", confirmedWound.initiatorAvailableHp());
            tag.put("ConfirmedWound", wound);
        }
        if (weatherRevision != 0) tag.putLong("WeatherRevision", weatherRevision);
        CompoundTag holdTag = new CompoundTag();
        holds.forEach((reason, seconds) -> holdTag.putInt(reason.id(), seconds));
        tag.put("Holds", holdTag);
        if (conversionTarget != null) {
            CompoundTag conversion = new CompoundTag();
            conversion.putLong("Pos", conversionTarget.position().asLong());
            conversion.putUUID("Identity", conversionTarget.identity());
            conversion.putDouble("Hp", conversionHp);
            conversion.putLong("Units", conversionUnits);
            tag.put("Conversion", conversion);
        }
        return tag;
    }

    /** Rebuild from the saved definition only. The host retains the original Tag on any failure. */
    static RitualRun load(CompoundTag tag) {
        RitualDefinition definition = RitualSnapshot.read(tag);
        require(tag.hasUUID("Initiator"));
        var run = new RitualRun(tag.getUUID("Initiator"), tag.getBoolean("Succeeds"), tag.getDouble("Chance"), definition);
        run.restored = true;
        run.stage = tag.getInt("Stage");
        run.second = tag.getInt("Second");
        run.stageFed = tag.getBoolean("StageFed");
        run.subTick = tag.getInt("SubTick");
        run.conditionTimer = tag.getInt("ConditionTimer");
        run.weatherRevision = tag.getLong("WeatherRevision");
        CompoundTag timers = tag.getCompound("Holds");
        for (Hold reason : Hold.values()) {
            if (timers.contains(reason.id())) run.holds.put(reason, timers.getInt(reason.id()));
        }
        Outcome primary = definition.outcomes().get(0);
        if (primary instanceof Outcome.Manuscript rite) {
            run.manuscript = rite.type();
            run.riteState = tag.getCompound("RiteState").copy();
        }
        if (RitualTravel.applies(definition)) {
            run.travel = RitualTravel.Quote.load(tag.getCompound("Travel"));
            require(run.travel != null && run.travel.validFor(primary, run.initiator));
        }
        if (primary instanceof Outcome.MutationFeather || RitualNetherTargets.hostilePact(primary)) {
            run.boundPact = LifePact.Identity.load(tag.getCompound("BoundPact"));
            require(run.boundPact != null && run.boundPact.ownerId().equals(run.initiator));
        }
        if (primary instanceof Outcome.BoundWound effect && tag.contains("ConfirmedWound")) {
            CompoundTag wound = tag.getCompound("ConfirmedWound");
            float planned = wound.getFloat("PlannedHp");
            float target = wound.getFloat("TargetHp");
            float actor = wound.getFloat("ActorHp");
            require(planned == effect.amountHalfHp() * 0.5f && Float.isFinite(target) && Float.isFinite(actor)
                    && actor > 0 && Math.min(planned, target) >= actor);
            run.confirmedWound = new RitualBoundWound.Preview(planned, target, actor, true);
        }
        if (primary instanceof Outcome.LifeDrain drain) {
            require(tag.hasUUID("DrainDonor"));
            run.drainDonor = tag.getUUID("DrainDonor");
            run.drainedHp = tag.getFloat("DrainedHp");
            run.restoredHp = tag.getFloat("RestoredHp");
            require(!run.drainDonor.equals(run.initiator) && Float.isFinite(run.drainedHp) && Float.isFinite(run.restoredHp)
                    && run.drainedHp >= 0 && run.drainedHp <= drain.maxTotalHalfHp() * 0.5f
                    && run.restoredHp >= 0 && run.restoredHp <= run.drainedHp);
        }
        if (primary instanceof Outcome.LifeEnergy) {
            CompoundTag conversion = tag.getCompound("Conversion");
            require(conversion.hasUUID("Identity"));
            run.conversionTarget = new RitualLifeConversion.Target(BlockPos.of(conversion.getLong("Pos")),
                    conversion.getUUID("Identity"));
            run.conversionHp = conversion.getDouble("Hp");
            run.conversionUnits = conversion.getLong("Units");
            require(Double.isFinite(run.conversionHp) && run.conversionHp >= 0 && run.conversionUnits >= 0);
        }
        require(run.lockSchedule());
        if (tag.contains("Sustain")) {
            run.sustain = RitualSustain.load(tag.getCompound("Sustain"));
            require(run.sustain != null && run.sustain.equals(run.sustainPlan));
        }
        run.validateProgress(primary);
        // Re-derive rates, durations, fees, offering edge and paid totals. No coercion of missing,
        // extra or wrongly typed fields, even when the NBT getters would supply a plausible zero.
        RitualSnapshot.verifyReceipt(tag, run.receipt());
        return run;
    }

    private void validateProgress(Outcome primary) {
        require(Double.isFinite(chance) && chance >= 0 && chance <= definition.success().cap());
        require(subTick >= 0 && subTick < 20 && conditionTimer >= 0
                && conditionTimer < RitualRuntime.CONDITION_RECHECK_SECONDS);
        require(weatherRevision >= 0 && (weatherRevision == 0 || primary instanceof Outcome.Weather));
        require(stage >= 0 && second >= 0);
        if (sustain == null) {
            require(stage < durations.length && second < durations[stage] && stageFed == (second > 0));
            require(succeeds || stage < definition.failAtStage()
                    && (stage != definition.failAtStage() - 1 || !stageFed));
        } else {
            require(stage == durations.length && succeeds && !stageFed);
            require(second < sustain.duration() || second == sustain.duration() && EnderRituals.GATE.equals(manuscript));
        }
        for (var timer : holds.entrySet()) {
            Hold reason = timer.getKey();
            require(timer.getValue() >= 0 && timer.getValue() < RitualRuntime.limitSeconds(definition, this, reason));
            require(switch (reason) {
                case NO_ENERGY, STRUCTURE -> true;
                case CONDITION -> sustain == null;
                case NO_OFFERING -> sustain == null && !stageFed;
                case WEATHER -> primary instanceof Outcome.Weather;
                case CONVERSION_ALTAR, CONVERSION_FULL, CONVERSION_DONOR -> conversionTarget != null;
                case DRAIN_FULL -> drainDonor != null;
                case DONOR_BUSY -> conversionTarget != null || drainDonor != null;
                case DESTINATION -> EnderRituals.WARP.equals(manuscript) || EnderRituals.GATE.equals(manuscript);
            });
        }
    }

    private static void require(boolean valid) {
        if (!valid) throw new RitualSnapshot.Invalid("invalid_ledger");
    }
}
