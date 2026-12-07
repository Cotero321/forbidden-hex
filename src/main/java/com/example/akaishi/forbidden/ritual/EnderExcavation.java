package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.config.ModConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

import java.util.*;

@Mod.EventBusSubscriber(modid="forbidden_hex")
public final class EnderExcavation {
    private static final Set<Block> ALLOWED = Set.of(Blocks.STONE, Blocks.DEEPSLATE, Blocks.DIRT, Blocks.SAND,
            Blocks.GRAVEL, Blocks.NETHERRACK, Blocks.END_STONE);
    private record Job(ServerLevel level, BlockPos core, RitualCoreBlockEntity altar, UUID actor, CompoundTag ledger) {}
    private static final Map<RitualCoreBlockEntity, Job> RUNNING = new HashMap<>();
    private static final String LEDGER = "ForbiddenHexExcavation";
    private EnderExcavation() {}

    static void prepare(BlockPos core, Player actor, CompoundTag state) {
        int side = actor.isShiftKeyDown() ? 3 : 7;
        Direction direction = actor.getDirection();
        BlockPos center = core.relative(direction, 5+side/2);
        BlockPos min = center.offset(-side/2, 0, -side/2);
        state.putLong("Min", min.asLong());
        state.putInt("Side", side);
    }
    static Component describe(CompoundTag state) {
        int side = state.getInt("Side");
        var min = BlockPos.of(state.getLong("Min"));
        return EnderRituals.message("excavate", min.toShortString(), min.offset(side-1,side-1,side-1).toShortString(), side);
    }
    static @Nullable Component check(ServerLevel level, CompoundTag state) {
        int side = state.getInt("Side");
        if (side != 3 && side != 7) return RitualRuntime.msg("travel_changed");
        var min = BlockPos.of(state.getLong("Min"));
        var max = min.offset(side-1,side-1,side-1);
        if (!level.hasChunksAt(min,max) || level.isOutsideBuildHeight(min) || level.isOutsideBuildHeight(max))
            return EnderRituals.message("excavate_unloaded");
        return null;
    }
    static @Nullable Component start(ServerLevel level, BlockPos core, Player actor, CompoundTag state) {
        if (!(level.getBlockEntity(core) instanceof RitualCoreBlockEntity altar)) return RitualRuntime.msg("travel_changed");
        if (RUNNING.containsKey(altar)) return EnderRituals.message("excavate_busy");
        if (!ModConfig.RITUAL_EXCAVATION_DISCARD_DROPS.get() && stores(level, core, actor).isEmpty()) return EnderRituals.message("excavate_store");
        CompoundTag ledger = state.copy();
        ledger.putInt("Cursor",0);
        ledger.putInt("Mined",0);
        ledger.putBoolean("Active",true);
        altar.getPersistentData().put(LEDGER,ledger);
        altar.setChanged();
        RUNNING.put(altar,new Job(level, core.immutable(), altar, actor.getUUID(), ledger));
        return null;
    }
    private static List<IItemHandler> stores(ServerLevel world, BlockPos core, Player actor) {
        var handlers = new ArrayList<IItemHandler>();
        for (Direction side : Direction.values()) {
            var pos = core.relative(side);
            if (!world.hasChunkAt(pos) || !world.mayInteract(actor,pos)) continue;
            var block = world.getBlockEntity(pos);
            if (block != null) block.getCapability(ForgeCapabilities.ITEM_HANDLER,side.getOpposite()).ifPresent(handlers::add);
        }
        return handlers;
    }
    private static ItemStack insert(List<IItemHandler> handlers, ItemStack stack, boolean simulate) {
        for (var handler : handlers) {
            if (stack.isEmpty()) break;
            stack = ItemHandlerHelper.insertItemStacked(handler,stack,simulate);
        }
        return stack;
    }
    private static boolean mine(Job job, BlockPos pos, Player actor, List<IItemHandler> stores) {
        ServerLevel world = job.level;
        if (!world.hasChunkAt(pos) || !world.getWorldBorder().isWithinBounds(pos) || !world.mayInteract(actor,pos)) return false;
        var state = world.getBlockState(pos);
        if (!ALLOWED.contains(state.getBlock()) || state.hasBlockEntity() || world.getBlockEntity(pos) != null
                || state.getDestroySpeed(world,pos) < 0 || actor.blockActionRestricted(world,pos,net.minecraft.world.level.GameType.SURVIVAL)) return false;
        if (MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(world,pos,state,actor)) || world.getBlockState(pos) != state) return false;
        boolean discard = ModConfig.RITUAL_EXCAVATION_DISCARD_DROPS.get();
        var tool = new ItemStack(Items.IRON_PICKAXE);
        var drops = discard ? List.<ItemStack>of() : Block.getDrops(state,world,pos,null,actor,tool);
        if (drops.stream().anyMatch(drop -> !insert(stores,drop.copy(),true).isEmpty())) return false;
        if (!world.destroyBlock(pos,false,actor)) return false;
        for (var drop : drops) {
            var left = insert(stores,drop,false);
            // A modded inventory may change between simulation and insertion in its callback.
            if (!left.isEmpty()) Block.popResource(world,job.core.above(),left);
        }
        return true;
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var server = event.getServer();
        for (var job : List.copyOf(RUNNING.values())) {
            if (job.level.getServer() != server) continue;
            var actor = server.getPlayerList().getPlayer(job.actor);
            var tag = job.ledger;
            int side = tag.getInt("Side"), total = side*side*side, cursor = tag.getInt("Cursor");
            boolean live = actor != null && actor.level() == job.level && job.level.hasChunkAt(job.core)
                    && job.level.getBlockEntity(job.core) == job.altar && RitualRuntime.canAct(job.level, job.core, actor)
                    && check(job.level,tag) == null;
            if (live) {
                var min = BlockPos.of(tag.getLong("Min"));
                var stores = stores(job.level,job.core,actor);
                int end = Math.min(cursor+64,total);
                int mined = tag.getInt("Mined");
                for (;cursor<end;cursor++) {
                    var pos = min.offset(cursor%side,cursor/(side*side),(cursor/side)%side);
                    if (mine(job,pos,actor,stores)) mined++;
                }
                tag.putInt("Mined",mined);
                tag.putInt("Cursor",cursor);
            }
            if (!live || cursor >= total) {
                RUNNING.remove(job.altar);
                tag.putBoolean("Active",false);
                if (actor != null) actor.displayClientMessage(EnderRituals.message("excavate_done",cursor,tag.getInt("Mined")),false);
            }
            job.altar.setChanged();
        }
    }
    @SubscribeEvent public static void stop(ServerStoppingEvent event) {
        RUNNING.values().removeIf(job -> {
            if (job.level.getServer() != event.getServer()) return false;
            job.ledger.putBoolean("Active",false);
            job.altar.setChanged();
            return true;
        });
    }
}
