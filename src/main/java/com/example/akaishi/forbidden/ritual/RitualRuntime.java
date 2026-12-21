package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.forge.CodexReadingProgress;
import com.example.akaishi.forbidden.forge.CodexExperienceNotes;
import com.example.akaishi.forbidden.altar.SourceAltarBlockEntity;
import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.api.sanity.SanityChangeSource;
import com.example.akaishi.forbidden.codex.CodexUnlocks;
import com.example.akaishi.forbidden.effect.AkaishiForbiddenEffects;
import com.example.akaishi.forbidden.ritual.RitualRun.Hold;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition.Outcome;
import com.example.akaishi.forbidden.ritual.data.RitualRegistry;
import com.example.akaishi.forbidden.ritual.pact.LifePact;
import com.example.akaishi.forbidden.ritual.pact.RitualBoundWound;
import com.example.akaishi.forbidden.ritual.pact.RitualFeather;
import com.example.akaishi.forbidden.ritual.pact.RitualInfernalEmpower;
import com.example.akaishi.forbidden.ritual.pact.RitualLifeDrain;
import com.example.akaishi.forbidden.ritual.pact.RitualWitheringCurse;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * 仪式运行时（docs/ritual-runtime-flow.md v3）：识别 → CHECKING → ROLLING → RUNNING ⇄ HOLDING → SUCCESS / FAILED / ABORTED。
 * 核心兼作中心基座：仪式由大类 + 中心物品 + 阶段 1 物品祭品识别；成功时消耗中心物品，失败时留下，运行中取走即主动中止。
 * 只在服务端线程使用。没有 {@link RitualRun} 的核心不做任何周期性工作。
 *
 * <p>每秒一次：结构检查（读核心 FORMED，不扫描）、限制条件每 20 秒复查、阶段点吞噬祭品、索取源能、保留期计时。
 * 处于 {@code no_offering} 等待时每秒重试一次吞噬，以便玩家补放祭品后立即继续。
 */
public final class RitualRuntime {
    public static final int RANGE_HORIZONTAL = 16;
    public static final int RANGE_VERTICAL = 8;
    public static final int ENERGY_WAIT_SECONDS = 120;
    public static final int CONDITION_RECHECK_SECONDS = 20;
    private static final ResourceLocation ENDER_EYE = new ResourceLocation("minecraft", "ender_eye");
    private static final ResourceLocation WITHER_ROSE = new ResourceLocation("minecraft", "wither_rose");
    private static final ResourceLocation SOUL_SAND = new ResourceLocation("minecraft", "soul_sand");
    private static final ResourceLocation SOUL_SOIL = new ResourceLocation("minecraft", "soul_soil");
    private static final ResourceLocation ENDER_PEARL = new ResourceLocation("minecraft", "ender_pearl");
    private static final Map<ServerLevel, List<BoltJob>> BOLTS = new HashMap<>();
    private static final Map<BlockPos, EnergySource> ENERGY_OVERRIDES = new HashMap<>();

    /** 停服后统一清理仪式运行时、结构索引与地狱/奇美拉仪式瞬态状态。 */
    public static void clearAllServerState() {
        clear();
        RitualStructureTracker.clear();
        ChimeraRitualOutcome.clearServerState();
        InfernalRitualFields.clearServerState();
        InfernalRitualMeteor.clearServerState();
    }

    private RitualRuntime() {
    }

    /** 源能来源接缝；默认走 {@link SourceEnergyNetwork#request}。 */
    @FunctionalInterface
    public interface EnergySource {
        boolean request(ServerLevel level, BlockPos core, long halfUnits, boolean simulate);
    }

    /** 仅供测试：让某个核心改用给定的源能来源，传 null 恢复默认。共享世界里别的祭坛可能代付，测"源能不足"必须隔离。 */
    public static void overrideEnergyForTest(BlockPos core, @Nullable EnergySource source) {
        if (source == null) ENERGY_OVERRIDES.remove(core);
        else ENERGY_OVERRIDES.put(core.immutable(), source);
    }

    private static boolean request(ServerLevel level, BlockPos core, long halfUnits, boolean simulate,
                                   @Nullable BlockPos excluded) {
        EnergySource override = ENERGY_OVERRIDES.get(core);
        return override != null ? override.request(level, core, halfUnits, simulate)
                : SourceEnergyNetwork.request(level, core, halfUnits, simulate, excluded);
    }

    // ------------------------------------------------------------------ 成功率

    /** 基础 + 每个同大类稳固物（通用加成 + 命中的最高一档偏好 − 命中的最高一档排斥），限制在 [0, cap]。 */
    public static double successChance(RitualDefinition def, int[] summary) {
        RitualDefinition.Success s = def.success();
        RitualStabilizerKind[] kinds = RitualStabilizerKind.values();
        double chance = s.base();
        for (int ordinal : summary) {
            if (ordinal < 0 || ordinal >= kinds.length) continue;
            RitualStabilizerKind kind = kinds[ordinal];
            if (kind.category() != def.category()) continue;
            double prefer = 0;
            for (var bonus : s.preferKind()) if (bonus.key() == kind) prefer = Math.max(prefer, bonus.value());
            for (var bonus : s.preferTrait()) if (kind.has(bonus.key())) prefer = Math.max(prefer, bonus.value());
            double avoid = 0;
            for (var penalty : s.avoidTrait()) if (kind.has(penalty.key())) avoid = Math.max(avoid, penalty.value());
            chance += s.perStabilizer() + prefer - avoid;
        }
        return Math.max(0, Math.min(s.cap(), chance));
    }

    // ------------------------------------------------------------------ CHECKING + ROLLING

    /**
     * 一次性检查并开始仪式。返回 null 表示已开始；否则返回拒绝原因，此时不消耗任何东西。
     *
     * @param forcedRoll 仅供测试：非 null 时跳过掷骰，直接使用该结果
     */
    @Nullable
    public static Component start(ServerLevel level, BlockPos core, Player player, RitualDefinition def,
                                  @Nullable Boolean forcedRoll) {
        if (!(level.getBlockEntity(core) instanceof RitualCoreBlockEntity entity)) return msg("not_formed");
        if (entity.run() != null) return msg("busy");
        if (!formedFor(level.getBlockState(core), def)) return msg("not_formed");
        if (!centerMatches(entity, def)) return msg("center_mismatch", itemName(def.centerItem()));
        if (def.unlockKey() != null && !CodexUnlocks.hasUnlocked(player, def.unlockKey())) {
            return Component.translatable("message.forbidden_hex.codex.unlock_required");
        }
        String failed = failedCondition(level, core, def.conditions(), true);
        if (failed != null) return msg("condition", conditionName(failed));
        Component refusal = precheckOutcomes(level, core, player, def);
        if (refusal != null) return refusal;
        SourceAltarBlockEntity receiver = null;
        if (def.outcomes().get(0) instanceof Outcome.LifeEnergy conversion) {
            receiver = RitualLifeConversion.findAltar(level, core, player, conversion);
            refusal = RitualLifeConversion.checkStart(level, core, player, conversion, receiver);
            if (refusal != null) return refusal;
        }
        if (planOfferings(level, core, player, def.stages().get(0)) == null) return msg("missing_offering");

        Outcome primary = def.outcomes().get(0);
        CompoundTag riteState = new CompoundTag();
        if (primary instanceof Outcome.Manuscript rite) {
            if (!canAct(level, core, player)) return msg("travel_actor");
            refusal = ManuscriptRites.handler(rite.type()).prepare(level, core, player, rite.type(), riteState);
            if (refusal != null) return refusal;
        }
        LifePact.Identity boundPact = null;
        RitualBoundWound.Preview confirmedWound = null;
        LivingEntity donor = null;
        if (primary instanceof Outcome.LifeDrain drain) {
            if (!canAct(level, core, player) || !RitualLifeDrain.actorInCircle(level, core, player)) {
                return msg("drain_actor");
            }
            donor = findDrainDonor(level, core, player, def, drain);
            if (donor == null) return msg("conversion_no_donor");
        }
        if (RitualNetherTargets.hostilePact(primary)) {
            var check = RitualNetherTargets.checkPact(level, core, player, def, null, RitualTargetEvent.Phase.PRECHECK);
            if (check.refusal() != null) return check.refusal();
            boundPact = check.identity();
            if (primary instanceof Outcome.BoundWound wound) {
                var quote = RitualBoundWound.preview(player, check.target(), wound.amountHalfHp());
                if (quote.lethal()) {
                    confirmedWound = RitualNetherTargets.confirm(level, entity, player, def, boundPact, quote);
                    if (confirmedWound == null) return woundQuote(check.target(), quote);
                }
            }
        }
        if (primary instanceof Outcome.MutationFeather) {
            var check = RitualPactTarget.check(level, core, player, null, true, false);
            if (check.refusal() != null) return check.refusal();
            boundPact = check.identity();
        }
        RitualTravel.Quote travel = null;
        if (RitualTravel.applies(def)) {
            RitualTravel.Check check = RitualTravel.check(level, core, player, def, null);
            if (check.refusal() != null) return check.refusal();
            travel = check.quote();
            if (def.stages().get(0).energyPerSecond() > 0
                    && !request(level, core, def.stages().get(0).energyPerSecond() * 2L * travel.multiplier(), true, null)) {
                return msg("travel_energy", def.stages().get(0).energyPerSecond() * travel.multiplier());
            }
        }
        if (level.getBlockEntity(core) != entity || entity.run() != null
                || !formedFor(level.getBlockState(core), def) || !centerMatches(entity, def)
                || planOfferings(level, core, player, def.stages().get(0)) == null) return msg("travel_changed");
        double chance = successChance(def, entity.summary());
        boolean succeeds = forcedRoll != null ? forcedRoll : level.random.nextDouble() < chance;
        RitualRun run = new RitualRun(def.id(), player.getUUID(), succeeds, chance, def);
        run.initiatorRef = player;
        run.travel = travel;
        run.boundPact = boundPact;
        run.confirmedWound = confirmedWound;
        if (donor != null) run.drainDonor = donor.getUUID();
        if (primary instanceof Outcome.Manuscript rite) {
            run.manuscript = rite.type();
            run.riteState = riteState;
        }
        run.lockSchedule(def, travel == null ? 1 : travel.multiplier());
        if (!run.validSchedule(def)) return msg("travel_changed");
        if (def.outcomes().get(0) instanceof Outcome.Weather) run.weatherRevision = RitualWeather.revision(level);
        if (receiver != null) {
            run.conversionTarget = new RitualLifeConversion.Target(receiver.getBlockPos(), receiver.bindRitualReceiver());
        }
        entity.setRun(run);
        if (run.manuscript != null) {
            run.handler().started(level, core, player, run.manuscript, run.riteState);
            if (entity.run() != run) return msg("travel_changed");
            entity.markRunChanged();
        }
        entity.syncFx(true, false, run.rate(def, 0), null, matchedMask(def, entity.summary()));
        CodexExperienceNotes.ritualStarted(level, core, player, def);
        Component started = msg("started", name(def), Math.round(chance * 100));
        List<Player> audience = playersInRange(level, core, player);
        for (Player viewer : audience) showResult(viewer, run, started);
        if (!audience.contains(player)) showResult(player, run, started);
        notifyPactPlayer(level, run, audience, started);
        return null;
    }

    /** 识别结果：match 非 null 即识别成功；否则 refusal 是给玩家的提示（docs/ritual-runtime-flow.md v3 §2.1）。 */
    public record Identification(@Nullable RitualDefinition match, @Nullable Component refusal) {
    }

    /** 空手右键：从当前注册表识别仪式并开始。返回 null 表示已开始，否则是拒绝原因，不消耗任何东西。 */
    @Nullable
    public static Component begin(ServerLevel level, BlockPos core, Player player, @Nullable Boolean forcedRoll) {
        Identification found = identify(level, core, RitualRegistry.all());
        if (found.match() == null) return found.refusal();
        return start(level, core, player, found.match(), forcedRoll);
    }

    /**
     * 按大类 + 中心物品 + 阶段 1 物品祭品识别仪式。基座上多出的物品不影响识别（后续阶段的祭品可以提前放）；
     * 多个满足时取阶段 1 物品件数多的，件数相同按仪式 id 顺序取第一个；都不满足时提示缺得最少的那个。
     * 只看基座物品，生命值、方块、生物类祭品照常在 CHECKING 检查。
     */
    public static Identification identify(ServerLevel level, BlockPos core, Collection<RitualDefinition> pool) {
        BlockState state = level.getBlockState(core);
        if (!(level.getBlockEntity(core) instanceof RitualCoreBlockEntity entity) || !(state.getBlock() instanceof RitualCoreBlock)
                || !state.getValue(RitualProperties.FORMED)) {
            return new Identification(null, msg("not_formed"));
        }
        ItemStack center = entity.center();
        if (center.isEmpty()) return new Identification(null, msg("no_center"));
        RitualCategory category = state.getValue(RitualProperties.CATEGORY);
        ResourceLocation centerId = BuiltInRegistries.ITEM.getKey(center.getItem());
        List<RitualDefinition> candidates = pool.stream()
                .filter(def -> def.category() == category && def.centerItem().equals(centerId))
                .sorted(Comparator.comparing(RitualDefinition::id)).toList();
        if (candidates.isEmpty()) return new Identification(null, msg("no_ritual_for_center", center.getHoverName()));
        Map<ResourceLocation, Integer> available = new HashMap<>();
        for (RitualPedestalBlockEntity pedestal : pedestals(level, core)) {
            ItemStack stack = pedestal.offering();
            if (!stack.isEmpty()) available.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()), 1, Integer::sum);
        }
        // Both old and new rites can share the same centre. Only route partial legacy layouts
        // through their special diagnostics after checking for a complete manuscript layout.
        if (centerId.equals(ENDER_EYE) || centerId.equals(WITHER_ROSE)) {
            var exact = candidates.stream().filter(d -> d.outcomes().get(0) instanceof Outcome.Manuscript)
                    .filter(d -> d.firstStageItems().entrySet().stream().allMatch(e ->
                            available.getOrDefault(e.getKey(), 0) >= e.getValue()))
                    .max(Comparator.comparingInt(RitualDefinition::firstStageItemCount));
            if (exact.isPresent()) return new Identification(exact.get(), null);
        }
        if (category == RitualCategory.END && centerId.equals(ENDER_EYE)) {
            int pacts = available.getOrDefault(RitualTravel.PACT_ID, 0);
            if (pacts > 1) return new Identification(null, msg("travel_pact_conflict"));
            int pearls = available.getOrDefault(ENDER_PEARL, 0);
            RitualDefinition recall = candidates.stream()
                    .filter(def -> def.outcomes().get(0) instanceof Outcome.Recall).findFirst().orElse(null);
            boolean swapAvailable = candidates.stream().anyMatch(def -> def.outcomes().get(0) instanceof Outcome.Swap);
            if (recall != null && swapAvailable && pearls > recall.firstStageItems().getOrDefault(ENDER_PEARL, 0)) {
                // With the swap layout (including a missing pearl), do not fall through to recall or return.
                candidates = candidates.stream().filter(def -> def.outcomes().get(0) instanceof Outcome.Swap).toList();
            } else if (pacts == 1 || (recall != null && pearls > 1)) {
                candidates = candidates.stream().filter(def -> def.firstStageItems().containsKey(RitualTravel.PACT_ID)).toList();
                if (candidates.isEmpty()) return new Identification(null, msg("travel_pact_conflict"));
            }
        }
        if (category == RitualCategory.NETHER && centerId.equals(WITHER_ROSE)
                && candidates.stream().anyMatch(def -> def.outcomes().get(0) instanceof Outcome.BoundWound)
                && candidates.stream().anyMatch(def -> def.outcomes().get(0) instanceof Outcome.WitheringCurse)) {
            boolean sand = available.containsKey(SOUL_SAND);
            boolean soil = available.containsKey(SOUL_SOIL);
            if ((sand && soil) || available.getOrDefault(RitualTravel.PACT_ID, 0) > 1) {
                return new Identification(null, msg("hostile_layout"));
            }
            if (sand || soil) {
                candidates = candidates.stream().filter(def ->
                        sand ? def.outcomes().get(0) instanceof Outcome.BoundWound
                                : def.outcomes().get(0) instanceof Outcome.WitheringCurse).toList();
            }
        }
        RitualDefinition best = null;
        RitualDefinition closest = null;
        Map<ResourceLocation, Integer> closestGap = Map.of();
        int closestMissing = Integer.MAX_VALUE;
        for (RitualDefinition def : candidates) {
            Map<ResourceLocation, Integer> gap = new TreeMap<>();
            int missing = 0;
            for (Map.Entry<ResourceLocation, Integer> need : def.firstStageItems().entrySet()) {
                int lack = need.getValue() - available.getOrDefault(need.getKey(), 0);
                if (lack > 0) {
                    gap.put(need.getKey(), lack);
                    missing += lack;
                }
            }
            if (missing == 0) {
                if (best == null || def.firstStageItemCount() > best.firstStageItemCount()) best = def;
            } else if (missing < closestMissing) {
                closest = def;
                closestGap = gap;
                closestMissing = missing;
            }
        }
        if (best != null) return new Identification(best, null);
        return new Identification(null, msg("missing_for", name(closest), describeItems(closestGap)));
    }

    static void showRecipes(Player player, RitualCategory category) {
        List<RitualDefinition> known = RitualRegistry.all().stream()
                .filter(def -> def.category() == category)
                .filter(def -> def.outcomes().get(0) instanceof Outcome.Manuscript
                        || def.outcomes().get(0) instanceof Outcome.Weather
                        || def.outcomes().get(0) instanceof Outcome.LifeEnergy
                        || def.outcomes().get(0) instanceof Outcome.LifeDrain
                        || def.outcomes().get(0) instanceof Outcome.InfernalEmpower
                        || RitualNetherTargets.hostilePact(def.outcomes().get(0))
                        || def.outcomes().get(0) instanceof Outcome.MutationFeather || RitualTravel.applies(def))
                .filter(def -> def.unlockKey() == null || CodexUnlocks.hasUnlocked(player, def.unlockKey()))
                .sorted(Comparator.comparing(RitualDefinition::id)).toList();
        player.displayClientMessage(msg(known.isEmpty() ? "no_known_trial_recipes" : "trial_recipes"), false);
        for (RitualDefinition def : known) {
            Component description = RitualTravel.applies(def)
                    ? msg("travel_recipe", name(def), itemName(def.centerItem()), describeItems(def.firstStageItems()),
                            def.totalEnergy(), def.totalEnergy() * 2, def.sanLoss())
                    : msg("trial_recipe", name(def), itemName(def.centerItem()),
                            describeItems(def.firstStageItems()), def.totalEnergy(), def.sanLoss());
            player.displayClientMessage(description, false);
        }
    }

    static Component preview(ServerLevel level, BlockPos core, Player player) {
        Identification found = identify(level, core, RitualRegistry.all());
        RitualDefinition def = found.match();
        if (def == null) return found.refusal();
        if (def.unlockKey() != null && !CodexUnlocks.hasUnlocked(player, def.unlockKey())) {
            return Component.translatable("message.forbidden_hex.codex.unlock_required");
        }
        if (def.outcomes().get(0) instanceof Outcome.Weather weather) {
            if (WhiteRitualWorld.bloodActive(level)) return msg("white_clock_busy");
            Component info = RitualWeather.preview(level, weather);
            Component refusal = RitualWeather.check(level, core, player, weather);
            return refusal == null ? info : info.copy().append(" · ").append(refusal);
        }
        if (def.outcomes().get(0) instanceof Outcome.LifeEnergy conversion) {
            SourceAltarBlockEntity altar = RitualLifeConversion.findAltar(level, core, player, conversion);
            Component refusal = RitualLifeConversion.checkStart(level, core, player, conversion, altar);
            if (refusal != null) return refusal;
            return msg("conversion_preview", RitualLifeConversion.describeTarget(altar.getBlockPos()),
                    altar.receiveCapacity() / 2.0, conversion.donorRadius());
        }
        String failed = failedCondition(level, core, def.conditions(), true);
        if (failed != null) return msg("condition", conditionName(failed));
        Component refusal = precheckOutcomes(level, core, player, def);
        if (refusal != null) return refusal;
        Outcome primary = def.outcomes().get(0);
        if (primary instanceof Outcome.LifeDrain drain) {
            if (!canAct(level, core, player) || !RitualLifeDrain.actorInCircle(level, core, player)) {
                return msg("drain_actor");
            }
            LivingEntity donor = findDrainDonor(level, core, player, def, drain);
            return donor == null ? msg("conversion_no_donor")
                    : msg("drain_preview", donor.getDisplayName(), drain.maxTotalHalfHp() / 2.0);
        }
        if (primary instanceof Outcome.InfernalEmpower field) {
            return msg("field_preview", def.totalEnergy(), field.radius(), field.durationSeconds(), field.energyPerSecond());
        }
        if (RitualNetherTargets.hostilePact(primary)) {
            var check = RitualNetherTargets.checkPact(level, core, player, def, null, RitualTargetEvent.Phase.PRECHECK);
            if (check.refusal() != null) return check.refusal();
            if (primary instanceof Outcome.BoundWound wound) {
                return woundQuote(check.target(), RitualBoundWound.preview(player, check.target(), wound.amountHalfHp()));
            }
            return msg("curse_preview", check.target().getDisplayName(), ((Outcome.WitheringCurse) primary).durationSeconds());
        }
        if (primary instanceof Outcome.MutationFeather feather) {
            var check = RitualPactTarget.check(level, core, player, null, true, false);
            if (check.refusal() != null) return check.refusal();
            return msg("feather_preview", check.target().getDisplayName(), feather.durationSeconds(), def.totalEnergy());
        }
        if (RitualTravel.applies(def)) {
            if (planOfferings(level, core, player, def.stages().get(0)) == null) return msg("missing_offering");
            RitualTravel.Check check = RitualTravel.check(level, core, player, def, null);
            if (check.refusal() != null) return check.refusal();
            RitualTravel.Quote quote = check.quote();
            int firstRate = def.stages().get(0).energyPerSecond() * quote.multiplier();
            Component next = (firstRate == 0 || request(level, core, firstRate * 2L, true, null))
                    ? msg("travel_ready") : msg("travel_energy", firstRate);
            return RitualTravel.describe(def, quote, check.target().getDisplayName()).append(" \u00b7 ").append(next);
        }
        if (primary instanceof Outcome.Manuscript manuscript) {
            var state = new CompoundTag();
            var rite = ManuscriptRites.handler(manuscript.type());
            refusal = rite.prepare(level, core, player, manuscript.type(), state);
            if (refusal != null) return refusal;
            int total = 0;
            for (int i = 0; i < def.stages().size(); i++) {
                var stage = def.stages().get(i);
                total += rite.rate(manuscript.type(), state, i, stage.energyPerSecond())
                        * rite.duration(manuscript.type(), state, i, stage.durationSeconds());
            }
            var quote = msg("preview", name(def), total);
            int seconds = rite.sustainSeconds(manuscript.type(), state);
            if (seconds > 0) quote.append(" · ").append(msg("field_started", seconds, rite.sustainRate(manuscript.type(), state)));
            Component detail = rite.describe(level, core, player, manuscript.type(), state);
            return detail == null ? quote : quote.append(" · ").append(detail);
        }
        return msg("preview", name(def), def.totalEnergy());
    }

    private static Component woundQuote(LivingEntity target, RitualBoundWound.Preview quote) {
        Component details = msg("wound_preview", target.getDisplayName(), quote.plannedHp(),
                quote.targetAvailableHp(), quote.initiatorAvailableHp());
        return quote.lethal() ? details.copy().append(" · ").append(msg("wound_confirm")
                .withStyle(net.minecraft.ChatFormatting.RED)) : details;
    }

    @Nullable
    private static LivingEntity findDrainDonor(ServerLevel level, BlockPos core, Player actor, RitualDefinition def,
                                                Outcome.LifeDrain drain) {
        return RitualLifeDrain.chooseDonor(level, core, actor, drain.donorRadius(), target ->
                RitualNetherTargets.allowed(level, core, def, actor, target, RitualTargetEvent.Phase.PRECHECK));
    }

    static boolean canAct(ServerLevel level, BlockPos core, @Nullable Player player) {
        return player != null && player.level() == level && player.isAlive() && !player.isSpectator()
                && player.mayBuild() && (!(player instanceof ServerPlayer server) || !server.hasDisconnected())
                && level.mayInteract(player, core);
    }

    private static Component describeItems(Map<ResourceLocation, Integer> items) {
        MutableComponent text = Component.empty();
        boolean first = true;
        for (Map.Entry<ResourceLocation, Integer> entry : items.entrySet()) {
            if (!first) text.append(Component.translatable("ritual.forbidden_hex.run.list_separator"));
            first = false;
            text.append(Component.translatable("ritual.forbidden_hex.run.missing_item", itemName(entry.getKey()), entry.getValue()));
        }
        return text;
    }

    static Component itemName(ResourceLocation id) {
        return BuiltInRegistries.ITEM.get(id).getDescription();
    }

    private static boolean centerMatches(RitualCoreBlockEntity entity, RitualDefinition def) {
        ItemStack center = entity.center();
        return !center.isEmpty() && BuiltInRegistries.ITEM.getKey(center.getItem()).equals(def.centerItem());
    }

    /** 在扣除祭品和源能之前确认产出适用。 */
    @Nullable
    private static Component precheckOutcomes(ServerLevel level, BlockPos core, Player player, RitualDefinition def) {
        for (Outcome outcome : def.outcomes()) {
            if (outcome instanceof Outcome.SetTime time) {
                boolean wrong = level.dimensionType().hasFixedTime()
                        || time.dimension() != null && !time.dimension().equals(level.dimension().location());
                if (wrong) {
                    String dimension = time.dimension() == null ? "minecraft:overworld" : time.dimension().toString();
                    return msg("wrong_dimension", dimension);
                }
                if (WhiteRitualWorld.clockBusy(level)) return msg("white_clock_busy");
            } else if (outcome instanceof Outcome.Teleport && !RitualTravel.applies(def)) {
                if (!(player instanceof ServerPlayer server) || server.getRespawnDimension() != level.dimension()) {
                    return msg("respawn_elsewhere");
                }
            } else if (outcome instanceof Outcome.Weather weather) {
                if (WhiteRitualWorld.bloodActive(level)) return msg("white_clock_busy");
                return RitualWeather.check(level, core, player, weather);
            } else if (outcome instanceof Outcome.SummonChimera) {
                return ChimeraRitualOutcome.precheck(level, core, player);
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ RUNNING / HOLDING

    public static void tick(Level level, BlockPos pos, BlockState state, RitualCoreBlockEntity entity) {
        RitualRun run = entity.run();
        if (run == null || !(level instanceof ServerLevel server)) return;
        if (++run.subTick < 20) return;
        run.subTick = 0;
        second(server, pos, entity);
    }

    /** 推进一秒。正常由方块实体 ticker 每 20 tick 调一次；测试可直接调用。 */
    public static void second(ServerLevel level, BlockPos core, RitualCoreBlockEntity entity) {
        RitualRun run = entity.run();
        if (run == null || run.settling) return;
        run.settling = true;
        try {
            advanceSecond(level, core, entity, run);
        } finally {
            run.settling = false;
        }
    }

    private static void advanceSecond(ServerLevel level, BlockPos core, RitualCoreBlockEntity entity, RitualRun run) {
        RitualDefinition def = definition(run);
        if (def == null) {
            com.mojang.logging.LogUtils.getLogger().warn("Discarding invalid ritual ledger {} at {} in {}",
                    run.ritualId(), core, level.dimension().location());
            closeManuscript(level, core, run);
            entity.setRun(null);
            notify(level, core, msg("unknown"));
            return;
        }
        if (run.travel != null && !RitualTravel.applies(def)) {
            settle(level, core, entity, def, false, msg("travel_changed"));
            return;
        }
        if (run.manuscript != null) {
            Player actor = initiator(level, run);
            boolean authorized = run.sustain != null && EnderRituals.GATE.equals(run.manuscript)
                    ? EnderGates.canSustain(level, core, actor) : canAct(level, core, actor);
            Component refusal = authorized
                    ? run.handler().check(level, core, actor, run.manuscript, run.riteState) : msg("travel_actor");
            if (entity.run() != run) return;
            if (refusal != null || run.sustain != null && run.restored && run.manuscript.equals("ender_dimension_gate")) {
                settle(level, core, entity, def, false, refusal);
                return;
            }
            run.restored = false;
        }
        if (run.sustain != null) {
            secondSustain(level, core, entity, def, run);
            return;
        }
        Outcome outcome = def.outcomes().get(0);
        boolean travel = RitualTravel.applies(def);
        boolean feather = outcome instanceof Outcome.MutationFeather;
        boolean hostilePact = RitualNetherTargets.hostilePact(outcome);
        Player pactActor = null;
        if (travel || feather || hostilePact) {
            pactActor = initiator(level, run);
            if (pactActor == null || (pactActor instanceof ServerPlayer player && player.hasDisconnected())) {
                if (hostilePact && run.initiatorRef != null) {
                    settle(level, core, entity, def, false, msg("travel_actor"));
                    return;
                }
                // A restored ledger can tick before its initiator logs in. Freeze progress and hold timers.
                entity.syncFx(true, false, run.rate(def, run.stage), firstHold(run), matchedMask(def, entity.summary()));
                return;
            }
        }
        if (travel) {
            boolean legacyReturn = run.travel == null;
            if (legacyReturn && (!(def.outcomes().get(0) instanceof Outcome.Teleport) || run.hasLockedSchedule())) {
                settle(level, core, entity, def, false, msg("travel_changed"));
                return;
            }
            RitualTravel.Check check = RitualTravel.check(level, core, pactActor, def, run.travel);
            if (check.refusal() != null) {
                settle(level, core, entity, def, false, check.refusal());
                return;
            }
            if (legacyReturn) {
                // Pre-version return ledgers retain their original fee and already-fed stages.
                run.travel = check.quote();
                run.lockLegacyReturn();
            } else if (!run.travel.matches(check.quote())) {
                settle(level, core, entity, def, false, msg("travel_changed"));
                return;
            }
        }
        if (feather || hostilePact) {
            if (run.boundPact == null) {
                settle(level, core, entity, def, false, msg("travel_changed"));
                return;
            }
            var check = hostilePact ? RitualNetherTargets.checkPact(level, core, pactActor, def, run.boundPact, null)
                    : RitualPactTarget.check(level, core, pactActor, run.boundPact, true, false);
            if (check.refusal() != null) {
                settle(level, core, entity, def, false, check.refusal());
                return;
            }
        }
        Set<Hold> before = run.holds.isEmpty() ? EnumSet.noneOf(Hold.class) : EnumSet.copyOf(run.holds.keySet());

        setHold(run, Hold.STRUCTURE, !formedFor(level.getBlockState(core), def));
        run.conditionTimer++;
        if (run.holding(Hold.CONDITION) || run.conditionTimer >= CONDITION_RECHECK_SECONDS) {
            run.conditionTimer = 0;
            setHold(run, Hold.CONDITION, failedCondition(level, core, def.conditions(), false) != null);
        }
        boolean blocked = run.holding(Hold.STRUCTURE) || run.holding(Hold.CONDITION);
        if (outcome instanceof Outcome.Weather weather) {
            if (run.weatherRevision != RitualWeather.revision(level)) {
                settle(level, core, entity, def, false, msg("weather_superseded"));
                return;
            }
            setHold(run, Hold.WEATHER, RitualWeather.check(level, core, initiator(level, run), weather) != null);
            blocked |= run.holding(Hold.WEATHER);
        }
        if (!blocked && !run.stageFed && !run.succeeds() && run.stage == run.failAtStage(def) - 1) {
            fail(level, core, entity, def);
            return;
        }

        if (!blocked && run.manuscript != null && run.stage == def.stages().size() - 1
                && run.second + 1 == run.duration(def, run.stage)) {
            boolean waiting = run.handler().awaitingDestination(level, core, initiator(level, run), run.manuscript, run.riteState);
            if (entity.run() != run) return;
            setHold(run, Hold.DESTINATION, waiting);
            blocked = waiting;
        }

        RitualLifeConversion.Pulse pulse = null;
        if (!blocked && outcome instanceof Outcome.LifeEnergy conversion) {
            pulse = RitualLifeConversion.plan(level, core, initiator(level, run), conversion, run);
            blocked = pulse == null;
        }

        RitualLifeDrain.Plan drainPlan = null;
        Player drainActor = null;
        if (outcome instanceof Outcome.LifeDrain drain) {
            drainActor = initiator(level, run);
            if (!canAct(level, core, drainActor) || run.drainDonor == null) {
                settle(level, core, entity, def, false, msg("drain_actor"));
                return;
            }
            drainPlan = planDrain(level, core, def, run, drainActor, drain);
            switch (drainPlan.status()) {
                case ACTOR_INVALID, DONOR_INVALID -> {
                    settle(level, core, entity, def, false, msg(drainPlan.status() == RitualLifeDrain.Status.ACTOR_INVALID
                            ? "drain_actor" : "drain_donor"));
                    return;
                }
                case LIMIT -> {
                    if (!blocked) succeed(level, core, entity, def, run);
                    return;
                }
                default -> { }
            }
            setHold(run, Hold.DRAIN_FULL, drainPlan.status() == RitualLifeDrain.Status.FULL);
            setHold(run, Hold.DONOR_BUSY, drainPlan.status() == RitualLifeDrain.Status.CLAIMED);
            blocked |= drainPlan.status() != RitualLifeDrain.Status.READY;
        }

        List<Runnable> plan = List.of();
        if (!blocked && !run.stageFed) {
            plan = planOfferings(level, core, initiator(level, run), def.stages().get(run.stage));
            setHold(run, Hold.NO_OFFERING, plan == null);
        }

        boolean paid = false; // 本秒是否真正拿到源能；卡住、试探、未吞噬祭品都算没拿到（第 7 条演出用）
        if (!blocked && plan != null) {
            RitualDonorClaims.Claim claim = null;
            if (drainPlan != null) {
                if (!RitualNetherTargets.allowed(level, core, def, drainActor, drainPlan.donor(),
                        RitualTargetEvent.Phase.SETTLEMENT)) {
                    if (entity.run() == run) settle(level, core, entity, def, false, msg("hostile_refused"));
                    return;
                }
                if (entity.run() != run) return;
                drainPlan = planDrain(level, core, def, run, drainActor, (Outcome.LifeDrain) outcome);
                if (drainPlan.status() != RitualLifeDrain.Status.READY) return;
                if (!run.stageFed) {
                    plan = planOfferings(level, core, drainActor, def.stages().get(run.stage));
                    if (plan == null) {
                        setHold(run, Hold.NO_OFFERING, true);
                        finishSecond(level, core, entity, def, run, before, false);
                        return;
                    }
                }
                claim = RitualDonorClaims.tryClaim(drainPlan.donor());
            } else if (pulse != null) {
                claim = RitualDonorClaims.tryClaim(pulse.donor());
            }
            if (pulse != null || drainPlan != null) {
                setHold(run, Hold.DONOR_BUSY, claim == null);
                if (claim == null) {
                    finishSecond(level, core, entity, def, run, before, false);
                    return;
                }
            }
            BlockPos excluded = run.conversionTarget == null ? null : run.conversionTarget.position();
            long halfUnits = run.rate(def, run.stage) * 2L;
            if (halfUnits == 0) {
                paid = true;
                run.holds.remove(Hold.NO_ENERGY);
            } else if (run.holding(Hold.NO_ENERGY)) {
                // 等待中只试探，足额就恢复，下一秒才真正索取
                if (request(level, core, halfUnits, true, excluded)) run.holds.remove(Hold.NO_ENERGY);
                paid = false;
            } else {
                paid = request(level, core, halfUnits, false, excluded);
                if (!paid) run.holds.put(Hold.NO_ENERGY, 0);
            }
            if (!paid && claim != null) claim.release();
            boolean enteredStage = paid && !run.stageFed;
            if (enteredStage) {
                plan.forEach(Runnable::run);
                run.stageFed = true;
            }
            if (paid && pulse != null && !RitualLifeConversion.convert(pulse, (Outcome.LifeEnergy) outcome, run)) {
                fail(level, core, entity, def);
                return;
            }
            if (paid && drainPlan != null) {
                var transfer = RitualLifeDrain.transfer(drainActor, drainPlan.donor(), drainPlan.hp());
                if (entity.run() != run) return;
                run.drainedHp += transfer.donorHp();
                run.restoredHp += transfer.recipientHp();
                if (transfer.donorHp() <= 0f) {
                    run.second++;
                    settle(level, core, entity, def, false, msg("drain_blocked"));
                    return;
                }
            }
            // Only a committed stage whose initial transfer succeeded is audible. The persisted
            // feeding edge excludes holds, repeated seconds and restored fed stages.
            if (enteredStage) RitualSounds.stage(level, core, def.stages().get(run.stage));
            if (paid && run.rate(def, run.stage) > 0) CodexExperienceNotes.ritualPowered(level, core, def);
            if (paid && ++run.second >= run.duration(def, run.stage)) {
                run.stage++;
                run.second = 0;
                run.stageFed = false;
                if (run.stage >= def.stages().size()) {
                    succeed(level, core, entity, def, run);
                    return;
                }
            }
        }

        finishSecond(level, core, entity, def, run, before, paid);
    }

    private static RitualLifeDrain.Plan planDrain(ServerLevel level, BlockPos core, RitualDefinition def, RitualRun run,
                                                   Player actor, Outcome.LifeDrain drain) {
        return RitualLifeDrain.plan(level, core, actor, run.drainDonor, drain.donorRadius(),
                drain.halfHpPerSecond(), drain.maxTotalHalfHp() * 0.5f - run.drainedHp,
                target -> RitualNetherTargets.allowed(level, core, def, actor, target, null));
    }

    private static void secondSustain(ServerLevel level, BlockPos core, RitualCoreBlockEntity entity,
                                      RitualDefinition def, RitualRun run) {
        RitualSustain field = run.sustain;
        boolean gate = EnderRituals.GATE.equals(run.manuscript);
        if (gate && run.second == field.duration()) {
            closeManuscript(level, core, run);
            entity.setRun(null);
            notify(level, core, msg("field_ended"));
            return;
        }
        Set<Hold> before = run.holds.isEmpty() ? EnumSet.noneOf(Hold.class) : EnumSet.copyOf(run.holds.keySet());
        setHold(run, Hold.STRUCTURE, !formedFor(level.getBlockState(core), def));
        boolean paid = !run.holding(Hold.STRUCTURE) && (field.rate() == 0 || request(level, core, field.rate() * 2L, false, null));
        if (!paid && "ender_dimension_gate".equals(run.manuscript)) {
            settle(level, core, entity, def, false, msg("field_ended"));
            return;
        }
        if (!run.holding(Hold.STRUCTURE)) setHold(run, Hold.NO_ENERGY, !paid);
        if (paid) {
            run.second++;
            entity.markRunChanged();
            if (run.manuscript != null) {
                run.handler().pulse(level, core, initiator(level, run), run.manuscript, run.riteState, run.second);
            } else {
                RitualInfernalEmpower.paidSecond(level, core, field.radius(), AkaishiForbiddenEffects.RITUAL_INFERNAL_EMPOWER.get());
            }
            if (entity.run() != run) return;
            if (field.rate() > 0) CodexExperienceNotes.ritualPowered(level, core, def);
            if (!gate && run.second >= field.duration()) {
                closeManuscript(level, core, run);
                entity.setRun(null);
                notify(level, core, msg("field_ended"));
                return;
            }
        }
        finishSecond(level, core, entity, def, run, before, paid);
    }

    private static void finishSecond(ServerLevel level, BlockPos core, RitualCoreBlockEntity entity,
                                      RitualDefinition def, RitualRun run, Set<Hold> before, boolean paid) {
        for (Map.Entry<Hold, Integer> hold : run.holds.entrySet()) {
            int waited = hold.getValue() + 1;
            hold.setValue(waited);
            if (waited >= limitSeconds(def, run, hold.getKey())) {
                fail(level, core, entity, def);
                return;
            }
        }
        for (Hold reason : run.holds.keySet()) {
            if (!before.contains(reason)) notify(level, core, run, holdMessage(def, run, reason));
        }
        if (!before.isEmpty() && run.holds.isEmpty()) notify(level, core, msg("resumed"));
        int energyPerSecond = run.sustain == null ? run.rate(def, run.stage) : run.sustain.rate();
        entity.syncFx(true, paid, energyPerSecond, firstHold(run), matchedMask(def, entity.summary()));
        entity.markRunChanged();
    }

    static void setHold(RitualRun run, Hold reason, boolean active) {
        if (active) run.holds.putIfAbsent(reason, 0);
        else run.holds.remove(reason);
    }

    /** 演出用的卡住原因：与 {@link #status} 一样取第一个（EnumMap 顺序）；没卡住返回 null。 */
    @Nullable
    private static Hold firstHold(RitualRun run) {
        for (Hold reason : run.holds.keySet()) return reason;
        return null;
    }

    /**
     * §6.3 对口掩码：同大类、且命中偏好种类或偏好特征（加成 &gt; 0）的槽位置 1。
     * 与 {@link #successChance} 同口径，不看排斥特征；底座类稳固物没有特征，按不对口画。
     */
    public static int matchedMask(RitualDefinition def, int[] summary) {
        RitualDefinition.Success s = def.success();
        RitualStabilizerKind[] kinds = RitualStabilizerKind.values();
        int mask = 0;
        for (int slot = 0; slot < summary.length && slot < 32; slot++) {
            int ordinal = summary[slot];
            if (ordinal < 0 || ordinal >= kinds.length) continue;
            RitualStabilizerKind kind = kinds[ordinal];
            if (kind.category() != def.category()) continue;
            boolean prefer = false;
            for (var bonus : s.preferKind()) prefer |= bonus.key() == kind && bonus.value() > 0;
            for (var bonus : s.preferTrait()) prefer |= kind.has(bonus.key()) && bonus.value() > 0;
            if (prefer) mask |= 1 << slot;
        }
        return mask;
    }

    public static int limitSeconds(RitualDefinition def, Hold reason) {
        return reason == Hold.NO_ENERGY ? ENERGY_WAIT_SECONDS : Math.max(1, (def.holdTicks() + 19) / 20);
    }

    private static int limitSeconds(RitualDefinition def, RitualRun run, Hold reason) {
        return reason == Hold.NO_ENERGY && run.sustain == null ? ENERGY_WAIT_SECONDS
                : Math.max(1, (run.holdTicks(def) + 19) / 20);
    }

    @Nullable
    private static RitualDefinition definition(RitualRun run) {
        if (run.definition == null) run.definition = RitualRegistry.get(run.ritualId()).orElse(null);
        RitualDefinition def = run.definition;
        if (def != null) {
            boolean validProgress = run.sustain == null
                    ? run.stage >= 0 && run.stage < def.stages().size() && run.second >= 0
                        && run.validSchedule(def) && run.second < run.duration(def, run.stage)
                    : run.stage == def.stages().size() && run.validSchedule(def)
                        && (def.outcomes().get(0) instanceof Outcome.InfernalEmpower || run.manuscript != null)
                        && run.second >= 0 && (run.second < run.sustain.duration()
                            || EnderRituals.GATE.equals(run.manuscript) && run.second == run.sustain.duration());
            String expected = def.outcomes().get(0) instanceof Outcome.Manuscript m ? m.type() : null;
            if (!validProgress || !java.util.Objects.equals(expected, run.manuscript)) run.definition = null;
        }
        return run.definition;
    }

    private static boolean formedFor(BlockState state, RitualDefinition def) {
        return state.getBlock() instanceof RitualCoreBlock && state.getValue(RitualProperties.FORMED)
                && state.getValue(RitualProperties.CATEGORY) == def.category();
    }

    // ------------------------------------------------------------------ 终态

    /** 核心在仪式进行中被拆除：按失败结算。 */
    public static void abort(ServerLevel level, BlockPos core, RitualCoreBlockEntity entity) {
        RitualRun run = entity.run();
        if (run == null) return;
        if (run.sustain != null) {
            closeManuscript(level, core, run);
            entity.setRun(null);
        }
        else fail(level, core, entity, definition(run));
    }

    /**
     * 潜行空手右键取回中心物品。仪式进行中取回 = 主动中止（v3 §5.1）：已吞噬的祭品不返还，
     * 范围内玩家扣一半 SAN（向上取整）。返回取下的物品，由调用方交给玩家。
     */
    public static ItemStack withdrawCenter(ServerLevel level, BlockPos core, RitualCoreBlockEntity entity) {
        entity.woundConfirmation = null;
        ItemStack taken = entity.takeCenter();
        RitualRun run = entity.run();
        if (run != null && (!taken.isEmpty() || run.sustain != null)) {
            settle(level, core, entity, definition(run), true, null);
        }
        return taken;
    }

    /** 主动中止扣除的 SAN：san_loss 的一半，向上取整（5 → 3，8 → 4）。 */
    public static int abortSanLoss(RitualDefinition def) {
        return (def.sanLoss() + 1) / 2;
    }

    /** 失败结算：中心物品留在核心上（核心被拆除时由方块掉落）。 */
    private static void fail(ServerLevel level, BlockPos core, RitualCoreBlockEntity entity, @Nullable RitualDefinition def) {
        settle(level, core, entity, def, false, null);
    }

    private static void settle(ServerLevel level, BlockPos core, RitualCoreBlockEntity entity, @Nullable RitualDefinition def,
                               boolean aborted, @Nullable Component reason) {
        RitualRun run = entity.run();
        Player initiator = run == null ? null : initiator(level, run);
        closeManuscript(level, core, run);
        entity.setRun(null);
        if (run != null) RitualSounds.backlash(level, core);
        entity.fxEnd(aborted ? RitualFxHooks.END_ABORTED : RitualFxHooks.END_FAILED); // 第 9 条反冲，与扣 SAN 同一刻
        SanityServiceImpl sanity = SanityServiceImpl.instance();
        int loss = def == null || (run != null && run.sustain != null)
                ? 0 : run == null ? def.sanLoss() : run.sanLoss(def);
        if (aborted) loss = (loss + 1) / 2;
        MutableComponent result = msg(aborted ? "aborted" : "failed",
                def == null ? Component.literal("?") : name(def)).copy();
        if (reason != null) result.append(" · ").append(reason);
        List<Player> audience = playersInRange(level, core, initiator);
        for (Player player : audience) {
            if (loss > 0) sanity.debitInternal(player, loss, SanityChangeSource.EXTERNAL);
            showResult(player, run, result);
        }
        if (run != null && (run.travel != null || run.boundPact != null || run.drainDonor != null)
                && initiator != null && !audience.contains(initiator)) {
            showResult(initiator, run, result);
        }
        notifyPactPlayer(level, run, audience, result);
    }

    private static void succeed(ServerLevel level, BlockPos core, RitualCoreBlockEntity entity, RitualDefinition def,
                                RitualRun run) {
        Player initiator = initiator(level, run);
        Outcome effect = def.outcomes().get(0);
        if (effect instanceof Outcome.SetTime && WhiteRitualWorld.clockBusy(level)
                || effect instanceof Outcome.Weather && WhiteRitualWorld.bloodActive(level)) {
            settle(level, core, entity, def, false, msg("white_clock_busy"));
            return;
        }
        if (def.outcomes().get(0) instanceof Outcome.SummonChimera) {
            Component refusal = ChimeraRitualOutcome.spawn(level, core, initiator);
            if (refusal != null) {
                fail(level, core, entity, def);
                notify(level, core, refusal);
                return;
            }
        }
        if (def.outcomes().get(0) instanceof Outcome.MutationFeather feather) {
            run.settling = true;
            var check = RitualPactTarget.check(level, core, initiator, run.boundPact, true, false);
            Component refusal = check.refusal();
            if (refusal == null && !RitualFeather.apply(check.target(), initiator,
                    AkaishiForbiddenEffects.RITUAL_FEATHER.get(), feather.durationSeconds() * 20)) {
                refusal = msg("feather_refused");
            }
            if (entity.run() != run) return;
            if (refusal != null) {
                settle(level, core, entity, def, false, refusal);
                return;
            }
        }
        Outcome primary = def.outcomes().get(0);
        if (RitualNetherTargets.hostilePact(primary)) {
            Component refusal = settleHostile(level, core, entity, def, run, initiator, primary);
            if (entity.run() != run) return;
            if (refusal != null) {
                settle(level, core, entity, def, false, refusal);
                return;
            }
        }
        if (run.manuscript != null) {
            Component refusal = run.handler().apply(level, core, initiator, run.manuscript, run.riteState);
            if (entity.run() != run) return;
            if (refusal != null) {
                settle(level, core, entity, def, false, refusal);
                return;
            }
            int seconds = run.handler().sustainSeconds(run.manuscript, run.riteState);
            if (seconds > 0) run.sustain = new RitualSustain(1, seconds, run.handler().sustainRate(run.manuscript, run.riteState));
        } else if (primary instanceof Outcome.InfernalEmpower field) {
            run.sustain = new RitualSustain(field.radius(), field.durationSeconds(), field.energyPerSecond());
        }
        if (run.sustain != null) {
            run.holds.clear();
            entity.takeCenter();
            entity.fxEnd(RitualFxHooks.END_SUCCESS);
            entity.syncFx(true, false, run.sustain.rate(), null, matchedMask(def, entity.summary()));
            entity.markRunChanged();
            if (initiator instanceof ServerPlayer server) CodexReadingProgress.mark(server, "ritual_success");
            CodexExperienceNotes.ritualCompleted(initiator, def);
            notify(level, core, msg("field_started", run.sustain.duration(), run.sustain.rate()));
            if (EnderRituals.GATE.equals(run.manuscript)) secondSustain(level, core, entity, def, run);
            return;
        }
        if (RitualTravel.applies(def)) {
            run.settling = true;
            // Persist the completed schedule before synchronous teleport callbacks can save or reenter.
            entity.markRunChanged();
            Component refusal = RitualTravel.finish(level, core, initiator, def, run);
            if (entity.run() != run) return;
            com.mojang.logging.LogUtils.getLogger().info("Ritual travel {} at {} target {} result {}",
                    def.id(), core, run.travel.target(), refusal == null ? "success" : refusal.getString());
            if (refusal != null) {
                settle(level, core, entity, def, false, refusal);
                return;
            }
        }
        closeManuscript(level, core, run);
        entity.setRun(null);
        entity.takeCenter(); // 成功时消耗中心物品
        entity.fxEnd(RitualFxHooks.END_SUCCESS); // 第 10 条共鸣释放
        if (!RitualTravel.applies(def)) {
            for (Outcome outcome : def.outcomes()) runOutcome(level, core, initiator, outcome);
        }
        if (initiator instanceof ServerPlayer server) CodexReadingProgress.mark(server, "ritual_success");
        CodexExperienceNotes.ritualCompleted(initiator, def);
        Component result = msg("success", name(def));
        List<Player> audience = playersInRange(level, core, initiator);
        for (Player player : audience) showResult(player, run, result);
        if (initiator != null && !audience.contains(initiator)) showResult(initiator, run, result);
        notifyPactPlayer(level, run, audience, result);
    }

    private static void closeManuscript(ServerLevel level, BlockPos core, @Nullable RitualRun run) {
        if (run != null && run.manuscript != null) run.handler().stopped(level, core, run.manuscript, run.riteState);
    }

    // ------------------------------------------------------------------ 祭品

    @Nullable
    private static Component settleHostile(ServerLevel level, BlockPos core, RitualCoreBlockEntity entity,
                                            RitualDefinition def, RitualRun run, @Nullable Player actor, Outcome outcome) {
        var check = RitualNetherTargets.checkPact(level, core, actor, def, run.boundPact, RitualTargetEvent.Phase.SETTLEMENT);
        if (check.refusal() != null) return check.refusal();
        if (entity.run() != run) return msg("travel_changed");
        LivingEntity target = check.target();
        if (outcome instanceof Outcome.BoundWound wound) {
            var quote = RitualBoundWound.preview(actor, target, wound.amountHalfHp());
            if (quote.lethal() && !quote.equals(run.confirmedWound)) return woundQuote(target, quote);
            var result = RitualBoundWound.apply(level, actor, target, wound.amountHalfHp(), wound.radius(),
                    checked -> RitualNetherTargets.allowed(level, core, def, actor, checked, null));
            float targetLoss = result.targetBefore().lostComparedWith(result.targetAfter());
            float actorLoss = result.initiatorBefore().lostComparedWith(result.initiatorAfter());
            com.mojang.logging.LogUtils.getLogger().info("Ritual wound {} -> {} at {}: {}",
                    actor.getUUID(), target.getUUID(), core, result);
            Component receipt = msg("wound_receipt", targetLoss, actorLoss);
            actor.displayClientMessage(receipt, false);
            if (target instanceof Player player) player.displayClientMessage(receipt, false);
            if (!result.succeeded()) return msg("wound_blocked");
            SanityServiceImpl.instance().debitInternal(actor, RitualBoundWound.SUCCESS_SAN, SanityChangeSource.EXTERNAL);
            return null;
        }
        Outcome.WitheringCurse curse = (Outcome.WitheringCurse) outcome;
        return RitualWitheringCurse.apply(level, actor, target, AkaishiForbiddenEffects.RITUAL_WITHERING_CURSE.get(),
                curse.radius(), curse.durationSeconds() * 20,
                checked -> RitualNetherTargets.allowed(level, core, def, actor, checked, null))
                ? null : msg("hostile_refused");
    }

    /** 先完整检查本阶段全部祭品，足够才返回吞噬动作列表；不足返回 null，不动任何东西。 */
    @Nullable
    static List<Runnable> planOfferings(ServerLevel level, BlockPos core, @Nullable Player initiator, RitualDefinition.Stage stage) {
        List<Runnable> actions = new ArrayList<>();
        List<RitualPedestalBlockEntity> pedestals = null;
        Set<RitualPedestalBlockEntity> usedPedestals = new HashSet<>();
        Set<Entity> claimed = new HashSet<>();
        float health = 0;
        for (RitualDefinition.Offering offering : stage.offerings()) {
            if (offering instanceof RitualDefinition.Offering.Item || offering instanceof RitualDefinition.Offering.Credential) {
                boolean consume = offering instanceof RitualDefinition.Offering.Item;
                ResourceLocation id = consume ? ((RitualDefinition.Offering.Item) offering).id()
                        : ((RitualDefinition.Offering.Credential) offering).id();
                if (pedestals == null) pedestals = pedestals(level, core);
                int needed = consume ? ((RitualDefinition.Offering.Item) offering).count() : 1;
                for (RitualPedestalBlockEntity pedestal : pedestals) {
                    if (needed == 0) break;
                    if (usedPedestals.contains(pedestal)) continue;
                    ItemStack stack = pedestal.offering();
                    if (stack.isEmpty() || !BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id)) continue;
                    usedPedestals.add(pedestal);
                    needed--;
                    if (consume) actions.add(() -> consumePedestal(level, core, pedestal));
                }
                if (needed > 0) return null;
            } else if (offering instanceof RitualDefinition.Offering.Block block) {
                BlockPos pos = core.offset(block.offset()[0], block.offset()[1], block.offset()[2]);
                if (!level.hasChunkAt(pos) || !BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).equals(block.id())) {
                    return null;
                }
                actions.add(() -> level.removeBlock(pos, false));
            } else if (offering instanceof RitualDefinition.Offering.Entity wanted) {
                Vec3 center = Vec3.atCenterOf(core);
                List<Entity> found = level.getEntities((Entity) null, range(core), candidate -> candidate.isAlive()
                        && !(candidate instanceof Player) && !claimed.contains(candidate)
                        && BuiltInRegistries.ENTITY_TYPE.getKey(candidate.getType()).equals(wanted.id()));
                if (found.size() < wanted.count()) return null;
                found.sort(Comparator.comparingDouble(candidate -> candidate.distanceToSqr(center)));
                for (Entity victim : found.subList(0, wanted.count())) {
                    claimed.add(victim);
                    actions.add(victim::discard);
                }
            } else if (offering instanceof RitualDefinition.Offering.Health amount) {
                health += amount.amount();
            }
        }
        if (health > 0) {
            Player player = initiator;
            // 只扣发起者，不允许致死
            if (player == null || player.level() != level || player.isDeadOrDying() || player.getHealth() <= health) return null;
            float cost = health;
            actions.add(() -> player.setHealth(player.getHealth() - cost));
        }
        return actions;
    }

    /** 吞噬一件基座祭品，并通知核心播放第 6 条（只是演出，物品此刻已扣除）。 */
    private static void consumePedestal(ServerLevel level, BlockPos core, RitualPedestalBlockEntity pedestal) {
        ItemStack taken = pedestal.take();
        if (taken.isEmpty() || !(level.getBlockEntity(core) instanceof RitualCoreBlockEntity entity)) return;
        if (entity.run() != null && entity.run().manuscript != null
                && taken.is(net.minecraft.world.item.Items.LAVA_BUCKET)) {
            pedestal.put(new ItemStack(net.minecraft.world.item.Items.BUCKET));
        }
        BlockPos at = pedestal.getBlockPos();
        for (int i = 0; i < RitualLayout.PEDESTALS.size(); i++) {
            int[] offset = RitualLayout.PEDESTALS.get(i);
            if (at.getX() - core.getX() == offset[0] && at.getZ() - core.getZ() == offset[1]) {
                entity.fxAbsorb(i, taken);
                return;
            }
        }
    }

    /** 离核心最近的基座在前，距离相同按 x、z 坐标顺序。 */
    static List<RitualPedestalBlockEntity> pedestals(ServerLevel level, BlockPos core) {
        List<int[]> offsets = new ArrayList<>(RitualLayout.PEDESTALS);
        offsets.sort(Comparator.<int[]>comparingInt(o -> o[0] * o[0] + o[1] * o[1])
                .thenComparingInt(o -> o[0]).thenComparingInt(o -> o[1]));
        List<RitualPedestalBlockEntity> result = new ArrayList<>();
        for (int[] offset : offsets) {
            if (level.getBlockEntity(core.offset(offset[0], 0, offset[1])) instanceof RitualPedestalBlockEntity pedestal) {
                result.add(pedestal);
            }
        }
        return result;
    }

    // ------------------------------------------------------------------ 限制条件

    /** 返回第一个不满足的条件名；atStart=false 时跳过 start_only 列出的条件。 */
    @Nullable
    static String failedCondition(ServerLevel level, BlockPos core, RitualDefinition.Conditions c, boolean atStart) {
        if (c.time() != null && (atStart || !c.isStartOnly("time"))) {
            boolean ok = c.time().equals("day") ? level.isDay() : level.isNight();
            if (!ok) return "time";
        }
        if (c.weather() != null && (atStart || !c.isStartOnly("weather"))) {
            boolean ok = switch (c.weather()) {
                case "clear" -> !level.isRaining();
                case "rain" -> level.isRaining();
                default -> level.isThundering();
            };
            if (!ok) return "weather";
        }
        if (!c.moonPhases().isEmpty() && (atStart || !c.isStartOnly("moon_phase"))
                && !c.moonPhases().contains(level.getMoonPhase())) {
            return "moon_phase";
        }
        if (!c.biomes().isEmpty() && (atStart || !c.isStartOnly("biomes"))) {
            var key = level.getBiome(core).unwrapKey();
            if (key.isEmpty() || !c.biomes().contains(key.get().location())) return "biomes";
        }
        if (!c.dimensions().isEmpty() && (atStart || !c.isStartOnly("dimensions"))
                && !c.dimensions().contains(level.dimension().location())) {
            return "dimensions";
        }
        return null;
    }

    // ------------------------------------------------------------------ 产出

    private static void runOutcome(ServerLevel level, BlockPos core, @Nullable Player initiator, Outcome outcome) {
        if (outcome instanceof Outcome.SetTime time) {
            ServerLevel target = time.dimension() == null ? level
                    : level.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, time.dimension()));
            if (target == null) return;
            long now = target.getDayTime();
            long next = now - Math.floorMod(now, 24000L) + time.timeOfDay();
            if (next <= now) next += 24000L;
            target.setDayTime(next);
            WhiteRitualWorld.advanceRevision(target);
        } else if (outcome instanceof Outcome.Weather weather) {
            RitualWeather.apply(level, weather);
        } else if (outcome instanceof Outcome.Lightning lightning) {
            if (lightning.count() > 0) {
                BOLTS.computeIfAbsent(level, ignored -> new ArrayList<>()).add(new BoltJob(core.immutable(), lightning,
                        initiator instanceof ServerPlayer cause ? cause : null));
            }
        } else if (outcome instanceof Outcome.Teleport teleport) {
            if (!(initiator instanceof ServerPlayer leader)) {
                notify(level, core, msg("outcome_skipped"));
                return;
            }
            Destination destination = respawn(level.getServer(), leader);
            if (destination.level() != level) return;
            Vec3 pos = destination.pos();
            leader.teleportTo(level, pos.x, pos.y, pos.z, leader.getYRot(), leader.getXRot());
        }
    }

    public record Destination(ServerLevel level, Vec3 pos) {
    }

    /** 发起者的重生点，沿用原版安全点查找（不消耗重生锚充能）；重生点失效时回到世界出生点。 */
    public static Destination respawn(MinecraftServer server, ServerPlayer player) {
        ServerLevel level = server.getLevel(player.getRespawnDimension());
        BlockPos pos = player.getRespawnPosition();
        if (level != null && pos != null) {
            Optional<Vec3> found = Player.findRespawnPositionAndUseSpawnBlock(level, pos, player.getRespawnAngle(),
                    player.isRespawnForced(), true);
            if (found.isPresent()) return new Destination(level, found.get());
        }
        ServerLevel overworld = server.overworld();
        BlockPos top = overworld.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, overworld.getSharedSpawnPos());
        return new Destination(overworld, Vec3.atBottomCenterOf(top));
    }

    private static final class BoltJob {
        final BlockPos center;
        final Outcome.Lightning spec;
        @Nullable
        final ServerPlayer cause;
        int remaining;
        int wait;

        BoltJob(BlockPos center, Outcome.Lightning spec, @Nullable ServerPlayer cause) {
            this.center = center;
            this.spec = spec;
            this.cause = cause;
            this.remaining = spec.count();
        }
    }

    /** 每个服务端维度 tick 调一次，按间隔落下排队的闪电。没有排队时只做一次哈希查找。 */
    public static void tickLevel(ServerLevel level) {
        List<BoltJob> jobs = BOLTS.get(level);
        if (jobs == null) return;
        Iterator<BoltJob> iterator = jobs.iterator();
        while (iterator.hasNext()) {
            BoltJob job = iterator.next();
            if (--job.wait > 0) continue;
            strike(level, job);
            job.wait = job.spec.intervalTicks();
            if (--job.remaining <= 0) iterator.remove();
        }
        if (jobs.isEmpty()) BOLTS.remove(level);
    }

    /** 排队中的闪电数（测试用）。 */
    public static int pendingBolts(ServerLevel level) {
        List<BoltJob> jobs = BOLTS.get(level);
        return jobs == null ? 0 : jobs.stream().mapToInt(job -> job.remaining).sum();
    }

    private static void strike(ServerLevel level, BoltJob job) {
        Outcome.Lightning spec = job.spec;
        RandomSource random = level.random;
        double avoidSq = (double) spec.avoidPlayerRadius() * spec.avoidPlayerRadius();
        for (int attempt = 0; attempt <= spec.retries(); attempt++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double radius = spec.minRadius() + random.nextDouble() * (spec.maxRadius() - spec.minRadius());
            BlockPos column = new BlockPos(job.center.getX() + (int) Math.round(Math.cos(angle) * radius), job.center.getY(),
                    job.center.getZ() + (int) Math.round(Math.sin(angle) * radius));
            if (!level.hasChunkAt(column)) continue;
            Vec3 point = Vec3.atBottomCenterOf(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column));
            if (avoidSq > 0 && level.players().stream().anyMatch(p -> !p.isSpectator() && p.position().distanceToSqr(point) < avoidSq)) {
                continue;
            }
            LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
            if (bolt == null) return;
            bolt.moveTo(point);
            if (job.cause != null && !job.cause.isRemoved()) bolt.setCause(job.cause);
            if (!spec.ignite()) bolt.setVisualOnly(true);
            level.addFreshEntity(bolt);
            if (!spec.ignite()) {
                // 只演出不点火：仍按原版范围劈到生物
                AABB box = new AABB(point.x - 3, point.y - 3, point.z - 3, point.x + 3, point.y + 9, point.z + 3);
                for (Entity hit : level.getEntities(bolt, box, Entity::isAlive)) hit.thunderHit(level, bolt);
            }
            return;
        }
    }

    public static void unload(ServerLevel level) {
        BOLTS.remove(level);
    }

    public static void clear() {
        BOLTS.clear();
        ENERGY_OVERRIDES.clear();
    }

    // ------------------------------------------------------------------ 提示

    public static Component status(RitualRun run) {
        RitualDefinition def = definition(run);
        if (def == null) return msg("unknown");
        for (Hold reason : run.holds.keySet()) return withLedger(run, holdMessage(def, run, reason));
        if (run.sustain != null) {
            return msg("field_status", run.sustain.duration() - run.second, run.sustain.rate(), run.paidHalfUnits() / 2.0);
        }
        int left = Math.max(0, run.duration(def, run.stage) - run.second);
        return withLedger(run, msg("status", name(def), run.stage + 1, def.stages().size(), left));
    }

    private static Component withLedger(@Nullable RitualRun run, Component info) {
        if (run != null && run.travel != null && run.definition != null) {
            return info.copy().append(" \u00b7 ").append(msg("travel_rate", run.rate(run.definition, run.stage),
                    run.paidHalfUnits() / 2.0));
        }
        if (run != null && run.drainDonor != null) {
            return info.copy().append(" · ").append(msg("drain_receipt", run.drainedHp, run.restoredHp,
                    run.paidHalfUnits() / 2.0));
        }
        return run == null || run.conversionTarget == null
                ? info : info.copy().append(" · ").append(RitualLifeConversion.ledger(run));
    }

    private static Component holdMessage(RitualDefinition def, RitualRun run, Hold reason) {
        int left = Math.max(0, limitSeconds(def, run, reason) - Math.max(0, run.holdSeconds(reason)));
        return msg("hold", Component.translatable("ritual.forbidden_hex.hold." + reason.id()), left);
    }

    public static Component name(RitualDefinition def) {
        return Component.translatableWithFallback("ritual." + def.id().getNamespace() + "." + def.id().getPath(), def.id().toString());
    }

    private static Component conditionName(String condition) {
        return Component.translatable("ritual.forbidden_hex.condition." + condition);
    }

    static MutableComponent msg(String key, Object... args) {
        return Component.translatable("ritual.forbidden_hex.run." + key, args);
    }

    private static void notify(ServerLevel level, BlockPos core, Component message) {
        notify(level, core, null, message);
    }

    private static void notify(ServerLevel level, BlockPos core, @Nullable RitualRun run, Component message) {
        for (Player player : playersInRange(level, core)) showResult(player, run, message);
    }

    private static void notifyPactPlayer(ServerLevel level, @Nullable RitualRun run, List<Player> audience,
                                         Component message) {
        if (run == null) return;
        LifePact.Identity pact = run.travel == null ? run.boundPact : run.travel.pact();
        UUID targetId = pact == null ? run.drainDonor : pact.targetId();
        if (targetId == null || targetId.equals(run.initiator())) return;
        ServerPlayer target = level.getServer().getPlayerList().getPlayer(targetId);
        if (target != null && !target.hasDisconnected() && !audience.contains(target)) showResult(target, run, message);
    }

    private static void showResult(Player player, @Nullable RitualRun run, Component message) {
        player.displayClientMessage(message, true);
        if (run != null && run.conversionTarget != null) {
            player.displayClientMessage(RitualLifeConversion.ledger(run), false);
        } else if (run != null && run.drainDonor != null && (run.drainedHp > 0 || run.paidHalfUnits() > 0)) {
            player.displayClientMessage(msg("drain_receipt", run.drainedHp, run.restoredHp, run.paidHalfUnits() / 2.0), false);
        }
    }

    private static AABB range(BlockPos core) {
        return new AABB(core).inflate(RANGE_HORIZONTAL, RANGE_VERTICAL, RANGE_HORIZONTAL);
    }

    public static List<Player> playersInRange(ServerLevel level, BlockPos core) {
        return playersInRange(level, core, null);
    }

    /** 范围内的玩家；extra（通常是发起者）不在世界实体表里时（假玩家）也按位置计入。 */
    public static List<Player> playersInRange(ServerLevel level, BlockPos core, @Nullable Player extra) {
        AABB box = range(core);
        List<Player> players = new ArrayList<>(level.getEntitiesOfClass(Player.class, box, player -> !player.isSpectator()));
        if (extra != null && extra.level() == level && !extra.isSpectator() && box.contains(extra.position())
                && !players.contains(extra)) {
            players.add(extra);
        }
        return players;
    }

    /** 先按 UUID 查在线玩家（重新登录后是新实体）；查不到才用未移除的发起者引用。 */
    @Nullable
    private static Player initiator(ServerLevel level, RitualRun run) {
        Player player = level.getServer().getPlayerList().getPlayer(run.initiator());
        if (player != null) return player;
        Player ref = run.initiatorRef;
        return ref != null && !ref.isRemoved() && ref.getUUID().equals(run.initiator()) ? ref : null;
    }
}
