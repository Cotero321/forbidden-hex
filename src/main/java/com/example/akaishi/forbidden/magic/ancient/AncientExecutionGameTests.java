package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.ReworkDamageTypes;
import com.example.akaishi.forbidden.magic.rework.ReworkWandProfile;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.wand.AkaishiWandItems;
import com.example.akaishi.forbidden.wand.WandItem;
import com.example.akaishi.forbidden.wand.WandSelectionService;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;
import java.util.UUID;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class AncientExecutionGameTests {
    private static final String TIP = "forbidden_hex_wand_tip_copper", HANDLE = "forbidden_hex_wand_handle_wood", CORE = "forbidden_hex_wand_core_rate_rough";
    private record Cast(FakePlayer player, ItemStack wand, ItemStack core) {
        boolean release() { return AncientCastRuntime.cast(player, InteractionHand.MAIN_HAND, wand, core); }
    }

    @GameTest(template = "brewing_empty")
    public static void ancientCatalogAndLootCoreAreUsable(GameTestHelper test) {
        test.assertTrue(AncientSpellSelfCheck.inspect().isEmpty(), "Ancient spell catalog self-check failed");
        var profile = ReworkWandProfile.of(TIP, HANDLE, CORE);
        for (int tier = 1; tier <= 4; ++tier) {
            int wanted = tier;
            test.assertTrue(Arrays.stream(AncientSpell.values()).filter(spell -> spell.tier() == wanted).count() == 16, "Tier count is not 16");
        }
        for (var spell : AncientSpell.values()) {
            test.assertTrue(profile.effect(spell.effectProfile(), spell.source().id(), spell.ink(), false) != null, "Unknown profile " + spell.id());
            test.assertTrue(ReworkDamageTypes.INK_TYPES.containsKey(spell.ink()), "Not a registered ink " + spell.id());
        }
        var table = test.getLevel().getServer().getLootData().getLootTable(new ResourceLocation("minecraft", "chests/ancient_city"));
        test.assertTrue(table.getPool("forbidden_hex:ancient_spell_core") != null, "Ancient City is missing its additional pool");
        var params = new LootParams.Builder(test.getLevel()).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(test.absolutePos(BlockPos.ZERO)))
                .create(LootContextParamSets.CHEST);
        int generated = 0;
        for (long seed = 1; seed <= 80; seed++) for (var loot : table.getRandomItems(params, seed)) {
            if (!(loot.getItem() instanceof AncientSpellCoreItem)) continue;
            generated++;
            test.assertTrue(AncientSpellCoreItem.spell(loot) != null && AncientSpellCoreItem.canSocket(loot), "Chest generated corrupted core");
        }
        test.assertTrue(generated > 0, "No valid core in seeded chest openings");
        test.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void ancientFlashDamagesClearTarget(GameTestHelper test) {
        var cast = fixture(test, AncientSpell.ULTIMATE_FLASH);
        var origin = cast.player().position();
        int clearY = test.getLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
                (int)Math.floor(origin.x), (int)Math.floor(origin.z)) + 32;
        cast.player().moveTo(origin.x + 3, Math.min(test.getLevel().getMaxBuildHeight() - 16, Math.max(origin.y, clearY)), origin.z, 0, 0);
        Vec3 eye = cast.player().getEyePosition();
        Vec3 expectedStart = eye.add(cast.player().getLookAngle().normalize().scale(.6));
        var ray = AncientTargeting.flash(cast.player());
        test.assertTrue(ray.from().distanceToSqr(expectedStart) < 1.0e-8, "Flash origin was not 0.6 blocks ahead on the view ray");
        test.assertTrue(eye.distanceTo(ray.to()) <= 60.0001, "Moving the flash origin extended the 60-block view range");
        var target = EntityType.COW.create(test.getLevel());
        target.setNoAi(true); target.setNoGravity(true);
        target.moveTo(cast.player().position().add(1.5, 0, 4));
        target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(160);
        target.setHealth(target.getMaxHealth());
        test.getLevel().addFreshEntity(target);
        try {
            test.assertTrue(cast.release() && AncientCastRuntime.busy(cast.player()), "Flash did not begin charging");
            test.assertTrue(target.getHealth() == target.getMaxHealth(), "Flash damaged a target before release");
        } catch (RuntimeException failure) {
            AncientCastRuntime.interrupt(cast.player());
            target.discard();
            cast.player().discard();
            throw failure;
        }
        cast.player().setYRot(90);
        test.runAfterDelay(AncientCastRuntime.FLASH_WINDUP_TICKS - 1, () -> {
            AncientCastRuntime.tickPlayer(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, cast.player()));
            test.assertTrue(AncientCastRuntime.busy(cast.player()) && target.getHealth() == target.getMaxHealth(),
                    "Flash ended charging or dealt damage one tick early");
        });
        test.runAfterDelay(AncientCastRuntime.FLASH_WINDUP_TICKS, () -> {
            float healthAfter;
            try {
                AncientCastRuntime.tickPlayer(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, cast.player()));
                test.assertTrue(!AncientCastRuntime.busy(cast.player()), "Flash stayed busy beyond the charge time");
                healthAfter = target.getHealth();
                test.assertTrue(healthAfter > 0 && healthAfter < target.getMaxHealth(), "Flash did not hit the edge of the locked aim");
            } catch (RuntimeException failure) {
                AncientCastRuntime.interrupt(cast.player());
                target.discard();
                cast.player().discard();
                throw failure;
            }
            target.invulnerableTime = 0;
            test.startSequence().thenExecuteFor(AncientCastRuntime.FLASH_BEAM_TICKS, () -> {
                target.invulnerableTime = 0;
                test.assertTrue(target.isAlive() && target.getHealth() == healthAfter, "Visible flash dealt repeat damage");
            }).thenExecute(() -> {
                target.discard();
                cast.player().discard();
            }).thenSucceed();
        });
    }

    @GameTest(template = "brewing_empty")
    public static void ancientFlashClipsOffsetOriginAndPassesGlass(GameTestHelper test) {
        var cast = fixture(test, AncientSpell.ULTIMATE_FLASH);
        var player = cast.player();
        BlockPos region = test.absolutePos(new BlockPos(1, 22, 1));
        BlockPos wall = new BlockPos(region.getX() + 3, test.getLevel().getMaxBuildHeight() - 16, region.getZ() + 6);
        double eyeY = wall.getY() + .5;
        int minChunkX = (wall.getX() - 2) >> 4;
        int maxChunkX = (wall.getX() + 2) >> 4;
        int minChunkZ = (wall.getZ() - 1) >> 4;
        int maxChunkZ = (wall.getZ() + 61) >> 4;
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                test.getLevel().setChunkForced(chunkX, chunkZ, true);
            }
        }
        player.setYRot(0);
        player.setXRot(0);
        test.getLevel().setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        try {
            test.assertTrue(Math.abs(AncientTargeting.FLASH_WIDTH - 2.5f) < 1e-6,
                    "Flash hit width does not match the peak visual cross-section");
            for (double wallDistance : new double[]{.59, .60, .61}) {
                player.moveTo(wall.getX() + .5, eyeY - player.getEyeHeight(), wall.getZ() - wallDistance, 0, 0);
                Vec3 eye = player.getEyePosition();
                Vec3 expectedStart = eye.add(0, 0, .6);
                var beam = AncientTargeting.flash(player);
                double expectedVisibleLength = Math.max(0, wallDistance - .6);
                test.assertTrue(beam.from().distanceToSqr(expectedStart) < 1e-8,
                        "Flash origin did not stay 0.6 blocks ahead of the eye");
                test.assertTrue(Math.abs(beam.from().distanceTo(beam.to()) - expectedVisibleLength) < .003,
                        "Near-wall clipping produced the wrong visible beam length at " + wallDistance);
                test.assertTrue(beam.wallFace() == net.minecraft.core.Direction.NORTH
                                && Math.abs(beam.wallPoint().z - wall.getZ()) < .003,
                        "Near-wall clipping lost the real stone-face contact");
            }
            test.getLevel().setBlockAndUpdate(wall, Blocks.GLASS.defaultBlockState());
            test.assertTrue(!test.getLevel().getBlockState(wall).isSolidRender(test.getLevel(), wall),
                    "Glass fixture unexpectedly reports a solid render shape");
            player.moveTo(wall.getX() + .5, eyeY - player.getEyeHeight(), wall.getZ() - 10, 0, 0);
            Vec3 eye = player.getEyePosition();
            var throughGlass = AncientTargeting.flash(player);
            double glassRayLength = eye.distanceTo(throughGlass.to());
            test.assertTrue(throughGlass.wallFace() == null
                            && Math.abs(glassRayLength - 60) < .003,
                    "Glass incorrectly blocked or shortened the 60-block flash ray: face=" + throughGlass.wallFace()
                            + ", eyeLength=" + glassRayLength + ", end=" + throughGlass.to()
                            + ", player=" + player.position() + ", wall=" + wall);
            var telegraph = AncientTargeting.flashPreview(player, player.getLookAngle());
            test.assertTrue(telegraph.from().distanceToSqr(eye) < 1e-8
                            && Math.abs(eye.distanceTo(telegraph.to()) - 60) < .003,
                    "Charge telegraph did not follow the player's centered eye ray");
            test.succeed();
        } finally {
            test.getLevel().removeBlock(wall, false);
            for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
                for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                    test.getLevel().setChunkForced(chunkX, chunkZ, false);
                }
            }
            player.discard();
        }
    }

    @GameTest(template = "brewing_empty")
    public static void ancientFlashCancelClearsPendingCastWithoutPayment(GameTestHelper test) {
        var cast = fixture(test, AncientSpell.ULTIMATE_FLASH);
        var player = cast.player();
        try {
            var before = WandItem.extraExact(cast.wand(), MagicSource.WHITE);
            test.assertTrue(cast.release() && AncientCastRuntime.busy(player), "Flash did not begin charging");
            player.getInventory().selected = 1;
            AncientCastRuntime.tickPlayer(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, player));
            test.assertTrue(!AncientCastRuntime.busy(player), "Changing slots did not cancel flash");
            test.assertTrue(before.equals(WandItem.extraExact(cast.wand(), MagicSource.WHITE)), "Cancelled flash paid from the wand");
            test.assertTrue(player.getPersistentData().getCompound("ForbiddenHexAncient").getLong("CD_ultimate_flash") == 0,
                    "Cancelled flash started cooldown");
            test.succeed();
        } finally {
            AncientCastRuntime.interrupt(player);
            player.discard();
        }
    }

    @GameTest(template = "brewing_empty")
    public static void ancientShieldBlocksFullOversizedHitUntilFacesBreak(GameTestHelper test) {
        var cast = fixture(test, AncientSpell.ORBITING_WARD);
        try {
            cast.player().getAttribute(com.example.akaishi.forbidden.magic.MagicAttributes.SPELL_POWER.get()).setBaseValue(1);
            test.assertTrue(cast.release(), "Shield failed to cast");
            float power = com.example.akaishi.forbidden.magic.rework.LegacyResourceProjection.projectForDisplay(
                    ReworkWandProfile.of(TIP, HANDLE, CORE).effect(AncientSpell.ORBITING_WARD.effectProfile(), "white", "xu", false).wandOutputFactor()) * 2;
            int count = 2 + (int)Math.floor(Math.max(0, power - 1) * 5 + 1e-5);
            for (int index = 0; index <= count; index++) {
                var hit = new LivingHurtEvent(cast.player(), cast.player().damageSources().generic(), 100);
                AncientStatuses.hurt(hit);
                test.assertTrue(hit.isCanceled() == (index < count), "A hit passed a remaining shield or an empty shield still blocked");
            }
        } finally { cast.player().discard(); }
        test.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void ancientShieldPhaseIsContinuousAtClockBoundaries(GameTestHelper test) {
        float rate = 4.95f;
        for (long boundary : new long[]{360, 72_000}) {
            double before = AncientStatusFx.orbitPhase(boundary - .5, rate);
            double at = AncientStatusFx.orbitPhase(boundary, rate);
            double after = AncientStatusFx.orbitPhase(boundary + .5, rate);
            double firstStep = (at - before + 360) % 360;
            double secondStep = (after - at + 360) % 360;
            test.assertTrue(Math.abs(firstStep - rate * .5) < 1e-6 && Math.abs(secondStep - rate * .5) < 1e-6,
                    "Orbit skipped a half tick at " + boundary);
        }
        test.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void ancientStupefyDoublesOneAttackAndPreservesType(GameTestHelper test) {
        var caster = fixture(test, AncientSpell.STUPEFY);
        var mob = EntityType.ZOMBIE.create(test.getLevel());
        mob.setNoGravity(true);
        mob.moveTo(caster.player().position().add(0, 0, 4));
        test.getLevel().addFreshEntity(mob);
        try {
            test.assertTrue(caster.release() && AncientStatuses.aiSuspended(mob), "Target was not asleep");
            var ink = ReworkDamageTypes.source(test.getLevel(), caster.player(), "an");
            var awake = new LivingHurtEvent(mob, ink, 2.5f);
            AncientStatuses.hurt(awake);
            test.assertTrue(awake.getAmount() == 5 && awake.getSource() == ink && !AncientStatuses.aiSuspended(mob), "Wrong wake transition");
            var repeat = new LivingHurtEvent(mob, ink, 2.5f);
            AncientStatuses.hurt(repeat);
            test.assertTrue(repeat.getAmount() == 2.5f, "Wake multiplier applied twice");
        } finally { mob.discard(); caster.player().discard(); }
        test.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void ancientStanceRetainsOriginalWandAndBlocksSwitching(GameTestHelper test) {
        var cast = fixture(test, AncientSpell.COMBAT_STANCE);
        var player = cast.player();
        try {
            test.assertTrue(cast.release(), "Stance failed to cast");
            var transformed = player.getMainHandItem();
            test.assertTrue(transformed.getItem() instanceof AncientStanceBlade && AncientStanceBlade.locked(player), "Stance did not replace and lock");
            var other = AkaishiWandItems.createWand(TIP, HANDLE, CORE);
            player.getInventory().setItem(1, other);
            player.getInventory().selected = 1;
            test.assertTrue(WandSelectionService.open(player) == null, "Swapping to a second wand bypassed the core lock");
            var record = player.getPersistentData().getCompound("ForbiddenHexAncientStance");
            record.putLong("Deadline", 1); // A past, positive deadline from an older save no longer ends the stance.
            player.getInventory().selected = 0;
            AncientStanceBlade.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, player));
            test.assertTrue(AncientStanceBlade.heldBlade(player) == transformed && !record.contains("Deadline"),
                    "A former duration still ended the stance");
            player.setShiftKeyDown(true);
            transformed.getItem().use(test.getLevel(), player, InteractionHand.MAIN_HAND);
            var restored = player.getInventory().getItem(0);
            test.assertTrue(!AncientStanceBlade.locked(player) && ItemStack.isSameItemSameTags(restored, cast.wand()), "Original wand was not returned intact");
        } finally { player.discard(); }
        test.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void ancientStancePaysExactlyOnceAndRecoversFaster(GameTestHelper test) {
        var cast = fixture(test, AncientSpell.COMBAT_STANCE);
        var player = cast.player();
        var level = test.getLevel();
        var target = EntityType.PIG.create(level);
        try {
            var origin = clearOrigin(cast, test);
            target.moveTo(origin.x, origin.y, origin.z + 2, 0, 0);
            target.setNoAi(true);
            target.setNoGravity(true);
            target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(100);
            target.setHealth(100);
            level.addFreshEntity(target);
            test.assertTrue(cast.release(), "Stance failed to cast");
            var blade = player.getMainHandItem();
            var testWand = AncientStanceBlade.recoveryWand(player);
            WandItem.setExtra(testWand, AncientStanceBlade.SOURCE, 200f);
            AncientStanceBlade.saveRecovery(player, testWand);
            float initial = AncientStanceBlade.extraBalance(blade);
            player.setHealth(8f);
            var stance = player.getPersistentData().getCompound("ForbiddenHexAncientStance");
            float basis = 9 * stance.getFloat("Power");
            blade.getItem().use(level, player, InteractionHand.MAIN_HAND);
            test.assertTrue(AncientStanceBlade.extraBalance(blade) == initial - 5, "Guard price differed from 5");
            var damage = level.damageSources().mobAttack(target);
            var block = new net.minecraftforge.event.entity.living.LivingAttackEvent(player, damage, 10f);
            AncientStanceBlade.parry(block);
            test.assertTrue(block.isCanceled() && AncientStanceBlade.extraBalance(blade) == initial - 25,
                    "Successful guard did not cancel and charge 20 exactly once");
            var strike = new net.minecraftforge.event.entity.player.AttackEntityEvent(player, target);
            AncientStanceBlade.attack(strike);
            AncientStanceBlade.onSwingPacket(player, InteractionHand.MAIN_HAND);
            test.assertTrue(strike.isCanceled() && AncientStanceBlade.extraBalance(blade) == initial - 40 + 100,
                    "Paired input failed to charge 15 and recover 100 once");
            test.assertTrue(Math.abs(target.getHealth() - (100 - 2 * basis)) < .001f && target.getLastDamageSource() != null
                    && target.getLastDamageSource().is(ReworkDamageTypes.FAMILY), "The execution did not land as one 200% magic hit");
            test.assertTrue(player.getHealth() == 16f, "The execution did not restore exactly 8 HP");
            var forced = new LivingHurtEvent(player, level.damageSources().genericKill(), 10f);
            AncientStanceBlade.reduceDamage(forced);
            test.assertTrue(forced.getAmount() == 7f, "Bypass-invulnerability damage missed global mitigation");
            var incoming = new LivingHurtEvent(player, damage, 10f);
            AncientStanceBlade.reduceDamage(incoming);
            test.assertTrue(incoming.getAmount() == 7f, "Held damage reduction differed from 30%");
            var state = MagicStates.state(player);
            var saved = AncientStanceBlade.recoveryWand(player);
            var source = AncientStanceBlade.SOURCE;
            float base = com.example.akaishi.forbidden.wand.WandModifiers.extraRegenAmount(WandItem.parts(saved), source);
            WandItem.setExtra(saved, source, 0f);
            AncientStanceBlade.saveRecovery(player, saved);
            state.extraRecoveryClock(source).loadRemaining(1);
            long time = level.getServer().overworld().getGameTime();
            com.example.akaishi.forbidden.wand.WandSettlement.settleOne(player, time);
            com.example.akaishi.forbidden.wand.WandSettlement.settleOne(player, time);
            test.assertTrue(Math.abs(AncientStanceBlade.extraBalance(blade) - base * 1.5f) < .001f,
                    "Saved wand did not receive a single 150% recovery pulse");
            var unfunded = AncientStanceBlade.recoveryWand(player);
            WandItem.setExtra(unfunded, source, 4f);
            AncientStanceBlade.saveRecovery(player, unfunded);
            com.example.akaishi.forbidden.sanity.SanityServiceImpl.instance().setSan(player, 0f);
            var record = player.getPersistentData().getCompound("ForbiddenHexAncientStance");
            record.remove("AttackReady");
            record.remove("ParryReady");
            float targetHealth = target.getHealth();
            AncientStanceBlade.attack(new net.minecraftforge.event.entity.player.AttackEntityEvent(player, target));
            AncientStanceBlade.onSwingPacket(player, InteractionHand.MAIN_HAND);
            blade.getItem().use(level, player, InteractionHand.MAIN_HAND);
            test.assertTrue(AncientStanceBlade.extraBalance(blade) == 4f && target.getHealth() == targetHealth
                            && !record.contains("AttackReady") && !record.contains("ParryReady"),
                    "An unpaid attack or guard modified resources, damage or cooldowns");
            player.getInventory().selected = 1;
            var noBlade = new LivingHurtEvent(player, damage, 10f);
            AncientStanceBlade.reduceDamage(noBlade);
            test.assertTrue(noBlade.getAmount() == 10f && AncientStanceBlade.recoveryWand(player).isEmpty(),
                    "Bonuses continued after switching away from the sword");
        } finally { target.discard(); player.discard(); }
        test.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void eikalanduNormalMeleeAndWaveUseTheSameBasis(GameTestHelper test) {
        var cast = fixture(test, AncientSpell.COMBAT_STANCE);
        var player = cast.player();
        var level = test.getLevel();
        var origin = clearOrigin(cast, test);
        var melee = EntityType.HUSK.create(level);
        var distant = EntityType.HUSK.create(level);
        try {
            for (var target : new net.minecraft.world.entity.monster.Husk[] {melee, distant}) {
                target.moveTo(origin.add(0, 0, target == melee ? 2 : 6));
                target.setNoAi(true);
                target.setNoGravity(true);
                target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(100);
                target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR).setBaseValue(0);
                target.setHealth(100);
                level.addFreshEntity(target);
            }
            test.assertTrue(cast.release(), "Stance failed to cast");
            var blade = player.getMainHandItem();
            float before = AncientStanceBlade.extraBalance(blade);
            player.setHealth(8);
            float basis = 9 * player.getPersistentData().getCompound("ForbiddenHexAncientStance").getFloat("Power");
            AncientStanceBlade.attack(new net.minecraftforge.event.entity.player.AttackEntityEvent(player, melee));
            var tick = new TickEvent.LevelTickEvent(net.minecraftforge.fml.LogicalSide.SERVER, TickEvent.Phase.END, level, () -> true);
            for (int i = 0; i < 10; i++) {
                melee.invulnerableTime = 0; // A double-hit would be observable even during the original hurt window.
                AncientBladeWave.tick(tick);
            }
            test.assertTrue(Math.abs(melee.getHealth() - (100 - 1.5f * basis)) < .001,
                    "The melee target should take exactly 150% and not be struck twice");
            test.assertTrue(Math.abs(distant.getHealth() - (100 - basis)) < .001,
                    "The second target should take exactly 100% from the launched wave");
            test.assertTrue(player.getHealth() == 8 && AncientStanceBlade.extraBalance(blade) == before - 10,
                    "Unparried normal melee must charge 10 without execution healing or recovery");
        } finally { melee.discard(); distant.discard(); player.discard(); }
        test.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void ancientChannelStopsBeforeASecondUnpaidSegment(GameTestHelper test) {
        var cast = fixture(test, AncientSpell.FLAME_BREATH);
        var player = cast.player();
        try {
            test.assertTrue(cast.release() && AncientChannels.active(player), "No channel after first segment purchase");
            WandItem.setExtra(cast.wand(), MagicSource.DARK, 0);
            MagicStates.state(player).setPool(MagicStates.poolIndexOf(MagicSource.DARK), 0);
            var tick = new TickEvent.PlayerTickEvent(TickEvent.Phase.END, player);
            for (int index = 0; index < 19; index++) AncientChannels.tick(tick);
            test.assertTrue(AncientChannels.active(player), "First paid segment interrupted before it ended");
            AncientChannels.tick(tick);
            test.assertTrue(!AncientChannels.active(player) && !player.isUsingItem(), "No stop at unavailable second segment");
        } finally { AncientChannels.interrupt(player); player.discard(); }
        test.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void ancientSoulLinkTransmitsLethalHitOnlyOnce(GameTestHelper test) {
        var cast = fixture(test, AncientSpell.SOUL_CHAIN);
        var level = test.getLevel();
        var linked = new java.util.ArrayList<net.minecraft.world.entity.LivingEntity>();
        try {
            for (int x = 1; x <= 3; x++) {
                var pig = EntityType.PIG.create(level);
                pig.moveTo(cast.player().position().add(x, 0, 3));
                pig.setNoAi(true); pig.setNoGravity(true);
                level.addFreshEntity(pig); linked.add(pig);
            }
            AncientStatuses.link(cast.player(), linked, 1);
            var victim = linked.get(0);
            var relay = linked.get(2);
            victim.setHealth(4);
            var damage = ReworkDamageTypes.source(level, cast.player(), "xu");
            victim.hurt(damage, 8);
            linked.get(1).hurt(damage, 3);
            AncientStatuses.tick(new TickEvent.LevelTickEvent(net.minecraftforge.fml.LogicalSide.SERVER, TickEvent.Phase.END, level, () -> true));
            test.assertTrue(!victim.isAlive(), "Expected the trigger hit to be lethal");
            test.assertTrue(Math.abs(relay.getHealth() - (relay.getMaxHealth() - .6f)) < .03, "Transmission missed the lethal hit or transmitted twice");
        } finally { linked.forEach(net.minecraft.world.entity.Entity::discard); cast.player().discard(); }
        test.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void ancientSequenceDoesNotRenewOriginalDamageWindow(GameTestHelper test) {
        var cast = fixture(test, AncientSpell.DISINTEGRATION_RAY);
        var level = test.getLevel();
        var pig = EntityType.PIG.create(level);
        pig.setNoAi(true); pig.setNoGravity(true); pig.moveTo(cast.player().position().add(0, 0, 3));
        level.addFreshEntity(pig);
        try {
            pig.hurt(ReworkDamageTypes.source(level, cast.player(), "ju"), 4);
            pig.invulnerableTime = 15;
            var before = ((com.example.akaishi.forbidden.mixin.AncientLivingDamageAccess) pig).forbiddenHex$lastHurt();
            test.assertTrue(AncientFields.sequencedHit(cast.player(), pig, AncientSpell.DISINTEGRATION_RAY, 1), "Scoped pulse did not hit");
            test.assertTrue(pig.invulnerableTime == 15 && ((com.example.akaishi.forbidden.mixin.AncientLivingDamageAccess) pig).forbiddenHex$lastHurt() == before,
                    "Pulse changed comparison state for other hits");
        } finally { pig.discard(); cast.player().discard(); }
        test.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void ancientDisintegrationPaysFiveSegmentsAndHitsTenTimes(GameTestHelper test) {
        var cast = fixture(test, AncientSpell.DISINTEGRATION_RAY);
        var level = test.getLevel();
        Vec3 origin = clearOrigin(cast, test);
        var target = EntityType.COW.create(level);
        target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(200);
        target.setHealth(200);
        target.setNoAi(true);
        target.setNoGravity(true);
        target.moveTo(origin.add(0, 0, 4));
        level.addFreshEntity(target);
        try {
            var sanity = com.example.akaishi.forbidden.sanity.SanityServiceImpl.state(cast.player());
            var before = sanity.sanExact().multiply(100).add(WandItem.extraExact(cast.wand(), MagicSource.SAN));
            test.assertTrue(cast.release() && AncientChannels.active(cast.player()), "Ray did not start");
            var afterFirst = sanity.sanExact().multiply(100).add(WandItem.extraExact(cast.wand(), MagicSource.SAN));
            var firstDebit = before.subtract(afterFirst);
            float pulse = 200 - target.getHealth();
            test.assertTrue(pulse > 0 && firstDebit.signum() > 0, "First pulse or first debit missing");
            var tick = new TickEvent.PlayerTickEvent(TickEvent.Phase.END, cast.player());
            for (int time = 1; time <= 50; time++) {
                AncientChannels.tick(tick);
                float expected = 200 - Math.min(10, 1 + time / 5) * pulse;
                test.assertTrue(Math.abs(target.getHealth() - expected) < .015, "Wrong executed pulse count at tick " + time);
            }
            var afterLast = sanity.sanExact().multiply(100).add(WandItem.extraExact(cast.wand(), MagicSource.SAN));
            test.assertTrue(before.subtract(afterLast).equals(firstDebit.multiply(5)), "Ray paid a number of segments other than five");
            test.assertTrue(!AncientChannels.active(cast.player()) && !cast.player().isUsingItem(), "Ray did not end at tick 50");
        } finally { AncientChannels.interrupt(cast.player()); target.discard(); cast.player().discard(); }
        test.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void ancientPrisonMarksWithinFourAndExecutesThroughAbsorption(GameTestHelper test) {
        var cast = fixture(test, AncientSpell.SOUL_PRISON);
        var level = test.getLevel();
        Vec3 origin = clearOrigin(cast, test);
        var inside = EntityType.HUSK.create(level);
        var outside = EntityType.HUSK.create(level);
        var boss = EntityType.WITHER.create(level);
        java.util.List<net.minecraft.world.entity.Mob> entities = java.util.List.of(inside, outside, boss);
        inside.moveTo(origin.add(0, 0, 2));
        outside.moveTo(origin.add(-4.8, 0, 0));
        boss.moveTo(origin.add(1.8, 0, 0));
        for (var entity : entities) {
            entity.setNoAi(true);
            entity.setNoGravity(true);
            level.addFreshEntity(entity);
        }
        try {
            AncientFields.place(cast.player(), AncientSpell.SOUL_PRISON, origin.add(0, .3, 0), null, 1);
            var tick = new TickEvent.LevelTickEvent(net.minecraftforge.fml.LogicalSide.SERVER, TickEvent.Phase.END, level, () -> true);
            for (int time = 0; time < 10; time++) AncientFields.tick(tick);
            test.assertTrue(inside.getHealth() < inside.getMaxHealth(), "Prison bolt did not mark target inside four blocks");
            test.assertTrue(outside.getHealth() == outside.getMaxHealth(), "Prison bolt hit outside its four-block range");
            inside.setAbsorptionAmount(40);
            inside.setHealth(2);
            outside.setHealth(2);
            boss.setHealth(boss.getMaxHealth() * .10f);
            AncientFields.tick(tick);
            test.assertTrue(!inside.isAlive(), "Absorption stopped execution of a marked mob");
            test.assertTrue(outside.isAlive(), "Prison executed an unmarked mob");
            test.assertTrue(boss.isAlive(), "Prison executed a boss");
            for (int time = 0; time < 20; time++) AncientFields.tick(tick);
            test.assertTrue(boss.isAlive() && outside.isAlive(), "A later prison volley executed an excluded target");
        } finally { entities.forEach(net.minecraft.world.entity.Entity::discard); cast.player().discard(); }
        test.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void ancientProjectileCannotBeStoppedByScreenBehindFirstImpact(GameTestHelper test) {
        var level = test.getLevel();
        var rig = fixture(test, AncientSpell.ICE_ARROW);
        var shooter = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ancient-projectile")) {
            @Override public boolean canHarmPlayer(net.minecraft.world.entity.player.Player other) { return true; }
        };
        Vec3 origin = clearOrigin(rig, test);
        shooter.moveTo(origin.x, origin.y, origin.z, 0, 0);
        var defender = fixture(test, AncientSpell.WIND_SCREEN).player();
        Vec3 screenHolder = origin.add(0, 0, 3.6);
        defender.moveTo(screenHolder.x, screenHolder.y, screenHolder.z, 180, 0);
        var cow = EntityType.COW.create(level);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.moveTo(origin.add(0, .5, 1.95));
        level.addFreshEntity(cow);
        boolean previousPvp = level.getServer().isPvpAllowed();
        try {
            level.getServer().setPvpAllowed(true);
            test.assertTrue(AncientTargeting.hostile(shooter, defender), "Screen owners must be opposing players in this fixture");
            AncientScreens.start(defender, AncientSpell.WIND_SCREEN, 1);
            AncientFields.launch(shooter, AncientSpell.ICE_ARROW, 1, null);
            var tick = new TickEvent.LevelTickEvent(net.minecraftforge.fml.LogicalSide.SERVER, TickEvent.Phase.END, level, () -> true);
            AncientFields.tick(tick);
            AncientFields.tick(tick);
            test.assertTrue(cow.getHealth() < cow.getMaxHealth(), "Screen intercepted through the first target");
            // Move the same target behind the same screen. Native cooldown cannot mask the result.
            cow.moveTo(origin.add(0, .5, 3.05));
            cow.setHealth(cow.getMaxHealth());
            cow.invulnerableTime = 0;
            AncientFields.launch(shooter, AncientSpell.ICE_ARROW, 1, null);
            for (int time = 0; time < 4; time++) AncientFields.tick(tick);
            test.assertTrue(cow.getHealth() == cow.getMaxHealth(), "Screen failed to intercept a bolt before its target");
        } finally {
            level.getServer().setPvpAllowed(previousPvp);
            cow.discard(); defender.discard(); shooter.discard(); rig.player().discard();
        }
        test.succeed();
    }

    private static Vec3 clearOrigin(Cast cast, GameTestHelper test) {
        Vec3 start = cast.player().position();
        int surface = test.getLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
                (int)Math.floor(start.x), (int)Math.floor(start.z));
        var clear = new Vec3(start.x + 2, Math.max(start.y, surface + 35), start.z);
        cast.player().moveTo(clear.x, clear.y, clear.z, 0, 0);
        return clear;
    }

    private static Cast fixture(GameTestHelper test, AncientSpell spell) {
        var player = FakePlayerFactory.get(test.getLevel(), new GameProfile(UUID.randomUUID(), "ancient-execution"));
        Vec3 at = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(1, 22, 1)));
        player.moveTo(at.x, at.y, at.z, 0, 0);
        var core = new ItemStack(AkaishiWandItems.ancientSpellCore.get());
        core.getOrCreateTag().putString(AncientSpellCoreItem.SPELL_TAG, spell.id());
        var wand = AkaishiWandItems.createWand(TIP, HANDLE, CORE);
        WandItem.setSpell(wand, core);
        WandItem.setExtra(wand, spell.source(), 1000);
        int pool = MagicStates.poolIndexOf(spell.source());
        if (pool >= 0) MagicStates.state(player).setPool(pool, 3000);
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        return new Cast(player, wand, core);
    }
}
