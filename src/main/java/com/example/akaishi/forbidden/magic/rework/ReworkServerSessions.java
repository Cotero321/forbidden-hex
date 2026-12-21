package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.armor.ArmorTraitRuntime;
import com.example.akaishi.forbidden.magic.ancient.AncientCastRuntime;
import com.example.akaishi.forbidden.magic.ancient.AncientStatuses;
import com.example.akaishi.forbidden.magic.*;
import com.example.akaishi.forbidden.magic.cast.*;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.wand.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import java.util.*;

/** Internal server integration, not a network/legacy-core casting endpoint.
 * The world consumer must supply authoritative unlock/permission/collision admission and staging.
 * No built-in permissive Checks, debug command or client packet can grant this admission.
 */
public final class ReworkServerSessions {
    public interface Checks {
        boolean admitted(ServerPlayer player, ReworkCompiledPlan plan);
        boolean target(ServerPlayer player, String effectId, UUID target);
    }
    private interface TransferableHost extends ReworkCastSessions.Host {
        void refundTo(ServerPlayer original,ServerPlayer target);
        void commitArmorCast();
        boolean bindUse(ItemStack stack);
        boolean unbindUse(ItemStack stack);
        boolean matchesWand(ItemStack stack);
        InteractionHand hand();
        ReworkCastFx.Stream visuals();
    }
    private static final class RefundBinding {
        ServerPlayer payer; ItemStack carrier;
        RefundBinding(ServerPlayer payer,ItemStack carrier){this.payer=payer;this.carrier=carrier;}
    }
    private ReworkServerSessions() {}
    private record StateMirror(ServerPlayer owner, MagicCastState state) {}
    private static final Map<UUID, StateMirror> STATE_MIRRORS = new HashMap<>();

    /** 停服后统一清理词魔法 rework 全子系统的服务端瞬态会话与载体缓存。 */
    public static void clearAllServerState() {
        STATE_MIRRORS.clear();
        ReworkAttachedFields.clearServerState();
        ReworkChannels.clearServerState();
        ReworkControl.clearServerState();
        ReworkGuardLink.clearServerState();
        ReworkMarks.clearServerState();
        ReworkPlacedScreens.clearServerState();
        ReworkPlacements.clearServerState();
        ReworkProjectiles.clearServerState();
        ReworkTriggers.clearServerState();
        ReworkWandCasting.clearServerState();
        ReworkWardZones.clearServerState();
    }

    /** Presentation mirror of the authoritative session; never used to admit a cast. */
    public static MagicCastState stateOf(Player player) {
        if (player instanceof ServerPlayer server && ReworkWandCasting.isCharging(server)) return MagicCastState.CHARGING;
        var state = player == null ? null : MagicStates.state(player);
        if (state == null || !state.reworkSessions().busy()) return MagicCastState.IDLE;
        var session = state.reworkSessions().current();
        return switch (session.state()) {
            case WINDUP, READY -> MagicCastState.CHARGING;
            case ACTIVE -> session.plan().syntax().mainDelivery() == ReworkWordCatalog.MainDelivery.CHANNEL
                    ? MagicCastState.CHANNELING : session.plan().price().packages().size() > 1
                    ? MagicCastState.VOLLEYING : MagicCastState.CHARGING;
            default -> MagicCastState.IDLE;
        };
    }

    static void syncState(ServerPlayer player) {
        MagicCastState next = stateOf(player);
        StateMirror previous = STATE_MIRRORS.get(player.getUUID());
        if (previous == null && next == MagicCastState.IDLE) return;
        if (previous == null || previous.owner() != player || previous.state() != next)
            MagicCastStateS2C.send(player, next);
        if (next == MagicCastState.IDLE) STATE_MIRRORS.remove(player.getUUID());
        else STATE_MIRRORS.put(player.getUUID(), new StateMirror(player, next));
    }
    /** Only ordinary right-click casts own a vanilla use. Charge holds start separately and release into flight. */
    public static boolean startWandUse(ServerPlayer player, InteractionHand hand, ItemStack wand) {
        requireThread(player);
        var state = MagicStates.state(player);
        if (state == null) return false;
        if (ReworkWandCasting.isCharging(player)) return using(player, hand, wand);
        var engine = state.reworkSessions();
        // A zero-windup direct spell can complete inside dispatch, before vanilla use starts.
        if (!engine.busy()) {
            MagicCastManager.syncState(player);
            return true;
        }
        if (!(engine.lifecycleHost() instanceof TransferableHost host)
                || host.hand() != hand || !host.bindUse(wand)) return false;
        player.startUsingItem(hand);
        // Forge may veto the native use. Never keep a paid channel running without its hand.
        if (using(player, hand, wand)) return true;
        stopWandUse(player, wand);
        return false;
    }

    private static boolean using(ServerPlayer player, InteractionHand hand, ItemStack wand) {
        return player.isUsingItem() && player.getUsedItemHand() == hand && player.getUseItem() == wand;
    }

    public static void stopWandUse(ServerPlayer player, ItemStack wand) {
        stopWandUse(player, wand, false);
    }

    public static void stopWandUse(ServerPlayer player, ItemStack wand, boolean released) {
        requireThread(player);
        var state = MagicStates.state(player);
        if (state == null) return;
        var engine = state.reworkSessions();
        if (engine.busy() && engine.lifecycleHost() instanceof TransferableHost host
                && (host.unbindUse(wand) || released && host.matchesWand(wand)))
            engine.cancel(engine.current(), ReworkCastSessions.Stop.RELEASED, clock(player));
    }

    public static ReworkCastSessions.Session begin(ServerPlayer player, InteractionHand hand, long intent,
                                                   ReworkPlanCompiler.Request input, Checks checks) {
        return begin(player,hand,intent,input,checks,false);
    }
    /** Detached carrier consumer entry (投); the plain entry above keeps rejecting these plans before payment. */
    public static ReworkCastSessions.Session beginDetached(ServerPlayer player, InteractionHand hand, long intent,
                                                           ReworkPlanCompiler.Request input, Checks checks) {
        return begin(player,hand,intent,input,checks,true);
    }
    private static ReworkCastSessions.Session begin(ServerPlayer player, InteractionHand hand, long intent,
                                                    ReworkPlanCompiler.Request input, Checks checks, boolean detached) {
        requireThread(player); Objects.requireNonNull(hand); Objects.requireNonNull(input); Objects.requireNonNull(checks);
        if (MagicCastManager.isLegacyCasting(player) || AncientCastRuntime.busy(player) || AncientStatuses.castBlocked(player)) return null;
        var state=MagicStates.state(player);
        if (state==null) return null;
        ItemStack original=player.getItemInHand(hand);
        if (!WandModifiers.validWand(original) || original.getCount()!=1) return null;
        var profile=ReworkWandProfile.of(WandItem.tipId(original),WandItem.handleId(original),WandItem.coreId(original));
        boolean chargeRelease=ReworkWandCasting.consumeChargeRelease(player,hand,intent,input);
        if (ReworkWandCasting.isCharging(player)) return null;
        if (!profile.parts().equals(input.wand().parts()) || input.thirdSubmission()
                || input.chargedTicks()!=0 && !chargeRelease)
            throw new IllegalArgumentException("Part/charge/third-submission context needs server ownership");
        var sanity=SanityServiceImpl.state(player);
        ExactValue fraction=sanity==null || sanity.effectiveMax()<=0 ? ExactValue.ZERO
                : sanity.sanExact().divide(LegacyResourceProjection.importFiniteFloat(sanity.effectiveMax())).clamp(ExactValue.ZERO,ExactValue.ONE);
        // SAN resonance is an admission snapshot, not a caller-supplied output multiplier.
        var request=new ReworkPlanCompiler.Request(input.syntax(),profile,input.sourceId(),
                input.wordInks(),input.targetCapacities(),input.channelPackages(),input.chargedTicks(),fraction,false,input.selectedVariants());
        var source = MagicSource.valueOf(request.sourceId().toUpperCase(Locale.ROOT));
        boolean mana = source.isMana();
        boolean offensive = request.wordInks().keySet().stream().map(ReworkWordCatalog::byId)
                .anyMatch(word -> word != null && word.effect() && word.axis() == ReworkWordCatalog.Axis.ATTACK);
        var armorCast = ArmorTraitRuntime.beginCast(player, offensive);
        double power = MagicAttributes.spellPower(player);
        double baseSpeed = MagicAttributes.castSpeed(player);
        ExactValue windupFactor = windupFactor(baseSpeed, armorCast.speedPp());
        var quotedCostFactor = mana ? manaCostFactor(player, state, source, armorCast, true) : ExactValue.ONE;
        var equipment = new ReworkPlanCompiler.Equipment(
                gearFactor(1 + power),
                gearFactor(1 + Math.min(MagicAttributes.MAX_SPELL_POWER, power + armorCast.powerPp() / 100)),
                windupFactor, gearFactor(MagicAttributes.cooldownMultiplier(player)),
                quotedCostFactor);
        var plan = ReworkPlanCompiler.compile(request, equipment);
        var normalFactor = windupFactor(baseSpeed, armorCast.speedWithoutStandingPp());
        ReworkCastSessions.StandingWindup standing = null;
        if (!normalFactor.equals(windupFactor)) {
            boolean quick = plan.gcdMode() == ReworkCooldownLedger.GcdMode.QUICK;
            standing = new ReworkCastSessions.StandingWindup(
                    ReworkPlanCompiler.windup(plan.effects(), quick, windupFactor),
                    ReworkPlanCompiler.windup(plan.effects(), quick, normalFactor),
                    () -> clock(player), () -> armorCast.retainsStandingSpeed(player));
        }
        if (ReworkWandCasting.hasCharge(plan)!=chargeRelease)
            throw new IllegalArgumentException("Charge requires a native server-side release");
        int selected=player.getInventory().selected;
        var level=player.serverLevel();
        ItemStack stable=stableContents(original);
        RefundBinding refundBinding=new RefundBinding(player,original);
        var account=new PaymentReceipt.CarrierAccount() {
            private final ExactValue frozenCap=capacity(player,original,source);
            public ItemStack carrier(){return refundBinding.carrier;}
            public boolean supportsExactBalance(){return true;}
            public ExactValue availableExact(){return WandItem.extraExact(refundBinding.carrier,source).min(cap());}
            public float available(){return LegacyResourceProjection.projectForDisplay(availableExact());}
            public void setBalance(float amount){setBalanceExact(LegacyResourceProjection.importFiniteFloat(amount));}
            public void setBalanceExact(ExactValue amount){WandItem.setExtraExact(refundBinding.carrier,source,amount.clamp(ExactValue.ZERO,cap()));}
            private ExactValue cap(){return frozenCap.min(capacity(refundBinding.payer,refundBinding.carrier,source));}
        };
        var session=state.reworkSessions().begin(intent,plan,new TransferableHost() {
            private ReworkCastFx.Stream stream;
            public InteractionHand hand() { return hand; }
            public ReworkCastFx.Stream visuals() {
                // Both hit triggers detach at launch. This session owns only their windup and
                // cancellation at the wand. The prepaid carrier owns the release and hit.
                if (plan.effects().size()!=1 && !(detached && (ReworkTriggers.decoyTemplate(plan)
                        || ReworkTriggers.markTemplate(plan)))) return null;
                if (stream==null) stream=new ReworkCastFx.Stream(player,hand,request);
                return stream;
            }
            private boolean paidMana, paymentFailed;
            private boolean ownsUse;
            public boolean matchesWand(ItemStack stack) { return stack == original && !chargeRelease; }
            public boolean bindUse(ItemStack stack) {
                if (!matchesWand(stack) || ownsUse) return false;
                ownsUse = true;
                return true;
            }
            public boolean unbindUse(ItemStack stack) {
                if (!ownsUse || stack != original) return false;
                ownsUse = false;
                return true;
            }
            public void commitArmorCast() {
                ArmorTraitRuntime.commitCast(player, armorCast, paidMana);
            }
            public void ended(ReworkCastSessions.Stop reason) {
                // A settled one-shot can invalidate its own admission check (e.g. installing
                // the only decoy, or removing the last state). Keep the actual engine stop
                // and progression intact. Only its completed visual receipt should linger.
                boolean settled = reason == ReworkCastSessions.Stop.BINDING_INVALID
                        && stream != null && stream.settledOnce() && bound();
                if (unbindUse(original) && using(player, hand, original)) player.stopUsingItem();
                syncState(player);
                if (reason == ReworkCastSessions.Stop.NO_RESOURCES)
                    ReworkWandCasting.reject(player, paymentFailed ? "payment_failed" : "busy");
                else if (reason == ReworkCastSessions.Stop.COOLDOWN_CHANGED)
                    ReworkWandCasting.reject(player, "cooldown");
                if (reason==ReworkCastSessions.Stop.COMPLETE)
                    com.example.akaishi.forbidden.forge.CodexExperienceNotes.wandCompleted(player);
                if (stream==null) return;
                if (!settled && reason!=ReworkCastSessions.Stop.COMPLETE)
                    stream.origin(ReworkCastFx.Phase.FAIL,(short)reason.ordinal());
                stream.origin(ReworkCastFx.Phase.STOP,(short)(settled ? ReworkCastSessions.Stop.COMPLETE : reason).ordinal());
            }
            private boolean bound(){
                return refundBinding.payer==player && player.isAlive() && !player.isRemoved() && player.serverLevel()==level
                        && (!ownsUse || using(player, hand, original))
                        && (!chargeRelease || player.containerMenu==player.inventoryMenu)
                        && player.getInventory().selected==selected && player.getItemInHand(hand)==original
                        && original.getCount()==1 && same(stable,stableContents(original))
                        && MagicStates.state(player)==state && !MagicCastManager.isLegacyCasting(player)
                        && !AncientCastRuntime.busy(player) && !AncientStatuses.castBlocked(player);
            }
            public boolean valid(){return bound() && checks.admitted(player,plan) && bound();}
            public ReworkCastSessions.Payment pay(int index,java.math.BigInteger price){
                if (mana) {
                    var currentFactor = manaCostFactor(player, state, source, armorCast, index == 0);
                    if (!currentFactor.equals(quotedCostFactor)) {
                        var exactPrice = plan.price().packages().get(index).exactCostU();
                        price = exactPrice.divide(quotedCostFactor).multiply(currentFactor).ceilNonNegativePrice();
                    }
                }
                var quote=index==0?AncientCastRuntime.applySigil(price,AncientCastRuntime.activeSigil(player)):price;
                PaymentReceipt receipt=MagicPayment.payQuoted(player,source,quote,account);
                if (receipt==null) { paymentFailed=true; return null; }
                if (index == 0) paidMana = mana && (receipt.mainPaidExact().signum() > 0 || receipt.extraPaidExact().signum() > 0);
                return ()->{
                    MagicPayment.refund(refundBinding.payer,receipt,1);
                    if (receipt.hasUncertainRefund()) return ReworkCastSessions.Refund.UNCERTAIN;
                    return receipt.refundSettled()?ReworkCastSessions.Refund.DONE:ReworkCastSessions.Refund.PENDING;
                };
            }
            public boolean permitsTarget(String effect,UUID target){return bound() && checks.target(player,effect,target) && bound();}
            // A launched carrier survives hand/slot changes and release, never death, dimension or a state swap.
            public boolean releasedValid(){
                return refundBinding.payer==player && player.isAlive() && !player.isRemoved()
                        && player.serverLevel()==level && MagicStates.state(player)==state;
            }
            public boolean permitsReleasedTarget(String effect,UUID target){
                return releasedValid() && checks.target(player,effect,target) && releasedValid();
            }
            public void refundTo(ServerPlayer old,ServerPlayer target){
                if (refundBinding.payer!=old || !old.getUUID().equals(target.getUUID()))
                    throw new IllegalArgumentException("Refund clone must replace the same owner instance/UUID");
                int slot=hand==InteractionHand.OFF_HAND?40:selected;
                ItemStack candidate=target.getInventory().getItem(slot);
                // A proven copy of the exact old slot may receive the old wand refund. A replacement
                // already in that slot before clone cannot claim a detached original's receipt.
                if (old.getInventory().getItem(slot)==refundBinding.carrier && same(refundBinding.carrier,candidate))
                    refundBinding.carrier=candidate;
                refundBinding.payer=target;
            }
        },clock(player),detached,standing);
        if (session!=null) {
            syncState(player);
            var stream=visuals(session);
            if (stream!=null) {
                stream.origin(ReworkCastFx.Phase.BEGIN,(short)0);
                if (plan.windupTicks()>0) stream.origin(ReworkCastFx.Phase.CHARGE,(short)0);
            }
        }
        return session;
    }

    private static ExactValue windupFactor(double baseSpeed, double armorSpeedPp) {
        double speed = Math.min(MagicAttributes.MAX_CAST_SPEED, baseSpeed + armorSpeedPp / 100);
        return gearFactor(1 / Math.max(.5, 1 + speed));
    }

    static ReworkCastFx.Stream visuals(ReworkCastSessions.Session session) {
        return session.host() instanceof TransferableHost host ? host.visuals() : null;
    }
    /** Invoke after copying persistent state, before invalidating the old capability. */
    public static void handoffCancelledClone(Player original,Player target,MagicState source,MagicState destination){
        if (!source.reworkSessions().busy()) return;
        if (!(original instanceof ServerPlayer old) || !(target instanceof ServerPlayer next)
                || !(source.reworkSessions().lifecycleHost() instanceof TransferableHost host))
            throw new IllegalStateException("Missing server settlement owner during clone");
        host.refundTo(old,next);
        source.transferCancelledReworkSessionsTo(destination);
    }
    public static ReworkCastSessions.Grant purchase(ServerPlayer player,ReworkCastSessions.Session session){
        requireThread(player);
        var sigil=AncientCastRuntime.activeSigil(player);
        var grant=Objects.requireNonNull(MagicStates.state(player)).reworkSessions().purchase(session,clock(player));
        if (grant!=null) {
            var stream=visuals(session);
            if (grant.packageIndex()==0) {
                InteractionHand hand=session.host() instanceof TransferableHost host ? host.hand() : InteractionHand.MAIN_HAND;
                if (session.host() instanceof TransferableHost host) host.commitArmorCast();
                AncientCastRuntime.consumeSigil(player,sigil,hand);
            }
            if (stream!=null) stream.origin(ReworkCastFx.Phase.COMMIT,(short)0);
        }
        return grant;
    }
    /** Detached carrier plans: buy package 0 and consume the sigil like {@link #purchase}, then own the paid budget. */
    public static ReworkCastSessions.Released launch(ServerPlayer player,ReworkCastSessions.Session session){
        requireThread(player);
        var sigil=AncientCastRuntime.activeSigil(player);
        InteractionHand hand=session.host() instanceof TransferableHost host ? host.hand() : InteractionHand.MAIN_HAND;
        var carrier=Objects.requireNonNull(MagicStates.state(player)).reworkSessions().launch(session,clock(player));
        if (carrier != null) {
            if (session.host() instanceof TransferableHost host) host.commitArmorCast();
            AncientCastRuntime.consumeSigil(player,sigil,hand);
        }
        return carrier;
    }
    public static void advance(ServerPlayer player){
        requireThread(player); var state=MagicStates.state(player);
        if (state==null) { ReworkWandCasting.cancelCharge(player); return; }
        long now=clock(player);
        ReworkWandCasting.step(player,now); // Wand direct casts execute exactly on their ready tick.
        ReworkProjectiles.step(player,now);
        ReworkPlacements.step(player,now); // 置+延/坠 anchor carriers (batch 2), 置旋/涛/雨 fields (batch 3).
        ReworkAttachedFields.step(player,now); // 附旋 following fields (batch 3).
        ReworkChannels.step(player,now);
        state.reworkSessions().expireReleased(now);
        if (state.reworkSessions().busy()) state.reworkSessions().advance(now);
        syncState(player);
    }
    public static void cancel(Player player,ReworkCastSessions.Stop reason){
        if (!(player instanceof ServerPlayer server) || server.getServer()==null || !server.getServer().isSameThread()) return;
        ReworkWandCasting.cancelCharge(server);
        var state=MagicStates.state(server);
        if (state!=null && (reason==ReworkCastSessions.Stop.BINDING_INVALID || reason==ReworkCastSessions.Stop.ERROR))
        { state.reworkSessions().clearReleased(clock(server)); ReworkProjectiles.forget(server); ReworkPlacements.forget(server); ReworkAttachedFields.forget(server); ReworkChannels.forget(server); ReworkWandCasting.forget(server); }
        if (state!=null && state.reworkSessions().busy()) state.reworkSessions().cancel(state.reworkSessions().current(),reason,clock(server));
        syncState(server);
    }
    public static long clock(Player player){
        if (player==null || player.getServer()==null) throw new IllegalArgumentException("Missing server clock");
        return player.getServer().overworld().getGameTime();
    }
    static void requireThread(ServerPlayer player){
        if (player==null || player.getServer()==null || !player.getServer().isSameThread())
            throw new IllegalStateException("Server session requires its authoritative server thread");
    }
    private static ExactValue manaCostFactor(ServerPlayer player, MagicState state, MagicSource source,
                                             ArmorTraitRuntime.Cast armor, boolean firstPackage) {
        ExactValue capacity = LegacyResourceProjection.importFiniteFloat(state.poolCapacity(source));
        boolean lowMana = state.poolExact(MagicStates.poolIndexOf(source)).multiply(4).compareTo(capacity) < 0;
        double discount = MagicAttributes.manaCostReduction(player) + armor.costPct(player, lowMana, firstPackage) / 100;
        return gearFactor(1 - Math.min(MagicAttributes.MAX_MANA_COST_REDUCTION, discount));
    }

    private static ExactValue gearFactor(double value) {
        return LegacyResourceProjection.importFiniteFloat((float) Math.max(.05, value));
    }
    private static boolean same(ItemStack left,ItemStack right){return left.getCount()==right.getCount()&&ItemStack.isSameItemSameTags(left,right);}
    static ItemStack stableContents(ItemStack wand){
        ItemStack copy=wand.copy(); copy.removeTagKey(WandItem.TAG_EXTRA_REGEN_AT);
        copy.removeTagKey(WandItem.TAG_COOLDOWN_SECONDS); copy.removeTagKey(WandItem.TAG_EXTRA_EXACT);
        for (MagicSource source:MagicSource.values()) copy.removeTagKey(WandItem.TAG_EXTRA_PREFIX+source.id());
        return copy;
    }
    private static ExactValue capacity(Player player,ItemStack wand,MagicSource source){
        var state=MagicStates.state(player);
        var mods=WandModifiers.resolve(wand,MagicSource.DEFAULT,List.of(),0,1);
        return LegacyResourceProjection.importFiniteFloat(WandModifiers.extraPoolCapacity(mods.parts(),
                state==null?MagicState.BASE_POOL_CAPACITY:state.poolCapacity(source),source));
    }
}
