package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.nether.NetherSurvivalRules;
import com.example.akaishi.forbidden.nether.worldgen.NetherSettlementPiece;
import com.example.akaishi.forbidden.nether.worldgen.PalacePartitionPiece;
import com.example.akaishi.forbidden.nether.worldgen.T1PassagePiece;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/** Natural MONSTER spawns only: open rock plateaux, single and gated before expensive local checks. */
public final class WitheredZoglinSpawns {
    public static final int RARITY_GATE = 64;
    private static final int EXCLUSION_RANGE = 96;
    private static final int SETTLEMENT_BUFFER = 64;
    public static final TagKey<Biome> HABITAT = TagKey.create(Registries.BIOME,
            new ResourceLocation("forbidden_hex", "withered_zoglin_habitat"));
    public static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK,
            new ResourceLocation("forbidden_hex", "withered_zoglin_spawnable_on"));

    private WitheredZoglinSpawns() { }

    public static boolean canSpawn(EntityType<WitheredZoglinEntity> type, ServerLevelAccessor world,
                                   MobSpawnType reason, BlockPos pos, RandomSource random) {
        if (reason != MobSpawnType.NATURAL || !(world instanceof ServerLevel level)
                || level.getDifficulty() == Difficulty.PEACEFUL || !isHabitat(level, pos)
                || random.nextInt(RARITY_GATE) != 0) return false;
        if (!isOpenSurface(type, level, pos) || isNearBuiltArea(level, pos)) return false;
        return level.getEntitiesOfClass(WitheredZoglinEntity.class, new AABB(pos).inflate(EXCLUSION_RANGE),
                mob -> mob.isAlive() && mob.distanceToSqr(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5)
                        <= EXCLUSION_RANGE * EXCLUSION_RANGE).isEmpty();
    }

    static boolean isHabitat(ServerLevel level, BlockPos pos) {
        return NetherSurvivalRules.isUpperHabitat(level.dimension(), level.getChunkSource().getGenerator(), pos.getY())
                && level.hasChunkAt(pos) && level.getBiome(pos).is(HABITAT);
    }

    private static boolean isOpenSurface(EntityType<?> type, ServerLevel level, BlockPos pos) {
        var box = type.getDimensions().makeBoundingBox(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        if (level.isOutsideBuildHeight(pos.below()) || level.isOutsideBuildHeight(pos.above(3))
                || !level.getWorldBorder().isWithinBounds(box)) return false;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos floor = pos.offset(dx, -1, dz);
            if (!level.hasChunkAt(floor)) return false;
            var state = level.getBlockState(floor);
            if (!state.is(GROUND) || !state.isFaceSturdy(level, floor, Direction.UP)
                    || level.getBlockState(floor.above()).is(BlockTags.FIRE)) return false;
        }
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) == pos.getY()
                && !level.containsAnyLiquid(box) && level.noCollision(box);
    }

    static boolean isNearBuiltArea(ServerLevel level, BlockPos pos) {
        // Inspect only existing loaded structure starts. Avoid planner sampling and forced chunks.
        for (int x = (pos.getX() - SETTLEMENT_BUFFER) >> 4; x <= (pos.getX() + SETTLEMENT_BUFFER) >> 4; x++) {
            for (int z = (pos.getZ() - SETTLEMENT_BUFFER) >> 4; z <= (pos.getZ() + SETTLEMENT_BUFFER) >> 4; z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (var start : chunk.getAllStarts().values()) {
                    if (!start.isValid()) continue;
                    for (var piece : start.getPieces()) {
                        if (!(piece instanceof NetherSettlementPiece || piece instanceof PalacePartitionPiece
                                || piece instanceof T1PassagePiece)) continue;
                        var box = piece.getBoundingBox();
                        int nearestX = Math.max(box.minX(), Math.min(box.maxX(), pos.getX()));
                        int nearestZ = Math.max(box.minZ(), Math.min(box.maxZ(), pos.getZ()));
                        int dx = nearestX - pos.getX(), dz = nearestZ - pos.getZ();
                        if (dx * dx + dz * dz <= SETTLEMENT_BUFFER * SETTLEMENT_BUFFER) return true;
                    }
                }
            }
        }
        return false;
    }
}
