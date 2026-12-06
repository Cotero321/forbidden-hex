package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.eventbus.api.Event;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import static com.example.akaishi.forbidden.familiar.FamiliarFieldSkills.*;
import static com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill.*;

final class FamiliarFieldFarm {
    private FamiliarFieldFarm() {}
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    static boolean command(FamiliarEntity f, ServerPlayer owner, FamiliarBookSkill skill, BlockPos p, Entity target) {
        if (skill == WOOL_SHEAR) return shear(owner, target);
        if (!selected(owner, p, 8)) return false;
        ServerLevel level = owner.serverLevel();
        BlockState state = level.getBlockState(p);
        return switch (skill) {
            case RIPE_GRAIN -> state.is(Blocks.FARMLAND) && indications(f, owner, skill, nearby(owner, p, 5,
                    q -> ripeCrop(level.getBlockState(q))).stream().limit(3).toList());
            case SEED_ROW -> seedRow(owner, p);
            case HERD_HOME -> herd(f, owner, p);
            case HONEY_SCOUT -> honey(f, owner, p);
            case FRUIT_PICK -> fruit(owner, p, state);
            case HARVEST_ROW -> harvest(owner, p, state);
            default -> false;
        };
    }

    private static List<BlockPos> nearby(ServerPlayer owner, BlockPos center, int radius, Predicate<BlockPos> test) {
        List<BlockPos> list = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-radius,-radius,-radius), center.offset(radius,radius,radius))) {
            if (center.distSqr(p) <= radius * radius && loaded(owner, p) && test.test(p)) list.add(p.immutable());
        }
        list.sort(Comparator.comparingDouble(center::distSqr));
        return list;
    }

    private static boolean ripeCrop(BlockState state) {
        return (state.is(Blocks.WHEAT) || state.is(Blocks.CARROTS) || state.is(Blocks.POTATOES) || state.is(Blocks.BEETROOTS))
                && ((CropBlock)state.getBlock()).isMaxAge(state);
    }

    private static int slot(ServerPlayer owner, Predicate<ItemStack> match) {
        Inventory inv = owner.getInventory();
        for (int i = 0; i < inv.items.size(); i++) if (!inv.items.get(i).isEmpty() && match.test(inv.items.get(i))) return i;
        return -1;
    }

    // Vanilla and protection mods must see the real tool in the declared hand. Restore both slots, including wear.
    private static boolean withTool(ServerPlayer owner, int slot, BooleanSupplier action) {
        Inventory inv = owner.getInventory();
        int main = inv.selected;
        if (slot == main) return action.getAsBoolean();
        ItemStack held = inv.items.get(main);
        inv.items.set(main, inv.items.get(slot));
        inv.items.set(slot, held);
        try {
            return action.getAsBoolean();
        } finally {
            ItemStack used = inv.items.get(main);
            inv.items.set(main, inv.items.get(slot));
            inv.items.set(slot, used);
            inv.setChanged();
        }
    }

    private static BlockHitResult top(BlockPos p) {
        return new BlockHitResult(Vec3.atBottomCenterOf(p.above()), Direction.UP, p, false);
    }

    private static boolean mayFarm(ServerPlayer owner, BlockPos p, ItemStack used) {
        return loaded(owner, p) && owner.mayBuild() && owner.level().mayInteract(owner, p)
                && owner.mayUseItemAt(p, Direction.UP, used);
    }

    private static boolean count(ServerPlayer owner, int count) {
        if (count == 0) explainFailure(owner, "本次作业完成 0 处", "No work completed");
        else tell(owner, "已完成 %d 处", "Completed: %d", count);
        return count > 0;
    }

    private static boolean seedRow(ServerPlayer owner, BlockPos p) {
        ServerLevel level = owner.serverLevel();
        ItemStack sample = owner.getOffhandItem();
        if (!(sample.getItem() instanceof BlockItem item) || !(item.getBlock() instanceof CropBlock)) return false;
        int planted = 0;
        for (int i = 0; i < 3; i++) {
            BlockPos soil = p.relative(owner.getDirection(), i);
            int slot = slot(owner, s -> ItemStack.isSameItemSameTags(s, sample));
            if (slot < 0 || !mayFarm(owner, soil, sample) || !mayFarm(owner, soil.above(), sample)
                    || !level.getBlockState(soil).is(Blocks.FARMLAND) || !level.isEmptyBlock(soil.above())) break;
            boolean plantedHere = withTool(owner, slot, () -> {
                ItemStack seeds = owner.getMainHandItem();
                int before = seeds.getCount();
                owner.gameMode.useItemOn(owner, level, seeds, HAND, top(soil));
                boolean grew = level.getBlockState(soil.above()).is(item.getBlock());
                // Creative useItemOn restores the count on purpose; only consume what survival would have.
                if (grew && seeds.getCount() == before && !owner.getAbilities().instabuild) seeds.shrink(1);
                return grew;
            });
            if (!plantedHere) break;
            planted++;
        }
        return count(owner, planted);
    }

    private static boolean shear(ServerPlayer owner, Entity target) {
        if (!(target instanceof Sheep first) || !identifies(owner, first, 4) || !first.readyForShearing()) return false;
        int tool = slot(owner, s -> s.is(Items.SHEARS));
        if (tool < 0) return count(owner, 0);
        var sheep = owner.level().getEntitiesOfClass(Sheep.class, owner.getBoundingBox().inflate(4),
                s -> identifies(owner, s, 4) && s.getColor() == first.getColor() && s.readyForShearing());
        sheep.sort(Comparator.comparingDouble(first::distanceToSqr));
        int done = 0;
        for (Sheep s : sheep) {
            if (done == 2 || !owner.getInventory().getItem(tool).is(Items.SHEARS)) break;
            if (!owner.level().mayInteract(owner, s.blockPosition())) continue;
            boolean sheared = withTool(owner, tool, () -> {
                owner.interactOn(s, HAND);
                return s.isSheared();
            });
            if (sheared) done++;
        }
        return count(owner, done);
    }

    private static boolean matureFruit(BlockState s) {
        return s.is(Blocks.SWEET_BERRY_BUSH) && s.getValue(SweetBerryBushBlock.AGE) == 3 || CaveVines.hasGlowBerries(s);
    }

    private static boolean fruit(ServerPlayer owner, BlockPos p, BlockState sample) {
        if (!matureFruit(sample)) return false;
        ServerLevel level = owner.serverLevel();
        int picked = 0;
        for (BlockPos q : nearby(owner, p, 5, pos -> {
            BlockState s = level.getBlockState(pos);
            return matureFruit(s) && s.is(Blocks.SWEET_BERRY_BUSH) == sample.is(Blocks.SWEET_BERRY_BUSH);
        })) {
            BlockState s = level.getBlockState(q);
            if (!mayFarm(owner, q, owner.getMainHandItem())) continue;
            var event = ForgeHooks.onRightClickBlock(owner, HAND, q, top(q));
            if (event.isCanceled() || event.getUseBlock() == Event.Result.DENY || level.getBlockState(q) != s) continue;
            if (s.use(level, owner, HAND, top(q)).consumesAction() && !matureFruit(level.getBlockState(q))) picked++;
            if (picked == 3) break;
        }
        return count(owner, picked);
    }

    private static boolean harvest(ServerPlayer owner, BlockPos p, BlockState sample) {
        if (!ripeCrop(sample)) return false;
        int harvested = 0;
        for (int i = 0; i < 5; i++) {
            BlockPos q = p.relative(owner.getDirection(), i);
            if (!loaded(owner, q) || owner.level().getBlockState(q) != sample) break;
            if (harvestOne(owner, q, sample)) harvested++;
        }
        return count(owner, harvested);
    }

    private static boolean harvestOne(ServerPlayer owner, BlockPos p, BlockState crop) {
        ServerLevel level = owner.serverLevel();
        ItemStack held = owner.getMainHandItem();
        if (!mayFarm(owner, p, held) || !mayFarm(owner, p.below(), held)
                || owner.blockActionRestricted(level, p, owner.gameMode.getGameModeForPlayer())
                || !level.getBlockState(p.below()).is(Blocks.FARMLAND)) return false;
        int xp = ForgeHooks.onBlockBreakEvent(level, owner.gameMode.getGameModeForPlayer(), owner, p);
        if (xp < 0 || level.getBlockState(p) != crop) return false;
        List<ItemStack> loot = level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)
                ? Block.getDrops(crop, level, p, null, owner, held) : List.of();
        Item seed = crop.getBlock().getCloneItemStack(level, p, crop).getItem();
        ItemStack reserve = loot.stream().filter(s -> s.is(seed) && !s.isEmpty()).findFirst().orElse(ItemStack.EMPTY);
        int fromBag = reserve.isEmpty() ? slot(owner, s -> s.is(seed)) : -1;
        if (reserve.isEmpty() && fromBag < 0) return false;
        var click = ForgeHooks.onRightClickBlock(owner, HAND, p.below(), top(p.below()));
        if (click.isCanceled() || click.getUseItem() == Event.Result.DENY || level.getBlockState(p) != crop) return false;

        // Stage the replanted crop without notifying neighbours. Commit seed and loot only after the place hook.
        BlockState young = ((CropBlock)crop.getBlock()).getStateForAge(0);
        var snapshot = BlockSnapshot.create(level.dimension(), level, p);
        if (!young.canSurvive(level, p) || !level.setBlock(p, young, Block.UPDATE_KNOWN_SHAPE)) return false;
        if (ForgeEventFactory.onBlockPlace(owner, snapshot, Direction.UP) || level.getBlockState(p) != young
                || reserve.isEmpty() && !owner.getInventory().getItem(fromBag).is(seed)) {
            if (level.getBlockState(p) == young) snapshot.restore(true, false);
            return false;
        }
        (reserve.isEmpty() ? owner.getInventory().getItem(fromBag) : reserve).shrink(1);
        owner.getInventory().setChanged();
        for (ItemStack drop : loot) if (!drop.isEmpty()) Block.popResource(level, p, drop);
        crop.spawnAfterBreak(level, p, held, false);
        if (xp > 0) crop.getBlock().popExperience(level, p, xp);
        level.sendBlockUpdated(p, crop, young, Block.UPDATE_ALL);
        level.updateNeighborsAt(p, young.getBlock());
        level.levelEvent(2001, p, Block.getId(crop));
        level.gameEvent(owner, GameEvent.BLOCK_DESTROY, p);
        level.gameEvent(owner, GameEvent.BLOCK_PLACE, p);
        return true;
    }

    private static boolean honey(FamiliarEntity f, ServerPlayer owner, BlockPos center) {
        ServerLevel level = owner.serverLevel();
        var hives = nearby(owner, center, 6, q -> {
            BlockState s = level.getBlockState(q);
            return s.getBlock() instanceof BeehiveBlock && s.getValue(BeehiveBlock.HONEY_LEVEL) == 5 && visible(f, q);
        });
        if (hives.isEmpty()) return false;
        BlockPos hive = hives.get(0);
        Path path = f.getNavigation().createPath(hive, 1);
        if (path == null || !path.canReach()) return false;
        boolean smoky = CampfireBlock.isSmokeyPos(level, hive);
        tell(owner, smoky ? "满蜜，营火烟有效 · %s" : "满蜜，无有效营火烟 · %s",
                smoky ? "Full hive, campfire smoke · %s" : "Full hive, no campfire smoke · %s",
                bearing(owner, owner.position(), Vec3.atCenterOf(hive), true));
        start(f, HONEY_SCOUT, 240, new Job() {
            int waited;
            public boolean tick(FamiliarEntity familiar, ServerPlayer player) {
                if (!loaded(familiar, hive) || !(level.getBlockState(hive).getBlock() instanceof BeehiveBlock)) return false;
                if (hive.closerToCenterThan(familiar.position(), 2.5)) {
                    familiar.getNavigation().stop();
                    waited++;
                } else {
                    waited = 0;
                    familiar.getNavigation().moveTo(hive.getX()+.5, hive.getY(), hive.getZ()+.5, 1);
                }
                return waited < 80;
            }
            public void stop(FamiliarEntity familiar) { familiar.getNavigation().stop(); }
        });
        f.getNavigation().moveTo(path, 1);
        return true;
    }

    private static boolean openGate(ServerPlayer owner, BlockPos pos) {
        if (!loaded(owner, pos)) return false;
        BlockState s = owner.level().getBlockState(pos);
        return s.getBlock() instanceof FenceGateBlock && s.getValue(FenceGateBlock.OPEN);
    }

    private static boolean herd(FamiliarEntity f, ServerPlayer owner, BlockPos gate) {
        if (!openGate(owner, gate)) return false;
        var animals = owner.level().getEntitiesOfClass(Animal.class, new AABB(gate).inflate(8),
                a -> (a instanceof Cow || a instanceof Sheep) && gate.closerToCenterThan(a.position(), 8)
                        && food(owner, a) && movable(owner, a));
        animals.sort(Comparator.comparingDouble(a -> gate.distToCenterSqr(a.position())));
        if (animals.isEmpty()) return false;
        Direction axis = owner.level().getBlockState(gate).getValue(FenceGateBlock.FACING);
        Set<BlockPos> front = enclosure(owner, gate.relative(axis), gate);
        Set<BlockPos> back = enclosure(owner, gate.relative(axis.getOpposite()), gate);
        if (front.isEmpty() && back.isEmpty()) return false;
        List<Walk> group = new ArrayList<>();
        for (Animal a : animals) {
            if (!group.isEmpty() && a.getType() != group.get(0).animal.getType()) continue;
            double side = Vec3.atCenterOf(gate).subtract(a.position()).dot(Vec3.atLowerCornerOf(axis.getNormal()));
            Direction into = side >= 0 ? axis : axis.getOpposite();
            Set<BlockPos> pen = into == axis ? front : back;
            if (pen.isEmpty() || pen.contains(a.blockPosition())) continue;
            BlockPos dest = gate.relative(into, 2);
            if (!pen.contains(dest)) dest = gate.relative(into);
            if (!group.isEmpty() && !group.get(0).destination.equals(dest)) continue;
            Path path = a.getNavigation().createPath(dest, 0);
            if (path == null || !path.canReach() || !through(path, gate)) continue;
            group.add(new Walk(a, dest, path));
            if (group.size() >= 3) break;
        }
        return guide(f, owner, HERD_HOME, group, gate, 160);
    }

    private static boolean through(Path path, BlockPos gate) {
        for (int i = 0; i < path.getNodeCount(); i++) if (path.getNodePos(i).equals(gate)) return true;
        return false;
    }

    private static boolean food(ServerPlayer owner, Animal a) {
        return a.isFood(owner.getMainHandItem()) || a.isFood(owner.getOffhandItem());
    }

    private static boolean movable(ServerPlayer owner, Animal a) {
        return a.isAlive() && !a.isPassenger() && !a.isVehicle() && !a.isLeashed() && owner.level().mayInteract(owner, a.blockPosition());
    }

    static boolean setPen(FamiliarEntity f, ServerPlayer owner, BlockPos ground) {
        if (!selected(owner, ground, 10) || !owner.level().mayInteract(owner, ground)) return false;
        BlockPos point = ground.above();
        if (!safePenFloor(f, point)) return false;
        data(f).putLong("pen", point.asLong());
        data(f).putString("penDimension", f.level().dimension().location().toString());
        tell(owner, "已登记牧场避险点", "Flock refuge recorded");
        return true;
    }

    private static boolean safePenFloor(FamiliarEntity f, BlockPos p) {
        return loaded(f, p) && f.level().getBlockState(p.below()).isFaceSturdy(f.level(), p.below(), Direction.UP)
                && !f.level().getBlockCollisions(null, new AABB(p).inflate(-.05, 0, -.05).expandTowards(0,.4,0)).iterator().hasNext()
                && !FamiliarFieldRescue.hazard(f.level(), p) && !FamiliarFieldRescue.hazard(f.level(), p.below());
    }

    // Trace the reachable floor inside a fence. For entry orders only, treat the selected open gate as the boundary.
    private static Set<BlockPos> enclosure(ServerPlayer owner, BlockPos start, BlockPos entry) {
        ServerLevel level = owner.serverLevel();
        if (!loaded(owner, start) || !floor(level, start)) return Set.of();
        Set<BlockPos> inside = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        inside.add(start);
        boolean fence = false;
        while (!queue.isEmpty()) {
            BlockPos p = queue.removeFirst();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos q = p.relative(d);
                if (inside.contains(q)) continue;
                if (!loaded(owner, q)) return Set.of();
                BlockState s = level.getBlockState(q);
                if (q.equals(entry) || s.is(BlockTags.FENCES) || s.is(BlockTags.WALLS)
                        || s.getBlock() instanceof FenceGateBlock && !s.getValue(FenceGateBlock.OPEN)) {
                    fence = true;
                    continue;
                }
                if (!floor(level, q)) {
                    if (floor(level, q.above()) && level.getBlockState(p.above(2)).getCollisionShape(level, p.above(2)).isEmpty())
                        q = q.above();
                    else if (floor(level, q.below())) q = q.below();
                    else if (s.getCollisionShape(level, q).isEmpty() && level.isEmptyBlock(q.above())) return Set.of();
                    else continue;
                }
                if (Math.abs(q.getX() - start.getX()) > 32 || Math.abs(q.getZ() - start.getZ()) > 32
                        || Math.abs(q.getY() - start.getY()) > 8 || inside.size() >= 2048) return Set.of();
                if (inside.add(q.immutable())) queue.add(q);
            }
        }
        return fence ? inside : Set.of();
    }

    private static boolean floor(ServerLevel level, BlockPos feet) {
        return level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()
                && level.getFluidState(feet).isEmpty();
    }

    static void alarm(FamiliarEntity f, ServerPlayer owner) {
        CompoundTag tag = data(f);
        if (!tag.contains("pen") || !tag.getString("penDimension").equals(f.level().dimension().location().toString())
                || f.distanceToSqr(owner) > 256) return;
        long now = FamiliarSoulBudget.now(f);
        if (tag.getLong("alarmRetry") > now) return;
        BlockPos dest = BlockPos.of(tag.getLong("pen"));
        if (!safePenFloor(f, dest)) return;
        var threats = f.level().getEntitiesOfClass(Mob.class, f.getBoundingBox().inflate(10),
                m -> m instanceof Enemy && m.distanceToSqr(f) <= 100 && m.getTarget() instanceof Animal a
                        && livestock(a) && a.distanceToSqr(f) <= 100 && movable(owner, a));
        if (threats.isEmpty()) return;
        Set<BlockPos> pen = enclosure(owner, dest, null);
        for (Mob threat : threats) {
            Animal victim = (Animal)threat.getTarget();
            if (!pen.contains(victim.blockPosition())) continue;
            var group = new ArrayList<Walk>();
            var animals = f.level().getEntitiesOfClass(Animal.class, f.getBoundingBox().inflate(10),
                    a -> livestock(a) && pen.contains(a.blockPosition()) && a.distanceToSqr(f) <= 100 && movable(owner, a));
            animals.sort(Comparator.comparingDouble(victim::distanceToSqr));
            for (Animal a : animals) {
                Path path = a.getNavigation().createPath(dest, 0);
                if (path != null && path.canReach() && !dest.closerToCenterThan(a.position(), 1.3))
                    group.add(new Walk(a, dest, path));
                else if (a == victim && (path == null || !path.canReach())) break;
                if (group.size() == 4) break;
            }
            if (guide(f, owner, FLOCK_BELL, group, null, 100)) {
                tell(owner, "牧场警报 · %s", "Flock under attack · %s", bearing(owner, f.position(), threat.position(), true));
                spend(f, FLOCK_BELL);
                return;
            }
        }
        // Threats present but nobody could be guided: back off instead of re-flooding the pen and re-pathing every 10 ticks.
        tag.putLong("alarmRetry", now + 60);
    }

    private static boolean livestock(Animal a) {
        return a instanceof Cow || a instanceof Sheep || a instanceof Pig || a instanceof Chicken;
    }

    private record Walk(Animal animal, BlockPos destination, Path path) {
        void stop() { if (animal.getNavigation().getPath() == path) animal.getNavigation().stop(); }
    }

    private static boolean guide(FamiliarEntity f, ServerPlayer owner, FamiliarBookSkill skill, List<Walk> group, BlockPos gate, int ticks) {
        group.removeIf(w -> !w.animal.getNavigation().moveTo(w.path, 1));
        if (group.isEmpty()) return false;
        start(f, skill, ticks, new Job() {
            public boolean tick(FamiliarEntity familiar, ServerPlayer player) {
                if (gate != null && (!openGate(player, gate) || !gate.closerToCenterThan(player.position(), 12))) return false;
                Iterator<Walk> iterator = group.iterator();
                while (iterator.hasNext()) {
                    Walk w = iterator.next();
                    Animal a = w.animal;
                    if (a.level() != player.level() || !movable(player, a) || !loaded(player, w.destination)
                            || w.destination.closerToCenterThan(a.position(), 1.3) || gate != null && !food(player, a)) {
                        w.stop();
                        iterator.remove();
                    } else if (a.getNavigation().getPath() != w.path) {
                        if (!a.getNavigation().moveTo(w.path, 1)) iterator.remove();
                    }
                }
                return !group.isEmpty();
            }
            public void stop(FamiliarEntity familiar) { group.forEach(Walk::stop); }
        });
        return true;
    }
}
