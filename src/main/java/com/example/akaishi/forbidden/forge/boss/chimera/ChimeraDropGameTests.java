package com.example.akaishi.forbidden.forge.boss.chimera;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.familiar.FamiliarContent;
import com.example.akaishi.forbidden.familiar.item.ChimeraDropItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ChimeraDropGameTests {
    private static final BlockPos ORIGIN = new BlockPos(7, 3, 7);

    private ChimeraDropGameTests() { }

    @GameTest(template = "source_altar_empty", timeoutTicks = 100)
    public static void deathDropsCoreHideAndHeartOnce(GameTestHelper helper) {
        var chimera = AkaishiForbiddenEntities.CHIMERA.get().create(helper.getLevel());
        helper.assertTrue(chimera != null, "Chimera entity factory returned null");
        chimera.setPos(Vec3.atCenterOf(helper.absolutePos(ORIGIN)));
        helper.assertTrue(helper.getLevel().addFreshEntity(chimera), "Chimera could not be added to the test level");
        AABB area = chimera.getBoundingBox().inflate(8.0D);
        Set<UUID> existing = helper.getLevel().getEntitiesOfClass(ItemEntity.class, area).stream()
                .map(ItemEntity::getUUID).collect(Collectors.toSet());
        try {
            chimera.setHealth(0.0F);
            chimera.die(chimera.damageSources().generic());
            chimera.die(chimera.damageSources().generic());

            int cores = 0;
            int hides = 0;
            int hearts = 0;
            for (ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class, area,
                    entity -> !existing.contains(entity.getUUID()))) {
                ItemStack stack = item.getItem();
                if (stack.is(FamiliarContent.CHIMERA_CORE.get())) cores += stack.getCount();
                if (stack.is(ChimeraDropItems.HIDE.get())) hides += stack.getCount();
                if (stack.is(ChimeraDropItems.HEART.get())) hearts += stack.getCount();
            }
            helper.assertTrue(cores == 1 && hides == 16 && hearts == 1,
                    "Expected core x1, hide x16 and heart x1; got " + cores + ", " + hides + ", " + hearts);
            helper.succeed();
        } finally {
            helper.getLevel().getEntitiesOfClass(ItemEntity.class, area, item -> !existing.contains(item.getUUID()))
                    .forEach(ItemEntity::discard);
            chimera.discard();
        }
    }
}
