package com.example.akaishi.forbidden.magic.cast;

import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.api.sanity.SanityChangeSource;
import com.example.akaishi.forbidden.engine.EngineDiagnostics;
import com.example.akaishi.forbidden.magic.MagicState;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.ExactValue;
import com.example.akaishi.forbidden.magic.rework.ExactResourceNbt;
import com.example.akaishi.forbidden.magic.rework.LegacyResourceProjection;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import net.minecraft.world.entity.player.Player;

import java.math.BigInteger;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Server payment boundary. Quotes are not repriced; legacy callers retain their equipment factor. */
public final class MagicPayment {
    private static final Set<Player> ACTIVE = Collections.newSetFromMap(new IdentityHashMap<>());

    static synchronized void clearServerState() {
        ACTIVE.clear();
    }
    private MagicPayment() {}

    public static PaymentReceipt pay(Player player, MagicSource source, float cost) {
        try {
            MagicCarrierHook hook = MagicPayHooks.get();
            return pay(player, source, cost, hook == null ? null : hook.paymentAccount(player, source));
        } catch (RuntimeException error) {
            EngineDiagnostics.failure("magic.payment", "account", String.valueOf(source), "Account lookup failed", error);
            return null;
        }
    }

    public static PaymentReceipt pay(Player player, MagicSource source, float cost, PaymentReceipt.CarrierAccount account) {
        if (!eligible(player) || source == null || !Float.isFinite(cost) || cost < 0) return null;
        if (source.isMana()) cost *= com.example.akaishi.forbidden.magic.MagicAttributes.manaCostMultiplier(player);
        if (!Float.isFinite(cost)) return null;
        return payExact(player, source, LegacyResourceProjection.importFiniteFloat(cost), account, false);
    }

    /** Already-ceiled package U from ReworkPriceQuote; no equipment, life or ink discount here.
     * This is payment only, never proof that a spell/target/session has been authorized.
     */
    public static PaymentReceipt payQuoted(Player player, MagicSource source, BigInteger priceU,
                                            PaymentReceipt.CarrierAccount account) {
        if (priceU == null || priceU.signum() < 0 || priceU.bitLength() > 31) return null;
        return payExact(player, source, ExactValue.of(priceU, BigInteger.ONE), account, true);
    }

    private static PaymentReceipt payExact(Player player, MagicSource source, ExactValue cost,
                                            PaymentReceipt.CarrierAccount account, boolean quoted) {
        if (!eligible(player) || source == null || (quoted && account != null && !account.supportsExactBalance())) return null;
        if (!enter(player)) return null;
        MagicState state = null;
        ExactValue extra = ExactValue.ZERO, main = ExactValue.ZERO, hp = ExactValue.ZERO;
        ExactValue extraBefore = ExactValue.ZERO, extraAfter = ExactValue.ZERO;
        boolean poolTaken = false, extraAttempted = false, extraTaken = false, healthTaken = false;
        int index = MagicStates.poolIndexOf(source);
        try {
            state = MagicStates.state(player);
            if (state == null || !player.isAlive() || player.isRemoved()) return null;
            extraBefore = account == null ? ExactValue.ZERO : account.availableExact();
            if (extraBefore.signum() < 0) return null;
            extra = cost.min(extraBefore);
            main = cost.subtract(extra);
            ExactValue san = source == MagicSource.SAN ? main.divide(100) : ExactValue.ZERO;
            hp = source == MagicSource.LIFE ? main.divide(200) : ExactValue.ZERO;
            ExactValue health = state.healthExact(player.getHealth(), player.getMaxHealth());
            if (index >= 0 && state.poolExact(index).compareTo(main) < 0) return null;
            if (hp.signum() > 0 && health.subtract(hp).compareTo(ExactValue.ONE) < 0) return null;
            var sanity = SanityServiceImpl.state(player);
            if (san.signum() > 0 && (!SanityServices.isAvailable()
                    || SanityServices.get() != SanityServiceImpl.instance() || sanity == null
                    || sanity.sanExact().compareTo(san) < 0)) return null;
            extraAfter = extraBefore.subtract(extra);
            if (!ExactResourceNbt.canPersist(extraAfter)
                    || (index >= 0 && !ExactResourceNbt.canPersist(state.poolExact(index).subtract(main)))
                    || (hp.signum() > 0 && !ExactResourceNbt.canPersist(health.subtract(hp)))
                    || (san.signum() > 0 && !ExactResourceNbt.canPersist(sanity.sanExact().subtract(san)))) return null;
            // All channels checked before writes. SAN notifications are delayed until the vector commits.
            if (index >= 0 && main.signum() > 0) {
                state.addPoolExact(index, main.negate()); poolTaken = true;
            }
            extraAfter = extraBefore.subtract(extra);
            if (extra.signum() > 0) {
                extraAttempted = true;
                account.setBalanceExact(extraAfter);
                if (!matches(account, extraAfter)) throw new IllegalStateException("Carrier payment did not commit");
                extraTaken = true;
            }
            if (!player.isAlive() || player.isRemoved()) throw new IllegalStateException("Player invalidated during carrier payment");
            if (hp.signum() > 0) {
                health = state.healthExact(player.getHealth(), player.getMaxHealth());
                if (!player.isAlive() || player.isRemoved() || health.subtract(hp).compareTo(ExactValue.ONE) < 0)
                    throw new IllegalStateException("Health changed during carrier payment");
                writeHealth(player, state, health.subtract(hp)); healthTaken = true;
            }
            SanityServiceImpl.ExactSanChange change = null;
            if (san.signum() > 0) {
                if (sanity.sanExact().compareTo(san) < 0) throw new IllegalStateException("SAN changed during carrier payment");
                change = SanityServiceImpl.instance().setSanExactSilently(player, sanity.sanExact().subtract(san));
                if (change == null) throw new IllegalStateException("SAN payment unavailable");
            }
            PaymentReceipt receipt = new PaymentReceipt(player.getUUID(), source, account, extra, main, san, hp);
            // A listener may independently change resources; never treat that as failed payment.
            notifySan(player, change);
            return receipt;
        } catch (RuntimeException error) {
            EngineDiagnostics.failure("magic.payment", "debit", player.getUUID().toString(), "Failed debit from " + source, error);
            if (extraAttempted && !extraTaken && account != null) {
                try {
                    if (matches(account, extraAfter)) extraTaken = true;
                    else if (!matches(account, extraBefore))
                        EngineDiagnostics.failure("magic.payment", "rollback", "carrier",
                                "Ambiguous write, preserving independent changes");
                } catch (RuntimeException probe) {
                    EngineDiagnostics.failure("magic.payment", "inspect", "carrier", "Cannot verify failed write", probe);
                }
            }
            // Add back only our debits, not old snapshots that could overwrite callback changes.
            if (healthTaken && player.isAlive() && !player.isRemoved()) {
                try { writeHealth(player, state, state.healthExact(player.getHealth(), player.getMaxHealth()).add(hp)); }
                catch (RuntimeException rollback) {
                    EngineDiagnostics.failure("magic.payment", "rollback", "health", "Rollback failed", rollback);
                }
            }
            if (extraTaken) {
                try { account.setBalanceExact(account.availableExact().add(extra)); }
                catch (RuntimeException rollback) {
                    EngineDiagnostics.failure("magic.payment", "rollback", "carrier", "Rollback failed", rollback);
                }
            }
            if (poolTaken) {
                try { state.addPoolExact(index, main); }
                catch (RuntimeException rollback) {
                    EngineDiagnostics.failure("magic.payment", "rollback", "pool", "Rollback failed", rollback);
                }
            }
            return null;
        } finally { leave(player); }
    }

    public static void refund(Player player, PaymentReceipt receipt, float ratio) {
        if (!eligible(player) || receipt == null || !Float.isFinite(ratio) || ratio <= 0
                || (receipt.payerId() != null && !receipt.payerId().equals(player.getUUID())) || !enter(player)) return;
        try {
            if (!receipt.beginRefund(LegacyResourceProjection.importFiniteFloat(Math.min(1, ratio)))) return;
            MagicState state = MagicStates.state(player);
            for (var channel : PaymentReceipt.RefundChannel.values()) {
                if (!receipt.refundPending(channel)) continue;
                ExactValue amount = receipt.refundAmount(channel);
                ExactValue carrierBefore = null;
                try {
                    switch (channel) {
                        case EXTRA -> {
                            carrierBefore = receipt.account().availableExact();
                            receipt.account().setBalanceExact(carrierBefore.add(amount));
                        }
                        case MAIN -> {
                            if (state == null) continue;
                            state.addPoolExact(MagicStates.poolIndexOf(receipt.source()), amount);
                        }
                        case HEALTH -> {
                            if (state == null) continue;
                            if (player.isAlive() && !player.isRemoved())
                                writeHealth(player, state, state.healthExact(player.getHealth(), player.getMaxHealth()).add(amount));
                        }
                        case SANITY -> {
                            var sanity = SanityServiceImpl.state(player);
                            if (sanity == null) continue;
                            var change = SanityServiceImpl.instance().setSanExactSilently(player, sanity.sanExact().add(amount));
                            if (change == null) continue;
                            receipt.refundDone(channel);
                            notifySan(player, change);
                        }
                    }
                    receipt.refundDone(channel);
                } catch (RuntimeException error) {
                    // A failed channel must not prevent the other channels from returning.
                    if (channel == PaymentReceipt.RefundChannel.EXTRA && carrierBefore != null) {
                        try {
                            if (matches(receipt.account(), carrierBefore.add(amount))) receipt.refundDone(channel);
                            else if (!matches(receipt.account(), carrierBefore)) receipt.refundUncertain(channel);
                        } catch (RuntimeException unknown) { receipt.refundUncertain(channel); }
                    }
                    EngineDiagnostics.failure("magic.payment", "refund", channel.name(),
                            "Failed refund, uncertain=" + receipt.hasUncertainRefund(), error);
                }
            }
        } finally { leave(player); }
    }

    private static void writeHealth(Player player, MagicState state, ExactValue requested) {
        ExactValue safe = requested.clamp(ExactValue.ZERO,
                LegacyResourceProjection.importFiniteFloat(player.getMaxHealth()));
        float projected = LegacyResourceProjection.projectForDisplay(safe);
        if (!ExactResourceNbt.canPersist(safe)) throw new IllegalArgumentException("Health exceeds exact persistence bit limit");
        player.setHealth(projected);
        if (Float.compare(player.getHealth(), projected) != 0) throw new IllegalStateException("Health projection rejected");
        state.recordHealthExact(safe, projected);
    }
    private static void notifySan(Player player, SanityServiceImpl.ExactSanChange change) {
        try { SanityServiceImpl.instance().notifyExactSanChange(player, change, SanityChangeSource.EXTERNAL); }
        catch (RuntimeException error) {
            EngineDiagnostics.failure("magic.payment", "notify", "sanity", "Committed SAN notification failed", error);
        }
    }
    private static boolean matches(PaymentReceipt.CarrierAccount account, ExactValue value) {
        return account.supportsExactBalance() ? account.availableExact().equals(value)
                : Float.compare(account.available(), LegacyResourceProjection.projectForDisplay(value)) == 0;
    }
    private static boolean eligible(Player player) {
        return player != null && !player.level().isClientSide && player.getServer() != null && player.getServer().isSameThread();
    }
    /** Shared resource gate; lifecycle callbacks cannot interleave another payment or refund. */
    public static void completeAtomically(Player player, Runnable action) {
        if (!eligible(player) || action == null || !enter(player)) return;
        try { action.run(); } finally { leave(player); }
    }
    private static synchronized boolean enter(Player player) { return ACTIVE.add(player); }
    private static synchronized void leave(Player player) { ACTIVE.remove(player); }
}
