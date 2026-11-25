package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.magic.ancient.AncientCastRuntime;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellCoreItem;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.wand.AkaishiWandItems;
import com.example.akaishi.forbidden.wand.WandItem;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class AncientSpellGameTests {
    private record Fixture(FakePlayer player, ItemStack wand, ItemStack core) { }

    private AncientSpellGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void ancientMendPaysOnceAndCannotRepeatOnAnotherWand(GameTestHelper helper) {
        var rig = fixture(helper, AncientSpell.MEND);
        var player = rig.player();
        player.setHealth(5);
        helper.assertTrue(cast(rig), "Mend did not commit");
        float paid = WandItem.extra(rig.wand(), MagicSource.LIFE);
        helper.assertTrue(player.getHealth() > 5 && paid < 1000, "Missing actual heal or debit");
        var other = wand(rig.core(), MagicSource.LIFE);
        player.setItemInHand(InteractionHand.MAIN_HAND, other);
        helper.assertTrue(!AncientCastRuntime.cast(player, InteractionHand.MAIN_HAND, other, rig.core()),
                "Changing wands bypassed the spell cooldown");
        helper.assertTrue(WandItem.extra(other, MagicSource.LIFE) == 1000, "Failed cast debited a new wand");
        player.discard();
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void ancientRebirthArmsRestoresAndConsumesOnlyOnce(GameTestHelper helper) {
        var rig = fixture(helper, AncientSpell.REBIRTH);
        var player = rig.player();
        helper.assertTrue(cast(rig), "Rebirth did not arm");
        player.setHealth(0);
        var death = new LivingDeathEvent(player, player.damageSources().generic());
        AncientCastRuntime.revive(death);
        helper.assertTrue(death.isCanceled() && player.getHealth() == player.getMaxHealth(), "No full-health revival");
        helper.assertTrue(player.getAbsorptionAmount() == 40, "Expected twenty full golden hearts");
        var attack = new LivingAttackEvent(player, player.damageSources().generic(), 1);
        AncientCastRuntime.protect(attack);
        helper.assertTrue(attack.isCanceled(), "Rebirth did not protect from a follow-up attack");
        var second = new LivingDeathEvent(player, player.damageSources().generic());
        AncientCastRuntime.revive(second);
        helper.assertTrue(!second.isCanceled(), "One activation revived twice");
        player.discard();
        helper.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void ancientFlashIsStoppedByOpaqueWall(GameTestHelper helper) {
        var rig = fixture(helper, AncientSpell.ULTIMATE_FLASH);
        var player = rig.player();
        BlockPos start = helper.absolutePos(new BlockPos(1, 2, 1));
        int floor = helper.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING, start.getX(), start.getZ()) + 24;
        BlockPos anchor = new BlockPos(start.getX(), floor, start.getZ());
        Vec3 origin = Vec3.atBottomCenterOf(anchor);
        player.moveTo(origin.x, origin.y, origin.z, 0, 0);
        Cow enemy = EntityType.COW.create(helper.getLevel());
        if (enemy == null) throw new IllegalStateException("Missing cow fixture");
        enemy.moveTo(origin.add(0, 0, 4));
        enemy.setNoAi(true);
        enemy.setNoGravity(true);
        helper.getLevel().addFreshEntity(enemy);
        BlockPos wall = anchor.offset(0, 1, 2);
        helper.getLevel().setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        try {
            helper.assertTrue(cast(rig) && AncientCastRuntime.busy(player), "Aiming into a wall should still begin charging");
        } catch (RuntimeException failure) {
            AncientCastRuntime.interrupt(player);
            helper.getLevel().removeBlock(wall, false);
            enemy.discard();
            player.discard();
            throw failure;
        }
        helper.runAfterDelay(AncientCastRuntime.FLASH_WINDUP_TICKS + 2, () -> {
            try {
                AncientCastRuntime.tickPlayer(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, player));
                helper.assertTrue(!AncientCastRuntime.busy(player) && WandItem.extra(rig.wand(), MagicSource.WHITE) < 1000,
                        "Stone-wall flash did not commit");
                helper.assertTrue(enemy.getHealth() == enemy.getMaxHealth(), "Flash damaged a target through stone");
                helper.succeed();
            } finally {
                AncientCastRuntime.interrupt(player);
                helper.getLevel().removeBlock(wall, false);
                enemy.discard();
                player.discard();
            }
        });
    }

    private static boolean cast(Fixture fixture) {
        return AncientCastRuntime.cast(fixture.player(), InteractionHand.MAIN_HAND, fixture.wand(), fixture.core());
    }

    private static Fixture fixture(GameTestHelper helper, AncientSpell spell) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ancient-test"));
        player.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
        ItemStack core = new ItemStack(AkaishiWandItems.ancientSpellCore.get());
        core.getOrCreateTag().putString(AncientSpellCoreItem.SPELL_TAG, spell.id());
        ItemStack wand = wand(core, spell.source());
        player.setItemInHand(InteractionHand.MAIN_HAND, wand);
        if (spell == AncientSpell.REBIRTH) {
            int pool = com.example.akaishi.forbidden.magic.MagicStates.poolIndexOf(MagicSource.WHITE);
            var state = com.example.akaishi.forbidden.magic.MagicStates.state(player);
            if (state != null) state.setPool(pool, 3000);
        }
        return new Fixture(player, wand, core);
    }

    private static ItemStack wand(ItemStack core, MagicSource source) {
        ItemStack wand = AkaishiWandItems.createWand("forbidden_hex_wand_tip_copper", "forbidden_hex_wand_handle_wood",
                "forbidden_hex_wand_core_rate_rough");
        WandItem.setSpell(wand, core);
        WandItem.setExtra(wand, source, 1000);
        return wand;
    }
}
