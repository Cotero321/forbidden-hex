package com.example.akaishi.forbidden.nether.worldgen;

import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HexFormat;
import java.util.function.BiConsumer;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * 精修版烬源王庭蓝图（分段精修_10 {@code 01_烬源王庭_完整512.schem}）的运行时读取。
 * <p>
 * 资源由 {@code tools/pack_palace_schem.py} 离线生成：512×128×512 切成 32×32 个区块柱，各自 zlib 压缩，
 * 世界生成时只解压正在生成的那一个区块柱（32 KB），常驻内存只有约 316 KB 的压缩数据和调色板。
 * <p>
 * 坐标：蓝图局部 (u, localY, v) 与 {@link PalacePrototypeLayout.Plan#world} 同一约定，世界 y = localY + 128。
 * 整座宫城共用一个 {@code quarterTurns}；一次旋转把源 +u（东）映射到世界 +z（南），即 {@link Rotation#CLOCKWISE_90}，
 * 方块朝向随之 {@link BlockState#rotate} 旋转。由于宫城核心按 128 对齐、旋转以 511 为轴，每个世界区块正好对应一个源区块柱。
 * <p>
 * 写入包含空气：宫城 512×512 范围内 y128–255 的原有地形被蓝图整体替换（与原型在道路列写空气到 y255 的做法一致）。
 * 只调用 {@code write}，不读取世界，保证与 {@code g10PostProcessRefusesEmptyClips} 的只写桩兼容。
 */
public final class PalaceBlueprint {

    public static final String RESOURCE = "/data/forbidden_hex/palace/ember_court_v10.fhpl";
    /** 源蓝图 SHA256 前 16 位；资源与登记的精修版本不一致时拒绝加载。 */
    public static final String SOURCE_SHA_PREFIX = "c1d0de5b1b797f1a";
    public static final int SIZE = 512, HEIGHT = 128, COLUMNS_PER_SIDE = 32, COLUMN_BYTES = 16 * 16 * HEIGHT;

    private final BlockState[] palette;
    private final byte[] data;
    private final int[] offsets, lengths;

    private PalaceBlueprint(BlockState[] palette, byte[] data, int[] offsets, int[] lengths) {
        this.palette = palette; this.data = data; this.offsets = offsets; this.lengths = lengths;
    }

    private static final class Holder {
        static final PalaceBlueprint INSTANCE = load();
    }

    public static PalaceBlueprint get() {
        return Holder.INSTANCE;
    }

    private static PalaceBlueprint load() {
        try (InputStream raw = PalaceBlueprint.class.getResourceAsStream(RESOURCE)) {
            if (raw == null) throw new IllegalStateException("Missing palace blueprint " + RESOURCE);
            byte[] all = raw.readAllBytes();
            var in = new DataInputStream(new java.io.ByteArrayInputStream(all));
            byte[] magic = new byte[4]; in.readFully(magic);
            if (!"FHPL".equals(new String(magic, java.nio.charset.StandardCharsets.US_ASCII)) || in.readInt() != 1)
                throw new IllegalStateException("Unknown palace blueprint format");
            byte[] sha = new byte[32]; in.readFully(sha);
            String hex = HexFormat.of().formatHex(sha);
            if (!hex.startsWith(SOURCE_SHA_PREFIX))
                throw new IllegalStateException("Palace blueprint source mismatch: " + hex.substring(0, 16));
            if (in.readInt() != SIZE || in.readInt() != HEIGHT || in.readInt() != SIZE)
                throw new IllegalStateException("Palace blueprint size mismatch");
            int paletteSize = in.readInt();
            if (paletteSize <= 0 || paletteSize > 256) throw new IllegalStateException("Bad palette size " + paletteSize);
            BlockState[] palette = new BlockState[paletteSize];
            var blocks = BuiltInRegistries.BLOCK.asLookup();
            for (int i = 0; i < paletteSize; i++) {
                String name = in.readUTF();
                try {
                    palette[i] = BlockStateParser.parseForBlock(blocks, name, false).blockState();
                } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                    throw new IllegalStateException("Bad palace palette entry " + name, e);
                }
            }
            int columns = in.readInt();
            if (columns != COLUMNS_PER_SIDE * COLUMNS_PER_SIDE) throw new IllegalStateException("Bad column count " + columns);
            int[] offsets = new int[columns], lengths = new int[columns];
            for (int i = 0; i < columns; i++) {
                offsets[i] = in.readInt(); lengths[i] = in.readInt();
                if (offsets[i] < 0 || lengths[i] <= 0 || (long) offsets[i] + lengths[i] > all.length)
                    throw new IllegalStateException("Bad column entry " + i);
            }
            return new PalaceBlueprint(palette, all, offsets, lengths);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read palace blueprint", e);
        }
    }

    public int paletteSize() {
        return palette.length;
    }

    /** 解压一个源区块柱，顺序 [localY][z&15][x&15]。 */
    byte[] column(int cx, int cz) {
        int i = cz * COLUMNS_PER_SIDE + cx;
        var inflater = new Inflater();
        try {
            inflater.setInput(data, offsets[i], lengths[i]);
            byte[] out = new byte[COLUMN_BYTES];
            int n = 0;
            while (n < out.length && !inflater.finished()) n += inflater.inflate(out, n, out.length - n);
            if (n != out.length) throw new IllegalStateException("Short palace column " + i);
            return out;
        } catch (DataFormatException e) {
            throw new IllegalStateException("Corrupt palace column " + i, e);
        } finally {
            inflater.end();
        }
    }

    /** 源坐标处的方块（未旋转），供测试与诊断；逐次解压，不适合批量调用。 */
    public BlockState sourceState(int u, int localY, int v) {
        if (u < 0 || u >= SIZE || v < 0 || v >= SIZE || localY < 0 || localY >= HEIGHT) return null;
        byte[] col = column(u >> 4, v >> 4);
        return palette[col[localY * 256 + (v & 15) * 16 + (u & 15)] & 0xFF];
    }

    /** 批量读取器：缓存已解压的区块柱，供封门/还原逐格查原状。非线程安全，在主线程用完即弃。 */
    public final class Reader {
        private final java.util.Map<Integer, byte[]> cache = new java.util.HashMap<>();
        private final Rotation rotation;

        private Reader(int quarterTurns) {
            rotation = rotation(quarterTurns);
        }

        /** 源坐标处方块，已按整座宫城的旋转转好朝向（与 {@link #visit} 写入世界的状态一致）。 */
        public BlockState state(int u, int localY, int v) {
            if (u < 0 || u >= SIZE || v < 0 || v >= SIZE || localY < 0 || localY >= HEIGHT)
                throw new IllegalArgumentException("Outside palace blueprint: " + u + "," + localY + "," + v);
            byte[] col = cache.computeIfAbsent((v >> 4) * COLUMNS_PER_SIDE + (u >> 4),
                    k -> column(k % COLUMNS_PER_SIDE, k / COLUMNS_PER_SIDE));
            return palette[col[localY * 256 + (v & 15) * 16 + (u & 15)] & 0xFF].rotate(rotation);
        }
    }

    public Reader reader(int quarterTurns) {
        return new Reader(quarterTurns);
    }

    public static Rotation rotation(int quarterTurns) {
        return Rotation.values()[Math.floorMod(quarterTurns, 4)];
    }

    /**
     * 把蓝图写入 {@code clip} 与分块所有范围的交集。要求交集落在单个世界区块内（区块生成的正常调用方式）；
     * 跨区块的裁剪框按区块逐个处理。
     */
    public void visit(PalacePrototypeLayout.Plan plan, BoundingBox clip, BiConsumer<BlockPos, BlockState> write) {
        var box = plan.box();
        int minX = Math.max(box.minX(), clip.minX()), maxX = Math.min(box.maxX(), clip.maxX());
        int minZ = Math.max(box.minZ(), clip.minZ()), maxZ = Math.min(box.maxZ(), clip.maxZ());
        int minY = Math.max(PalacePrototypeLayout.ORIGIN_Y, clip.minY());
        int maxY = Math.min(PalacePrototypeLayout.ORIGIN_Y + HEIGHT - 1, clip.maxY());
        if (minX > maxX || minZ > maxZ || minY > maxY) return;
        Rotation rotation = rotation(plan.quarterTurns());
        BlockState[] rotated = new BlockState[palette.length];
        for (int i = 0; i < palette.length; i++) rotated[i] = palette[i].rotate(rotation);
        for (int chunkZ = minZ >> 4; chunkZ <= maxZ >> 4; chunkZ++) {
            for (int chunkX = minX >> 4; chunkX <= maxX >> 4; chunkX++) {
                int x0 = Math.max(minX, chunkX << 4), x1 = Math.min(maxX, (chunkX << 4) + 15);
                int z0 = Math.max(minZ, chunkZ << 4), z1 = Math.min(maxZ, (chunkZ << 4) + 15);
                int[] corner = plan.source(x0, z0);
                byte[] col = column(corner[0] >> 4, corner[1] >> 4);
                int cu = corner[0] & ~15, cv = corner[1] & ~15;
                var cursor = new BlockPos.MutableBlockPos();
                for (int z = z0; z <= z1; z++) {
                    for (int x = x0; x <= x1; x++) {
                        int[] uv = plan.source(x, z);
                        int du = uv[0] - cu, dv = uv[1] - cv;
                        if (du < 0 || du > 15 || dv < 0 || dv > 15)
                            throw new IllegalStateException("Palace chunk not aligned to one source column");
                        for (int y = minY; y <= maxY; y++) {
                            int ly = y - PalacePrototypeLayout.ORIGIN_Y;
                            write.accept(cursor.set(x, y, z).immutable(), rotated[col[ly * 256 + dv * 16 + du] & 0xFF]);
                        }
                    }
                }
            }
        }
    }
}
