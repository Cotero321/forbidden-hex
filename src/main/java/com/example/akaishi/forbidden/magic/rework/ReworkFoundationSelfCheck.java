package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.ExtraPoolRecoveryClock;
import java.util.ArrayList;
import java.util.List;

/** 可直接运行的Java边界测试；不加载Minecraft，不代表施法执行器通过。 */
public final class ReworkFoundationSelfCheck {
    private ReworkFoundationSelfCheck() {}
    public static List<String> inspect() {
        List<String> failures = new ArrayList<>();
        try { SpellReworkMathSelfCheck.run(); } catch (RuntimeException e) { failures.add(e.toString()); }
        try { ReworkSpellNormalizerSelfCheck.run(); } catch (RuntimeException e) { failures.add(e.toString()); }
        try { ReworkBudgetLedgerSelfCheck.run(); } catch (RuntimeException e) { failures.add(e.toString()); }
        try { ReworkPriceQuoteSelfCheck.run(); } catch (RuntimeException e) { failures.add(e.toString()); }
        try { ReworkWandProfileSelfCheck.run(); } catch (RuntimeException e) { failures.add(e.toString()); }
        try { ReworkCooldownLedgerSelfCheck.run(); } catch (RuntimeException e) { failures.add(e.toString()); }
        try { LegacyResourceProjectionSelfCheck.run(); } catch (RuntimeException e) { failures.add(e.toString()); }
        try { ReworkEffectPlanSelfCheck.run(); } catch (RuntimeException e) { failures.add(e.toString()); }
        try { ReworkScheduleSelfCheck.run(); } catch (RuntimeException e) { failures.add(e.toString()); }
        try { ReworkPlanCompilerSelfCheck.run(); } catch (RuntimeException e) { failures.add(e.toString()); }
        try { ReworkCastSessionsSelfCheck.run(); } catch (RuntimeException e) { failures.add(e.toString()); }
        try { ReworkWorldAmountsSelfCheck.run(); } catch (RuntimeException e) { failures.add(e.toString()); }
        try { ReworkPersonalWardSelfCheck.run(); } catch (RuntimeException e) { failures.add(e.toString()); }
        try { ReworkWordCatalog.check(); clockChecks(); } catch (RuntimeException e) { failures.add(e.toString()); }
        return failures;
    }
    public static void main(String[] args) {
        List<String> failures = inspect();
        if (!failures.isEmpty()) throw new IllegalStateException(failures.toString());
        System.out.println("PASS: rework numeric, catalog, normalization, price, three-part profiles, typed effect/spatial plans, bounded schedules, plan compiler, cooldown reservations, paid sessions, shared budget and recovery clock contracts");
    }
    private static void clockChecks() {
        ExtraPoolRecoveryClock clock = new ExtraPoolRecoveryClock();
        check(!clock.advance(50, true), "first observation must schedule, not pay");
        for (int i = 1; i < 50; i++) check(!clock.advance(50, true), "early tidal payment");
        check(clock.advance(50, true), "payment missing on tick50");
        // 换杖不重置已等待进度；到期支付后才以接收者间隔安排下一跳。
        for (int i = 1; i < 50; i++) check(!clock.advance(100, true), "switch created early payment");
        check(clock.advance(100, true) && clock.remaining() == 100, "switch did not keep player clock");
        for (int i = 1; i < 100; i++) check(!clock.advance(100, false), "absent recipient payment");
        check(!clock.advance(100, false) && clock.remaining() == 100, "banked missing-recipient opportunity");
        ExtraPoolRecoveryClock loaded = new ExtraPoolRecoveryClock();
        loaded.loadRemaining(23);
        // 保存/重载保存剩余等待；离线没有advance调用，不可能积累多跳。
        int saved = loaded.remaining();
        ExtraPoolRecoveryClock login = new ExtraPoolRecoveryClock(); login.loadRemaining(saved);
        for (int i = 1; i < saved; i++) check(!login.advance(50, true), "reload changed remaining wait");
        check(login.advance(50, true), "reload lost due payment");
        login.loadRemaining(Integer.MAX_VALUE);check(login.remaining()==100, "invalid saved clock unbounded");
        login.loadRemaining(-100);check(!login.advance(50,false)&&login.remaining()==-1, "absent initial recipient scheduled");
    }
    private static void check(boolean condition, String reason) {
        if (!condition) throw new IllegalStateException("[ExtraPoolRecovery] " + reason);
    }
}
