package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.boss.guard.GuardedBoss;
import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.core.FamiliarMode;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipBlockStateContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.VanillaGameEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.example.akaishi.forbidden.familiar.FamiliarFieldSkills.*;
import static com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill.*;

@Mod.EventBusSubscriber(modid = "forbidden_hex", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FamiliarFieldScout {
    private FamiliarFieldScout() {}
    private static final Set<FamiliarEntity> LISTENERS = new HashSet<>();

    static void clearServerState() {
        LISTENERS.clear();
    }

    static final class Watch {
        final Set<UUID> reported = new HashSet<>();
        UUID enemy;
        boolean wasVisible;
    }

    static boolean command(FamiliarEntity f, ServerPlayer owner, FamiliarBookSkill skill, BlockPos p, Entity target) {
        switch (skill) {
            case SCENT_TRAIL -> {
                if (!(target instanceof Animal animal) || !identifies(owner, animal, 10) || !f.hasLineOfSight(animal)) return false;
                start(f, skill, Integer.MAX_VALUE, new Trail(animal, f));
            }
            case WALL_ECHO -> { return wall(f, owner, p); }
            case ORE_SIGHT -> { return ores(f, owner, p); }
            case POLLEN_TRAIL -> {
                if (!(target instanceof Bee bee) || !bee.hasNectar() || !identifies(owner, bee, 6) || !f.hasLineOfSight(bee)
                        || bee.distanceToSqr(owner) > 256) return false;
                start(f, skill, 240, new Pollen(bee));
                LISTENERS.add(f);
            }
            case HOMEWARD_MARKS -> { return p == null && target == null && home(f, owner); }
            case TREMOR_WATCH -> {
                start(f, skill, 160, new Listening());
                LISTENERS.add(f);
            }
            default -> { return false; }
        }
        return true;
    }

    private record Step(Vec3 point, long time) {}
    private static final class Trail implements Job {
        final UUID id;
        final ArrayDeque<Step> steps = new ArrayDeque<>();
        Vec3 last;
        Vec3 facing;
        long seen;

        Trail(Animal animal, FamiliarEntity f) {
            id = animal.getUUID();
            last = animal.position();
            facing = animal.getLookAngle();
            seen = now(f);
            steps.add(new Step(last, seen));
        }

        public boolean tick(FamiliarEntity f, ServerPlayer owner) {
            Entity animal = owner.serverLevel().getEntity(id);
            if (animal == null || !animal.isAlive()) return false;
            long time = now(f);
            while (!steps.isEmpty() && time - steps.peekFirst().time() > 400) steps.removeFirst();
            if (animal.onGround() && f.distanceToSqr(animal) <= 16 * 16 && !animal.isInvisible() && f.hasLineOfSight(animal)) {
                seen = time;
                if (animal.position().distanceToSqr(last) >= .64) {
                    facing = animal.position().subtract(last).normalize();
                    last = animal.position();
                    steps.addLast(new Step(last, time));
                }
            }
            if (time - seen > 400) return false;
            while (!steps.isEmpty() && f.position().distanceToSqr(steps.peekFirst().point()) < 1.5) steps.removeFirst();
            Vec3 p = steps.isEmpty() ? last : steps.peekFirst().point();
            if (f.position().distanceToSqr(p) > 1.5) f.getNavigation().moveTo(p.x, p.y, p.z, 1);
            else {
                f.getNavigation().stop();
                Vec3 aim = f.getEyePosition().add(facing.scale(3));
                f.getLookControl().setLookAt(aim.x, aim.y, aim.z);
                if (time > seen && steps.isEmpty()) return false;
            }
            return true;
        }
        public void stop(FamiliarEntity f) { f.getNavigation().stop(); }
    }

    private static boolean wall(FamiliarEntity f, ServerPlayer owner, BlockPos p) {
        if (!selected(owner, p, 4)) return false;
        BlockState stone = f.level().getBlockState(p);
        if (!stone.is(BlockTags.BASE_STONE_OVERWORLD) && !stone.is(BlockTags.BASE_STONE_NETHER)) return false;
        BlockHitResult hit = ray(owner, Vec3.atCenterOf(p), ClipContext.Fluid.NONE);
        if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(p)) return false;
        Direction into = hit.getDirection().getOpposite();
        boolean air = false;
        for (int i = 1; i <= 5; i++) {
            BlockPos sample = p.relative(into, i);
            if (!loaded(f, sample)) return false;
            boolean next = f.level().isEmptyBlock(sample);
            if (air && next) {
                tell(owner, "空腔前的岩壁厚 %d 格", "Cavity behind %d blocks of wall", i - 1);
                return true;
            }
            air = next;
        }
        tell(owner, "五格内没有听到空腔", "No cavity heard within five blocks");
        return true;
    }

    private static boolean ores(FamiliarEntity f, ServerPlayer owner, BlockPos p) {
        if (!selected(owner, p, 8)) return false;
        BlockState sample = f.level().getBlockState(p);
        if (!sample.is(Tags.Blocks.ORES)) return false;
        var types = sample.getTags().filter(t -> t.location().getNamespace().equals("forge")
                && t.location().getPath().startsWith("ores/")).toList();
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos q : BlockPos.withinManhattan(f.blockPosition(), 8, 8, 8)) {
            if (q.equals(p) || !q.closerToCenterThan(f.position(), 8) || !loaded(f, q)) continue;
            BlockState ore = f.level().getBlockState(q);
            if ((ore.is(sample.getBlock()) || types.stream().anyMatch(ore::is))
                    && visible(f, q) && visible(owner, q)) found.add(q.immutable());
        }
        found.sort(Comparator.comparingDouble(q -> q.distToCenterSqr(f.position())));
        return indications(f, owner, ORE_SIGHT, found.stream().limit(3).toList());
    }

    private static final class Pollen implements Job {
        final UUID bee;
        Vec3 last;
        int lost;
        boolean arrived;
        boolean returningToLast;
        Pollen(Bee bee) { this.bee = bee.getUUID(); last = bee.position(); }

        public boolean tick(FamiliarEntity f, ServerPlayer owner) {
            Entity e = owner.serverLevel().getEntity(bee);
            if (arrived || e == null || last.distanceToSqr(owner.position()) > 256) return false;
            if (!returningToLast && e.distanceToSqr(owner) <= 256 && !e.isInvisible() && f.hasLineOfSight(e)) {
                last = e.position();
                lost = 0;
            } else if (++lost >= 60) returningToLast = true;
            if (returningToLast && last.distanceToSqr(f.position()) <= 2.25) return false;
            f.getNavigation().moveTo(last.x, last.y, last.z, 1);
            return true;
        }
        public void stop(FamiliarEntity f) { LISTENERS.remove(f); f.getNavigation().stop(); }
    }

    static boolean mark(FamiliarEntity f, ServerPlayer owner, BlockPos p) {
        if (!p.equals(owner.getOnPos()) || !owner.onGround()) return false;
        CompoundTag tag = data(f);
        String dimension = owner.level().dimension().location().toString();
        long[] old = dimension.equals(tag.getString("routeDimension")) ? tag.getLongArray("route") : new long[0];
        int keep = Math.min(2, old.length);
        long[] next = new long[keep + 1];
        System.arraycopy(old, old.length - keep, next, 0, keep);
        next[keep] = p.asLong();
        tag.putLongArray("route", next);
        tag.putString("routeDimension", dimension);
        tell(owner, "记住路标（%d/3）", "Waypoint recorded (%d/3)", next.length);
        return true;
    }

    private static boolean home(FamiliarEntity f, ServerPlayer owner) {
        CompoundTag tag = data(f);
        if (!owner.level().dimension().location().toString().equals(tag.getString("routeDimension"))
                || tag.getLongArray("route").length == 0) return false;
        Job guide = (familiar, player) -> {
            long[] route = tag.getLongArray("route");
            if (route.length == 0) return false;
            Vec3 point = Vec3.atBottomCenterOf(BlockPos.of(route[route.length - 1]).above());
            familiar.getLookControl().setLookAt(point.x, point.y, point.z);
            if (familiar.tickCount % 10 == 0 || point.distanceToSqr(player.position()) <= 4)
                tell(player, "归路 · %s", "Waypoint · %s", bearing(player, player.position(), point, true));
            if (point.distanceToSqr(player.position()) <= 4) {
                tag.putLongArray("route", Arrays.copyOf(route, route.length - 1));
                return route.length > 1;
            }
            return true;
        };
        start(f, HOMEWARD_MARKS, 160, guide);
        return true;
    }

    static void tick(FamiliarEntity f, ServerPlayer owner, Watch w) {
        if (f.hasEquippedSkill(TREETOP_SENTRY) && f.mode() == FamiliarMode.STAY) {
            if (f.tickCount % 5 == 0) {
                var inside = f.level().getEntitiesOfClass(Mob.class, f.getBoundingBox().inflate(12),
                        m -> m instanceof Enemy && m.distanceToSqr(f) <= 144 && FamiliarSoulAbilityService.isEnemy(f, m));
                Set<UUID> present = new HashSet<>();
                for (Mob m : inside) {
                    present.add(m.getUUID());
                    if (f.distanceToSqr(owner) <= 256 && !w.reported.contains(m.getUUID()) && ready(f, TREETOP_SENTRY)
                            && !m.isInvisible() && f.hasLineOfSight(m)) {
                        tell(owner, "哨位发现敌情 · %s", "Hostile at sentry post · %s", bearing(owner, f.position(), m.position(), true));
                        w.reported.add(m.getUUID());
                        spend(f, TREETOP_SENTRY);
                    }
                }
                w.reported.retainAll(present);
            }
        } else w.reported.clear();

        LivingEntity e = f.getTarget();
        if (!f.hasEquippedSkill(EMBER_SCENT) || !FamiliarTemplateSkillService.battleMode(f.mode())
                || !(e instanceof Mob) || e instanceof GuardedBoss || e instanceof WitherBoss || e instanceof EnderDragon
                || e.getType().is(Tags.EntityTypes.BOSSES) || e.isInvulnerable() || !FamiliarSoulAbilityService.isEnemy(f, e)
                || f.distanceToSqr(e) > 64 || !f.hasLineOfSight(e)) {
            w.enemy = null;
            w.wasVisible = false;
            return;
        }
        if (e.isInvisible() && e.getUUID().equals(w.enemy) && w.wasVisible && ready(f, EMBER_SCENT)
                && e.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60), f)) spend(f, EMBER_SCENT);
        w.enemy = e.getUUID();
        w.wasVisible = !e.isInvisible();
    }

    private static final class Listening implements Job {
        Vec3 latest;
        int reports;
        long next;
        public boolean tick(FamiliarEntity f, ServerPlayer owner) {
            f.getNavigation().stop();
            if (latest != null && now(f) >= next && f.distanceToSqr(owner) <= 100) {
                String band = latest.distanceToSqr(f.position()) <= 36 ? (chinese(owner) ? "近" : "near") : (chinese(owner) ? "远" : "far");
                tell(owner, "振动 · %s · %s", "Vibration · %s · %s", bearing(owner, f.position(), latest, false), band);
                latest = null;
                next = now(f) + 20;
                reports++;
            }
            return reports < 3;
        }
        public void stop(FamiliarEntity f) { LISTENERS.remove(f); }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void signal(VanillaGameEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || LISTENERS.isEmpty()) return;
        GameEvent kind = event.getVanillaEvent();
        Entity source = event.getContext().sourceEntity();
        boolean hive = kind == GameEvent.BLOCK_CHANGE && source instanceof Bee
                && event.getContext().affectedState() != null && event.getContext().affectedState().getBlock() instanceof BeehiveBlock;
        if (!hive && kind != GameEvent.STEP && kind != GameEvent.PROJECTILE_LAND) return;
        Vec3 at = event.getEventPosition();
        for (FamiliarEntity f : LISTENERS) {
            if (f.level() != level || f.position().distanceToSqr(at) > (hive ? 256 : 144)) continue;
            State s = existing(f);
            if (s == null || s.until <= now(f) || !f.hasEquippedSkill(s.working)
                    || !(level.getPlayerByUUID(f.ownerId()) instanceof ServerPlayer owner) || !operational(f, owner)
                    || f.mode() != FamiliarMode.FOLLOW || f.getTarget() != null || f.distanceToSqr(owner) > 256) continue;
            if (hive && s.job instanceof Pollen p && !p.returningToLast && p.bee.equals(source.getUUID())) {
                BlockPos pos = BlockPos.containing(at);
                if (source.distanceToSqr(owner) <= 256 && f.hasLineOfSight(source) && visible(f, pos)) {
                    tell(owner, "蜜蜂已归巢 · %d %d %d", "Bee entered hive · %d %d %d", pos.getX(), pos.getY(), pos.getZ());
                    p.arrived = true;
                }
            } else if (!hive && s.job instanceof Listening l && !friendly(f, owner, source)
                    && (source == null || !source.dampensVibrations() && (kind != GameEvent.STEP || !source.isSteppingCarefully()))
                    && !level.getBlockState(BlockPos.containing(at)).is(BlockTags.DAMPENS_VIBRATIONS)
                    && !occluded(level, at, f.position())) l.latest = at;
        }
    }

    private static boolean friendly(FamiliarEntity f, ServerPlayer owner, Entity source) {
        Entity actor = source instanceof Projectile projectile ? projectile.getOwner() : source;
        return actor == owner || actor == f || actor != null && (owner.isAlliedTo(actor)
                || actor instanceof FamiliarEntity other && other.isOwnedBy(owner)
                || actor instanceof OwnableEntity pet && owner.getUUID().equals(pet.getOwnerUUID()));
    }

    private static boolean occluded(ServerLevel level, Vec3 at, Vec3 listener) {
        Vec3 from = Vec3.atCenterOf(BlockPos.containing(at));
        Vec3 to = Vec3.atCenterOf(BlockPos.containing(listener));
        for (Direction d : Direction.values()) {
            if (level.isBlockInLine(new ClipBlockStateContext(from.relative(d, 1.0e-5), to,
                    state -> state.is(BlockTags.OCCLUDES_VIBRATION_SIGNALS))).getType() == HitResult.Type.MISS) return false;
        }
        return true;
    }
}
