package com.example.akaishi.forbidden.magic.cast;

import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.magic.rework.ExactValue;
import com.example.akaishi.forbidden.magic.rework.LegacyResourceProjection;
import net.minecraft.world.item.ItemStack;
import java.util.EnumSet;
import java.util.UUID;

/** 单段实付凭据；原载体账户保留施法时的来源与配置。 */
public final class PaymentReceipt {
    public interface CarrierAccount {
        ItemStack carrier();
        float available();
        void setBalance(float amount);
        float refundRatio();
        default ExactValue availableExact() { return LegacyResourceProjection.importFiniteFloat(available()); }
        default void setBalanceExact(ExactValue amount) { setBalance(LegacyResourceProjection.projectForDisplay(amount)); }
        default boolean supportsExactBalance() { return false; }
    }

    private final MagicSource source;
    private final CarrierAccount account;
    private final ExactValue extraPaid;
    private final ExactValue mainPaid;
    private final ExactValue sanityPaid;
    private final ExactValue healthPaid;
    private final UUID payerId;
    private boolean refunded;
    private boolean completionReturned;
    enum RefundChannel { EXTRA, MAIN, SANITY, HEALTH }
    private final EnumSet<RefundChannel> pending = EnumSet.noneOf(RefundChannel.class);
    private final EnumSet<RefundChannel> uncertain = EnumSet.noneOf(RefundChannel.class);
    private ExactValue refundFraction;

    PaymentReceipt(MagicSource source, CarrierAccount account, float extraPaid, float mainPaid,
            float sanityPaid, float healthPaid) {
        this(null, source, account, LegacyResourceProjection.importFiniteFloat(extraPaid),
                LegacyResourceProjection.importFiniteFloat(mainPaid), LegacyResourceProjection.importFiniteFloat(sanityPaid),
                LegacyResourceProjection.importFiniteFloat(healthPaid));
    }

    PaymentReceipt(UUID payerId, MagicSource source, CarrierAccount account, ExactValue extraPaid, ExactValue mainPaid,
            ExactValue sanityPaid, ExactValue healthPaid) {
        this.payerId = payerId;
        this.source = source;
        this.account = account;
        this.extraPaid = extraPaid;
        this.mainPaid = mainPaid;
        this.sanityPaid = sanityPaid;
        this.healthPaid = healthPaid;
    }

    public MagicSource source() { return source; }
    public CarrierAccount account() { return account; }
    public ItemStack originalCarrier() { return account == null ? ItemStack.EMPTY : account.carrier(); }
    public UUID payerId() { return payerId; }
    public ExactValue extraPaidExact() { return extraPaid; }
    public ExactValue mainPaidExact() { return mainPaid; }
    public ExactValue sanityPaidExact() { return sanityPaid; }
    public ExactValue healthPaidExact() { return healthPaid; }
    public float extraPaid() { return LegacyResourceProjection.projectForDisplay(extraPaid); }
    public float mainPaid() { return LegacyResourceProjection.projectForDisplay(mainPaid); }
    public float sanityPaid() { return LegacyResourceProjection.projectForDisplay(sanityPaid); }
    public float healthPaid() { return LegacyResourceProjection.projectForDisplay(healthPaid); }
    public float totalPaid() { return LegacyResourceProjection.projectForDisplay(extraPaid.add(mainPaid)); }

    /** 实际扣过的池点；SAN 的 mainPaid 只是理智换算基数，并没有第四主池。 */
    public ExactValue poolPrincipalExact() { return extraPaid.add(source == MagicSource.SAN ? ExactValue.ZERO : mainPaid); }
    public float poolPrincipal() { return LegacyResourceProjection.projectForDisplay(poolPrincipalExact()); }

    /**
     * 自然完成返还与失败退款互斥，且各凭据至多消费一次。
     * 先占用再调用载体，防止载体写入回调重入或重复列表刷返还。
     */
    public synchronized float claimCompletionPrincipal() {
        return LegacyResourceProjection.projectForDisplay(claimCompletionPrincipalExact());
    }

    public synchronized ExactValue claimCompletionPrincipalExact() {
        if (refunded || completionReturned) return ExactValue.ZERO;
        completionReturned = true;
        return poolPrincipalExact();
    }

    synchronized boolean beginRefund(ExactValue fraction) {
        if (completionReturned) return false;
        if (refunded) return refundFraction != null && !pending.isEmpty();
        refunded = true;
        refundFraction = fraction.clamp(ExactValue.ZERO, ExactValue.ONE);
        if (account != null && extraPaid.signum() > 0) pending.add(RefundChannel.EXTRA);
        if (source != MagicSource.SAN && mainPaid.signum() > 0) pending.add(RefundChannel.MAIN);
        if (sanityPaid.signum() > 0) pending.add(RefundChannel.SANITY);
        if (healthPaid.signum() > 0) pending.add(RefundChannel.HEALTH);
        return !pending.isEmpty();
    }

    synchronized boolean refundPending(RefundChannel channel) { return pending.contains(channel); }
    synchronized ExactValue refundAmount(RefundChannel channel) {
        return (switch (channel) {
            case EXTRA -> extraPaid;
            case MAIN -> mainPaid;
            case SANITY -> sanityPaid;
            case HEALTH -> healthPaid;
        }).multiply(refundFraction);
    }
    synchronized void refundDone(RefundChannel channel) { pending.remove(channel); }
    synchronized void refundUncertain(RefundChannel channel) { pending.remove(channel); uncertain.add(channel); }
    public synchronized boolean hasUncertainRefund() { return !uncertain.isEmpty(); }
    /** A caller retaining an unsubmitted receipt can distinguish a retry from a settled refund. */
    public synchronized boolean refundSettled() { return refunded && pending.isEmpty() && uncertain.isEmpty(); }

    synchronized boolean claimRefund() {
        if (refunded || completionReturned) return false;
        refunded = true;
        return true;
    }
}
