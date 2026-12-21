package com.example.akaishi.forbidden.ember;

import com.example.akaishi.forbidden.nether.worldgen.EmberBasins;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class GateNetwork extends SavedData {
    private final Map<BlockPos, BlockPos> entrances = new HashMap<>();
    private final Map<BlockPos, BlockPos> returns = new HashMap<>();
    private record Crossing(BlockPos core, int start, int last) {}
    private static final Map<ServerPlayer, Crossing> waiting = new WeakHashMap<>();
    private static final ThreadLocal<ServerPlayer> crossing = new ThreadLocal<>();

    static void clearServerState() {
        waiting.clear();
        crossing.remove();
    }

    private static GateNetwork data(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                GateNetwork::load, GateNetwork::new, "forbidden_hex_ember_gates");
    }

    private static GateNetwork load(CompoundTag tag) {
        var result = new GateNetwork();
        for (Tag value : tag.getList("Gates", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) value;
            BlockPos nether = BlockPos.of(entry.getLong("Nether"));
            BlockPos ember = BlockPos.of(entry.getLong("Ember"));
            result.returns.put(ember, nether);
            if (entry.getBoolean("Primary")) result.entrances.put(nether, ember);
        }
        return result;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        returns.forEach((ember, nether) -> {
            CompoundTag entry = new CompoundTag();
            entry.putLong("Nether", nether.asLong());
            entry.putLong("Ember", ember.asLong());
            entry.putBoolean("Primary", ember.equals(entrances.get(nether)));
            list.add(entry);
        });
        tag.put("Gates", list);
        return tag;
    }

    private static boolean frame(int x, int y) {
        return Math.abs(x) == 2 || y == 5 || (y == 0 && x != 0);
    }

    private static boolean frameComplete(ServerLevel level, BlockPos pos, ServerPlayer player) {
        int left = 0, right = 0, top = 0, base = 0;
        for (int x = -2; x <= 2; x++) for (int y = 0; y <= 5; y++)
            if (frame(x,y) && !level.getBlockState(pos.offset(x,y,0)).is(EmberGate.STONE.get())) {
                if (y == 5) top++;
                else if (y == 0) base++;
                else if (x < 0) left++;
                else right++;
            }
        int count = left + right + top + base;
        if (count == 0) return true;
        if (player != null) {
            // A player on the north side faces south, with east on their left.
            boolean north = player.getZ() < pos.getZ() + .5;
            EmberGate.tell(player, "missing", count, north ? right : left, north ? left : right, top, base);
        }
        return false;
    }

    private static boolean clear(ServerLevel level, BlockPos pos, boolean repair) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1,1,0), pos.offset(1,4,0)))
            if (!level.isEmptyBlock(p) && !(repair && level.getBlockState(p).is(EmberGate.PORTAL.get()))) return false;
        return true;
    }

    private static final class GateBuild implements AutoCloseable {
        private record Placement(ServerLevel level, BlockPos pos, Block block) {}
        private final java.util.ArrayList<Placement> placed = new java.util.ArrayList<>();

        boolean place(ServerLevel level, BlockPos pos, Block block) {
            if (!level.isEmptyBlock(pos) || !level.setBlockAndUpdate(pos, block.defaultBlockState())) return false;
            placed.add(new Placement(level, pos.immutable(), block));
            return level.getBlockState(pos).is(block);
        }

        boolean open(ServerLevel level, BlockPos pos) {
            for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1,1,0), pos.offset(1,4,0))) {
                if (!level.getBlockState(p).is(EmberGate.PORTAL.get()) && !place(level, p, EmberGate.PORTAL.get()))
                    return false;
            }
            return true;
        }

        void commit() { placed.clear(); }

        @Override public void close() {
            for (int i = placed.size()-1; i >= 0; i--) {
                var p = placed.get(i);
                if (p.level.getBlockState(p.pos).is(p.block)) p.level.removeBlock(p.pos, false);
            }
        }
    }

    private static boolean restore(ServerLevel level, BlockPos core) {
        if (!level.getWorldBorder().isWithinBounds(core) || !level.getBlockState(core).is(EmberGate.CORE.get())
                || !frameComplete(level, core, null) || !clear(level, core, true)) return false;
        try (var build = new GateBuild()) {
            if (!build.open(level, core)) return false;
            build.commit();
            return true;
        }
    }

    static void inspect(ServerLevel level, BlockPos pos, ServerPlayer player) {
        if (!frameComplete(level, pos, player)) return;
        GateNetwork network = data(level);
        boolean active = level.dimension() == Level.NETHER ? network.entrances.containsKey(pos)
                : level.dimension() == EmberGate.EMBER && network.returns.containsKey(pos);
        if (active) EmberGate.tell(player, restore(level, pos) ? "active" : "blocked");
        else EmberGate.tell(player, clear(level, pos, false) ? "ready" : "blocked");
    }

    static boolean activate(ServerLevel level, BlockPos pos, ServerPlayer player) {
        boolean entering = level.dimension() == Level.NETHER;
        if (!entering && level.dimension() != EmberGate.EMBER) return false;
        GateNetwork network = data(level);
        if ((entering ? network.entrances : network.returns).containsKey(pos)) {
            inspect(level, pos, player);
            return false;
        }
        if (!level.getBlockState(pos).is(EmberGate.CORE.get()) || !frameComplete(level, pos, player)) return false;
        ServerLevel target = level.getServer().getLevel(entering ? EmberGate.EMBER : Level.NETHER);
        if (target == null || !clear(level, pos, false) || landing(level, pos) == null) {
            EmberGate.tell(player, "blocked");
            return false;
        }
        try (var build = new GateBuild()) {
            BlockPos exit = entering ? buildStation(target, pos, build) : network.nearestNether(target, pos, null);
            if (exit == null || !build.open(level, pos)) {
                EmberGate.tell(player, "blocked");
                return false;
            }
            if (entering) {
                network.entrances.put(pos.immutable(), exit);
                network.returns.put(exit, pos.immutable());
            } else {
                network.returns.put(pos.immutable(), exit);
            }
            build.commit();
        }
        network.setDirty();
        EmberGate.tell(player, "active");
        return true;
    }

    private BlockPos nearestNether(ServerLevel level, BlockPos pos, BlockPos exclude) {
        // Keep remote chunk loads bounded even on long-running multiplayer worlds.
        int remote = 0;
        var sorted = entrances.keySet().stream().filter(p -> !p.equals(exclude))
                .sorted(java.util.Comparator.comparingDouble(pos::distSqr)).toList();
        for (BlockPos candidate : sorted) {
            if (!level.hasChunkAt(candidate) && ++remote > 4) continue;
            if (restore(level, candidate) && landing(level, candidate) != null) return candidate;
        }
        return null;
    }

    private static BlockPos buildStation(ServerLevel level, BlockPos origin, GateBuild build) {
        int attempts = 0;
        for (int radius : new int[]{0,12,24,48,72,96,128,160,192}) for (int i=0; i<(radius==0 ? 1 : 4); i++) {
            int x = origin.getX() + (i==0 ? radius : i==1 ? -radius : 0);
            int z = origin.getZ() + (i==2 ? radius : i==3 ? -radius : 0);
            if (!level.getWorldBorder().isWithinBounds(new BlockPos(x-4,0,z-4))
                    || !level.getWorldBorder().isWithinBounds(new BlockPos(x+4,0,z+4))) continue;
            if (EmberBasins.unsafeGateSite(level, x, z)) continue;
            if (++attempts > 21) return null; // Keep the original worst-case chunk loading budget.
            // Level.getHeight returns the build floor for an unloaded column.
            for (int cx = (x-3) >> 4; cx <= (x+3) >> 4; cx++)
                for (int cz = (z-4) >> 4; cz <= (z+2) >> 4; cz++) level.getChunk(cx, cz);
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            boolean dry = true;
            for (int dx=-3; dx<=3; dx++) for (int dz=-4; dz<=2; dz++) {
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x+dx,z+dz);
                BlockPos floor = new BlockPos(x+dx,y-1,z+dz);
                if (!level.getFluidState(floor).isEmpty() || !level.getBlockState(floor).isSolidRender(level, floor))
                    dry = false;
                low = Math.min(low,y);
                high = Math.max(high,y);
            }
            if (!dry || high-low > 5 || high < 12 || high > 240) continue;
            BlockPos core = new BlockPos(x, high, z);
            boolean empty = true;
            for (BlockPos p : BlockPos.betweenClosed(core.offset(-3,0,-4), core.offset(3,6,2)))
                if (!level.isEmptyBlock(p)) { empty = false; break; }
            if (!empty) continue;
            for (int dx=-3; dx<=3; dx++) for (int dz=-4; dz<=2; dz++) {
                for (int dy=0; dy>=low-high; dy--) {
                    BlockPos p = core.offset(dx,dy,dz);
                    if (dy < 0 && !level.isEmptyBlock(p)) break;
                    Block block = dy == 0 && dz == 0 && Math.abs(dx) <= 2
                            ? (dx == 0 ? EmberGate.CORE.get() : EmberGate.STONE.get())
                            : Blocks.POLISHED_BLACKSTONE_BRICKS;
                    if (!build.place(level, p, block)) return null;
                }
            }
            for (int dx=-2; dx<=2; dx++) for (int dy=1; dy<=5; dy++)
                if (frame(dx,dy) && !build.place(level, core.offset(dx,dy,0), EmberGate.STONE.get())) return null;
            return build.open(level, core) && landing(level, core) != null ? core : null;
        }
        return null;
    }

    private static BlockPos landing(ServerLevel level, BlockPos core) {
        if (!level.getWorldBorder().isWithinBounds(core) || !level.getBlockState(core).is(EmberGate.CORE.get())) return null;
        for (int z : new int[]{-2,2,-3,3}) for (int x : new int[]{0,-1,1,-2,2}) {
            BlockPos p = core.offset(x,1,z);
            if (safePlatform(level, p)) return p;
        }
        return null;
    }

    private static boolean safePlatform(ServerLevel level, BlockPos feet) {
        return safePlatform(level, feet, false);
    }

    private static boolean safePlatform(ServerLevel level, BlockPos feet, boolean repairFloor) {
        if (level.isOutsideBuildHeight(feet.below()) || level.isOutsideBuildHeight(feet.above(2))) return false;
        for (BlockPos p : BlockPos.betweenClosed(feet.offset(-1,0,-1), feet.offset(1,0,1))) {
            var floor = p.below();
            var state = level.getBlockState(floor);
            if (!level.getWorldBorder().isWithinBounds(p) || state.is(Blocks.MAGMA_BLOCK)
                    || !state.getFluidState().isEmpty()
                    || (!(repairFloor && state.isAir()) && !state.isCollisionShapeFullBlock(level, floor))
                    || !level.isEmptyBlock(p) || !level.isEmptyBlock(p.above()) || !level.isEmptyBlock(p.above(2))) return false;
        }
        return true;
    }

    private static BlockPos repairLanding(ServerLevel level, BlockPos core) {
        if (!level.getWorldBorder().isWithinBounds(core) || !level.getBlockState(core).is(EmberGate.CORE.get())) return null;
        // North apron only. The south side of the Nether platform contains the access shaft.
        for (int x : new int[]{0, -1, 1, -2, 2}) {
            BlockPos feet = core.offset(x, 1, -2);
            if (!safePlatform(level, feet, true)) continue;
            try (var build = new GateBuild()) {
                for (BlockPos floor : BlockPos.betweenClosed(feet.offset(-1,-1,-1), feet.offset(1,-1,1))) {
                    if (level.isEmptyBlock(floor) && !build.place(level, floor, Blocks.POLISHED_BLACKSTONE_BRICKS)) break;
                }
                if (safePlatform(level, feet)) {
                    build.commit();
                    return feet;
                }
            }
        }
        return null;
    }

    private static BlockPos nearbyLanding(ServerLevel level, BlockPos core) {
        if (!level.getWorldBorder().isWithinBounds(core) || !level.getBlockState(core).is(EmberGate.CORE.get())) return null;
        // Only search the station vicinity. Never excavate a player's construction.
        for (int r=4; r<=9; r++) for (int h : new int[]{1,2,0,3,-1,4}) {
            for (int i=-r; i<r; i++) for (var direction : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                var p = core.above(h).relative(direction, r).relative(direction.getClockWise(), i);
                if (safePlatform(level, p)) return p;
            }
        }
        return null;
    }

    public static boolean locked(ServerPlayer player, ServerLevel destination) {
        return player.level().dimension() == EmberGate.EMBER && player.level() != destination
                && player.isAlive() && crossing.get() != player;
    }

    @SubscribeEvent
    public static void blockOtherTravel(EntityTravelToDimensionEvent event) {
        if (event.getEntity().level().dimension() == EmberGate.EMBER && event.getDimension() != EmberGate.EMBER
                && crossing.get() != event.getEntity()
                && event.getEntity().isAlive()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void protect(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (event.getState().is(EmberGate.CORE.get()) || event.getState().is(EmberGate.PORTAL.get())) {
            event.setCanceled(true);
        } else if (event.getState().is(EmberGate.STONE.get())) {
            for (int x=-2;x<=2;x++) for (int y=0;y<=5;y++)
                if (frame(x,y) && level.getBlockState(event.getPos().offset(-x,-y,0)).is(EmberGate.CORE.get())) {
                    event.setCanceled(true);
                    return;
                }
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        ServerLevel level = player.serverLevel();
        boolean entering = level.dimension() == Level.NETHER;
        if (!entering && level.dimension() != EmberGate.EMBER) return;
        BlockPos feet = player.blockPosition();
        if (!level.getBlockState(feet).is(EmberGate.PORTAL.get()) || player.isPassenger()
                || player.isVehicle() || !player.isAlive()) {
            waiting.remove(player);
            return;
        }
        GateNetwork network = data(level);
        var routes = entering ? network.entrances : network.returns;
        for (int dx=-1;dx<=1;dx++) for (int dy=1;dy<=4;dy++) {
            BlockPos core = feet.offset(dx,-dy,0);
            BlockPos exit = routes.get(core);
            if (exit == null) continue;
            Crossing old = waiting.get(player);
            int now = player.tickCount;
            int start = old != null && old.core.equals(core) && old.last == now-1 ? old.start : now;
            waiting.put(player, new Crossing(core,start,now));
            if (now-start < 39) return;
            waiting.remove(player);
            ServerLevel target = level.getServer().getLevel(entering ? EmberGate.EMBER : Level.NETHER);
            if (target == null || !restore(level, core)) {
                EmberGate.tell(player, "blocked");
                return;
            }
            // Never send someone into Ember through a station that cannot take them back.
            boolean intact = restore(target, exit);
            BlockPos dest = intact ? landing(target, exit) : null;
            if (dest == null && intact) dest = nearbyLanding(target, exit);
            if (dest == null && !entering) {
                BlockPos alternate = network.nearestNether(target, exit, exit);
                if (alternate != null) dest = landing(target, alternate);
                else if (!intact) {
                    dest = landing(target, exit);
                    if (dest == null) dest = nearbyLanding(target, exit);
                }
            }
            if (dest == null && (intact || !entering)) dest = repairLanding(target, exit);
            if (dest == null) {
                EmberGate.tell(player, "blocked");
                return;
            }
            crossing.set(player);
            try {
                player.teleportTo(target, dest.getX()+.5, dest.getY(), dest.getZ()+.5, 180, 0);
                player.fallDistance = 0;
            } finally {
                crossing.remove();
            }
            return;
        }
    }
}
