package com.example.akaishi.forbidden.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public record WaystoneTarget(ResourceKey<Level> dimension, BlockPos pos, UUID stoneId, String name) {
    @Nullable public static WaystoneTarget find(ServerLevel level, BlockPos core, Player actor) {
        WaystoneTarget target = null;
        for (var pedestal : RitualRuntime.pedestals(level, core)) {
            var stack = pedestal.offering();
            if (!stack.is(WaystoneContent.MARK.get())) continue;
            CompoundTag tag = stack.getTagElement("Waystone");
            if (target != null || tag == null || !tag.hasUUID("Owner") || !actor.getUUID().equals(tag.getUUID("Owner"))) return null;
            target = read(tag);
            if (target == null) return null;
        }
        return target;
    }
    @Nullable public static WaystoneTarget read(@Nullable CompoundTag tag) {
        if (tag == null || !tag.hasUUID("Stone") || !tag.contains("Pos", Tag.TAG_LONG)) return null;
        var id = ResourceLocation.tryParse(tag.getString("Dimension"));
        return id == null ? null : new WaystoneTarget(ResourceKey.create(Registries.DIMENSION, id), BlockPos.of(tag.getLong("Pos")),
                tag.getUUID("Stone"), tag.getString("Name"));
    }
    public CompoundTag save() {
        CompoundTag data = new CompoundTag();
        data.putString("Dimension", dimension.location().toString());
        data.putLong("Pos", pos.asLong());
        data.putUUID("Stone", stoneId);
        data.putString("Name", name);
        return data;
    }
    public boolean valid(ServerLevel world) {
        return world.dimension().equals(dimension) && world.hasChunkAt(pos)
                && world.getBlockEntity(pos) instanceof WaystoneContent.StoneEntity stone && stone.identity.equals(stoneId);
    }
    public Component description() {
        return Component.literal((name.isBlank() ? "" : name + " · ") + dimension.location() + " · " + pos.toShortString());
    }
}
