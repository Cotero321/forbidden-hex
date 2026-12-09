package com.example.akaishi.forbidden.magic.ancient;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Measures actual AI hits, including loss of the target and expiration of the control order. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class AncientFrenzyGameTests {
    private AncientFrenzyGameTests() { }

    @GameTest(template = "brewing_empty", batch = "frenzy_cadence", timeoutTicks = 280)
    public static void frenzyKeepsThirteenTickHitsAndExpires(GameTestHelper test) {
        Rig rig = rig(test);
        long start = test.getLevel().getGameTime();
        test.runAtTickTime(75, () -> {
            assertCadence(test, rig.actor.hits, 20, "ordinary melee");
            rig.actor.hits.clear();
            AncientMinions.control(rig.owner, AncientSpell.FRENZY_WAVE, rig.actor, 1, 80);
            test.assertTrue(AncientMinions.frenzied(rig.actor) && rig.actor.getTarget() == rig.target,
                    "Frenzy did not select the nearby matching target");
        });
        test.runAtTickTime(150, () -> {
            assertCadence(test, rig.actor.hits, 13, "frenzied melee");
            LogUtils.getLogger().info("FRENZY_CADENCE hits={} relativeTo={}", rig.actor.hits, start);
        });
        test.runAtTickTime(165, () -> {
            test.assertTrue(!AncientMinions.frenzied(rig.actor) && rig.actor.getTarget() == rig.original,
                    "Expired frenzy did not restore the original living target");
            rig.actor.hits.clear();
        });
        test.runAtTickTime(255, () -> {
            assertCadence(test, rig.actor.hits, 20, "melee after expiration");
            LogUtils.getLogger().info("FRENZY_EXPIRED ordinaryHits={}", rig.actor.hits);
            rig.actor.discard();
            rig.target.discard();
            rig.original.discard();
            test.succeed();
        });
    }

    @GameTest(template = "brewing_empty", batch = "frenzy_target_death", timeoutTicks = 120)
    public static void frenzyStopsSwingingWhenItsTargetDies(GameTestHelper test) {
        Rig rig = rig(test);
        AncientMinions.control(rig.owner, AncientSpell.FRENZY_WAVE, rig.actor, 1, 110);
        test.runAtTickTime(60, () -> {
            assertCadence(test, rig.actor.hits, 13, "frenzy before target death");
            LogUtils.getLogger().info("FRENZY_TARGET_DEATH hitsBeforeDeath={}", rig.actor.hits);
            rig.target.kill();
            rig.actor.hits.clear();
        });
        test.runAtTickTime(85, () -> {
            test.assertTrue(rig.actor.hits.isEmpty() && rig.actor.getTarget() == null,
                    "Frenzy kept attacking or retained its dead target");
            test.assertTrue(!new MeleeAttackGoal(rig.actor, 1, false).canContinueToUse(),
                    "Frenzy continued a melee goal without a living target");
            rig.actor.discard();
            rig.target.discard();
            rig.original.discard();
            test.succeed();
        });
    }

    private static void assertCadence(GameTestHelper test, List<Long> hits, int expected, String phase) {
        test.assertTrue(hits.size() >= 3, phase + " recorded too few real hits: " + hits);
        for (int index = 1; index < hits.size(); index++) {
            test.assertTrue(hits.get(index) - hits.get(index - 1) == expected,
                    phase + " expected " + expected + " ticks between hits: " + hits);
        }
    }

    private static Rig rig(GameTestHelper test) {
        var level = test.getLevel();
        for (int x = 2; x <= 8; x++) for (int z = 2; z <= 8; z++) {
            test.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y <= 5; y++) test.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        RecordingZombie actor = new RecordingZombie(level);
        Zombie target = EntityType.ZOMBIE.create(level);
        Zombie original = EntityType.HUSK.create(level);
        test.assertTrue(target != null && original != null, "Missing melee targets");
        target.setNoAi(true);
        original.setNoAi(true);
        for (Zombie zombie : List.of(actor, target, original)) {
            zombie.setPersistenceRequired();
            zombie.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            zombie.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
            zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            zombie.setHealth(1000);
        }
        var position = test.absolutePos(new BlockPos(4, 2, 4)).getCenter();
        actor.setPos(position.x, position.y - .5, position.z);
        target.setPos(position.x + 1.1, position.y - .5, position.z);
        original.setPos(position.x - 1.1, position.y - .5, position.z);
        // Measure normal goal scheduling rather than Mob's tickCount <= 1 startup override.
        actor.tickCount = 2;
        test.assertTrue(level.addFreshEntity(target) && level.addFreshEntity(original) && level.addFreshEntity(actor),
                "Melee actors failed to spawn");
        ServerPlayer owner = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "frenzy-qa"));
        owner.setPos(position.x, position.y + 2, position.z + 3);
        actor.setTarget(original);
        return new Rig(owner, actor, target, original);
    }

    private record Rig(ServerPlayer owner, RecordingZombie actor, Zombie target, Zombie original) { }

    private static final class RecordingZombie extends Zombie {
        final List<Long> hits = new ArrayList<>();
        RecordingZombie(Level level) { super(EntityType.ZOMBIE, level); }
        @Override protected void registerGoals() {
            goalSelector.addGoal(1, new MeleeAttackGoal(this, 1, false));
        }
        @Override public boolean doHurtTarget(Entity target) {
            boolean hit = super.doHurtTarget(target);
            if (hit) hits.add(level().getGameTime());
            return hit;
        }
    }
}
