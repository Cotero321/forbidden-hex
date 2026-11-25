package com.example.akaishi.forbidden.wand;

import com.example.akaishi.forbidden.magic.MagicState;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.cast.MagicCarrierHook;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.magic.rework.ExactValue;
import com.example.akaishi.forbidden.magic.rework.LegacyResourceProjection;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 载体钩子的法杖实现（装到 {@link com.example.akaishi.forbidden.magic.cast.MagicPayHooks} 上）。
 *
 * <p>四个职责，全部只认「那根真杖」：
 * <b>额外池先扣</b>（持续段逐段）、<b>循柄施法后返还</b>（只认自然完成）、
 * <b>主池恢复修正</b>（永动翻倍 / MAIN_REGEN 词条 / 蓄的溢流改道）、<b>寂的散热乘子</b>。
 * 每个入口都判空兜底 —— 载体缺席 / 链接丢失时回原版语义，绝不吞钱也不刷钱。
 */
public final class WandMagicHook implements MagicCarrierHook {

    static final WandMagicHook INSTANCE = new WandMagicHook();

    private WandMagicHook() {
    }

    @Override
    public float payFromExtra(Player player, MagicSource source, float amount) {
        var account = paymentAccount(player, source);
        if (account == null || amount <= 0f) return 0f;
        ExactValue balance = account.availableExact();
        ExactValue paid = balance.min(LegacyResourceProjection.importFiniteFloat(amount));
        account.setBalanceExact(balance.subtract(paid));
        return LegacyResourceProjection.projectForDisplay(paid);
    }

    @Override
    public com.example.akaishi.forbidden.magic.cast.PaymentReceipt.CarrierAccount paymentAccount(
            Player player, MagicSource source) {
        ItemStack wand = WandSessionLinks.original(player.getUUID());
        if (wand.isEmpty() || WandSessionLinks.source(player.getUUID()) != source) return null;
        float ratio = WandSessionLinks.refundRatio(player.getUUID());
        float capacity = extraCapacity(player, wand, source);
        return new com.example.akaishi.forbidden.magic.cast.PaymentReceipt.CarrierAccount() {
            public ItemStack carrier() { return wand; }
            public float available() {
                return LegacyResourceProjection.projectForDisplay(availableExact());
            }
            public void setBalance(float amount) {
                setBalanceExact(LegacyResourceProjection.importFiniteFloat(Float.isFinite(amount) ? amount : 0));
            }
            public ExactValue availableExact() { return WandItem.extraExact(wand, source).min(cap()); }
            public void setBalanceExact(ExactValue amount) { WandItem.setExtraExact(wand, source, amount.clamp(ExactValue.ZERO, cap())); }
            public boolean supportsExactBalance() { return true; }
            private ExactValue cap() { return LegacyResourceProjection.importFiniteFloat(Math.min(capacity, extraCapacity(player, wand, source))); }
            public float refundRatio() { return ratio; }
        };
    }

    @Override
    public void onCastEnded(Player player, float totalPaid, boolean completed, float cooldownSeconds) {
        // 旧回调没有实付凭据，不据推算金额返还。
        onCastEnded(player, List.of(), null, completed, cooldownSeconds);
    }

    @Override
    public void onCastEnded(Player player,
            List<com.example.akaishi.forbidden.magic.cast.PaymentReceipt> successfulPayments,
            com.example.akaishi.forbidden.magic.cast.PaymentReceipt firstPayment,
            boolean completed, float cooldownSeconds) {
        try {
            com.example.akaishi.forbidden.magic.cast.MagicPayment.completeAtomically(player, () -> {
            if (completed && firstPayment != null && firstPayment.account() != null) {
                var account = firstPayment.account();
                float ratio = account.refundRatio();
                if (Float.isFinite(ratio) && ratio > 0f) {
                    ExactValue total = successfulPayments.stream()
                            .filter(receipt -> receipt != null && receipt.account() == account
                                    && (receipt.payerId() == null || receipt.payerId().equals(player.getUUID()))
                                    && receipt.source() == firstPayment.source())
                            .map(com.example.akaishi.forbidden.magic.cast.PaymentReceipt::claimCompletionPrincipalExact)
                            .reduce(ExactValue.ZERO, ExactValue::add);
                    // HP/SAN 不是池点本金；循柄最多返还25%，只回原账户。
                    if (total.signum() > 0)
                        account.setBalanceExact(account.availableExact().add(total.multiply(
                                LegacyResourceProjection.importFiniteFloat(Math.min(.25f, ratio)))));
                }
            }
            });
            ItemStack wand = firstPayment == null ? WandSessionLinks.original(player.getUUID())
                    : firstPayment.originalCarrier();
            // 冷却显示可回退当前手持杖，资金结算始终使用原账户。
            if (wand.isEmpty() && !heldStaffs(player).isEmpty()) wand = heldStaffs(player).get(0);
            if (!wand.isEmpty() && cooldownSeconds > 0f) {
                WandItem.setCooldownSeconds(wand, cooldownSeconds);
                player.getCooldowns().addCooldown(wand.getItem(), Math.max(1, Math.round(cooldownSeconds * 20f)));
            }
        } finally {
            WandSessionLinks.unlink(player.getUUID());
        }
    }

    private static float clampBalance(float balance, float cap) {
        return Float.isFinite(balance) ? Math.max(0f, Math.min(Math.max(0f, cap), balance)) : 0f;
    }

    @Override
    public float mainRegenMultiplier(Player player) {
        float mul = 1f;
        boolean found = false;
        for (ItemStack held : heldStaffs(player)) {
            WandModifiers mods = WandModifiers.resolve(held, MagicSource.DEFAULT, List.of(), 0f, 1);
            float candidate = mods.mainRegenMul();
            // 永动核：额外池耗尽（四源全空）时主池恢复翻倍
            if (mods.mainRegenDoubleWhenExtraEmpty() && allExtrasEmpty(held)) {
                candidate *= 2f;
            }
            mul = found ? Math.max(mul, candidate) : candidate;
            found = true;
        }
        return mul;
    }

    @Override
    public float overflowToExtra(Player player, MagicSource source, float amount) {
        if (amount <= 0f) {
            return 0f;
        }
        ExactValue storedTotal = ExactValue.ZERO;
        ExactValue offered = LegacyResourceProjection.importFiniteFloat(amount);
        for (ItemStack held : heldStaffs(player)) {
            WandModifiers mods = WandModifiers.resolve(held, MagicSource.DEFAULT, List.of(), 0f, 1);
            if (!mods.overflowToExtra()) {
                continue;
            }
            float cap = extraCapacity(player, held, source);
            var exactCap = LegacyResourceProjection.importFiniteFloat(cap);
            WandItem.clampExtraExact(held, source, exactCap);
            var stored = exactCap.subtract(WandItem.extraExact(held, source))
                    .min(offered.subtract(storedTotal)).max(ExactValue.ZERO);
            if (stored.signum() > 0) {
                WandItem.addExtraExact(held, source, stored);
                storedTotal = storedTotal.add(stored);
            }
            if (storedTotal.compareTo(offered) >= 0) {
                break;
            }
        }
        return LegacyResourceProjection.projectForDisplay(storedTotal);
    }

    @Override
    public float heatDissipationMultiplier(Player player) {
        float mul = 1f;
        boolean found = false;
        for (ItemStack held : heldStaffs(player)) {
            float candidate = WandModifiers.resolve(held, MagicSource.DEFAULT, List.of(), 0f, 1).heatDissipationMul();
            mul = found ? Math.max(mul, candidate) : candidate;
            found = true;
        }
        return mul;
    }

    // ==================== 内部工具 ====================

    /** 主手 + 副手的法杖（常驻词条只认"拿在手里的"—— 收起不生效） */
    private static List<ItemStack> heldStaffs(Player player) {
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        if (WandModifiers.validWand(main) && WandModifiers.validWand(off)) {
            return List.of(main, off);
        }
        if (WandModifiers.validWand(main)) {
            return List.of(main);
        }
        if (WandModifiers.validWand(off)) {
            return List.of(off);
        }
        return List.of();
    }

    /** 该源额外池容量（主池上限取玩家当前等级；无状态时按 Lv1 基准兜底） */
    private static float extraCapacity(Player player, ItemStack wand, MagicSource source) {
        MagicState state = MagicStates.state(player);
        float mainCap = state == null ? MagicState.BASE_POOL_CAPACITY : state.poolCapacity();
        WandModifiers mods = WandModifiers.resolve(wand, MagicSource.DEFAULT, List.of(), 0f, 1);
        return WandModifiers.extraPoolCapacity(mods.parts(), mainCap, source);
    }

    private static boolean allExtrasEmpty(ItemStack wand) {
        for (MagicSource source : MagicSource.values()) {
            if (WandItem.extraExact(wand, source).signum() > 0) {
                return false;
            }
        }
        return true;
    }

    /** 供初始化安装 */
    public static void install() {
        com.example.akaishi.forbidden.magic.cast.MagicPayHooks.install(INSTANCE);
    }
}
