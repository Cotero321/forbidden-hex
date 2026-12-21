package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.item.MagicCoreItem;
import com.example.akaishi.forbidden.magic.MagicState;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.ancient.AncientCastRuntime;
import com.example.akaishi.forbidden.magic.ancient.AncientStatuses;
import com.example.akaishi.forbidden.magic.cast.MagicCastManager;
import com.example.akaishi.forbidden.magic.projectile.WandProjectileLaunch;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.MainDelivery;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.wand.WandItem;
import com.example.akaishi.forbidden.wand.WandModifiers;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/**
 * 法杖正式施法入口（2026-11-27 接入）：只施放 SemanticVersion=3 新核，按主投送分派到新执行器。
 * 旧核不再施放（用户 Q2「旧的不需要了」）；旧链代码本批保留未删。古代咒核由 WandItem 先行分流，不经过这里。
 *
 * <p>准入只负责解锁（测试期全部解锁，用户 Q1）。敌我、PvP、主人、隐身、射程与视线由各执行器自身判定
 * （{@code ReworkDirectCasts.legalTarget} / {@code ReworkProjectiles.legal}），这里不重复、也不放宽。
 */
public final class ReworkWandCasting {
    private ReworkWandCasting() {}

    /** Direct casts must be executed exactly on their ready tick; a later tick cancels with MISSED_TICK. */
    private static final Map<UUID, List<ReworkDirectCasts.Cast>> DIRECT = new HashMap<>();

    private static final int CHARGE_TICKS = 30, FULL_HOLD_TICKS = 30;
    private static final Map<UUID, ChargeHold> CHARGING = new HashMap<>();
    private static final Map<UUID, ChargeRelease> RELEASING = new HashMap<>();

    static void clearServerState() {
        DIRECT.clear();
        CHARGING.clear();
        RELEASING.clear();
    }

    static final class ChargeDeflection {
        double degrees;
        double azimuth;
    }

    private record ChargeHold(ServerPlayer owner, ServerLevel level, MagicState state, InteractionHand hand,
                              int selectedSlot, ItemStack wand, ItemStack contents, long started,
                              ReworkPlanCompiler.Request request, ExactValue perturbationFactor, ChargeDeflection deflection,
                              ChargeAudio audio) {}
    private static final class ChargeAudio {
        private final ReworkCastFx.Stream stream;
        private long refreshed = Long.MIN_VALUE;
        private boolean ready;

        private ChargeAudio(ServerPlayer owner, InteractionHand hand, ReworkPlanCompiler.Request request) {
            stream = new ReworkCastFx.Stream(owner, hand, request, true);
        }

        private void refresh(ServerPlayer owner, long now, long elapsed) {
            if (refreshed == Long.MIN_VALUE || now - refreshed >= 5) {
                refreshed = now;
                stream.origin(ReworkCastFx.Phase.HOLD, (short) Math.min(59, elapsed));
                stream.sound(ReworkCastFx.Sound.HOLD_CHARGE, owner.getEyePosition());
            }
            if (!ready && elapsed >= CHARGE_TICKS) {
                ready = true;
                stream.sound(ReworkCastFx.Sound.CHARGE_READY, owner.getEyePosition());
            }
        }

        private void stop(ReworkCastSessions.Stop reason) {
            stream.origin(ReworkCastFx.Phase.STOP, (short) reason.ordinal());
        }
    }
    private record ChargeRelease(ServerPlayer owner, InteractionHand hand, long intent,
                                 ReworkPlanCompiler.Request request) {}

    /** 测试期全部解锁（用户 2026-11-27 Q1）；正式解锁规则定下后只改这里。 */
    static boolean unlocked(ServerPlayer player, ReworkCompiledPlan plan) { return true; }
    private static boolean admit(ServerPlayer player, ReworkCompiledPlan plan) {
        return player.isAlive() && !player.isSpectator() && unlocked(player, plan);
    }
    private static final ReworkServerSessions.Checks CHECKS = new ReworkServerSessions.Checks() {
        public boolean admitted(ServerPlayer p, ReworkCompiledPlan plan) { return admit(p, plan); }
        public boolean target(ServerPlayer p, String effectId, UUID target) { return !p.isSpectator(); }
    };
    private static final ReworkDirectCasts.Authority DIRECT_AUTHORITY = new ReworkDirectCasts.Authority() {
        public boolean admitted(ServerPlayer p, ReworkCompiledPlan plan) { return admit(p, plan); }
        public boolean target(ServerPlayer p, String effectId, LivingEntity target) { return !p.isSpectator(); }
    };
    private static final ReworkPlacements.Authority PLACE_AUTHORITY = new ReworkPlacements.Authority() {
        public boolean admitted(ServerPlayer p, ReworkCompiledPlan plan) { return admit(p, plan); }
        public boolean target(ServerPlayer p, String effectId, LivingEntity target) { return !p.isSpectator(); }
    };

    /** Server right-click entry. Starts a cast or starts holding a charge; holding never pays. */
    public static boolean castFromHand(ServerPlayer player, InteractionHand hand, ItemStack wand) {
        ReworkServerSessions.requireThread(player);
        if (isCharging(player)) { reject(player, "busy"); return false; }
        ItemStack spell = WandItem.spell(wand);
        if (spell.isEmpty()) { reject(player, "no_spell"); return false; }
        int version = MagicCoreItem.semanticVersion(spell);
        if (version != MagicCoreItem.REWORK_VERSION) {
            reject(player, version == MagicCoreItem.LEGACY_VERSION ? "legacy_core" : "core_unsupported");
            return false;
        }
        var request = request(player, wand, spell);
        if (request == null) return false;
        long now = ReworkServerSessions.clock(player);
        try {
            // Routing only: the session recompiles from the same input with its own server snapshot.
            var plan = ReworkPlanCompiler.compile(request);
            var state = MagicStates.state(player);
            if (state == null) return reject(player, "service_unavailable");
            if (state.reworkSessions().busy() || MagicCastManager.isLegacyCasting(player))
                return reject(player, "busy");
            if (!ReworkCorePlans.supported(plan)) return reject(player, "unsupported_words");
            var readiness = state.reworkCooldowns().readiness(now, plan.cooldownKeys());
            if (!readiness.ready()) {
                long core = readiness.effectRemainingTicks().values().stream().mapToLong(Long::longValue).max().orElse(0);
                long shared = readiness.sharedLockRemainingTicks();
                if (core == 0 && shared == 0) return reject(player, "busy");
                player.displayClientMessage(Component.translatable("gui.forbidden_hex.wand.cast.remaining",
                        seconds(core), seconds(shared)).withStyle(ChatFormatting.RED), true);
                return false;
            }
            if (hasCharge(plan)) {
                if (!beginCharge(player, hand, wand, now, request, plan)) return reject(player, "not_admitted");
                return true;
            }
            return dispatch(player, hand, now, request, plan);
        } catch (IllegalArgumentException refused) {
            refuse(player, refused.getMessage());
            return false;
        }
    }

    private static String seconds(long ticks) {
        return String.format(java.util.Locale.ROOT, "%.2f", ticks / 20.0);
    }

    static boolean hasCharge(ReworkCompiledPlan plan) {
        return plan.syntax().normalizedWords().stream().anyMatch(word -> word.label().equals(WordKey.CHARGE.label()));
    }

    public static boolean isCharging(ServerPlayer player) { return CHARGING.containsKey(player.getUUID()); }

    private static boolean beginCharge(ServerPlayer player, InteractionHand hand, ItemStack wand, long now,
                                       ReworkPlanCompiler.Request request, ReworkCompiledPlan plan) {
        MagicState state = MagicStates.state(player);
        if (state == null || state.reworkSessions().busy() || player.isUsingItem() || player.containerMenu != player.inventoryMenu
                || !admit(player, plan) || !wandBinding(player, hand, wand)
                || plan.syntax().mainDelivery() != MainDelivery.PROJECT || !ReworkProjectiles.supported(plan)
                || ReworkWandExit.supported(player) != ReworkWandExit.Rejection.NONE
                || !state.reworkCooldowns().readiness(now, plan.cooldownKeys()).ready()) return false;
        var hold = new ChargeHold(player, player.serverLevel(), state, hand, player.getInventory().selected, wand,
                ReworkServerSessions.stableContents(wand), now, request, plan.modifiers().perturbationFactor(), new ChargeDeflection(),
                new ChargeAudio(player, hand, request));
        CHARGING.put(player.getUUID(), hold);
        player.startUsingItem(hand);
        if (holding(hold, player)) {
            hold.audio().refresh(player, now, 0);
            ReworkServerSessions.syncState(player);
            return true;
        }
        CHARGING.remove(player.getUUID(), hold);
        return false;
    }

    private static boolean wandBinding(ServerPlayer player, InteractionHand hand, ItemStack wand) {
        return player.getItemInHand(hand) == wand && wand.getCount() == 1 && WandModifiers.validWand(wand)
                && !MagicCastManager.isLegacyCasting(player) && !AncientCastRuntime.busy(player)
                && !AncientStatuses.castBlocked(player);
    }

    private static boolean holding(ChargeHold hold, ServerPlayer player) {
        return hold.owner() == player && hold.level() == player.level() && hold.state() == MagicStates.state(player)
                && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && player.containerMenu == player.inventoryMenu && player.getInventory().selected == hold.selectedSlot()
                && player.isUsingItem() && player.getUsedItemHand() == hold.hand() && player.getUseItem() == hold.wand()
                && wandBinding(player, hold.hand(), hold.wand())
                && ItemStack.isSameItemSameTags(hold.contents(), ReworkServerSessions.stableContents(hold.wand()));
    }

    /** Handle exactly one native release for the original wand use. Vanilla's remaining duration is not a clock. */
    public static boolean releaseCharge(ServerPlayer player, ItemStack wand) {
        ReworkServerSessions.requireThread(player);
        ChargeHold hold = CHARGING.get(player.getUUID());
        if (hold == null || hold.owner() != player || hold.wand() != wand) return isChargeCore(WandItem.spell(wand));
        CHARGING.remove(player.getUUID(), hold);
        long now = ReworkServerSessions.clock(player);
        long elapsed = now - hold.started();
        if (!holding(hold, player) || elapsed < 0 || elapsed >= CHARGE_TICKS + FULL_HOLD_TICKS) {
            hold.audio().stop(ReworkCastSessions.Stop.BINDING_INVALID);
            ReworkServerSessions.syncState(player);
            return true;
        }
        hold.audio().refresh(player, now, elapsed);
        hold.audio().stop(ReworkCastSessions.Stop.RELEASED);
        int chargedTicks = (int) Math.min(CHARGE_TICKS, elapsed);
        var input = hold.request();
        var request = new ReworkPlanCompiler.Request(input.syntax(), input.wand(), input.sourceId(), input.wordInks(),
                input.targetCapacities(), input.channelPackages(), chargedTicks, input.sanityFraction(), false,
                input.selectedVariants());
        var release = new ChargeRelease(player, hold.hand(), now, request);
        RELEASING.put(player.getUUID(), release);
        try {
            var cast = ReworkProjectiles.begin(player, hold.hand(), now, request, CHECKS);
            if (cast == null) reject(player, "not_admitted");
            else cast.chargeDeflection = hold.deflection();
        } catch (IllegalArgumentException refused) {
            refuse(player, refused.getMessage());
        } finally {
            RELEASING.remove(player.getUUID(), release);
            ReworkServerSessions.syncState(player);
        }
        return true;
    }

    private static boolean isChargeCore(ItemStack spell) {
        if (MagicCoreItem.semanticVersion(spell) != MagicCoreItem.REWORK_VERSION) return false;
        for (int slot = 0; slot < MagicCoreItem.SLOTS; slot++) {
            var word = ReworkWordCatalog.byId(MagicCoreItem.rawWord(spell, slot));
            if (word != null && word.label().equals(WordKey.CHARGE.label())) return true;
        }
        return false;
    }

    /** The scoped handoff is consumed before starting a session. It cannot authorize a different request. */
    static boolean consumeChargeRelease(ServerPlayer player, InteractionHand hand, long intent,
                                        ReworkPlanCompiler.Request request) {
        var release = RELEASING.get(player.getUUID());
        return release != null && release.owner() == player && release.hand() == hand && release.intent() == intent
                && release.request() == request && RELEASING.remove(player.getUUID(), release);
    }

    public static void chargeHurt(ServerPlayer player, float amount) {
        if (!(amount > 0) || !Float.isFinite(amount)) return;
        var hold = CHARGING.get(player.getUUID());
        if (hold == null || !holding(hold, player)) return;
        var deflection = hold.deflection();
        double degrees = ReworkChannels.damageDeflection(amount, hold.perturbationFactor());
        if (degrees > deflection.degrees) {
            deflection.degrees = degrees;
            deflection.azimuth = player.getRandom().nextDouble() * 360;
        }
    }

    public static void stopHoldingCharge(ServerPlayer player, ItemStack wand) {
        ChargeHold hold = CHARGING.get(player.getUUID());
        if (hold != null && hold.owner() == player && hold.wand() == wand) {
            CHARGING.remove(player.getUUID(), hold);
            hold.audio().stop(ReworkCastSessions.Stop.RELEASED);
            ReworkServerSessions.syncState(player);
        }
    }

    public static void cancelCharge(ServerPlayer player) {
        ChargeHold hold = CHARGING.get(player.getUUID());
        if (hold == null || hold.owner() != player) return;
        CHARGING.remove(player.getUUID(), hold);
        hold.audio().stop(ReworkCastSessions.Stop.BINDING_INVALID);
        if (player.isUsingItem() && player.getUseItem() == hold.wand()) player.stopUsingItem();
        ReworkServerSessions.syncState(player);
    }

    /** Core slots → normalized request. wordInks covers exactly the normalized words (merged words carry no ink). */
    static ReworkPlanCompiler.Request request(ServerPlayer player, ItemStack wand, ItemStack spell) {
        var input = ReworkCorePlans.input(wand, spell);
        if (input.issue() != null) {
            player.displayClientMessage(input.issue().copy().withStyle(ChatFormatting.RED), true);
            return null;
        }
        return input.request();
    }

    private static boolean dispatch(ServerPlayer player, InteractionHand hand, long intent,
                                    ReworkPlanCompiler.Request request, ReworkCompiledPlan plan) {
        MainDelivery delivery = plan.syntax().mainDelivery();
        LivingEntity target = player;
        if (delivery == MainDelivery.ATTACH && !(plan.effects().size() == 1
                && plan.effects().get(0).word().key() == WordKey.DECOY)) {
            target = aimed(player, ReworkWorldAmounts.hp(plan.effects().get(0).spatial().range()));
            if (target == null) return reject(player, "no_target");
        }
        boolean started = switch (delivery) {
            case PROJECT, SWEEP -> ReworkProjectiles.begin(player, hand, intent, request, CHECKS) != null;
            case ORBIT -> {
                // 绕+屏 is a caster-anchored direct screen; 绕+击(/叉) are orbit carriers.
                if (ReworkProjectiles.supported(plan)) yield ReworkProjectiles.begin(player, hand, intent, request, CHECKS) != null;
                yield direct(player, hand, intent, request, player);
            }
            case PLACE -> ReworkPlacements.castFromHand(player, hand, intent, request, PLACE_AUTHORITY);
            case CHANNEL -> ReworkChannels.begin(player, hand, intent, request, CHECKS) != null;
            case ATTACH -> ReworkAttachedFields.fieldSyntax(plan.syntax())
                    ? ReworkAttachedFields.castFromHand(player, hand, intent, request, target, DIRECT_AUTHORITY)
                    : direct(player, hand, intent, request, target);
            default -> direct(player, hand, intent, request, player);
        };
        if (!started) reject(player, "not_admitted");
        return started;
    }

    private static boolean direct(ServerPlayer player, InteractionHand hand, long intent,
                                  ReworkPlanCompiler.Request request, LivingEntity target) {
        var cast = ReworkDirectCasts.begin(player, hand, intent, request, target, DIRECT_AUTHORITY);
        if (cast == null) return false;
        DIRECT.computeIfAbsent(player.getUUID(), k -> new ArrayList<>()).add(cast);
        // No windup: the ready tick is this tick, so execute now rather than wait for the next owner tick.
        step(player, ReworkServerSessions.clock(player));
        return true;
    }

    /** Owner tick, called from {@link ReworkServerSessions#advance} before the session clock advances. */
    static void step(ServerPlayer player, long now) {
        ChargeHold hold = CHARGING.get(player.getUUID());
        if (hold != null && (!holding(hold, player) || now - hold.started() >= CHARGE_TICKS + FULL_HOLD_TICKS))
            cancelCharge(player);
        else if (hold != null) hold.audio().refresh(player, now, now - hold.started());
        List<ReworkDirectCasts.Cast> casts = DIRECT.get(player.getUUID());
        if (casts == null) return;
        for (var cast : List.copyOf(casts)) {
            if (cast.session().state() == ReworkCastSessions.State.ENDED) { casts.remove(cast); continue; }
            if (now < cast.session().readyTick()) continue;
            casts.remove(cast); // Before execute: native callbacks may reenter advance().
            var result = ReworkDirectCasts.execute(cast);
            var reason = cast.session().stopReason();
            if (reason != ReworkCastSessions.Stop.NO_RESOURCES && reason != ReworkCastSessions.Stop.COOLDOWN_CHANGED)
                report(player, result.status());
        }
        if (casts.isEmpty()) DIRECT.remove(player.getUUID());
    }
    static void forget(Player player) { DIRECT.remove(player.getUUID()); }

    /** Living body under the crosshair within {@code range}, blocks occluding; null when nothing is aimed at. */
    static LivingEntity aimed(ServerPlayer player, double range) {
        if (!(range > 0) || !Double.isFinite(range)) return null;
        Vec3 eye = player.getEyePosition(), far = eye.add(player.getViewVector(1f).scale(range));
        Vec3 end = WandProjectileLaunch.clipLoadedBlocks(player.serverLevel(),
                new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        var hit = ProjectileUtil.getEntityHitResult(player, eye, end, player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1),
                e -> e instanceof LivingEntity && e != player && !e.isSpectator() && e.isPickable(), eye.distanceToSqr(end));
        return hit != null && hit.getEntity() instanceof LivingEntity living ? living : null;
    }

    private static void report(ServerPlayer player, ReworkDirectCasts.Status status) {
        if (status == ReworkDirectCasts.Status.RESISTED) reject(player, "rework_resisted");
        else if (status == ReworkDirectCasts.Status.NOT_PUBLISHED) reject(player, "rework_not_published");
    }
    static boolean reject(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("gui.forbidden_hex.wand.cast." + key).withStyle(ChatFormatting.RED), true);
        return false;
    }
    private static void refuse(ServerPlayer player, String reason) {
        player.displayClientMessage(Component.translatable("gui.forbidden_hex.wand.cast.rework_refused",
                Component.literal(reason == null ? "" : reason)).withStyle(ChatFormatting.RED), true);
    }
}
