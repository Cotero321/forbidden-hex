package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.api.magic.SpellInput;
import com.example.akaishi.forbidden.api.magic.SpellPlans;
import com.example.akaishi.forbidden.api.magic.exec.MagicContext;
import com.example.akaishi.forbidden.api.magic.exec.MagicDeliveryAction;
import com.example.akaishi.forbidden.magic.exec.deliver.ProjectileDeliverer;
import com.example.akaishi.forbidden.magic.formula.SpellPlanAdapter;
import com.example.akaishi.forbidden.magic.projectile.SpellProjectile;
import com.example.akaishi.forbidden.magic.projectile.SpellProjectiles;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.wand.AkaishiWandItems;
import com.example.akaishi.forbidden.wand.WandSessionLinks;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class WandProjectileGameTests {
    private WandProjectileGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void wand_projectile_mirrors_and_hits_crosshair(GameTestHelper h) {
        Vec3 start = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 2, 2)));
        var player = player(h, start);
        var level = h.getLevel();
        var target = new Husk(EntityType.HUSK, level);
        target.setNoAi(true);
        target.setNoGravity(true);
        target.moveTo(start.add(0, 0, 3));
        level.addFreshEntity(target);
        try {
            int[] hits = {0};
            MagicDeliveryAction action = new MagicDeliveryAction() {
                @Override public void fire(Vec3 at) { throw new AssertionError("Expected a projectile entity hit"); }
                @Override public void fire(Entity hit, Vec3 at, Vec3 direction) {
                    h.assertTrue(hit == target && at.z > start.z + 2d, "Wrong target or hit position");
                    hits[0]++;
                }
            };
            for (var hand : InteractionHand.values()) {
                hold(player, hand);
                h.assertTrue(new ProjectileDeliverer().deliver(context(player), action), "Clear outlet refused " + hand);
                var bolt = bolt(h, player);
                try {
                    var eye = player.getEyePosition();
                    h.assertTrue(hand == InteractionHand.MAIN_HAND ? bolt.getX() < eye.x - .2d : bolt.getX() > eye.x + .2d,
                            "Bolt did not leave the active arm side " + hand);
                    h.assertTrue(Math.abs(bolt.getZ() - eye.z) < .6d, "Bolt started with the old one-block gap");
                    var flight = bolt.getDeltaMovement();
                    double atTarget = (target.getBoundingBox().minZ - bolt.getZ()) / flight.z;
                    h.assertTrue(Math.abs(bolt.getY() + atTarget * flight.y - eye.y) < 1e-4,
                            "Wand aimed at the entity's feet instead of the crosshair height");
                    for (int i = 0; i < 5 && !bolt.isRemoved(); i++) bolt.tick();
                    h.assertTrue(bolt.isRemoved(), "Bolt failed to collide with the aimed entity");
                } finally {
                    SpellProjectiles.drop(bolt);
                    bolt.discard();
                }
            }
            h.assertTrue(hits[0] == 2, "Each bolt should hit exactly once");
            h.succeed();
        } finally {
            release(player);
            target.discard();
        }
    }

    @GameTest(template = "brewing_empty")
    public static void wand_projectile_rejects_blocked_exit_and_obeys_wall(GameTestHelper h) {
        Vec3 start = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 2, 2))).add(-.12d, .24d, .18d);
        var p = player(h, start);
        var level = h.getLevel();
        var jamb = BlockPos.containing(start.x, p.getEyeY(), start.z + .4d).west();
        var wall = BlockPos.containing(start.x, p.getEyeY(), start.z + 1.5d);
        var oldJamb = level.getBlockState(jamb);
        var oldWall = level.getBlockState(wall);
        var closeWall = BlockPos.containing(start.x, p.getEyeY(), start.z + .4d);
        var oldCloseWall = level.getBlockState(closeWall);
        hold(p, InteractionHand.MAIN_HAND);
        try {
            var delivery = new ProjectileDeliverer();
            Vec3[] impact = {null};
            MagicDeliveryAction action = point -> impact[0] = point;
            // Eye and centre exit are in air; the right edge of the bolt still intersects the adjacent jamb.
            level.setBlockAndUpdate(jamb, Blocks.STONE.defaultBlockState());
            h.assertTrue(!delivery.deliver(context(p), action), "Projectile volume clipped through the side jamb");
            level.setBlockAndUpdate(jamb, oldJamb);
            level.setBlockAndUpdate(closeWall, Blocks.STONE.defaultBlockState());
            h.assertTrue(!delivery.deliver(context(p), action), "Projectile escaped through the wall inside the old spawn gap");
            h.assertTrue(impact[0] == null && level.getEntitiesOfClass(SpellProjectile.class, new AABB(start, start).inflate(2),
                    bolt -> bolt.getOwner() == p).isEmpty(), "Blocked exit fired or spawned a projectile");
            level.setBlockAndUpdate(closeWall, oldCloseWall);
            // A partial block below the exit must not get treated as a full cube.
            level.setBlockAndUpdate(jamb, Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            h.assertTrue(delivery.deliver(context(p), action), "Clear path above bottom slab did not launch");
            var bolt = bolt(h, p);
            try {
                for (int i = 0; i < 4 && !bolt.isRemoved(); i++) bolt.tick();
                h.assertTrue(impact[0] != null && Math.abs(impact[0].z - wall.getZ()) < 1e-4,
                        "Projectile did not hit the front of the wall by native collision");
                h.assertTrue(Math.abs(impact[0].x - start.x) < 1e-4,
                        "Projectile did not converge on the point aimed at on the wall");
            } finally {
                SpellProjectiles.drop(bolt);
                bolt.discard();
            }
            level.setBlockAndUpdate(jamb, oldJamb);
            level.setBlockAndUpdate(wall, oldWall);
            var border = level.getWorldBorder();
            double centerX = border.getCenterX(), centerZ = border.getCenterZ(), size = border.getSize();
            try {
                border.setSize(64d);
                border.setCenter(start.x + 32d - .16d, start.z);
                h.assertTrue(border.isWithinBounds(p.getEyePosition().x, p.getEyePosition().z),
                        "Border fixture must leave the player's eye inside");
                h.assertTrue(!delivery.deliver(context(p), action), "Wand launched partly beyond the world border");
            } finally {
                border.setCenter(centerX, centerZ);
                border.setSize(size);
            }
            h.succeed();
        } finally {
            release(p);
            level.setBlockAndUpdate(jamb, oldJamb);
            level.setBlockAndUpdate(wall, oldWall);
            level.setBlockAndUpdate(closeWall, oldCloseWall);
        }
    }

    private static ServerPlayer player(GameTestHelper h, Vec3 start) {
        var p = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "wand-projectile"));
        p.moveTo(start.x, start.y, start.z, 0, 0);
        p.setMainArm(HumanoidArm.RIGHT);
        return p;
    }

    private static void hold(ServerPlayer player, InteractionHand hand) {
        release(player);
        var wand = AkaishiWandItems.createWand("forbidden_hex_wand_tip_copper", "forbidden_hex_wand_handle_wood",
                "forbidden_hex_wand_core_rate_rough");
        player.setItemInHand(hand, wand);
        WandSessionLinks.link(player.getUUID(), wand, MagicSource.DARK, 0f);
        player.startUsingItem(hand);
    }

    private static void release(ServerPlayer player) {
        player.stopUsingItem();
        player.getInventory().clearContent();
        WandSessionLinks.unlink(player.getUUID());
    }

    private static SpellProjectile bolt(GameTestHelper h, ServerPlayer p) {
        List<SpellProjectile> bolts = h.getLevel().getEntitiesOfClass(SpellProjectile.class, p.getBoundingBox().inflate(3),
                bolt -> bolt.getOwner() == p);
        h.assertTrue(bolts.size() == 1, "Expected exactly one wand projectile");
        return bolts.get(0);
    }

    private static MagicContext context(ServerPlayer player) {
        var result = SpellPlans.compile(new SpellInput(List.of("tou"), List.of("chi"), "chi", "dark", 0f, 0));
        var plan = result.plan();
        return new MagicContext(player, player.level(), player.getEyePosition(), "dark", "chi",
                List.of("chi"), List.of("tou"), 6, SpellPlanAdapter.snapshot(plan, plan.operations().get(0)));
    }
}