package com.example.akaishi.forbidden.magic.rework;

import java.math.BigInteger;
import java.util.*;
import static com.example.akaishi.forbidden.magic.rework.ReworkCastSessions.*;

/** Callback/replay/payment/CD invariants, with no Minecraft classes or world execution. */
public final class ReworkCastSessionsSelfCheck {
    private ReworkCastSessionsSelfCheck() {}
    private static final UUID TARGET=new UUID(1,1);
    private static final class HostImpl implements Host {
        BigInteger balance=BigInteger.valueOf(1000000);
        int payments, refunds;
        boolean valid=true, permit=true, insufficient, throwPay;
        Refund refundResult=Refund.DONE;
        Runnable duringPay=()->{}, duringRefund=()->{};
        public boolean valid(){return valid;}
        public boolean permitsTarget(String effect,UUID target){return permit;}
        public Payment pay(int index,BigInteger price){
            payments++;
            if (throwPay) throw new IllegalStateException("Unknown account result");
            if (insufficient) return null;
            balance=balance.subtract(price); duringPay.run();
            return new Payment(){boolean refunded;
                public Refund refundUnsubmitted(){
                    refunds++; duringRefund.run();
                    if (refundResult==Refund.DONE && !refunded) {balance=balance.add(price);refunded=true;}
                    return refundResult;
                }
            };
        }
    }
    public static void run() {
        var instant=plan("愈"); var flow=plan("流击线");
        var cd=new ReworkCooldownLedger(); var engine=new ReworkCastSessions(cd); var host=new HostImpl();
        var session=engine.begin(0,instant,host,0); long ready=session.readyTick();
        check(engine.purchase(session,0)==null && host.payments==0,"Windup paid early");
        var grant=engine.purchase(session,ready);
        check(grant!=null && host.payments==1 && engine.purchase(session,ready)==null,"Duplicate package paid twice");
        String heal=id("愈"); ExactValue amount=grant.snapshot(heal).initial();
        var ticket=engine.reserve(grant,heal,0,0,TARGET,amount,ready);
        check(ticket!=null && engine.reserve(grant,heal,0,0,TARGET,amount,ready)==ticket,"Duplicate node changed ticket");
        check(engine.commit(ticket,ready) && !engine.commit(ticket,ready),"Duplicate node executed twice");
        check(grant.snapshot(heal).conserved()&&grant.snapshot(heal).committed().equals(amount),"Budget not conserved");
        engine.advance(ready+1);
        check(!engine.busy()&&grant.closed()&&session.stopReason()==Stop.COMPLETE,"Instant did not finish");
        check(engine.begin(0,instant,host,ready+1000)==null,"Repeated input got new session");
        var next=engine.begin(1,instant,host,ready+1000);
        check(next!=null && !engine.cancel(session,Stop.RELEASED,ready+1000),"Old cancel claimed new session");
        engine.cancel(next,Stop.RELEASED,ready+1000);

        // Every package is independent and its second pulse cannot borrow the next package.
        cd=new ReworkCooldownLedger(); engine=new ReworkCastSessions(cd); host=new HostImpl();
        session=engine.begin(1,flow,host,100); ready=session.readyTick();
        String strike=id("击");
        var first=engine.purchase(session,ready);
        var pulse=flow.effects().get(0).schedule().pulses().get(0);
        ExactValue half=first.snapshot(strike).initial().multiply(pulse.withinPackageFactor());
        var t=engine.reserve(first,strike,0,0,TARGET,half,ready);
        check(t!=null&&engine.commit(t,ready),"Flow first pulse failed");
        check(engine.reserve(first,strike,0,0,new UUID(2,2),half,ready)==null,"Pulse capacity cloned payload");
        check(engine.reserve(first,strike,1,0,TARGET,half,ready)==null,"Second pulse ran early");
        check(engine.reserve(first,strike,1,0,TARGET,half,ready+10)!=null,"Original second pulse missing");
        check(engine.purchase(session,ready+19)==null&&host.payments==1,"Future package prepaid");
        var second=engine.purchase(session,ready+20);
        check(second!=null&&host.payments==2,"Second package not purchased");
        engine.advance(ready+20); check(first.closed(),"Expired previous package left open");
        host.insufficient=true;
        check(engine.purchase(session,ready+40)==null&&session.stopReason()==Stop.NO_RESOURCES,"Insufficient late package did not stop");
        check(host.refunds==0&&second.closed(),"Committed packages refunded on interruption");
        long endDeadline=cd.snapshot().entries().get(0).deadlineTick();
        engine.cancel(session,Stop.RELEASED,ready+50); engine.advance(ready+100);
        check(cd.snapshot().entries().get(0).deadlineTick()==endDeadline,"Duplicate end extended cooldown");

        // Cancellation during payment must wait for the receipt and refund only that package.
        var e1=new ReworkCastSessions(new ReworkCooldownLedger()); var h1=new HostImpl();
        var s1=e1.begin(1,flow,h1,0); BigInteger original=h1.balance;
        h1.duringPay=()->{
            check(e1.begin(2,flow,h1,s1.readyTick())==null,"Payment callback reentered start");
            check(e1.purchase(s1,s1.readyTick())==null,"Payment callback reentered package");
            e1.cancel(s1,Stop.RELEASED,s1.readyTick());
        };
        check(e1.purchase(s1,s1.readyTick())==null&&h1.balance.equals(original)&&h1.refunds==1,"Callback cancel lost/doubled refund");
        check(!e1.busy(),"Settled cancelled payment retained foreground");

        // Independent cooldown mutation survives stale reservation rollback.
        var c2=new ReworkCooldownLedger(); var e2=new ReworkCastSessions(c2); var h2=new HostImpl();
        var s2=e2.begin(1,instant,h2,0);
        h2.duringPay=()->c2.extendRecoveryLock(s2.readyTick(),100);
        check(e2.purchase(s2,s2.readyTick())==null&&h2.refunds==1,"Changed cooldown authorized grant");
        check(c2.snapshot().sharedLockDeadlineTick()==s2.readyTick()+100&&c2.snapshot().entries().isEmpty(),"Rollback erased independent CD");

        // Retry retains one occupied session and never re-prices/re-pays.
        var e3=new ReworkCastSessions(new ReworkCooldownLedger()); var h3=new HostImpl();
        var s3=e3.begin(1,instant,h3,0);
        h3.duringPay=()->h3.valid=false; h3.refundResult=Refund.PENDING;
        check(e3.purchase(s3,s3.readyTick())==null&&e3.busy()&&s3.state()==State.ROLLBACK_PENDING,"Pending refund lost its owner");
        h3.duringRefund=()->check(e3.begin(2,instant,h3,s3.readyTick()+1)==null,"Refund callback reentered start");
        h3.refundResult=Refund.DONE; e3.advance(s3.readyTick()+1); e3.advance(s3.readyTick()+1);
        check(!e3.busy()&&h3.payments==1&&h3.refunds==2&&h3.balance.equals(BigInteger.valueOf(1000000)),"Retry paid/refunded twice");

        var e4=new ReworkCastSessions(new ReworkCooldownLedger()); var h4=new HostImpl();
        var s4=e4.begin(1,flow,h4,0); e4.purchase(s4,s4.readyTick());
        e4.advance(s4.readyTick()+21);
        check(s4.stopReason()==Stop.MISSED_TICK&&h4.payments==1,"Skipped package caught up");
        var e6=new ReworkCastSessions(new ReworkCooldownLedger()); var h6=new HostImpl();
        var s6=e6.begin(1,flow,h6,0); e6.purchase(s6,s6.readyTick());
        e6.advance(s6.readyTick()+600);
        check(s6.stopReason()==Stop.MISSED_TICK&&h6.payments==1,"Clock jump turned missing packages into natural completion");
        rejects(()->e6.purchase(s6,s6.readyTick()),"Old timestamp re-opened a missed session");
        var e5=new ReworkCastSessions(new ReworkCooldownLedger()); var h5=new HostImpl();
        var s5=e5.begin(1,instant,h5,0); h5.throwPay=true; e5.purchase(s5,s5.readyTick());
        check(s5.state()==State.QUARANTINED&&e5.busy()&&h5.refunds==0,"Unknown payment result blindly refunded/retried");
        e5.rebindForCancelledClone(new ReworkCooldownLedger());
        check(s5.state()==State.QUARANTINED&&e5.busy()&&h5.refunds==0,"Clone cleared uncertain payment quarantine");
        rejects(()->new ReworkCastSessions(new ReworkCooldownLedger()).begin(1,flow,new HostImpl(),Long.MAX_VALUE-1),"Deadline overflow accepted");
        rejects(()->new ReworkCastSessions(new ReworkCooldownLedger()).begin(1,plan("击"),new HostImpl(),0),"Missing contact consumer silently admitted");
        rejects(()->new ReworkCastSessions(new ReworkCooldownLedger()).begin(1,plan("击蓄"),new HostImpl(),0),"Charged projectile admitted through attached session entry");
        wardCreationChecks();
        deliveryChecks();
    }
    private static void wardCreationChecks(){
        var engine=new ReworkCastSessions(new ReworkCooldownLedger());var host=new HostImpl();
        var session=engine.begin(1,plan("护续"),host,0);long now=session.readyTick();
        var grant=engine.purchase(session,now);var due=engine.duePulses(grant,now);
        check(due.size()==1 && due.get(0).pulse().kind()==ReworkSchedule.NodeKind.CREATE_STATE
                && due.get(0).effect().output().finalDurationTicks()==160,"Ward creation/lifetime confused");
        var ticket=engine.reserve(grant,id("护"),0,0,TARGET,due.get(0).amount(),now);
        check(engine.commit(ticket,now),"Paid ward node not retired");
        engine.advance(now+1);
        check(!engine.busy() && grant.closed() && host.payments==1 && host.refunds==0,"State lifetime kept cast busy/refilled");
        rejects(()->new ReworkCastSessions(new ReworkCooldownLedger()).begin(1,plan("附护"),new HostImpl(),0),"Unimplemented attached state admitted");
    }
    private static void deliveryChecks(){
        var engine=new ReworkCastSessions(new ReworkCooldownLedger());var host=new HostImpl();
        var session=engine.begin(1,plan("愈"),host,0);long now=session.readyTick();
        var grant=engine.purchase(session,now);var due=engine.duePulses(grant,now);
        check(due.size()==1&&due.get(0).effect().word().id().equals(id("愈"))
                &&due.get(0).amount().equals(grant.snapshot(id("愈")).initial()),"Grant did not own frozen due amount");
        var ticket=engine.reserve(grant,id("愈"),0,0,TARGET,due.get(0).amount(),now);int[] calls={0};
        check(engine.deliver(ticket,now,()->{
            calls[0]++;
            check(!engine.commit(ticket,now)&&engine.duePulses(grant,now).isEmpty(),"Native effect callback reentered dispatch");
            check(engine.purchase(session,now)==null&&engine.begin(2,plan("愈"),host,now)==null,"Native callback reentered purchase/start");
            engine.cancel(session,Stop.RELEASED,now);
            check(session.state()==State.ACTIVE,"Callback cancellation ended inside native operation");
        }),"Native delivery not committed");
        check(calls[0]==1&&!engine.busy()&&session.stopReason()==Stop.RELEASED,"Callback cancel was not drained");
        check(!engine.deliver(ticket,now,()->calls[0]++)&&calls[0]==1,"Native effect replayed");
        check(grant.snapshot(id("愈")).committed().equals(due.get(0).amount())&&host.refunds==0,"Consumed native effect refunded");
        var other=new ReworkCastSessions(new ReworkCooldownLedger());
        rejects(()->other.duePulses(grant,now),"Foreign grant supplied a plan");

        var e2=new ReworkCastSessions(new ReworkCooldownLedger());var h2=new HostImpl();var s2=e2.begin(1,plan("愈"),h2,0);
        var g2=e2.purchase(s2,s2.readyTick());var amount=g2.snapshot(id("愈")).initial();
        var t2=e2.reserve(g2,id("愈"),0,0,TARGET,amount,s2.readyTick());boolean threw=false;
        try{e2.deliver(t2,s2.readyTick(),()->{throw new IllegalStateException("after native mutation");});}catch(IllegalStateException expected){threw=true;}
        check(threw&&!e2.deliver(t2,s2.readyTick(),()->{}),"Native exception restored a spent node");
        check(g2.snapshot(id("愈")).committed().equals(amount)&&h2.refunds==0,"Native exception changed committed ledger");
        e2.advance(s2.readyTick()+1);check(e2.duePulses(g2,s2.readyTick()+1).isEmpty(),"Expired grant retained due payload");

        var e3=new ReworkCastSessions(new ReworkCooldownLedger());var h3=new HostImpl();var s3=e3.begin(1,plan("流击线渐"),h3,0);
        var g3=e3.purchase(s3,s3.readyTick());ExactValue sum=ExactValue.ZERO;
        for(int offset:new int[]{0,10}){
            var pulses=e3.duePulses(g3,s3.readyTick()+offset);check(pulses.size()==1,"Channel due clock wrong");sum=sum.add(pulses.get(0).amount());
        }
        check(sum.equals(g3.snapshot(id("击")).initial()),"Due pulses doubled/missed ramp package weight");
    }
    private static ReworkCompiledPlan plan(String text){return ReworkPlanCompiler.compile(ReworkPlanCompilerSelfCheck.request(text,
            ReworkWandProfile.of("forbidden_hex_wand_tip_copper","forbidden_hex_wand_handle_wood","forbidden_hex_wand_core_rate_rough"),
            "san",Map.of(),0,0,ExactValue.ONE,Set.of()));}
    private static String id(String word){return ReworkWordCatalog.byLabel(word).id();}
    private static void check(boolean value,String reason){if(!value)throw new IllegalStateException("[CastSession] "+reason);}
    private static void rejects(Runnable action,String reason){try{action.run();}catch(IllegalArgumentException expected){return;}throw new IllegalStateException(reason);}
}
