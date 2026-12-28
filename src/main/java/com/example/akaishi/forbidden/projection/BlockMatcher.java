package com.example.akaishi.forbidden.projection;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;

/** Decides whether the block standing at a projected cell already satisfies it. */
@FunctionalInterface
public interface BlockMatcher {
    boolean test(Context context);

    /**
     * @param state      the block actually in the world
     * @param localState the same block rotated back into the blueprint frame
     */
    record Context(BlockGetter level, BlockPos pos, BlockState state, BlockState localState,
                   ProjectionPlacement placement) {
    }

    /** Same block, any state. */
    static BlockMatcher block(Block block) {
        return context -> context.state().is(block);
    }

    /** Exactly this blueprint-frame state. */
    static BlockMatcher state(BlockState expected) {
        return context -> context.localState() == expected;
    }

    /** Same block and the listed properties equal to {@code expected}'s, in the blueprint frame. */
    static BlockMatcher properties(BlockState expected, Collection<? extends Property<?>> properties) {
        List<? extends Property<?>> checked = List.copyOf(properties);
        return context -> {
            BlockState local = context.localState();
            if (!local.is(expected.getBlock())) return false;
            for (Property<?> property : checked) {
                if (!local.hasProperty(property) || !local.getValue(property).equals(expected.getValue(property))) {
                    return false;
                }
            }
            return true;
        };
    }

    static BlockMatcher tag(TagKey<Block> tag) {
        return context -> context.state().is(tag);
    }

    static BlockMatcher anyOf(List<BlockMatcher> matchers) {
        List<BlockMatcher> options = List.copyOf(matchers);
        return context -> {
            for (BlockMatcher matcher : options) {
                if (matcher.test(context)) return true;
            }
            return false;
        };
    }

    /** Orientation-aware predicate over the blueprint-frame state. */
    static BlockMatcher local(Predicate<BlockState> predicate) {
        return context -> predicate.test(context.localState());
    }
}
