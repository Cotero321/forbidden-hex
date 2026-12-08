package com.example.akaishi.forbidden.overworld.worldgen;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.util.Optional;

/** Shared 13x13 survey and placement; retains the original altar codec and save identifiers. */
public final class WoodlandAltarStructure extends Structure {
    public static final Codec<WoodlandAltarStructure> CODEC = simpleCodec(WoodlandAltarStructure::new);
    static final ResourceLocation TEMPLATE = new ResourceLocation("forbidden_hex", "overworld/woodland_altar");
    static final ResourceLocation RUINED_HERBALIST_HUT_TEMPLATE =
            new ResourceLocation("forbidden_hex", "overworld/ruined_herbalist_hut");
    public static final Codec<WoodlandAltarStructure> RUINED_HERBALIST_HUT_CODEC =
            simpleCodec(settings -> new WoodlandAltarStructure(settings, RUINED_HERBALIST_HUT_TEMPLATE));
    static final ResourceLocation ABANDONED_WOODLAND_CAMP_TEMPLATE =
            new ResourceLocation("forbidden_hex", "overworld/abandoned_woodland_camp");
    public static final Codec<WoodlandAltarStructure> ABANDONED_WOODLAND_CAMP_CODEC =
            simpleCodec(settings -> new WoodlandAltarStructure(settings, ABANDONED_WOODLAND_CAMP_TEMPLATE));
    static final ResourceLocation RUINED_WAYSIDE_WELL_TEMPLATE =
            new ResourceLocation("forbidden_hex", "overworld/ruined_wayside_well");
    public static final Codec<WoodlandAltarStructure> RUINED_WAYSIDE_WELL_CODEC =
            simpleCodec(settings -> new WoodlandAltarStructure(settings, RUINED_WAYSIDE_WELL_TEMPLATE));
    static final ResourceLocation RUINED_WATCHPOST_TEMPLATE =
            new ResourceLocation("forbidden_hex", "overworld/ruined_watchpost");
    public static final Codec<WoodlandAltarStructure> RUINED_WATCHPOST_CODEC =
            simpleCodec(settings -> new WoodlandAltarStructure(settings, RUINED_WATCHPOST_TEMPLATE));
    static final ResourceLocation ABANDONED_QUARRY_TEMPLATE =
            new ResourceLocation("forbidden_hex", "overworld/abandoned_quarry");
    public static final Codec<WoodlandAltarStructure> ABANDONED_QUARRY_CODEC =
            simpleCodec(settings -> new WoodlandAltarStructure(settings, ABANDONED_QUARRY_TEMPLATE));
    static final ResourceLocation ABANDONED_CHARCOAL_KILN_TEMPLATE =
            new ResourceLocation("forbidden_hex", "overworld/abandoned_charcoal_kiln");
    public static final Codec<WoodlandAltarStructure> ABANDONED_CHARCOAL_KILN_CODEC =
            simpleCodec(settings -> new WoodlandAltarStructure(settings, ABANDONED_CHARCOAL_KILN_TEMPLATE));
    static final int WIDTH = 13;
    static final int MAX_HEIGHT = 6;
    static final int MAX_SUPPORT = 2;
    static final BlockPos PIVOT = new BlockPos(6, 0, 6);
    private final ResourceLocation templateId;

    public WoodlandAltarStructure(StructureSettings settings) {
        this(settings, TEMPLATE);
    }

    private WoodlandAltarStructure(StructureSettings settings, ResourceLocation templateId) {
        super(settings);
        this.templateId = templateId;
    }

    @Override
    public StructureType<?> type() {
        if (templateId.equals(ABANDONED_CHARCOAL_KILN_TEMPLATE)) {
            return OverworldWorldgen.ABANDONED_CHARCOAL_KILN.get();
        }
        if (templateId.equals(ABANDONED_QUARRY_TEMPLATE)) {
            return OverworldWorldgen.ABANDONED_QUARRY.get();
        }
        if (templateId.equals(RUINED_WATCHPOST_TEMPLATE)) {
            return OverworldWorldgen.RUINED_WATCHPOST.get();
        }
        if (templateId.equals(RUINED_WAYSIDE_WELL_TEMPLATE)) {
            return OverworldWorldgen.RUINED_WAYSIDE_WELL.get();
        }
        if (templateId.equals(ABANDONED_WOODLAND_CAMP_TEMPLATE)) {
            return OverworldWorldgen.ABANDONED_WOODLAND_CAMP.get();
        }
        return templateId.equals(TEMPLATE) ? OverworldWorldgen.WOODLAND_ALTAR.get()
                : OverworldWorldgen.RUINED_HERBALIST_HUT.get();
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        // Natural starts receive a ChunkAccess rather than a level in 1.20.1.
        // The biome tag gates natural dimensions; also reject non-overworld noise settings.
        if (context.heightAccessor() instanceof ServerLevelAccessor level
                && !level.getLevel().dimension().equals(Level.OVERWORLD)) {
            return Optional.empty();
        }
        if (context.chunkGenerator() instanceof NoiseBasedChunkGenerator noise
                && !noise.stable(NoiseGeneratorSettings.OVERWORLD)
                && !noise.stable(NoiseGeneratorSettings.LARGE_BIOMES)
                && !noise.stable(NoiseGeneratorSettings.AMPLIFIED)) {
            return Optional.empty();
        }
        var loaded = context.structureTemplateManager().get(templateId);
        if (loaded.isEmpty() || !fitsTemplateContract(loaded.get())) {
            return Optional.empty();
        }

        // Coordinates 2..14 stay in the start chunk for every rotation about (6,0,6).
        int x0 = context.chunkPos().getMinBlockX() + 2;
        int z0 = context.chunkPos().getMinBlockZ() + 2;
        int centerHeight = baseHeight(context, x0 + 6, z0 + 6);
        if (!validBiome(context, x0 + 6, centerHeight - 1, z0 + 6)) {
            return Optional.empty();
        }
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        // The camp, well, watchpost, quarry and kiln need flatter sites; keep the altar and hut's two-block limit.
        int maxTerrainDifference = templateId.equals(ABANDONED_WOODLAND_CAMP_TEMPLATE)
                || templateId.equals(RUINED_WAYSIDE_WELL_TEMPLATE)
                || templateId.equals(RUINED_WATCHPOST_TEMPLATE)
                || templateId.equals(ABANDONED_QUARRY_TEMPLATE)
                || templateId.equals(ABANDONED_CHARCOAL_KILN_TEMPLATE) ? 1 : MAX_SUPPORT;
        NoiseColumn[] columns = new NoiseColumn[WIDTH * WIDTH];
        for (int z = 0; z < WIDTH; z++) {
            for (int x = 0; x < WIDTH; x++) {
                int surface = baseHeight(context, x0 + x, z0 + z) - 1;
                lowest = Math.min(lowest, surface);
                highest = Math.max(highest, surface);
                if (highest - lowest > maxTerrainDifference
                        || surface - MAX_SUPPORT - 1 < context.heightAccessor().getMinBuildHeight()
                        || surface + MAX_HEIGHT > context.heightAccessor().getMaxBuildHeight()
                        || !validBiome(context, x0 + x, surface, z0 + z)) {
                    return Optional.empty();
                }
                NoiseColumn column = context.chunkGenerator().getBaseColumn(
                        x0 + x, z0 + z, context.heightAccessor(), context.randomState());
                // WORLD_SURFACE_WG includes liquids. Require dry solid ground and a solid crust.
                if (!WoodlandAltarProcessor.isNaturalGround(column.getBlock(surface))
                        || !WoodlandAltarProcessor.isNaturalGround(column.getBlock(surface - 1))) {
                    return Optional.empty();
                }
                columns[z * WIDTH + x] = column;
            }
        }
        if (highest + MAX_HEIGHT > context.heightAccessor().getMaxBuildHeight()) {
            return Optional.empty();
        }
        // Reject fluid pockets and obstructions throughout the final six-block vertical span.
        for (NoiseColumn column : columns) {
            for (int y = highest + 1; y < highest + MAX_HEIGHT; y++) {
                if (!column.getBlock(y).isAir()) {
                    return Optional.empty();
                }
            }
        }
        // y0 replaces the highest natural ground layer; lower columns need at most two supports.
        BlockPos origin = new BlockPos(x0, highest, z0);
        Rotation rotation = Rotation.getRandom(context.random());
        if (templateId.equals(RUINED_HERBALIST_HUT_TEMPLATE)) {
            // The hut has a defined doorway. Its two exterior landing columns must be
            // reachable by an ordinary one-block step; a stone support is not a stair.
            for (int doorX = 5; doorX <= 6; doorX++) {
                BlockPos landing = StructureTemplate.transform(new BlockPos(doorX, 0, 12),
                        Mirror.NONE, rotation, PIVOT).offset(origin);
                if (highest - (baseHeight(context, landing.getX(), landing.getZ()) - 1) > 1) {
                    return Optional.empty();
                }
            }
        }
        return Optional.of(new GenerationStub(origin.offset(PIVOT), builder -> builder.addPiece(
                new WoodlandAltarPiece(context.structureTemplateManager(), origin, rotation, templateId))));
    }

    static boolean isSupportedTemplate(String templateName) {
        return TEMPLATE.toString().equals(templateName)
                || RUINED_HERBALIST_HUT_TEMPLATE.toString().equals(templateName)
                || ABANDONED_WOODLAND_CAMP_TEMPLATE.toString().equals(templateName)
                || RUINED_WAYSIDE_WELL_TEMPLATE.toString().equals(templateName)
                || RUINED_WATCHPOST_TEMPLATE.toString().equals(templateName)
                || ABANDONED_QUARRY_TEMPLATE.toString().equals(templateName)
                || ABANDONED_CHARCOAL_KILN_TEMPLATE.toString().equals(templateName);
    }

    static boolean fitsTemplateContract(StructureTemplate template) {
        var size = template.getSize();
        return size.getX() == WIDTH && size.getZ() == WIDTH
                && size.getY() > 0 && size.getY() <= MAX_HEIGHT;
    }

    private static int baseHeight(GenerationContext context, int x, int z) {
        return context.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG,
                context.heightAccessor(), context.randomState());
    }

    private static boolean validBiome(GenerationContext context, int x, int y, int z) {
        return context.validBiome().test(context.biomeSource().getNoiseBiome(
                QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z),
                context.randomState().sampler()));
    }
}
