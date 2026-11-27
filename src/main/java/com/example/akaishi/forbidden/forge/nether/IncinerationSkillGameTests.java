package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.ecology.IncinerationBombEntity;
import com.example.akaishi.forbidden.nether.ecology.IncinerationSpiritEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class IncinerationSkillGameTests {
    @GameTest(batch = "incineration_elite", template = "source_altar_empty", timeoutTicks = 75)
    public static void sweepHasWindupAndDoesNotHitBehind(GameTestHelper test) {
        var boss = test.spawn(AkaishiForbiddenEntities.INCINERATION_SPIRIT.get(), 2.5F, 2F, 2.5F);
        var front = test.spawn(EntityType.PIG, 2.5F, 2F, 4.5F);
        var back = test.spawn(EntityType.PIG, 2.5F, 2F, 1F);
        Entity[] spawned = {boss, front, back};
        safety(test, 75, spawned);
        for (var pig : new net.minecraft.world.entity.animal.Pig[]{front, back}) {
            pig.setNoAi(true);
            pig.setNoGravity(true);
        }
        float health = front.getHealth();
        guarded(() -> test.assertTrue(boss.begin(IncinerationSpiritEntity.SWEEP, front.position()), "sweep can start"), spawned).run();
        test.runAfterDelay(11, guarded(() -> test.assertTrue(front.getHealth() == health, "windup must not apply damage"), spawned));
        test.runAfterDelay(20, guarded(() -> {
            test.assertTrue(front.getHealth() < health, "front target should be hit in sweep window");
            test.assertTrue(back.getHealth() == health, "rear target should remain unharmed");
        }, spawned));
        test.runAfterDelay(39, guarded(() -> {
            test.assertTrue(boss.attack() == IncinerationSpiritEntity.IDLE, "sweep returns to idle");
            discard(spawned);
            test.succeed();
        }, spawned));
    }

    @GameTest(batch = "incineration_elite", template = "source_altar_empty", timeoutTicks = 75)
    public static void bombReleasesOnCueAndDoesNotBreakBlocks(GameTestHelper test) {
        var boss = test.spawn(AkaishiForbiddenEntities.INCINERATION_SPIRIT.get(), 2.5F, 2F, 1F);
        BlockPos wall = new BlockPos(2, 3, 5);
        BlockPos frontOfWall = new BlockPos(2, 2, 5);
        test.setBlock(wall, Blocks.GLASS);
        test.setBlock(frontOfWall, Blocks.GLASS);
        AABB area = boss.getBoundingBox().inflate(12);
        Entity[] spawned = {boss};
        // A failed or timed-out cast may leave its bomb actor behind as well.
        Runnable clear = () -> test.getLevel().getEntitiesOfClass(IncinerationBombEntity.class, area).forEach(Entity::discard);
        test.runAfterDelay(73, () -> { clear.run(); discard(spawned); });
        Vec3 aim = Vec3.atCenterOf(test.absolutePos(wall));
        Runnable start = () -> test.assertTrue(boss.begin(IncinerationSpiritEntity.BOMB, aim), "bomb can start");
        bombGuarded(start, clear, spawned).run();
        test.runAfterDelay(18, bombGuarded(() -> test.assertTrue(test.getLevel().getEntitiesOfClass(IncinerationBombEntity.class, area).isEmpty(), "no projectile while charging"), clear, spawned));
        test.runAfterDelay(25, bombGuarded(() -> test.assertTrue(test.getLevel().getEntitiesOfClass(IncinerationBombEntity.class, area).size() == 1, "one projectile from one cast"), clear, spawned));
        test.runAfterDelay(36, bombGuarded(() -> {
            var active = test.getLevel().getEntitiesOfClass(IncinerationBombEntity.class, area);
            test.assertTrue(active.size() == 1 && active.get(0).impacting(), "collision produced an impact");
            test.assertBlockPresent(Blocks.GLASS, wall);
            test.assertBlockPresent(Blocks.GLASS, frontOfWall);
        }, clear, spawned));
        test.runAfterDelay(52, bombGuarded(() -> {
            test.assertTrue(test.getLevel().getEntitiesOfClass(IncinerationBombEntity.class, area).isEmpty(), "impact actor retires");
            test.assertBlockPresent(Blocks.GLASS, wall);
            discard(spawned);
            test.succeed();
        }, clear, spawned));
    }

    @GameTest(batch = "incineration_elite", template = "source_altar_empty", timeoutTicks = 100)
    public static void overheatKeepsWindupAndShortensRecovery(GameTestHelper test) {
        var boss = test.spawn(AkaishiForbiddenEntities.INCINERATION_SPIRIT.get(), 2.5F, 2F, 2.5F);
        var front = test.spawn(EntityType.PIG, 2.5F, 2F, 4.5F);
        Entity[] spawned = {boss, front};
        safety(test, 100, spawned);
        // Keep the target alive; a dead target uses cast cancellation rather than normal recovery.
        front.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(40);
        front.setHealth(40);
        front.setNoAi(true);
        front.setNoGravity(true);
        front.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        boss.setHealth(48);
        boss.setTarget(front);
        float before = front.getHealth();
        test.runAfterDelay(8, guarded(() -> {
            test.assertTrue(boss.heatPhase() == IncinerationSpiritEntity.IGNITING, "threshold enters clearly signalled ignition");
            test.assertTrue(!boss.begin(IncinerationSpiritEntity.BOMB, front.position()), "ignition is an attack-free window");
            test.assertTrue(front.getHealth() == before, "ignition cannot damage the target");
        }, spawned));
        test.runAfterDelay(35, guarded(() -> {
            test.assertTrue(boss.heatPhase() == IncinerationSpiritEntity.OVERHEATED && boss.attack() == IncinerationSpiritEntity.SWEEP,
                    "existing sweep starts after ignition");
            test.assertTrue(front.getHealth() == before, "overheat leaves the sweep windup intact");
        }, spawned));
        test.runAfterDelay(47, guarded(() -> test.assertTrue(front.getHealth() < before, "overheated sweep hits after the original cue"), spawned));
        int[] firstIdle = {-1};
        for (int tick = 50; tick <= 86; tick++) {
            int sample = tick;
            test.runAfterDelay(sample, guarded(() -> {
                if (boss.attack() == IncinerationSpiritEntity.IDLE && firstIdle[0] < 0) firstIdle[0] = sample;
                if (firstIdle[0] < 0) return;
                int afterCast = sample - firstIdle[0];
                if (afterCast <= 5) {
                    test.assertTrue(boss.attack() == IncinerationSpiritEntity.IDLE && !boss.begin(IncinerationSpiritEntity.BOMB, front.position()),
                            "sweep has an attack-free recovery after the observed end at " + firstIdle[0]);
                } else if (afterCast == 12) {
                    test.assertTrue(boss.attack() != IncinerationSpiritEntity.IDLE || boss.begin(IncinerationSpiritEntity.BOMB, front.position()),
                            "overheat can cast before the normal sixteen-tick recovery ends");
                    discard(spawned);
                    test.succeed();
                }
            }, spawned));
        }
    }

    @GameTest(batch = "incineration_elite", template = "source_altar_empty", timeoutTicks = 110)
    public static void boundGuardCancelsCastAndResetsAtHome(GameTestHelper test) {
        var boss = test.spawn(AkaishiForbiddenEntities.INCINERATION_SPIRIT.get(), 2.5F, 2F, 2.5F);
        var home = boss.blockPosition();
        boss.bindArena(home);
        var tag = boss.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        // Created only to read the saved tag back; never added to the level.
        var restored = AkaishiForbiddenEntities.INCINERATION_SPIRIT.get().create(test.getLevel());
        restored.load(tag);
        var target = test.spawn(EntityType.PIG, 2.5F, 2F, 4.5F);
        Entity[] spawned = {boss, target};
        safety(test, 110, spawned);
        guarded(() -> test.assertTrue(home.equals(restored.arenaAnchor()), "arena anchor survives entity save/load"), spawned).run();
        target.setNoAi(true);
        target.setNoGravity(true);
        boss.setHealth(80);
        boss.setTarget(target);
        test.runAfterDelay(7, guarded(() -> {
            test.assertTrue(boss.attack() == IncinerationSpiritEntity.SWEEP, "target in the alarm radius starts a cast");
            target.setPos(target.position().add(0, 9, 0));
        }, spawned));
        test.runAfterDelay(20, guarded(() -> {
            test.assertTrue(boss.attack() == IncinerationSpiritEntity.IDLE && target.getHealth() == target.getMaxHealth(),
                    "target leaving the arena cancels an unfinished cast");
            boss.setPos(boss.position().add(0, 8, 0));
        }, spawned));
        test.runAfterDelay(75, guarded(() -> {
            test.assertTrue(!boss.isReturning() && boss.distanceToSqr(Vec3.atBottomCenterOf(home)) < 1 && boss.getHealth() == boss.getMaxHealth(),
                    "out-of-bounds guard returns before restoring health");
            discard(spawned);
            test.succeed();
        }, spawned));
    }

    @GameTest(batch = "incineration_elite", template = "source_altar_empty", timeoutTicks = 25)
    public static void encounterLootPaysOnlyPlayerKills(GameTestHelper test) {
        var boss = test.spawn(AkaishiForbiddenEntities.INCINERATION_SPIRIT.get(), 2.5F, 2F, 2.5F);
        try {
            var level = test.getLevel();
            var table = level.getServer().getLootData().getLootTable(new net.minecraft.resources.ResourceLocation("forbidden_hex", "entities/incineration_spirit"));
            var player = test.makeMockPlayer();
            for (boolean credit : new boolean[]{false, true}) {
                var source = credit ? level.damageSources().playerAttack(player) : level.damageSources().generic();
                var params = new net.minecraft.world.level.storage.loot.LootParams.Builder(level)
                        .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.THIS_ENTITY, boss)
                        .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, boss.position())
                        .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.DAMAGE_SOURCE, source);
                if (credit) params.withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.LAST_DAMAGE_PLAYER, player);
                var loot = table.getRandomItems(params.create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.ENTITY));
                var mats = com.example.akaishi.forbidden.item.ForbiddenMaterialItems.emberGem.get();
                var keepsake = com.example.akaishi.forbidden.item.ForbiddenMaterialItems.incinerationCinder.get();
                int gems = loot.stream().filter(stack -> stack.is(mats)).mapToInt(stack -> stack.getCount()).sum();
                if (credit) test.assertTrue(gems>=2 && gems<=4 && loot.stream().anyMatch(stack -> stack.is(keepsake) && stack.getCount()==1), "player kill yields gems plus one keepsake");
                else test.assertTrue(loot.isEmpty(), "unassisted kills cannot produce encounter rewards");
            }
        } finally {
            boss.discard();
        }
        test.succeed();
    }

    // The headless GameTest world (build/ore-gametest-run/world) is saved and reused between runs. A spirit left
    // behind is written to disk and attacks whatever later test is placed over it (2026-11-27: 25 leftover spirits
    // made the resident social-walk test fail). Every test therefore discards what it spawned on success, on a
    // failed check and just before its timeout.

    private static void discard(Entity... entities) {
        for (Entity entity : entities) if (entity != null && !entity.isRemoved()) entity.discard();
    }

    /** Last-resort cleanup two ticks before the timeout; never runs once the test has already passed or failed. */
    private static void safety(GameTestHelper test, int timeoutTicks, Entity... entities) {
        test.runAfterDelay(timeoutTicks - 2, () -> discard(entities));
    }

    /** Runs a check; if it fails, discards the test's entities first and then reports the failure unchanged. */
    private static Runnable guarded(Runnable check, Entity... entities) {
        return () -> {
            try { check.run(); }
            catch (RuntimeException failure) { discard(entities); throw failure; }
        };
    }

    private static Runnable bombGuarded(Runnable check, Runnable clear, Entity... entities) {
        return () -> {
            try { check.run(); }
            catch (RuntimeException failure) { clear.run(); discard(entities); throw failure; }
        };
    }
}
