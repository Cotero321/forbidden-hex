package com.example.akaishi.forbidden.ember;

import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class EmberFluids {
    private static final ArrayDeque<Section> PENDING = new ArrayDeque<>();
    private static final Set<Section> QUEUED = new HashSet<>();

    /** 停服后统一清理余烬维度流体清理队列与传送门等待表。 */
    public static void clearAllServerState() {
        PENDING.clear();
        QUEUED.clear();
        GateNetwork.clearServerState();
    }

    private EmberFluids() {}

    public static boolean forbidden(BlockState state) {
        // Open cauldrons encode their contents in the block ID, not the fluid state.
        if (state.is(Blocks.WATER_CAULDRON)) return true;
        var fluid = state.getFluidState();
        return !fluid.isEmpty() && !Fluids.LAVA.isSame(fluid.getType()) && !UpperFluidContent.isSinkingWater(fluid);
    }

    public static BlockState dry(BlockState state) {
        if (state.is(Blocks.WATER_CAULDRON)) return Blocks.CAULDRON.defaultBlockState();
        if (state.hasProperty(BlockStateProperties.WATERLOGGED)) {
            var dry = state.setValue(BlockStateProperties.WATERLOGGED, false);
            if (dry.getFluidState().isEmpty()) return dry;
        }
        return Blocks.AIR.defaultBlockState();
    }

    @SubscribeEvent
    public static void load(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != EmberGate.EMBER
                || !(event.getChunk() instanceof LevelChunk chunk)) return;
        // Chunk load can run before full status. Do not request a chunk or change blocks here.
        for (int i = 0; i < chunk.getSectionsCount(); i++) {
            var section = chunk.getSection(i);
            if (!section.hasOnlyAir() && section.maybeHas(EmberFluids::forbidden)) {
                var key = new Section(chunk.getPos().x, chunk.getPos().z, i);
                if (QUEUED.add(key)) PENDING.addLast(key);
            }
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == EmberGate.EMBER) {
            PENDING.clear();
            QUEUED.clear();
        }
    }

    @SubscribeEvent
    public static void drain(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)
                || level.dimension() != EmberGate.EMBER) return;
        for (int i = 0; i < 4 && !PENDING.isEmpty(); i++) {
            var next = PENDING.removeFirst();
            QUEUED.remove(next);
            next.clean(level);
        }
    }

    private record Section(int cx, int cz, int index) {
        void clean(ServerLevel level) {
            var chunk = level.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null) return;
            var section = chunk.getSection(index);
            var pos = new BlockPos.MutableBlockPos();
            int bottom = chunk.getSectionYFromSectionIndex(index) << 4;
            boolean sounded = false;
            for (int y = 0; y < 16; y++) {
                if (bottom + y < -248 || bottom + y > 248) continue;
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                    BlockState state = section.getBlockState(x, y, z);
                    if (!forbidden(state)) continue;
                    pos.set((cx << 4) + x, bottom + y, (cz << 4) + z);
                    if (level.setBlock(pos, dry(state), 2) && !sounded) {
                        level.levelEvent(1501, pos, 0);
                        sounded = true;
                    }
                }
            }
        }
    }
}
