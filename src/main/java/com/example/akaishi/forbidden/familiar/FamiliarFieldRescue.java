package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.core.FamiliarMode;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

import static com.example.akaishi.forbidden.familiar.FamiliarFieldSkills.*;
import static com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill.*;

@Mod.EventBusSubscriber(modid = "forbidden_hex", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FamiliarFieldRescue {
    private FamiliarFieldRescue() {}

    private record Anchor(Vec3 feet, long tick) {}
    static final class Watch {
        BlockPos warnedFire;
        Vec3 previous;
        final ArrayDeque<Anchor> anchors = new ArrayDeque<>();
        Vec3 reelStart;
        Vec3 reelEnd;
        int reelStep;
    }

    static boolean command(FamiliarEntity f, ServerPlayer owner, FamiliarBookSkill skill, BlockPos p) {
        return switch (skill) {
            case SNOW_PROBE -> snow(f, owner, p);
            case TRIPWIRE_TRACE -> tripwire(f, owner, p);
            case AIR_GUIDE -> airGuide(f, owner);
            default -> false;
        };
    }

    static boolean hazard(Level level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.is(BlockTags.FIRE) || CampfireBlock.isLitCampfire(s) || s.getFluidState().is(FluidTags.LAVA);
    }

    private static boolean snow(FamiliarEntity f, ServerPlayer owner, BlockPos p) {
        if (!selected(owner, p, 5)) return false;
        BlockState s = owner.level().getBlockState(p);
        if (!s.is(Blocks.SNOW) && !s.is(Blocks.SNOW_BLOCK) && !s.is(Blocks.POWDER_SNOW)) return false;
        Vec3 delta = Vec3.atCenterOf(p).subtract(owner.position());
        Direction heading = horizontal(delta, owner.getDirection());
        for (int i = 0; i < 3; i++) {
            BlockPos step = p.relative(heading, i);
            if (!loaded(owner, step)) return false;
            BlockState floor = owner.level().getBlockState(step);
            boolean supported = floor.entityCanStandOn(owner.level(), step, owner)
                    || (floor.isAir() || floor.is(Blocks.SNOW)) && owner.level().getBlockState(step.below()).entityCanStandOn(owner.level(), step.below(), owner);
            if (floor.is(Blocks.POWDER_SNOW) || !supported) {
                tell(owner, "第 %d 格落脚不稳 · %s", "Unsafe footing at step %d · %s", i + 1,
                        bearing(owner, owner.position(), Vec3.atCenterOf(step), true));
                return true;
            }
        }
        tell(owner, "前三格雪面可落脚", "Footing holds for the first three blocks");
        return true;
    }

    private static Direction horizontal(Vec3 d, Direction fallback) {
        return d.horizontalDistanceSqr() < .001 ? fallback : Direction.getNearest(d.x, 0, d.z);
    }

    private static boolean connected(BlockState wire, Direction dir) {
        return wire.getValue(switch (dir) {
            case EAST -> BlockStateProperties.EAST;
            case WEST -> BlockStateProperties.WEST;
            case NORTH -> BlockStateProperties.NORTH;
            default -> BlockStateProperties.SOUTH;
        });
    }

    private static boolean tripwire(FamiliarEntity f, ServerPlayer owner, BlockPos p) {
        if (!selected(owner, p, 5)) return false;
        BlockState first = f.level().getBlockState(p);
        if (!first.is(Blocks.TRIPWIRE) || !first.getValue(TripWireBlock.ATTACHED)) return false;
        List<BlockPos> hooks = new ArrayList<>();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (!connected(first, d)) continue;
            for (int i = 1; i <= 8; i++) {
                BlockPos q = p.relative(d, i);
                if (!visible(owner, q) || !visible(f, q)) break;
                BlockState s = f.level().getBlockState(q);
                if (s.is(Blocks.TRIPWIRE_HOOK) && s.getValue(TripWireHookBlock.FACING) == d.getOpposite()
                        && s.getValue(TripWireHookBlock.ATTACHED)) hooks.add(q);
                if (!s.is(Blocks.TRIPWIRE) || !s.getValue(TripWireBlock.ATTACHED) || !connected(s, d)) break;
            }
        }
        return indications(f, owner, TRIPWIRE_TRACE, hooks);
    }

    static void tick(FamiliarEntity f, ServerPlayer owner, Watch w) {
        if (f.hasEquippedSkill(FIRE_WATCH) && f.mode() == FamiliarMode.FOLLOW) fire(f, owner, w);
        else w.warnedFire = null;
        w.previous = owner.position();
        if (f.mode() != FamiliarMode.PASSIVE && ready(f, EXTINGUISH) && owner.isOnFire() && f.distanceToSqr(owner) <= 16
                && !owner.isInLava() && BlockPos.betweenClosedStream(owner.getBoundingBox().deflate(.001))
                    .noneMatch(p -> hazard(owner.level(), p))
                && nearest(f, owner, EXTINGUISH, 4, m -> true)) {
            owner.clearFire();
            spend(f, EXTINGUISH);
        }
        if (f.mode() != FamiliarMode.PASSIVE && ready(f, BLAST_ESCAPE) && f.distanceToSqr(owner) <= 25)
            blast(f, owner);
        if (f.mode() != FamiliarMode.PASSIVE && f.hasEquippedSkill(RESCUE_LINE)) rope(f, owner, w);
        else {
            w.anchors.clear();
            w.reelEnd = null;
        }
    }

    private static void fire(FamiliarEntity f, ServerPlayer owner, Watch w) {
        if (w.previous == null || !owner.onGround() || owner.isPassenger() || f.distanceToSqr(owner) > 256) return;
        Vec3 motion = owner.position().subtract(w.previous).multiply(1, 0, 1);
        if (motion.horizontalDistanceSqr() < 1.0e-5 || motion.horizontalDistanceSqr() > 4) return;
        Vec3 unit = motion.normalize();
        BlockPos previous = owner.blockPosition();
        for (double step = .5; step <= 3; step += .5) {
            BlockPos foot = BlockPos.containing(owner.position().add(unit.scale(step)));
            if (foot.equals(previous)) continue;
            previous = foot;
            if (!loaded(owner, foot)) return;
            BlockPos danger = hazard(owner.level(), foot) ? foot : foot.below();
            if (hazard(owner.level(), danger)) {
                var hit = ray(owner, Vec3.atCenterOf(danger), ClipContext.Fluid.ANY);
                if (!danger.equals(w.warnedFire) && ready(f, FIRE_WATCH)
                        && (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(danger))) {
                    tell(owner, "前方火险 · %s", "Fire ahead · %s", bearing(owner, owner.position(), Vec3.atCenterOf(danger), true));
                    w.warnedFire = danger;
                    spend(f, FIRE_WATCH);
                }
                return;
            }
            if (!owner.level().getBlockState(foot).getCollisionShape(owner.level(), foot).isEmpty()) return;
        }
        w.warnedFire = null;
    }

    /** Node budget per search; a 10-block sphere of open water is ~4.2k cells, each edge a swept collision test. */
    private static final int AIR_GUIDE_NODES = 1536;

    private static boolean airGuide(FamiliarEntity f, ServerPlayer owner) {
        if (!owner.isUnderWater() || f.distanceToSqr(owner) > 100) return false;
        BlockPos origin = owner.blockPosition();
        Map<BlockPos,BlockPos> parent = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        parent.put(origin, origin);
        queue.add(origin);
        BlockPos exit = null;
        while (!queue.isEmpty() && exit == null && parent.size() < AIR_GUIDE_NODES) {
            BlockPos from = queue.removeFirst();
            for (Direction direction : Direction.values()) {
                BlockPos q = from.relative(direction);
                // Cheap block tests first; the swept collision line only for cells that could join the route.
                if (origin.distSqr(q) > 100 || parent.containsKey(q) || !loaded(owner, q)
                        || !(owner.level().getFluidState(q).is(FluidTags.WATER) || breathable(owner, q))
                        || !line(owner, Vec3.atBottomCenterOf(from), Vec3.atBottomCenterOf(q))) continue;
                parent.put(q, from);
                if (breathable(owner, q)) {
                    exit = q;
                    break;
                }
                if (owner.level().getFluidState(q).is(FluidTags.WATER)) queue.addLast(q);
            }
        }
        if (exit == null) {
            explainFailure(owner, "十格内没有找到可呼吸的出口", "No breathable exit within ten blocks");
            return false;
        }
        ArrayDeque<BlockPos> route = new ArrayDeque<>();
        for (BlockPos step = exit; !step.equals(origin); step = parent.get(step)) route.addFirst(step);
        int guideSteps = route.size();
        // Approach the owner's end of the route through water even if the familiar starts around a corner.
        BlockPos frog = f.blockPosition();
        if (!line(owner, f.position(), Vec3.atBottomCenterOf(route.getFirst()))) {
            ArrayDeque<BlockPos> approach = new ArrayDeque<>();
            Map<BlockPos, BlockPos> back = new HashMap<>();
            approach.add(origin);
            back.put(origin, origin);
            while (!approach.isEmpty() && !back.containsKey(frog) && back.size() < AIR_GUIDE_NODES) {
                BlockPos from = approach.removeFirst();
                for (Direction d : Direction.values()) {
                    BlockPos q = from.relative(d);
                    if (back.size() >= AIR_GUIDE_NODES || back.containsKey(q) || origin.distSqr(q) > 100 || !loaded(owner, q)
                            || !owner.level().getFluidState(q).is(FluidTags.WATER)
                            || !line(owner, Vec3.atBottomCenterOf(from), Vec3.atBottomCenterOf(q))) continue;
                    back.put(q, from);
                    approach.addLast(q);
                }
            }
            if (!back.containsKey(frog)) {
                explainFailure(owner, "使魔无法游到这条水路", "The familiar cannot reach this water route");
                return false;
            }
            List<BlockPos> prefix = new ArrayList<>();
            for (BlockPos q = frog; !q.equals(origin); ) {
                q = back.get(q);
                prefix.add(q);
            }
            for (int i = prefix.size() - 1; i >= 0; i--) route.addFirst(prefix.get(i));
        }
        BlockPos destination = exit;
        start(f, AIR_GUIDE, 240, new Job() {
            public boolean tick(FamiliarEntity frog, ServerPlayer player) {
                if (!player.isUnderWater() || route.isEmpty() || !loaded(player, destination) || !breathable(player, destination)) return false;
                BlockPos q = route.getFirst();
                Vec3 point = Vec3.atBottomCenterOf(q);
                if (!loaded(player, q) || !space(player, point) || !q.equals(destination)
                        && !player.level().getFluidState(q).is(FluidTags.WATER)) return false;
                frog.getNavigation().stop();
                frog.getLookControl().setLookAt(point.x, point.y + .3, point.z);
                Vec3 motion = point.subtract(frog.position());
                boolean approaching = route.size() > guideSteps;
                if (motion.lengthSqr() > .6 && (approaching || frog.distanceToSqr(player) <= 16)) {
                    frog.setDeltaMovement(motion.normalize().scale(Math.min(.24, motion.length())));
                } else {
                    frog.setDeltaMovement(Vec3.ZERO);
                    if (motion.lengthSqr() <= .6 && (approaching || point.distanceToSqr(player.position()) <= 4)) route.removeFirst();
                }
                if (frog.tickCount % 15 == 0) tell(player, "向空气出口 · %s", "Air route · %s", bearing(player, player.position(), point, true));
                return !route.isEmpty();
            }
            public void stop(FamiliarEntity frog) { frog.setDeltaMovement(Vec3.ZERO); }
        });
        return true;
    }

    private static boolean breathable(ServerPlayer owner, BlockPos feet) {
        BlockPos head = BlockPos.containing(Vec3.atBottomCenterOf(feet).add(0, owner.getEyeHeight(), 0));
        return loaded(owner, head) && owner.level().isEmptyBlock(head) && owner.level().getFluidState(head).isEmpty()
                && (owner.level().getFluidState(feet).is(FluidTags.WATER) || owner.level().isEmptyBlock(feet));
    }

    private static boolean space(ServerPlayer owner, Vec3 feet) {
        AABB box = owner.getBoundingBox().move(feet.subtract(owner.position())).deflate(1e-6);
        ServerLevel level = owner.serverLevel();
        BlockPos min = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        return !level.isOutsideBuildHeight(min) && !level.isOutsideBuildHeight(max) && level.hasChunksAt(min,max)
                && level.getWorldBorder().isWithinBounds(box) && !level.getBlockCollisions(owner, box).iterator().hasNext();
    }

    private static boolean safeStanding(ServerPlayer owner, Vec3 feet) {
        BlockPos support = BlockPos.containing(feet.add(0, -.01, 0));
        return loaded(owner, support) && owner.level().getBlockState(support).entityCanStandOn(owner.level(), support, owner)
                && !unsafe(owner, support) && !unsafe(owner, BlockPos.containing(feet)) && space(owner, feet);
    }

    private static boolean unsafe(ServerPlayer owner, BlockPos p) {
        BlockState s = owner.level().getBlockState(p);
        return hazard(owner.level(), p) || !s.getFluidState().isEmpty() || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.CACTUS)
                || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.WITHER_ROSE);
    }

    private static void blast(FamiliarEntity f, ServerPlayer owner) {
        ServerLevel level = owner.serverLevel();
        var creepers = level.getEntitiesOfClass(Creeper.class, owner.getBoundingBox().inflate(4),
                c -> c.isAlive() && c.distanceToSqr(owner) <= 16 && (c.getSwellDir() > 0 || c.isIgnited()));
        if (creepers.isEmpty()) return;
        creepers.sort(Comparator.comparingDouble(owner::distanceToSqr));
        if (!nearest(f, owner, BLAST_ESCAPE, 5, m -> true)) return;
        for (Creeper c : creepers) {
            String key = owner.getStringUUID();
            if (c.getPersistentData().getCompound(BLAST_MARK).getBoolean(key)) continue;
            Vec3 step = escape(owner, c);
            if (step == null || !owner.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 40, 1), f)) continue;
            var marked = c.getPersistentData().getCompound(BLAST_MARK);
            marked.putBoolean(key, true);
            c.getPersistentData().put(BLAST_MARK, marked);
            tell(owner, "远离爆心 · %s", "Escape blast · %s", bearing(owner, owner.position(), step, false));
            spend(f, BLAST_ESCAPE);
            return;
        }
    }

    private static final String BLAST_MARK = "forbidden_hex_field_fuse";
    @SubscribeEvent
    public static void fuse(net.minecraftforge.event.entity.living.LivingEvent.LivingTickEvent event) {
        if (event.getEntity() instanceof Creeper c && !c.level().isClientSide() && !c.isIgnited() && c.getSwellDir() <= 0)
            c.getPersistentData().remove(BLAST_MARK);
    }

    private static Vec3 escape(ServerPlayer owner, Creeper c) {
        Vec3 best = null;
        double farthest = c.distanceToSqr(owner);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos step = owner.blockPosition().relative(d);
            Vec3 p = Vec3.atBottomCenterOf(step);
            if (!safeStanding(owner,p) || !line(owner, owner.position(), p)) continue;
            double distance = c.distanceToSqr(p);
            if (distance > farthest) {
                farthest = distance;
                best = p;
            }
        }
        return best;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void suffocation(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer owner) || !event.getSource().is(DamageTypes.IN_WALL)
                || event.getAmount() <= 0 || owner.isSpectator()) return;
        ServerLevel level = owner.serverLevel();
        BlockPos head = BlockPos.containing(owner.getEyePosition());
        BlockState state = level.getBlockState(head);
        if ((!state.is(Blocks.SAND) && !state.is(Blocks.GRAVEL)) || !owner.mayBuild() || !level.mayInteract(owner, head)
                || !owner.mayUseItemAt(head, Direction.UP, owner.getMainHandItem())
                || owner.blockActionRestricted(level, head, owner.gameMode.getGameModeForPlayer())) return;
        FamiliarEntity f = FamiliarBookProtection.closest(owner, SAND_RESCUE, 3, candidate -> true);
        if (f != null && level.getBlockState(head) == state && owner.gameMode.destroyBlock(head) && level.getBlockState(head) != state)
            spend(f, SAND_RESCUE);
    }

    private static boolean line(ServerPlayer owner, Vec3 from, Vec3 to) {
        if (!space(owner, from) || !space(owner, to)) return false;
        AABB body = owner.getBoundingBox().move(from.subtract(owner.position())).deflate(1.0e-6);
        AABB sweep = body.expandTowards(to.subtract(from));
        ServerLevel level = owner.serverLevel();
        if (!level.hasChunksAt(BlockPos.containing(sweep.minX, sweep.minY, sweep.minZ),
                BlockPos.containing(sweep.maxX, sweep.maxY, sweep.maxZ))) return false;
        // Expand each collision shape by the player's dimensions and cast the feet along the actual line.
        for (var shape : level.getBlockCollisions(owner, sweep)) for (AABB obstacle : shape.toAabbs()) {
            AABB blocked = new AABB(obstacle.minX - (body.maxX - from.x), obstacle.minY - (body.maxY - from.y),
                    obstacle.minZ - (body.maxZ - from.z), obstacle.maxX + (from.x - body.minX),
                    obstacle.maxY + (from.y - body.minY), obstacle.maxZ + (from.z - body.minZ));
            if (blocked.clip(from, to).isPresent()) return false;
        }
        return true;
    }

    private static void rope(FamiliarEntity f, ServerPlayer owner, Watch w) {
        long now = now(f);
        while (!w.anchors.isEmpty() && now - w.anchors.peekLast().tick > 120) w.anchors.removeLast();
        if (owner.isFallFlying() || owner.isPassenger() || owner.getAbilities().flying
                || owner.getY() < owner.level().getMinBuildHeight()) {
            w.reelEnd = null;
            return;
        }
        if (w.reelEnd != null) {
            if (owner.position().distanceToSqr(w.reelEnd) > 100 || !safeStanding(owner, w.reelEnd) || !line(owner, owner.position(), w.reelEnd)) {
                w.reelEnd = null;
                return;
            }
            Vec3 next = w.reelStart.lerp(w.reelEnd, ++w.reelStep / 20.0);
            if (!line(owner, owner.position(), next)) { w.reelEnd = null; return; }
            owner.connection.teleport(next.x, next.y, next.z, owner.getYRot(), owner.getXRot());
            owner.setDeltaMovement(Vec3.ZERO);
            owner.fallDistance = 0;
            if (w.reelStep == 20) w.reelEnd = null;
            return;
        }
        if (owner.onGround()) {
            if (safeStanding(owner, owner.position())) {
                if (!w.anchors.isEmpty() && w.anchors.peekFirst().feet.distanceToSqr(owner.position()) < .04) w.anchors.removeFirst();
                w.anchors.addFirst(new Anchor(owner.position(), now));
            }
            return;
        }
        if (owner.fallDistance <= 7 || owner.getDeltaMovement().y >= 0 || f.distanceToSqr(owner) > 36 || !ready(f, RESCUE_LINE)
                || owner.getPersistentData().getLong(ROPE_UNTIL) > now) return;
        Anchor anchor = chooseAnchor(owner, w);
        if (anchor == null || !nearest(f, owner, RESCUE_LINE, 6, other -> {
            State state = existing(other);
            return state != null && (other == f || chooseAnchor(owner, state.rescue) != null);
        })) return;
        w.reelStart = owner.position();
        w.reelEnd = anchor.feet;
        w.reelStep = 0;
        owner.fallDistance = 0;
        owner.setDeltaMovement(Vec3.ZERO);
        owner.getPersistentData().putLong(ROPE_UNTIL, now + RESCUE_LINE.cooldownTicks());
        spend(f, RESCUE_LINE);
    }

    private static final String ROPE_UNTIL = "forbidden_hex_field_rope_until";
    private static Anchor chooseAnchor(ServerPlayer owner, Watch w) {
        long oldest = FamiliarSoulBudget.now(owner) - 120;
        // Runs every falling tick for each candidate rescuer. Up to 120 per-tick anchors sit a fraction of a block
        // apart, so test only one per half block and at most 24 swept lines per call.
        Vec3 lastTested = null;
        int tests = 0;
        for (Anchor anchor : w.anchors) {
            if (anchor.tick < oldest || anchor.feet.distanceToSqr(owner.position()) > 100
                    || lastTested != null && anchor.feet.distanceToSqr(lastTested) < .25) continue;
            if (!safeStanding(owner, anchor.feet)) continue;
            lastTested = anchor.feet;
            if (line(owner, owner.position(), anchor.feet)) return anchor;
            if (++tests >= 24) break;
        }
        return null;
    }
}
