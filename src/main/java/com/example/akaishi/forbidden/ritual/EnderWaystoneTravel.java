package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.ritual.pact.LifePact;
import com.example.akaishi.forbidden.ember.EmberGate;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import static com.example.akaishi.forbidden.ritual.EnderRituals.*;

final class EnderWaystoneTravel {
    private EnderWaystoneTravel() {}

    // Waystone gates are bidirectional. A gate opened from outside would also provide an exit.
    static boolean crossesEmber(ServerLevel level, WaystoneTarget target) {
        return (level.dimension() == EmberGate.EMBER) != (target.dimension() == EmberGate.EMBER);
    }

    static @Nullable Component prepare(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        WaystoneTarget target = WaystoneTarget.find(level, core, actor);
        if (target == null) return message("mark");
        if (crossesEmber(level, target)) return message("dimension");
        state.put("Target", target.save());
        boolean same = level.dimension().equals(target.dimension());
        if (!same && !GATE.equals(type)) return message("dimension");
        int tier = same ? RitualTravel.multiplier(Vec3.atCenterOf(core), Vec3.atCenterOf(target.pos()), MIGRATE.equals(type) ? 512 : 1024) : 2;
        state.putInt("Tier", tier);
        state.putInt("Count", 1);
        if (MIGRATE.equals(type)) {
            AABB circle = circle(core);
            List<LivingEntity> group = level.getEntitiesOfClass(LivingEntity.class, circle, e -> eligible(e, actor, circle));
            if (group.isEmpty() || group.size() > 8) return message("group");
            var members = new ListTag();
            group.stream().map(LivingEntity::getUUID).sorted().forEach(id -> members.add(NbtUtils.createUUID(id)));
            state.put("Members", members);
            state.putInt("Count", members.size());
        }
        return check(level, core, actor, type, state);
    }

    private static AABB circle(BlockPos core) {
        Vec3 center = Vec3.atCenterOf(core);
        return new AABB(center.subtract(4.5, 2, 4.5), center.add(4.5, 2, 4.5));
    }
    private static boolean eligible(LivingEntity e, Player actor, AABB circle) {
        return circle.contains(e.position()) && LifePact.checkTarget(e, actor.getUUID(), false) == LifePact.Status.OK;
    }
    static @Nullable Component check(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        var target = WaystoneTarget.read(state.getCompound("Target"));
        if (target == null || !target.equals(WaystoneTarget.find(level, core, actor))) return message("mark");
        if (crossesEmber(level, target)) return message("dimension");
        if (state.getBoolean("TicketFailed")) return message("ticket");
        ServerLevel dest = level.getServer().getLevel(target.dimension());
        if (dest == null || (!GATE.equals(type) && dest != level)) return message("dimension");
        if (GATE.equals(type) && !EnderGates.available(level, target, state)) return message("gate_busy");
        if (state.getBoolean("GateOpen") && !EnderGates.active(level, state)) return message("gate_closed");
        boolean ready = MIGRATE.equals(type) || state.getBoolean("GateOpen")
                ? dest.hasChunkAt(target.pos()) : EnderGates.regionReady(dest, target.pos());
        if (!ready) {
            if (MIGRATE.equals(type) || state.getBoolean("GateOpen")) return message("unloaded");
            if (!EnderGates.capacity(level, state)) return message("ticket");
            return null;
        }
        if (!target.valid(dest) || !(dest.getBlockEntity(target.pos()) instanceof WaystoneContent.StoneEntity stone)
                || !actor.getUUID().equals(stone.owner)) return message("mark");
        if (!dest.mayInteract(actor, target.pos())) return RitualRuntime.msg("travel_permission");
        if (state.getBoolean("GateOpen")) return null;
        var members = members(level, core, actor, type, state);
        if (members == null) return message("group");
        if (GATE.equals(type) && landing(level, actor, actor, core) == null) return RitualRuntime.msg("travel_no_landing");
        return allocate(dest, actor, members, target.pos()) == null ? RitualRuntime.msg("travel_no_landing") : null;
    }
    @Nullable private static List<LivingEntity> members(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        if (!MIGRATE.equals(type)) return List.of(actor);
        var result = new ArrayList<LivingEntity>();
        var circle = circle(core);
        for (Tag entry : state.getList("Members", Tag.TAG_INT_ARRAY)) {
            if (!(level.getEntity(NbtUtils.loadUUID(entry)) instanceof LivingEntity e) || !eligible(e, actor, circle)) return null;
            result.add(e);
        }
        return result.size() == state.getInt("Count") && !result.isEmpty() && result.size() <= 8 ? result : null;
    }
    static @Nullable Vec3 landing(ServerLevel dest, Player actor, LivingEntity entity, BlockPos anchor) {
        var plan = allocate(dest, actor, List.of(entity), anchor);
        return plan == null ? null : plan.get(0);
    }
    @Nullable private static List<Vec3> allocate(ServerLevel dest, Player actor, List<LivingEntity> members, BlockPos anchor) {
        var candidates = BlockPos.betweenClosedStream(anchor.offset(-2,-1,-2), anchor.offset(2,1,2))
                .map(BlockPos::immutable).filter(p -> !p.equals(anchor))
                .sorted(Comparator.comparingDouble((BlockPos p) -> p.distSqr(anchor)).thenComparing(BlockPos::compareTo))
                .map(Vec3::atBottomCenterOf).toList();
        var result = new ArrayList<Vec3>();
        var occupied = new ArrayList<AABB>();
        for (LivingEntity entity : members) {
            boolean found = false;
            for (Vec3 pos : candidates) {
                AABB box = entity.getDimensions(Pose.STANDING).makeBoundingBox(pos).minmax(entity.getBoundingBox().move(pos.subtract(entity.position())));
                if (occupied.stream().anyMatch(box::intersects) || !RitualTravel.safe(dest, actor, entity, pos)) continue;
                occupied.add(box);
                result.add(pos);
                found = true;
                break;
            }
            if (!found) return null;
        }
        return result;
    }

    static @Nullable Component apply(ServerLevel level, BlockPos core, Player actor, String type, CompoundTag state) {
        var target = WaystoneTarget.read(state.getCompound("Target"));
        if (target == null) return message("mark");
        if (crossesEmber(level, target)) return message("dimension");
        ServerLevel dest = level.getServer().getLevel(target.dimension());
        if (dest == null || !target.valid(dest)) return message("unloaded");
        var members = members(level, core, actor, type, state);
        if (members == null) return message("group");
        var points = allocate(dest, actor, members, target.pos());
        if (points == null) return RitualRuntime.msg("travel_no_landing");
        if (GATE.equals(type)) return EnderGates.open(level, core, actor, dest, target, state);
        for (int i=0; i<members.size(); i++) {
            if (!permit(members.get(i), points.get(i))) return RitualRuntime.msg("travel_cancelled");
        }
        var reason = check(level, core, actor, type, state);
        if (reason != null) return reason;
        ListTag moved = new ListTag();
        state.put("Moved", moved);
        for (int i=0; i<members.size(); i++) {
            var member = members.get(i);
            if (!RitualTravel.safe(dest, actor, member, points.get(i)) || !move(dest, member, points.get(i))) {
                LogUtils.getLogger().warn("Waystone transfer at {} interrupted; moved {}, pending {}", core, moved,
                        members.subList(i, members.size()).stream().map(LivingEntity::getUUID).toList());
                return moved.isEmpty() ? RitualRuntime.msg("travel_cancelled") : message("partial", moved.size(), members.size());
            }
            moved.add(NbtUtils.createUUID(member.getUUID()));
            if (level.getBlockEntity(core) != null) level.getBlockEntity(core).setChanged();
        }
        EnderGates.release(level, state);
        return null;
    }
    static boolean permit(LivingEntity entity, Vec3 to) {
        var event = new EntityTeleportEvent.EnderEntity(entity, to.x, to.y, to.z);
        return !MinecraftForge.EVENT_BUS.post(event) && event.getTargetX() == to.x && event.getTargetY() == to.y && event.getTargetZ() == to.z;
    }
    static boolean move(ServerLevel dest, LivingEntity entity, Vec3 to) {
        if (entity.level() != dest && entity.level().dimension() == EmberGate.EMBER) return false;
        entity.stopRiding();
        entity.ejectPassengers();
        if (entity instanceof net.minecraft.world.entity.Mob mob && mob.isLeashed()) mob.dropLeash(true, true);
        if (!entity.teleportTo(dest, to.x, to.y, to.z, Set.of(), entity.getYRot(), entity.getXRot())) return false;
        var arrived = dest.getEntity(entity.getUUID());
        if (arrived == null || arrived.position().distanceToSqr(to) > 1e-5) return false;
        arrived.setDeltaMovement(Vec3.ZERO);
        arrived.fallDistance = 0;
        return true;
    }
}
