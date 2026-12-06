package com.example.akaishi.forbidden.forge.boss.chimera;

import com.example.akaishi.forbidden.boss.chimera.ChimeraEntity;
import com.example.akaishi.forbidden.boss.chimera.ChimeraHead;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.familiar.FamiliarContent;
import com.example.akaishi.forbidden.familiar.item.ChimeraDropItems;
import com.example.akaishi.forbidden.mixin.AgaitolosHealthDataAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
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
        chimera.setNoAi(true);
        chimera.setNoGravity(true);
        chimera.setHealth(25);
        helper.assertTrue(helper.getLevel().addFreshEntity(chimera), "Chimera could not be added to the test level");
        AABB area = chimera.getBoundingBox().inflate(8.0D);
        Set<UUID> existing = helper.getLevel().getEntitiesOfClass(ItemEntity.class, area).stream()
                .map(ItemEntity::getUUID).collect(Collectors.toSet());
        hitWithAmplifiedDamage(chimera);
        helper.assertTrue(chimera.getHealth() == 5, "Final Forge damage must respect the 20 HP cap");
        hitWithAmplifiedDamage(chimera);
        helper.assertTrue(chimera.getHealth() == 5, "A second hit in the same tick must not spend health");

        helper.runAfterDelay(ChimeraEntity.DAMAGE_INTERVAL_TICKS, () -> {
            hitWithAmplifiedDamage(chimera);
            helper.assertTrue(chimera.isDeadOrDying() && !chimera.isRemoved(), "A legal lethal hit must start departure");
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
            helper.getLevel().getEntitiesOfClass(ItemEntity.class, area, item -> !existing.contains(item.getUUID()))
                    .forEach(ItemEntity::discard);
        });
        helper.runAfterDelay(ChimeraEntity.DAMAGE_INTERVAL_TICKS + 22, () -> {
            helper.assertTrue(chimera.isRemoved(), "The death sequence must finish removing the boss");
            helper.succeed();
        });
    }

    @GameTest(template = "source_altar_empty")
    public static void foreignHealthWritesCannotRemoveChimeraOrHead(GameTestHelper helper) {
        var chimera = AkaishiForbiddenEntities.CHIMERA.get().create(helper.getLevel());
        var head = AkaishiForbiddenEntities.CHIMERA_HEAD.get().create(helper.getLevel());
        helper.assertTrue(chimera != null && head != null, "Chimera or head registration missing");
        chimera.setPos(Vec3.atCenterOf(helper.absolutePos(ORIGIN)));
        chimera.setHealth(40);
        helper.assertTrue(helper.getLevel().addFreshEntity(chimera), "Chimera could not be added to the test level");
        try {
            head.bind(chimera, ChimeraHead.DRAGON);
            helper.assertTrue(helper.getLevel().addFreshEntity(head), "Chimera head could not be added");
            var healthData = AgaitolosHealthDataAccess.forbiddenHex$healthData();
            chimera.setHealth(0);
            chimera.setHealth(Float.NEGATIVE_INFINITY);
            chimera.setHealth(Float.NaN);
            chimera.getEntityData().set(healthData, 0.0F);
            chimera.die(chimera.damageSources().generic());
            chimera.kill();
            chimera.discard();
            chimera.setRemoved(Entity.RemovalReason.KILLED);
            chimera.setRemoved(Entity.RemovalReason.DISCARDED);
            head.kill();
            head.discard();
            head.setRemoved(Entity.RemovalReason.KILLED);
            helper.assertTrue(chimera.isAlive() && chimera.getHealth() == 40.0F
                            && chimera.getEntityData().get(healthData) == 40.0F && !head.isRemoved(),
                    "External health, death, or removal calls changed a live encounter");
            helper.succeed();
        } finally {
            head.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            chimera.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        }
    }

    private static void hitWithAmplifiedDamage(ChimeraEntity chimera) {
        Consumer<LivingDamageEvent> amplify = event -> {
            if (event.getEntity() == chimera) event.setAmount(Float.MAX_VALUE);
        };
        MinecraftForge.EVENT_BUS.addListener(amplify);
        try {
            chimera.hurt(chimera.damageSources().generic(), 10);
        } finally {
            MinecraftForge.EVENT_BUS.unregister(amplify);
        }
    }
}
