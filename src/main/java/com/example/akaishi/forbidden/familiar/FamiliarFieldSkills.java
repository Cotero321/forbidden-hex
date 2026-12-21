package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.core.FamiliarMode;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

import static com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill.*;

@Mod.EventBusSubscriber(modid = "forbidden_hex", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FamiliarFieldSkills {
    private FamiliarFieldSkills() {}

    // Only cooldowns, route markers and the pen destination belong to the contract.
    private static final Map<FamiliarEntity, State> ACTIVE = new HashMap<>();

    /** 停服后统一清理使魔领域技能、巡逻监听、书令与护佑的瞬态缓存。 */
    public static void clearAllServerState() {
        ACTIVE.clear();
        FamiliarFieldScout.clearServerState();
        FamiliarBookOrders.clearServerState();
        FamiliarBookProtection.clearServerState();
    }

    static final class State {
        final FamiliarFieldScout.Watch scout = new FamiliarFieldScout.Watch();
        final FamiliarFieldRescue.Watch rescue = new FamiliarFieldRescue.Watch();
        Job job;
        FamiliarBookSkill working;
        long until;
        long lastTick;
    }

    interface Job {
        boolean tick(FamiliarEntity f, ServerPlayer owner);
        default void stop(FamiliarEntity f) {}
    }

    static void start(FamiliarEntity f, FamiliarBookSkill skill, int ticks, Job job) {
        State s = state(f);
        stop(f, s);
        f.getNavigation().stop();
        s.working = skill;
        s.job = job;
        s.until = now(f) + ticks;
    }

    private static void stop(FamiliarEntity f, State s) {
        if (s.job != null) s.job.stop(f);
        s.job = null;
        s.working = null;
    }

    static State state(FamiliarEntity f) {
        return ACTIVE.computeIfAbsent(f, key -> new State());
    }

    static State existing(FamiliarEntity f) { return ACTIVE.get(f); }
    public static boolean working(FamiliarEntity f) {
        State s = existing(f);
        return s != null && s.job != null && now(f) < s.until && f.hasEquippedSkill(s.working);
    }

    static long now(FamiliarEntity f) { return FamiliarSoulBudget.now(f); }
    static CompoundTag data(FamiliarEntity f) { return f.soulState().section("fieldBooks"); }

    static boolean operational(FamiliarEntity f, ServerPlayer owner) {
        return f.isAlive() && owner != null && owner.isAlive() && !owner.isSpectator() && f.level() == owner.level()
                && f.isOwnedBy(owner) && FamiliarTemplateSkillService.canUseNeeds(f);
    }

    static boolean ready(FamiliarEntity f, FamiliarBookSkill skill) {
        return FamiliarBookSkillService.ready(f, skill);
    }

    static void spend(FamiliarEntity f, FamiliarBookSkill skill) {
        FamiliarBookSkillService.spend(f, skill);
    }

    static boolean nearest(FamiliarEntity f, ServerPlayer owner, FamiliarBookSkill skill, int range,
                           Predicate<FamiliarEntity> eligible) {
        return FamiliarBookProtection.closest(owner, skill, range, eligible) == f;
    }

    public static boolean execute(FamiliarEntity f, ServerPlayer owner, FamiliarBookSkill skill, BlockPos pos, Entity target) {
        if (skill == null || !operational(f, owner) || !f.hasEquippedSkill(skill) || f.distanceToSqr(owner) > 16 * 16
                || target != null && (target.level() != owner.level() || !target.isAlive())
                || pos != null && (!loaded(owner, pos) || !owner.position().closerThan(Vec3.atCenterOf(pos), 16))) return false;
        if (FamiliarCombatCommands.busy(f) || FamiliarSupplyBooks.working(f)) return false;
        if (skill == FLOCK_BELL && pos != null && target == null) return FamiliarFieldFarm.setPen(f, owner, pos);
        if (f.mode() != FamiliarMode.FOLLOW || f.getTarget() != null) return false;
        if (skill == HOMEWARD_MARKS && pos != null && target == null) return FamiliarFieldScout.mark(f, owner, pos);
        State s = state(f);
        if ((s.job != null && !(s.working == SCENT_TRAIL && skill == SCENT_TRAIL)) || !ready(f, skill)) return false;
        boolean result = switch (skill) {
            case SCENT_TRAIL, WALL_ECHO, ORE_SIGHT, POLLEN_TRAIL, HOMEWARD_MARKS, TREMOR_WATCH ->
                    FamiliarFieldScout.command(f, owner, skill, pos, target);
            case RIPE_GRAIN, SEED_ROW, HERD_HOME, HONEY_SCOUT, WOOL_SHEAR, FRUIT_PICK, HARVEST_ROW ->
                    FamiliarFieldFarm.command(f, owner, skill, pos, target);
            case SNOW_PROBE, TRIPWIRE_TRACE, AIR_GUIDE -> FamiliarFieldRescue.command(f, owner, skill, pos);
            default -> false;
        };
        if (result) spend(f, skill);
        return result;
    }

    public static void tick(FamiliarEntity f, ServerPlayer owner) {
        if (f.level().isClientSide()) return;
        if (!operational(f, owner)) {
            discard(f);
            return;
        }
        State s = state(f);
        long time = now(f);
        if (s.lastTick != 0 && s.lastTick + 1 < time) {
            discard(f);
            s = state(f);
        }
        s.lastTick = time;
        FamiliarFieldRescue.tick(f, owner, s.rescue);
        FamiliarFieldScout.tick(f, owner, s.scout);
        if (s.job == null && f.tickCount % 10 == 0 && f.mode() == FamiliarMode.STAY && ready(f, FLOCK_BELL))
            FamiliarFieldFarm.alarm(f, owner);
        if (s.job != null) {
            boolean stationed = s.working == FLOCK_BELL;
            if (time >= s.until || !f.hasEquippedSkill(s.working) || f.getTarget() != null
                    || f.mode() != (stationed ? FamiliarMode.STAY : FamiliarMode.FOLLOW)
                    || f.distanceToSqr(owner) > 16 * 16 || !s.job.tick(f, owner)) stop(f, s);
        }
    }

    private static void discard(FamiliarEntity f) {
        State s = ACTIVE.remove(f);
        if (s != null) stop(f, s);
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof FamiliarEntity f) discard(f);
        if (event.getEntity() instanceof ServerPlayer owner) {
            for (FamiliarEntity f : List.copyOf(ACTIVE.keySet())) if (f.isOwnedBy(owner) && f.level() == event.getLevel()) discard(f);
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) {
            for (FamiliarEntity f : List.copyOf(ACTIVE.keySet())) if (f.level() == event.getLevel()) discard(f);
        }
    }

    static boolean loaded(Entity e, BlockPos p) {
        return !e.level().isOutsideBuildHeight(p) && e.level().hasChunkAt(p) && e.level().getWorldBorder().isWithinBounds(p);
    }

    static BlockHitResult ray(Entity e, Vec3 point, ClipContext.Fluid fluid) {
        return e.level().clip(new ClipContext(e.getEyePosition(), point, ClipContext.Block.OUTLINE, fluid, e));
    }

    static boolean visible(Entity e, BlockPos p) {
        if (!loaded(e, p)) return false;
        Vec3 center = Vec3.atCenterOf(p);
        // A sample ray to each face also handles exposed ore at a corner.
        for (Direction face : Direction.values()) {
            Vec3 end = center.relative(face, .499);
            BlockHitResult hit = ray(e, end, ClipContext.Fluid.NONE);
            if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(p)) return true;
        }
        return false;
    }

    static boolean selected(ServerPlayer owner, BlockPos pos, int range) {
        return pos != null && owner.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= range * range
                && visible(owner, pos);
    }

    static boolean identifies(ServerPlayer owner, Entity entity, int range) {
        return entity instanceof LivingEntity && entity.isAlive() && !entity.isInvisibleTo(owner)
                && owner.distanceToSqr(entity) <= range * range && owner.hasLineOfSight(entity);
    }

    static boolean chinese(ServerPlayer owner) {
        return owner.getLanguage().toLowerCase(Locale.ROOT).startsWith("zh");
    }

    static void tell(ServerPlayer owner, String zh, String en, Object... args) {
        owner.displayClientMessage(Component.literal(String.format(Locale.ROOT, chinese(owner) ? zh : en, args)), true);
    }

    // The order dispatcher posts its generic failure in the action bar on false.
    static void explainFailure(ServerPlayer owner, String zh, String en) {
        owner.sendSystemMessage(Component.literal(chinese(owner) ? zh : en));
    }

    static String bearing(ServerPlayer owner, Vec3 origin, Vec3 to, boolean distance) {
        Vec3 d = to.subtract(origin);
        boolean zh = chinese(owner);
        String direction;
        if (Math.abs(d.y) > Math.max(Math.abs(d.x), Math.abs(d.z)) * 1.5) {
            direction = d.y > 0 ? (zh ? "上方" : "up") : (zh ? "下方" : "down");
        } else {
            int i = Math.floorMod((int)Math.round(Math.atan2(d.x, -d.z) / (Math.PI / 4)), 8);
            direction = (zh ? ZH : EN)[i];
        }
        return distance ? direction + " " + Math.round(d.length()) + (zh ? " 格" : " blocks") : direction;
    }

    private static final String[] ZH = {"北","东北","东","东南","南","西南","西","西北"};
    private static final String[] EN = {"N","NE","E","SE","S","SW","W","NW"};

    static boolean indications(FamiliarEntity f, ServerPlayer owner, FamiliarBookSkill skill, List<BlockPos> points) {
        if (points.isEmpty()) return false;
        long begin = now(f);
        Job hints = (familiar, player) -> {
            long age = now(familiar) - begin;
            int slot = Math.min(points.size() - 1, (int)(age * points.size() / 100));
            Vec3 p = Vec3.atCenterOf(points.get(slot));
            familiar.getLookControl().setLookAt(p.x, p.y, p.z);
            if (age % 10 == 0) tell(player, "%d/%d · %s", "%d/%d · %s", slot + 1, points.size(),
                    bearing(player, player.position(), p, true));
            return true;
        };
        start(f, skill, 100, hints);
        hints.tick(f, owner);
        return true;
    }
}
