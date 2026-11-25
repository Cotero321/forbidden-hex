package com.example.akaishi.forbidden.boss.agaitolos;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class AgaitolosEncounterGameTests {
    private AgaitolosEncounterGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void feetMustMatchCollisionSurface(GameTestHelper test) {
        var boss = AkaishiForbiddenEntities.AGAITOLOS.get().create(test.getLevel());
        test.assertTrue(boss != null, "Queen registration missing");
        BlockPos base = new BlockPos(1, 1, 1), world = test.absolutePos(base);
        test.setBlock(base, Blocks.STONE_SLAB);
        for (int i=1; i<=4; i++) test.setBlock(base.above(i), Blocks.AIR);
        double x = world.getX()+.5, z = world.getZ()+.5, top = world.getY()+.5;
        boss.setPos(x, top, z);
        AgaitolosPerchMachine.restore(boss, true);
        test.assertTrue(AgaitolosPerchMachine.ready(boss, true), "Lower slab top is a valid floor");
        boss.perchedTicks = 24;
        test.setBlock(base.above(3), Blocks.STONE);
        test.assertTrue(!AgaitolosPerchMachine.request(boss, false), "A low roof must reject hovering");
        test.setBlock(base.above(3), Blocks.AIR);
        test.assertTrue(AgaitolosPerchMachine.request(boss, false), "Lift should start when the roof clears");
        boss.setPos(x, top+.9, z);
        test.assertTrue(!AgaitolosPerchMachine.ready(boss, false), "No attack until the lift animation finishes");
        for (int i=0; i<12; i++) AgaitolosPerchMachine.tickPerchState(boss);
        test.assertTrue(AgaitolosPerchMachine.ready(boss, false), "A physically settled hover is ready");
        test.assertTrue(!AgaitolosPerchMachine.ready(boss, true), "Stances must be exclusive");
        boss.setPos(x, top+.35, z);
        test.assertTrue(!AgaitolosPerchMachine.ready(boss, false), "An airborne flag alone must not enable a hit");
        test.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void legacyTransitionDoesNotHealOrReplay(GameTestHelper test) {
        var boss = AkaishiForbiddenEntities.AGAITOLOS.get().create(test.getLevel());
        test.assertTrue(boss != null, "Queen registration missing");
        CompoundTag old = new CompoundTag();
        old.putInt("AgaitolosPhase", 2);
        old.putInt("AgaitolosRespawnTicks", 70);
        old.putBoolean("AgaitolosGuarding", true); old.putInt("AgaitolosGuardTicks", 20);
        old.putBoolean("AgaitolosCharging", true); old.putInt("AgaitolosChargeTicks", 180);
        old.putInt("AgaitolosDiveTicks", 12);
        boss.setHealth(boss.getMaxHealth()*.6f);
        float before = boss.getHealth();
        AgaitolosNbtCodec.load(boss, old);
        test.assertTrue(!boss.isRespawning() && !boss.isCharging() && !boss.isGuarding() && !boss.isDiving(), "Old combat timeline resumed");
        test.assertTrue(boss.getPhase() == AgaitolosPhase.PHASE_2 && boss.initialRespawnDone && Math.abs(before-boss.getHealth()) < .001, "Old phase health changed");
        test.assertTrue(!boss.isTrialMode(), "Legacy encounters default to standard mode");
        boss.setTrialMode(true);
        boss.setHealth(boss.getMaxHealth()*.3f);
        AgaitolosPhaseMachine.checkPhaseAdvance(boss);
        test.assertTrue(boss.getPhase() == AgaitolosPhase.PHASE_3 && AgaitolosPhaseMachine.transitioning(boss), "Third act cue missing");
        before = boss.getHealth();
        CompoundTag saved = new CompoundTag();
        AgaitolosNbtCodec.save(boss, saved);
        var loaded = AkaishiForbiddenEntities.AGAITOLOS.get().create(test.getLevel());
        test.assertTrue(loaded != null, "Queen registration missing");
        loaded.setHealth(before);
        AgaitolosNbtCodec.load(loaded, saved);
        test.assertTrue(loaded.isTrialMode() && loaded.getPhase()==AgaitolosPhase.PHASE_3 && !AgaitolosPhaseMachine.transitioning(loaded)
                && !loaded.isRespawning() && Math.abs(loaded.getHealth()-before)<.001, "Reload replayed a transition or lost mode/health");
        test.succeed();
    }
}
