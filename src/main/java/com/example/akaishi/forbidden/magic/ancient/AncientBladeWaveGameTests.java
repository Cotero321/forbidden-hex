package com.example.akaishi.forbidden.magic.ancient;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class AncientBladeWaveGameTests {
    @GameTest(template = "brewing_empty")
    public static void eikalanduBladeWavePiercesOnceAndStopsAtGlass(GameTestHelper test) {
        var level = test.getLevel();
        var fixture = test.absolutePos(new BlockPos(1, 1, 1));
        var origin = new Vec3(fixture.getX() + .5,
                level.getHeight(Heightmap.Types.MOTION_BLOCKING, fixture.getX(), fixture.getZ()) + 24.5,
                fixture.getZ() + .5);
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "eikalandu-wave"));
        player.moveTo(origin.x, origin.y - .6, origin.z, 0, 0);
        var first = spawn(level, origin, 0, 1.6);
        var second = spawn(level, origin, .8, 3.4);
        var direct = spawn(level, origin, 0, 2.8);
        var beside = spawn(level, origin, 1.5, 3.4);
        var behind = spawn(level, origin, 0, 7.8);
        var wall = BlockPos.containing(origin.add(0, 0, 6));
        var original = level.getBlockState(wall);
        try {
            level.setBlockAndUpdate(wall, Blocks.GLASS.defaultBlockState());
            AncientBladeWave.launch(player, InteractionHand.MAIN_HAND, origin, new Vec3(0, 0, 1), 2, direct, AncientBladeWave.Stroke.FORWARD_CUT, false, 0);
            var tick = new TickEvent.LevelTickEvent(LogicalSide.SERVER, TickEvent.Phase.END, level, () -> true);
            for (int time = 0; time < 10; time++) {
                // Remove i-frames so a repeated sweep of the same pig would be visible.
                first.invulnerableTime = second.invulnerableTime = 0;
                AncientBladeWave.tick(tick);
            }
            test.assertTrue(first.getHealth() == first.getMaxHealth() - 2, "Central target should take exactly one hit");
            test.assertTrue(second.getHealth() == second.getMaxHealth() - 2, "The piercing edge should reach an offset second target");
            test.assertTrue(direct.getHealth() == direct.getMaxHealth(), "Direct melee and its own wave must not stack");
            test.assertTrue(beside.getHealth() == beside.getMaxHealth(), "Wide slash bounds must not damage targets beyond the blade");
            test.assertTrue(behind.getHealth() == behind.getMaxHealth(), "A collision block must stop the wave even if transparent");
        } finally {
            level.setBlockAndUpdate(wall, original);
            List.of(first, second, direct, beside, behind).forEach(Pig::discard);
            player.discard();
        }
        test.succeed();
    }

    private static Pig spawn(ServerLevel level, Vec3 waveOrigin, double x, double z) {
        var pig = EntityType.PIG.create(level);
        pig.setNoAi(true);
        pig.setNoGravity(true);
        pig.moveTo(waveOrigin.add(x, -.45, z));
        level.addFreshEntity(pig);
        return pig;
    }
}
