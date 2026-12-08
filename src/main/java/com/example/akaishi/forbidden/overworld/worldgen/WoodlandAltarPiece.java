package com.example.akaishi.forbidden.overworld.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/** Stores the template id/origin and rotation; the bounding box includes two support layers. */
public final class WoodlandAltarPiece extends TemplateStructurePiece {
    static final int PLACE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    public WoodlandAltarPiece(StructureTemplateManager manager, BlockPos origin, Rotation rotation) {
        this(manager, origin, rotation, WoodlandAltarStructure.TEMPLATE);
    }

    // Supported templates share the existing piece id and vanilla Template/TPX/TPY/TPZ plus Rot NBT.
    WoodlandAltarPiece(StructureTemplateManager manager, BlockPos origin, Rotation rotation,
                       ResourceLocation templateId) {
        super(OverworldWorldgen.WOODLAND_ALTAR_PIECE.get(), 0, manager,
                templateId, templateId.toString(),
                settings(rotation), origin);
        includeSupports();
    }

    public WoodlandAltarPiece(StructureTemplateManager manager, CompoundTag tag) {
        super(OverworldWorldgen.WOODLAND_ALTAR_PIECE.get(), tag, manager,
                ignored -> settings(readRotation(tag)));
        includeSupports();
    }

    private static StructurePlaceSettings settings(Rotation rotation) {
        return new StructurePlaceSettings().setRotation(rotation)
                .setRotationPivot(WoodlandAltarStructure.PIVOT).setIgnoreEntities(true)
                .setKeepLiquids(false).setKnownShape(true);
    }

    private static Rotation readRotation(CompoundTag tag) {
        for (Rotation rotation : Rotation.values()) {
            if (rotation.name().equals(tag.getString("Rot"))) {
                return rotation;
            }
        }
        return Rotation.NONE;
    }

    private void includeSupports() {
        BoundingBox box = template.getBoundingBox(placeSettings, templatePosition);
        boundingBox = new BoundingBox(box.minX(), box.minY() - WoodlandAltarStructure.MAX_SUPPORT,
                box.minZ(), box.maxX(), box.maxY(), box.maxZ());
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putString("Rot", placeSettings.getRotation().name());
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
                            RandomSource random, BoundingBox clip, ChunkPos chunk, BlockPos pivot) {
        if (!level.getLevel().dimension().equals(Level.OVERWORLD)
                || !WoodlandAltarStructure.isSupportedTemplate(templateName)
                || !WoodlandAltarStructure.fitsTemplateContract(template)
                || !level.hasChunk(chunk.x, chunk.z)) {
            return;
        }
        // Intersect before constructing: BoundingBox cannot represent an empty interval.
        int minX = Math.max(Math.max(clip.minX(), boundingBox.minX()), chunk.getMinBlockX());
        int minZ = Math.max(Math.max(clip.minZ(), boundingBox.minZ()), chunk.getMinBlockZ());
        int minY = Math.max(Math.max(clip.minY(), boundingBox.minY()), level.getMinBuildHeight());
        int maxX = Math.min(Math.min(clip.maxX(), boundingBox.maxX()), chunk.getMaxBlockX());
        int maxZ = Math.min(Math.min(clip.maxZ(), boundingBox.maxZ()), chunk.getMaxBlockZ());
        int maxY = Math.min(Math.min(clip.maxY(), boundingBox.maxY()), level.getMaxBuildHeight() - 1);
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            return;
        }
        BoundingBox bounds = new BoundingBox(minX, minY, minZ, maxX, maxY, maxZ);
        WoodlandAltarProcessor protection = new WoodlandAltarProcessor(
                templateName.equals(WoodlandAltarStructure.ABANDONED_CHARCOAL_KILN_TEMPLATE.toString()));
        var placement = placeSettings.copy().setBoundingBox(bounds).clearProcessors().addProcessor(protection);
        // Do not call super: it discards the support bounds and processes marker/jigsaw blocks.
        if (template.placeInWorld(level, templatePosition, templatePosition, placement, random, PLACE_FLAGS)) {
            protection.placeSupports(level, bounds);
        }
    }

    @Override
    protected void handleDataMarker(String marker, BlockPos pos, ServerLevelAccessor level,
                                    RandomSource random, BoundingBox clip) {
        // No markers or entity spawning: storage and LootTable come directly from template NBT.
    }
}
