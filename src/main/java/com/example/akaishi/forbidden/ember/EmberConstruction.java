package com.example.akaishi.forbidden.ember;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Reserve four-block cells where players have built, including after a rebuild or demolition. */
@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class EmberConstruction extends SavedData {
    private final LongOpenHashSet cells = new LongOpenHashSet();

    private static EmberConstruction get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(tag -> {
            var data = new EmberConstruction();
            for (long cell : tag.getLongArray("Cells")) data.cells.add(cell);
            return data;
        }, EmberConstruction::new, "forbidden_hex_ember_construction");
    }

    @Override public CompoundTag save(CompoundTag tag) {
        tag.putLongArray("Cells", cells.toLongArray());
        return tag;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void placed(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != EmberGate.EMBER
                || !(event.getEntity() instanceof Player)) return;
        var data = get(level);
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi)
            multi.getReplacedBlockSnapshots().forEach(snapshot -> data.reserve(snapshot.getPos()));
        else data.reserve(event.getPos());
    }

    private void reserve(BlockPos pos) {
        if (cells.add(BlockPos.asLong(pos.getX() >> 2, pos.getY() >> 2, pos.getZ() >> 2))) setDirty();
    }

    public static boolean nearby(ServerLevel level, BlockPos pos) {
        var cells = get(level).cells;
        int x = pos.getX() >> 2, y = pos.getY() >> 2, z = pos.getZ() >> 2;
        for (int i = x-1; i <= x+1; i++) for (int j = y-1; j <= y+1; j++)
            for (int k = z-1; k <= z+1; k++)
                if (cells.contains(BlockPos.asLong(i, j, k))) return true;
        return false;
    }
}
