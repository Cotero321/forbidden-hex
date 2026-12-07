package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.boss.guard.GuardedBoss;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import static com.example.akaishi.forbidden.ritual.EnderRituals.*;

@Mod.EventBusSubscriber(modid="forbidden_hex")
public final class EnderFields {
    private static final String RECALL = "ForbiddenHexFallRecall", PHASING = "ForbiddenHexPhaseBody";
    private static final String VEILED = "ForbiddenHexVeil", EXPOSED = "ForbiddenHexVeilRevealed";
    private static final String QUOTA = "ForbiddenHexShulkerQuota";
    private EnderFields() {}

    static boolean boss(LivingEntity entity) {
        return entity instanceof GuardedBoss || entity.getType().is(Tags.EntityTypes.BOSSES)
                || entity.getType() == EntityType.WITHER || entity.getType() == EntityType.ENDER_DRAGON;
    }

    static void bless(ServerLevel level, BlockPos core, Player actor, String type) {
        CompoundTag tag = new CompoundTag();
        tag.putLong("Until", level.getGameTime() + (FALL.equals(type) ? 24000 : 2400));
        tag.putString("Dim", level.dimension().location().toString());
        tag.putLong("Core", core.asLong());
        actor.getPersistentData().put(FALL.equals(type) ? RECALL : PHASING, tag);
    }

    private static @Nullable CompoundTag active(Player p, ServerLevel level, String key) {
        var data = p.getPersistentData();
        if (!data.contains(key)) return null;
        var tag = data.getCompound(key);
        if (tag.getLong("Until") > level.getGameTime() && level.dimension().location().toString().equals(tag.getString("Dim"))) return tag;
        data.remove(key);
        return null;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST) public static void damage(LivingDamageEvent e) {
        if (!(e.getEntity().level() instanceof ServerLevel level) || e.getAmount() <= 0) return;
        if (e.getSource().getEntity() instanceof Player attacker && e.getEntity() instanceof Enemy) {
            long expiry = attacker.getPersistentData().getLong(VEILED);
            if (expiry > level.getGameTime()) {
                var tag = e.getEntity().getPersistentData().getCompound(EXPOSED);
                tag.putLong(attacker.getStringUUID(), level.getGameTime()+2400);
                e.getEntity().getPersistentData().put(EXPOSED, tag);
            }
        }
        if (!(e.getEntity() instanceof Player player)) return;
        var recall = active(player, level, RECALL);
        if (recall != null && (e.getSource().is(DamageTypes.FELL_OUT_OF_WORLD)
                || e.getSource().is(DamageTypes.FALL) && e.getAmount() >= player.getHealth())) {
            var core = BlockPos.of(recall.getLong("Core"));
            var pos = level.hasChunkAt(core) ? EnderWaystoneTravel.landing(level, player, player, core) : null;
            if (pos != null && teleport(level, player, player, pos)) {
                player.getPersistentData().remove(RECALL);
                e.setCanceled(true);
            }
            return;
        }
        var phase = active(player, level, PHASING);
        if (phase == null || phase.getLong("Next") > level.getGameTime()) return;
        if (e.getSource().getEntity() instanceof LivingEntity source && boss(source)) return;
        if (!e.getSource().is(DamageTypeTags.IS_PROJECTILE)
                && !(e.getSource().getDirectEntity() instanceof LivingEntity && e.getSource().getDirectEntity() == e.getSource().getEntity()
                    && (e.getSource().is(DamageTypes.MOB_ATTACK) || e.getSource().is(DamageTypes.MOB_ATTACK_NO_AGGRO)
                        || e.getSource().is(DamageTypes.PLAYER_ATTACK)))) return;
        if (player.getRandom().nextFloat() >= 0.35f) return;
        if (displace(level, player, player, player.position(), 4, 8)) {
            phase.putLong("Next", level.getGameTime()+60);
            e.setCanceled(true);
        }
    }

    @SubscribeEvent public static void playerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player.level() instanceof ServerLevel level) || event.player.tickCount % 20 != 0) return;
        active(event.player, level, RECALL);
        if (active(event.player, level, PHASING) != null && event.player.isInWater()) event.player.hurt(level.damageSources().drown(), 1);
    }
    @SubscribeEvent public static void visibility(LivingEvent.LivingVisibilityEvent event) {
        if (!(event.getEntity() instanceof Player player) || !(player.level() instanceof ServerLevel level)
                || player.getPersistentData().getLong(VEILED) <= level.getGameTime()
                || !(event.getLookingEntity() instanceof Mob mob) || !(mob instanceof Enemy) || boss(mob)
                || mob.getTarget() == player) return;
        var revealed = mob.getPersistentData().getCompound(EXPOSED);
        if (revealed.getLong(player.getStringUUID()) > level.getGameTime()) return;
        revealed.remove(player.getStringUUID());
        event.modifyVisibility(0.25);
    }

    static void pulse(ServerLevel level, BlockPos core, Player actor, String type, int second) {
        if (!VEIL.equals(type) && !LIFT.equals(type) && !REPULSE.equals(type)) return;
        if (REPULSE.equals(type) && second % 3 != 0) return;
        int radius = REPULSE.equals(type) ? 8 : 6;
        Vec3 center = Vec3.atCenterOf(core);
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, new AABB(core).inflate(radius),
                e -> e.isAlive() && !e.isSpectator() && !boss(e) && e.distanceToSqr(center) <= radius*radius)) {
            if (!level.mayInteract(actor, entity.blockPosition())) continue;
            if (VEIL.equals(type)) {
                if (entity instanceof Player p) p.getPersistentData().putLong(VEILED, level.getGameTime()+20);
            } else if (REPULSE.equals(type)) {
                if (entity instanceof Mob mob && mob instanceof Enemy && !mob.isLeashed() && !mob.isVehicle() && !mob.isPassenger())
                    displace(level, actor, mob, center, 10, 12);
            } else {
                entity.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 120, 0, true, true));
                if (!entity.isShiftKeyDown() && (second/2)%2 == 0)
                    entity.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 20, 0, true, true));
            }
        }
    }

    private static boolean teleport(ServerLevel level, Player actor, LivingEntity entity, Vec3 to) {
        return RitualTravel.safe(level, actor, entity, to) && EnderWaystoneTravel.permit(entity, to)
                && RitualTravel.safe(level, actor, entity, to) && EnderWaystoneTravel.move(level, entity, to);
    }
    private static boolean displace(ServerLevel level, Player actor, LivingEntity entity, Vec3 center, int min, int max) {
        double start = entity.getRandom().nextDouble()*2*Math.PI;
        for (int step = 0; step < 16; step++) {
            double angle = start+step*Math.PI/8;
            double distance = min+entity.getRandom().nextDouble()*(max-min);
            double x = center.x+Math.cos(angle)*distance, z = center.z+Math.sin(angle)*distance;
            for (int dy : new int[]{0,1,-1,2,-2}) {
                Vec3 to = new Vec3(x, Math.floor(entity.getY())+dy, z);
                if (teleport(level, actor, entity, to)) return true;
            }
        }
        return false;
    }
    static @Nullable Component shulkerCheck(ServerLevel level, BlockPos core, Player actor) {
        if (level.dimension() != Level.END) return message("end_only");
        if (level.getBlockEntity(core) == null) return RitualRuntime.msg("travel_changed");
        var quota = level.getBlockEntity(core).getPersistentData().getCompound(QUOTA);
        if (quota.getLong("Day") == Math.floorDiv(level.getDayTime(),24000) && quota.getInt("Used") >= 2) return message("shulker_quota");
        var near = level.getEntitiesOfClass(Shulker.class, new AABB(core).inflate(16), s -> s.isAlive() && s.distanceToSqr(Vec3.atCenterOf(core)) <= 256);
        if (near.size() >= 6) return message("shulker_cap");
        return spawnPos(level, core, actor) == null ? RitualRuntime.msg("travel_no_landing") : null;
    }
    private static @Nullable BlockPos spawnPos(ServerLevel level, BlockPos core, Player actor) {
        for (BlockPos pos : BlockPos.betweenClosed(core.offset(-3,0,-3), core.offset(3,1,3))) {
            if (pos.equals(core) || !level.hasChunkAt(pos) || !level.mayInteract(actor,pos) || !level.isEmptyBlock(pos)
                    || !level.getWorldBorder().isWithinBounds(pos) || !level.isEmptyBlock(pos.above())
                    || !level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),Direction.UP)) continue;
            if (level.noCollision(new AABB(pos))) return pos.immutable();
        }
        return null;
    }
    static @Nullable Component summon(ServerLevel level, BlockPos core, Player actor) {
        BlockPos pos = spawnPos(level, core, actor);
        var block = level.getBlockEntity(core);
        if (pos == null || block == null) return RitualRuntime.msg("travel_no_landing");
        var shulker = EntityType.SHULKER.spawn(level, pos, MobSpawnType.EVENT);
        if (shulker == null || !shulker.isAddedToWorld()) return message("spawn_failed");
        long day = Math.floorDiv(level.getDayTime(),24000);
        var tag = block.getPersistentData().getCompound(QUOTA);
        int used = tag.getLong("Day") == day ? tag.getInt("Used") : 0;
        tag.putLong("Day", day);
        tag.putInt("Used", used+1);
        block.getPersistentData().put(QUOTA, tag);
        block.setChanged();
        return null;
    }
}
