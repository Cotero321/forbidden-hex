package com.example.akaishi.forbidden.ember;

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

    static int missing(ServerLevel level, BlockPos pos) {
        int missing = 0;
        for (int x = -2; x <= 2; x++) for (int y = 0; y <= 5; y++)
            if (frame(x,y) && !level.getBlockState(pos.offset(x,y,0)).is(EmberGate.STONE.get())) missing++;
        return missing;
    }

    private static boolean clear(ServerLevel level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1,1,0), pos.offset(1,4,0)))
            if (!level.isEmptyBlock(p)) return false;
        return true;
    }

    private static void open(ServerLevel level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1,1,0), pos.offset(1,4,0)))
            level.setBlockAndUpdate(p, EmberGate.PORTAL.get().defaultBlockState());
    }

    static boolean activate(ServerLevel level, BlockPos pos, ServerPlayer player) {
        boolean entering = level.dimension() == Level.NETHER;
        if (!entering && level.dimension() != EmberGate.EMBER) return false;
        GateNetwork network = data(level);
        if ((entering ? network.entrances : network.returns).containsKey(pos)) {
            EmberGate.tell(player, "active");
            return false;
        }
        int missing = missing(level, pos);
        if (missing != 0) {
            EmberGate.tell(player, "missing", missing);
            return false;
        }
        ServerLevel target = level.getServer().getLevel(entering ? EmberGate.EMBER : Level.NETHER);
        if (target == null || !clear(level, pos) || landing(level, pos) == null) {
            EmberGate.tell(player, "blocked");
            return false;
        }
        if (entering) {
            BlockPos exit = buildStation(target, pos);
            if (exit == null) {
                EmberGate.tell(player, "blocked");
                return false;
            }
            network.entrances.put(pos.immutable(), exit);
            network.returns.put(exit, pos.immutable());
        } else {
            BlockPos exit = network.nearestNether(target, pos);
            if (exit == null) {
                EmberGate.tell(player, "blocked");
                return false;
            }
            network.returns.put(pos.immutable(), exit);
        }
        open(level, pos);
        network.setDirty();
        EmberGate.tell(player, "active");
        return true;
    }

    private BlockPos nearestNether(ServerLevel level, BlockPos pos) {
        return entrances.keySet().stream().sorted(java.util.Comparator.comparingDouble(pos::distSqr))
                .limit(4).filter(p -> landing(level,p) != null).findFirst().orElse(null);
    }

    private static BlockPos buildStation(ServerLevel level, BlockPos origin) {
        for (int radius : new int[]{0,12,24,48,72,96}) for (int i=0; i<(radius==0 ? 1 : 4); i++) {
            int x = origin.getX() + (i==0 ? radius : i==1 ? -radius : 0);
            int z = origin.getZ() + (i==2 ? radius : i==3 ? -radius : 0);
            if (!level.getWorldBorder().isWithinBounds(new BlockPos(x-4,0,z-4))
                    || !level.getWorldBorder().isWithinBounds(new BlockPos(x+4,0,z+4))) continue;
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
                    if (!level.isEmptyBlock(p)) break;
                    level.setBlockAndUpdate(p, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
                }
            }
            level.setBlockAndUpdate(core, EmberGate.CORE.get().defaultBlockState());
            for (int dx=-2; dx<=2; dx++) for (int dy=0; dy<=5; dy++)
                if (frame(dx,dy)) level.setBlockAndUpdate(core.offset(dx,dy,0), EmberGate.STONE.get().defaultBlockState());
            open(level, core);
            return core;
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
        for (BlockPos p : BlockPos.betweenClosed(feet.offset(-1,0,-1), feet.offset(1,0,1))) {
            var floor = p.below();
            var state = level.getBlockState(floor);
            if (!level.getWorldBorder().isWithinBounds(p) || state.is(Blocks.MAGMA_BLOCK)
                    || !state.getFluidState().isEmpty() || !state.isCollisionShapeFullBlock(level, floor)
                    || !level.isEmptyBlock(p) || !level.isEmptyBlock(p.above()) || !level.isEmptyBlock(p.above(2))) return false;
        }
        return true;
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
            if (target == null) return;
            BlockPos dest = landing(target, exit);
            if (dest == null) dest = nearbyLanding(target, exit);
            if (dest == null && !entering) {
                BlockPos alternate = network.nearestNether(target, exit);
                if (alternate != null) dest = landing(target, alternate);
            }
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
