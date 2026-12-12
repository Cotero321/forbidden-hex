package com.example.akaishi.forbidden.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.*;

import static com.example.akaishi.forbidden.ritual.EnderRituals.message;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class EnderGates {
    private static final TicketType<UUID> TICKET = TicketType.create("forbidden_hex_ritual_destination", UUID::compareTo, 200);
    private static final Map<UUID, Lease> LEASES = new HashMap<>();
    private static final Map<UUID, Gate> GATES = new HashMap<>();
    private static final String MARKER = "ForbiddenHexGate";
    private EnderGates() {}

    private record Lease(ServerLevel origin, BlockPos core, ServerLevel dest, ChunkPos chunk, long expires) {}
    private record Mouth(ServerLevel world, BlockPos anchor, AreaEffectCloud cloud) {}
    private static final class Gate {
        final WaystoneTarget target;
        final UUID owner;
        final Mouth first, second;
        final Set<UUID> inside = new HashSet<>();
        long paidThrough;
        Gate(WaystoneTarget target, UUID owner, Mouth first, Mouth second) {
            this.target = target;
            this.owner = owner;
            this.first = first;
            this.second = second;
        }
    }
    private static long now(ServerLevel level) { return level.getServer().overworld().getGameTime(); }
    private static @Nullable UUID id(CompoundTag state) { return state.hasUUID("GateId") ? state.getUUID("GateId") : null; }
    static boolean capacity(ServerLevel level, CompoundTag state) {
        return LEASES.containsKey(id(state)) || LEASES.values().stream().filter(l -> l.origin.getServer() == level.getServer()).count() < 4;
    }
    static boolean canSustain(ServerLevel origin, BlockPos core, @Nullable Player actor) {
        return actor != null && actor.isAlive() && !actor.isSpectator() && actor.mayBuild()
                && (!(actor instanceof net.minecraft.server.level.ServerPlayer serverPlayer) || !serverPlayer.hasDisconnected())
                && origin.mayInteract(actor, core);
    }
    static boolean regionReady(ServerLevel dest, BlockPos pos) {
        var chunk = new ChunkPos(pos);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
            if (dest.getChunkSource().getChunkNow(chunk.x+x, chunk.z+z) == null) return false;
        return true;
    }
    static boolean await(ServerLevel origin, BlockPos core, CompoundTag state) {
        var target = WaystoneTarget.read(state.getCompound("Target"));
        if (target == null || state.getBoolean("TicketFailed")) return false;
        if (EnderWaystoneTravel.crossesEmber(origin, target)) {
            release(origin, state);
            return false;
        }
        ServerLevel dest = origin.getServer().getLevel(target.dimension());
        if (dest == null) return false;
        var chunk = new ChunkPos(target.pos());
        if (state.contains("TicketUntil") && now(origin) >= state.getLong("TicketUntil")) {
            release(origin, state);
            state.putBoolean("TicketFailed", true);
            return true;
        }
        if (regionReady(dest, target.pos())) return false;
        if (!capacity(origin, state)) {
            state.putBoolean("TicketFailed", true);
            return true;
        }
        if (id(state) == null) state.putUUID("GateId", UUID.randomUUID());
        UUID key = id(state);
        if (!LEASES.containsKey(key)) {
            if (!state.contains("TicketUntil")) state.putLong("TicketUntil", now(origin)+200);
            LEASES.put(key, new Lease(origin, core.immutable(), dest, chunk, state.getLong("TicketUntil")));
            // Radius one makes the surrounding eight chunks reach FULL without force-ticking them.
            dest.getChunkSource().addRegionTicket(TICKET, chunk, 1, key);
        }
        return true;
    }
    private static void removeLease(UUID key) {
        Lease lease = LEASES.remove(key);
        if (lease != null) lease.dest.getChunkSource().removeRegionTicket(TICKET, lease.chunk, 1, key);
    }
    static void release(ServerLevel level, CompoundTag state) { removeLease(id(state)); }
    static boolean active(ServerLevel level, CompoundTag state) { return GATES.containsKey(id(state)); }
    static boolean available(ServerLevel level, WaystoneTarget target, CompoundTag state) {
        return GATES.entrySet().stream().noneMatch(e -> !e.getKey().equals(id(state)) && e.getValue().first.world.getServer() == level.getServer()
                && e.getValue().target.stoneId().equals(target.stoneId()));
    }
    private static Mouth mouth(ServerLevel world, BlockPos anchor, UUID id) {
        var cloud = new AreaEffectCloud(world, anchor.getX()+0.5, anchor.getY()+1.0, anchor.getZ()+0.5);
        cloud.setParticle(ParticleTypes.PORTAL);
        cloud.setRadius(0.65f);
        cloud.setWaitTime(0);
        cloud.setDuration(1220);
        cloud.getPersistentData().putUUID(MARKER, id);
        return new Mouth(world, anchor.immutable(), cloud);
    }
    static @Nullable Component open(ServerLevel level, BlockPos core, Player actor, ServerLevel dest, WaystoneTarget target, CompoundTag state) {
        if (EnderWaystoneTravel.crossesEmber(level, target)) return message("dimension");
        if (!available(level, target, state)) return message("gate_busy");
        if (id(state) == null) state.putUUID("GateId", UUID.randomUUID());
        UUID key = id(state);
        Mouth a = mouth(level, core, key), b = mouth(dest, target.pos(), key);
        var gate = new Gate(target, actor.getUUID(), a, b);
        GATES.put(key, gate);
        gate.paidThrough = now(level)-1;
        if (!level.addFreshEntity(a.cloud) || !dest.addFreshEntity(b.cloud)) {
            close(level, state);
            return message("gate_closed");
        }
        state.putBoolean("GateOpen", true);
        state.putLong("GateOpenedAt", now(level));
        release(level, state);
        return null;
    }
    static void power(ServerLevel level, CompoundTag state) {
        Gate gate = GATES.get(id(state));
        if (gate != null) gate.paidThrough = now(level)+19;
    }
    static void close(ServerLevel level, CompoundTag state) { close(id(state)); }
    private static void close(UUID key) {
        Gate gate = GATES.remove(key);
        if (gate != null) {
            gate.first.cloud.discard();
            gate.second.cloud.discard();
        }
    }
    @SubscribeEvent public static void join(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel) || !(event.getEntity() instanceof AreaEffectCloud cloud)) return;
        var data = cloud.getPersistentData();
        if (data.hasUUID(MARKER) && !GATES.containsKey(data.getUUID(MARKER))) event.setCanceled(true);
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var server = event.getServer();
        long tick = server.overworld().getGameTime();
        for (UUID key : List.copyOf(LEASES.keySet())) {
            var lease = LEASES.get(key);
            if (lease.origin.getServer() == server && (tick >= lease.expires || !lease.origin.hasChunkAt(lease.core)
                    || !(lease.origin.getBlockEntity(lease.core) instanceof RitualCoreBlockEntity core) || core.run() == null)) removeLease(key);
        }
        for (UUID key : List.copyOf(GATES.keySet())) {
            Gate gate = GATES.get(key);
            if (gate.first.world.getServer() != server) continue;
            var actor = server.getPlayerList().getPlayer(gate.owner);
            if (actor == null || EnderWaystoneTravel.crossesEmber(gate.first.world, gate.target)
                    || !valid(gate.first) || !valid(gate.second) || !gate.target.valid(gate.second.world)
                    || !(gate.first.world.getBlockEntity(gate.first.anchor) instanceof RitualCoreBlockEntity core)
                    || core.run() == null) {
                close(key);
                continue;
            }
            if (tick > gate.paidThrough) continue;
            Set<UUID> touching = new HashSet<>();
            cross(gate, gate.first, gate.second, actor, touching);
            cross(gate, gate.second, gate.first, actor, touching);
            gate.inside.retainAll(touching);
        }
    }
    private static boolean valid(Mouth mouth) {
        return mouth.world.hasChunkAt(mouth.anchor) && mouth.cloud.isAlive() && !mouth.cloud.isRemoved();
    }
    private static void cross(Gate gate, Mouth from, Mouth to, Player actor, Set<UUID> touching) {
        AABB bounds = new AABB(from.anchor.above()).inflate(0.15,0.2,0.15);
        for (var entity : from.world.getEntitiesOfClass(LivingEntity.class, bounds, e -> e.isAlive() && !e.isSpectator())) {
            if (EnderFields.boss(entity)) continue;
            touching.add(entity.getUUID());
            if (gate.inside.contains(entity.getUUID())) continue;
            Player authority = entity instanceof Player p ? p : actor;
            if (!from.world.mayInteract(authority, from.anchor) || !to.world.mayInteract(authority, to.anchor)) continue;
            Vec3 landing = EnderWaystoneTravel.landing(to.world, authority, entity, to.anchor);
            if (landing == null || !EnderWaystoneTravel.permit(entity, landing)
                    || !RitualTravel.safe(to.world, authority, entity, landing)) continue;
            if (EnderWaystoneTravel.move(to.world, entity, landing)) gate.inside.add(entity.getUUID());
        }
    }
    @SubscribeEvent public static void stop(ServerStoppingEvent event) {
        MinecraftServer server = event.getServer();
        for (UUID key : List.copyOf(LEASES.keySet())) if (LEASES.get(key).origin.getServer() == server) removeLease(key);
        for (UUID key : List.copyOf(GATES.keySet())) if (GATES.get(key).first.world.getServer() == server) close(key);
    }
}
