package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.ExactValue;
import com.example.akaishi.forbidden.magic.rework.LegacyResourceProjection;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class WhiteRitualHarvest {
    static final Map<Item, String> ORES = Map.of(Items.RAW_IRON, "iron", Items.RAW_COPPER, "copper", Items.COAL, "coal");
    static final Map<Item, String> FEEDS = Map.of(Items.WHEAT, "cow", Items.CARROT, "pig", Items.WHEAT_SEEDS, "chicken");
    static final Map<String, EntityType<? extends Animal>> ANIMALS =
            Map.of("cow", EntityType.COW, "pig", EntityType.PIG, "chicken", EntityType.CHICKEN);

    private WhiteRitualHarvest() {}

    static List<BlockPos> crops(ServerLevel level, BlockPos core, Player actor, int limit) {
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.withinManhattan(core, 6, 6, 6)) {
            if (core.distSqr(pos) > 36 || !level.hasChunkAt(pos) || !level.mayInteract(actor, pos)) continue;
            var state = level.getBlockState(pos);
            if (state.getBlock() instanceof CropBlock crop && !crop.isMaxAge(state)
                    && level.getRawBrightness(pos, 0) >= 9 && state.canSurvive(level, pos)) {
                found.add(pos.immutable());
                if (found.size() >= limit) break;
            }
        }
        return found;
    }

    static List<Animal> animals(ServerLevel level, BlockPos core, Player actor) {
        return level.getEntitiesOfClass(Animal.class, new AABB(core).inflate(6), a -> a.isAlive()
                && core.closerToCenterThan(a.position(), 6) && a.getAge() > 0 && level.mayInteract(actor, a.blockPosition())
                && mayTend(actor, a)).stream().sorted(java.util.Comparator.comparingDouble(a ->
                        a.distanceToSqr(core.getX() + 0.5, core.getY() + 0.5, core.getZ() + 0.5))).limit(8).toList();
    }

    static boolean mayTend(Player actor, Animal animal) {
        return !(animal instanceof TamableAnimal pet) || !pet.isTame() || pet.isOwnedBy(actor);
    }

    static List<Player> patients(ServerLevel level, BlockPos core, boolean mana) {
        List<Player> result = new ArrayList<>();
        for (Player player : level.players()) {
            if (player.isSpectator() || !player.isAlive() || !core.closerToCenterThan(player.position(), 6)) continue;
            if (mana) {
                var state = MagicStates.state(player);
                if (state != null && state.poolExact(MagicStates.POOL_WHITE).compareTo(
                        LegacyResourceProjection.importFiniteFloat(state.poolCapacity())) < 0) result.add(player);
            } else {
                var service = SanityServiceImpl.instance();
                if (service.getSan(player) < service.getEffectiveMax(player)) result.add(player);
            }
        }
        return result;
    }

    static void recover(Player player, boolean mana) {
        if (mana) MagicStates.state(player).addPoolExact(MagicStates.POOL_WHITE, ExactValue.of(100));
        else SanityServiceImpl.instance().addSan(player, 8);
    }

    static List<BlockPos> stones(ServerLevel level, BlockPos core, Player actor) {
        List<BlockPos> result = new ArrayList<>();
        for (BlockPos pos : BlockPos.withinManhattan(core.below(3), 3, 2, 3)) {
            if (!level.hasChunkAt(pos) || !level.mayInteract(actor, pos)
                    || !level.getWorldBorder().isWithinBounds(pos)) continue;
            var state = level.getBlockState(pos);
            if (state.is(Blocks.STONE) || state.is(Blocks.DEEPSLATE)) {
                result.add(pos.immutable());
                if (result.size() == 12) break;
            }
        }
        return result;
    }

    static boolean formOre(ServerLevel level, BlockPos core, Player actor, String ore) {
        int formed = 0;
        for (BlockPos pos : stones(level, core, actor)) {
            var previous = level.getBlockState(pos);
            boolean deep = previous.is(Blocks.DEEPSLATE);
            Block replacement = switch (ore) {
                case "coal" -> deep ? Blocks.DEEPSLATE_COAL_ORE : Blocks.COAL_ORE;
                case "copper" -> deep ? Blocks.DEEPSLATE_COPPER_ORE : Blocks.COPPER_ORE;
                case "iron" -> deep ? Blocks.DEEPSLATE_IRON_ORE : Blocks.IRON_ORE;
                default -> throw new IllegalArgumentException("Unknown ore " + ore);
            };
            if (MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, previous, actor))
                    || !level.getBlockState(pos).equals(previous)) continue;
            if (level.setBlockAndUpdate(pos, replacement.defaultBlockState()) && ++formed == 3) break;
        }
        return formed > 0;
    }

    @Nullable
    static BlockPos landing(ServerLevel level, BlockPos core, Player actor, EntityType<? extends Animal> type) {
        if (level.getEntitiesOfClass(Animal.class, new AABB(core).inflate(8), Animal::isAlive).size() >= 12) return null;
        for (BlockPos pos : BlockPos.withinManhattan(core, 3, 1, 3)) {
            if (!level.hasChunkAt(pos) || !level.mayInteract(actor, pos) || !level.getWorldBorder().isWithinBounds(pos)) continue;
            var box = type.getAABB(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            if (level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                    && !level.containsAnyLiquid(box) && level.noCollision(box) && level.isUnobstructed(null, net.minecraft.world.phys.shapes.Shapes.create(box))) {
                return pos.immutable();
            }
        }
        return null;
    }

    static boolean summon(ServerLevel level, BlockPos core, Player actor, String animal) {
        var type = ANIMALS.get(animal);
        var pos = type == null ? null : landing(level, core, actor, type);
        return pos != null && type.spawn(level, pos, MobSpawnType.EVENT) != null;
    }
}
