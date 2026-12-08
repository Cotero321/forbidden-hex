package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.ritual.data.RitualDefinition;
import com.example.akaishi.forbidden.ritual.pact.LifePact;
import com.example.akaishi.forbidden.ritual.pact.RitualBoundWound;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.EnumMap;
import java.util.Locale;
import java.util.UUID;

/**
 * 一次正在进行的仪式的运行状态，保存在核心方块实体里，只由服务端写。
 * 掷骰结果在开始时定下，之后不再改变（docs/ritual-runtime-flow.md §2）。
 * 没有 RitualRun 的核心就是 IDLE。
 */
public final class RitualRun {
    /** HOLDING 的原因；每个原因各自计时（秒），任何一个超时就失败。 */
    public enum Hold {
        NO_ENERGY, STRUCTURE, CONDITION, NO_OFFERING, WEATHER, CONVERSION_ALTAR, CONVERSION_FULL, CONVERSION_DONOR, DRAIN_FULL, DONOR_BUSY, DESTINATION;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private final ResourceLocation ritualId;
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
    /** 秒内 tick 计数，不存档。 */
    int subTick;
    final EnumMap<Hold, Integer> holds = new EnumMap<>(Hold.class);
    long weatherRevision;
    RitualLifeConversion.Target conversionTarget;
    double conversionHp;
    long conversionUnits;
    /** 运行时缓存的定义；读档后为 null，按 id 从注册表取回。 */
    RitualDefinition definition;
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
    boolean settling; // server-thread reentrancy guard during protection/teleport callbacks
    private int[] rates;
    private int[] durations;
    private int lockedFailAt;
    private int lockedSanLoss;
    private int lockedHoldTicks;

    void lockSchedule(RitualDefinition def, int multiplier) {
        rates = def.stages().stream().mapToInt(stage -> stage.energyPerSecond() * multiplier).toArray();
        durations = def.stages().stream().mapToInt(RitualDefinition.Stage::durationSeconds).toArray();
        if (manuscript != null) {
            var rite = handler();
            for (int i = 0; i < rates.length; i++) {
                rates[i] = rite.rate(manuscript, riteState, i, rates[i]);
                durations[i] = rite.duration(manuscript, riteState, i, durations[i]);
            }
        }
        lockedFailAt = def.failAtStage();
        lockedSanLoss = def.sanLoss();
        lockedHoldTicks = def.holdTicks();
    }

    public long paidHalfUnits() {
        if (rates == null || durations == null) return 0;
        long total = 0;
        for (int i = 0; i < stage && i < rates.length; i++) total += 2L * rates[i] * durations[i];
        if (stage >= 0 && stage < rates.length) total += 2L * rates[stage] * second;
        if (sustain != null) total += 2L * sustain.rate() * second;
        return total;
    }

    boolean hasLockedSchedule() {
        return rates != null;
    }

    void lockLegacyReturn() {
        rates = new int[]{2, 3};
        durations = new int[]{10, 15};
        lockedFailAt = 2;
        lockedSanLoss = 5;
        lockedHoldTicks = 1200;
    }

    int failAtStage(RitualDefinition def) {
        return rates == null ? def.failAtStage() : lockedFailAt;
    }

    int sanLoss(RitualDefinition def) {
        return rates == null ? def.sanLoss() : lockedSanLoss;
    }

    int holdTicks(RitualDefinition def) {
        return rates == null ? def.holdTicks() : lockedHoldTicks;
    }

    int rate(RitualDefinition def, int index) {
        return rates == null ? def.stages().get(index).energyPerSecond() : rates[index];
    }

    int duration(RitualDefinition def, int index) {
        return durations == null ? def.stages().get(index).durationSeconds() : durations[index];
    }

    boolean validSchedule(RitualDefinition def) {
        if (rates == null && durations == null) return true; // legacy ledger
        if (rates == null || durations == null || rates.length != def.stages().size()
                || durations.length != rates.length || lockedFailAt < 1 || lockedFailAt > rates.length
                || lockedSanLoss < 0 || lockedSanLoss > 100 || lockedHoldTicks < 0 || lockedHoldTicks > 72000) return false;
        for (int i = 0; i < rates.length; i++) {
            if (rates[i] < 0 || rates[i] > 128 || durations[i] < 1 || durations[i] > 3600) return false;
        }
        return true;
    }
    /**
     * 发起者实体的引用，不存档。玩家列表按 UUID 查不到时（例如 Forge 的假玩家）才用它，且只在实体未移除时有效；
     * 读档后为 null，只能按 UUID 找。
     */
    Player initiatorRef;

    RitualRun(ResourceLocation ritualId, UUID initiator, boolean succeeds, double chance, RitualDefinition definition) {
        this.ritualId = ritualId;
        this.initiator = initiator;
        this.succeeds = succeeds;
        this.chance = chance;
        this.definition = definition;
    }

    public ResourceLocation ritualId() {
        return ritualId;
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
        CompoundTag tag = new CompoundTag();
        tag.putString("Id", ritualId.toString());
        tag.putUUID("Initiator", initiator);
        tag.putBoolean("Succeeds", succeeds);
        tag.putDouble("Chance", chance);
        tag.putInt("Stage", stage);
        if (rates != null && durations != null) {
            tag.putInt("BillingVersion", 1);
            tag.putInt("RecipeVersion", 1);
            tag.putInt("FailAt", lockedFailAt);
            tag.putInt("SanLoss", lockedSanLoss);
            tag.putInt("HoldTicks", lockedHoldTicks);
            tag.putIntArray("Rates", rates);
            tag.putIntArray("Durations", durations);
            tag.putLong("PaidHalfUnits", paidHalfUnits());
        }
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

    /** 存档损坏时返回 null，核心按 IDLE 处理。 */
    static RitualRun load(CompoundTag tag) {
        ResourceLocation id = ResourceLocation.tryParse(tag.getString("Id"));
        if (id == null || !tag.hasUUID("Initiator") || !Double.isFinite(tag.getDouble("Chance"))
                || tag.getDouble("Chance") < 0 || tag.getDouble("Chance") > 1) return null;
        RitualRun run = new RitualRun(id, tag.getUUID("Initiator"), tag.getBoolean("Succeeds"), tag.getDouble("Chance"), null);
        if (tag.contains("BillingVersion")) {
            if (tag.getInt("BillingVersion") != 1 || tag.getInt("RecipeVersion") != 1
                    || !tag.contains("FailAt", net.minecraft.nbt.Tag.TAG_INT)
                    || !tag.contains("SanLoss", net.minecraft.nbt.Tag.TAG_INT)
                    || !tag.contains("HoldTicks", net.minecraft.nbt.Tag.TAG_INT)) return null;
            run.lockedFailAt = tag.getInt("FailAt");
            run.lockedSanLoss = tag.getInt("SanLoss");
            run.lockedHoldTicks = tag.getInt("HoldTicks");
            run.rates = tag.getIntArray("Rates");
            run.durations = tag.getIntArray("Durations");
            if (run.rates.length == 0 || run.rates.length != run.durations.length) return null;
        }
        run.restored = true;
        if (tag.contains("Manuscript")) {
            run.manuscript = tag.getString("Manuscript");
            if (!ManuscriptRites.ids().contains(run.manuscript) || !tag.contains("RiteState", 10) || run.rates == null) return null;
            run.riteState = tag.getCompound("RiteState").copy();
        }
        if (tag.contains("Travel")) {
            run.travel = RitualTravel.Quote.load(tag.getCompound("Travel"));
            if (run.travel == null || run.rates == null) return null;
        }
        if (tag.contains("BoundPact")) {
            run.boundPact = LifePact.Identity.load(tag.getCompound("BoundPact"));
            if (run.boundPact == null || run.rates == null || run.travel != null) return null;
        }
        run.stage = tag.getInt("Stage");
        run.second = tag.getInt("Second");
        run.stageFed = tag.getBoolean("StageFed");
        if (tag.contains("Sustain")) {
            run.sustain = RitualSustain.load(tag.getCompound("Sustain"));
            if (run.sustain == null || run.rates == null || run.stage != run.rates.length
                    || !run.succeeds() || run.stageFed || run.second >= run.sustain.duration()) return null;
        }
        if (tag.hasUUID("DrainDonor")) {
            run.drainDonor = tag.getUUID("DrainDonor");
            run.drainedHp = tag.getFloat("DrainedHp");
            run.restoredHp = tag.getFloat("RestoredHp");
            if (run.rates == null || !Float.isFinite(run.drainedHp) || !Float.isFinite(run.restoredHp)
                    || run.drainedHp < 0 || run.drainedHp > 10 || run.restoredHp < 0
                    || run.restoredHp > run.drainedHp) return null;
        }
        if (tag.contains("ConfirmedWound")) {
            CompoundTag wound = tag.getCompound("ConfirmedWound");
            float planned = wound.getFloat("PlannedHp");
            float target = wound.getFloat("TargetHp");
            float actor = wound.getFloat("ActorHp");
            if (run.boundPact == null || !Float.isFinite(planned) || !Float.isFinite(target)
                    || !Float.isFinite(actor) || planned <= 0 || planned > 8
                    || actor <= 0 || Math.min(planned, target) < actor) return null;
            run.confirmedWound = new RitualBoundWound.Preview(planned, target, actor, true);
        }
        if (run.stage < 0 || run.second < 0 || (run.sustain == null && run.second > 0 && !run.stageFed)) return null;
        if (run.rates != null && (!tag.contains("PaidHalfUnits", net.minecraft.nbt.Tag.TAG_LONG)
                || tag.getLong("PaidHalfUnits") != run.paidHalfUnits())) return null;
        run.conditionTimer = Math.max(0, tag.getInt("ConditionTimer"));
        run.weatherRevision = tag.getLong("WeatherRevision");
        CompoundTag conversion = tag.getCompound("Conversion");
        if (conversion.hasUUID("Identity") && conversion.contains("Pos", net.minecraft.nbt.Tag.TAG_LONG)) {
            run.conversionTarget = new RitualLifeConversion.Target(BlockPos.of(conversion.getLong("Pos")),
                    conversion.getUUID("Identity"));
            double hp = conversion.getDouble("Hp");
            run.conversionHp = Double.isFinite(hp) ? Math.max(0, hp) : 0;
            run.conversionUnits = Math.max(0, conversion.getLong("Units"));
        }
        CompoundTag holdTag = tag.getCompound("Holds");
        for (Hold reason : Hold.values()) {
            if (holdTag.contains(reason.id())) run.holds.put(reason, Math.max(0, holdTag.getInt(reason.id())));
        }
        return run;
    }
}
