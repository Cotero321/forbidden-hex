package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.ecology.RemnantGrudges;
import com.example.akaishi.forbidden.nether.ecology.WitheredRemnantEntity;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** Server-side behavior contracts, independent of the current art candidate. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class RemnantBehaviorGameTests {
    private RemnantBehaviorGameTests() { }

    private static WitheredRemnantEntity resident(GameTestHelper helper, int x, int z, boolean add) {
        WitheredRemnantEntity entity = AkaishiForbiddenEntities.WITHERED_REMNANT.get().create(helper.getLevel());
        helper.assertTrue(entity != null, "Resident factory returned null");
        BlockPos pos = helper.absolutePos(new BlockPos(x, 3, z));
        entity.setPos(Vec3.atBottomCenterOf(pos));
        entity.setNoGravity(true);
        entity.setHome(pos);
        if (add) helper.getLevel().addFreshEntity(entity);
        return entity;
    }

    private static Cow attacker(GameTestHelper helper, Vec3 position) {
        Cow cow = EntityType.COW.create(helper.getLevel());
        helper.assertTrue(cow != null, "Attacker fixture factory returned null");
        cow.setPos(position);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        helper.getLevel().addFreshEntity(cow);
        return cow;
    }

    @GameTest(template = "source_altar_empty")
    public static void residentIsLivingArmoredNeutralAndHasNoPlaceholderOffers(GameTestHelper helper) {
        WitheredRemnantEntity entity = resident(helper, 5, 5, false);
        helper.assertTrue(entity.getMobType() != MobType.UNDEAD && !entity.isInvertedHealAndHarm(),
                "Resident was classified as undead");
        helper.assertTrue(entity.getMaxHealth() == 30.0F && entity.getArmorValue() == 6
                && entity.getAttributeValue(Attributes.ATTACK_DAMAGE) == 5.0D,
                "Resident combat attributes differ from the initial contract");
        helper.assertTrue(entity.getTarget() == null && entity.isPersistenceRequired(),
                "Neutral resident acquired a target or can randomly despawn");
        var gem = com.example.akaishi.forbidden.item.ForbiddenMaterialItems.emberGem.get();
        helper.assertTrue(entity.getOffers().size() == 4 && entity.getOffers().stream().allMatch(offer ->
                offer.getBaseCostA().is(gem) != offer.getResult().is(gem)),
                "Production trades do not use the registered ember currency");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void equipmentSlotsKeepTheirOwnStacksAcrossSaveAndRemoval(GameTestHelper helper) {
        WitheredRemnantEntity entity = resident(helper, 5, 5, false);
        EquipmentSlot[] slots = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD,
                EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        ItemStack[] stacks = {new ItemStack(Items.IRON_SWORD), new ItemStack(Items.SHIELD),
                new ItemStack(Items.IRON_HELMET), new ItemStack(Items.LEATHER_CHESTPLATE),
                new ItemStack(Items.IRON_LEGGINGS), new ItemStack(Items.IRON_BOOTS)};
        for (int i = 0; i < slots.length; i++) {
            stacks[i].getOrCreateTag().putString("EquipmentFixture", slots[i].getName());
            entity.setItemSlot(slots[i], stacks[i].copy());
        }
        WitheredRemnantEntity restored = resident(helper, 7, 7, false);
        restored.load(entity.saveWithoutId(new CompoundTag()));
        WitheredRemnantEntity unequipped = resident(helper, 9, 9, false);
        for (int i = 0; i < slots.length; i++) {
            helper.assertTrue(ItemStack.isSameItemSameTags(restored.getItemBySlot(slots[i]), stacks[i]),
                    "Equipment item or NBT changed during reload: " + slots[i]);
            helper.assertTrue(unequipped.getItemBySlot(slots[i]).isEmpty(),
                    "A different resident inherited another resident's equipment");
            restored.setItemSlot(slots[i], ItemStack.EMPTY);
        }
        WitheredRemnantEntity removed = resident(helper, 11, 11, false);
        removed.load(restored.saveWithoutId(new CompoundTag()));
        for (EquipmentSlot slot : slots) {
            helper.assertTrue(removed.getItemBySlot(slot).isEmpty(), "Removed equipment returned after reload: " + slot);
            helper.assertTrue(!entity.getItemBySlot(slot).isEmpty(), "Removing equipment affected the original resident");
        }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void acceptedAttackAccusesActualAttackerAndNotBystander(GameTestHelper helper) {
        WitheredRemnantEntity entity = resident(helper, 5, 5, false);
        Cow aggressor = attacker(helper, entity.position().add(1.0, 0, 0));
        Cow bystander = attacker(helper, entity.position().add(-1.0, 0, 0));
        try {
            helper.assertTrue(entity.hurt(entity.damageSources().mobAttack(aggressor), 2.0F), "Fixture hit was rejected");
            helper.assertTrue(entity.getTarget() == aggressor && entity.hasGrudge(aggressor.getUUID())
                    && !entity.hasGrudge(bystander.getUUID()), "Aggression was assigned to a bystander");
            helper.assertTrue(aggressor.getHealth() == aggressor.getMaxHealth(), "Retaliation happened without an attack windup");
        } finally { aggressor.discard(); bystander.discard(); }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void environmentalDamageDoesNotInventAnAttacker(GameTestHelper helper) {
        WitheredRemnantEntity entity = resident(helper, 5, 5, false);
        helper.assertTrue(entity.hurt(entity.damageSources().generic(), 2.0F), "Environmental fixture hit was rejected");
        helper.assertTrue(entity.getTarget() == null, "Environmental damage invented an attacker");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void grudgesAreBoundedExpireAndRejectMalformedSaveData(GameTestHelper helper) {
        RemnantGrudges grudges = new RemnantGrudges();
        UUID first = UUID.randomUUID();
        grudges.remember(first);
        for (int i = 0; i < RemnantGrudges.MAX_ATTACKERS; i++) grudges.remember(UUID.randomUUID());
        helper.assertTrue(!grudges.contains(first) && grudges.save().size() == RemnantGrudges.MAX_ATTACKERS,
                "Grudge memory grows without a bound");
        UUID recent = UUID.randomUUID();
        ListTag hostileSave = new ListTag();
        hostileSave.add(new CompoundTag());
        CompoundTag huge = new CompoundTag();
        huge.putUUID("Attacker", recent);
        huge.putInt("Ticks", Integer.MAX_VALUE);
        hostileSave.add(huge);
        CompoundTag negative = new CompoundTag();
        negative.putUUID("Attacker", first);
        negative.putInt("Ticks", -1);
        hostileSave.add(negative);
        grudges.load(hostileSave);
        helper.assertTrue(grudges.remaining(recent) == RemnantGrudges.DURATION_TICKS && !grudges.contains(first),
                "Save data bypassed the grudge duration clamp");
        RemnantGrudges restored = new RemnantGrudges();
        restored.load(grudges.save());
        for (int i = 0; i < RemnantGrudges.DURATION_TICKS; i++) restored.tick();
        helper.assertTrue(!restored.contains(recent), "Grudge failed to expire in loaded game ticks");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void homeAndActualGrudgeSurviveReloadWithoutResumingTransientCombat(GameTestHelper helper) {
        WitheredRemnantEntity entity = resident(helper, 5, 5, false);
        Cow aggressor = attacker(helper, entity.position().add(1.0, 0, 0));
        try {
            entity.hurt(entity.damageSources().mobAttack(aggressor), 2.0F);
            CompoundTag save = entity.saveWithoutId(new CompoundTag());
            save.putInt("RemnantAttackCooldown", Integer.MAX_VALUE);
            save.putInt("RemnantSafeTicks", -1);
            WitheredRemnantEntity restored = resident(helper, 7, 7, false);
            restored.load(save);
            helper.assertTrue(entity.home().equals(restored.home()) && restored.hasGrudge(aggressor.getUUID()),
                    "Home or actual attacker memory changed on reload");
            helper.assertTrue(restored.getTarget() == null && !restored.isTrading(), "Transient combat or trading resumed on reload");
            CompoundTag roundTrip = restored.saveWithoutId(new CompoundTag());
            helper.assertTrue(roundTrip.getInt("RemnantAttackCooldown") == WitheredRemnantEntity.ATTACK_INTERVAL
                    && roundTrip.getInt("RemnantSafeTicks") == 0, "Cooldown persistence was not clamped");
        } finally { aggressor.discard(); }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void supportAlarmIsLocalCappedAndDoesNotRelay(GameTestHelper helper) {
        WitheredRemnantEntity victim = resident(helper, 4, 4, true);
        Cow aggressor = attacker(helper, victim.position().add(1, 0, 0));
        WitheredRemnantEntity[] neighbors = new WitheredRemnantEntity[6];
        for (int i = 0; i < neighbors.length; i++) neighbors[i] = resident(helper, 5 + i, 5, true);
        try {
            victim.hurt(victim.damageSources().mobAttack(aggressor), 2.0F);
            int alerted = 0;
            for (WitheredRemnantEntity neighbor : neighbors) if (neighbor.hasGrudge(aggressor.getUUID())) alerted++;
            helper.assertTrue(alerted == 4, "Support alarm did not honor the four-helper bound");
        } finally {
            victim.discard(); aggressor.discard();
            for (WitheredRemnantEntity neighbor : neighbors) neighbor.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 60)
    public static void meleeHasWindupThenLandsOneBoundedStrike(GameTestHelper helper) {
        WitheredRemnantEntity entity = resident(helper, 5, 5, true);
        Cow aggressor = attacker(helper, entity.position().add(1.2, 0, 0));
        entity.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
        // This no-gravity fixture holds an exact distance; the opening hit must not lift or push it.
        entity.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
        aggressor.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
        helper.setBlock(new BlockPos(5, 2, 5), Blocks.STONE);
        helper.setBlock(new BlockPos(6, 2, 5), Blocks.STONE);
        entity.hurt(entity.damageSources().mobAttack(aggressor), 2.0F);
        helper.runAtTickTime(3, () -> helper.assertTrue(aggressor.getHealth() == aggressor.getMaxHealth(),
                "Melee damage arrived before the windup contact"));
        helper.runAtTickTime(24, () -> {
            try {
                helper.assertTrue(aggressor.isAlive() && aggressor.getHealth() < aggressor.getMaxHealth(),
                        "A visible reachable attacker never received the timed strike");
                helper.assertTrue(aggressor.getHealth() >= aggressor.getMaxHealth() - 5.01F,
                        "One attack cycle applied more than one strike");
            } finally { entity.discard(); aggressor.discard(); }
            helper.succeed();
        });
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 60)
    public static void attackContactRechecksReachAfterWindupStarts(GameTestHelper helper) {
        WitheredRemnantEntity entity = resident(helper, 5, 5, true);
        Cow aggressor = attacker(helper, entity.position().add(1.2, 0, 0));
        entity.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
        // This no-gravity fixture holds an exact distance; the opening hit must not lift or push it.
        entity.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
        entity.hurt(entity.damageSources().mobAttack(aggressor), 2.0F);
        helper.runAtTickTime(3, () -> aggressor.setPos(entity.position().add(7.0, 0, 0)));
        helper.runAtTickTime(24, () -> {
            try {
                helper.assertTrue(aggressor.getHealth() == aggressor.getMaxHealth(),
                        "Windup damage reached an attacker who had already left melee range");
            } finally { entity.discard(); aggressor.discard(); }
            helper.succeed();
        });
    }

    @GameTest(template = "source_altar_empty")
    public static void interruptedTradeReturnsBothUncompletedInputStacks(GameTestHelper helper) {
        WitheredRemnantEntity entity = resident(helper, 5, 5, false);
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "remnant-test"));
        player.getInventory().clearContent();
        player.setPos(entity.position());
        helper.getLevel().players().add(player);
        try {
            // Ordinary items below are test fixtures only, never production currency or offers.
            MerchantOffers fixtureOffers = new MerchantOffers();
            fixtureOffers.add(new MerchantOffer(new ItemStack(Items.STICK, 2), new ItemStack(Items.FLINT), 3, 0, 0.0F));
            entity.getOffers().clear();
            entity.getOffers().addAll(fixtureOffers);
            MerchantMenu menu = new MerchantMenu(1, player.getInventory(), entity);
            player.containerMenu = menu;
            entity.setTradingPlayer(player);
            menu.getSlot(0).set(new ItemStack(Items.STICK, 2));
            menu.getSlot(1).set(new ItemStack(Items.STONE, 3));
            entity.hurt(entity.damageSources().generic(), 2.0F);
            helper.assertTrue(!entity.isTrading() && player.containerMenu == player.inventoryMenu,
                    "Environmental damage did not interrupt trading");
            helper.assertTrue(player.getInventory().countItem(Items.STICK) == 2 && player.getInventory().countItem(Items.STONE) == 3,
                    "Uncompleted trade inputs were lost or duplicated");
        } finally {
            player.containerMenu.removed(player);
            player.containerMenu = player.inventoryMenu;
            player.getInventory().clearContent();
            helper.getLevel().players().remove(player);
        }
        helper.succeed();
    }
}
