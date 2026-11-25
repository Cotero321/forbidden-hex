package com.example.akaishi.forbidden.magic.rework;

public final class ReworkPersonalWardSelfCheck {
    private ReworkPersonalWardSelfCheck() {}
    public static void run() {
        ReworkPersonalWard ward=new ReworkPersonalWard();
        check(ward.install(1,ExactValue.of(10),80,0),"initial ward");
        check(ward.absorb(4,1)==0 && ward.snapshot(1).remaining().equals(ExactValue.of(6)),"finite debit");
        long revision=ward.snapshot(1).revision();
        check(!ward.install(2,ExactValue.of(6),160,2) && !ward.install(3,ExactValue.of(5),160,3),"equal/weaker refreshed");
        check(ward.snapshot(3).expiresTick()==80 && ward.snapshot(3).revision()==revision,"weak install mutated");
        check(ward.install(4,ExactValue.of(7),80,4) && ward.snapshot(4).remaining().equals(ExactValue.of(7)),"replacement stacked");
        check(ward.absorb(10,5)==3 && ward.snapshot(5).end()==ReworkPersonalWard.End.EXHAUSTED,"exhaustion");
        check(ward.absorb(2,6)==2,"exhausted pool absorbed");
        ward.install(5,ExactValue.of(10),160,10);
        ward.absorb(4,11);
        check(ward.snapshot(169).remaining().equals(ExactValue.of(6)),"sustain refilled");
        check(ward.absorb(3,170)==3 && ward.snapshot(170).end()==ReworkPersonalWard.End.EXPIRED,"exclusive expiry");
        check(ward.absorb(1,171)==1,"expiry resurrected");
        for (String cap:new String[]{".1",".33333333333333333333","7.17",".000000000000001"}) {
            ExactValue capacity=ExactValue.decimal(cap);
            ward.install(6,capacity,80,200);
            ExactValue sum=ExactValue.ZERO;
            for (int i=0;i<30;i++) {
                float input=i%2==0?.1f:1.001f;
                float output=ward.absorb(input,201+i);
                check(output>=0 && output<=input,"invalid native damage");
                sum=sum.add(ReworkWorldAmounts.binary(input).subtract(ReworkWorldAmounts.binary(output)));
                check(sum.compareTo(capacity)<=0 && sum.add(ward.snapshot(201+i).remaining()).equals(capacity),"binary32 over-absorption/conservation");
            }
            ward.clear();
        }
        ward.install(7,ExactValue.ONE,80,300);
        var before=ward.snapshot(300);
        check(ward.absorb(0,301)==0 && Float.isNaN(ward.absorb(Float.NaN,301)),"invalid input mutated");
        check(before.equals(ward.snapshot(301)),"invalid damage spent ward");
        ward.clear();check(!ward.snapshot(302).active(),"clear failed");
        try { ward.install(8,ExactValue.ONE,80,Long.MAX_VALUE-79);throw new IllegalStateException("overflow accepted"); }
        catch (IllegalArgumentException expected) { check(!ward.snapshot(302).active(),"overflow partial write"); }
        journalChecks();
    }
    private static void journalChecks() {
        ReworkPersonalWard w=new ReworkPersonalWard();
        check(w.drainVisualTransitions().isEmpty(),"initial journal");
        w.install(1,ExactValue.of(5),80,0);
        var created=w.drainVisualTransitions();
        check(created.size()==1 && created.get(0).change()==ReworkPersonalWard.Change.CREATED
                && created.get(0).state().remaining().equals(ExactValue.of(5)),"creation journal");
        w.install(2,ExactValue.of(5),80,1);w.absorb(0,1);w.absorb(Float.NaN,1);
        check(w.drainVisualTransitions().isEmpty(),"refused/no damage journaled");
        w.absorb(2,2);w.absorb(7,3);
        var hit=w.drainVisualTransitions();
        check(hit.size()==2 && hit.get(0).absorbed().equals(ExactValue.of(2))
                && hit.get(1).absorbed().equals(ExactValue.of(3))
                && hit.get(1).state().end()==ReworkPersonalWard.End.EXHAUSTED,"exact hit/terminal journal");
        check(w.drainVisualTransitions().isEmpty(),"journal replay");
        w.install(3,ExactValue.ONE,80,10);w.drainVisualTransitions();w.snapshot(90);w.expire(91);
        var expired=w.drainVisualTransitions();
        check(expired.size()==1 && expired.get(0).state().end()==ReworkPersonalWard.End.EXPIRED,"read-triggered expiry lost/duplicated");
        w.clear();w.clear();check(w.drainVisualTransitions().size()==1,"clear duplication");
        for(int i=0;i<100;i++) { w.install(4,ExactValue.ONE,80,100+i);w.clear(); }
        check(w.drainVisualTransitions().size()==32,"unbounded visual journal");
        check(!w.visualIdentity().equals(new ReworkPersonalWard().visualIdentity()),"clone presentation identity reused");
    }
    private static void check(boolean condition,String reason) {
        if (!condition) throw new IllegalStateException("[PersonalWard] "+reason);
    }
}
