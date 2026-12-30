package com.example.akaishi.forbidden.nether.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.function.BiConsumer;

/**
 * 「烬源王庭」FHPL v3 蓝图（{@code ember_court_v3.fhpl}，256×104×256）的运行时单例外观。
 * <p>
 * 底层完全委托给通用 {@link ChunkColumnBlueprint} 分柱压缩引擎，并内嵌 {@link BlueprintMetadata}
 * （功能锚点、殿堂区域盒、5 处封门盒、43 宝箱分区战利品规则及台基/自然护坡策略）。
 * 整座宫城共用一个 {@code quarterTurns}；一次旋转把源 +u（东）映射到世界 +z（南），即 {@link Rotation#CLOCKWISE_90}。
 */
public final class PalaceBlueprint {

    public static final String RESOURCE = "/data/forbidden_hex/palace/ember_court_v3.fhpl";
    public static final int FORMAT_VERSION = ChunkColumnBlueprint.FORMAT_VERSION;
    /** 源蓝图（体素+元数据）SHA256 前 16 位；资源与登记版本不一致时拒绝加载。 */
    public static final String SOURCE_SHA_PREFIX = "b0a711ca3b2fd0bf";
    public static final int SIZE = 256, HEIGHT = 104, COLUMNS_PER_SIDE = 16, COLUMN_BYTES = 16 * 16 * HEIGHT;

    @FunctionalInterface
    public interface BlockVisitor {
        void accept(BlockPos pos, BlockState state, int u, int localY, int v);
    }

    private final ChunkColumnBlueprint delegate;

    private PalaceBlueprint(ChunkColumnBlueprint delegate) {
        if (delegate.sizeX() != SIZE || delegate.height() != HEIGHT || delegate.sizeZ() != SIZE) {
            throw new IllegalStateException("Palace blueprint size mismatch: "
                    + delegate.sizeX() + "x" + delegate.height() + "x" + delegate.sizeZ());
        }
        this.delegate = delegate;
    }

    private static final class Holder {
        static final PalaceBlueprint INSTANCE = new PalaceBlueprint(
                ChunkColumnBlueprint.loadResource(RESOURCE, SOURCE_SHA_PREFIX));
    }

    public static PalaceBlueprint get() {
        return Holder.INSTANCE;
    }

    public ChunkColumnBlueprint blueprint() {
        return delegate;
    }

    public BlueprintMetadata metadata() {
        return delegate.metadata();
    }

    public int paletteSize() {
        return delegate.paletteSize();
    }

    /** 源坐标处的方块（未旋转），供测试与诊断；逐次解压，不适合批量调用。 */
    public BlockState sourceState(int u, int localY, int v) {
        return delegate.sourceState(u, localY, v);
    }

    /** 批量读取器：缓存已解压的区块柱，供封门/还原逐格查原状。非线程安全，在主线程用完即弃。 */
    public final class Reader {
        private final ChunkColumnBlueprint.Reader inner;

        private Reader(int quarterTurns) {
            this.inner = delegate.reader(quarterTurns);
        }

        /** 源坐标处方块，已按整座宫城的旋转转好朝向（与 {@link #visit} 写入世界的状态一致）。 */
        public BlockState state(int u, int localY, int v) {
            return inner.state(u, localY, v);
        }
    }

    public Reader reader(int quarterTurns) {
        return new Reader(quarterTurns);
    }

    public static Rotation rotation(int quarterTurns) {
        return ChunkColumnBlueprint.rotation(quarterTurns);
    }

    /** 把蓝图写入 {@code clip} 与分块所有范围的交集。 */
    public void visit(PalacePrototypeLayout.Plan plan, BoundingBox clip, BiConsumer<BlockPos, BlockState> write) {
        visit(plan, clip, (pos, state, u, localY, v) -> write.accept(pos, state));
    }

    public void visit(PalacePrototypeLayout.Plan plan, BoundingBox clip, BlockVisitor write) {
        delegate.visit(plan.box(), clip, PalacePrototypeLayout.ORIGIN_Y, plan.quarterTurns(),
                plan::source, write::accept);
    }
}
