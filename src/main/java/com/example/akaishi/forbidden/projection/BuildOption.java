package com.example.akaishi.forbidden.projection;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * One way the server may fill a cell during a one-click build. {@code state} is in the blueprint frame. A survival
 * build spends {@code count} of {@code cost}; an {@link Items#AIR} cost marks a creative-only cell.
 */
public record BuildOption(BlockState state, Item cost, int count, @Nullable PlaceHook afterPlace) {
    public BuildOption {
        cost = cost == null ? Items.AIR : cost;
        count = Math.max(1, count);
    }

    public static BuildOption of(BlockState state) {
        return new BuildOption(state, state.getBlock().asItem(), 1, null);
    }

    public BuildOption withCost(Item item, int amount) {
        return new BuildOption(state, item, amount, afterPlace);
    }

    public BuildOption withHook(PlaceHook hook) {
        return new BuildOption(state, cost, count, hook);
    }

    public boolean survivalBuildable() {
        return cost != Items.AIR;
    }

    /** Runs on the server after the whole build has been committed and neighbours were notified. */
    @FunctionalInterface
    public interface PlaceHook {
        void placed(ServerLevel level, BlockPos pos, ServerPlayer player, ProjectionPlacement placement);
    }
}
