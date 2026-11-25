package com.example.akaishi.forbidden.magic.rework;

import java.util.List;

/** Counterexamples for target/branch/pulse duplication, not a world damage test. */
public final class ReworkBudgetLedgerSelfCheck {
    private static final String STRIKE="forbidden_hex:word_strike", WARD="forbidden_hex:word_ward";
    private ReworkBudgetLedgerSelfCheck() {}
    public static void run() {
        ExactValue total=ExactValue.decimal("55.000001");
        var ledger=ledger(total);
        ExactValue piece=total.divide(3);
        var first=ledger.reserve(0,STRIKE,piece);
        require(ledger.reserve(0,STRIKE,piece)==first,"Repeated request created second ticket");
        require(ledger.commit(first)&&!ledger.commit(first),"Repeated event delivered twice");
        var cancelled=ledger.reserve(1,STRIKE,piece);
        require(ledger.release(cancelled)&&!ledger.commit(cancelled),"Released node re-armed");
        require(ledger.reserve(1,STRIKE,piece)==cancelled,"Released node ID reused");
        require(ledger.reserve(2,STRIKE,total)==null,"One target borrowed the full global budget again");
        var rest=ledger.reserve(2,STRIKE,piece.multiply(2));
        require(ledger.commit(rest),"Exact residual could not commit");
        require(ledger.snapshot(STRIKE).committed().equals(total)&&ledger.snapshot(STRIKE).conserved(),"Exact thirds failed conservation");
        ledger.close();ledger.close();require(!ledger.commit(first),"Closed package accepted event");
        var pending=ledger(total);var ticket=pending.reserve(3,STRIKE,piece);pending.close();
        require(!pending.commit(ticket)&&pending.snapshot(STRIKE).discarded().equals(total),"Closed package left hidden payload");

        var mixed=new ReworkBudgetLedger(List.of(new ReworkBudgetLedger.Budget(STRIKE,ExactValue.of(6)),
                new ReworkBudgetLedger.Budget(WARD,ExactValue.of(10))));
        require(mixed.reserve(0,STRIKE,ExactValue.of(7))==null,"Shield capacity financed damage");
        expectArgument(()->mixed.reserve(64,WARD,ExactValue.ONE));
        var shield=mixed.reserve(0,WARD,ExactValue.ONE);
        expectArgument(()->mixed.reserve(0,STRIKE,ExactValue.ONE));
        expectArgument(()->mixed.commit(ticket));
        mixed.close();require(!mixed.release(shield),"Closed reserve released back into live payload");

        // Every branch/target/pulse product shares one paid total, including uneven rational shares.
        for(int branches=1;branches<=3;branches++)for(int targets=1;targets<=4;targets++)for(int pulses=1;pulses<=4;pulses++) {
            var book=ledger(total);int nodes=branches*targets*pulses;
            for(int node=0;node<nodes;node++) {
                var allocation=book.reserve(node,STRIKE,total.divide(nodes));
                require(allocation!=null&&book.commit(allocation),"Paid split unavailable");
            }
            require(book.snapshot(STRIKE).committed().equals(total)&&book.snapshot(STRIKE).conserved(),"Multi-target multiplied payload");
            require(book.reserve(63,STRIKE,ExactValue.ONE)==null,"Exhausted package gained payload");
        }
    }
    private static ReworkBudgetLedger ledger(ExactValue total) {
        return new ReworkBudgetLedger(List.of(new ReworkBudgetLedger.Budget(STRIKE,total)));
    }
    private static void expectArgument(Runnable action) {
        try{action.run();}catch(IllegalArgumentException expected){return;}
        throw new IllegalStateException("Expected invalid allocation rejection");
    }
    private static void require(boolean result,String detail) { if(!result)throw new IllegalStateException("[ReworkLedger] "+detail); }
    public static void main(String[] args) { run();System.out.println("PASS: shared paid-package budget and node idempotence (no world execution)"); }
}
