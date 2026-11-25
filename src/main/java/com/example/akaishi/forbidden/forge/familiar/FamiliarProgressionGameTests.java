package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.forbidden.familiar.FamiliarContent;
import com.example.akaishi.forbidden.familiar.FamiliarBond;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.familiar.FamiliarRevival;
import com.example.akaishi.forbidden.familiar.FamiliarBehaviorService;
import com.example.akaishi.forbidden.familiar.FamiliarSoulBudget;
import com.example.akaishi.forbidden.familiar.FamiliarTemplateSkillService;
import com.example.akaishi.forbidden.familiar.core.FamiliarData;
import com.example.akaishi.forbidden.familiar.core.FamiliarMode;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.familiar.item.FamiliarContractItem;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.stats.Stats;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class FamiliarProgressionGameTests {
    private FamiliarProgressionGameTests() { }

    @GameTest(template = "source_altar_empty")
    public static void parrotEarnsOwnerKillProgressAndKeepsItOnRecall(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = owner(helper);
        FamiliarEntity parrot = null;
        try {
            ItemStack contract = contract(owner, FamiliarTemplateId.PARROT, 0, 19);
            parrot = summon(helper, owner, contract);
            float previousMax = parrot.getMaxHealth();
            parrot.setHealth(previousMax / 2);
            DamageSource source = owner.damageSources().playerAttack(owner);
            defeat(helper, EntityType.COW, owner.position().add(2, 0, 0), source);
            defeat(helper, EntityType.ZOMBIE, owner.position().add(2, 0, 0), level.damageSources().generic());
            parrot.setPos(owner.position().add(9, 0, 0));
            defeat(helper, EntityType.ZOMBIE, owner.position().add(2, 0, 0), source);
            helper.assertTrue(parrot.experience() == 19, "Passive, uncredited or distant kills gave experience");
            parrot.setPos(owner.position());
            LivingEntity victim = defeat(helper, EntityType.ZOMBIE, owner.position().add(2, 0, 0), source);
            MinecraftForge.EVENT_BUS.post(new LivingDeathEvent(victim, source));
            helper.assertTrue(parrot.levelValue() == 0 && parrot.experience() == 23, "Owner kill must give exactly four points once");
            defeat(helper, EntityType.ZOMBIE, owner.position().add(2, 0, 0), source);
            var progress = FamiliarContractItem.readData(contract);
            helper.assertTrue(parrot.levelValue() == 1 && parrot.experience() == 3 && progress.level() == 1
                    && progress.experience() == 3 && progress.active(), "Level, overflow and active contract disagree");
            helper.assertTrue(parrot.getMaxHealth() > previousMax && Math.abs(parrot.getHealth() / parrot.getMaxHealth() - 0.5F) < 0.001F,
                    "Level-up should raise max health and retain the health ratio");
            owner.setShiftKeyDown(true);
            helper.assertTrue(contract.getItem().interactLivingEntity(contract, owner, parrot, InteractionHand.MAIN_HAND).consumesAction()
                    && parrot.isRemoved(), "Normal contract recall failed");
            owner.setShiftKeyDown(false);
            parrot = summon(helper, owner, contract);
            helper.assertTrue(parrot.levelValue() == 1 && parrot.experience() == 3, "Progress was lost on re-summon");
            helper.succeed();
        } finally {
            if (parrot != null) parrot.discard();
            level.players().remove(owner);
        }
    }

    @GameTest(template = "source_altar_empty")
    public static void familiarKillReachesRevivalBoundaryAndLevelCap(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = owner(helper);
        FamiliarEntity wolf = null;
        try {
            ItemStack contract = contract(owner, FamiliarTemplateId.WOLF, 7, 102);
            wolf = summon(helper, owner, contract);
            helper.assertTrue(FamiliarRevival.quote(wolf.toFamiliarData()).tier() != FamiliarRevival.Tier.MATERIAL_ONLY,
                    "Level seven with no high tier materials started in the material-only tier");
            DamageSource source = wolf.damageSources().mobAttack(wolf);
            defeat(helper, EntityType.ZOMBIE, wolf.position().add(2, 0, 0), source);
            helper.assertTrue(wolf.levelValue() == 8 && wolf.experience() == 0
                    && FamiliarRevival.quote(wolf.toFamiliarData()).tier() == FamiliarRevival.Tier.MATERIAL_ONLY,
                    "Six points should cross level eight and select material-only revival");
            wolf.setLevelValue(9);
            wolf.setExperience(130);
            defeat(helper, EntityType.ZOMBIE, wolf.position().add(2, 0, 0), source);
            defeat(helper, EntityType.ZOMBIE, wolf.position().add(2, 0, 0), source);
            var saved = FamiliarContractItem.readData(contract);
            helper.assertTrue(wolf.levelValue() == 10 && wolf.experience() == 4 && saved.level() == 10 && saved.experience() == 4,
                    "Level cap should keep the existing remainder and stop additional awards");
            helper.succeed();
        } finally {
            if (wolf != null) wolf.discard();
            level.players().remove(owner);
        }
    }

    @GameTest(template = "source_altar_empty")
    public static void batEchoChecksTargetAndKeepsCooldownOnRecall(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = owner(helper);
        FamiliarEntity bat = null;
        LivingEntity target = null;
        BlockPos wall = null;
        try {
            ItemStack contract = contract(owner, FamiliarTemplateId.BAT, 0, 0);
            bat = summon(helper, owner, contract);
            helper.assertTrue(FamiliarTemplateSkillService.skillAmount(bat) == 5, "Level-zero Echo must deal five points");
            bat.setLevelValue(5);
            helper.assertTrue(FamiliarTemplateSkillService.skillAmount(bat) == 7.25F, "Level-five Echo stopped scaling");
            bat.setLevelValue(9);
            bat.setPos(owner.position());
            int full = bat.sourceEnergyCapacity();
            helper.assertTrue(full >= FamiliarTemplateSkillService.BAT_COST, "Old contract did not acquire template capacity");
            bat.tickCount = 1;
            FamiliarBehaviorService.tick(bat);
            int recovered = bat.sourceEnergy();
            FamiliarBehaviorService.tick(bat);
            helper.assertTrue(recovered == 6 && bat.sourceEnergy() == 6, "Recovery repeated within one world tick");
            bat.setSourceEnergy(full, full);
            target = spawn(helper, EntityType.ZOMBIE, owner.position().add(4, 0, 0));
            target.setHealth(8);
            bat.setMode(FamiliarMode.PASSIVE);
            FamiliarBehaviorService.tick(bat);
            helper.assertTrue(target.getHealth() == 8 && bat.sourceEnergy() == full, "Passive mode cast a spell");
            bat.setMode(FamiliarMode.AGGRESSIVE);
            target.setPos(owner.position().add(FamiliarTemplateSkillService.BAT_RANGE + 1, 0, 0));
            FamiliarBehaviorService.tick(bat);
            helper.assertTrue(target.getHealth() == 8 && bat.sourceEnergy() == full, "Echo hit beyond range");
            target.setPos(owner.position().add(4, 0, 0));
            wall = BlockPos.containing(bat.getEyePosition().lerp(target.getEyePosition(), 0.5));
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            FamiliarBehaviorService.tick(bat);
            helper.assertTrue(target.getHealth() == 8 && bat.sourceEnergy() == full, "Echo hit through a wall");
            level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
            target.setInvulnerable(true);
            FamiliarBehaviorService.tick(bat);
            helper.assertTrue(target.getHealth() == 8 && bat.sourceEnergy() == full
                    && FamiliarTemplateSkillService.cooldown(bat, owner) == 0, "Rejected hit cost energy or cooldown");
            target.setInvulnerable(false);
            FamiliarBehaviorService.tick(bat);
            int remaining = full - FamiliarTemplateSkillService.BAT_COST;
            helper.assertTrue(!target.isAlive() && bat.experience() == 6 && bat.sourceEnergy() == remaining,
                    "Echo must hit from range, debit once and credit the familiar with the kill");
            owner.setShiftKeyDown(true);
            helper.assertTrue(contract.getItem().interactLivingEntity(contract, owner, bat, InteractionHand.MAIN_HAND).consumesAction()
                    && bat.isRemoved(), "Could not recall the bat");
            owner.setShiftKeyDown(false);
            bat = summon(helper, owner, contract);
            helper.assertTrue(bat.sourceEnergy() == remaining && FamiliarTemplateSkillService.cooldown(bat, owner)
                    == FamiliarTemplateSkillService.BAT_COOLDOWN, "Re-summon reset source energy or cooldown");
            helper.succeed();
        } finally {
            if (bat != null) bat.discard();
            if (target != null) target.discard();
            if (wall != null) level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
            level.players().remove(owner);
        }
    }

    @GameTest(template = "source_altar_empty")
    public static void parrotWardSharesCooldownAndOnlyTopsUpShield(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = owner(helper);
        FamiliarEntity parrot = null, backup = null;
        LivingEntity attacker = null;
        try {
            // This fixture is not ticked by the world; let vanilla's spawn protection expire.
            for (int i = 0; i < 60; i++) owner.tick();
            parrot = summon(helper, owner, contract(owner, FamiliarTemplateId.PARROT, 0, 0));
            helper.assertTrue(FamiliarTemplateSkillService.skillAmount(parrot) == 7, "Level-zero Ward must grant seven points");
            backup = summon(helper, owner, contract(owner, FamiliarTemplateId.PARROT, 0, 0));
            parrot.setPos(owner.position());
            backup.setPos(owner.position().add(1, 0, 0));
            int full = parrot.sourceEnergyCapacity();
            parrot.setSourceEnergy(full, full);
            backup.setSourceEnergy(full, full);
            attacker = spawn(helper, EntityType.ZOMBIE, owner.position().add(2, 0, 0));
            DamageSource hit = attacker.damageSources().mobAttack(attacker);
            FamiliarSoulBudget.shield(owner, 6);
            helper.assertTrue(owner.hurt(hit, 4) && owner.getHealth() == 20
                    && FamiliarSoulBudget.shieldAmount(owner) < 6 && parrot.sourceEnergy() == full,
                    "Existing strong shield must absorb a real hit without a new ward");
            FamiliarSoulBudget.absorb(owner, 100);
            parrot.setSourceEnergy(39, full);
            backup.setSourceEnergy(39, full);
            FamiliarTemplateSkillService.protectOwner(owner, attacker, 1);
            helper.assertTrue(FamiliarSoulBudget.shieldAmount(owner) == 0 && parrot.sourceEnergy() == 39,
                    "A parrot with insufficient energy protected the owner");
            parrot.setSourceEnergy(full, full);
            backup.setSourceEnergy(full, full);
            FamiliarSoulBudget.shield(owner, 2);
            FamiliarTemplateSkillService.protectOwner(owner, attacker, 1);
            helper.assertTrue(FamiliarSoulBudget.shieldAmount(owner) == 2 && parrot.sourceEnergy() == full,
                    "An existing weak shield that covers this hit should not charge a new ward");
            owner.invulnerableTime = 0;
            helper.assertTrue(owner.hurt(hit, 7) && owner.getHealth() == 20 && FamiliarSoulBudget.shieldAmount(owner) > 0
                    && parrot.sourceEnergy() == full - FamiliarTemplateSkillService.PARROT_COST && backup.sourceEnergy() == full,
                    "The real hit should spend the ward and charge the closest parrot only");
            owner.invulnerableTime = 0;
            helper.assertTrue(owner.hurt(hit, 4) && backup.sourceEnergy() == full
                    && FamiliarTemplateSkillService.cooldown(backup, owner) == FamiliarTemplateSkillService.PARROT_COOLDOWN,
                    "Another parrot bypassed the owner's ward cooldown");
            helper.succeed();
        } finally {
            if (parrot != null) parrot.discard();
            if (backup != null) backup.discard();
            if (attacker != null) attacker.discard();
            level.players().remove(owner);
        }
    }

    @GameTest(template = "source_altar_empty")
    public static void parrotWardScalesPastSoulLimitWithoutStacking(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = owner(helper);
        FamiliarEntity parrot = null;
        LivingEntity attacker = null;
        try {
            parrot = summon(helper, owner, contract(owner, FamiliarTemplateId.PARROT, 10, 0));
            parrot.setPos(owner.position());
            int full = parrot.sourceEnergyCapacity();
            parrot.setSourceEnergy(full, full);
            attacker = spawn(helper, EntityType.ZOMBIE, owner.position().add(2, 0, 0));
            FamiliarSoulBudget.shield(owner, 20);
            helper.assertTrue(FamiliarSoulBudget.shieldAmount(owner) == 6, "Personality shield lost its six-point limit");
            FamiliarTemplateSkillService.protectOwner(owner, attacker, 7);
            helper.assertTrue(FamiliarSoulBudget.shieldAmount(owner) == 14.5F
                    && parrot.sourceEnergy() == full - FamiliarTemplateSkillService.PARROT_COST,
                    "Level-ten Ward must top up to 14.5, bypass the personality limit and pay once");
            FamiliarSoulBudget.shield(owner, 20);
            helper.assertTrue(FamiliarSoulBudget.shieldAmount(owner) == 14.5F,
                    "A weaker personality shield cannot add to or replace Feather Ward");
            helper.assertTrue(FamiliarSoulBudget.absorb(owner, 15) == 0.5F, "Damage absorption is still capped at six points");
            helper.succeed();
        } finally {
            if (parrot != null) parrot.discard();
            if (attacker != null) attacker.discard();
            level.players().remove(owner);
        }
    }

    @GameTest(template = "source_altar_empty")
    public static void bondFeedingPersistsCooldownAndRewardsMood(GameTestHelper helper) {
        var owner = owner(helper);
        FamiliarEntity familiar = null;
        try {
            var stack = contract(owner, FamiliarTemplateId.WOLF, 0, 0);
            var data = FamiliarContractItem.readData(stack);
            data.setAffection(24);
            data.setMood(30);
            data.setHunger(1);
            FamiliarContractItem.writeData(stack, data);
            familiar = summon(helper, owner, stack);
            owner.getInventory().setItem(1, stack);
            var food = new ItemStack(Items.BREAD, 3);
            owner.setItemInHand(InteractionHand.MAIN_HAND, food);
            familiar.interact(owner, InteractionHand.MAIN_HAND);
            helper.assertTrue(food.getCount() == 2 && familiar.hunger() == 6 && familiar.affection() == 26
                    && familiar.mood() == 35 && familiar.lastBondSource() == FamiliarBond.Source.FEED
                    && FamiliarContractItem.readData(stack).affection() == 26, "Food, threshold reward or live contract did not update");
            var saved = FamiliarData.load(familiar.toFamiliarData().save());
            familiar.applyFamiliarData(saved);
            familiar.interact(owner, InteractionHand.MAIN_HAND);
            helper.assertTrue(food.getCount() == 1 && familiar.hunger() == 11 && familiar.affection() == 26
                    && familiar.mood() == 35 && familiar.lastBondSource() == FamiliarBond.Source.FEED, "Reload reset meal cooldown");
            saved.setAffection(100);
            saved.setHunger(1);
            saved.setLastAffectionFeed(-1);
            familiar.applyFamiliarData(saved);
            familiar.interact(owner, InteractionHand.MAIN_HAND);
            helper.assertTrue(food.isEmpty() && familiar.affection() == 100 && familiar.mood() == 40, "Max bond lost its meal reward");
            helper.succeed();
        } finally {
            if (familiar != null) familiar.discard();
            helper.getLevel().players().remove(owner);
        }
    }

    @GameTest(template = "source_altar_empty")
    public static void bondCreditsOnlyRealSharedCombatAtMaxLevel(GameTestHelper helper) {
        var owner = owner(helper);
        FamiliarEntity familiar = null;
        try {
            var stack = contract(owner, FamiliarTemplateId.BAT, 10, 0);
            familiar = summon(helper, owner, stack);
            familiar.setPos(owner.position());
            var attack = owner.damageSources().playerAttack(owner);
            defeat(helper, EntityType.ZOMBIE, owner.position().add(2, 0, 0), attack);
            helper.assertTrue(familiar.affection() == 0, "Owner-only kill counted as teamwork");
            for (int i = 0; i < 2; i++) {
                var victim = spawn(helper, EntityType.ZOMBIE, owner.position().add(2, 0, 0));
                helper.assertTrue(victim.hurt(familiar.damageSources().indirectMagic(null, familiar), 2), "No real magic hit");
                victim.invulnerableTime = 0;
                victim.hurt(attack, 1000);
                MinecraftForge.EVENT_BUS.post(new LivingDeathEvent(victim, attack));
                victim.discard();
                helper.assertTrue(familiar.affection() == 3 && FamiliarContractItem.readData(stack).affection() == 3
                        && familiar.levelValue() == 10 && familiar.lastBondSource() == FamiliarBond.Source.TEAM,
                        "Real teamwork failed or was duplicated/blocked by max level");
            }
            helper.succeed();
        } finally {
            if (familiar != null) familiar.discard();
            helper.getLevel().players().remove(owner);
        }
    }

    @GameTest(template = "source_altar_empty")
    public static void bondCreditsParrotOnlyWhenItsWardAbsorbs(GameTestHelper helper) {
        var owner = owner(helper);
        FamiliarEntity familiar = null;
        LivingEntity enemy = null;
        try {
            familiar = summon(helper, owner, contract(owner, FamiliarTemplateId.PARROT, 10, 0));
            familiar.setPos(owner.position());
            int capacity = familiar.sourceEnergyCapacity();
            familiar.setSourceEnergy(capacity, capacity);
            enemy = spawn(helper, EntityType.ZOMBIE, owner.position().add(2, 0, 0));
            FamiliarSoulBudget.shield(owner, 6);
            FamiliarTemplateSkillService.protectOwner(owner, enemy, 7);
            helper.assertTrue(FamiliarSoulBudget.absorb(owner, 4, enemy) == 0 && familiar.affection() == 0,
                    "First four damage should be absorbed by personality shield only");
            var attack = owner.damageSources().playerAttack(owner);
            enemy.hurt(attack, 1000);
            helper.assertTrue(familiar.affection() == 0, "Unspent ward was credited");
            enemy.discard();
            enemy = spawn(helper, EntityType.ZOMBIE, owner.position().add(2, 0, 0));
            helper.assertTrue(FamiliarSoulBudget.absorb(owner, 4, enemy) == 0, "Ward portion was not consumed");
            enemy.hurt(attack, 1000);
            helper.assertTrue(familiar.affection() == 3, "Ward portion did not credit the enemy it really blocked");
            helper.succeed();
        } finally {
            if (enemy != null) enemy.discard();
            if (familiar != null) familiar.discard();
            helper.getLevel().players().remove(owner);
        }
    }

    @GameTest(template = "source_altar_empty")
    public static void bondRevivalDiscountRetainsThreeOriginalTiers(GameTestHelper helper) {
        var data = new FamiliarData();
        data.setMaterials(java.util.List.of("starfallen_iron", "hardened_leather"));
        data.setAffection(84);
        helper.assertTrue(FamiliarRevival.quote(data).seconds() == 70, "Below the tier threshold, no discount applies");
        data.setAffection(85);
        var natural = FamiliarRevival.quote(data);
        helper.assertTrue(natural.tier() == FamiliarRevival.Tier.NATURAL && natural.seconds() == 56 && natural.biomass() == 0,
                "Natural revival did not reduce the timer only");
        data.setLevel(3);
        var flexible = FamiliarRevival.quote(data);
        helper.assertTrue(flexible.tier() == FamiliarRevival.Tier.FLEXIBLE && flexible.seconds() == 208 && flexible.biomass() == 8,
                "Flexible revival did not quote two discounted routes");
        data.setMaterials(java.util.List.of("sage_alloy", "starfallen_iron", "hardened_leather"));
        var required = FamiliarRevival.quote(data);
        helper.assertTrue(required.tier() == FamiliarRevival.Tier.MATERIAL_ONLY && required.seconds() == 0
                        && required.biomass() == 12 && required.compressedBiomass() == 1,
                "Material-only revival lost its required catalyst or rounded incorrectly");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void bondTravelRejectsTeleportAndCreditsSavedWalkingProgress(GameTestHelper helper) {
        var owner = owner(helper);
        var familiar = AkaishiForbiddenEntities.FAMILIAR.get().create(helper.getLevel());
        var data = new FamiliarData();
        data.setOwner(owner.getUUID());
        data.setTemplate(FamiliarTemplateId.WOLF);
        var progress = new CompoundTag();
        progress.putInt("TravelSeconds", 299);
        progress.putInt("TravelCm", 12700);
        var cells = new ListTag();
        for (int i = 0; i < 15; i++) cells.add(StringTag.valueOf("seed-" + i));
        progress.put("Visited", cells);
        data.setBondRuntime(progress);
        familiar.applyFamiliarData(FamiliarData.load(data.save()));
        var anchor = owner.position();
        familiar.setPos(anchor);
        familiar.bond().travel(familiar, owner);
        helper.runAfterDelay(20, () -> {
            owner.setPos(anchor.add(2, 0, 0));
            familiar.bond().travel(familiar, owner);
            helper.assertTrue(familiar.affection() == 0, "Displacement without walking stat passed as exploration");
        });
        helper.runAfterDelay(40, () -> {
            try {
                owner.setPos(anchor.add(4, 0, 0));
                owner.awardStat(Stats.WALK_ONE_CM, 200);
                familiar.bond().travel(familiar, owner);
                helper.assertTrue(familiar.affection() == 2 && familiar.lastBondSource() == FamiliarBond.Source.TRAVEL,
                        "Valid walking did not finish recovered progress");
                helper.succeed();
            } finally {
                helper.getLevel().players().remove(owner);
            }
        });
    }

    @GameTest(template = "source_altar_empty")
    public static void bondRestingRegenerationRequiresTrustAndNoRecentCombat(GameTestHelper helper) {
        var owner = owner(helper);
        FamiliarEntity familiar = null;
        LivingEntity enemy = null;
        try {
            var stack = contract(owner, FamiliarTemplateId.WOLF, 0, 0);
            var data = FamiliarContractItem.readData(stack);
            data.setAffection(54);
            FamiliarContractItem.writeData(stack, data);
            familiar = summon(helper, owner, stack);
            familiar.setPos(owner.position());
            float before = familiar.getMaxHealth() - 5;
            float base = (float) familiar.regenerationMultiplier();
            familiar.setHealth(before);
            familiar.tickCount = 100;
            FamiliarBehaviorService.tick(familiar);
            helper.assertTrue(Math.abs(familiar.getHealth() - before - base) < 0.001F,
                    "Below 55 points the familiar should only use base regeneration");
            familiar.awardBond(owner, FamiliarBond.Source.TRAVEL, 2);
            familiar.setHealth(before);
            FamiliarBehaviorService.tick(familiar);
            helper.assertTrue(Math.abs(familiar.getHealth() - before - base - 0.5F) < 0.001F,
                    "A trusting familiar at rest did not heal the extra half point");
            enemy = spawn(helper, EntityType.ZOMBIE, owner.position().add(2, 0, 0));
            helper.assertTrue(enemy.hurt(owner.damageSources().playerAttack(owner), 2), "No real hostile hit for rest test");
            familiar.setHealth(before);
            FamiliarBehaviorService.tick(familiar);
            helper.assertTrue(Math.abs(familiar.getHealth() - before - base) < 0.001F,
                    "Rest regeneration bonus was granted in recent combat");
            helper.succeed();
        } finally {
            if (enemy != null) enemy.discard();
            if (familiar != null) familiar.discard();
            helper.getLevel().players().remove(owner);
        }
    }

    private static ServerPlayer owner(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "familiar-progress"));
        owner.connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), owner) {
            @Override public void send(Packet<?> packet) { }
            @Override public void send(Packet<?> packet, PacketSendListener listener) { }
        };
        owner.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(5, 3, 5))));
        level.players().add(owner);
        return owner;
    }

    private static ItemStack contract(ServerPlayer owner, FamiliarTemplateId template, int level, long experience) {
        var data = new FamiliarData();
        data.setOwner(owner.getUUID());
        data.setTemplate(template);
        data.setLevel(level);
        data.setExperience(experience);
        var stack = new ItemStack(FamiliarContent.FAMILIAR_CONTRACT.get());
        FamiliarContractItem.writeData(stack, data);
        owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return stack;
    }

    private static FamiliarEntity summon(GameTestHelper helper, ServerPlayer owner, ItemStack contract) {
        helper.assertTrue(contract.getItem().use(helper.getLevel(), owner, InteractionHand.MAIN_HAND).getResult().consumesAction(),
                "Contract summon failed");
        return (FamiliarEntity) helper.getLevel().getEntity(FamiliarContractItem.readData(contract).activeEntity());
    }

    private static LivingEntity defeat(GameTestHelper helper, EntityType<? extends LivingEntity> type, Vec3 pos, DamageSource source) {
        LivingEntity victim = spawn(helper, type, pos);
        victim.hurt(source, 1000.0F);
        helper.assertTrue(!victim.isAlive(), "The test hit did not kill its victim");
        victim.discard();
        return victim;
    }

    private static LivingEntity spawn(GameTestHelper helper, EntityType<? extends LivingEntity> type, Vec3 pos) {
        LivingEntity entity = type.create(helper.getLevel());
        entity.setPos(pos);
        helper.assertTrue(helper.getLevel().addFreshEntity(entity), "Could not spawn test entity");
        return entity;
    }
}
