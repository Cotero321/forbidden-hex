package com.example.akaishi.forbidden.boss.agaitolos;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.mixin.AgaitolosHealthDataAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Arrays;
import java.util.UUID;
import java.util.function.Consumer;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class AgaitolosEncounterGameTests {
    private AgaitolosEncounterGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void restingQueenRejectsInvulnerabilityBypass(GameTestHelper test) {
        AgaitolosEntity queen = AkaishiForbiddenEntities.AGAITOLOS.get().create(test.getLevel());
        test.assertTrue(queen != null, "Queen registration missing");
        queen.initialRespawnDone = true;
        queen.setNoGravity(true);
        queen.setPos(test.absolutePos(new BlockPos(2, 2, 2)).getCenter());
        queen.restAtThrone();
        test.assertTrue(test.getLevel().addFreshEntity(queen), "Queen not added");
        try {
            float health = queen.getHealth();
            boolean applied = queen.hurt(queen.damageSources().fellOutOfWorld(), Float.MAX_VALUE);
            test.assertTrue(!applied && queen.getHealth() == health && queen.isRestingAtThrone()
                    && queen.lastHurtGameTime < 0 && queen.getTarget() == null,
                    "A bypass-invulnerability source must not damage the resting Queen or consume a hit window");
            queen.awakenInThroneHall();
            test.assertTrue(!queen.isRestingAtThrone() && queen.isIntroPlaying() && queen.isRespawning(),
                    "Awakening must leave the resting state and enter the protected intro");
            test.assertTrue(!queen.hurt(queen.damageSources().fellOutOfWorld(), Float.MAX_VALUE),
                    "Awakening must retain intro protection");
            for (int tick = 0; tick < AgaitolosIntroMachine.LEGACY_DURATION_TICKS; tick++) {
                AgaitolosPhaseMachine.tickRespawn(queen);
                AgaitolosIntroMachine.tickIntro(queen);
            }
            test.assertTrue(!queen.isIntroPlaying() && !queen.isRespawning()
                    && queen.hurt(queen.damageSources().fellOutOfWorld(), Float.MAX_VALUE)
                    && queen.getHealth() == health - AgaitolosCombatHooks.MAX_HIT_DAMAGE,
                    "After the intro, normal capped combat damage must resume");
            test.succeed();
        } finally {
            queen.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        }
    }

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

    @GameTest(template = "brewing_empty")
    public static void legacyHealthRebasesOnLoad(GameTestHelper test) {
        AgaitolosEntity boss = AkaishiForbiddenEntities.AGAITOLOS.get().create(test.getLevel());
        test.assertTrue(boss != null, "Queen registration missing");
        boss.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1444);
        boss.setHealth(boss.getMaxHealth() * 0.5F);
        CompoundTag saved = boss.saveWithoutId(new CompoundTag());
        saved.remove(AgaitolosSaveProtection.TAG);
        saved.remove("AgaitolosFixedHealth");
        saved.putUUID("UUID", UUID.randomUUID());
        saved.putFloat("Health", boss.getHealth());
        saved.putInt("AgaitolosPlayerCount", 8);

        AgaitolosEntity loaded = AkaishiForbiddenEntities.AGAITOLOS.get().create(test.getLevel());
        test.assertTrue(loaded != null, "Queen registration missing");
        loaded.load(saved);
        test.assertTrue(loaded.getMaxHealth() == 999 && loaded.getHealth() == 499.5F
                && loaded.getScaledPlayerCount() == 8,
                "Legacy multiplayer health should migrate to 999 without changing relative health");
        test.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void encryptedHealthRejectsTamperingAndCrossEntityReplay(GameTestHelper test) {
        var entityType = AkaishiForbiddenEntities.AGAITOLOS.get();
        AgaitolosEntity queen = entityType.create(test.getLevel());
        test.assertTrue(queen != null, "Queen registration missing");
        queen.setHealth(84);
        queen.lastHurtGameTime = test.getLevel().getGameTime();
        CompoundTag saved = queen.saveWithoutId(new CompoundTag());
        byte[] first = saved.getByteArray(AgaitolosSaveProtection.TAG);
        byte[] second = queen.saveWithoutId(new CompoundTag()).getByteArray(AgaitolosSaveProtection.TAG);
        test.assertTrue(first.length > 0 && !Arrays.equals(first, second) && !saved.contains("Health")
                && !saved.contains("DeathTime") && !saved.contains(AgaitolosNbtCodec.LAST_HIT),
                "A save must use a fresh nonce and omit plaintext combat health fields");

        AgaitolosEntity altered = entityType.create(test.getLevel());
        AgaitolosEntity copied = entityType.create(test.getLevel());
        AgaitolosEntity restored = entityType.create(test.getLevel());
        test.assertTrue(altered != null && copied != null && restored != null, "Queen registration missing");
        CompoundTag forged = saved.copy();
        byte[] corrupted = first.clone();
        corrupted[corrupted.length - 1] ^= 1;
        forged.putByteArray(AgaitolosSaveProtection.TAG, corrupted);
        forged.putFloat("Health", 0);
        forged.putShort("DeathTime", (short) 50);
        altered.load(forged);
        test.assertTrue(altered.isAlive() && altered.getHealth() == 84 && altered.deathTime == 0,
                "A damaged entity save must recover the last authenticated checkpoint");

        CompoundTag replay = saved.copy();
        replay.putUUID("UUID", UUID.randomUUID());
        copied.load(replay);
        test.assertTrue(copied.getHealth() == 999, "A different Queen accepted another UUID's health");

        restored.load(saved);
        test.assertTrue(restored.getHealth() == 84 && restored.lastHurtGameTime == queen.lastHurtGameTime,
                "Authenticated health or cooldown was lost on reload");
        test.succeed();
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 30)
    public static void healthCheckpointRejectsRollbackAndResumesDeparture(GameTestHelper test) throws Exception {
        var type = AkaishiForbiddenEntities.AGAITOLOS.get();
        AgaitolosEntity queen = type.create(test.getLevel());
        test.assertTrue(queen != null, "Queen registration missing");
        queen.initialRespawnDone = true;
        queen.setPhase(AgaitolosPhase.PHASE_3);
        queen.setHealth(24);
        CompoundTag old = queen.saveWithoutId(new CompoundTag());
        queen.setHealth(12);
        CompoundTag latest = queen.saveWithoutId(new CompoundTag());

        old.putInt("AgaitolosPhase", 1);
        old.putBoolean("AgaitolosInitialRespawnDone", false);
        old.putInt("AgaitolosRespawnTicks", 79);
        AgaitolosEntity restored = type.create(test.getLevel());
        test.assertTrue(restored != null, "Queen registration missing");
        restored.load(old);
        test.assertTrue(restored.getHealth() == 12 && restored.getPhase() == AgaitolosPhase.PHASE_3
                && restored.initialRespawnDone && !restored.isRespawning(),
                "An old entity envelope must not roll back health or replay the intro");
        old.remove(AgaitolosSaveProtection.TAG);
        old.putFloat("Health", 999);
        restored.load(old);
        test.assertTrue(restored.getHealth() == 12, "Deleting the envelope must not bypass a checkpoint");

        var checkpoint = test.getLevel().getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("data/forbidden_hex_queen_health").resolve(queen.getUUID() + ".bin");
        java.nio.file.Files.write(checkpoint, new byte[] {0});
        restored.load(latest);
        test.assertTrue(restored.getHealth() == 12, "A damaged checkpoint must allow a valid entity save");

        queen.setHealth(0);
        queen.deathTime = 41;
        queen.saveWithoutId(new CompoundTag());
        restored.load(latest);
        test.assertTrue(restored.getHealth() == 0 && restored.deathTime == 41
                && AgaitolosAnimations.DEATH.equals(restored.getVisualAction())
                && restored.getVisualActionAge(0) == 41, "A death checkpoint must resume after the scythe impact");
        restored.setNoAi(true);
        restored.setNoGravity(true);
        restored.setPos(test.absolutePos(new BlockPos(2, 2, 2)).getCenter());
        test.assertTrue(test.getLevel().addFreshEntity(restored), "Restored Queen not added");
        test.runAfterDelay(12, () -> {
            test.assertTrue(restored.isRemoved(), "Resumed departure did not complete");
            test.succeed();
        });
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 30)
    public static void versionOneEncryptedHealthStillLoads(GameTestHelper test) throws Exception {
        AgaitolosEntity queen = AkaishiForbiddenEntities.AGAITOLOS.get().create(test.getLevel());
        test.assertTrue(queen != null, "Queen registration missing");
        // Create the world key through the production path, then use a fresh UUID without a v2 checkpoint.
        queen.saveWithoutId(new CompoundTag());
        queen.setUUID(UUID.randomUUID());
        var keyPath = test.getLevel().getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("data/forbidden_hex_queen_health.key");
        var cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        byte[] nonce = new byte[12];
        new java.security.SecureRandom().nextBytes(nonce);
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE,
                new javax.crypto.spec.SecretKeySpec(java.nio.file.Files.readAllBytes(keyPath), "AES"),
                new javax.crypto.spec.GCMParameterSpec(128, nonce));
        cipher.updateAAD(java.nio.ByteBuffer.allocate(17).put((byte) 1)
                .putLong(queen.getUUID().getMostSignificantBits()).putLong(queen.getUUID().getLeastSignificantBits()).array());
        byte[] state = java.nio.ByteBuffer.allocate(14).putFloat(84).putLong(-100).putShort((short) 0).array();
        byte[] encrypted = cipher.doFinal(state);
        CompoundTag old = new CompoundTag();
        old.putByteArray(AgaitolosSaveProtection.TAG,
                java.nio.ByteBuffer.allocate(13 + encrypted.length).put((byte) 1).put(nonce).put(encrypted).array());
        test.assertTrue(AgaitolosSaveProtection.restore(queen, old) && queen.getHealth() == 84,
                "Version-one encrypted saves must remain readable");

        new java.security.SecureRandom().nextBytes(nonce);
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE,
                new javax.crypto.spec.SecretKeySpec(java.nio.file.Files.readAllBytes(keyPath), "AES"),
                new javax.crypto.spec.GCMParameterSpec(128, nonce));
        cipher.updateAAD(java.nio.ByteBuffer.allocate(17).put((byte) 1)
                .putLong(queen.getUUID().getMostSignificantBits()).putLong(queen.getUUID().getLeastSignificantBits()).array());
        encrypted = cipher.doFinal(java.nio.ByteBuffer.allocate(14)
                .putFloat(0).putLong(-100).putShort((short) 41).array());
        old.putUUID("UUID", queen.getUUID());
        old.putBoolean("AgaitolosInitialRespawnDone", false);
        old.putByteArray(AgaitolosSaveProtection.TAG,
                java.nio.ByteBuffer.allocate(13 + encrypted.length).put((byte) 1).put(nonce).put(encrypted).array());
        AgaitolosEntity dying = AkaishiForbiddenEntities.AGAITOLOS.get().create(test.getLevel());
        test.assertTrue(dying != null, "Queen registration missing");
        dying.load(old);
        dying.setPos(test.absolutePos(new BlockPos(1, 2, 1)).getCenter());
        test.assertTrue(dying.getHealth() == 0 && dying.deathTime == 41 && dying.initialRespawnDone
                && !dying.isRespawning(), "Version-one death must suppress the first-summon path");
        test.getLevel().addFreshEntity(dying);
        test.runAfterDelay(12, () -> {
            test.assertTrue(dying.isRemoved() && dying.getHealth() == 0,
                    "Version-one death must finish departure without reviving on the first tick");
            test.succeed();
        });
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 90)
    public static void healthLossRequiresCappedHitsTenTicksApart(GameTestHelper test) {
        AgaitolosEntity boss = AkaishiForbiddenEntities.AGAITOLOS.get().create(test.getLevel());
        test.assertTrue(boss != null && boss.getMaxHealth() == 999, "Queen base health must be 999");
        boss.initialRespawnDone = true;
        boss.setPos(test.absolutePos(new BlockPos(2, 2, 2)).getCenter());
        boss.setNoAi(true);
        boss.setNoGravity(true);
        boss.setHealth(17);
        test.assertTrue(test.getLevel().addFreshEntity(boss), "Queen not added");
        boss.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1);
        test.assertTrue(boss.getMaxHealth() == 999, "A live attribute edit must not reduce the maximum");
        boss.kill();
        test.assertTrue(boss.getHealth() == 17 && boss.isAlive(), "/kill should be ignored outside the hurt cooldown");

        var source = boss.damageSources().generic();
        Consumer<LivingDamageEvent> amplify = event -> {
            if (event.getEntity() == boss) event.setAmount(Float.MAX_VALUE);
        };
        MinecraftForge.EVENT_BUS.addListener(amplify);
        try {
            test.assertTrue(boss.hurt(source, 1) && boss.getHealth() == 5,
                    "The cap should apply to final damage after Forge listeners");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(amplify);
        }

        boss.setHealth(0);
        boss.die(source);
        boss.discard();
        boss.remove(Entity.RemovalReason.KILLED);
        boss.setRemoved(Entity.RemovalReason.DISCARDED);
        CompoundTag liveEdit = boss.saveWithoutId(new CompoundTag());
        AgaitolosEntity reloaded = AkaishiForbiddenEntities.AGAITOLOS.get().create(test.getLevel());
        test.assertTrue(reloaded != null, "Queen registration missing");
        reloaded.load(liveEdit);
        test.assertTrue(reloaded.getMaxHealth() == 999 && reloaded.getHealth() == 5
                && !reloaded.hurt(source, 12), "Reload must preserve both health and the remaining cooldown");
        liveEdit.putFloat("Health", 0);
        boss.load(liveEdit);
        test.assertTrue(boss.isAlive() && boss.getHealth() == 5 && !boss.isRemoved(),
                "Direct health, death, live NBT and removal calls should leave a living Queen");
        test.assertTrue(!boss.hurt(source, 1000) && boss.getHealth() == 5, "Same-tick hit slipped through");

        test.runAfterDelay(9, () -> test.assertTrue(!boss.hurt(source, 1000) && boss.getHealth() == 5,
                "The Queen is still protected on the ninth tick"));
        test.runAfterDelay(10, () -> test.assertTrue(boss.hurt(source, Float.POSITIVE_INFINITY)
                && boss.isDeadOrDying() && !boss.isRemoved()
                && AgaitolosAnimations.DEATH.equals(boss.getVisualAction()) && boss.getVisualActionAge(0) == 0,
                "A legal lethal hit should start the death animation on the server clock"));
        test.runAfterDelay(50, () -> test.assertTrue(!boss.isRemoved()
                && AgaitolosAnimations.DEATH.equals(boss.getVisualAction())
                && boss.getVisualActionAge(0) == AgaitolosAnimations.SCYTHE_DROP_TICK,
                "The scythe impact must happen during the death animation before removal"));
        test.runAfterDelay(62, () -> {
            test.assertTrue(boss.isRemoved(), "The death sequence should remove the Queen");
            test.succeed();
        });
    }

    @GameTest(template = "brewing_empty", timeoutTicks = 35)
    public static void healthMirrorRejectsForeignWritesAndCooldownResets(GameTestHelper test) {
        AgaitolosEntity boss = AkaishiForbiddenEntities.AGAITOLOS.get().create(test.getLevel());
        test.assertTrue(boss != null, "Queen registration missing");
        boss.initialRespawnDone = true;
        boss.setPos(test.absolutePos(new BlockPos(2, 2, 2)).getCenter());
        boss.setNoAi(true);
        boss.setNoGravity(true);
        boss.setHealth(40);
        test.assertTrue(test.getLevel().addFreshEntity(boss) && boss.hasHealthMirror(), "Mirror did not start on join");
        var accessor = AgaitolosHealthDataAccess.forbiddenHex$healthData();
        var syncedData = boss.getEntityData();
        var source = boss.damageSources().fellOutOfWorld();

        syncedData.set(accessor, 0.0F);
        syncedData.assignValues(List.of(SynchedEntityData.DataValue.create(accessor, Float.NaN)));
        boss.actuallyHurt(source, Float.MAX_VALUE);
        boss.applyFinalDamage(source, 0);
        boss.deathTime = AgaitolosEntity.DEATH_TICKS;
        boss.tickDeath();
        boss.discardAfterThroneEncounter();
        test.assertTrue(boss.isAlive() && boss.getHealth() == 40 && syncedData.get(accessor) == 40
                && boss.deathTime == 0 && !boss.isRemoved(), "External writes or callbacks changed the encounter");

        Consumer<LivingDamageEvent> compete = event -> {
            if (event.getEntity() != boss) return;
            boss.actuallyHurt(source, Float.MAX_VALUE);
            syncedData.set(accessor, Float.NEGATIVE_INFINITY);
            boss.setHealth(0);
            event.setAmount(Float.MAX_VALUE);
        };
        MinecraftForge.EVENT_BUS.addListener(compete);
        try {
            test.assertTrue(boss.hurt(source, 2) && boss.getHealth() == 28 && syncedData.get(accessor) == 28,
                    "Only one capped hit may commit even inside a damage listener");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(compete);
        }
        test.runAfterDelay(9, () -> {
            boss.invulnerableTime = 0;
            test.assertTrue(!boss.hurt(source, Float.MAX_VALUE) && boss.getHealth() == 28,
                    "Clearing vanilla invulnerability bypassed the encounter cooldown");
        });
        test.runAfterDelay(10, () -> {
            boss.invulnerableTime = Integer.MAX_VALUE;
            test.assertTrue(boss.hurt(source, Float.MAX_VALUE) && boss.getHealth() == 16 && syncedData.get(accessor) == 16,
                    "The tenth tick should accept one capped hit even if vanilla invulnerability changed");
            boss.heal(3);
            test.assertTrue(boss.getHealth() == 19 && syncedData.get(accessor) == 19, "Normal healing stopped updating the mirror");
            boss.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            test.assertTrue(boss.isRemoved(), "A legitimate chunk unload must still work");
            test.succeed();
        });
    }
}
