package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.ember.EmberMasonry;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/** Independent 192-block cells, with a full chunk of margin around each footprint. */
final class EmberLandmarks {
    private enum Kind { ARCH, ROOT, SKELETON, ISLAND, FALLS, CLIFF }
    private record Site(int x, int z, Kind kind, boolean rotate, int span) {}
    private static final EmberSiteCache<Site> SITES = new EmberSiteCache<>();

    public static void clearSiteCache() { SITES.clearAll(); }

    static boolean reserved(WorldGenLevel world, ChunkPos chunk) {
        return site(world, chunk) != null;
    }

    private static String biome(WorldGenLevel world, int x, int y, int z) {
        var source = world.getLevel().getChunkSource();
        return source.getGenerator().getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x),
                QuartPos.fromBlock(y), QuartPos.fromBlock(z), source.randomState().sampler())
                .unwrapKey().map(k -> k.location().getPath()).orElse("");
    }

    private static Site site(WorldGenLevel world, ChunkPos chunk) {
        int rx = Math.floorDiv(chunk.x, 12), rz = Math.floorDiv(chunk.z, 12);
        var source = world.getLevel().getChunkSource();
        Site site = SITES.get(world.getSeed(), source.randomState().sampler(), source.getGenerator(),
                rx, rz, () -> selectSite(world, rx, rz));
        if (site == null || Math.abs(chunk.getMiddleBlockX()-site.x) > site.span+8
                || Math.abs(chunk.getMiddleBlockZ()-site.z) > site.span+8) return null;
        return site;
    }

    private static Site selectSite(WorldGenLevel world, int rx, int rz) {
        RandomSource r = RandomSource.create(world.getSeed() ^ Mth.getSeed(rx, 6971, rz));
        if (r.nextInt(5) >= 3) return null;
        int x = rx * 192 + 88 + r.nextInt(17), z = rz * 192 + 88 + r.nextInt(17);
        String surface = biome(world, x, 70, z);
        boolean ossuary = surface.equals("ember/ossuary");
        Kind kind = switch (surface) {
            case "ember/bones", "ember/ossuary" -> Kind.SKELETON;
            case "ember/rift" -> Kind.ARCH;
            case "ember/grove" -> Kind.ROOT;
            default -> null;
        };
        if (kind == null || !ossuary && r.nextInt(3) == 0) {
            if (biome(world, x, -152, z).equals("ember/lava")) kind = Kind.FALLS;
            else kind = switch (biome(world, x, -92, z)) {
                case "ember/ravine" -> Kind.CLIFF;
                case "ember/dark", "ember/pillars", "ember/crystals", "ember/fungi" -> Kind.ISLAND;
                default -> null;
            };
        }
        if (kind == null) return null;
        int span = switch (kind) {
            case SKELETON -> ossuary ? 50 + r.nextInt(22) : 45 + r.nextInt(21);
            case ARCH, ROOT -> 45 + r.nextInt(21);
            case FALLS -> 20;
            case ISLAND -> 24;
            case CLIFF -> 48;
        };
        if (PalaceProtection.inReservedXZ(x, z, span + 16)) return null;
        // All fragments must make the same decision, including fragments outside a town's own chunk.
        for (int cx=(x-span)>>4; cx<=(x+span)>>4; cx++)
            for (int cz=(z-span)>>4; cz<=(z+span)>>4; cz++)
                if (EmberSettlement.reserved(world, new ChunkPos(cx,cz))) return null;
        return new Site(x,z,kind,r.nextBoolean(),span);
    }

    enum Footprint { NONE, SURFACE, UNDERGROUND }

    static Footprint place(WorldGenLevel world, ChunkPos chunk) {
        Site site = site(world, chunk);
        if (site == null) return Footprint.NONE;
        BlockPos lodge = null;
        BlockPos nest = null;
        if (site.kind == Kind.SKELETON && chunk.equals(new ChunkPos(new BlockPos(site.x, 0, site.z)))) {
            int x = Mth.clamp(site.x, chunk.getMinBlockX()+6, chunk.getMaxBlockX()-6);
            int z = Mth.clamp(site.z, chunk.getMinBlockZ()+6, chunk.getMaxBlockZ()-6);
            lodge = EmberBoneLodge.anchor(world, x, z, site.rotate);
        }
        var p = new BlockPos.MutableBlockPos();
        for (int x=chunk.getMinBlockX(); x<=chunk.getMaxBlockX(); x++) {
            for (int z=chunk.getMinBlockZ(); z<=chunk.getMaxBlockZ(); z++) {
                int u = site.rotate ? z-site.z : x-site.x;
                int v = site.rotate ? x-site.x : z-site.z;
                int length = site.span;
                if (Math.abs(u)>length || Math.abs(v)>length) continue;
                p.set(x,0,z);
                double t = (double)u / length;
                int curve = Mth.floor(4 * Math.sin(t*4));
                int side = Math.abs(v-curve);
                switch (site.kind) {
                    case SKELETON -> {
                        if (side > 12) continue;
                        int y = world.getHeight(Heightmap.Types.OCEAN_FLOOR_WG,x,z);
                        if (y<15 || y>217 || !world.getFluidState(p.setY(y)).isEmpty()) continue;
                        int radius = 3 + (int)(8*(1-t*t));
                        EmberBoneLodge.fossils(world, new BlockPos(x,y,z), u, side);
                        if (side<=1) fill(world,p,y-1,y+2,Blocks.BONE_BLOCK);
                        if (u < -length+10 && side<=6 && side+Math.abs(u+length-5)<10) {
                            if (side<5 || Math.abs(u+length-4)>1) fill(world,p,y-1,y+6-side/3,Blocks.BONE_BLOCK);
                        } else if (Math.floorMod(u,7)<2 && side<=radius) {
                            int rise = Mth.floor(radius-Math.sqrt(radius*radius-side*side));
                            fill(world,p,y+rise-1,y+rise+1,Blocks.BONE_BLOCK);
                            if (side==radius) fill(world,p,y+rise-5,y+rise+4,Blocks.BONE_BLOCK);
                            if (side == radius && Math.floorMod(u, 28) == 0 && Math.abs(u) > 10
                                    && (v > curve) == (u > 0) && (x&15) >= 2 && (x&15) <= 13
                                    && (z&15) >= 2 && (z&15) <= 13)
                                nest = new BlockPos(x,y+rise+5,z);
                        }
                    }
                    case ARCH -> {
                        if (side>4+Mth.floor(t*t*5)) continue;
                        int high = 106-Mth.floor(66*t*t);
                        int low = Math.abs(t)>.90 ? -14 : high-6-Mth.floor(17*t*t*t*t);
                        fill(world,p,low,high,Blocks.BASALT);
                        fill(world,p,high,high+1,Blocks.BLACKSTONE);
                    }
                    case ROOT -> {
                        int y = -63+Mth.floor(91*t*t);
                        int r = 3 + Mth.floor(3*Math.abs(t));
                        if (side>r) continue;
                        int h = Mth.floor(Math.sqrt(r*r-side*side));
                        fill(world,p,y-h,Math.abs(t)>.92 ? 52 : y+h,NetherVegetation.DUSKROOT_LOG.get());
                    }
                    case ISLAND -> {
                        double d = Math.hypot(u,v*1.3);
                        if (d>23) continue;
                        int rim = Mth.floor(Math.sqrt(23*23-d*d));
                        fill(world,p,-88-rim,-88+rim,Blocks.AIR);
                        if (d<15) {
                            fill(world,p,-107+Mth.floor(d*1.25),-86,Blocks.BASALT);
                            fill(world,p,-86,-84-Mth.floor(d/5),Blocks.BLACKSTONE);
                        }
                    }
                    case FALLS -> {
                        double d = Math.hypot(u,v);
                        if (d>19) continue;
                        int floor = -164+Mth.floor(d*d/42);
                        fill(world,p,floor-2,floor,Blocks.BLACKSTONE);
                        fill(world,p,floor+1,-158,Blocks.LAVA);
                        int roof = -40-Mth.floor(d*d/5);
                        boolean stream = d < 2.5 || Math.hypot(u+8,v-3) < 1.6
                                || Math.hypot(u-6,v+7) < 1.3 || Math.hypot(u-4,v-10) < 1.1;
                        fill(world,p,Math.max(-157,floor+1),roof,stream ? Blocks.LAVA : Blocks.AIR);
                        fill(world,p,roof+1,roof+3,Blocks.BASALT);
                    }
                    case CLIFF -> {
                        double d = Math.hypot(u,(v-curve)*1.8);
                        if (d<=47) {
                            int bottom = -191+Mth.floor(d*.35);
                            int ceiling = -8-Mth.floor(d*.24);
                            fill(world,p,bottom,ceiling,Blocks.AIR);
                            fill(world,p,bottom-3,bottom-1,Blocks.BLACKSTONE);
                            if (d>44) fill(world,p,bottom,ceiling,Blocks.BASALT);
                        }
                        // The crown and approaches use the same local coordinates across chunk edges.
                        int offset = Math.abs(u - Mth.floor(3*Math.sin(v*.13)));
                        int bank = Math.abs(v);
                        if (offset > 2 + Math.min(3, bank / 8) || bank > 39) continue;
                        int deck = -91 - Math.min(7, v*v / 84);
                        if (d <= 44) {
                            int thickness = 3 + bank*bank/36 - offset/2;
                            fill(world,p,deck-thickness,deck-1,Blocks.BASALT);
                            fill(world,p,deck,deck,EmberMasonry.BRECCIA.get());
                        } else {
                            fill(world,p,deck-2,deck,Blocks.BLACKSTONE);
                            fill(world,p,deck+1,deck+6-offset/2,Blocks.AIR);
                        }
                    }
                }
            }
        }
        if (lodge != null) EmberBoneLodge.build(world, lodge, site.rotate);
        if (nest != null) EmberBoneLodge.nest(world, nest);
        return switch (site.kind) {
            case ARCH, SKELETON, ROOT -> Footprint.SURFACE;
            default -> Footprint.UNDERGROUND;
        };
    }

    private static void fill(WorldGenLevel world, BlockPos.MutableBlockPos p, int low, int high, Block block) {
        var state = block.defaultBlockState();
        for (int y=low; y<=high; y++) {
            p.setY(y);
            if (world.getBlockState(p) != state) world.setBlock(p,state,2);
        }
    }
}
