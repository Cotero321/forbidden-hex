package com.example.akaishi.forbidden.forge.sanity;

import com.example.akaishi.forbidden.api.sanity.SanityChangeSource;
import com.example.akaishi.forbidden.api.sanity.SanityCallbacks;
import com.example.akaishi.forbidden.api.sanity.SanityStat;
import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class SanityDebitGameTests {
    private SanityDebitGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void sanityDebitConsumesProtectionThenReducesSanAndNegativeRestores(GameTestHelper helper) {
        var player = helper.makeMockPlayer();
        boolean[] debitObserved = {false};
        var listener = SanityCallbacks.registerValueListener((subject, stat, oldValue, newValue, source) -> {
            if (subject == player && stat == SanityStat.SAN && oldValue == 70 && newValue == 66
                    && source == SanityChangeSource.ENVIRONMENT) debitObserved[0] = true;
        });
        try {
            var api = SanityServices.get();
            var service = SanityServiceImpl.instance();
            var state = java.util.Objects.requireNonNull(SanityServiceImpl.state(player));
            api.setSan(player, 70);
            api.setProtection(player, 10);
            service.debitInternal(player, 6, SanityChangeSource.ENVIRONMENT);
            helper.assertTrue(state.san() == 70 && state.protection() == 4, "Protection did not absorb the first debit");
            service.debitInternal(player, 8, SanityChangeSource.ENVIRONMENT);
            helper.assertTrue(state.san() == 66 && state.protection() == 0, "Remainder increased SAN instead of reducing it");
            helper.assertTrue(debitObserved[0], "Debit bypassed the existing value-change callback");
            api.setProtection(player, 3);
            service.debitInternal(player, -5, SanityChangeSource.ENVIRONMENT);
            helper.assertTrue(state.san() == 71 && state.protection() == 3, "Negative debit did not restore SAN while preserving protection");
            service.debitInternal(player, Float.NaN, SanityChangeSource.ENVIRONMENT);
            service.debitInternal(player, Float.POSITIVE_INFINITY, SanityChangeSource.ENVIRONMENT);
            helper.assertTrue(state.san() == 71, "Invalid debit changed SAN");
            service.debitInternal(player, 1000, SanityChangeSource.ENVIRONMENT);
            helper.assertTrue(state.san() == 0, "Debit did not clamp at zero");
            service.debitInternal(player, -1000, SanityChangeSource.ENVIRONMENT);
            helper.assertTrue(state.san() == state.effectiveMax(), "Recovery did not clamp to the effective maximum");
        } finally {
            listener.unregister();
            player.discard();
        }
        helper.succeed();
    }
}
