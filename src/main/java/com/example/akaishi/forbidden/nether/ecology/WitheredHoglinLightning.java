package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.mixin.LightningVisualOnlyAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraftforge.event.ForgeEventFactory;

/** Called from the real bolt's Forge-approved target hit, before normal failed-hit lightning damage. */
final class WitheredHoglinLightning {
    private WitheredHoglinLightning() { }

    static boolean isReal(LightningBolt bolt) {
        return !((LightningVisualOnlyAccessor) bolt).forbiddenHex$isVisualOnly();
    }

    static boolean convert(WitheredHoglinEntity living, ServerLevel level, LightningBolt bolt) {
        if (!living.isAlive() || living.isInvulnerableTo(living.damageSources().lightningBolt())
                || level.getDifficulty() == Difficulty.PEACEFUL) return false;
        var type = AkaishiForbiddenEntities.WITHERED_ZOGLIN.get();
        var box = type.getDimensions().makeBoundingBox(living.getX(), living.getY(), living.getZ());
        BlockPos min = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.containing(box.maxX - 1.0E-7, box.maxY - 1.0E-7, box.maxZ - 1.0E-7);
        if (level.isOutsideBuildHeight(min) || level.isOutsideBuildHeight(max)
                || !level.hasChunksAt(min, max) || !level.getWorldBorder().isWithinBounds(box)
                || !level.noCollision(living, box) || level.containsAnyLiquid(box)) return false;
        if (!ForgeEventFactory.canLivingConvert(living, type, delay -> { })) return false;
        var transformed = type.create(level);
        if (transformed == null) return false;
        transformed.moveTo(living.getX(), living.getY(), living.getZ(), living.getYRot(), living.getXRot());
        transformed.setYHeadRot(living.getYHeadRot());
        transformed.setYBodyRot(living.yBodyRot);
        transformed.setCustomName(living.getCustomName());
        transformed.setCustomNameVisible(living.isCustomNameVisible());
        if (living.isPersistenceRequired()) transformed.setPersistenceRequired();
        transformed.setSilent(living.isSilent());
        transformed.setNoAi(living.isNoAi());
        transformed.setInvulnerable(living.isInvulnerable());
        transformed.setHealth(transformed.getMaxHealth() * living.getHealth() / living.getMaxHealth());
        for (var slot : EquipmentSlot.values()) {
            var stack = living.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                transformed.setItemSlot(slot, stack.copy());
                transformed.setDropChance(slot, living.equipmentDropChance(slot));
            }
        }
        transformed.ignoreBirthBolt(bolt.getUUID());
        // An entity-join listener may reject the replacement. Keep the original intact until accepted.
        if (!level.addFreshEntity(transformed)) return false;
        living.discard();
        ForgeEventFactory.onLivingConvert(living, transformed);
        return true;
    }
}
