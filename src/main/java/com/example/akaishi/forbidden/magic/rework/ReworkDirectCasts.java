package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.MainDelivery;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.magic.MagicState;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.exec.resolve.MagicResolvers;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;

/** Internal authoritative consumer for attached strike/heal, self heal and finite self ward.
 * No packet/command/legacy-core endpoint. Unlocks, ink/source learning and external claims must
 * still be supplied by the production authority; there is deliberately no permissive default.
 */
public final class ReworkDirectCasts {
    public interface Authority {
        boolean admitted(ServerPlayer caster,ReworkCompiledPlan plan);
        boolean target(ServerPlayer caster,String effectId,LivingEntity target);
    }
    public enum Status { WAITING, REPLAY, NOT_PUBLISHED, APPLIED, RESISTED, ERROR }
    public record Result(Status status,ExactValue spent,float observedHealthChange) {}
    public static final class Cast {
        private final ServerPlayer caster;
        private final LivingEntity target;
        private final MagicState state;
        private final ReworkCastSessions.Session session;
        private boolean attempted;
        private ReworkCastSessions.Grant grant;
        private Cast(ServerPlayer caster,LivingEntity target,MagicState state,ReworkCastSessions.Session session) {
            this.caster=caster;this.target=target;this.state=state;this.session=session;
        }
        public ReworkCastSessions.Session session(){return session;}
        public ReworkBudgetLedger.Snapshot budget(String effectId){return grant==null?null:grant.snapshot(effectId);}
    }
    private static final Set<String> WORDS=Set.of(WordKey.STRIKE.label(),
            // 汲 (2026-11-27, Q1=A): 附+汲 runs as a single attached hurt plus the capped self-restore.
            WordKey.SIPHON.label(),WordKey.HEAL.label(),WordKey.WARD.label(),WordKey.SUSTAIN.label(),WordKey.ATTACH.label(),WordKey.QUICK.label(),WordKey.REACH.label(),
            WordKey.BIND.label(),WordKey.PRESS.label(),WordKey.PULL.label(),WordKey.PUSH.label(),WordKey.WEAKEN.label(),
            WordKey.ERODE.label(),WordKey.EMPOWER.label(),WordKey.RECOIL.label(),WordKey.CLEANSE.label(),WordKey.SHIFT.label(),
            WordKey.GUARD_LINK.label(),WordKey.CONCEAL.label(),WordKey.SENSE.label(),WordKey.SCREEN.label(),
            // 绕 (2026-11-27, Q4=A): admitted here only for 绕+屏; supported() refuses every other 绕 effect.
            WordKey.ORBIT.label(),
            // 影 (2026-11-27, Q3=A): 附影 leaves one decoy at the caster's feet.
            WordKey.DECOY.label(),
            // 断 (2026-11-27, Q1=A/Q2=B): 附断 on another target, 我断 on the caster's own 屏/影.
            WordKey.SEVER.label());
    /** 自身四词 (2026-11-26): 强/反 self states, 净 vanilla negatives, 折 horizontal safe move. Self delivery only. */
    private static final Set<String> SELF_WORDS=Set.of(WordKey.EMPOWER.label(),WordKey.RECOIL.label(),WordKey.CLEANSE.label(),WordKey.SHIFT.label());
    private ReworkDirectCasts() {}

    public static Cast begin(ServerPlayer caster,InteractionHand hand,long intent,ReworkPlanCompiler.Request input,
                             LivingEntity target,Authority authority) {
        requireThread(caster);Objects.requireNonNull(target);Objects.requireNonNull(authority);
        MagicState state=MagicStates.state(caster);
        if (state==null) return null;
        var session=ReworkServerSessions.begin(caster,hand,intent,input,new ReworkServerSessions.Checks(){
            public boolean admitted(ServerPlayer player,ReworkCompiledPlan plan){
                return supported(plan) && authority.admitted(player,plan) && permitted(player,plan,target,authority)
                        && decoyAdmissible(player,plan) && severAdmissible(player,plan,target);
            }
            public boolean target(ServerPlayer player,String effectId,UUID id){
                // The frozen plan comes from the same real session's server-side compilation.
                ReworkCompiledPlan plan=acceptedPlan;
                return plan!=null && target.getUUID().equals(id) && plan.effects().get(0).word().id().equals(effectId)
                        && permitted(player,plan,target,authority);
            }
            private ReworkCompiledPlan acceptedPlan;
            private boolean supported(ReworkCompiledPlan plan){
                boolean accepted=ReworkDirectCasts.supported(plan);
                if (accepted) acceptedPlan=plan;
                return accepted;
            }
        });
        return session==null?null:new Cast(caster,target,state,session);
    }

    /** Call only at the original ready tick. Misses cannot become delayed free hits. */
    public static Result execute(Cast cast) {
        Objects.requireNonNull(cast);requireThread(cast.caster);
        long now=ReworkServerSessions.clock(cast.caster);
        if (cast.attempted) return result(Status.REPLAY);
        if (now<cast.session.readyTick()) return result(Status.WAITING);
        cast.attempted=true; // Before payment/permissions/native event callbacks can reenter.
        if (MagicStates.state(cast.caster)!=cast.state) return result(Status.NOT_PUBLISHED);
        var engine=cast.state.reworkSessions();
        try {
            cast.grant=ReworkServerSessions.purchase(cast.caster,cast.session);
            if (cast.grant==null) return result(Status.NOT_PUBLISHED);
            var due=engine.duePulses(cast.grant,now);
            if (due.size()!=1) throw new IllegalStateException("Direct consumer expected one frozen due pulse");
            var payload=due.get(0);var effect=payload.effect();
            // 附蚀: pulse 0 transfers the whole bought B to the attached four-pulse state.
            boolean erode=effect.word().label().equals(WordKey.ERODE.label());
            ExactValue amount=erode?cast.grant.snapshot(effect.word().id()).initial():payload.amount();
            float nativeAmount=ReworkWorldAmounts.hp(amount);
            if (nativeAmount<=0) {
                return result(Status.RESISTED);
            }
            String label=effect.word().label();
            boolean empower=label.equals(WordKey.EMPOWER.label()),recoil=label.equals(WordKey.RECOIL.label()),
                    cleanse=label.equals(WordKey.CLEANSE.label()),shift=label.equals(WordKey.SHIFT.label());
            boolean guard=label.equals(WordKey.GUARD_LINK.label()),conceal=label.equals(WordKey.CONCEAL.label()),
                    sense=label.equals(WordKey.SENSE.label()),screen=label.equals(WordKey.SCREEN.label());
            boolean siphon=label.equals(WordKey.SIPHON.label());
            boolean decoy=label.equals(WordKey.DECOY.label());
            // 断 (Q1=A/Q2=B): 附断 walks the priority table; 我断 ends only the caster's own 屏/影 and spends no point.
            boolean sever=label.equals(WordKey.SEVER.label());
            boolean selfSever=sever&&cast.session.plan().syntax().mainDelivery()==MainDelivery.SELF;
            ReworkSever.Plan severPlan=sever&&!selfSever?ReworkSever.plan(cast.target,amount):null;
            // 绕+屏: the compiled radius is the orbit radius (catalog 1.2), branches the carrier count (2, or 3 with 叉).
            boolean orbitScreen=screen&&cast.session.plan().syntax().mainDelivery()==MainDelivery.ORBIT;
            // No real() helper exists in this class; reuse the binary32 projection already used for 前方 range.
            double screenHalfWidth=screen?ReworkWorldAmounts.hp(effect.spatial().radius()):0,
                    screenHeight=screen?ReworkWorldAmounts.hp(effect.spatial().dimensions().get("height")):0;
            var screenState=cast.state.reworkScreen();
            var buffs=cast.state.reworkSelfBuffs();
            var stealth=cast.state.reworkStealth();var link=cast.state.reworkGuardLink();
            int stateTicks=effect.output().finalDurationTicks();
            ReworkCleanse.Plan cleansePlan=cleanse?ReworkCleanse.plan(cast.target,amount):null;
            ReworkShift.Destination shiftTo=shift?ReworkShift.plan(cast.caster,amount):null;
            java.util.List<LivingEntity> senseTargets=sense
                    ?ReworkStealth.senseCandidates(cast.caster,effect.spatial().targetCapacity(),stateTicks,now):java.util.List.of();
            // Nothing removable / no legal 1-block move / equal-or-weaker live state / caster at 2 HP for 佑 /
            // a 隐 that would not end later / nothing for 感 to reveal: resisted before reservation, nothing spent.
            if (cleanse&&cleansePlan==null || shift&&shiftTo==null || empower&&!buffs.canInstallEmpower(amount,now)
                    || recoil&&!buffs.canInstallRecoil(amount,now)
                    || guard&&!link.canInstall(cast.caster,cast.target,amount,stateTicks,now)
                    || conceal&&!stealth.canInstallConceal(stateTicks,now) || sense&&senseTargets.isEmpty()
                    // 断: what was removable at admission may have ended by the ready tick.
                    || sever&&!selfSever&&severPlan==null || selfSever&&ReworkSever.selfItems(cast.caster).isEmpty()
                    // 屏: an equal-or-weaker live screen (or a degenerate frozen size) is resisted before reservation.
                    || screen&&(!(screenHalfWidth>0) || !(screenHeight>0) || !screenState.canInstall(amount,stateTicks,now))) {
                var stream=ReworkServerSessions.visuals(cast.session);
                if (stream!=null) {
                    if (shift && shiftTo==null) stream.sound(ReworkCastFx.Sound.SHIFT_BLOCKED,cast.caster.getBoundingBox().getCenter());
                    else stream.emit(ReworkCastFx.Phase.RESISTED,cast.target.getBoundingBox().getCenter(),cast.target.getId(),0,(short)0);
                }
                return result(Status.RESISTED);
            }
            if (selfSever) {
                // 我断 (Q2=B): no removal point is spent, so no payload node is reserved (the ledger refuses a zero node).
                // The frozen self target is re-checked; the caster's own 屏/影 end with no detonation and no refund.
                if (!legalTarget(cast.caster,cast.session.plan(),cast.target)) return unpublished(cast);
                int ended=ReworkSever.selfApply(cast.caster);
                var stream=ReworkServerSessions.visuals(cast.session);
                if (stream!=null) {
                    var at=cast.caster.getBoundingBox().getCenter();
                    stream.emit(ReworkCastFx.Phase.PULSE,at,cast.caster.getId(),0,(short)0);
                    stream.emit(ended>0?ReworkCastFx.Phase.APPLIED:ReworkCastFx.Phase.RESISTED,at,cast.caster.getId(),ended>0?1:0,(short)0);
                }
                return result(ended>0?Status.APPLIED:Status.RESISTED);
            }
            // 净/折 reserve only the points/distance actually used; the remainder returns with the ledger.
            // 感 reserves only the revealed targets' share of the target*tick budget.
            ExactValue reserved=cleanse?cleansePlan.cost():sever?severPlan.cost():shift?shiftTo.blocks()
                    :sense?amount.multiply(ExactValue.of(senseTargets.size())).divide(effect.spatial().targetCapacity()):amount;
            ReworkErode.Origin origin=erode?new ReworkErode.Origin(cast.session.intent(),cast.session.readyTick()):null;
            if (erode && ReworkErode.preview(cast.caster.getUUID(),origin,cast.target,nativeAmount,now)!=ReworkErode.Outcome.APPLIED) {
                // Instance limit / weaker same-caster state: resisted before the node is reserved, so B is never committed.
                var stream=ReworkServerSessions.visuals(cast.session);
                if (stream!=null) stream.emit(ReworkCastFx.Phase.RESISTED,cast.target.getBoundingBox().getCenter(),cast.target.getId(),0,(short)0);
                return result(Status.RESISTED);
            }
            var ticket=engine.reserve(cast.grant,effect.word().id(),payload.pulse().index(),0,cast.target.getUUID(),reserved,now);
            if (ticket==null) return unpublished(cast);
            boolean[] applied={false};float[] observed={0};
            boolean control=ReworkControl.supported(effect.word().label());
            boolean committed=engine.deliver(ticket,now,()->{
                var contact=cast.target.getBoundingBox().getCenter();
                boolean restored=false;
                float before=cast.target.getHealth();
                if (erode) {
                    applied[0]=ReworkErode.apply(cast.caster,origin,cast.target,amount,effect,now,ExactValue.ZERO)
                            ==ReworkErode.Outcome.APPLIED;
                    observed[0]=Math.max(0,before-cast.target.getHealth());
                } else if (control) {
                    // 附: no carrier flight, so 斥 pushes away from the caster. A fresh permit set per cast.
                    applied[0]=ReworkControl.apply(cast.caster,effect,cast.target,amount,null,new ReworkControl.Permits(),now)
                            ==ReworkControl.Outcome.APPLIED;
                } else if (empower) {
                    applied[0]=buffs.installEmpower(cast.session.intent(),amount,effect.output().finalDurationTicks(),now);
                } else if (recoil) {
                    applied[0]=buffs.installRecoil(cast.session.intent(),amount,effect.output().components().get(1).usable(),
                            effect.output().finalDurationTicks(),now);
                } else if (cleanse) {
                    applied[0]=ReworkCleanse.apply(cast.target,cleansePlan)>0;
                } else if (shift) {
                    cast.caster.teleportTo(shiftTo.to().x,shiftTo.to().y,shiftTo.to().z);
                    applied[0]=cast.caster.position().distanceToSqr(shiftTo.to())<1e-6;
                } else if (guard) {
                    applied[0]=link.install(cast.caster,cast.target,cast.session.intent(),amount,stateTicks,now);
                } else if (conceal) {
                    applied[0]=stealth.installConceal(cast.session.intent(),stateTicks,now);
                } else if (sense) {
                    applied[0]=stealth.installReveal(senseTargets,stateTicks,now)>0;
                } else if (screen && orbitScreen) {
                    // 绕+屏 (Q4=A): branches small outward screens circling the feet at the compiled radius, one IP pool.
                    // Orbit radius is the compiled delivery range (ORBIT base 1.2), not the SCREEN footprint radius.
                    applied[0]=screenState.installOrbit(cast.caster,cast.session.intent(),amount,effect.spatial().branches(),
                            ReworkWorldAmounts.hp(effect.spatial().range()),screenHeight,stateTicks,now);
                } else if (screen) {
                    // 屏: world-fixed plane OFFSET in front of the caster's feet, frozen size, IP = the bought amount.
                    applied[0]=screenState.install(cast.caster,cast.session.intent(),amount,screenHalfWidth,screenHeight,stateTicks,now);
                } else if (decoy) {
                    // 影 (Q3=A): 附影 leaves the decoy at the caster's feet; lifetime is the only growth.
                    applied[0]=cast.state.reworkDecoys().install(cast.caster,cast.caster.position(),stateTicks,now);
                } else if (sever) {
                    // 断 (Q1=A): only the planned items; one that ended meanwhile is simply not counted.
                    applied[0]=ReworkSever.apply(cast.target,severPlan)>0;
                } else if (effect.word().label().equals(WordKey.STRIKE.label()) || siphon) {
                    var hit = com.example.akaishi.forbidden.armor.ArmorTraitCombat.directSpell(cast.target,
                            ReworkDamageTypes.source(cast.caster.serverLevel(),cast.caster,effect.context().wordInk().id()),nativeAmount);
                    applied[0] = hit.accepted();
                    observed[0]=Math.max(0,before-cast.target.getHealth());
                    // 汲 (Q2=A): one direct pulse per session, so the whole 2HP cap is still free here.
                    if (siphon && applied[0]) restored=ReworkSiphon.restore(cast.caster,effect,cast.target,hit.primaryLoss(),0)>0;
                } else if (effect.word().label().equals(WordKey.WARD.label())) {
                    applied[0]=cast.state.reworkWard().install(cast.session.intent(),payload.amount(),effect.output().finalDurationTicks(),now);
                    com.example.akaishi.forbidden.magic.visual.WardVisualEvents.flush(cast.caster,cast.state.reworkWard(),net.minecraft.world.phys.Vec3.ZERO);
                } else {
                    cast.target.heal(nativeAmount);
                    observed[0]=Math.max(0,cast.target.getHealth()-before);applied[0]=observed[0]>0;
                }
                var stream=ReworkServerSessions.visuals(cast.session);
                if (stream!=null) {
                    if (screen && applied[0]) screenState.show(stream, now);
                    stream.emit(ReworkCastFx.Phase.PULSE,contact,cast.target.getId(),0,(short)0);
                    if (observed[0]<=0 && (effect.word().label().equals(WordKey.HEAL.label()) || applied[0] && (effect.word().label().equals(WordKey.STRIKE.label()) || siphon))) return;
                    var phase=!applied[0]?ReworkCastFx.Phase.RESISTED:effect.word().label().equals(WordKey.STRIKE.label()) || siphon
                            ?ReworkCastFx.Phase.HIT:ReworkCastFx.Phase.APPLIED;
                    if (shift && applied[0]) {
                        stream.emitFrom(contact,phase,cast.caster.getBoundingBox().getCenter(),cast.target.getId(),1,(short)0);
                    } else {
                        // A successful state installation (including 影) need not change any HP.
                        boolean measured = label.equals(WordKey.HEAL.label()) || label.equals(WordKey.STRIKE.label()) || siphon;
                        float ratio = !applied[0] ? 0 : measured ? Math.min(1,observed[0]/nativeAmount) : 1;
                        stream.emit(phase,contact,cast.target.getId(),ratio,restored ? ReworkCastFx.SIPHON_RESTORED : (short)0);
                    }
                    if (applied[0] && shift) stream.sound(ReworkCastFx.Sound.SHIFT_DEPART,contact);
                    if (applied[0] && sense) stream.sound(ReworkCastFx.Sound.SENSE_FOUND,senseTargets.get(0).getBoundingBox().getCenter());
                }
            });
            if (!committed) return unpublished(cast);
            return new Result(applied[0]?Status.APPLIED:Status.RESISTED,reserved,observed[0]);
        } catch (RuntimeException error) {
            engine.cancel(cast.session,ReworkCastSessions.Stop.ERROR,now);
            throw error; // A spent native event is never retried/refunded or silently labelled success.
        }
    }
    static boolean supported(ReworkCompiledPlan plan) {
        if (plan.effects().size()!=1) return false;
        var effect=plan.effects().get(0);MainDelivery delivery=plan.syntax().mainDelivery();
        boolean orbitScreen = delivery == MainDelivery.ORBIT && effect.word().key() == WordKey.SCREEN;
        if (!plan.syntax().normalizedWords().stream().allMatch(w -> WORDS.contains(w.label())
                || orbitScreen && w.key() == WordKey.FORK
                || w.key() == WordKey.RAMP && ReworkErode.ramped(effect))) return false;
        // 绕 (2026-11-27, Q4=A): only 绕+屏 runs here (绕+击/叉 are carriers); any other 绕 effect is refused before payment.
        if (delivery == MainDelivery.ORBIT && !effect.word().label().equals(WordKey.SCREEN.label())) return false;
        boolean ward=effect.word().label().equals(WordKey.WARD.label());
        if (effect.word().label().equals(WordKey.ERODE.label()))
            // 附 single target; the attached state owns all four pulses after pulse 0 commits B once.
            return delivery == MainDelivery.ATTACH && effect.stage()==0
                    && effect.spatial().footprint()==ReworkSpatialPlan.Footprint.POINT
                    && effect.spatial().branches()==1 && effect.spatial().targetCapacity()==1
                    && effect.schedule().topology()==ReworkSchedule.Topology.ERODE
                    && effect.schedule().pulses().size()==ReworkErode.PULSES
                    && effect.schedule().anchor()==ReworkSchedule.Anchor.CAST_COMMIT && effect.schedule().startOffsetTicks()==0
                    && effect.impactBudgetShare().equals(ExactValue.ZERO) && effect.output().components().size()==1;
        // 佑隐感标 (2026-11-26, all A): 附佑 one ally; 自身隐 one state; 自身感 one pulse over up to the bought C (1..8).
        if (effect.word().label().equals(WordKey.GUARD_LINK.label()))
            return delivery == MainDelivery.ATTACH && effect.stage()==0
                    && effect.spatial().footprint()==ReworkSpatialPlan.Footprint.POINT
                    && effect.spatial().branches()==1 && effect.spatial().targetCapacity()==1
                    && effect.schedule().topology()==ReworkSchedule.Topology.STATE_ONCE
                    && effect.schedule().anchor()==ReworkSchedule.Anchor.CAST_COMMIT && effect.schedule().startOffsetTicks()==0
                    && effect.impactBudgetShare().equals(ExactValue.ZERO) && effect.output().components().size()==1;
        // 屏 (2026-11-27, Q1=A/Q2=A): 前方定向 one world-fixed screen; one IP component, frozen half-width/height.
        // 绕+屏 (Q4=A): 2 carriers (3 with 叉) circling at the compiled radius, all on one IP component.
        if (effect.word().label().equals(WordKey.SCREEN.label()))
            return (delivery == MainDelivery.FRONT && effect.spatial().branches()==1
                        || delivery == MainDelivery.ORBIT && effect.spatial().branches()>=2 && effect.spatial().branches()<=3)
                    && effect.stage()==0
                    && effect.spatial().footprint()==ReworkSpatialPlan.Footprint.SCREEN
                    && effect.spatial().radius().signum()>0 && effect.spatial().dimensions().containsKey("height")
                    && effect.schedule().topology()==ReworkSchedule.Topology.STATE_ONCE
                    && effect.schedule().anchor()==ReworkSchedule.Anchor.CAST_COMMIT && effect.schedule().startOffsetTicks()==0
                    && effect.impactBudgetShare().equals(ExactValue.ZERO) && effect.output().components().size()==1;
        // 影 (2026-11-27, Q3=A): 附影 one decoy at the caster's feet; lifetime is its only component.
        if (effect.word().label().equals(WordKey.DECOY.label()))
            return delivery == MainDelivery.ATTACH && effect.stage()==0
                    && effect.spatial().footprint()==ReworkSpatialPlan.Footprint.POINT
                    && effect.spatial().branches()==1 && effect.spatial().targetCapacity()==1
                    && effect.schedule().topology()==ReworkSchedule.Topology.STATE_ONCE
                    && effect.schedule().pulses().size()==1
                    && effect.schedule().anchor()==ReworkSchedule.Anchor.CAST_COMMIT && effect.schedule().startOffsetTicks()==0
                    && effect.impactBudgetShare().equals(ExactValue.ZERO) && effect.output().components().size()==1;
        if (effect.word().label().equals(WordKey.CONCEAL.label()) || effect.word().label().equals(WordKey.SENSE.label())) {
            boolean sense=effect.word().label().equals(WordKey.SENSE.label());
            int c=effect.spatial().targetCapacity();
            // 感 runs on its default 自身脉冲 (SELF_PULSE); 隐 on 自身 (SELF).
            return delivery == (sense?MainDelivery.SELF_PULSE:MainDelivery.SELF) && effect.stage()==0 && effect.spatial().branches()==1
                    && (sense?c>=1 && c<=8:c==1)
                    && effect.schedule().topology()==ReworkSchedule.Topology.STATE_ONCE
                    && effect.schedule().anchor()==ReworkSchedule.Anchor.CAST_COMMIT && effect.schedule().startOffsetTicks()==0
                    && effect.impactBudgetShare().equals(ExactValue.ZERO) && effect.output().components().size()==1;
        }
        if (SELF_WORDS.contains(effect.word().label())) {
            boolean state=effect.word().label().equals(WordKey.EMPOWER.label()) || effect.word().label().equals(WordKey.RECOIL.label());
            return delivery == MainDelivery.SELF && effect.stage()==0
                    && effect.spatial().footprint()==ReworkSpatialPlan.Footprint.POINT
                    && effect.spatial().branches()==1 && effect.spatial().targetCapacity()==1
                    && effect.schedule().topology()==(state?ReworkSchedule.Topology.STATE_ONCE:ReworkSchedule.Topology.ONCE)
                    && effect.schedule().pulses().size()==1
                    && effect.schedule().anchor()==ReworkSchedule.Anchor.CAST_COMMIT && effect.schedule().startOffsetTicks()==0
                    && effect.impactBudgetShare().equals(ExactValue.ZERO)
                    && effect.output().components().size()==(effect.word().label().equals(WordKey.RECOIL.label())?2:1);
        }
        // 断 (2026-11-27, Q1=A/Q2=B): 附断 one other target, 我断 the caster; one instant node, no impact share.
        if (effect.word().label().equals(WordKey.SEVER.label()))
            return (delivery == MainDelivery.ATTACH || delivery == MainDelivery.SELF) && effect.stage()==0
                    && effect.spatial().footprint()==ReworkSpatialPlan.Footprint.POINT
                    && effect.spatial().branches()==1 && effect.spatial().targetCapacity()==1
                    && effect.schedule().topology()==ReworkSchedule.Topology.ONCE
                    && effect.schedule().pulses().size()==1
                    && effect.schedule().anchor()==ReworkSchedule.Anchor.CAST_COMMIT && effect.schedule().startOffsetTicks()==0
                    && effect.impactBudgetShare().equals(ExactValue.ZERO) && effect.output().components().size()==1;
        if (ReworkControl.supported(effect.word().label()))
            // Control batch: 附 single target only; 置/流/旋 control and 附封 stay refused before payment.
            return delivery == MainDelivery.ATTACH && effect.stage()==0
                    && effect.spatial().footprint()==ReworkSpatialPlan.Footprint.POINT
                    && effect.spatial().branches()==1 && effect.spatial().targetCapacity()==1
                    && (effect.schedule().topology()==ReworkSchedule.Topology.ONCE || effect.schedule().topology()==ReworkSchedule.Topology.STATE_ONCE)
                    && effect.schedule().pulses().size()==1
                    && effect.schedule().anchor()==ReworkSchedule.Anchor.CAST_COMMIT && effect.schedule().startOffsetTicks()==0
                    && effect.impactBudgetShare().equals(ExactValue.ZERO) && ReworkControl.components(effect);
        return (delivery == MainDelivery.ATTACH && !ward || delivery == MainDelivery.SELF && (effect.word().label().equals(WordKey.HEAL.label()) || ward))
                && effect.stage()==0 && effect.spatial().footprint()==ReworkSpatialPlan.Footprint.POINT
                && effect.spatial().branches()==1 && effect.spatial().targetCapacity()==1
                && effect.schedule().topology()==(ward?ReworkSchedule.Topology.STATE_ONCE:ReworkSchedule.Topology.ONCE)
                && effect.schedule().anchor()==ReworkSchedule.Anchor.CAST_COMMIT && effect.schedule().startOffsetTicks()==0
                && effect.impactBudgetShare().equals(ExactValue.ZERO) && effect.output().components().size()==1;
    }
    /** 影 (Q3=A): one decoy per owner across every cast and standing room at the caster's feet; before payment. */
    private static boolean decoyAdmissible(ServerPlayer caster,ReworkCompiledPlan plan){
        if (!plan.effects().get(0).word().label().equals(WordKey.DECOY.label())) return true;
        var state=MagicStates.state(caster);
        return state!=null && state.reworkDecoys().canInstall(caster,ReworkServerSessions.clock(caster))
                && ReworkDecoys.space(caster.serverLevel(),caster.position());
    }
    /** 断 (Q1=A/Q2=B): nothing removable resists before payment; execute re-checks at the ready tick. */
    private static boolean severAdmissible(ServerPlayer caster,ReworkCompiledPlan plan,LivingEntity target){
        var effect=plan.effects().get(0);
        if (!effect.word().label().equals(WordKey.SEVER.label())) return true;
        if (plan.syntax().mainDelivery()==MainDelivery.SELF) return !ReworkSever.selfItems(caster).isEmpty();
        return ReworkSever.plan(target,effect.output().ledgerBudget())!=null;
    }
    private static boolean permitted(ServerPlayer caster,ReworkCompiledPlan plan,LivingEntity target,Authority authority) {
        String effect=plan.effects().get(0).word().id();
        return legalTarget(caster,plan,target) && authority.target(caster,effect,target) && legalTarget(caster,plan,target);
    }
    private static boolean legalTarget(ServerPlayer caster,ReworkCompiledPlan plan,LivingEntity target) {
        if (!caster.isAlive() || caster.isSpectator() || target.isRemoved() || !target.isAlive() || target.isSpectator()
                || target.level()!=caster.level() || target!=caster && caster.serverLevel().getEntity(target.getUUID())!=target) return false;
        var effect=plan.effects().get(0);boolean heal=effect.word().label().equals(WordKey.HEAL.label()) || effect.word().label().equals(WordKey.WARD.label())
                || SELF_WORDS.contains(effect.word().label()) || effect.word().label().equals(WordKey.GUARD_LINK.label())
                || effect.word().label().equals(WordKey.CONCEAL.label()) || effect.word().label().equals(WordKey.SENSE.label())
                || effect.word().label().equals(WordKey.SCREEN.label())
                || effect.word().label().equals(WordKey.DECOY.label())
                // 我断 ends only the caster's own states, so it is caster-anchored like the other self words.
                || effect.word().label().equals(WordKey.SEVER.label()) && plan.syntax().mainDelivery() == MainDelivery.SELF;
        // 自身 and 自身脉冲 (感) both anchor on the caster; the cast's direct target must be the caster itself.
        // 屏 on 前方定向 is also caster-anchored: the screen is placed in front of the caster, not on another entity.
        if ((plan.syntax().mainDelivery() == MainDelivery.SELF || plan.syntax().mainDelivery() == MainDelivery.SELF_PULSE
                || effect.word().label().equals(WordKey.SCREEN.label())
                || effect.word().label().equals(WordKey.DECOY.label()))
                && target!=caster) return false;
        // 佑 (Q1=A): one other allied target; never the caster itself.
        if (effect.word().label().equals(WordKey.GUARD_LINK.label()) && target==caster) return false;
        boolean allied=allied(caster,target);
        // 感 (Q3=A): a concealment this caster's live 感 sees through does not hide the target from its new spells.
        if (heal?!allied:allied || MagicResolvers.hidden(target) && !ReworkStealth.revealedTo(caster,target)) return false;
        if (!heal) {
            Entity owner=owner(caster,target);
            if (owned(target) && !(owner instanceof Player)) return false; // Missing owner/relationship evidence.
            if (owner instanceof Player player && (!caster.getServer().isPvpAllowed() || !caster.canHarmPlayer(player))) return false;
            // 断 carries no damage, so damage invulnerability does not refuse it (same as 标).
            if (!effect.word().label().equals(WordKey.SEVER.label())
                    && target.isInvulnerableTo(ReworkDamageTypes.source(caster.serverLevel(),caster,effect.context().wordInk().id()))) return false;
        }
        // 他 (v3_3, 2026-11-27): never the caster, even for effects that may land on the caster by default.
        if (target==caster && plan.syntax().target()==ReworkSpellNormalizer.TargetMode.OTHER) return false;
        if (target==caster) return heal;
        double range=ReworkWorldAmounts.hp(effect.spatial().range());
        return caster.getEyePosition().distanceToSqr(target.getEyePosition())<=range*range && caster.hasLineOfSight(target);
    }
    static Entity owner(ServerPlayer caster,Entity entity) {
        if (entity instanceof FamiliarEntity familiar && familiar.ownerId()!=null)
            return familiar.ownerId().equals(caster.getUUID())?caster:caster.serverLevel().getPlayerByUUID(familiar.ownerId());
        if (entity instanceof TamableAnimal pet && pet.getOwnerUUID()!=null)
            return pet.getOwnerUUID().equals(caster.getUUID())?caster:pet.getOwner();
        return entity;
    }
    static boolean owned(Entity entity){
        return entity instanceof FamiliarEntity familiar && familiar.ownerId()!=null
                || entity instanceof TamableAnimal pet && pet.getOwnerUUID()!=null;
    }
    static boolean allied(ServerPlayer caster,LivingEntity target) {
        if (MagicResolvers.allied(caster,target)) return true;
        Entity owner=owner(caster,target);
        return owner!=null && MagicResolvers.allied(caster,owner);
    }
    private static Result result(Status status){return new Result(status,ExactValue.ZERO,0);}
    private static Result unpublished(Cast cast) {
        var stream=ReworkServerSessions.visuals(cast.session);
        if (stream!=null) stream.origin(ReworkCastFx.Phase.FAIL,(short)ReworkCastSessions.Stop.BINDING_INVALID.ordinal());
        return result(Status.NOT_PUBLISHED);
    }
    private static void requireThread(ServerPlayer caster){
        if (caster==null || caster.getServer()==null || !caster.getServer().isSameThread())
            throw new IllegalStateException("Direct effects require the authoritative server thread");
    }
}
