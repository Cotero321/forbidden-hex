package com.example.akaishi.forbidden.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.WitherSkeleton;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class InfernalRitualFollowers {
    private static final String BOND = "ForbiddenHexInfernalFollower";
    private static final String SESSION = "ForbiddenHexWraithSession";
    private static final String SKELETON_DAY = "ForbiddenHexSkeletonDay";
    private static final String SKELETON_COUNT = "ForbiddenHexSkeletonCount";

    private InfernalRitualFollowers() {}

    static boolean bound(Mob mob) { return mob.getPersistentData().contains(BOND); }

    private static CompoundTag bond(Mob mob) { return mob.getPersistentData().getCompound(BOND); }

    private static void order(Mob mob, Player actor, boolean wraith) {
        CompoundTag order = new CompoundTag();
        order.putUUID("Owner", actor.getUUID());
        order.putLong("Until", mob.level().getGameTime() + (wraith ? 3600 : 12000));
        order.putBoolean("Wraith", wraith);
        if (wraith) {
            if (!actor.getPersistentData().hasUUID(SESSION)) actor.getPersistentData().putUUID(SESSION, UUID.randomUUID());
            order.putUUID(SESSION, actor.getPersistentData().getUUID(SESSION));
        }
        mob.getPersistentData().put(BOND, order);
        mob.setTarget(null);
    }

    static @Nullable Component bind(ServerLevel level, BlockPos core, Player actor, CompoundTag state, boolean apply) {
        var candidates = level.getEntitiesOfClass(Mob.class, new AABB(core).inflate(4, 2, 4), mob ->
                InfernalRitualFields.hostile(mob) && !mob.isNoAi() && !mob.isPassenger() && !mob.isVehicle()
                        && !mob.isLeashed() && !mob.isAlliedTo(actor) && mob.getHealth() <= mob.getMaxHealth() * .30);
        if (candidates.size() != 1) return InfernalRituals.message("bind_one");
        Mob mob = candidates.get(0);
        if (state.hasUUID("Subject") && !mob.getUUID().equals(state.getUUID("Subject"))) return InfernalRituals.message("bind_changed");
        if (apply) {
            if (!state.hasUUID("Subject")) return InfernalRituals.message("bind_changed");
            order(mob, actor, false);
            mob.setLastHurtByMob(null);
        } else {
            state.putUUID("Subject", mob.getUUID());
        }
        return null;
    }

    static @Nullable Component summon(ServerLevel level, BlockPos core, Player actor, String type, boolean apply) {
        boolean wraith = type.equals(InfernalRituals.WRAITH);
        if (!(level.getBlockEntity(core) instanceof RitualCoreBlockEntity block)) return InfernalRituals.message("spawn_space");
        CompoundTag data = block.getPersistentData();
        long day = Math.floorDiv(level.getDayTime(), 24000L);
        int count = data.getLong(SKELETON_DAY) == day ? data.getInt(SKELETON_COUNT) : 0;
        if (!wraith) {
            if (level.dimension() != Level.NETHER) return InfernalRituals.message("nether_only");
            if (count >= 3) return InfernalRituals.message("skeleton_limit");
            if (level.getEntitiesOfClass(WitherSkeleton.class, new AABB(core).inflate(16),
                    mob -> mob.isAlive() && mob.distanceToSqr(Vec3.atCenterOf(core)) <= 256).size() >= 4)
                return InfernalRituals.message("skeleton_crowded");
        }
        List<Mob> mobs = new ArrayList<>();
        for (int i = 0; i < (wraith ? 2 : 1); i++) {
            Mob mob = wraith ? EntityType.VEX.create(level) : EntityType.WITHER_SKELETON.create(level);
            if (mob == null) return InfernalRituals.message("spawn_space");
            Vec3 pos = findLanding(level, actor, mob, core, 1, 3, mobs);
            if (pos == null) return InfernalRituals.message("spawn_space");
            mob.moveTo(pos.x, pos.y, pos.z, actor.getYRot(), 0);
            mobs.add(mob);
        }
        if (!apply) return null;
        List<Mob> joined = new ArrayList<>();
        for (Mob mob : mobs) {
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.MOB_SUMMONED, null, null);
            if (mob instanceof Vex vex) {
                vex.setBoundOrigin(actor.blockPosition());
                order(vex, actor, true);
            }
            if (!level.addFreshEntity(mob)) {
                joined.forEach(Mob::discard);
                return InfernalRituals.message("spawn_space");
            }
            joined.add(mob);
        }
        if (!wraith) {
            data.putLong(SKELETON_DAY, day);
            data.putInt(SKELETON_COUNT, count + 1);
            block.setChanged();
        }
        return null;
    }

    private static @Nullable Vec3 findLanding(ServerLevel level, Player actor, Mob mob, BlockPos center, int min,
                                               int max, List<Mob> reserved) {
        for (int radius = min; radius <= max; radius++) {
            for (int angle = 0; angle < 8; angle++) {
                double radians = angle * Math.PI / 4;
                int dx = (int) Math.round(Math.cos(radians) * radius);
                int dz = (int) Math.round(Math.sin(radians) * radius);
                for (int dy : new int[]{1, 0, -1, 2, -2}) {
                    Vec3 pos = Vec3.atBottomCenterOf(center.offset(dx, dy, dz));
                    if (min >= 8 && pos.distanceToSqr(actor.position()) < 64) continue;
                    AABB bounds = mob.getBoundingBox().move(pos.subtract(mob.position()));
                    if (reserved.stream().noneMatch(other -> other.getBoundingBox().intersects(bounds))
                            && RitualTravel.safe(level, actor, mob, pos)) return pos;
                }
            }
        }
        return null;
    }

    private static boolean canAttack(Mob mob, Player owner, @Nullable LivingEntity other) {
        return other != null && other != mob && other.isAlive() && !(other instanceof Player)
                && !InfernalRitualFields.protectedCreature(other) && !owner.isAlliedTo(other) && !mob.isAlliedTo(other)
                && (other instanceof Enemy || owner.getLastHurtMob() == other);
    }

    @SubscribeEvent public static void redirect(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)
                || !bound(mob) || event.getNewTarget() == null) return;
        Player owner = level.getPlayerByUUID(bond(mob).getUUID("Owner"));
        if (owner == null || !canAttack(mob, owner, event.getNewTarget())) event.setNewTarget(null);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void protect(LivingAttackEvent event) {
        if (!(event.getSource().getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level) || !bound(mob)) return;
        Player owner = level.getPlayerByUUID(bond(mob).getUUID("Owner"));
        if (owner == null || !canAttack(mob, owner, event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void credit(LivingHurtEvent event) {
        if (event.getSource().getEntity() instanceof Mob mob && bound(mob) && mob.level() instanceof ServerLevel level) {
            Player owner = level.getPlayerByUUID(bond(mob).getUUID("Owner"));
            if (owner != null && event.getAmount() > 0) event.getEntity().setLastHurtByPlayer(owner);
        }
    }

    @SubscribeEvent public static void tick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level) || !bound(mob)) return;
        CompoundTag order = bond(mob);
        Player owner = level.getPlayerByUUID(order.getUUID("Owner"));
        if (level.getGameTime() >= order.getLong("Until")
                || order.getBoolean("Wraith") && (owner == null || !owner.isAlive()
                    || !order.hasUUID(SESSION) || !owner.getPersistentData().hasUUID(SESSION)
                    || !order.getUUID(SESSION).equals(owner.getPersistentData().getUUID(SESSION)))) {
            release(level, mob, owner);
            return;
        }
        if (owner == null || !owner.isAlive()) {
            if (mob.getTarget() != null) mob.setTarget(null);
            return;
        }
        if (mob.tickCount % 10 != 0) return;
        LivingEntity target = owner.getLastHurtMob();
        if (!canAttack(mob, owner, target) || target.distanceToSqr(owner) > 256 ||
                owner.tickCount - owner.getLastHurtMobTimestamp() > 100) target = mob.getTarget();
        if (!canAttack(mob, owner, target) || target.distanceToSqr(owner) > 256) {
            target = level.getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(12),
                    other -> canAttack(mob, owner, other) && mob.hasLineOfSight(other)).stream()
                    .min(Comparator.comparingDouble(owner::distanceToSqr)).orElse(null);
        }
        if (target != mob.getTarget()) mob.setTarget(target);
        if (mob instanceof Vex vex) vex.setBoundOrigin(owner.blockPosition());
        if (target == null && mob.distanceToSqr(owner) > 9) {
            if (mob instanceof Vex vex) vex.getMoveControl().setWantedPosition(owner.getX(), owner.getEyeY(), owner.getZ(), 1);
            else {
                mob.getNavigation().moveTo(owner, 1.1);
                if (mob.distanceToSqr(owner) > 256) {
                    Vec3 pos = findLanding(level, owner, mob, owner.blockPosition(), 2, 4, List.of());
                    if (pos != null) mob.teleportTo(pos.x, pos.y, pos.z);
                }
            }
        }
    }

    private static void release(ServerLevel level, Mob mob, @Nullable Player owner) {
        boolean wraith = bond(mob).getBoolean("Wraith");
        if (wraith) {
            mob.discard();
            return;
        }
        mob.getPersistentData().remove(BOND);
        mob.getNavigation().stop();
        mob.setTarget(null);
        if (owner != null && mob.distanceToSqr(owner) < 64) {
            Vec3 pos = findLanding(level, owner, mob, owner.blockPosition(), 8, 14, List.of());
            if (pos != null) mob.teleportTo(pos.x, pos.y, pos.z);
            else mob.getNavigation().moveTo(mob.getX() + (mob.getX() < owner.getX() ? -9 : 9),
                    mob.getY(), mob.getZ(), 1.2);
        }
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        event.getEntity().getPersistentData().remove(SESSION);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        event.getEntity().getPersistentData().remove(SESSION);
        releaseLoaded(event.getEntity());
    }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity().level() instanceof ServerLevel current) {
            event.getEntity().getPersistentData().remove(SESSION);
            ServerLevel prior = current.getServer().getLevel(event.getFrom());
            if (prior != null) releaseOwned(prior, event.getEntity());
        }
    }

    private static void releaseLoaded(Player player) {
        if (player.level() instanceof ServerLevel level) releaseOwned(level, player);
    }

    private static void releaseOwned(ServerLevel level, Player owner) {
        for (var entity : level.getAllEntities()) {
            if (entity instanceof Mob mob && bound(mob) && bond(mob).getBoolean("Wraith")
                    && owner.getUUID().equals(bond(mob).getUUID("Owner"))) {
                release(level, mob, owner.level() == level ? owner : null);
            }
        }
    }

    @SubscribeEvent public static void despawn(MobSpawnEvent.AllowDespawn event) {
        if (bound(event.getEntity())) event.setResult(Event.Result.DENY);
    }

    @SubscribeEvent public static void controlledExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getExplosion().getIndirectSourceEntity() instanceof Mob mob) || !bound(mob)
                || !(mob.level() instanceof ServerLevel level)) return;
        Player owner = level.getPlayerByUUID(bond(mob).getUUID("Owner"));
        event.getAffectedBlocks().clear();
        event.getAffectedEntities().removeIf(entity -> !(entity instanceof LivingEntity living) || owner == null
                || !canAttack(mob, owner, living));
    }
    @SubscribeEvent public static void drops(LivingDropsEvent event) {
        if (event.getEntity() instanceof Mob mob && bound(mob) && bond(mob).getBoolean("Wraith")) event.setCanceled(true);
    }
    @SubscribeEvent public static void xp(LivingExperienceDropEvent event) {
        if (event.getEntity() instanceof Mob mob && bound(mob) && bond(mob).getBoolean("Wraith")) event.setDroppedExperience(0);
    }
}
