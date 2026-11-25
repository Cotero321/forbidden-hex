package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.familiar.*;
import com.example.akaishi.forbidden.familiar.core.*;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.soul.SoulAffinity;
import com.example.akaishi.forbidden.soul.SoulContent;
import com.example.akaishi.forbidden.soul.SoulCrystalData;
import com.example.akaishi.forbidden.soul.SoulScoreLedger;
import com.example.akaishi.forbidden.soul.SoulCrystalTierRecipe;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.*;

import java.util.UUID;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class FamiliarSoulGameTests {
    private FamiliarSoulGameTests() { }
    private static class Fixture implements AutoCloseable {
        final GameTestHelper helper;
        final ServerPlayer owner;
        FamiliarEntity familiar;
        Fixture(GameTestHelper helper, FamiliarTemplateId template, SoulAffinity soul, int tier) {
            this.helper = helper;
            owner = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "soul-test"));
            owner.setGameMode(GameType.SURVIVAL);
            owner.setHealth(20);
            owner.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(7, 3, 7))));
            helper.getLevel().players().add(owner);
            familiar = create(template, soul, tier);
        }
        FamiliarEntity create(FamiliarTemplateId template, SoulAffinity soul, int tier) {
            FamiliarData data = new FamiliarData();
            data.setOwner(owner.getUUID()); data.setTemplate(template); data.setAffinity(soul.id());
            data.setResonanceTier(tier); data.setHealth(20);
            FamiliarEntity result = AkaishiForbiddenEntities.FAMILIAR.get().create(helper.getLevel());
            result.setPos(owner.position()); result.applyFamiliarData(data);
            helper.getLevel().addFreshEntity(result);
            return result;
        }
        Zombie enemy() {
            Zombie z = EntityType.ZOMBIE.create(helper.getLevel());
            z.setNoAi(true); z.setPos(owner.getX() + 2, owner.getY(), owner.getZ());
            helper.getLevel().addFreshEntity(z); return z;
        }
        public void close() {
            familiar.discard(); owner.getInventory().clearContent(); helper.getLevel().players().remove(owner);
        }
    }

    @GameTest(template = "source_altar_empty")
    public static void soulStateSurvivesRecallAndLegacyAlignment(GameTestHelper helper) {
        try (Fixture fx = new Fixture(helper, FamiliarTemplateId.CAT, SoulAffinity.WRATH, 3)) {
            FamiliarData legacy = new FamiliarData(); legacy.setAlignment(-7); legacy.setAffinity("wrath");
            CompoundTag old = legacy.save(); old.remove("ResonanceTier");
            helper.assertTrue(FamiliarData.load(old).resonanceTier() == 3, "Old strong soul was downgraded");
            old.putInt("Alignment", 0);
            helper.assertTrue(FamiliarData.load(old).resonanceTier() == 1, "Old zero strength did not remain usable");
            fx.familiar.soulState().claim("wrath:rage", FamiliarSoulBudget.now(fx.familiar), 240);
            fx.familiar.soulState().chargeHunger(.8);
            FamiliarData saved = FamiliarData.load(fx.familiar.toFamiliarData().save());
            FamiliarEntity recalled = fx.create(FamiliarTemplateId.CAT, SoulAffinity.WRATH, 1);
            recalled.applyFamiliarData(saved);
            helper.assertTrue(recalled.resonanceTier() == 3 && !recalled.soulState().ready("wrath:rage", FamiliarSoulBudget.now(recalled)), "Recall reset resonance/cooldown");
            helper.assertTrue(recalled.soulState().chargeHunger(.8) == 1, "Recall discarded fractional hunger debt");
            recalled.discard(); helper.succeed();
        }
    }

    @GameTest(template = "source_altar_empty")
    public static void crystalFusionOnlyAcceptsMatchingFormedSameTierSouls(GameTestHelper helper) {
        var grid = new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override public net.minecraft.world.item.ItemStack quickMoveStack(Player player, int slot) { return net.minecraft.world.item.ItemStack.EMPTY; }
            @Override public boolean stillValid(Player player) { return true; }
        }, 3, 3);
        SoulCrystalTierRecipe recipe = (SoulCrystalTierRecipe) helper.getLevel().getRecipeManager()
                .byKey(new net.minecraft.resources.ResourceLocation("forbidden_hex", "soul_crystal_tier")).orElseThrow();
        var a = crystal(SoulAffinity.WRATH, 1, false);
        var b = crystal(SoulAffinity.WRATH, 1, false);
        grid.setItem(0, a); grid.setItem(8, b);
        helper.assertTrue(recipe.matches(grid, helper.getLevel()), "Matching tier-I crystals were rejected");
        var tier2 = recipe.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(SoulCrystalData.read(tier2.getTag()).resonanceTier() == 2
                && SoulCrystalData.read(tier2.getTag()).affinity() == SoulAffinity.WRATH, "Fusion did not preserve affinity and advance tier");
        var scoredA = crystal(SoulAffinity.WRATH, 1, false);
        var scoredB = crystal(SoulAffinity.WRATH, 1, false);
        var scoreA = new SoulScoreLedger(); scoreA.set(SoulAffinity.WRATH, 7); scoreA.set(SoulAffinity.PRIDE, 2);
        var scoreB = new SoulScoreLedger(); scoreB.set(SoulAffinity.WRATH, 5); scoreB.set(SoulAffinity.PRIDE, 9);
        SoulCrystalData.write(scoredA.getOrCreateTag(), new SoulCrystalData.Data(5, 1, SoulAffinity.WRATH, scoreA, false, false));
        SoulCrystalData.write(scoredB.getOrCreateTag(), new SoulCrystalData.Data(6, 1, SoulAffinity.WRATH, scoreB, false, false));
        grid.setItem(0, scoredA); grid.setItem(8, scoredB);
        var forward = recipe.assemble(grid, helper.getLevel().registryAccess());
        grid.setItem(0, scoredB); grid.setItem(8, scoredA);
        var reversed = recipe.assemble(grid, helper.getLevel().registryAccess());
        var forwardData = SoulCrystalData.read(forward.getTag());
        var reversedData = SoulCrystalData.read(reversed.getTag());
        helper.assertTrue(forwardData.alignment() == 7 && reversedData.alignment() == 7
                && forwardData.scores().score(SoulAffinity.WRATH) == 12
                && forwardData.scores().score(SoulAffinity.PRIDE) == 11
                && forwardData.scores().asMap().equals(reversedData.scores().asMap()),
                "Fusion lost score totals, exceeded alignment bounds, or depended on input order");
        grid.setItem(0, crystal(SoulAffinity.WRATH, 2, false)); grid.setItem(8, crystal(SoulAffinity.WRATH, 2, false));
        var tier3 = recipe.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(recipe.matches(grid, helper.getLevel()) && SoulCrystalData.read(tier3.getTag()).resonanceTier() == 3,
                "Matching tier-II crystals did not produce tier III");
        grid.setItem(8, crystal(SoulAffinity.PRIDE, 2, false));
        helper.assertTrue(!recipe.matches(grid, helper.getLevel()), "Different affinities fused");
        grid.setItem(0, crystal(SoulAffinity.WRATH, 1, false)); grid.setItem(8, crystal(SoulAffinity.WRATH, 2, false));
        helper.assertTrue(!recipe.matches(grid, helper.getLevel()), "Different tiers fused");
        grid.setItem(0, crystal(SoulAffinity.WRATH, 1, true)); grid.setItem(8, crystal(SoulAffinity.WRATH, 1, false));
        helper.assertTrue(!recipe.matches(grid, helper.getLevel()), "Neutralized crystal fused");
        grid.setItem(0, new net.minecraft.world.item.ItemStack(SoulContent.SOUL_CRYSTAL.get()));
        helper.assertTrue(!recipe.matches(grid, helper.getLevel()), "Unformed crystal fused");
        helper.succeed();
    }

    private static net.minecraft.world.item.ItemStack crystal(SoulAffinity affinity, int tier, boolean neutralized) {
        var stack = new net.minecraft.world.item.ItemStack(SoulContent.SOUL_CRYSTAL.get());
        var scores = new SoulScoreLedger(); scores.set(affinity, 1);
        SoulCrystalData.write(stack.getOrCreateTag(), new SoulCrystalData.Data(0, tier, affinity, scores, neutralized, false));
        return stack;
    }

    @GameTest(template = "source_altar_empty")
    public static void healingShieldOnlyUsesAdmittedHealingOverflow(GameTestHelper helper) {
        helper.assertTrue(FamiliarSoulBudget.admittedOverflow(4, 1, 1) == 3,
                "Full admitted healing did not expose true overflow");
        helper.assertTrue(FamiliarSoulBudget.admittedOverflow(4, 1, 0.5F) == 0,
                "Rejected or reduced healing was converted into shield");
        helper.assertTrue(FamiliarSoulBudget.admittedOverflow(0, 4, 0) == 0,
                "Exhausted rolling budget generated overflow");
        helper.assertTrue(FamiliarSoulBudget.admittedOverflow(4, 0, 0) == 4,
                "A fully healed target did not count the admitted request as overflow");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void fractionalAttackSpeedAndHungerActuallyChangeBehavior(GameTestHelper helper) {
        FamiliarSoulState state = new FamiliarSoulState();
        int paid = 0, attacks = 0;
        for (int i = 0; i < 5; i++) paid += state.chargeHunger(.8);
        for (int i = 0; i < 1000; i++) if (state.attackReady(8 / 1.08)) attacks++;
        helper.assertTrue(paid == 4, "20 percent hunger saving was rounded away");
        helper.assertTrue(attacks == 135, "8 percent speed did not change real attack opportunities");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void soulNeverOverridesFollowOrAttacksNeutralAnimals(GameTestHelper helper) {
        try (Fixture fx = new Fixture(helper, FamiliarTemplateId.WOLF, SoulAffinity.WRATH, 3)) {
            Zombie enemy = fx.enemy();
            Cow cow = EntityType.COW.create(helper.getLevel()); cow.setPos(fx.owner.position());
            helper.getLevel().addFreshEntity(cow);
            FamiliarBehaviorService.tick(fx.familiar);
            helper.assertTrue(fx.familiar.getTarget() == null && fx.familiar.mode() == FamiliarMode.FOLLOW, "Soul overrode explicit follow mode");
            helper.assertTrue(!FamiliarSoulAbilityService.isEnemy(fx.familiar, cow), "Uninvolved cow became a soul target");
            helper.assertTrue(FamiliarSoulAbilityService.isEnemy(fx.familiar, enemy), "Hostile enemy was excluded");
            enemy.discard(); cow.discard(); helper.succeed();
        }
    }

    @GameTest(template = "source_altar_empty")
    public static void guardRejectsTamedAttackersAndStillTargetsHostiles(GameTestHelper helper) {
        try (Fixture fixture = new Fixture(helper, FamiliarTemplateId.WOLF, SoulAffinity.WRATH, 3)) {
            var pet = EntityType.WOLF.create(helper.getLevel());
            Zombie enemy = fixture.enemy();
            try {
                pet.setTame(true);
                pet.setOwnerUUID(UUID.randomUUID());
                pet.setPos(fixture.owner.position());
                fixture.familiar.setMode(FamiliarMode.GUARD);
                fixture.owner.setLastHurtByMob(pet);
                fixture.familiar.tickCount = 1;
                FamiliarBehaviorService.tick(fixture.familiar);
                helper.assertTrue(fixture.familiar.getTarget() == null, "Guard selected a tamed animal");

                fixture.owner.setLastHurtByMob(enemy);
                fixture.familiar.tickCount = 6;
                FamiliarBehaviorService.tick(fixture.familiar);
                helper.assertTrue(fixture.familiar.getTarget() == enemy, "Guard failed to defend against a hostile mob");
                helper.succeed();
            } finally {
                enemy.discard();
                pet.discard();
            }
        }
    }

    @GameTest(template = "source_altar_empty")
    public static void allPersonalitiesAreSafeForEveryTemplateAndKeepZeroAttack(GameTestHelper helper) {
        try (Fixture fx = new Fixture(helper, FamiliarTemplateId.PARROT, SoulAffinity.PRIDE, 3)) {
            Zombie enemy = fx.enemy();
            int combinations = 0;
            for (FamiliarTemplateId template : FamiliarTemplateId.values()) {
                if (!template.isConfigured()) continue;
                for (SoulAffinity soul : SoulAffinity.values()) {
                    FamiliarEntity f = fx.create(template, soul, 3);
                    FamiliarSoulAbilityService.tick(f);
                    double multiplier = FamiliarSoulAbilityService.attackDamageMultiplier(f, enemy);
                    helper.assertTrue(Double.isFinite(multiplier) && multiplier >= 1 && multiplier <= 1.12, "Invalid attack bonus");
                    if (template == FamiliarTemplateId.PARROT) helper.assertTrue(f.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) == 0, "Soul fabricated parrot attack");
                    f.discard(); combinations++;
                }
            }
            helper.assertTrue(combinations == 84, "Template/personality coverage incomplete");
            enemy.discard(); helper.succeed();
        }
    }

    @GameTest(template = "source_altar_empty")
    public static void crossGroupEchoIsPreservedButCannotGrantEffects(GameTestHelper helper) {
        try (Fixture fx = new Fixture(helper, FamiliarTemplateId.WOLF, SoulAffinity.PRIDE, 3)) {
            FamiliarData saved = fx.familiar.toFamiliarData(); saved.setSecondAffinity("chastity");
            fx.familiar.applyFamiliarData(saved);
            helper.assertTrue(FamiliarSoulAbilityService.durationReduction(fx.familiar) == 0
                    && fx.familiar.toFamiliarData().secondAffinity().equals("chastity"), "Cross-group soul was applied or silently destroyed");
            saved.setSecondAffinity("sloth"); fx.familiar.applyFamiliarData(saved);
            helper.assertTrue(FamiliarSoulAbilityService.hungerMultiplier(fx.familiar, true) < 1, "Legal same-group echo did not work");
            helper.succeed();
        }
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 250)
    public static void rollingHealAndShieldBudgetsDoNotMultiplyOrRefresh(GameTestHelper helper) {
        Fixture fx = new Fixture(helper, FamiliarTemplateId.WOLF, SoulAffinity.KINDNESS, 3);
        fx.owner.setHealth(1);
        float first = FamiliarSoulBudget.heal(fx.owner, 4), second = FamiliarSoulBudget.heal(fx.owner, 4);
        helper.assertTrue(first + second == 6 && FamiliarSoulBudget.heal(fx.owner, 1) == 0, "Sources bypassed rolling healing cap");
        FamiliarSoulBudget.shield(fx.owner, 4); FamiliarSoulBudget.shield(fx.owner, 4);
        helper.assertTrue(FamiliarSoulBudget.shieldAmount(fx.owner) == 4, "Identical shield grants stacked");
        helper.runAfterDelay(119, () -> FamiliarSoulBudget.shield(fx.owner, 4));
        helper.runAfterDelay(122, () -> helper.assertTrue(FamiliarSoulBudget.shieldAmount(fx.owner) == 0, "Repeated grant extended old shield"));
        helper.runAfterDelay(202, () -> {
            try {
                helper.assertTrue(FamiliarSoulBudget.heal(fx.owner, 2) == 2, "Rolling heal quota never expired"); helper.succeed();
            } finally { fx.close(); }
        });
    }

    @GameTest(template = "source_altar_empty")
    public static void gluttonyHasCooldownAndDoesNotStealEnemyBuffs(GameTestHelper helper) {
        try (Fixture fx = new Fixture(helper, FamiliarTemplateId.CAT, SoulAffinity.GLUTTONY, 3)) {
            Zombie enemy = fx.enemy(); fx.familiar.setHealth(5);
            FamiliarSoulAbilityService.onSuccessfulAttack(fx.familiar, enemy, 1);
            float once = fx.familiar.getHealth();
            FamiliarSoulAbilityService.onSuccessfulAttack(fx.familiar, enemy, 1);
            helper.assertTrue(once == 9 && fx.familiar.getHealth() == once, "Fast attacks bypassed gluttony cooldown");
            FamiliarData envy = fx.familiar.toFamiliarData(); envy.setAffinity("envy"); fx.familiar.applyFamiliarData(envy);
            enemy.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 500));
            FamiliarSoulAbilityService.onSuccessfulAttack(fx.familiar, enemy, 1);
            helper.assertTrue(enemy.hasEffect(MobEffects.DAMAGE_BOOST) && !fx.owner.hasEffect(MobEffects.DAMAGE_BOOST), "Envy retained unlimited buff stealing");
            enemy.discard(); helper.succeed();
        }
    }

    @GameTest(template = "source_altar_empty")
    public static void lustOnlyControlsActualEnemyAndSharesTargetCooldown(GameTestHelper helper) {
        try (Fixture fx = new Fixture(helper, FamiliarTemplateId.WOLF, SoulAffinity.LUST, 3)) {
            Cow cow = EntityType.COW.create(helper.getLevel()); cow.setPos(fx.familiar.position());
            helper.getLevel().addFreshEntity(cow);
            FamiliarSoulAbilityService.onSuccessfulAttack(fx.familiar, cow, 1);
            FamiliarSoulAbilityService.tickBuffs(cow);
            helper.assertTrue(cow.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).getModifiers().isEmpty(), "Lust affected neutral animal");
            Zombie enemy = fx.enemy();
            FamiliarSoulAbilityService.onSuccessfulAttack(fx.familiar, enemy, 1);
            FamiliarSoulAbilityService.tickBuffs(enemy);
            helper.assertTrue(enemy.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) < enemy.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).getBaseValue(), "Enemy was not slowed");
            helper.assertTrue(!FamiliarSoulBudget.claim(enemy, "control", 240), "Different source could immediately reapply control");
            cow.discard(); enemy.discard(); helper.succeed();
        }
    }

    @GameTest(template = "source_altar_empty")
    public static void parrotCanProtectOwnerWithoutAttackOrExistingSpells(GameTestHelper helper) {
        try (Fixture fx = new Fixture(helper, FamiliarTemplateId.PARROT, SoulAffinity.HUMILITY, 3)) {
            Zombie enemy = fx.enemy(); fx.owner.setHealth(4);
            double reduction = FamiliarSoulAbilityService.reduction(fx.owner, enemy);
            helper.assertTrue(Math.abs(reduction - .20) < 1E-8, "Parrot could not protect owner");
            helper.assertTrue(FamiliarSoulAbilityService.reduction(fx.owner, enemy) == 0, "Humility did not consume shared cooldown");
            fx.familiar.setPos(fx.owner.getX() + 20, fx.owner.getY(), fx.owner.getZ());
            helper.assertTrue(FamiliarSoulAbilityService.nearby(fx.owner).isEmpty(), "Remote familiar granted owner support");
            enemy.discard(); helper.succeed();
        }
    }

    @GameTest(template = "source_altar_empty")
    public static void failedOrManuallyDroppedLootCannotAwardGreedShield(GameTestHelper helper) {
        try (Fixture fx = new Fixture(helper, FamiliarTemplateId.PARROT, SoulAffinity.GREED, 3)) {
            ItemEntity item = new ItemEntity(helper.getLevel(), fx.owner.getX(), fx.owner.getY(), fx.owner.getZ(), new net.minecraft.world.item.ItemStack(Items.ROTTEN_FLESH));
            FamiliarSoulAbilityService.pickup(fx.owner, item);
            helper.assertTrue(FamiliarSoulBudget.shieldAmount(fx.familiar) == 0, "Manual drop granted loot shield");
            item.getPersistentData().putUUID(FamiliarSoulAbilityService.DROP_OWNER, fx.owner.getUUID());
            FamiliarSoulAbilityService.pickup(fx.owner, item);
            helper.assertTrue(FamiliarSoulBudget.shieldAmount(fx.familiar) == 4, "Eligible battle loot did not grant shield");
            item.discard(); helper.succeed();
        }
    }
}
