package com.example.akaishi.forbidden.nether.worldgen;

import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * FHPL v3 通用大型结构分柱压缩蓝图引擎（Common 双端安全）。
 *
 * <p>适用于任意 16 格对齐的大型遗迹、地牢与主城（如 256×104×256 的「烬源王庭」）：
 * <ul>
 *   <li>将体素按 16×16 区块柱切分并独立 zlib 压缩，运行时常驻内存仅保留压缩流、调色板与元数据，
 *       世界生成时按需解压当前区块涉及的 1–4 个源区块柱；</li>
 *   <li>内嵌 {@link BlueprintMetadata}（功能锚点、区域盒、封门盒、分区战利品、台基与自然护坡策略），
 *       消除针对单个地标的 Java 坐标硬编码；</li>
 *   <li>支持任意整数四向旋转（{@code quarterTurns ∈ [0..3]}），方块朝向同步 {@link BlockState#rotate}。</li>
 * </ul>
 */
public final class ChunkColumnBlueprint {
    public static final String MAGIC = "FHPL";
    public static final int FORMAT_VERSION = 3;

    @FunctionalInterface
    public interface BlockVisitor {
        void accept(BlockPos pos, BlockState state, int u, int localY, int v);
    }

    /** 任意尺寸蓝图的世界落点与四向旋转变换器（供通用结构与王庭分块共用）。 */
    @FunctionalInterface
    public interface SourceMapper {
        /** 将世界水平坐标 (x, z) 映射回蓝图局部坐标 {u, v}。 */
        int[] source(int worldX, int worldZ);
    }

    private final String sha256Hex;
    private final int sizeX;
    private final int height;
    private final int sizeZ;
    private final int columnsX;
    private final int columnsZ;
    private final int columnBytes;
    private final BlueprintMetadata metadata;
    private final BlockState[] palette;
    private final byte[] data;
    private final int[] offsets;
    private final int[] lengths;

    private ChunkColumnBlueprint(
            String sha256Hex, int sizeX, int height, int sizeZ,
            BlueprintMetadata metadata, BlockState[] palette,
            byte[] data, int[] offsets, int[] lengths
    ) {
        this.sha256Hex = sha256Hex;
        this.sizeX = sizeX;
        this.height = height;
        this.sizeZ = sizeZ;
        this.columnsX = sizeX >> 4;
        this.columnsZ = sizeZ >> 4;
        this.columnBytes = 16 * 16 * height;
        this.metadata = metadata;
        this.palette = palette;
        this.data = data;
        this.offsets = offsets;
        this.lengths = lengths;
    }

    public static ChunkColumnBlueprint loadResource(String resourcePath, @Nullable String expectedShaPrefix) {
        try (InputStream raw = ChunkColumnBlueprint.class.getResourceAsStream(resourcePath)) {
            if (raw == null) {
                throw new IllegalStateException("Missing FHPL v3 blueprint resource: " + resourcePath);
            }
            return loadBytes(raw.readAllBytes(), expectedShaPrefix);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read FHPL v3 blueprint " + resourcePath, e);
        }
    }

    public static ChunkColumnBlueprint loadBytes(byte[] all, @Nullable String expectedShaPrefix) {
        Objects.requireNonNull(all, "all");
        try {
            var in = new DataInputStream(new ByteArrayInputStream(all));
            byte[] magic = new byte[4];
            in.readFully(magic);
            if (!MAGIC.equals(new String(magic, StandardCharsets.US_ASCII))) {
                throw new IllegalStateException("Invalid blueprint magic");
            }
            int version = in.readInt();
            if (version != FORMAT_VERSION) {
                throw new IllegalStateException("Unsupported FHPL version " + version + " (expected " + FORMAT_VERSION + ")");
            }
            byte[] sha = new byte[32];
            in.readFully(sha);
            String shaHex = HexFormat.of().formatHex(sha);
            if (expectedShaPrefix != null && !expectedShaPrefix.isEmpty() && !shaHex.startsWith(expectedShaPrefix)) {
                throw new IllegalStateException("Blueprint SHA mismatch: " + shaHex.substring(0, 16)
                        + " (expected prefix " + expectedShaPrefix + ")");
            }
            int sizeX = in.readInt();
            int height = in.readInt();
            int sizeZ = in.readInt();
            if (sizeX <= 0 || sizeZ <= 0 || height <= 0
                    || (sizeX & 15) != 0 || (sizeZ & 15) != 0
                    || sizeX > 1024 || sizeZ > 1024 || height > 512) {
                throw new IllegalStateException("Invalid blueprint dimensions: " + sizeX + "x" + height + "x" + sizeZ);
            }

            int metaLen = in.readInt();
            if (metaLen <= 0 || metaLen > BlueprintMetadata.MAX_METADATA_BYTES) {
                throw new IllegalStateException("Invalid FHPL v3 metadata length: " + metaLen);
            }
            byte[] metaBytes = new byte[metaLen];
            in.readFully(metaBytes);
            BlueprintMetadata metadata = BlueprintMetadata.fromUtf8Bytes(metaBytes, sizeX, height, sizeZ);

            int paletteSize = in.readInt();
            if (paletteSize <= 0 || paletteSize > 256) {
                throw new IllegalStateException("Invalid palette size: " + paletteSize);
            }
            BlockState[] palette = new BlockState[paletteSize];
            var blocks = BuiltInRegistries.BLOCK.asLookup();
            for (int i = 0; i < paletteSize; i++) {
                String name = in.readUTF();
                try {
                    palette[i] = BlockStateParser.parseForBlock(blocks, name, false).blockState();
                } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                    throw new IllegalStateException("Bad blueprint palette entry: " + name, e);
                }
            }

            int columns = in.readInt();
            int expectedColumns = (sizeX >> 4) * (sizeZ >> 4);
            if (columns != expectedColumns) {
                throw new IllegalStateException("Bad column count " + columns + " (expected " + expectedColumns + ")");
            }
            int[] offsets = new int[columns];
            int[] lengths = new int[columns];
            for (int i = 0; i < columns; i++) {
                offsets[i] = in.readInt();
                lengths[i] = in.readInt();
                if (offsets[i] < 0 || lengths[i] <= 0 || (long) offsets[i] + lengths[i] > all.length) {
                    throw new IllegalStateException("Bad column directory entry " + i);
                }
            }
            return new ChunkColumnBlueprint(shaHex, sizeX, height, sizeZ, metadata, palette, all, offsets, lengths);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot parse FHPL v3 blueprint", e);
        }
    }

    /** 将调色板、元数据与未压缩区块柱编码为合法 FHPL v3 二进制流（供离线工具与往返测试使用）。 */
    public static byte[] encodeV3(byte[] sha32, int sizeX, int height, int sizeZ,
                                  BlueprintMetadata metadata, List<String> paletteNames,
                                  List<byte[]> rawColumns) {
        if (sha32 == null || sha32.length != 32) {
            throw new IllegalArgumentException("sha32 must be 32 bytes");
        }
        if (sizeX <= 0 || sizeZ <= 0 || height <= 0 || (sizeX & 15) != 0 || (sizeZ & 15) != 0) {
            throw new IllegalArgumentException("Dimensions must be positive multiples of 16 in X/Z");
        }
        int expectedCols = (sizeX >> 4) * (sizeZ >> 4);
        int expectedColBytes = 16 * 16 * height;
        if (rawColumns.size() != expectedCols) {
            throw new IllegalArgumentException("Expected " + expectedCols + " columns, got " + rawColumns.size());
        }
        metadata.validateWithin(sizeX, height, sizeZ);
        byte[] metaBytes = metadata.toUtf8Bytes();

        byte[][] compressed = new byte[expectedCols][];
        for (int i = 0; i < expectedCols; i++) {
            byte[] col = rawColumns.get(i);
            if (col.length != expectedColBytes) {
                throw new IllegalArgumentException("Column " + i + " length mismatch");
            }
            compressed[i] = deflate(col);
        }

        try {
            var headerStream = new ByteArrayOutputStream();
            var out = new DataOutputStream(headerStream);
            out.writeBytes(MAGIC);
            out.writeInt(FORMAT_VERSION);
            out.write(sha32);
            out.writeInt(sizeX);
            out.writeInt(height);
            out.writeInt(sizeZ);
            out.writeInt(metaBytes.length);
            out.write(metaBytes);
            out.writeInt(paletteNames.size());
            for (String name : paletteNames) {
                out.writeUTF(name);
            }
            out.writeInt(expectedCols);
            out.flush();

            int dataStart = headerStream.size() + expectedCols * 8;
            var full = new ByteArrayOutputStream(dataStart + 4096);
            var fullOut = new DataOutputStream(full);
            fullOut.write(headerStream.toByteArray());
            int cursor = dataStart;
            for (byte[] blob : compressed) {
                fullOut.writeInt(cursor);
                fullOut.writeInt(blob.length);
                cursor += blob.length;
            }
            for (byte[] blob : compressed) {
                fullOut.write(blob);
            }
            fullOut.flush();
            return full.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to encode FHPL v3", e);
        }
    }

    private static byte[] deflate(byte[] input) {
        Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION);
        try {
            deflater.setInput(input);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, input.length / 4));
            byte[] buf = new byte[4096];
            while (!deflater.finished()) {
                int n = deflater.deflate(buf);
                if (n > 0) out.write(buf, 0, n);
            }
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    public String sha256Hex() {
        return sha256Hex;
    }

    public int sizeX() {
        return sizeX;
    }

    public int height() {
        return height;
    }

    public int sizeZ() {
        return sizeZ;
    }

    public int paletteSize() {
        return palette.length;
    }

    public BlueprintMetadata metadata() {
        return metadata;
    }

    public static Rotation rotation(int quarterTurns) {
        return Rotation.values()[Math.floorMod(quarterTurns, 4)];
    }

    byte[] column(int cx, int cz) {
        int i = cz * columnsX + cx;
        var inflater = new Inflater();
        try {
            inflater.setInput(data, offsets[i], lengths[i]);
            byte[] out = new byte[columnBytes];
            int n = 0;
            while (n < out.length && !inflater.finished()) {
                n += inflater.inflate(out, n, out.length - n);
            }
            if (n != out.length) {
                throw new IllegalStateException("Short FHPL column " + i);
            }
            return out;
        } catch (DataFormatException e) {
            throw new IllegalStateException("Corrupt FHPL column " + i, e);
        } finally {
            inflater.end();
        }
    }

    /** 未旋转源坐标方块（诊断/测试用，逐次解压）。 */
    @Nullable
    public BlockState sourceState(int u, int localY, int v) {
        if (u < 0 || u >= sizeX || v < 0 || v >= sizeZ || localY < 0 || localY >= height) {
            return null;
        }
        byte[] col = column(u >> 4, v >> 4);
        return palette[col[localY * 256 + (v & 15) * 16 + (u & 15)] & 0xFF];
    }

    /** 批量读取器：缓存已解压区块柱并自动旋转方块朝向。 */
    public final class Reader {
        private final Map<Integer, byte[]> cache = new HashMap<>();
        private final Rotation rotation;

        private Reader(int quarterTurns) {
            this.rotation = rotation(quarterTurns);
        }

        public BlockState state(int u, int localY, int v) {
            if (u < 0 || u >= sizeX || v < 0 || v >= sizeZ || localY < 0 || localY >= height) {
                throw new IllegalArgumentException("Outside FHPL blueprint: " + u + "," + localY + "," + v);
            }
            byte[] col = cache.computeIfAbsent((v >> 4) * columnsX + (u >> 4),
                    k -> column(k % columnsX, k / columnsX));
            return palette[col[localY * 256 + (v & 15) * 16 + (u & 15)] & 0xFF].rotate(rotation);
        }
    }

    public Reader reader(int quarterTurns) {
        return new Reader(quarterTurns);
    }

    /** 按区块流式遍历裁剪框内的所有方块并输出旋转后的状态与蓝图局部坐标。 */
    public void visit(BoundingBox ownerBox, BoundingBox clip, int originY, int quarterTurns,
                      SourceMapper mapper, BlockVisitor write) {
        int minX = Math.max(ownerBox.minX(), clip.minX());
        int maxX = Math.min(ownerBox.maxX(), clip.maxX());
        int minZ = Math.max(ownerBox.minZ(), clip.minZ());
        int maxZ = Math.min(ownerBox.maxZ(), clip.maxZ());
        int minY = Math.max(originY, clip.minY());
        int maxY = Math.min(originY + height - 1, clip.maxY());
        if (minX > maxX || minZ > maxZ || minY > maxY) {
            return;
        }
        Rotation rotation = rotation(quarterTurns);
        BlockState[] rotated = new BlockState[palette.length];
        for (int i = 0; i < palette.length; i++) {
            rotated[i] = palette[i].rotate(rotation);
        }
        for (int chunkZ = minZ >> 4; chunkZ <= maxZ >> 4; chunkZ++) {
            for (int chunkX = minX >> 4; chunkX <= maxX >> 4; chunkX++) {
                int x0 = Math.max(minX, chunkX << 4);
                int x1 = Math.min(maxX, (chunkX << 4) + 15);
                int z0 = Math.max(minZ, chunkZ << 4);
                int z1 = Math.min(maxZ, (chunkZ << 4) + 15);
                var columns = new HashMap<Integer, byte[]>(4);
                var cursor = new BlockPos.MutableBlockPos();
                for (int z = z0; z <= z1; z++) {
                    for (int x = x0; x <= x1; x++) {
                        int[] uv = mapper.source(x, z);
                        int u = uv[0], v = uv[1];
                        if (u < 0 || u >= sizeX || v < 0 || v >= sizeZ) continue;
                        int columnIndex = (v >> 4) * columnsX + (u >> 4);
                        byte[] col = columns.computeIfAbsent(columnIndex,
                                k -> column(k % columnsX, k / columnsX));
                        int du = u & 15, dv = v & 15;
                        for (int y = minY; y <= maxY; y++) {
                            int ly = y - originY;
                            write.accept(cursor.set(x, y, z).immutable(),
                                    rotated[col[ly * 256 + dv * 16 + du] & 0xFF], u, ly, v);
                        }
                    }
                }
            }
        }
    }
}
