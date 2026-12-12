package com.example.akaishi.forbidden.ember;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class EmberRitual extends SavedData {
    private final Map<BlockPos, Float> damage = new HashMap<>();
    private final java.util.Set<BlockPos> processed = new java.util.HashSet<>();
    private long tick = Long.MIN_VALUE;
    private static final String FIRE_TIME = "forbidden_hex:crimson_hit";

    private static EmberRitual data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(EmberRitual::load, EmberRitual::new, "forbidden_hex_ember_ritual");
    }

    private static EmberRitual load(CompoundTag tag) {
        var result = new EmberRitual();
        for (Tag value : tag.getList("Stones", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            float amount = entry.getFloat("Damage");
            if (amount > 0 && amount < 80) result.damage.put(BlockPos.of(entry.getLong("Pos")), amount);
        }
        return result;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        var list = new ListTag();
        damage.forEach((pos, amount) -> {
            var entry = new CompoundTag();
            entry.putLong("Pos", pos.asLong());
            entry.putFloat("Damage", amount);
            list.add(entry);
        });
        tag.put("Stones", list);
        return tag;
    }

    @SubscribeEvent
    public static void living(LivingEvent.LivingTickEvent event) {
        LivingEntity trigger = event.getEntity();
        if (!(trigger.level() instanceof ServerLevel level) || level.getGameTime() % 20 != 0
                || !eligible(trigger)) return;
        BlockPos pos = BlockPos.containing(trigger.getX(), trigger.getY() - .01, trigger.getZ());
        if (Math.abs(trigger.getY() - pos.getY() - 1) > .02 || !level.getBlockState(pos).is(Blocks.CRYING_OBSIDIAN)
                || !level.getBlockState(pos.below()).is(Blocks.SOUL_FIRE)) return;
        EmberRitual ritual = data(level);
        long now = level.getGameTime();
        if (ritual.tick != now) {
            ritual.tick = now;
            ritual.processed.clear();
        }
        if (!ritual.processed.add(pos)) return;
        double x = pos.getX(), y = pos.getY() + 1, z = pos.getZ();
        LivingEntity mob = trigger;
        for (var other : level.getEntitiesOfClass(LivingEntity.class, new AABB(x, y-.02, z, x+1, y+.02, z+1))) {
            if (!eligible(other) || Math.abs(other.getY()-y) > .02
                    || !pos.equals(BlockPos.containing(other.getX(), other.getY()-.01, other.getZ()))) continue;
            if (other.distanceToSqr(x+.5, y, z+.5) < mob.distanceToSqr(x+.5, y, z+.5)) mob = other;
        }
        float before = mob.getHealth();
        if (!mob.hurt(level.damageSources().magic(), 4)) return;
        float lost = Math.min(4, before - mob.getHealth());
        if (!(lost > 0) || !level.getBlockState(pos).is(Blocks.CRYING_OBSIDIAN)) return;
        if (ritual.damage.merge(pos, lost, Float::sum) >= 80) {
            if (level.setBlockAndUpdate(pos, EmberGate.STONE.get().defaultBlockState())) ritual.damage.remove(pos);
        }
        ritual.setDirty();
    }

    private static boolean eligible(LivingEntity entity) {
        return !(entity instanceof Player || entity instanceof ArmorStand)
                && entity.isAlive() && !entity.isInvulnerable();
    }

    public static void removed(ServerLevel level, BlockPos pos) {
        EmberRitual ritual = data(level);
        if (ritual.damage.remove(pos) != null) ritual.setDirty();
    }

    @SubscribeEvent
    public static void inspect(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel() instanceof ServerLevel level && event.getItemStack().isEmpty()
                && level.getBlockState(event.getPos()).is(Blocks.CRYING_OBSIDIAN)) {
            EmberGate.tell(event.getEntity(), "progress", data(level).damage.getOrDefault(event.getPos(), 0f));
        }
    }

    static void burn(ServerLevel level, BlockPos pos) {
        double x = pos.getX() + .5, y = pos.getY(), z = pos.getZ() + .5;
        long now = level.getGameTime();
        for (LivingEntity mob : level.getEntitiesOfClass(LivingEntity.class, new AABB(x-2,y,z-2,x+2,y+3,z+2))) {
            AABB box = mob.getBoundingBox();
            double dx = Math.max(0, Math.max(box.minX-x, x-box.maxX));
            double dz = Math.max(0, Math.max(box.minZ-z, z-box.maxZ));
            if (dx*dx + dz*dz > 4 || mob.fireImmune()) continue;
            var state = mob.getPersistentData();
            if (state.contains(FIRE_TIME) && now - state.getLong(FIRE_TIME) < 10) continue;
            state.putLong(FIRE_TIME, now);
            mob.hurt(level.damageSources().inFire(), 2);
        }
    }
}
