package com.example.akaishi.forbidden.unnameable;

import com.example.akaishi.forbidden.forge.CodexReadingProgress;
import com.example.akaishi.config.ModConfig;
import com.example.akaishi.forbidden.effect.AkaishiForbiddenEffects;
import com.example.akaishi.forbidden.sanity.SanityPenalties;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.sanity.SanityState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * 不可名状的统一施加入口（规格 v2 §2，2026-11-26 第 1 步）。
 *
 * <p>所有来源（母神祭坛、仪式完成、阿盖托洛丝、理智过低、高压，以及以后的法术、物品、结构）都经
 * {@link #afflict} 施加：内部按原版规则 {@code addEffect}，并把来源 ID 记入玩家的
 * {@link UnnameableSourceSet}。解析结果变化时打理智同步脏标记，随理智同步包下发档案参数。
 *
 * <p>只在服务端调用。等级合并仍是原版规则：低等级、短时长的施加不会降低身上已有的更高等级，
 * 但来源照样记录（它同样在作用，参与上限与色偏的解析）。
 */
public final class Unnameable {

    /** 来源剪枝周期（tick），与理智结算同为 1 秒 */
    public static final int PRUNE_PERIOD_TICKS = 20;

    private static final Logger LOGGER = LogManager.getLogger("akaishi.unnameable");

    private Unnameable() {
    }

    /** 默认旗标施加（非环境、显示粒子、显示图标，与原版三参构造一致） */
    public static boolean afflict(Player player, ResourceLocation sourceId, int durationTicks, int amplifier) {
        return afflict(player, sourceId, durationTicks, amplifier, false, true, true, null);
    }

    /**
     * 施加不可名状并记录来源。
     *
     * @param sourceId 来源 ID（见 {@link UnnameableSources}）；null 或未登记按默认档案
     * @param cause    原版效果来源实体，可为 null
     * @return 原版 {@code addEffect} 的返回值（效果是否被新增或更新）；客户端、非正时长或效果未注册时为 false
     */
    public static boolean afflict(Player player, ResourceLocation sourceId, int durationTicks, int amplifier,
                                  boolean ambient, boolean visible, boolean showIcon, Entity cause) {
        if (player == null || player.level().isClientSide() || durationTicks <= 0) {
            return false;
        }
        MobEffect effect = effect();
        if (effect == null) {
            return false;
        }
        int amp = Math.max(0, Math.min(255, amplifier));
        boolean changed = player.addEffect(
                new MobEffectInstance(effect, durationTicks, amp, ambient, visible, showIcon), cause);
        SanityState state = SanityServiceImpl.state(player);
        if (state != null) {
            if (player instanceof ServerPlayer && player.hasEffect(effect)) {
                CodexReadingProgress.observeUnnameable(state, sourceId);
            }
            if (state.unnameableSources().apply(sourceId, durationTicks)) state.markDirty();
        }
        return changed;
    }

    /** Tick the natural source before SAN synchronization. Timed sources retain their pruning cadence. */
    public static void serverTick(ServerLevel level) {
        boolean pruneNow = level.getGameTime() % PRUNE_PERIOD_TICKS == 0;
        for (ServerPlayer player : level.players()) {
            try {
                tickLowSanity(player);
                if (pruneNow) {
                    prune(player, PRUNE_PERIOD_TICKS);
                }
            } catch (Throwable t) {
                LOGGER.warn("[akaishi] 不可名状来源剪枝异常（已隔离）: {}", player.getUUID(), t);
            }
        }
    }

    public static void tickLowSanity(Player player) {
        SanityState state = SanityServiceImpl.state(player);
        if (state == null || player.level().isClientSide()) {
            return;
        }
        boolean enabled = ModConfig.sanityEnabled && player.isAlive();
        if (state.unnameableSources().tickLowSanity(SanityPenalties.percentBase(state), enabled)) {
            state.markDirty();
        }
    }

    /** Resolve both sources on the server and use the same merge for the local synchronized view. */
    public static int amplifier(LivingEntity entity, int lowSanityGrade) {
        MobEffect effect = effect();
        MobEffectInstance timed = entity == null || effect == null ? null : entity.getEffect(effect);
        return Math.max(lowSanityGrade - 1, timed == null ? -1 : timed.getAmplifier());
    }

    public static boolean isAffected(LivingEntity entity) {
        SanityState state = entity instanceof Player player ? SanityServiceImpl.state(player) : null;
        int naturalGrade = state == null ? 0 : state.unnameableSources().resolved().lowSanityGrade();
        return amplifier(entity, naturalGrade) >= 0;
    }

    /** Advance or clear the timed source metadata when the vanilla effect is removed. */
    public static void prune(Player player, int elapsedTicks) {
        SanityState state = SanityServiceImpl.state(player);
        if (state == null) {
            return;
        }
        MobEffect effect = effect();
        UnnameableSourceSet sources = state.unnameableSources();
        boolean changed = effect == null || !player.hasEffect(effect)
                ? sources.clearTimedSources()
                : sources.tick(elapsedTicks);
        if (changed) {
            state.markDirty();
        }
    }

    private static MobEffect effect() {
        return AkaishiForbiddenEffects.UNNAMEABLE == null ? null : AkaishiForbiddenEffects.UNNAMEABLE.get();
    }
}