package com.example.akaishi.forbidden.boss.agaitolos.arena;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ThroneHallDepartureGameTests {
    private ThroneHallDepartureGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void recoveredDefeatWaitsForDepartureBeforeReward(GameTestHelper test) {
        var level = test.getLevel();
        var store = ThroneHallArena.Store.get(level);
        var previous = store.record;
        AgaitolosEntity queen = AkaishiForbiddenEntities.AGAITOLOS.get().create(level);
        test.assertTrue(queen != null, "Queen registration missing");
        queen.addTag("forbidden_hex.throne_hall");
        queen.setNoAi(true);
        queen.setNoGravity(true);
        queen.setPos(test.absolutePos(new BlockPos(2, 2, 2)).getCenter());
        queen.setHealth(0);
        queen.deathTime = 17;
        var record = new ThroneHallArena.Record(level.dimension().location(), queen.getUUID(), 0, 0, 0,
                ThroneHallArena.Stage.ACTIVE, 0, new ChunkPos(queen.blockPosition()).toLong());
        record.managed = true;
        store.record = record;
        try {
            test.assertTrue(level.addFreshEntity(queen), "Queen not added");
            ThroneHallArena.serverTick(level);
            test.assertTrue(record.stage == ThroneHallArena.Stage.VICTORY
                    && record.rewardAt == level.getGameTime() + AgaitolosEntity.DEATH_TICKS - 17,
                    "A recovered lethal checkpoint must enter victory with its remaining departure time");
            record.rewardAt = level.getGameTime() - 1;
            ThroneHallArena.serverTick(level);
            test.assertTrue(record.stage == ThroneHallArena.Stage.VICTORY && !queen.isRemoved(),
                    "An expired world timer must not skip the remaining death animation");
            test.succeed();
        } finally {
            queen.discardAfterThroneEncounter();
            record.stage = ThroneHallArena.Stage.ACTIVE;
            ThroneHallArena.end(queen);
            store.record = previous;
            store.setDirty();
            ThroneHallArena.Store.persistNow(level);
        }
    }

    @GameTest(template = "brewing_empty")
    public static void victoryRestoresTicketAndWaitsForUnloadedQueen(GameTestHelper test) {
        var level = test.getLevel();
        var store = ThroneHallArena.Store.get(level);
        var previous = store.record;
        AgaitolosEntity queen = AkaishiForbiddenEntities.AGAITOLOS.get().create(level);
        test.assertTrue(queen != null, "Queen registration missing");
        long unloadedChunk = ChunkPos.asLong(24000, 24000);
        var saved = new ThroneHallArena.Record(level.dimension().location(), queen.getUUID(), 0, 0, 0,
                ThroneHallArena.Stage.VICTORY, 0, unloadedChunk);
        saved.managed = true;
        saved.rewardAt = level.getGameTime() - 1;
        var record = ThroneHallArena.Record.load(saved.save());
        store.record = record;
        try {
            test.assertTrue(!level.areEntitiesLoaded(unloadedChunk), "Fixture chunk unexpectedly loaded");
            ThroneHallArena.serverTick(level);
            test.assertTrue(record.ticketChunk == unloadedChunk,
                    "Recovered victory must restore the queen's entity-ticking chunk ticket");
            test.assertTrue(record.stage == ThroneHallArena.Stage.VICTORY
                    && record.workChunk == Long.MAX_VALUE,
                    "Victory must await queen entity loading before loading rewards or unsealing");
            test.succeed();
        } finally {
            record.stage = ThroneHallArena.Stage.ACTIVE;
            ThroneHallArena.end(queen);
            store.record = previous;
            store.setDirty();
            ThroneHallArena.Store.persistNow(level);
        }
    }
}
