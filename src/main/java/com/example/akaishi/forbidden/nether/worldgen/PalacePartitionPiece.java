package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.ember.EmberMasonry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * A world-space 128x128 Ember Court partition owner.
 * <p>
 * Writes {@link PalaceBlueprint} into Y=[96..199], binds zone-themed loot tables onto all 43 chests,
 * extends deep cinder/obsidian foundations down to natural Ember ground, and clears overhanging mountain cliffs above Y=199.
 */
public final class PalacePartitionPiece extends StructurePiece {
    public static final int BLUEPRINT = 2;
    private static final int FOUNDATION_FLOOR_LIMIT = 16;
    private static final int CLIFF_CLEAR_MAX_Y = 255;

    private static final ResourceLocation LOOT_TOMB = new ResourceLocation("forbidden_hex", "chests/ember_tomb");
    private static final ResourceLocation LOOT_CARGO = new ResourceLocation("forbidden_hex", "chests/ember_cargo");
    private static final ResourceLocation LOOT_CITY = new ResourceLocation("forbidden_hex", "chests/ember_city");
    private static final ResourceLocation LOOT_FOUNDRY = new ResourceLocation("forbidden_hex", "chests/ember_foundry");
    private static final ResourceLocation LOOT_WAYSTATION = new ResourceLocation("forbidden_hex", "chests/ember_waystation");

    private final PalacePrototypeLayout.Plan plan;
    private final int layout;

    public PalacePartitionPiece(PalacePrototypeLayout.Plan plan) {
        this(plan, BLUEPRINT);
    }

    public PalacePartitionPiece(PalacePrototypeLayout.Plan plan, int layout) {
        super(NetherWorldgen.PALACE_PIECE.get(), 0, plan.box());
        if (layout != BLUEPRINT) {
            throw new IllegalArgumentException("Unsupported palace layout " + layout);
        }
        this.plan = plan;
        this.layout = layout;
        setOrientation(null);
    }

    public PalacePartitionPiece(StructurePieceSerializationContext context, CompoundTag tag) {
        super(NetherWorldgen.PALACE_PIECE.get(), tag);
        layout = tag.getInt("PalaceVersion");
        if (layout != BLUEPRINT) {
            throw new IllegalArgumentException("Unsupported palace blueprint version " + layout);
        }
        plan = new PalacePrototypeLayout.Plan(
                tag.getInt("CoreX"), tag.getInt("CoreZ"), tag.getInt("Turns"),
                tag.getInt("GridX"), tag.getInt("GridZ"));
        if (!plan.box().equals(getBoundingBox())) {
            throw new IllegalArgumentException("Palace partition saved box mismatch");
        }
        setOrientation(null);
    }

    public PalacePrototypeLayout.Plan plan() {
        return plan;
    }

    public int layout() {
        return layout;
    }

    /** Maps a chest's canonical blueprint coordinate (u, localY, v) to its thematic Ember loot table. */
    public static ResourceLocation chestLootTableFor(int u, int localY, int v) {
        if (localY <= 15) {
            if (u >= 163) return LOOT_CARGO;     // East Undercroft Royal Treasury
            if (u <= 92) return LOOT_CITY;       // West Undercroft Arcane Cellar
            return LOOT_TOMB;                    // Central Royal Crypt & North Reliquary Vault
        }
        if (v >= 220) {
            if (localY >= 30) return LOOT_TOMB;  // Upper Gatehouse Winch Gallery
            return u < 128 ? LOOT_FOUNDRY : LOOT_WAYSTATION; // West Barracks / East Registry
        }
        if (localY >= 36) {
            return LOOT_CARGO;                   // Climbable Towers & Bell Chambers
        }
        if (localY >= 34) {
            return LOOT_TOMB;                    // 2F Triforium & Wing Mezzanines
        }
        if (u < 94) {
            return v >= 107 ? LOOT_WAYSTATION : LOOT_CITY; // West Banquet / Archive & Queen Study
        }
        if (u >= 162) {
            return v >= 107 ? LOOT_FOUNDRY : LOOT_CARGO;   // East Armory / Chapel & Royal Bedchamber
        }
        return LOOT_TOMB;
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putInt("PalaceVersion", layout);
        tag.putInt("CoreX", plan.coreX());
        tag.putInt("CoreZ", plan.coreZ());
        tag.putInt("Turns", plan.quarterTurns());
        tag.putInt("GridX", plan.gridX());
        tag.putInt("GridZ", plan.gridZ());
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager manager, ChunkGenerator generator, RandomSource random,
                            BoundingBox clip, ChunkPos chunk, BlockPos pivot) {
        var box = plan.box();
        int minX = Math.max(box.minX(), Math.max(clip.minX(), chunk.getMinBlockX()));
        int maxX = Math.min(box.maxX(), Math.min(clip.maxX(), chunk.getMaxBlockX()));
        int minZ = Math.max(box.minZ(), Math.max(clip.minZ(), chunk.getMinBlockZ()));
        int maxZ = Math.min(box.maxZ(), Math.min(clip.maxZ(), chunk.getMaxBlockZ()));
        int minY = Math.max(PalacePrototypeLayout.ORIGIN_Y, clip.minY());
        int maxY = Math.min(PalacePrototypeLayout.MAX_Y, clip.maxY());
        if (minX > maxX || minZ > maxZ) return;

        if (minY <= maxY) {
            var owned = new BoundingBox(minX, minY, minZ, maxX, maxY, maxZ);
            long seed = level.getSeed();
            PalaceBlueprint.get().visit(plan, owned, (pos, state, u, localY, v) -> {
                level.setBlock(pos, state, 2);
                if (state.is(Blocks.CHEST) && level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity chest) {
                    chest.setLootTable(chestLootTableFor(u, localY, v), seed ^ pos.asLong());
                }
            });
        }

        // Extend monumental dark plinth downward from ORIGIN_Y - 1 until grounded on natural Ember terrain.
        BlockState obsidian = Blocks.OBSIDIAN.defaultBlockState();
        BlockState cinderBricks = EmberMasonry.BRICKS.get().defaultBlockState();
        BlockState blackstone = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        var cursor = new BlockPos.MutableBlockPos();
        int clearTop = Math.min(CLIFF_CLEAR_MAX_Y, level.getMaxBuildHeight() - 1);
        int floorLimit = Math.max(FOUNDATION_FLOOR_LIMIT, level.getMinBuildHeight());

        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                // Clear any overhanging ember/peaks cliffs above the palace spires (Y > 199).
                for (int y = PalacePrototypeLayout.MAX_Y + 1; y <= clearTop; y++) {
                    cursor.set(x, y, z);
                    if (!level.getBlockState(cursor).isAir()) {
                        level.setBlock(cursor, air, 2);
                    }
                }
                // Ground the stepped foundation into uneven terrain without plugging deep subterranean caverns.
                int solidRun = 0;
                boolean edge = (x == PalaceProtection.CORE_MIN_X || x == PalaceProtection.CORE_MAX_X - 1
                        || z == PalaceProtection.CORE_MIN_Z || z == PalaceProtection.CORE_MAX_Z - 1);
                for (int y = PalacePrototypeLayout.ORIGIN_Y - 1; y >= floorLimit; y--) {
                    cursor.set(x, y, z);
                    BlockState existing = level.getBlockState(cursor);
                    boolean sturdy = existing.getFluidState().isEmpty()
                            && existing.isFaceSturdy(level, cursor, Direction.UP);
                    if (sturdy) {
                        if (++solidRun >= 3) break;
                        continue;
                    }
                    solidRun = 0;
                    BlockState fill = (y >= PalacePrototypeLayout.ORIGIN_Y - 2) ? obsidian
                            : (edge ? blackstone : cinderBricks);
                    level.setBlock(cursor, fill, 2);
                }
            }
        }
    }
}
