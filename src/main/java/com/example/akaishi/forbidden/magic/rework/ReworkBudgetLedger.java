package com.example.akaishi.forbidden.magic.rework;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** One already-paid package's shared effect budgets. Server-thread use only.
 * A node allocates before delivery, then commits once or releases before delivery.
 * Closing destroys all unspent payload; it never creates a resource refund.
 * This class does not by itself prove payment, target permission, or executor support.
 */
public final class ReworkBudgetLedger {
    public static final int MAX_NODES = 64;
    public enum State { RESERVED, COMMITTED, RELEASED, DISCARDED }
    public record Budget(String effectId, ExactValue amount) {
        public Budget {
            var word=ReworkWordCatalog.byId(effectId);
            if (word==null || !word.effect()) throw new IllegalArgumentException("Unknown effect budget");
            nonnegative(amount);
        }
    }
    public record Snapshot(String effectId, String unit, ExactValue initial, ExactValue available,
                           ExactValue reserved, ExactValue committed, ExactValue discarded) {
        public boolean conserved() {
            return initial.equals(available.add(reserved).add(committed).add(discarded));
        }
    }
    /** Opaque reservation bound to this exact ledger, never deserialized from a client. */
    public static final class Ticket {
        private final ReworkBudgetLedger owner;
        private final int node;
        private final String effectId;
        private final ExactValue amount;
        private State state=State.RESERVED;
        private Ticket(ReworkBudgetLedger owner,int node,String effectId,ExactValue amount) {
            this.owner=owner;this.node=node;this.effectId=effectId;this.amount=amount;
        }
        public int node() { return node; }
        public String effectId() { return effectId; }
        public ExactValue amount() { return amount; }
        public State state() { return state; }
    }
    private static final class Account {
        final ExactValue initial;
        ExactValue available, reserved=ExactValue.ZERO, committed=ExactValue.ZERO, discarded=ExactValue.ZERO;
        Account(ExactValue amount) { initial=amount;available=amount; }
    }
    private final Map<String,Account> accounts=new LinkedHashMap<>();
    private final Map<Integer,Ticket> tickets=new LinkedHashMap<>();
    private boolean closed;

    public ReworkBudgetLedger(List<Budget> budgets) {
        Objects.requireNonNull(budgets,"budgets");
        if (budgets.isEmpty() || budgets.size()>2) throw new IllegalArgumentException("Expected one or two effects");
        for (Budget budget:budgets) {
            if (accounts.putIfAbsent(budget.effectId(),new Account(budget.amount()))!=null)
                throw new IllegalArgumentException("Repeated effect budget");
        }
    }

    /** Null means insufficient unreserved payload. Repeated accepted node IDs return the same
     * ticket even after completion, so a repeated event cannot reserve or deliver twice.
     * Different effects must use distinct node IDs in the package's common node table.
     */
    public Ticket reserve(int node,String effectId,ExactValue amount) {
        if (closed) throw new IllegalStateException("Package closed");
        if (node<0 || node>=MAX_NODES) throw new IllegalArgumentException("Node outside common package table");
        positive(amount);
        Account account=account(effectId);
        Ticket existing=tickets.get(node);
        if (existing!=null) {
            if (!existing.effectId.equals(effectId) || !existing.amount.equals(amount))
                throw new IllegalArgumentException("Node changed its allocation");
            return existing;
        }
        if (account.available.compareTo(amount)<0) return null;
        Ticket ticket=new Ticket(this,node,effectId,amount);
        account.available=account.available.subtract(amount);account.reserved=account.reserved.add(amount);
        tickets.put(node,ticket);return ticket;
    }

    /** True exactly once. Call before the irreversible effect, on the server thread. */
    public boolean commit(Ticket ticket) {
        requireOwn(ticket);
        if (closed || ticket.state!=State.RESERVED) return false;
        Account account=account(ticket.effectId);
        account.reserved=account.reserved.subtract(ticket.amount);account.committed=account.committed.add(ticket.amount);
        ticket.state=State.COMMITTED;return true;
    }

    /** Release is only for an effect that never executed, not a health/resource refund.
     * The same node ID remains retired; a duplicate callback cannot re-arm it.
     */
    public boolean release(Ticket ticket) {
        requireOwn(ticket);
        if (closed || ticket.state!=State.RESERVED) return false;
        Account account=account(ticket.effectId);
        account.reserved=account.reserved.subtract(ticket.amount);account.available=account.available.add(ticket.amount);
        ticket.state=State.RELEASED;return true;
    }

    public void close() {
        if (closed) return;
        closed=true;
        for (Account account:accounts.values()) {
            account.discarded=account.discarded.add(account.available).add(account.reserved);
            account.available=ExactValue.ZERO;account.reserved=ExactValue.ZERO;
        }
        for (Ticket ticket:tickets.values()) if (ticket.state==State.RESERVED) ticket.state=State.DISCARDED;
    }
    public boolean closed() { return closed; }
    public Snapshot snapshot(String effectId) {
        Account account=account(effectId);
        return new Snapshot(effectId,ReworkWordCatalog.byId(effectId).unit(),account.initial,account.available,
                account.reserved,account.committed,account.discarded);
    }
    private Account account(String effectId) {
        Account account=accounts.get(effectId);
        if (account==null) throw new IllegalArgumentException("Effect is not purchased in this package");
        return account;
    }
    private void requireOwn(Ticket ticket) {
        if (ticket==null || ticket.owner!=this || tickets.get(ticket.node)!=ticket)
            throw new IllegalArgumentException("Ticket does not belong to this package");
    }
    private static void nonnegative(ExactValue value) {
        if (Objects.requireNonNull(value,"amount").signum()<0) throw new IllegalArgumentException("Negative payload");
    }
    private static void positive(ExactValue value) {
        nonnegative(value);if(value.signum()==0)throw new IllegalArgumentException("Zero allocation");
    }
}
