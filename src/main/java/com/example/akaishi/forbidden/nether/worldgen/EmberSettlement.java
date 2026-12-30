package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.ember.EmberMasonry;
import net.minecraft.world.level.block.RotatedPillarBlock;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.ecology.RemnantRoutine;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent;
import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** One seed-derived footprint, independently clipped to each decorating chunk. */
public final class EmberSettlement {
    private static final ResourceLocation EMBER = new ResourceLocation("forbidden_hex", "ember");
    private static final ResourceLocation MINE = new ResourceLocation("forbidden_hex", "chests/ember_excavation");
    private static final ResourceLocation SUPPLIES = new ResourceLocation("forbidden_hex", "chests/ember_waystation");
    private static final ResourceLocation FREIGHT = new ResourceLocation("forbidden_hex", "chests/ember_freight");
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private final BlockState BRICK = EmberMasonry.BRICKS.get().defaultBlockState();
    private final BlockState foundation = EmberMasonry.TUFF.get().defaultBlockState();
    private static final BlockState PAVING = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
    private static final BlockState LIGHT = Blocks.SHROOMLIGHT.defaultBlockState();
    private static final BlockState FENCE = Blocks.NETHER_BRICK_FENCE.defaultBlockState();
    private static final int CELL = 36;
    private static final EmberSiteCache<BlockPos> VILLAGES = new EmberSiteCache<>();

    public static void clearSiteCache() { VILLAGES.clearAll(); }
    private final WorldGenLevel level;
    private final BlockPos origin;
    private final BlockState wood = NetherVegetation.DUSKROOT_PLANKS.get().defaultBlockState();
    private final BlockState beam = EmberMasonry.BEAM.get().defaultBlockState();
    private final BlockState crossbeam = beam.setValue(RotatedPillarBlock.AXIS, net.minecraft.core.Direction.Axis.Z);
    private final int x0, z0, x1, z1;

    private EmberSettlement(WorldGenLevel level, BlockPos origin, ChunkPos chunk) {
        this.level = level;
        this.origin = origin;
        x0 = chunk.getMinBlockX() - origin.getX();
        z0 = chunk.getMinBlockZ() - origin.getZ();
        x1 = x0 + 15;
        z1 = z0 + 15;
    }

    private static BlockPos villageSite(ServerLevel level, int rx, int rz) {
        if (!EMBER.equals(level.dimension().location())) return null;
        return villageSite(level.getSeed(), level.getChunkSource().randomState().sampler(), rx, rz);
    }

    private static BlockPos villageSite(long seed, Climate.Sampler sampler, int rx, int rz) {
        return VILLAGES.get(seed, sampler, null, rx, rz, () -> selectVillage(seed, sampler, rx, rz));
    }

    private static BlockPos selectVillage(long seed, Climate.Sampler sampler, int rx, int rz) {
        var random = RandomSource.create(seed ^ Mth.getSeed(rx, 5843, rz));
        if (random.nextInt(100) >= 65) return null;
        int cx = rx * CELL + 7 + random.nextInt(21);
        int cz = rz * CELL + 7 + random.nextInt(20);
        var site = new ChunkPos(cx, cz).getBlockAt(8, -9 - random.nextInt(12), 8);
        if (PalaceProtection.inReservedXZ(site.getX(), site.getZ(), 160)) return null;
        var at = new DensityFunction.SinglePointContext(site.getX(), 0, site.getZ() - 32);
        // Avoid the wettest marshes and major volcanic ridges at the head frame.
        if (sampler.temperature().compute(at) > .35 || sampler.humidity().compute(at) > .46) return null;
        return site;
    }

    static boolean nearSurfaceWell(long seed, Climate.Sampler sampler, int x, int z) {
        // 56 blocks of village, up to 60 of lava and 48 of clear ground.
        int margin = 164;
        // The second exit at (+64,+96) can lie across the vent's cell boundary.
        int eastMargin = 116;
        for (int rx = Math.floorDiv(x-64-eastMargin, CELL*16); rx <= Math.floorDiv(x+margin, CELL*16); rx++) {
            for (int rz = Math.floorDiv(z-96-eastMargin, CELL*16); rz <= Math.floorDiv(z+32+margin, CELL*16); rz++) {
                BlockPos site = villageSite(seed, sampler, rx, rz);
                if (site == null) continue;
                if (Math.abs(site.getX()-x) <= margin && Math.abs(site.getZ()-32-z) <= margin)
                    return true;
                if (Math.abs(site.getX()+64-x) <= eastMargin && Math.abs(site.getZ()+96-z) <= eastMargin
                        && hasCity(seed, rx, rz))
                    return true;
            }
        }
        return false;
    }

    private static boolean hasCity(long seed, int rx, int rz) {
        // 65% village chance * 15% city chance gives about 0.69 candidates per 96x96 chunks.
        return RandomSource.create(seed ^ Mth.getSeed(rx, 9325, rz)).nextInt(100) < 15;
    }

    public static BlockPos deepSite(ServerLevel level, int regionX, int regionZ) {
        return hasCity(level.getSeed(), regionX, regionZ) ? villageSite(level, regionX, regionZ) : null;
    }

    /** Additional SAN cost above the dimension baseline. DeepLayout measures d north from z+132. */
    public static BlockPos cityAt(ServerLevel level, BlockPos pos) {
        return deepSite(level, Math.floorDiv(pos.getX(), CELL * 16), Math.floorDiv(pos.getZ(), CELL * 16));
    }

    public static int deepExposure(ServerLevel level, BlockPos feet) {
        int y = feet.getY();
        if (y > -172 || y < -244) return 0;
        BlockPos site = cityAt(level, feet);
        if (site == null) return 0;
        int x = feet.getX() - site.getX(), d = site.getZ() + 132 - feet.getZ();
        if (y <= -197 && x >= -96 && x <= 95 && d >= 86 && d <= 245) return 2;
        return y >= -185 && x >= -36 && x <= 35 && d >= 9 && d <= 62 ? 1 : 0;
    }

    public static boolean sheltered(ServerLevel level, BlockPos feet) {
        int rx = Math.floorDiv(feet.getX(), CELL * 16), rz = Math.floorDiv(feet.getZ(), CELL * 16);
        BlockPos site = villageSite(level, rx, rz);
        if (site == null) return false;
        int x = feet.getX() - site.getX(), z = feet.getZ() - site.getZ(), y = feet.getY();
        if (Math.abs(x) <= 8 && Math.abs(z + 32) <= 8 && y >= site.getY()) return true;
        if (x >= 48 && x <= 86 && z >= -39 && z <= -11 && y >= site.getY() && y <= site.getY()+10)
            return true;
        if (Math.abs(x) <= 39 && z >= -39 && z <= 35 && y >= site.getY() && y <= site.getY() + 17)
            return Math.max(0, Math.abs(x) - 30) + Math.max(0, Math.abs(z) - 21) <= 14;
        if (!hasCity(level.getSeed(), rx, rz)) return false;
        if (Math.abs(x - 64) <= 8 && Math.abs(z - 96) <= 8 && y >= -100) return true;
        return Math.abs(x - 57) <= 3 && Math.abs(z + 30) <= 3 && y >= -180 && y <= -143;
    }

    private static BlockPos plan(WorldGenLevel level, ChunkPos chunk) {
        if (!EMBER.equals(level.getLevel().dimension().location())) return null;
        return plan(level.getSeed(), level.getLevel().getChunkSource().randomState().sampler(), chunk);
    }

    static BlockPos plan(long seed, Climate.Sampler sampler, ChunkPos chunk) {
        int rx = Math.floorDiv(chunk.x, CELL), rz = Math.floorDiv(chunk.z, CELL);
        var site = villageSite(seed, sampler, rx, rz);
        if (site == null) return null;
        int dx = chunk.x - (site.getX() >> 4), dz = chunk.z - (site.getZ() >> 4);
        if (Math.abs(dx) <= 3 && dz >= -5 && dz <= 2
                || dx >= 3 && dx <= 5 && dz >= -4 && dz <= 1
                || dx == 0 && dz >= 2 && dz <= 8
                || EmberDeepLayout.campChunk(dx, dz)) return site;
        if (Math.abs(dx) <= 6 && dz >= -7 && dz <= 8 && hasCity(seed, rx, rz)) return site;
        return null;
    }

    public static boolean reserved(WorldGenLevel level, ChunkPos chunk) {
        return plan(level, chunk) != null;
    }

    public static void place(WorldGenLevel level, ChunkPos chunk) {
        BlockPos site = plan(level, chunk);
        if (site == null) return;
        int surface = EmberWellVillage.place(level, site.north(32), chunk);
        var settlement = new EmberSettlement(level, site, chunk);
        settlement.build(surface);
        if (hasCity(level.getSeed(), Math.floorDiv(chunk.x, CELL), Math.floorDiv(chunk.z, CELL))) {
            new EmberDeepLayout(level, site, chunk).build();
            BlockPos east = site.offset(64, 0, 128).atY(-100);
            if (chunk.equals(new ChunkPos(east.north(32)))) {
                new EmberSettlement(level, east, chunk).well(0, true);
            }
            settlement.mineLink();
        } else if (EmberDeepLayout.campChunk(chunk.x - (site.getX() >> 4), chunk.z - (site.getZ() >> 4))) {
            new EmberDeepLayout(level, site, chunk).camp();
        }
    }

    private boolean owns(int x, int z) {
        return x >= x0 && x <= x1 && z >= z0 && z <= z1;
    }

    private void set(int x, int y, int z, BlockState state) {
        if (owns(x, z)) level.setBlock(origin.offset(x, y, z), state, 2);
    }

    private void box(int xa, int ya, int za, int xb, int yb, int zb, BlockState state) {
        for (int x = Math.max(xa, x0); x <= Math.min(xb, x1); x++) {
            for (int z = Math.max(za, z0); z <= Math.min(zb, z1); z++) {
                var pos = new BlockPos.MutableBlockPos();
                for (int y = ya; y <= yb; y++) {
                    pos.setWithOffset(origin, x, y, z);
                    if (state != AIR || !level.isEmptyBlock(pos)) level.setBlock(pos, state, 2);
                }
            }
        }
    }

    private void build(int surface) {
        if (x0 <= 39 && x1 >= -39 && z0 <= 35 && z1 >= -39) village();
        if (owns(0, -32)) well(surface, false);
        if (x1 >= 36 && z0 <= 12 && z1 >= -12) mine();
        if (x1 >= 48 && x0 <= 86 && z0 <= -11 && z1 >= -70) mineQuarter();
        if (x0 <= 3 && x1 >= -3 && z1 >= 27) descent();
    }

    private void village() {
        for (int x = Math.max(x0, -39); x <= Math.min(x1, 39); x++) {
            for (int z = Math.max(z0, -39); z <= Math.min(z1, 35); z++) {
                int edge = Math.max(0, Math.abs(x) - 30) + Math.max(0, Math.abs(z) - 21);
                if (edge > 14) continue;
                int height = Math.max(9, 17 - edge / 2 - Math.abs(x) / 8);
                box(x, -2, z, x, -1, z, foundation);
                boolean street = Math.abs(x) <= 3 || Math.abs(z) <= 3 || Math.abs(z) == 20;
                boolean lit = Math.floorMod(x, 6) == 0 && Math.floorMod(z, 6) == 0;
                set(x, 0, z, lit ? LIGHT : street ? PAVING : Blocks.TUFF.defaultBlockState());
                box(x, 1, z, x, height, z, AIR);
                if (edge >= 13 && Math.abs(x) > 3 && Math.abs(z) > 3) set(x, 1, z, FENCE);
            }
        }
        for (int x : new int[]{-34,34}) for (int z : new int[]{-16,16})
            box(x-1, -8, z-1, x+1, 20, z+1, BRICK);
        box(-3, 0, -30, 3, 0, -22, PAVING);
        marketBridge();
        commonHall(-19, 7, 0);
        commonHall(19, 5, 2);
        for (int side : new int[]{-1, 1}) {
            field(side * 17);
            for (int x : new int[]{-24, -11, 11, 24}) house(x, side);
            for (int x : new int[]{-16, -7, 7, 16}) stall(x, side);
        }
        chest(3, 1, -23, SUPPLIES);
    }

    private void field(int x) {
        if (x0 > x+5 || x1 < x-5 || z1 < -32 || z0 > -22) return;
        var soil = UpperFarmContent.FARMLAND.get().defaultBlockState().setValue(FarmBlock.MOISTURE, 7);
        var water = UpperFluidContent.SINKING_WATER.get().defaultFluidState().createLegacyBlock();
        var crops = UpperFarmContent.CropKind.values();
        box(x-5, 0, -32, x+5, 0, -22, PAVING);
        for (int dx = -4; dx <= 4; dx++) {
            if (Math.abs(dx) == 2) {
                box(x+dx, 0, -31, x+dx, 0, -23, water);
                continue;
            }
            var crop = crops[Math.floorMod(x + dx, crops.length)].crop();
            for (int z = -31; z <= -23; z++) {
                set(x+dx, 0, z, soil);
                set(x+dx, 1, z, crop.getStateForAge(3 + Math.floorMod(dx + z, 5)));
            }
        }
        for (int edge : new int[]{x-5, x+5}) {
            for (int z : new int[]{-31, -27, -23}) {
                box(edge, 1, z, edge, 3, z, beam);
                set(edge, 4, z, LIGHT);
            }
            box(edge, 5, -31, edge, 5, -23, crossbeam);
        }
        set(x+3, 1, -22, Blocks.COMPOSTER.defaultBlockState());
    }

    private void marketBridge() {
        if (x0 > 30 || x1 < -30 || z0 > 7 || z1 < -7) return;
        // The market spans the cleft. Leave the central five tiles clear all the way to the wells.
        box(-30, -9, -7, 30, -1, 7, AIR);
        box(-30, -10, -7, 30, -10, 7, foundation);
        for (int x : new int[]{-27,-19,-10,0,10,19,27}) {
            for (int z : new int[]{-4,4}) {
                box(x-1, -10, z-1, x+1, -3, z+1, BRICK);
                box(x-2, -3, z-1, x+2, -2, z+1, PAVING);
                set(x, -4, z, LIGHT);
            }
            box(x, -1, -6, x, -1, 6, crossbeam);
        }
        for (int side : new int[]{-1, 1}) {
            int z = side * 7;
            box(-30, 0, z, 30, 0, z, wood);
            for (int x : new int[]{-29,-20,-10,10,20,29}) set(x, 0, z, LIGHT);
            for (int x : new int[]{-26,22}) {
                int near = side*5;
                box(x, 0, near-1, x+4, 0, near+1, Blocks.GLASS.defaultBlockState());
                box(x, 1, near+side, x+4, 1, near+side, FENCE);
            }
        }
    }

    private void commonHall(int x, int halfWidth, int floor) {
        int left = x - halfWidth, right = x + halfWidth;
        if (x0 > right+1 || x1 < left-1 || z1 < 21 || z0 > 33) return;
        box(left, 0, 22, right, floor, 32, BRICK);
        box(left+1, floor, 23, right-1, floor, 31, wood);
        for (int wall : new int[]{left,right}) {
            box(wall, floor+1, 22, wall, floor+5, 32, BRICK);
            box(wall, floor+2, 24, wall, floor+3, 30, Blocks.GLASS.defaultBlockState());
            for (int z : new int[]{22,27,32}) box(wall, floor+1, z, wall, floor+6, z, beam);
        }
        for (int z : new int[]{22,32}) {
            box(left+1, floor+1, z, right-1, floor+5, z, BRICK);
            for (int dx : new int[]{-3,3}) {
                box(x+dx, floor+2, z, x+dx, floor+3, z, Blocks.GLASS.defaultBlockState());
                set(x+dx, floor+4, z, LIGHT);
            }
        }
        box(x-1, floor+1, 22, x+1, floor+3, 22, AIR);
        for (int i = 0; i < 3; i++)
            box(left-1, floor+6+i, 21+2*i, right+1, floor+6+i, 33-2*i, wood);
        for (int dx : new int[]{-3,3}) set(x+dx, floor+5, 27, LIGHT);
        if (floor > 0) {
            box(x-2, 1, 21, x+2, 1, 21, PAVING);
            for (int dx : new int[]{-4,2}) {
                box(x+dx, floor+1, 25, x+dx+2, floor+1, 30, Blocks.HAY_BLOCK.defaultBlockState());
                box(x+dx, floor+2, 28, x+dx+2, floor+2, 30, Blocks.HAY_BLOCK.defaultBlockState());
            }
            chest(x, floor+1, 30, SUPPLIES);
        } else {
            for (int dx : new int[]{-4,4}) {
                box(x+dx, 1, 25, x+dx, 1, 29, wood);
                for (int seat : new int[]{-1,1}) for (int z : new int[]{25,27,29})
                    set(x+dx+seat, 1, z, Blocks.DARK_OAK_SLAB.defaultBlockState());
            }
            box(x-2, 1, 31, x+2, 1, 31, BRICK);
            for (int dx : new int[]{-1,1}) set(x+dx, 1, 31, Blocks.SMOKER.defaultBlockState());
            set(x, 1, 31, Blocks.CAULDRON.defaultBlockState());
            box(x-1, 4, 30, x+1, 5, 31, BRICK);
            box(x, 6, 31, x, 9, 31, BRICK);
        }
    }

    private void house(int x, int s) {
        int z = s * 13;
        if (x0 > x + 5 || x1 < x - 5 || z0 > z + 5 || z1 < z - 5) return;
        box(x-4, 0, z-4, x+4, 0, z+4, wood);
        for (int side : new int[]{-1, 1}) {
            box(x-4, 1, z+side*4, x+4, 4, z+side*4, BRICK);
            box(x+side*4, 1, z-4, x+side*4, 4, z+4, BRICK);
            for (int end : new int[]{-1, 1}) {
                box(x+side*4, 1, z+end*4, x+side*4, 5, z+end*4, beam);
                box(x+side*2, 2, z+end*4, x+side*2, 3, z+end*4, Blocks.GLASS.defaultBlockState());
            }
        }
        box(x-1, 1, z-s*4, x+1, 3, z-s*4, AIR);
        for (int h = 0; h < 3; h++) box(x-5+h*2, 5+h, z-5, x+5-h*2, 5+h, z+5, wood);
        set(x, 4, z, LIGHT);
        set(x+3, 1, z+s*2, Blocks.CRAFTING_TABLE.defaultBlockState());
        set(x+3, 1, z+s*3, Blocks.FURNACE.defaultBlockState());
        var bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, s > 0 ? Direction.SOUTH : Direction.NORTH);
        set(x-3, 1, z+s*2, bed.setValue(BedBlock.PART, BedPart.FOOT));
        set(x-3, 1, z+s*3, bed.setValue(BedBlock.PART, BedPart.HEAD));
        var home = origin.offset(x, 1, z);
        int shop = Integer.signum(x) * (Math.abs(x) > 15 ? 16 : 7);
        boolean farmer = s < 0 && Math.abs(x) == 11;
        var job = farmer ? RemnantRoutine.Profession.FARMER : x < -15 ? RemnantRoutine.Profession.ARTISAN
                : x > 15 ? RemnantRoutine.Profession.HERDER : RemnantRoutine.Profession.GROCER;
        BlockPos work = farmer ? origin.offset(Integer.signum(x)*17, 1, -22) : origin.offset(shop, 1, 6*s);
        resident(x, z, work, origin.offset(shop, 1, 2*s), home.offset(-3, 0, s*3), home.offset(2, 0, s*5), job);
    }

    private void resident(int x, int z, BlockPos work, BlockPos meeting, BlockPos bed, BlockPos outside,
                          RemnantRoutine.Profession job) {
        if (!owns(x, z)) return;
        var villager = AkaishiForbiddenEntities.WITHERED_REMNANT.get().create(level.getLevel());
        if (villager == null) return;
        var home = origin.offset(x, 1, z);
        villager.setPos(Vec3.atBottomCenterOf(home));
        villager.setUUID(UUID.nameUUIDFromBytes(("forbidden_hex:ember:" + level.getSeed() + ":" + home.asLong())
                .getBytes(StandardCharsets.UTF_8)));
        villager.bindSettlement(home, work, meeting, home, job);
        villager.assignBed(bed, outside);
        villager.finalizeSpawn(level, level.getCurrentDifficultyAt(home), MobSpawnType.STRUCTURE, null, null);
        villager.setAge(0);
        level.addFreshEntity(villager);
    }

    private void stall(int x, int s) {
        int z = s*5;
        for (int i : new int[]{-2,2}) box(x+i, 1, z, x+i, 3, z, beam);
        box(x-1, 1, z, x+1, 1, z, wood);
        box(x-2, 4, z-1, x+2, 4, z+1, s > 0 ? Blocks.CYAN_WOOL.defaultBlockState() : Blocks.RED_WOOL.defaultBlockState());
        set(x, 3, z, LIGHT);
    }

    private void well(int surface, boolean east) {
        int z = -32;
        int top = (surface > 0 ? surface : level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, origin.getX(), origin.getZ() + z))
                - origin.getY() - 1;
        int height = Mth.clamp(top, east ? 64 : 16, 232 - origin.getY());
        // The well is entirely inside the shaft chunk. Opposite runs meet on flat landings.
        box(-6, 0, z-6, 6, height, z+6, BRICK);
        box(-5, 1, z-5, 5, height+5, z+5, AIR);
        box(-5, 1, z+6, -2, 4, z+6, AIR);
        box(-1, 1, z-3, 1, height, z+3, BRICK);
        for (int i = 0; i < height; i += 8) {
            int side = (i / 8) % 2 == 0 ? -1 : 1;
            for (int step = 1; step <= 8 && i + step <= height; step++) {
                int row = z + side * (step - 4);
                box(side < 0 ? -5 : 2, i + step, row, side < 0 ? -2 : 5, i + step, row, wood);
            }
            int row = z + side * 5;
            box(-5, Math.min(height, i + 8), row, 5, Math.min(height, i + 8), row, PAVING);
            box(-5, Math.min(height, i + 8), row-side, 5, Math.min(height, i + 8), row-side, PAVING);
            set(0, i + 4, z + side * 3, LIGHT);
        }
        // Finish the last partial run at its exact height and keep the return flight clear.
        int last = (height - 1) / 8;
        int side = last % 2 == 0 ? -1 : 1;
        int end = height - last * 8 - 4;
        for (int row = end; row <= 4; row++) {
            box(side < 0 ? -5 : 2, height, z+side*row, side < 0 ? -2 : 5, height, z+side*row, wood);
        }
        // Cut the stair treads after the landings, including the final partial flight.
        for (int rise = 1; rise <= height; rise++) {
            boolean north = ((rise - 1) / 8) % 2 == 0;
            int row = z + (north ? -1 : 1) * ((rise - 1) % 8 - 3);
            box(north ? -5 : 2, rise, row, north ? -2 : 5, rise, row,
                    EmberDeepLayout.stair(north ? Direction.NORTH : Direction.SOUTH));
        }
        box(-7, height+1, z-7, 7, height+9, z+7, AIR);
        for (int x : new int[]{-7,7}) box(x, height-3, z-7, x, height, z+7, PAVING);
        for (int dz : new int[]{-7,7}) box(-7, height-3, z+dz, 7, height, z+dz, PAVING);
        for (int x : new int[]{-5, 5}) for (int dz : new int[]{-5, 5}) {
            box(x, height+1, z+dz, x, height+7, z+dz, beam);
            set(x, height+8, z+dz, LIGHT);
        }
        box(-6, height+7, z-1, 6, height+7, z+1, wood);
        for (int x : new int[]{-5,5}) box(x, height+7, z-5, x, height+7, z+5, crossbeam);
        set(-3, 0, z+5, EmberMasonry.waystone(Direction.NORTH, true));
    }

    private void mine() {
        box(36, -1, -3, 52, 6, 3, BRICK);
        box(36, 1, -2, 52, 5, 2, AIR);
        for (int x = 37; x < 53; x += 5) {
            for (int side : new int[]{-2,2}) box(x, 1, side, x, 5, side, beam);
            box(x, 5, -2, x, 5, 2, crossbeam);
            set(x, 5, 0, LIGHT);
        }
        box(53, -1, -11, 80, 0, 11, PAVING);
        box(53, 1, -11, 80, 9, 11, AIR);
        for (int x = 54; x <= 78; x += 6) {
            for (int side : new int[]{-7,7}) {
                boolean broken = side > 0 && x == 66;
                box(x, 1, side, x, broken ? 3 : 9, side, beam);
                if (!broken) set(x, 4, side, LIGHT);
            }
            if (x != 66) box(x, 9, -7, x, 9, 7, crossbeam);
            set(x, 0, 0, LIGHT);
        }
        for (int side : new int[]{-2,2}) for (int x = 54; x <= 74; x++) {
            if ((x+side) % 7 != 0) set(x, 1, side, Blocks.RAIL.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.RailBlock.SHAPE,
                            net.minecraft.world.level.block.state.properties.RailShape.EAST_WEST));
        }
        box(68, 1, 6, 72, 1, 9, Blocks.COBBLED_DEEPSLATE.defaultBlockState());
        box(69, 1, -10, 78, 3, -10, BRICK);
        box(70, 1, -9, 72, 1, -9, wood);
        chest(71, 2, -9, MINE);
        chest(77, 1, 6, MINE);
        set(54, 0, 1, EmberMasonry.waystone(Direction.WEST, true));
    }

    private void mineQuarter() {
        if (z1 >= -39) {
            box(48,-2,-39,86,10,-12,BRICK);
            box(49,1,-38,85,9,-13,AIR);
            box(61,1,-13,65,5,-11,AIR);
            box(61,0,-38,65,0,-11,PAVING);
            box(50,0,-26,84,0,-24,PAVING);
            for (int z : new int[]{-36,-30,-24,-18,-13}) {
                box(60,1,z,60,9,z,beam);
                box(66,1,z,66,9,z,beam);
                box(60,8,z,66,8,z,beam.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
                set(63,7,z,LIGHT);
            }
            for (int z : new int[]{-32,-19}) {
                minersLodge(54,z,1);
                minersLodge(72,z,-1);
                box(80,1,z-3,83,1,z+3,wood);
                set(80,2,z,Blocks.STONECUTTER.defaultBlockState());
                set(80,2,z+2,LIGHT);
                set(80,2,z-2,Blocks.BLAST_FURNACE.defaultBlockState());
            }
            set(63,0,-14,EmberMasonry.waystone(Direction.NORTH,false));
            set(63,0,-37,EmberMasonry.waystone(Direction.SOUTH,true));
            chest(82,1,-25,MINE);
        }
        if (z0 <= -39) quarry();
    }

    private void minersLodge(int x, int z, int facing) {
        box(x-4,1,z-4,x+4,5,z+4,wood);
        box(x-3,1,z-3,x+3,4,z+3,AIR);
        box(x+4*facing,1,z-1,x+4*facing,3,z+1,AIR);
        for (int a : new int[]{-4,4}) {
            box(x+a,1,z-4,x+a,6,z-4,beam);
            box(x+a,1,z+4,x+a,6,z+4,beam);
            box(x-1,2,z+a,x+1,3,z+a,Blocks.GLASS.defaultBlockState());
        }
        box(x-3,6,z-4,x+3,6,z+4,BRICK);
        set(x,4,z,LIGHT);
        set(x,1,z+3,Blocks.CRAFTING_TABLE.defaultBlockState());
        set(x+facing,1,z+3,Blocks.FURNACE.defaultBlockState());
        var bed = Blocks.GRAY_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        set(x-2*facing,1,z-1,bed.setValue(BedBlock.PART,BedPart.FOOT));
        set(x-2*facing,1,z-2,bed.setValue(BedBlock.PART,BedPart.HEAD));
        resident(x,z,origin.offset(facing > 0 ? 62 : 64,1,z),origin.offset(63,1,-25),
                origin.offset(x-2*facing,1,z-2),origin.offset(x+5*facing,1,z),
                x == 54 && z == -19 ? RemnantRoutine.Profession.COOK : RemnantRoutine.Profession.ARTISAN);
    }

    private void quarry() {
        // Three benches with a continuous central haul ramp. The shell seals natural caves and fluids.
        for (int x = Math.max(48,x0); x <= Math.min(84,x1); x++) {
            for (int z = Math.max(-70,z0); z <= Math.min(-39,z1); z++) {
                int edge = Math.min(Math.min(x-48,84-x), Math.min(z+70,-39-z));
                int floor = -4 * Math.min(3,edge / 4);
                boolean ramp = Math.abs(x-63) <= 2 && z >= -55;
                if (ramp) floor = -Math.min(12,Math.max(0,-z-41));
                box(x,-14,z,x,floor,z,foundation);
                if (edge == 0 && !ramp) box(x,1,z,x,10,z,BRICK);
                else box(x,floor+1,z,x,9,z,AIR);
                set(x,10,z,BRICK);
                if (ramp) set(x,floor,z,x == 63 && z % 4 == 0 ? LIGHT : PAVING);
                else if (edge > 0 && edge % 4 == 3)
                    set(x,floor,z,EmberMasonry.BRECCIA.get().defaultBlockState());
            }
        }
        for (int x : new int[]{56,76}) {
            box(x,-7,-55,x,9,-55,beam);
            set(x,4,-55,LIGHT);
        }
        box(56,7,-55,76,7,-55,beam.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        box(68,-8,-55,68,6,-55,Blocks.CHAIN.defaultBlockState());
        box(67,-10,-56,69,-9,-54,wood);
        chest(66,-11,-55,MINE);
        set(63,0,-40,EmberMasonry.waystone(Direction.SOUTH,true));
    }

    private void mineLink() {
        if (x1 < 61 || x0 > 67 || z1 < 10 || z0 > 90) return;
        // The seventh flight of the east well ends on the north landing, 56 blocks above its base.
        int drop = origin.getY() + 44;
        for (int z = Math.max(10, z0); z <= Math.min(90, z1); z++) {
            int y = -drop * Mth.clamp(z-14, 0, 72) / 72;
            box(61, y-1, z, 67, y, z, PAVING);
            if (-drop * Mth.clamp(z-13, 0, 72) / 72 < y)
                set(64, y, z, EmberDeepLayout.stair(Direction.NORTH));
            box(62, y+1, z, 66, y+5, z, AIR);
            box(61, y+6, z, 67, y+6, z, BRICK);
            boolean post = (z-10) % 8 == 0;
            for (int x : new int[]{61, 67})
                box(x, y+1, z, x, y+5, z, post ? beam : Blocks.GLASS.defaultBlockState());
            if (post) {
                box(62, y+5, z, 66, y+5, z, beam.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
                set(64, y+5, z, LIGHT);
                set(63, y, z, EmberMasonry.waystone(Direction.SOUTH, false));
                set(65, y, z, EmberMasonry.waystone(Direction.NORTH, true));
            }
            // A cart starts against a solid buffer. The button powers the buffer and launch rail.
            if (z == 10 || z == 90) {
                set(66, y+1, z, BRICK);
                set(65, y+1, z, Blocks.STONE_BUTTON.defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));
                set(62, y+1, z, beam);
                set(62, y+2, z, LIGHT);
            } else {
                int northY = -drop * Mth.clamp(z-15, 0, 72) / 72;
                RailShape shape = northY > y ? RailShape.ASCENDING_NORTH : RailShape.NORTH_SOUTH;
                boolean launch = z == 11 || z == 89;
                boolean boost = z >= 14 && z <= 86 && (z-14) % 4 == 0;
                if (boost) set(65, y+1, z, Blocks.REDSTONE_TORCH.defaultBlockState());
                set(66, y+1, z, launch || boost
                        ? Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.SHAPE, shape)
                                .setValue(BlockStateProperties.POWERED, boost)
                        : Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, shape));
                if (z == 12 || z == 88) chest(62, y+1, z, FREIGHT);
            }
        }
    }

    private void descent() {
        // Both branches leave through the west window of the landing.
        for (int z = Math.max(27, z0); z <= Math.min(121, z1); z++) {
            int y = -((z - 27) / 2);
            box(-3, y-1, z, 3, y, z, PAVING);
            if (z % 2 == 0) box(-1, y, z, 1, y, z, EmberDeepLayout.stair(Direction.NORTH));
            box(-3, y+1, z, 3, y+5, z, AIR);
            for (int x : new int[]{-3,3}) {
                if (z >= 35) box(x, y+1, z, x, y+5, z, Blocks.GLASS.defaultBlockState());
                else set(x, y+1, z, FENCE);
                if (z % 6 == 0) {
                    box(x, y+1, z, x, y+5, z, beam);
                    set(x, y+3, z, LIGHT);
                }
            }
            if (z >= 35) box(-3, y+6, z, 3, y+6, z, BRICK);
            if (z % 6 == 0) box(-3, y+5, z, 3, y+5, z, beam);
        }
        box(-6, -48, 122, 6, -47, 132, BRICK);
        box(-6, -46, 122, 6, -39, 132, AIR);
        box(-6, -41, 122, 6, -41, 132, BRICK);
        for (int x : new int[]{-6,6}) box(x, -46, 122, x, -42, 132, Blocks.GLASS.defaultBlockState());
        for (int z : new int[]{122,132}) box(-6, -46, z, 6, -42, z, BRICK);
        box(-2, -46, 122, 2, -42, 122, AIR);
        for (int x : new int[]{-5,5}) {
            box(x, -46, 130, x, -43, 130, beam);
            set(x, -42, 130, LIGHT);
        }
        chest(4, -46, 129, SUPPLIES);
    }

    private void chest(int x, int y, int z, ResourceLocation table) {
        if (!owns(x, z)) return;
        BlockPos pos = origin.offset(x, y, z);
        level.setBlock(pos, Blocks.CHEST.defaultBlockState(), 2);
        if (level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity chest) {
            chest.setLootTable(table, level.getSeed() ^ Mth.getSeed(pos));
        }
    }
}
