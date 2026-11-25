package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.groundcover.GroundcoverBlock;
import com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;

/** F-only spatial habitats. This is bounded deposition styling, not a wind or erosion simulation. */
public final class NetherHabitatTransitions {
    public static final String PREFIX = "nether/g11f_v1/";
    public static final int MAX_READS_PER_SAMPLE = 12;
    public static final int GROUNDCOVER_NEIGHBOR_READS = 48;
    public static final int TREE_NEIGHBOR_READS = 24;

    public record Site(boolean sediment, boolean relief, int woodlandNeighbors, int meadowNeighbors,
                       double field) { }

    private NetherHabitatTransitions() { }

    public static boolean isF(WorldGenLevel world, BlockPos pos) {
        return world.getBiome(pos).unwrapKey().map(k -> k.location().getNamespace().equals("forbidden_hex")
                && k.location().getPath().startsWith(PREFIX)).orElse(false);
    }

    public static String habitat(WorldGenLevel world, BlockPos pos) {
        return world.getBiome(pos).unwrapKey().map(k -> {
            var id = k.location();
            return id.getNamespace().equals("forbidden_hex") && id.getPath().startsWith(PREFIX)
                    ? id.getPath().substring(PREFIX.length()) : "";
        }).orElse("");
    }

    /** At most twelve additional reads, charged before access; never samples across an owner boundary. */
    public static Site sample(WorldGenLevel world, ChunkPos owner, BlockPos pos, BlockState existing,
                              BlockState host, int[] remaining) {
        if ((pos.getX() >> 4) != owner.x || (pos.getZ() >> 4) != owner.z || pos.getY() < 8
                || pos.getY() > 254 || pos.getY() >= 123 && pos.getY() <= 127)
            return new Site(false, false, 0, 0, 0);
        boolean sediment = soil(host) || existing.is(NetherGroundcover.THIN_ASH_LAYER.get());
        boolean relief = false;
        int woodland = 0, meadow = 0;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            var other = pos.relative(direction, 2);
            if ((other.getX() >> 4) != owner.x || (other.getZ() >> 4) != owner.z || remaining[0] < 3) continue;
            remaining[0] -= 3;
            var cover = world.getBlockState(other);
            var ground = world.getBlockState(other.below());
            sediment |= soil(ground) || cover.is(NetherGroundcover.THIN_ASH_LAYER.get());
            relief |= GroundcoverBlock.rockHost(cover) || ground.isAir();
            String neighbor = habitat(world, other);
            if (neighbor.equals("duskroot_woodland")) woodland++;
            if (neighbor.equals("ashen_meadow")) meadow++;
        }
        return new Site(sediment, relief, woodland, meadow, field(world.getSeed(), pos.getX(), pos.getZ()));
    }

    /** Smooth 32-block lattice, shared by nearby tree attempts, sediment and scrub without a world cache. */
    public static double field(long seed, int x, int z) {
        int cx = Math.floorDiv(x, 32), cz = Math.floorDiv(z, 32);
        double tx = Math.floorMod(x, 32) / 32.0, tz = Math.floorMod(z, 32) / 32.0;
        tx = tx * tx * (3.0 - 2.0 * tx);
        tz = tz * tz * (3.0 - 2.0 * tz);
        double a = lattice(seed, cx, cz), b = lattice(seed, cx + 1, cz);
        double c = lattice(seed, cx, cz + 1), d = lattice(seed, cx + 1, cz + 1);
        return (a + (b - a) * tx) * (1.0 - tz) + (c + (d - c) * tx) * tz;
    }

    private static double lattice(long seed, int x, int z) {
        long n = seed ^ x * 341873128712L ^ z * 132897987541L ^ 0x47f02d8473L;
        n = (n ^ (n >>> 30)) * 0xbf58476d1ce4e5b9L;
        n = (n ^ (n >>> 27)) * 0x94d049bb133111ebL;
        n ^= n >>> 31;
        return (n >>> 11) * 0x1.0p-53;
    }

    public static boolean scrubAllowed(String habitat, Site site) {
        if (!site.sediment() && !site.relief()) return false;
        double threshold = switch (habitat) {
            case "obsidian_tables" -> site.sediment() ? .24 : .62;
            case "cinder_hills", "sulfur_rifts" -> site.sediment() ? .18 : .36;
            default -> .12;
        };
        return site.field() >= threshold;
    }

    public static boolean soil(BlockState state) {
        return state.is(NetherTerrainBlocks.ASH_SOIL.get()) || state.is(NetherTerrainBlocks.ASHEN_TURF.get())
                || state.is(NetherTerrainBlocks.PACKED_ASH.get()) || state.is(NetherTerrainBlocks.SOUL_SILT.get());
    }
}
