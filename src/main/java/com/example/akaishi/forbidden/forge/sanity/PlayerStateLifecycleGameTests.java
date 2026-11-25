package com.example.akaishi.forbidden.forge.sanity;

import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.state.ForbiddenPlayerState;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class PlayerStateLifecycleGameTests {
    private PlayerStateLifecycleGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void playerStateSurvivesRepeatedCapabilityInvalidationAndRevival(GameTestHelper helper) {
        var player = helper.makeMockPlayer();
        try {
            var state = java.util.Objects.requireNonNull(ForbiddenPlayerState.of(player));
            SanityServices.get().setSan(player, 72);
            SanityServices.get().setProtection(player, 4);
            state.magic().setPool(0, 321);
            var saved = state.save();
            for (int i = 0; i < 3; i++) {
                var oldHandle = player.getCapability(ForbiddenPlayerState.CAPABILITY);
                player.invalidateCaps();
                helper.assertTrue(!oldHandle.isPresent() && ForbiddenPlayerState.of(player) == null,
                        "Invalidated owner or old handle still exposed player state");
                player.reviveCaps();
                helper.assertTrue(ForbiddenPlayerState.of(player) == state && state.save().equals(saved),
                        "Revived owner lost or replaced SAN/magic state");
                helper.assertTrue(!oldHandle.isPresent(), "An invalid old handle came back to life");
            }
        } finally {
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void cloneReadsInvalidatedOriginalWithoutResettingPermanentPlayerState(GameTestHelper helper) {
        var original = helper.makeMockPlayer();
        var replacement = helper.makeMockPlayer();
        try {
            var source = java.util.Objects.requireNonNull(ForbiddenPlayerState.of(original));
            SanityServices.get().setSanc(original, 88);
            SanityServices.get().setSan(original, 72);
            SanityServices.get().setCog(original, 53);
            SanityServices.get().setProtection(original, 4);
            source.magic().setPool(0, 321);
            source.sanity().markFirstSeen("forbidden_hex:lifecycle_test");
            original.invalidateCaps();
            ForbiddenPlayerState.clonePlayer(new PlayerEvent.Clone(replacement, original, true));
            var target = java.util.Objects.requireNonNull(ForbiddenPlayerState.of(replacement));
            helper.assertTrue(target.sanity().san() == 72 && target.sanity().sanc() == 88 && target.sanity().cog() == 53
                    && target.magic().pool(0) == 321 && target.sanity().hasFirstSeen("forbidden_hex:lifecycle_test"),
                    "Clone lost the invalidated original's permanent player data");
            helper.assertTrue(target.sanity().protection() == 0, "Clone changed the existing temporary-reset policy");
            helper.assertTrue(ForbiddenPlayerState.of(original) == null, "Clone left the original's capabilities revived");
        } finally {
            original.discard();
            replacement.discard();
        }
        helper.succeed();
    }
}
