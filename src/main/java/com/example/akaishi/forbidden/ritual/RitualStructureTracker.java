package com.example.akaishi.forbidden.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 仪式结构的增量校验。仅服务端线程使用。
 *
 * <p>做法沿用源能祭坛：已加载的核心按其 9×9 范围覆盖的区块建立索引；{@code LevelChunk.setBlockState}
 * 的变化只在落在某个核心的结构槽位上时才把该核心记为待校验；同一 tick 内同一核心合并为一次判定。
 * 没有核心的世界、以及槽位以外的方块变化，都只做一次哈希查找，不产生扫描。
 */
public final class RitualStructureTracker {
    /** 每 tick 最多判定的核心数，避免大量核心同时变化时卡顿。 */
    private static final int MAX_PER_TICK = 16;
    private static final Map<ServerLevel, State> LEVELS = new HashMap<>();
    /** 写回 FORMED 时由我们自己触发的方块变化不再回流到本跟踪器。 */
    private static boolean applying;

    private RitualStructureTracker() {
    }

    private static final class State {
        private final Set<BlockPos> cores = new LinkedHashSet<>();
        private final Map<Long, Set<BlockPos>> watchers = new HashMap<>();
        private final Set<BlockPos> pending = new LinkedHashSet<>();
    }

    public static void add(ServerLevel level, BlockPos pos) {
        if (!level.getServer().isSameThread()) {
            BlockPos immutable = pos.immutable();
            level.getServer().execute(() -> add(level, immutable));
            return;
        }
        State state = LEVELS.computeIfAbsent(level, ignored -> new State());
        BlockPos immutable = pos.immutable();
        if (!state.cores.add(immutable)) {
            state.pending.add(immutable);
            return;
        }
        for (int x = (pos.getX() - RitualLayout.REACH) >> 4; x <= (pos.getX() + RitualLayout.REACH) >> 4; x++) {
            for (int z = (pos.getZ() - RitualLayout.REACH) >> 4; z <= (pos.getZ() + RitualLayout.REACH) >> 4; z++) {
                state.watchers.computeIfAbsent(ChunkPos.asLong(x, z), ignored -> new LinkedHashSet<>()).add(immutable);
            }
        }
        state.pending.add(immutable);
    }

    public static void remove(ServerLevel level, BlockPos pos) {
        if (!level.getServer().isSameThread()) {
            BlockPos immutable = pos.immutable();
            level.getServer().execute(() -> remove(level, immutable));
            return;
        }
        State state = LEVELS.get(level);
        if (state == null || !state.cores.remove(pos)) return;
        state.pending.remove(pos);
        state.watchers.values().forEach(values -> values.remove(pos));
        state.watchers.values().removeIf(Set::isEmpty);
    }

    public static void unload(ServerLevel level) {
        LEVELS.remove(level);
    }

    public static void clear() {
        LEVELS.clear();
    }

    /** LevelChunk.setBlockState 之后调用；只在变化落在某核心的槽位上时记为待校验。 */
    public static void blockChanged(ServerLevel level, BlockPos pos, BlockState before, BlockState after) {
        if (applying) return;
        if (!level.getServer().isSameThread()) {
            BlockPos immutable = pos.immutable();
            level.getServer().execute(() -> blockChanged(level, immutable, before, after));
            return;
        }
        State state = LEVELS.get(level);
        if (state == null) return;
        Set<BlockPos> sources = state.watchers.get(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        if (sources == null) return;
        for (BlockPos core : sources) {
            if (core.getY() != pos.getY()) continue;
            int dx = pos.getX() - core.getX();
            int dz = pos.getZ() - core.getZ();
            if (RitualLayout.isSlot(dx, dz)) state.pending.add(core);
        }
    }

    /** 区块加载后，把依赖该区块的核心重新排队（之前可能因槽位区块未加载而跳过）。 */
    public static void chunkLoaded(ServerLevel level, int chunkX, int chunkZ) {
        State state = LEVELS.get(level);
        if (state == null) return;
        Set<BlockPos> sources = state.watchers.get(ChunkPos.asLong(chunkX, chunkZ));
        if (sources != null) state.pending.addAll(sources);
    }

    public static void tick(ServerLevel level) {
        State state = LEVELS.get(level);
        if (state == null || state.pending.isEmpty()) return;
        List<BlockPos> batch = new ArrayList<>();
        Iterator<BlockPos> iterator = state.pending.iterator();
        while (iterator.hasNext() && batch.size() < MAX_PER_TICK) {
            batch.add(iterator.next());
            iterator.remove();
        }
        for (BlockPos core : batch) refresh(level, core, state);
    }

    private static void refresh(ServerLevel level, BlockPos core, State state) {
        if (!level.hasChunkAt(core)) return;
        if (!(level.getBlockState(core).getBlock() instanceof RitualCoreBlock)) {
            remove(level, core);
            return;
        }
        RitualStructure.Result result = RitualStructure.evaluate(level, core);
        if (result == null) return;
        applying = true;
        try {
            RitualStructure.apply(level, core, result);
        } finally {
            applying = false;
        }
    }
}
