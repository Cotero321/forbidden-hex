package com.example.akaishi.forbidden.forge.ritual;

import com.example.akaishi.forbidden.altar.SourceAltarBlockEntity;
import com.example.akaishi.forbidden.altar.SourceAltarContent;
import com.example.akaishi.forbidden.altar.SourceAltarStructure;
import com.example.akaishi.forbidden.altar.SourceEnergyNetwork;
import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.ritual.RitualCategory;
import com.example.akaishi.forbidden.ritual.RitualContent;
import com.example.akaishi.forbidden.ritual.RitualCoreBlockEntity;
import com.example.akaishi.forbidden.ritual.RitualLayout;
import com.example.akaishi.forbidden.ritual.RitualPedestalBlockEntity;
import com.example.akaishi.forbidden.ritual.RitualProperties;
import com.example.akaishi.forbidden.ritual.RitualRun;
import com.example.akaishi.forbidden.ritual.RitualRuntime;
import com.example.akaishi.forbidden.ritual.RitualStructure;
import com.example.akaishi.forbidden.ritual.RitualTravel;
import com.example.akaishi.forbidden.ritual.pact.LifePact;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;
import java.util.UUID;
import java.util.function.Consumer;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class RitualTravelAcceptanceGameTests {
    private static final String BATCH = "ritual_travel_acceptance";
    private static final String BATCH_B = "ritual_batch_b_travel";
    private static final String TEMPLATE = "source_altar_empty";
    private static final String RECALL = "forbidden_hex:ender_recall_bound";
    private static final String RETURN = "forbidden_hex:ender_return_to_respawn";
    private static final String MESSAGE = "ritual.forbidden_hex.run.";
    private static final BlockPos LOCAL_CORE = new BlockPos(12, 3, 12);

    private RitualTravelAcceptanceGameTests() {}

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void priceUsesHorizontalDistanceAndIncludesBoundary(GameTestHelper helper) {
        Vec3 origin = new Vec3(-500.5, -60, -900.5);
        price(helper, origin, origin.add(-127, 220, 0), 128, 1);
        price(helper, origin, origin.add(-128, -100, 0), 128, 1);
        price(helper, origin, origin.add(-129, 0, 0), 128, 2);
        price(helper, origin, origin.add(-90, 300, -90), 128, 1);
        price(helper, origin, origin.add(-91, -100, -91), 128, 2);
        price(helper, origin, origin.add(-40_000, 0, -40_000), 128, 2);
        price(helper, new Vec3(-29_000_000, 0, -29_000_000),
                new Vec3(29_000_000, 0, 29_000_000), 128, 2);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void firstAndSecondStageWaitForTheMissingHalfUnit(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.stockRecall();
            f.energy(21);
            f.start(true);
            f.balance = 3;
            f.step(1);
            f.progress(0, 0, false, 0);
            f.check(f.balance == 3 && f.items(Items.ENDER_PEARL) == 2, "First-stage shortfall changed the balance or pearls");
            f.check(f.run().holding(RitualRun.Hold.NO_ENERGY), "First-stage shortfall did not hold");
            f.balance = 40;
            f.step(1);
            f.progress(0, 0, false, 0);
            f.step(10);
            f.progress(1, 0, false, 40);
            f.check(f.balance == 0 && f.items(Items.ENDER_PEARL) == 0, "First stage did not debit 40 half units and two pearls");
            f.balance = 5;
            f.step(1);
            f.progress(1, 0, false, 40);
            f.check(f.balance == 5 && f.items(Items.CHORUS_FRUIT) == 2, "Stage change swallowed fruit before a full debit");
            f.balance = 6;
            f.step(2);
            f.progress(1, 1, true, 46);
            f.check(f.balance == 0 && f.items(Items.CHORUS_FRUIT) == 0, "Second stage did not debit six half units exactly once");
            f.check(f.pedestal(0).offering().getTag().equals(f.originalPact.getTag()), "Pact changed while feeding either stage");
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void recallMovesOnlyItsCowAndDebitsOnlyTheOrigin(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.stockRecall();
            SourceAltarBlockEntity origin = f.altar(new BlockPos(2, 3, 2), 150);
            SourceAltarBlockEntity other = f.altar(new BlockPos(2, 3, 23), 150);
            f.check(!origin.getBlockPos().equals(other.getBlockPos()), "Expected two separate altars");
            Vec3 oldTarget = f.target.position();
            Vec3 oldOther = f.bystander.position();
            f.start(true);
            f.check(origin.energyUnits() == 150 && other.energyUnits() == 150, "Preflight debited an altar");
            f.step(10);
            f.check(origin.energyUnits() == 110 && other.energyUnits() == 150, "First-stage debit came from the wrong altar");
            f.step(10);
            f.check(f.entity.run() == null && !f.entity.hasCenter(), "Recall did not settle successfully");
            f.check(origin.energyUnits() == 50 && other.energyUnits() == 150, "Expected 100 origin half units and zero control debit");
            f.check(!f.target.position().equals(oldTarget) && f.target.distanceToSqr(Vec3.atCenterOf(f.core)) <= 19,
                    "Bound cow did not land inside the ring");
            f.check(f.bystander.position().equals(oldOther), "Unbound cow of the same type moved");
            f.check(f.level.getEntity(f.target.getUUID()) == f.target, "Recall changed the bound cow identity");
            f.check(f.pedestal(0).offering().getTag().equals(f.originalPact.getTag()), "Successful recall changed the pact");
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void credentialsRejectMissingInvalidForeignAndDuplicatePacts(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.energy(200);
            f.put(1, Items.ENDER_PEARL);
            f.put(3, Items.CHORUS_FRUIT);
            f.put(4, Items.CHORUS_FRUIT);
            var found = RitualRuntime.identify(f.level, f.core, com.example.akaishi.forbidden.ritual.data.RitualRegistry.all());
            f.check(found.match() != null && found.match().id().toString().equals(RETURN), "One pearl and early fruit should identify return");
            f.put(0, new ItemStack(RitualContent.LIFE_PACT.get()));
            f.refusal(MESSAGE + "missing_for");
            f.put(2, Items.ENDER_PEARL);
            f.refusal("message.forbidden_hex.life_pact.unbound");
            f.pedestal(0).take();
            ItemStack invalid = new ItemStack(RitualContent.LIFE_PACT.get());
            invalid.getOrCreateTag().putString("LifePact", "not a compound");
            f.put(0, invalid);
            f.refusal("message.forbidden_hex.life_pact.invalid_data");
            f.pedestal(0).take();
            f.put(0, f.pact(UUID.randomUUID(), f.target.getUUID(), "minecraft:overworld"));
            f.refusal("message.forbidden_hex.life_pact.owner_mismatch");
            f.pedestal(0).take();
            f.put(0, f.pact(f.actor.getUUID(), f.target.getUUID(), "minecraft:the_nether"));
            f.refusal("message.forbidden_hex.life_pact.wrong_dimension");
            f.pedestal(0).take();
            f.put(0, f.pact(f.actor.getUUID(), UUID.randomUUID(), "minecraft:overworld"));
            f.refusal("message.forbidden_hex.life_pact.target_unloaded");
            f.pedestal(0).take();
            f.put(0, f.originalPact);
            f.put(5, f.originalPact);
            f.refusal(MESSAGE + "travel_pact_conflict");
            f.check(f.entity.run() == null && f.entity.hasCenter() && f.balance == 200
                    && f.items(Items.ENDER_PEARL) == 2 && f.items(Items.CHORUS_FRUIT) == 2,
                    "Refusals changed the altar, energy or offerings");
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void swappedPactAndCrossedDistanceTierAbortWithoutMovement(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.stockRecall();
            f.energy(200);
            f.start(true);
            f.step(1);
            Vec3 first = f.target.position();
            Vec3 other = f.bystander.position();
            f.pedestal(0).take();
            f.put(0, f.pact(f.actor.getUUID(), f.bystander.getUUID(), "minecraft:overworld"));
            f.step(1);
            f.check(f.entity.run() == null && f.entity.hasCenter() && f.balance == 196,
                    "Replaced pact did not abort before another debit");
            f.check(f.target.position().equals(first) && f.bystander.position().equals(other), "Replaced pact moved a cow");

            f.pedestal(0).take();
            f.put(0, f.originalPact);
            f.put(1, Items.ENDER_PEARL);
            f.put(2, Items.ENDER_PEARL);
            Vec3 near = Vec3.atBottomCenterOf(f.core.offset(128, 0, 0));
            Vec3 far = near.add(1, 0, 0);
            f.level.getChunkAt(BlockPos.containing(far));
            f.target.moveTo(near.x, near.y, near.z);
            f.start(true);
            f.check(f.runTag().getCompound("Travel").getInt("Multiplier") == 1, "Live target at exactly 128 was not near");
            f.target.moveTo(far.x, far.y, far.z);
            f.step(1);
            f.check(f.entity.run() == null && f.entity.hasCenter() && f.balance == 196
                            && f.items(Items.ENDER_PEARL) == 2 && f.target.position().equals(far),
                    "Crossing the price tier should stop an unpaid run with all offerings intact");
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void blockedLandingAndForgeCancellationKeepTargetAndCenter(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.stockRecall();
            f.energy(200);
            for (BlockPos pos : BlockPos.betweenClosed(f.core.offset(-3, -1, -3), f.core.offset(3, -1, 3))) {
                f.level.setBlockAndUpdate(pos, Blocks.MAGMA_BLOCK.defaultBlockState());
            }
            f.refusal(MESSAGE + "travel_no_landing");
            f.check(f.balance == 200 && f.items(Items.ENDER_PEARL) == 2, "Unsafe preflight debited an offering or energy");
            for (BlockPos pos : BlockPos.betweenClosed(f.core.offset(-3, -1, -3), f.core.offset(3, -1, 3))) {
                f.level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            }
            f.start(true);
            Vec3 old = f.target.position();
            int[] calls = {0};
            Consumer<EntityTeleportEvent.EnderEntity> cancel = event -> {
                if (event.getEntity() == f.target) {
                    calls[0]++;
                    event.setCanceled(true);
                }
            };
            MinecraftForge.EVENT_BUS.addListener(cancel);
            try {
                f.step(21);
            } finally {
                MinecraftForge.EVENT_BUS.unregister(cancel);
            }
            f.check(calls[0] == 1 && f.target.position().equals(old), "Forge cancellation was ignored or was invoked twice");
            f.check(f.entity.run() == null && f.entity.hasCenter() && f.balance == 100,
                    "Cancelled settlement should keep center and leave completed stage debits intact");
            f.check(f.pedestal(0).offering().getTag().equals(f.originalPact.getTag()), "Cancellation consumed the pact");
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void failedRollKeepsCenterAndDebitsConfiguredSan(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.stockRecall();
            f.energy(200);
            Vec3 old = f.target.position();
            f.start(false);
            CompoundTag ledger = f.runTag();
            f.check(!ledger.getBoolean("Succeeds") && ledger.getInt("SanLoss") == 4, "Wrong locked roll or SAN");
            f.step(21);
            f.check(f.entity.run() == null && f.entity.hasCenter() && f.target.position().equals(old), "Failed roll moved cow or used center");
            f.check(Math.abs(SanityServices.get().getSan(f.actor) - 46) < 0.01, "Recall failure did not debit four SAN");
            f.check(f.pedestal(0).offering().getTag().equals(f.originalPact.getTag()), "Failed roll consumed the pact");
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void restoredRunWaitsForOriginalInitiator(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.stockRecall();
            f.energy(200);
            f.start(true);
            f.step(3);
            CompoundTag saved = f.entity.saveWithoutMetadata();
            CompoundTag prior = saved.getCompound("Run");
            f.entity.load(saved);
            f.check(f.runTag().equals(prior), "NBT round trip changed the initial roll, rates, target, or stage");
            f.step(1);
            f.check(f.entity.run() != null, "Restored in-flight run was discarded on first tick before initiator could rejoin");
            f.progress(0, 3, true, 12);
            f.check(f.balance == 188 && f.entity.hasCenter(), "Offline hold unexpectedly spent energy or used center");
        }
        helper.succeed();
    }

    private static void price(GameTestHelper helper, Vec3 origin, Vec3 target, int threshold, int expected) {
        helper.assertTrue(RitualTravel.multiplier(origin, target, threshold) == expected,
                "Unexpected price at " + origin + " -> " + target);
    }


    @GameTest(template = TEMPLATE, batch = BATCH_B)
    public static void featherBlankPactCanBindToItsOwner(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.stockFeather(true);
            var read = LifePact.read(f.pedestal(0).offering());
            f.check(read.status() == LifePact.Status.OK && read.identity().ownerId().equals(f.actor.getUUID())
                    && read.identity().targetId().equals(f.actor.getUUID()),
                    "Sneak-use of a blank pact did not sign the actor's own identity");
        }
        helper.succeed();
    }


    @GameTest(template = TEMPLATE, batch = BATCH_B)
    public static void followMovesOnlyItsLockedCowToTheLatestAnchor(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.stockFollow();
            f.energy(130);
            Vec3 start = f.target.position();
            f.open("ender_follow_bond", true);
            f.check(f.runTag().getCompound("Travel").getUUID("Target").equals(f.target.getUUID()),
                    "Follow locked the anchor rather than the selected subject");
            f.moveCow(f.bystander, -3, -3);
            Vec3 other = f.bystander.position();
            f.moveCow(f.anchor, -6, 0);
            Vec3 destination = f.anchor.position();
            f.step(25);
            f.check(f.entity.run() == null && !f.entity.hasCenter() && f.balance == 0,
                    "Follow did not settle from 130 origin half units");
            f.check(!f.target.position().equals(start) && f.target.distanceToSqr(destination) <= 9,
                    "Locked cow did not follow the latest anchor feet");
            f.check(f.bystander.position().equals(other) && f.anchor.position().equals(destination),
                    "Follow moved an unselected cow or its anchor");
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH_B)
    public static void followRefusesReplacementSubject(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.stockFollow();
            f.energy(130);
            f.open("ender_follow_bond", true);
            f.moveCow(f.target, 7, 0);
            f.moveCow(f.bystander, -3, -3);
            Vec3 replacement = f.bystander.position();
            Vec3 old = f.target.position();
            f.step(1);
            f.check(f.entity.run() == null && f.entity.hasCenter() && f.balance == 130,
                    "A changed subject did not abort before the first debit");
            f.check(f.target.position().equals(old) && f.bystander.position().equals(replacement),
                    "Locked subject or replacement moved");
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH_B)
    public static void followLeavesOfferingsAtHalfUnitShortfalls(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.stockFollow();
            f.energy(130);
            f.open("ender_follow_bond", true);
            f.balance = 3;
            f.step(1);
            f.progress(0, 0, false, 0);
            f.check(f.balance == 3 && f.items(Items.ENDER_PEARL) == 2,
                    "Follow consumed first offerings before the entire debit");
            f.balance = 40;
            f.step(11);
            f.progress(1, 0, false, 40);
            f.balance = 5;
            f.step(1);
            f.progress(1, 0, false, 40);
            f.check(f.balance == 5 && f.items(Items.CHORUS_FRUIT) == 4,
                    "Follow consumed the second offerings before the entire debit");
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH_B)
    public static void threePearlSwapDoesNotFallThroughToRecall(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.stockRecall();
            f.energy(200);
            f.put(5, Items.ENDER_PEARL);
            f.refusal("message.forbidden_hex.codex.unlock_required");
            f.put(6, Items.ENDER_PEARL);
            f.refusal("message.forbidden_hex.codex.unlock_required");
            f.check(f.entity.run() == null && f.balance == 200 && f.items(Items.ENDER_PEARL) == 4,
                    "Locked swap fell through to recall or consumed offerings");
            f.pedestal(6).take();
            SanityServiceImpl.state(f.actor).markCodexUnlock("forbidden_hex:codex/ender_swap");
            f.refusal(MESSAGE + "missing_for");
            f.put(6, Items.ENDER_PEARL);
            var found = RitualRuntime.identify(f.level, f.core,
                    com.example.akaishi.forbidden.ritual.data.RitualRegistry.all());
            f.check(found.match() != null && found.match().id().toString().equals("forbidden_hex:ender_swap"),
                    "Four pearls and a pact did not select E1 with chorus fruit preloaded");
            f.pedestal(0).take();
            f.put(0, new ItemStack(RitualContent.LIFE_PACT.get()));
            f.refusal("message.forbidden_hex.life_pact.unbound");
            f.check(f.balance == 200 && f.entity.hasCenter() && f.entity.run() == null,
                    "An invalid swap pact mutated the run or balance");
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH_B)
    public static void swapProtectionCanVetoAtInitiator(GameTestHelper helper) {
        verifySwapVeto(helper, true);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH_B)
    public static void swapProtectionCanVetoAtTarget(GameTestHelper helper) {
        verifySwapVeto(helper, false);
        helper.succeed();
    }

    private static void verifySwapVeto(GameTestHelper helper, boolean vetoInitiator) {
        try (Fixture f = new Fixture(helper)) {
            f.actor.moveTo(f.core.getX() + 2.5, f.core.getY(), f.core.getZ() + 0.5);
            f.put(0, f.originalPact);
            for (int i = 1; i <= 4; i++) f.put(i, Items.ENDER_PEARL);
            f.energy(60);
            f.open("ender_swap", true);
            Vec3 first = f.actor.position();
            Vec3 second = f.target.position();
            int[] events = {0};
            Consumer<EntityTeleportEvent.EnderEntity> deny = event -> {
                if (event.getEntity() == f.target || event.getEntity() == f.actor) {
                    events[0]++;
                    if (event.getEntity() == (vetoInitiator ? f.actor : f.target)) event.setCanceled(true);
                }
            };
            MinecraftForge.EVENT_BUS.addListener(deny);
            try {
                f.step(10);
                f.check(events[0] == (vetoInitiator ? 2 : 1), "Expected protection event at the selected end");
                f.check(f.actor.position().equals(first) && f.target.position().equals(second)
                        && f.entity.hasCenter() && f.entity.run() == null, "Swap veto moved an endpoint or spent the center");
            } finally {
                MinecraftForge.EVENT_BUS.unregister(deny);
            }
        }
    }

    @GameTest(template = TEMPLATE, batch = BATCH_B)
    public static void featherPreservesLongerSlowFall(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.stockFeather(false);
            var slow = net.minecraft.world.effect.MobEffects.SLOW_FALLING;
            var marker = com.example.akaishi.forbidden.effect.AkaishiForbiddenEffects.RITUAL_FEATHER.get();
            f.target.addEffect(new net.minecraft.world.effect.MobEffectInstance(slow, 7200, 1));
            f.energy(40);
            f.open("ender_mutation_feather", true);
            f.step(10);
            var appearance = f.target.getEffect(marker);
            var prior = f.target.getEffect(slow);
            f.check(appearance != null && appearance.getDuration() == 6000,
                    "Successful E5 did not grant the 300-second marker");
            f.check(prior != null && prior.getDuration() == 7200 && prior.getAmplifier() == 1,
                    "E5 replaced independent stronger, longer Slow Falling");
            f.target.removeEffect(marker);
            f.check(f.target.getEffect(slow) == prior, "Marker removal purged independent Slow Falling");
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH_B)
    public static void featherFailureLeavesCenterAndEffectsUnchanged(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.stockFeather(false);
            var slow = net.minecraft.world.effect.MobEffects.SLOW_FALLING;
            var marker = com.example.akaishi.forbidden.effect.AkaishiForbiddenEffects.RITUAL_FEATHER.get();
            f.target.addEffect(new net.minecraft.world.effect.MobEffectInstance(slow, 100, 0));
            var prior = f.target.getEffect(slow);
            f.energy(40);
            f.open("ender_mutation_feather", false);
            f.step(10);
            f.check(f.entity.run() == null && f.entity.hasCenter() && f.balance == 40 && f.items(Items.FEATHER) == 4,
                    "E5 failed-roll spent the center, first offerings or source energy");
            f.check(!f.target.hasEffect(marker) && f.target.getEffect(slow) == prior && prior.getDuration() == 100,
                    "Failed E5 modified independent effects or added the marker");
        }
        helper.succeed();
    }

    private static final class Fixture implements AutoCloseable {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos core;
        final RitualCoreBlockEntity entity;
        final ServerPlayer actor;
        final Cow target;
        final Cow bystander;
        final ItemStack originalPact;
        long balance;

        Fixture(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            core = helper.absolutePos(LOCAL_CORE);
            for (int x = 6; x <= 22; x++) {
                for (int z = 6; z <= 22; z++) helper.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
            }
            helper.setBlock(LOCAL_CORE, RitualContent.CORE.get());
            for (int[] slot : RitualLayout.CHALK) {
                helper.setBlock(LOCAL_CORE.offset(slot[0], 0, slot[1]),
                        RitualContent.chalkBlock(RitualCategory.END).defaultBlockState()
                                .setValue(RitualProperties.CATEGORY, RitualCategory.END));
            }
            for (int[] slot : RitualLayout.PEDESTALS) {
                helper.setBlock(LOCAL_CORE.offset(slot[0], 0, slot[1]), RitualContent.PEDESTAL.get());
            }
            var formation = RitualStructure.evaluate(level, core);
            check(formation != null, "Failed to discover the end structure");
            RitualStructure.apply(level, core, formation);
            check(level.getBlockState(core).getValue(RitualProperties.FORMED), "End structure did not form");
            entity = (RitualCoreBlockEntity) level.getBlockEntity(core);
            check(entity.putCenter(new ItemStack(Items.ENDER_EYE)), "Could not stock center");
            actor = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "travel-qa"));
            Vec3 atCore = Vec3.atBottomCenterOf(core.above());
            actor.moveTo(atCore.x, atCore.y, atCore.z);
            SanityServiceImpl.state(actor).markCodexUnlock("forbidden_hex:codex/ender_recall_bound");
            SanityServiceImpl.state(actor).markCodexUnlock("forbidden_hex:codex/ender_return_to_respawn");
            SanityServices.get().setSan(actor, 50);
            SanityServices.get().setProtection(actor, 0);
            target = cow(5, 4);
            bystander = cow(5, 5);
            originalPact = pact(actor.getUUID(), target.getUUID(), level.dimension().location().toString());
        }

        Cow cow(int x, int z) {
            Cow cow = EntityType.COW.create(level);
            Vec3 start = Vec3.atBottomCenterOf(core.offset(x, 0, z));
            cow.moveTo(start.x, start.y, start.z);
            cow.setNoAi(true);
            level.getChunk(cow.blockPosition());
            check(level.addFreshEntity(cow) && level.getEntity(cow.getUUID()) == cow, "Cow fixture missing from UUID index at " + start);
            return cow;
        }

        ItemStack pact(UUID owner, UUID target, String dimension) {
            ItemStack stack = new ItemStack(RitualContent.LIFE_PACT.get());
            var identity = new LifePact.Identity(UUID.randomUUID(), owner, target,
                    new ResourceLocation("minecraft", "cow"), new ResourceLocation(dimension));
            stack.getOrCreateTag().put("LifePact", identity.save());
            return stack;
        }

        RitualPedestalBlockEntity pedestal(int index) {
            int[] slot = RitualLayout.PEDESTALS.get(index);
            return (RitualPedestalBlockEntity) level.getBlockEntity(core.offset(slot[0], 0, slot[1]));
        }

        void put(int index, Item item) {
            put(index, new ItemStack(item));
        }

        void put(int index, ItemStack stack) {
            check(pedestal(index).put(stack), "Could not stock pedestal " + index);
        }

        int items(Item item) {
            int count = 0;
            for (int index = 0; index < RitualLayout.PEDESTALS.size(); index++) {
                if (pedestal(index).offering().is(item)) count++;
            }
            return count;
        }


        Cow anchor;

        void moveCow(Cow cow, int x, int z) {
            Vec3 feet = Vec3.atBottomCenterOf(core.offset(x, 0, z));
            cow.moveTo(feet.x, feet.y, feet.z);
        }

        void stockFollow() {
            entity.takeCenter();
            check(entity.putCenter(new ItemStack(Items.CHORUS_FLOWER)), "Cannot stock Follow center");
            moveCow(target, 0, 1);
            anchor = cow(7, 0);
            put(0, pact(actor.getUUID(), anchor.getUUID(), level.dimension().location().toString()));
            put(1, Items.ENDER_PEARL);
            put(2, Items.ENDER_PEARL);
            for (int index = 3; index <= 6; index++) put(index, Items.CHORUS_FRUIT);
        }

        void stockFeather(boolean bindSelf) {
            entity.takeCenter();
            check(entity.putCenter(new ItemStack(Items.PHANTOM_MEMBRANE)), "Cannot stock E5 center");
            if (bindSelf) {
                ItemStack blank = new ItemStack(RitualContent.LIFE_PACT.get());
                net.minecraft.world.InteractionHand hand = net.minecraft.world.InteractionHand.MAIN_HAND;
                actor.setItemInHand(hand, blank);
                actor.setShiftKeyDown(true);
                blank.getItem().use(level, actor, hand);
                actor.setShiftKeyDown(false);
                put(0, blank);
            } else {
                put(0, originalPact);
            }
            for (int index = 1; index <= 4; index++) put(index, Items.FEATHER);
        }

        void open(String ritual, boolean roll) {
            String id = "forbidden_hex:" + ritual;
            SanityServiceImpl.state(actor).markCodexUnlock("forbidden_hex:codex/" + ritual);
            Component refusal = RitualRuntime.begin(level, core, actor, roll);
            check(refusal == null, "Could not start " + id + ": " + refusal);
            check(run().ritualId().toString().equals(id), "Wrong rite selected in place of " + id);
        }

        void stockRecall() {
            put(0, originalPact);
            put(1, Items.ENDER_PEARL);
            put(2, Items.ENDER_PEARL);
            put(3, Items.CHORUS_FRUIT);
            put(4, Items.CHORUS_FRUIT);
        }

        void start(boolean roll) {
            Component refusal = RitualRuntime.begin(level, core, actor, roll);
            check(refusal == null, "Could not start recall: " + refusal);
            check(run().ritualId().toString().equals(RECALL), "Incorrect recipe selected");
            CompoundTag ledger = runTag();
            int multiplier = ledger.getCompound("Travel").getInt("Multiplier");
            check(Arrays.equals(ledger.getIntArray("Rates"), new int[]{2 * multiplier, 3 * multiplier})
                    && Arrays.equals(ledger.getIntArray("Durations"), new int[]{10, 10})
                    && ledger.getCompound("Travel").getUUID("Target").equals(target.getUUID()),
                    "Incorrect locked rates, durations or target");
        }

        void refusal(String key) {
            Component result = RitualRuntime.begin(level, core, actor, true);
            check(result != null && result.getContents() instanceof TranslatableContents text && text.getKey().equals(key),
                    "Expected refusal " + key + ", got " + result);
        }

        void energy(long units) {
            balance = units;
            RitualRuntime.overrideEnergyForTest(core, (world, source, halfUnits, simulate) -> {
                check(world == level && source.equals(core), "Debit from the wrong core");
                if (balance < halfUnits) return false;
                if (!simulate) balance -= halfUnits;
                return true;
            });
        }

        SourceAltarBlockEntity altar(BlockPos local, long units) {
            for (int i = 0; i < 6; i++) {
                helper.setBlock(local.offset(i % 3, 0, i / 3), SourceAltarContent.SOURCE_ALTAR.get());
            }
            BlockPos pos = helper.absolutePos(local);
            SourceAltarStructure.refresh(level, pos);
            var altar = (SourceAltarBlockEntity) level.getBlockEntity(pos);
            check(altar != null, "Altar fixture missing");
            CompoundTag data = altar.saveWithoutMetadata();
            data.putLong("SourceEnergyHalfUnits", units);
            altar.load(data);
            for (int i = 0; i < 8192 && !altar.isOperational(); i++) altar.scanStep(8192);
            check(altar.isOperational(), "Altar scan did not complete");
            SourceEnergyNetwork.add(level, pos);
            return altar;
        }

        void step(int seconds) {
            for (int i = 0; i < seconds; i++) RitualRuntime.second(level, core, entity);
        }

        RitualRun run() {
            RitualRun result = entity.run();
            check(result != null, "Expected an in-flight ledger");
            return result;
        }

        CompoundTag runTag() {
            return entity.saveWithoutMetadata().getCompound("Run");
        }

        void progress(int stage, int second, boolean fed, long paid) {
            check(run().stage() == stage && run().second() == second && run().stageFed() == fed
                            && run().paidHalfUnits() == paid,
                    "Unexpected progress (stage=" + stage + ", second=" + second + ", fed=" + fed
                            + ", paid half units=" + paid + "): " + runTag());
        }

        void check(boolean condition, String message) {
            helper.assertTrue(condition, message);
        }

        @Override
        public void close() {
            RitualRuntime.overrideEnergyForTest(core, null);
            target.discard();
            bystander.discard();
            if (anchor != null) anchor.discard();
        }
    }
}
