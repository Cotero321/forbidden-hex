package com.example.akaishi.forbidden.overworld.worldgen;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import dev.architectury.registry.registries.Registrar;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;

/** Registers data-driven structures; never replaces a dimension's generator. */
public final class OverworldWorldgen {
    public static RegistrySupplier<StructureType<WoodlandAltarStructure>> WOODLAND_ALTAR;
    public static RegistrySupplier<StructureType<WoodlandAltarStructure>> RUINED_HERBALIST_HUT;
    public static RegistrySupplier<StructureType<WoodlandAltarStructure>> ABANDONED_WOODLAND_CAMP;
    public static RegistrySupplier<StructureType<WoodlandAltarStructure>> RUINED_WAYSIDE_WELL;
    public static RegistrySupplier<StructureType<WoodlandAltarStructure>> RUINED_WATCHPOST;
    public static RegistrySupplier<StructureType<WoodlandAltarStructure>> ABANDONED_QUARRY;
    public static RegistrySupplier<StructureType<WoodlandAltarStructure>> ABANDONED_CHARCOAL_KILN;
    public static RegistrySupplier<StructurePieceType> WOODLAND_ALTAR_PIECE;
    static RegistrySupplier<StructureProcessorType<WoodlandAltarProcessor>> WOODLAND_ALTAR_PROTECTION;

    private OverworldWorldgen() { }

    public static void register() {
        var manager = RegistrarManager.get(AkaishiForbiddenMod.MOD_ID);
        Registrar<StructureType<?>> structures = manager.get(Registries.STRUCTURE_TYPE);
        WOODLAND_ALTAR = structures.register(id("woodland_altar"),
                () -> () -> WoodlandAltarStructure.CODEC);
        RUINED_HERBALIST_HUT = structures.register(id("ruined_herbalist_hut"),
                () -> () -> WoodlandAltarStructure.RUINED_HERBALIST_HUT_CODEC);
        ABANDONED_WOODLAND_CAMP = structures.register(id("abandoned_woodland_camp"),
                () -> () -> WoodlandAltarStructure.ABANDONED_WOODLAND_CAMP_CODEC);
        RUINED_WAYSIDE_WELL = structures.register(id("ruined_wayside_well"),
                () -> () -> WoodlandAltarStructure.RUINED_WAYSIDE_WELL_CODEC);
        RUINED_WATCHPOST = structures.register(id("ruined_watchpost"),
                () -> () -> WoodlandAltarStructure.RUINED_WATCHPOST_CODEC);
        ABANDONED_QUARRY = structures.register(id("abandoned_quarry"),
                () -> () -> WoodlandAltarStructure.ABANDONED_QUARRY_CODEC);
        ABANDONED_CHARCOAL_KILN = structures.register(id("abandoned_charcoal_kiln"),
                () -> () -> WoodlandAltarStructure.ABANDONED_CHARCOAL_KILN_CODEC);
        Registrar<StructurePieceType> pieces = manager.get(Registries.STRUCTURE_PIECE);
        WOODLAND_ALTAR_PIECE = pieces.register(id("woodland_altar"),
                () -> (StructurePieceType.StructureTemplateType) WoodlandAltarPiece::new);
        Registrar<StructureProcessorType<?>> processors = manager.get(Registries.STRUCTURE_PROCESSOR);
        WOODLAND_ALTAR_PROTECTION = processors.register(id("woodland_altar_protection"),
                () -> () -> WoodlandAltarProcessor.CODEC);
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(AkaishiForbiddenMod.MOD_ID, path);
    }
}
