package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.magic.MagicState;
import com.example.akaishi.forbidden.magic.rework.ReworkCooldownLedger;
import com.example.akaishi.forbidden.magic.rework.ReworkCooldownNbt;
import com.example.akaishi.forbidden.state.ForbiddenPlayerState;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import java.util.List;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkCooldownGameTests {
    private ReworkCooldownGameTests() {}
    private static final ReworkCooldownLedger.Key STRIKE = key("strike");
    private static final ReworkCooldownLedger.Key MARK = key("mark");

    @GameTest(template="brewing_empty")
    public static void cooldowns_roundtrip_through_real_magic_state_nbt(GameTestHelper helper) {
        MagicState state = new MagicState();
        helper.assertTrue(state.reworkCooldowns().tryCommitInstant(0, List.of(STRIKE, MARK), 60,
                ReworkCooldownLedger.GcdMode.NORMAL), "Tick zero commit failed");
        CompoundTag saved = state.save();
        MagicState loaded = new MagicState(); loaded.load(saved); loaded.clearTemporaries();
        helper.assertTrue(loaded.reworkCooldowns().snapshot().equals(state.reworkCooldowns().snapshot()),
                "Save/load or temporary cleanup changed absolute deadlines");
        helper.assertTrue(!loaded.reworkCooldowns().readiness(59, List.of(STRIKE)).ready()
                && loaded.reworkCooldowns().readiness(60, List.of(STRIKE, MARK)).ready(),
                "Cooldown expiration boundary changed");
        loaded.load(new CompoundTag());
        helper.assertTrue(loaded.reworkCooldowns().snapshot().entries().isEmpty()
                && !loaded.reworkCooldowns().snapshot().hasSharedLock(), "Old save imported stale rework CD");
        helper.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void cooldowns_survive_real_capability_clone_and_lifecycle_callbacks(GameTestHelper helper) {
        var original = helper.makeMockPlayer();
        var replacement = helper.makeMockPlayer();
        try {
            var source = java.util.Objects.requireNonNull(ForbiddenPlayerState.of(original));
            helper.assertTrue(source.magic().reworkCooldowns().tryCommitInstant(500, List.of(STRIKE, MARK), 100,
                    ReworkCooldownLedger.GcdMode.NORMAL), "Initial capability cooldown failed");
            var expected = source.magic().reworkCooldowns().snapshot();
            original.invalidateCaps();
            ForbiddenPlayerState.clonePlayer(new PlayerEvent.Clone(replacement, original, true));
            ForbiddenPlayerState.changeDimension(new PlayerEvent.PlayerChangedDimensionEvent(replacement,
                    Level.OVERWORLD, Level.NETHER));
            ForbiddenPlayerState.login(new PlayerEvent.PlayerLoggedInEvent(replacement));
            var target = java.util.Objects.requireNonNull(ForbiddenPlayerState.of(replacement));
            helper.assertTrue(target.magic().reworkCooldowns().snapshot().equals(expected),
                    "Clone/dimension/login callback reset cooldown state");
            helper.assertTrue(!target.magic().reworkCooldowns().readiness(599, List.of(STRIKE)).ready(),
                    "Same player got a new cooldown family after lifecycle");
            helper.assertTrue(ForbiddenPlayerState.of(original) == null, "Clone left old capability revived");
        } finally { original.discard(); replacement.discard(); }
        helper.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void cooldown_nbt_rejects_bad_entries_and_merges_duplicate_max(GameTestHelper helper) {
        CompoundTag saved = new CompoundTag(); ListTag entries = new ListTag();
        entries.add(entry("strike", "PROJECT", 100));
        entries.add(entry("strike", "PROJECT", 10));
        entries.add(entry("mark", "PROJECT", -1));
        entries.add(entry("missing", "PROJECT", 100));
        entries.add(entry("strike", "UNKNOWN", 100));
        CompoundTag wrongType = entry("mark", "PROJECT", 200); wrongType.putString("until", "200");
        entries.add(wrongType);
        saved.put("effects", entries); saved.putLong("shared_until", 0);
        var snapshot = ReworkCooldownNbt.load(saved);
        helper.assertTrue(snapshot.entries().size() == 1 && snapshot.entries().get(0).deadlineTick() == 100
                && snapshot.hasSharedLock() && snapshot.sharedLockDeadlineTick() == 0,
                "Corrupt/duplicate NBT changed valid deadline or tick-zero presence");
        for (int i = 0; i < 1000; i++) entries.add(entry("missing", "PROJECT", 100));
        entries.add(entry("mark", "PROJECT", 100));
        helper.assertTrue(ReworkCooldownNbt.load(saved).entries().size() == 1, "Unbounded NBT entry scan");
        helper.succeed();
    }
    private static ReworkCooldownLedger.Key key(String effect) {
        return new ReworkCooldownLedger.Key("forbidden_hex:word_" + effect, ReworkCooldownLedger.DeliveryFamily.PROJECT);
    }
    private static CompoundTag entry(String effect, String family, long until) {
        CompoundTag tag = new CompoundTag(); tag.putString("effect", "forbidden_hex:word_" + effect);
        tag.putString("delivery", family); tag.putLong("until", until); return tag;
    }
}
