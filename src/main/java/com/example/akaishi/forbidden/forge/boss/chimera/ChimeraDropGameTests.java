package com.example.akaishi.forbidden.forge.boss.chimera;

import com.example.akaishi.forbidden.boss.chimera.ChimeraEntity;
import com.example.akaishi.forbidden.boss.chimera.ChimeraHead;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.mixin.BossHealthDataAccess;
import com.example.akaishi.forbidden.familiar.FamiliarContent;
import com.example.akaishi.forbidden.familiar.item.ChimeraDropItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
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
        chimera.setHealth(1F);
        chimera.setNoAi(true);
        chimera.setNoGravity(true);
        chimera.setPos(Vec3.atCenterOf(helper.absolutePos(ORIGIN)));
        helper.assertTrue(helper.getLevel().addFreshEntity(chimera), "Chimera could not be added to the test level");
        AABB area = chimera.getBoundingBox().inflate(8.0D);
        Set<UUID> existing = helper.getLevel().getEntitiesOfClass(ItemEntity.class, area).stream()
                .map(ItemEntity::getUUID).collect(Collectors.toSet());
        try {
            var source = chimera.damageSources().fellOutOfWorld();
            helper.assertTrue(chimera.hurt(source, 100F) && !chimera.isAlive(), "A legal lethal hit must kill Chimera");
            chimera.die(source);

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
            helper.runAfterDelay(25, () -> {
                helper.assertTrue(chimera.isRemoved(), "A legally killed Chimera must complete removal");
                helper.succeed();
            });
        } finally {
            helper.getLevel().getEntitiesOfClass(ItemEntity.class, area, item -> !existing.contains(item.getUUID()))
                    .forEach(ItemEntity::discard);
        }
    }

    @GameTest(template = "source_altar_empty", timeoutTicks = 40)
    public static void healthGuardRejectsExternalWritesAndCapsLegalDamage(GameTestHelper helper) {
        var level = helper.getLevel();
        var chimera = AkaishiForbiddenEntities.CHIMERA.get().create(level);
        var head = AkaishiForbiddenEntities.CHIMERA_HEAD.get().create(level);
        helper.assertTrue(chimera != null && head != null, "Chimera or its hitbox was not registered");
        chimera.setNoAi(true);
        chimera.setNoGravity(true);
        chimera.setPos(Vec3.atCenterOf(helper.absolutePos(ORIGIN)));
        helper.assertTrue(level.addFreshEntity(chimera), "Chimera could not be added");
        head.bind(chimera, ChimeraHead.DRAGON);
        helper.assertTrue(level.addFreshEntity(head), "Chimera hitbox could not be added");

        var source = chimera.damageSources().fellOutOfWorld();
        var healthData = BossHealthDataAccess.forbiddenHex$healthData();
        float initial = chimera.getHealth();
        chimera.setHealth(0);
        chimera.setHealth(Float.NEGATIVE_INFINITY);
        chimera.setHealth(Float.NaN);
        chimera.getEntityData().set(healthData, 0F);
        chimera.getEntityData().assignValues(List.of(SynchedEntityData.DataValue.create(healthData, Float.NaN)));
        chimera.die(source);
        chimera.kill();
        chimera.discard();
        chimera.setRemoved(Entity.RemovalReason.KILLED);
        head.kill();
        head.setRemoved(Entity.RemovalReason.DISCARDED);
        helper.assertTrue(chimera.isAlive() && chimera.getHealth() == initial
                        && chimera.getEntityData().get(healthData) == initial && !head.isRemoved(),
                "Direct mutation removed or damaged a living Chimera or one of its hitboxes");

        Consumer<LivingDamageEvent> inflate = event -> {
            if (event.getEntity() == chimera) event.setAmount(1_000F);
        };
        MinecraftForge.EVENT_BUS.addListener(inflate);
        try {
            helper.assertTrue(chimera.hurt(source, 3F) && chimera.getHealth() == initial - ChimeraEntity.MAX_SINGLE_DAMAGE,
                    "Final health settlement must cap damage changed by Forge listeners");
            chimera.invulnerableTime = 0;
            helper.assertTrue(!chimera.hurt(source, 100F) && chimera.getHealth() == initial - ChimeraEntity.MAX_SINGLE_DAMAGE,
                    "Clearing vanilla invulnerability must not bypass Chimera's hit cooldown");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(inflate);
            chimera.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            head.discard();
        }
        helper.assertTrue(chimera.isRemoved(), "A legitimate chunk unload must still work");
        helper.succeed();
    }
}
