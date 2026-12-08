package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.magic.MagicStates;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class InfernalRitualGameTests {
    private static final String TEMPLATE = "source_altar_empty";
    private static final String BATCH = "infernal_manuscript";
    private static final BlockPos ORIGIN = new BlockPos(12, 3, 12);
    private static final InfernalRituals RITES = new InfernalRituals();

    private static ServerPlayer actor(GameTestHelper test) {
        ServerPlayer player = FakePlayerFactory.get(test.getLevel(), new GameProfile(UUID.randomUUID(), "infernal-qa"));
        var core = test.absolutePos(ORIGIN);
        player.moveTo(core.getX() + .5, core.getY() + 1, core.getZ() + .5);
        return player;
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void conversionPaysOnlyForRemainingCapacity(GameTestHelper test) {
        var level = test.getLevel();
        var player = actor(test);
        var core = test.absolutePos(ORIGIN);
        var state = new CompoundTag();
        var magic = MagicStates.state(player);
        test.assertTrue(magic != null, "Magic capability missing");
        float maximum = magic.poolCapacity();
        magic.setPool(MagicStates.POOL_LIFE, maximum - 12);
        player.setHealth(6);
        test.assertTrue(RITES.prepare(level, core, player, InfernalRituals.BLOOD, state) == null, "Valid quote refused");
        test.assertTrue(state.getInt("HalfHealth") == 2 && player.getHealth() == 6, "Preview spent blood or quoted excess");
        magic.setPool(MagicStates.POOL_LIFE, maximum - 6);
        test.assertTrue(RITES.apply(level, core, player, InfernalRituals.BLOOD, state) == null, "Shrunk quote refused");
        test.assertTrue(player.getHealth() == 5.5F && magic.pool(MagicStates.POOL_LIFE) == maximum - 1,
                "Blood and mana did not conserve the half-health exchange");
        test.assertTrue(RITES.prepare(level, core, player, InfernalRituals.BLOOD, new CompoundTag()) != null, "Full pool accepted");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void deathPactInterceptsOnceAheadOfTotem(GameTestHelper test) {
        var actor = actor(test);
        float maximum = actor.getMaxHealth();
        actor.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        test.assertTrue(InfernalRitualPacts.startPact(actor) == null, "Pact refused");
        test.assertTrue(actor.getMaxHealth() == maximum - 4, "Missing maximum health price");
        actor.setHealth(4);
        var damage = new LivingDamageEvent(actor, test.getLevel().damageSources().generic(), 8);
        InfernalRitualPacts.interceptLethal(damage);
        test.assertTrue(damage.getAmount() == 0 && actor.getHealth() == 1 && actor.getMaxHealth() == maximum,
                "Soul pact did not settle before lethal damage");
        test.assertTrue(actor.getOffhandItem().is(Items.TOTEM_OF_UNDYING), "The pact consumed a totem");
        var next = new LivingDamageEvent(actor, test.getLevel().damageSources().generic(), 8);
        InfernalRitualPacts.interceptLethal(next);
        test.assertTrue(next.getAmount() == 8, "The spent pact intercepted a second lethal hit");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void soulBindingRejectsReplacement(GameTestHelper test) {
        var level = test.getLevel();
        var actor = actor(test);
        var core = test.absolutePos(ORIGIN);
        var state = new CompoundTag();
        Monster first = test.spawn(EntityType.ZOMBIE, ORIGIN.above());
        first.setHealth(2);
        test.assertTrue(RITES.prepare(level, core, actor, InfernalRituals.BIND, state) == null, "Wounded hostile refused");
        first.discard();
        Monster second = test.spawn(EntityType.ZOMBIE, ORIGIN.above());
        second.setHealth(2);
        test.assertTrue(RITES.apply(level, core, actor, InfernalRituals.BIND, state) != null
                && !InfernalRitualFollowers.bound(second), "A different creature inherited the binding");
        test.succeed();
    }

    @GameTest(template = TEMPLATE, batch = BATCH)
    public static void meteorRejectsReplacedStoneAndPreservesMark(GameTestHelper test) {
        var level = test.getLevel();
        var actor = actor(test);
        var core = test.absolutePos(ORIGIN);
        BlockPos target = core.offset(6, 0, 0);
        int[] slot = RitualLayout.PEDESTALS.get(0);
        BlockPos pedestal = core.offset(slot[0], 0, slot[1]);
        level.setBlockAndUpdate(pedestal, RitualContent.PEDESTAL.get().defaultBlockState());
        level.setBlockAndUpdate(target, WaystoneContent.STONE.get().defaultBlockState());
        var original = (WaystoneContent.StoneEntity) level.getBlockEntity(target);
        original.owner = actor.getUUID();
        var tag = new WaystoneTarget(level.dimension(), target, original.identity, "").save();
        tag.putUUID("Owner", actor.getUUID());
        ItemStack mark = new ItemStack(WaystoneContent.MARK.get());
        mark.addTagElement("Waystone", tag);
        var stand = (RitualPedestalBlockEntity) level.getBlockEntity(pedestal);
        test.assertTrue(stand.put(mark), "Could not set up the mark");
        var quote = new CompoundTag();
        test.assertTrue(RITES.prepare(level, core, actor, InfernalRituals.METEOR, quote) == null, "Original stone refused");
        level.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(target, WaystoneContent.STONE.get().defaultBlockState());
        ((WaystoneContent.StoneEntity) level.getBlockEntity(target)).owner = actor.getUUID();
        test.assertTrue(RITES.apply(level, core, actor, InfernalRituals.METEOR, quote) != null, "Replacement stone was struck");
        test.assertTrue(stand.offering().is(WaystoneContent.MARK.get()), "Credential consumed");
        test.succeed();
    }
}
