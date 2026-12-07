package com.example.akaishi.forbidden.forge.ritual;

import com.example.akaishi.forbidden.ritual.RitualCategory;
import com.example.akaishi.forbidden.ritual.RitualContent;
import com.example.akaishi.forbidden.ritual.RitualCoreBlockEntity;
import com.example.akaishi.forbidden.ritual.RitualLayout;
import com.example.akaishi.forbidden.ritual.RitualPedestalBlockEntity;
import com.example.akaishi.forbidden.ritual.RitualProperties;
import com.example.akaishi.forbidden.ritual.RitualRuntime;
import com.example.akaishi.forbidden.ritual.RitualStructure;
import com.example.akaishi.forbidden.ritual.data.RitualRegistry;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import net.minecraft.network.chat.contents.TranslatableContents;
import com.example.akaishi.forbidden.ritual.RitualDonorClaims;
import com.example.akaishi.forbidden.ritual.pact.RitualBoundWound;
import com.example.akaishi.forbidden.ritual.pact.RitualInfernalEmpower;
import com.example.akaishi.forbidden.ritual.pact.RitualLifeDrain;
import com.example.akaishi.forbidden.ritual.pact.RitualWitheringCurse;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.function.Consumer;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class RitualInfernalAcceptanceGameTests {
    private static final BlockPos LOCAL_CORE = new BlockPos(12, 3, 12);
    private static final String BATCH = "ritual_infernal_acceptance";
    private static final String TEMPLATE = "source_altar_empty";

    private RitualInfernalAcceptanceGameTests() {}

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void lifeDrainUsesActualHpAndRetainsOneHp(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.actor.setHealth(18f);
            f.target.setHealth(1.5f);
            var plan = RitualLifeDrain.plan(f.level, f.core, f.actor, f.target.getUUID(), 6, 2, 10f, target -> true);
            helper.assertTrue(plan.status() == RitualLifeDrain.Status.READY && plan.hp() == 0.5f, "Wrong donor floor");
            var claim = RitualDonorClaims.tryClaim(f.target);
            helper.assertTrue(claim != null, "Cannot claim an eligible donor");
            var result = RitualLifeDrain.transfer(f.actor, f.target, plan.hp());
            helper.assertTrue(result.donorHp() == 0.5f && result.recipientHp() == 0.5f
                    && f.target.getHealth() == 1f && f.actor.getHealth() == 18.5f,
                    "Actual donor and initiator HP disagree with transfer");
            f.target.setHealth(3f);
            f.actor.setHealth(f.actor.getMaxHealth());
            var full = RitualLifeDrain.plan(f.level, f.core, f.actor, f.target.getUUID(), 6, 2, 10f, target -> true);
            helper.assertTrue(full.status() == RitualLifeDrain.Status.FULL, "Full initiator was not refused");
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void donorReservationRejectsSecondConsumerUntilTwentyTicks(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        f.actor.setHealth(15f);
        long start = f.level.getGameTime();
        var claim = RitualDonorClaims.tryClaim(f.target);
        helper.assertTrue(claim != null && RitualDonorClaims.tryClaim(f.target) == null, "Same-tick reservation was duplicated");
        var plan = RitualLifeDrain.plan(f.level, f.core, f.actor, f.target.getUUID(), 6, 2, 10f, target -> true);
        helper.assertTrue(plan.status() == RitualLifeDrain.Status.CLAIMED, "Drain ignored another consumer's reservation");
        helper.runAtTickTime(19, () -> {
            if (f.level.getGameTime() - start < 20) {
                helper.assertTrue(!RitualDonorClaims.available(f.target), "Reservation released too early");
            }
        });
        helper.runAtTickTime(21, () -> {
            try (f) {
                helper.assertTrue(f.level.getGameTime() - start >= 20, "Fixture did not advance one second");
                var second = RitualDonorClaims.tryClaim(f.target);
                helper.assertTrue(second != null, "Reservation never became available again");
                second.release();
                helper.assertTrue(RitualDonorClaims.available(f.target), "Unfunded reservation cannot be returned");
            }
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void boundWoundMirrorsActualAbsorptionAndHealth(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.target.setAbsorptionAmount(2f);
            var wound = RitualBoundWound.apply(f.level, f.actor, f.target, 16, 16, target -> true);
            helper.assertTrue(wound.targetBefore().absorption() == 2f && wound.targetAfter().absorption() == 0f,
                    "Absorption was not part of the target's readout");
            helper.assertTrue(wound.targetBefore().lostComparedWith(wound.targetAfter()) == 8f
                    && wound.appliedToInitiator() == 8f
                    && wound.initiatorBefore().lostComparedWith(wound.initiatorAfter()) == 8f,
                    "Equal wound did not mirror the eight actual HP including absorption");
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void boundWoundTargetProtectionPreventsInitiatorDamage(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            Consumer<LivingAttackEvent> shield = event -> {
                if (event.getEntity() == f.target) event.setCanceled(true);
            };
            MinecraftForge.EVENT_BUS.addListener(shield);
            try {
                var wound = RitualBoundWound.apply(f.level, f.actor, f.target, 16, 16, target -> true);
                helper.assertTrue(wound.targetBefore().equals(wound.targetAfter())
                        && wound.initiatorBefore().equals(wound.initiatorAfter()) && wound.appliedToInitiator() == 0f,
                        "Target's Forge protection still injured one side");
            } finally {
                MinecraftForge.EVENT_BUS.unregister(shield);
            }
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void boundWoundRespectsTargetTotemAndMirrorsActualLoss(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.target.setHealth(4f);
            f.target.setAbsorptionAmount(2f);
            f.target.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            var wound = RitualBoundWound.apply(f.level, f.actor, f.target, 16, 16, target -> true);
            float lost = wound.targetBefore().lostComparedWith(wound.targetAfter());
            helper.assertTrue(f.target.isAlive() && f.target.getOffhandItem().isEmpty()
                    && wound.targetAfter().health() == 1f, "Target's totem did not resolve through vanilla");
            helper.assertTrue(wound.appliedToInitiator() == lost
                    && wound.initiatorBefore().lostComparedWith(wound.initiatorAfter()) == lost,
                    "Initiator paid the estimate rather than actual post-totem loss");
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void infernalRefreshDoesNotStackAndExternalStrengthSurvivesLogout(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            var marker = effect("ritual_infernal_empower");
            helper.assertTrue(marker instanceof RitualInfernalEmpower, "Empower effect is unregistered");
            var effect = (RitualInfernalEmpower) marker;
            var attack = f.actor.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
            f.actor.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 120, 1));
            f.actor.getFoodData().setExhaustion(0f);
            helper.assertTrue(effect.refresh(f.actor), "Paid refresh could not apply");
            double once = attack.getValue();
            helper.assertTrue(effect.refresh(f.actor) && attack.getValue() == once
                    && Math.abs(f.actor.getFoodData().getExhaustionLevel() - 0.4f) < 0.01f,
                    "Two paid fields stacked the stat or exhaustion");
            RitualInfernalEmpower.logout(new net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(f.actor));
            var original = f.actor.getEffect(MobEffects.DAMAGE_BOOST);
            helper.assertTrue(!f.actor.hasEffect(effect) && original != null && original.getAmplifier() == 1,
                    "Logout retained empowerment or removed independent Strength");
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void witheringCurseChecksPermissionAndAmplifiesActualDamage(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            var effect = effect("ritual_withering_curse");
            helper.assertTrue(!RitualWitheringCurse.apply(f.level, f.actor, f.target, effect, 64, 2400, target -> false)
                    && !f.target.hasEffect(MobEffects.WITHER), "Denied curse altered the target");
            helper.assertTrue(RitualWitheringCurse.apply(f.level, f.actor, f.target, effect, 64, 2400, target -> true)
                    && f.target.getEffect(effect).getDuration() == 2400, "Authorized curse did not install the marker");
            float before = f.target.getHealth();
            f.target.hurt(f.level.damageSources().generic(), 5f);
            helper.assertTrue(Math.abs(before - f.target.getHealth() - 6f) < 0.001f, "Expected six actual HP damage");
            f.target.removeEffect(effect);
            f.target.invulnerableTime = 0;
            f.target.hurtTime = 0;
            before = f.target.getHealth();
            f.target.hurt(f.level.damageSources().generic(), 5f);
            helper.assertTrue(!RitualWitheringCurse.active(f.target), "Curse marker retained after removal");
        }
        helper.succeed();
    }


    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void boundWoundDoesNotRepeatAnInitiatorHitCancelledByForge(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            int[] notices = {0};
            Consumer<LivingAttackEvent> shield = event -> {
                if (event.getEntity() == f.actor) {
                    notices[0]++;
                    event.setCanceled(true);
                }
            };
            MinecraftForge.EVENT_BUS.addListener(shield);
            try {
                var wound = RitualBoundWound.apply(f.level, f.actor, f.target, 16, 16, target -> true);
                helper.assertTrue(notices[0] == 1 && wound.targetBefore().lostComparedWith(wound.targetAfter()) == 8f
                        && wound.initiatorBefore().equals(wound.initiatorAfter()),
                        "The initiator protection was bypassed or a cancelled hit was repeated");
            } finally {
                MinecraftForge.EVENT_BUS.unregister(shield);
            }
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void witheringCurseStopsFoodHealingButAllowsDirectHealing(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            var marker = effect("ritual_withering_curse");
            var hunger = f.actor.getFoodData();
            f.actor.setHealth(10f);
            hunger.setFoodLevel(20);
            hunger.setSaturation(10f);
            f.actor.addEffect(new MobEffectInstance(marker, 2400));
            for (int i = 0; i < 20; i++) hunger.tick(f.actor);
            helper.assertTrue(f.actor.getHealth() == 10f, "Cursed actor regenerated naturally");
            f.actor.heal(1f);
            helper.assertTrue(f.actor.getHealth() == 11f, "Curse blocked an independent heal");
            f.actor.removeEffect(marker);
            for (int i = 0; i < 20; i++) hunger.tick(f.actor);
            helper.assertTrue(f.actor.getHealth() > 11f, "Natural healing did not resume after the curse");
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void dragonCannotBeCursedOrSubjectedToEqualWound(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            var dragon = EntityType.ENDER_DRAGON.create(f.level);
            helper.assertTrue(dragon != null, "Could not create boss control");
            Vec3 feet = f.actor.position().add(3, 0, 0);
            dragon.moveTo(feet.x, feet.y, feet.z);
            float before = dragon.getHealth();
            var marker = effect("ritual_withering_curse");
            helper.assertTrue(!RitualWitheringCurse.apply(f.level, f.actor, dragon, marker, 64, 2400, target -> true)
                    && !RitualWitheringCurse.active(dragon), "Curse affected the dragon");
            var wound = RitualBoundWound.apply(f.level, f.actor, dragon, 16, 64, target -> true);
            helper.assertTrue(dragon.getHealth() == before && wound.appliedToInitiator() == 0f,
                    "Equal Wound bypassed boss immunity");
        }
        helper.succeed();
    }


    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void boundWoundWarnsLethalAndPermitsInitiatorTotem(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.actor.setHealth(3f);
            f.actor.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            var quote = RitualBoundWound.preview(f.actor, f.target, 16);
            helper.assertTrue(quote.lethal() && quote.plannedHp() == 8f && quote.initiatorAvailableHp() == 3f,
                    "A lethal predicted hit did not produce the correct preview");
            var wound = RitualBoundWound.apply(f.level, f.actor, f.target, 16, 16, target -> true);
            helper.assertTrue(wound.appliedToInitiator() == 8f && f.actor.isAlive()
                    && f.actor.getOffhandItem().isEmpty() && wound.initiatorAfter().health() == 1f,
                    "Initiator totem did not resolve once through the damage pipeline");
        }
        helper.succeed();
    }



    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void infernalSharedRoseUsesFirstOfferingsWithLaterQuartzPresent(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            f.formNether(helper, Items.WITHER_ROSE);
            f.offer(0, new ItemStack(RitualContent.LIFE_PACT.get()));
            f.offer(1, new ItemStack(Items.SOUL_SAND));
            f.offer(2, new ItemStack(Items.SOUL_SAND));
            for (int index = 3; index <= 6; index++) f.offer(index, new ItemStack(Items.QUARTZ));
            var bound = RitualRuntime.identify(f.level, f.core, RitualRegistry.all());
            helper.assertTrue(bound.match() != null && bound.match().id().getPath().equals("red_bound_equal_wound"),
                    "Later quartz prevented identifying Equal Wound");
            for (int index = 1; index <= 7; index++) f.pedestal(index).take();
            for (int index = 1; index <= 4; index++) f.offer(index, new ItemStack(Items.SOUL_SOIL));
            var curse = RitualRuntime.identify(f.level, f.core, RitualRegistry.all());
            helper.assertTrue(curse.match() != null && curse.match().id().getPath().equals("red_withering_curse"),
                    "Soul soil failed to select N7");
            f.offer(5, new ItemStack(Items.SOUL_SAND));
            var mixed = RitualRuntime.identify(f.level, f.core, RitualRegistry.all());
            helper.assertTrue(mixed.match() == null && mixed.refusal() != null,
                    "A mixed rose layout selected a destructive ritual");
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void conversionOnlyGeneralKnowledgeStopsBeforeAnyOfferingsOrHp(GameTestHelper helper) {
        try (Fixture f = new Fixture(helper)) {
            var core = f.formNether(helper, Items.GOLDEN_APPLE);
            f.offer(0, new ItemStack(Items.REDSTONE));
            f.offer(1, new ItemStack(Items.REDSTONE));
            f.offer(2, new ItemStack(Items.FERMENTED_SPIDER_EYE));
            var fake = net.minecraftforge.common.util.FakePlayerFactory.get(f.level,
                    new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "knowledge-qa"));
            fake.moveTo(f.actor.getX(), f.actor.getY(), f.actor.getZ());
            var state = SanityServiceImpl.state(fake);
            state.markCodexUnlock("forbidden_hex:codex/ritual");
            var refused = RitualRuntime.begin(f.level, f.core, fake, true);
            helper.assertTrue(refused != null && refused.getContents() instanceof TranslatableContents text
                    && text.getKey().equals("message.forbidden_hex.codex.unlock_required"),
                    "General ritual knowledge bypassed the independent conversion lock: " + refused);
            helper.assertTrue(core.run() == null && core.hasCenter() && f.pedestal(0).offering().is(Items.REDSTONE),
                    "Missing knowledge changed offerings or center");
            state.markCodexUnlock("forbidden_hex:codex/red_life_to_source");
            var unlocked = RitualRuntime.begin(f.level, f.core, fake, true);
            helper.assertTrue(unlocked == null || !(unlocked.getContents() instanceof TranslatableContents text)
                    || !text.getKey().equals("message.forbidden_hex.codex.unlock_required"),
                    "The independent knowledge key did not pass the new lock");
        }
        helper.succeed();
    }


    private static net.minecraft.world.effect.MobEffect effect(String id) {
        return net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.get(
                new net.minecraft.resources.ResourceLocation("forbidden_hex", id));
    }


    private static final class Fixture implements AutoCloseable {
        final ServerLevel level;
        final BlockPos core;
        final Player actor;
        final Cow target;

        Fixture(GameTestHelper helper) {
            level = helper.getLevel();
            core = helper.absolutePos(LOCAL_CORE);
            actor = helper.makeMockSurvivalPlayer();
            Vec3 feet = Vec3.atBottomCenterOf(core);
            actor.moveTo(feet.x, feet.y, feet.z);
            actor.setHealth(actor.getMaxHealth());
            target = EntityType.COW.create(level);
            if (target == null) throw new IllegalStateException("Could not create recipient cow");
            target.moveTo(feet.x + 1, feet.y, feet.z);
            target.setNoAi(true);
            level.getChunk(target.blockPosition());
            helper.assertTrue(level.addFreshEntity(target), "Could not add recipient cow");
        }


        RitualCoreBlockEntity formNether(GameTestHelper helper, net.minecraft.world.item.Item center) {
            BlockPos local = LOCAL_CORE;
            for (int x = -4; x <= 4; x++) {
                for (int z = -4; z <= 4; z++) {
                    helper.setBlock(local.offset(x, -1, z), net.minecraft.world.level.block.Blocks.STONE);
                }
            }
            helper.setBlock(local, RitualContent.CORE.get());
            for (int[] slot : RitualLayout.STABILIZER_SLOTS) {
                BlockPos at = local.offset(slot[0], 0, slot[1]);
                level.getChunk(helper.absolutePos(at));
                helper.setBlock(at, net.minecraft.world.level.block.Blocks.AIR);
            }
            for (int[] slot : RitualLayout.CHALK) {
                helper.setBlock(local.offset(slot[0], 0, slot[1]),
                        RitualContent.chalkBlock(RitualCategory.NETHER).defaultBlockState()
                                .setValue(RitualProperties.CATEGORY, RitualCategory.NETHER));
            }
            for (int[] slot : RitualLayout.PEDESTALS) {
                helper.setBlock(local.offset(slot[0], 0, slot[1]), RitualContent.PEDESTAL.get());
            }
            var formation = RitualStructure.evaluate(level, core);
            helper.assertTrue(formation != null, "Could not find the Nether formation");
            RitualStructure.apply(level, core, formation);
            var entity = (RitualCoreBlockEntity) level.getBlockEntity(core);
            helper.assertTrue(entity != null && entity.putCenter(new ItemStack(center)), "Could not place the center");
            return entity;
        }

        RitualPedestalBlockEntity pedestal(int index) {
            int[] offset = RitualLayout.PEDESTALS.get(index);
            return (RitualPedestalBlockEntity) level.getBlockEntity(core.offset(offset[0], 0, offset[1]));
        }

        void offer(int index, ItemStack stack) {
            if (!pedestal(index).put(stack)) throw new IllegalStateException("Could not stock pedestal " + index);
        }

        @Override
        public void close() {
            target.discard();
        }
    }
}
