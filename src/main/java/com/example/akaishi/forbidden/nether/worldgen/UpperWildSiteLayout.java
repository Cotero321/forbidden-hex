package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent.CropKind;
import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import com.example.akaishi.forbidden.nether.survival.UpperMiningContent;
import com.example.akaishi.forbidden.nether.survival.UpperSettlementContent;
import com.example.akaishi.forbidden.nether.vegetation.NetherVegetation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class UpperWildSiteLayout {
    public enum Kind {
        FALLEN_TREE, CHARCOAL_KILN, ABANDONED_GARDEN, PROSPECT, ROCK_SHELTER,
        CISTERN, SHEEPFOLD, WAYMARK, GRAVEYARD, WAYSTATION, ABANDONED_MINE
    }

    private UpperWildSiteLayout() {}

    public static Map<BlockPos, BlockState> blocks(Kind kind, String biome, int variant) {
        Objects.requireNonNull(kind, "kind");
        String habitat = habitat(biome);
        Layout layout = new Layout(Palette.forHabitat(habitat));
        int condition = Math.floorMod(variant, 3);
        switch (kind) {
            case FALLEN_TREE -> fallenTree(layout, condition);
            case CHARCOAL_KILN -> charcoalKiln(layout, condition);
            case ABANDONED_GARDEN -> abandonedGarden(layout, condition);
            case PROSPECT -> prospect(layout, condition);
            case ROCK_SHELTER -> rockShelter(layout, condition);
            case CISTERN -> cistern(layout, condition);
            case SHEEPFOLD -> sheepfold(layout, condition);
            case WAYMARK -> waymark(layout, condition);
            case GRAVEYARD -> graveyard(layout, condition);
            case WAYSTATION -> waystation(layout, condition);
            case ABANDONED_MINE -> abandonedMine(layout, condition);
        }
        return layout.finish();
    }

    private static String habitat(String biome) {
        String name = biome == null ? "ashen_meadow" : biome.toLowerCase(Locale.ROOT);
        int separator = Math.max(name.lastIndexOf('/'), name.lastIndexOf(':'));
        return name.substring(separator + 1);
    }

    private static void fallenTree(Layout layout, int condition) {
        layout.ground(-5, -3, 5, 2);
        layout.clear(-5, 0, -3, 5, 3, 2);
        layout.path(-1, 2, 1, 4);
        layout.log(-3, 0, -1, Direction.Axis.Y, false);
        layout.log(-4, 0, -1, Direction.Axis.X, false);
        layout.log(-3, 0, -2, Direction.Axis.Z, false);
        layout.log(-3, 0, 0, Direction.Axis.Z, false);
        if (condition < 2) {
            layout.log(-3, 1, -1, Direction.Axis.Y, condition == 1);
            for (int positionX = -2; positionX <= 4; positionX++) {
                layout.log(positionX, 0, -1, Direction.Axis.X, condition == 1 && positionX >= 2);
            }
            layout.log(0, 0, -2, Direction.Axis.Z, false);
            layout.log(0, 0, -3, Direction.Axis.Z, condition == 1);
            layout.log(2, 0, 0, Direction.Axis.Z, false);
            if (condition == 0) {
                BlockState leaves = NetherVegetation.DUSKROOT_FOLIAGE.get().defaultBlockState()
                        .setValue(LeavesBlock.PERSISTENT, true).setValue(LeavesBlock.DISTANCE, 1);
                layout.fill(3, 1, -2, 5, 1, 0, leaves);
                layout.fill(3, 2, -1, 4, 2, -1, leaves);
                layout.log(3, 1, -1, Direction.Axis.X, false);
            } else {
                layout.put(3, 0, 1, layout.palette.rock());
                layout.plant(4, 2);
            }
        } else {
            layout.log(-2, 0, -1, Direction.Axis.X, true);
            layout.log(1, 0, -1, Direction.Axis.X, true);
            layout.log(2, 0, -1, Direction.Axis.X, true);
            layout.put(0, -1, -1, NetherTerrainBlocks.PACKED_ASH.get().defaultBlockState());
            layout.plant(0, 0);
        }
        layout.plant(-5, 1);
        layout.plant(3, 3);
    }

    private static void charcoalKiln(Layout layout, int condition) {
        layout.ground(-3, -3, 3, 3);
        layout.clear(-3, 0, -3, 3, 4, 3);
        layout.path(-1, 3, 1, 5);
        layout.disk(0, -1, -1, 2, layout.palette.rock());
        for (int positionX = -2; positionX <= 2; positionX++) {
            for (int positionZ = -3; positionZ <= 1; positionZ++) {
                int distance = Math.abs(positionX) + Math.abs(positionZ + 1);
                if (distance > 3) continue;
                if (distance >= 2) {
                    int height = condition == 2 && positionX > 0 ? 0 : 1;
                    layout.fill(positionX, 0, positionZ, positionX, height, positionZ, layout.palette.rock());
                } else {
                    layout.log(positionX, 0, positionZ, Direction.Axis.Z, condition > 0);
                }
            }
        }
        layout.put(0, 0, 1, Blocks.CAVE_AIR.defaultBlockState());
        if (condition < 2) {
            layout.put(0, 1, 1, layout.palette.band());
            layout.disk(0, 2, -1, 1, NetherTerrainBlocks.PACKED_ASH.get().defaultBlockState());
            layout.put(0, 3, -1, condition == 0 ? layout.palette.band() : layout.palette.rock());
            layout.put(0, 2, 0, layout.palette.band());
        } else {
            layout.put(1, 0, 1, layout.palette.band());
            layout.put(2, 0, 2, layout.palette.rock());
        }
        layout.ground(-5, -1, -4, 2);
        for (int positionZ = -1; positionZ <= 1; positionZ++) {
            layout.log(-4, 0, positionZ, Direction.Axis.Z, false);
        }
        if (condition == 0) layout.log(-4, 1, 0, Direction.Axis.Z, false);
        if (condition < 2) layout.barrel(-5, 0, 2);
        layout.plant(4, -2);
        if (condition > 0) layout.plant(-3, 3);
    }

    private static void abandonedGarden(Layout layout, int condition) {
        layout.ground(-4, -4, 4, 3);
        layout.clear(-4, 0, -4, 4, 2, 3);
        layout.path(0, -3, 0, 5);
        for (int positionZ = -4; positionZ <= 2; positionZ++) {
            layout.put(-4, 0, positionZ, layout.palette.rock());
            if (condition < 2 || positionZ <= -1) layout.put(4, 0, positionZ, layout.palette.rock());
        }
        layout.fill(-3, 0, -4, 3, 0, -4, layout.palette.rock());
        layout.fill(-3, 0, 3, -1, 0, 3, layout.palette.fence());
        if (condition < 2) layout.fill(1, 0, 3, 3, 0, 3, layout.palette.fence());
        if (condition == 0) layout.gate(0, 0, 3, false);
        for (int side : new int[]{-1, 1}) {
            int channelX = side * 2;
            layout.fill(channelX, -2, -3, channelX, -2, 1, layout.palette.rock());
            layout.put(channelX, -1, -4, layout.palette.rock());
            layout.put(channelX, -1, 2, layout.palette.rock());
            layout.fill(channelX, -1, -3, channelX, -1, 1,
                    condition == 2 ? NetherTerrainBlocks.PACKED_ASH.get().defaultBlockState() : sinkingWater());
            for (int positionZ = -3; positionZ <= 1; positionZ++) {
                for (int rowOffset : new int[]{-1, 1}) {
                    int cropX = channelX + rowOffset;
                    boolean cultivated = condition == 0
                            || condition == 1 && (positionZ <= -1 || side < 0 && positionZ == 1)
                            || condition == 2 && side < 0 && positionZ <= -2;
                    if (cultivated) {
                        layout.put(cropX, -1, positionZ, UpperFarmContent.FARMLAND.get().defaultBlockState()
                                .setValue(FarmBlock.MOISTURE, condition == 2 ? 0 : 7));
                        layout.put(cropX, 0, positionZ, layout.palette.crop().crop()
                                .getStateForAge(condition == 0 ? 5 + Math.floorMod(positionZ, 3) : condition == 1 ? 7 : 2));
                    } else {
                        layout.put(cropX, -1, positionZ, NetherTerrainBlocks.ASH_SOIL.get().defaultBlockState());
                    }
                }
            }
        }
        layout.put(-3, 0, 2, Blocks.COMPOSTER.defaultBlockState());
        if (condition > 0) {
            layout.wildCrop(3, 2);
            layout.plant(2, 4);
        }
        layout.plant(-5, -2);
    }

    private static void prospect(Layout layout, int condition) {
        layout.ground(-3, -4, 3, 2);
        layout.clear(-3, 0, -4, 3, 3, 2);
        layout.fill(-3, -3, -4, 3, -1, 0, layout.palette.rock());
        layout.fill(-2, -2, -3, 2, 1, 0, Blocks.CAVE_AIR.defaultBlockState());
        layout.fill(-3, 0, -4, 3, 1, -4, layout.palette.rock());
        layout.fill(-2, 2, -4, 1, 2, -4, layout.palette.band());
        layout.put(-2, -1, -4, layout.palette.ore());
        if (condition == 0) layout.put(2, -2, -4, layout.palette.ore());
        layout.fill(-1, -1, 1, 1, -1, 1, layout.stairs(Direction.SOUTH));
        layout.fill(-1, -2, 0, 1, -2, 0, layout.stairs(Direction.SOUTH));
        layout.path(-1, 2, 1, 5);
        for (int side : new int[]{-2, 2}) {
            layout.column(side, -2, 0, -2, layout.palette.log());
        }
        layout.fill(-2, 1, -2, 2, 1, -2, layout.axisLog(Direction.Axis.X, false));
        if (condition == 0) layout.lantern(-1, 0, -2);
        layout.put(3, 0, 1, layout.palette.rock());
        layout.put(3, 0, 0, layout.palette.band());
        if (condition == 1) {
            layout.fill(1, -2, -3, 2, -1, -3, layout.palette.rock());
            layout.plant(-4, 1);
        } else if (condition == 2) {
            layout.fill(1, -2, -3, 2, 0, -3, layout.palette.rock());
            layout.put(-2, -2, -3, layout.palette.band());
            layout.log(3, 0, 2, Direction.Axis.Z, true);
            layout.plant(-4, 1);
            layout.plant(4, -3);
        }
    }

    private static void rockShelter(Layout layout, int condition) {
        layout.ground(-5, -4, 5, 3);
        layout.clear(-4, 0, -2, 4, 2, 3);
        for (int positionX = -5; positionX <= 5; positionX++) {
            int backHeight = Math.abs(positionX) >= 4 ? 2 : 4;
            layout.fill(positionX, 0, -4, positionX, backHeight, -3, layout.palette.rock());
            if (Math.abs(positionX) < 4) {
                layout.fill(positionX, 3, -2, positionX, 3, condition == 2 && positionX > 1 ? -1 : 1,
                        layout.palette.rock());
                layout.fill(positionX, 4, -3, positionX, 4, -1, layout.palette.band());
            }
        }
        layout.fill(-5, 0, -2, -4, 2, 0, layout.palette.rock());
        layout.fill(4, 0, -2, 5, 2, -1, layout.palette.rock());
        layout.fill(-3, -1, -2, 3, -1, 2, NetherTerrainBlocks.PACKED_ASH.get().defaultBlockState());
        layout.path(-1, 2, 1, 5);
        if (condition == 0) {
            layout.bed(-2, 0, -1);
            layout.put(2, 0, -2, Blocks.CRAFTING_TABLE.defaultBlockState());
            layout.lantern(2, 2, -1);
        } else {
            layout.log(-2, 0, -2, Direction.Axis.X, true);
            layout.log(-1, 0, -2, Direction.Axis.X, true);
            if (condition == 2) {
                layout.put(3, 0, 0, layout.palette.rock());
                layout.put(3, 0, 1, layout.palette.band());
            }
        }
        layout.plant(-5, 2);
        layout.plant(5, 1);
        if (condition > 0) layout.plant(2, 3);
    }

    private static void cistern(Layout layout, int condition) {
        layout.ground(-3, -3, 3, 3);
        layout.clear(-3, 0, -3, 3, 3, 3);
        layout.path(-1, 3, 1, 5);
        layout.fill(-3, -4, -3, 3, -1, 3, layout.palette.rock());
        layout.fill(-2, -3, -2, 2, -2, 2, condition == 2
                ? NetherTerrainBlocks.PACKED_ASH.get().defaultBlockState() : sinkingWater());
        layout.fill(-2, -1, -2, 2, 1, 2, Blocks.CAVE_AIR.defaultBlockState());
        for (int positionX = -3; positionX <= 3; positionX++) {
            for (int positionZ = -3; positionZ <= 3; positionZ++) {
                if (Math.max(Math.abs(positionX), Math.abs(positionZ)) != 3) continue;
                if (positionZ == 3 && Math.abs(positionX) <= 1) continue;
                if (condition == 2 && positionX == 3 && positionZ >= 0) continue;
                layout.put(positionX, 0, positionZ, layout.slab(false));
            }
        }
        layout.fill(0, -3, 2, 1, -1, 2, layout.palette.rock());
        if (condition < 2) {
            layout.column(-3, 0, 2, -3, layout.palette.log());
            layout.column(3, 0, 2, -3, layout.palette.log());
            layout.fill(-3, 3, -3, 3, 3, -3, layout.axisLog(Direction.Axis.X, false));
            layout.fill(-2, 3, -4, 2, 3, -4, layout.palette.wood());
            layout.fill(-2, 0, -4, -2, 2, -4, layout.palette.wood());
            layout.fill(2, 0, -4, 2, 2, -4, layout.palette.wood());
            layout.fill(-2, -1, -4, 2, -1, -4, layout.palette.rock());
            if (condition == 0) layout.lantern(-2, 2, -3);
            else layout.plant(4, -2);
        } else {
            layout.put(3, 0, 2, layout.palette.band());
            layout.log(-3, 0, -3, Direction.Axis.Y, true);
            layout.plant(-4, -2);
        }
        layout.plant(4, 3);
    }

    private static void sheepfold(Layout layout, int condition) {
        layout.ground(-4, -4, 4, 4);
        layout.clear(-4, 0, -4, 4, 4, 4);
        layout.fill(-3, -1, -3, 3, -1, 3, NetherTerrainBlocks.ASHEN_TURF.get().defaultBlockState());
        for (int positionX = -4; positionX <= 4; positionX++) {
            layout.put(positionX, 0, -4, layout.palette.fence());
            if (Math.abs(positionX) > 0 && !(condition == 2 && positionX > 1)) {
                layout.put(positionX, 0, 4, layout.palette.fence());
            }
        }
        for (int positionZ = -3; positionZ <= 3; positionZ++) {
            layout.put(-4, 0, positionZ, layout.palette.fence());
            if (condition < 2 || positionZ <= 0) layout.put(4, 0, positionZ, layout.palette.fence());
        }
        layout.gate(0, 0, 4, condition > 0);
        layout.path(0, 5, 0, 6);
        for (int side : new int[]{-3, 3}) {
            layout.column(side, 0, 2, -3, layout.palette.log());
            layout.column(side, 0, 2, -1, layout.palette.log());
        }
        layout.fill(-3, 3, -3, 3, 3, -1, layout.palette.wood());
        layout.fill(-2, 0, -3, 2, 2, -3, layout.palette.wood());
        if (condition == 2) {
            layout.clear(1, 3, -2, 3, 3, -1);
            layout.log(3, 0, 1, Direction.Axis.Z, true);
        }
        layout.put(-2, 0, -2, Blocks.HAY_BLOCK.defaultBlockState());
        layout.put(2, 0, -2, UpperFarmContent.EMBER_WOOL.get().defaultBlockState());
        layout.fill(-3, -2, 1, -3, -2, 2, layout.palette.rock());
        layout.fill(-3, -1, 1, -3, -1, 2,
                condition == 2 ? layout.palette.rock() : sinkingWater());
        layout.fill(-4, -1, 1, -4, -1, 2, layout.palette.rock());
        layout.fill(-2, -1, 1, -2, -1, 2, layout.palette.rock());
        layout.put(-3, -1, 0, layout.palette.rock());
        layout.put(-3, -1, 3, layout.palette.rock());
        if (condition == 0) layout.lantern(1, 2, -2);
        else layout.wildCrop(2, 2);
        layout.plant(5, -1);
    }

    private static void waymark(Layout layout, int condition) {
        layout.path(-1, -4, 1, 5);
        layout.ground(-4, -2, -2, 1);
        layout.clear(-4, 0, -2, -2, 5, 1);
        layout.disk(-3, -1, -1, 1, layout.palette.rock());
        if (condition == 2) {
            layout.put(-3, 0, -1, layout.palette.band());
            layout.put(-3, 1, -1, layout.slab(false));
            layout.log(-3, 0, 0, Direction.Axis.Z, true);
            layout.log(-3, 0, 1, Direction.Axis.Z, true);
        } else {
            layout.column(-3, 0, 3, -1, layout.palette.log());
            layout.fill(-4, 3, -1, -2, 3, -1, layout.axisLog(Direction.Axis.X, true));
            layout.put(-4, 3, 0, layout.palette.wood());
            if (condition == 0) {
                layout.put(-2, 4, -1, layout.palette.wood());
                layout.lantern(-2, 2, -1);
            }
        }
        layout.ground(3, 1, 4, 2);
        layout.fill(3, 0, 1, 4, 0, 1, layout.palette.rock());
        layout.put(3, 1, 1, layout.slab(false));
        layout.plant(-5, 1);
        if (condition > 0) layout.plant(3, -2);
    }

    private static void graveyard(Layout layout, int condition) {
        layout.ground(-4, -4, 4, 3);
        layout.clear(-4, 0, -4, 4, 3, 3);
        layout.path(0, -3, 0, 5);
        layout.fill(-4, 0, -4, 4, 0, -4, layout.palette.rock());
        layout.fill(-4, 0, -3, -4, 0, 2, layout.palette.rock());
        layout.fill(4, 0, -3, 4, 0, condition == 2 ? -1 : 2, layout.palette.rock());
        for (int graveX : new int[]{-2, 2}) {
            for (int graveZ : new int[]{-2, 1}) {
                layout.put(graveX, -1, graveZ, NetherTerrainBlocks.PACKED_ASH.get().defaultBlockState());
                layout.put(graveX, -1, graveZ + 1, NetherTerrainBlocks.PACKED_ASH.get().defaultBlockState());
                if (condition == 2 && graveX > 0) {
                    layout.put(graveX, 0, graveZ + 1, layout.slab(false));
                } else {
                    layout.put(graveX, 0, graveZ, layout.palette.band());
                    layout.put(graveX, 1, graveZ, layout.slab(false));
                    if (condition == 0) layout.put(graveX, 0, graveZ + 1, layout.slab(false));
                }
            }
        }
        layout.fill(-1, 0, -4, 1, 0, -4, layout.palette.band());
        if (condition == 0) {
            layout.put(-3, 0, 3, layout.palette.rock());
            layout.put(-3, 1, 3, Blocks.LANTERN.defaultBlockState());
            layout.put(3, 0, 3, layout.palette.rock());
        } else {
            layout.plant(-3, 2);
            layout.plant(3, -1);
        }
        layout.plant(-5, -3);
    }

    private static void waystation(Layout layout, int condition) {
        layout.ground(-4, -4, 4, 4);
        layout.clear(-4, 0, -4, 4, 7, 4);
        layout.fill(-3, -1, -3, 3, -1, 2, layout.palette.wood());
        layout.path(-1, 3, 1, 6);
        layout.fill(-3, 0, -3, 3, 0, -3, layout.palette.rock());
        layout.fill(-3, 1, -3, 3, 2, -3, layout.palette.wood());
        for (int side : new int[]{-3, 3}) {
            layout.fill(side, 0, -2, side, 0, 2, layout.palette.rock());
            layout.fill(side, 1, -2, side, 2, 2, layout.palette.wood());
            layout.column(side, 0, 3, -3, layout.palette.log());
            layout.column(side, 0, 3, 2, layout.palette.log());
        }
        layout.fill(-2, 0, 2, 2, 2, 2, layout.palette.wood());
        layout.door(0, 0, 2);
        layout.fill(-3, 3, -3, 3, 3, 2, layout.axisLog(Direction.Axis.X, false));
        layout.put(-3, 1, -1, Blocks.GRAY_STAINED_GLASS.defaultBlockState());
        layout.put(3, 1, -1, Blocks.GRAY_STAINED_GLASS.defaultBlockState());
        for (int positionX = -4; positionX <= 4; positionX++) {
            int height = 8 - Math.abs(positionX);
            if (Math.abs(positionX) <= 3) {
                layout.fill(positionX, 4, -3, positionX, height, -3, layout.palette.wood());
                layout.fill(positionX, 4, 2, positionX, height, 2, layout.palette.wood());
            }
            BlockState roof = positionX == 0 ? layout.slab(false)
                    : layout.stairs(positionX < 0 ? Direction.EAST : Direction.WEST);
            layout.fill(positionX, height, -4, positionX, height, 3, roof);
        }
        layout.fill(-3, 3, 3, 3, 3, 4, layout.palette.wood());
        for (int side : new int[]{-3, 3}) {
            layout.column(side, 0, 2, 4, layout.palette.log());
        }
        layout.bed(-2, 0, -1);
        layout.put(2, 0, -2, Blocks.CRAFTING_TABLE.defaultBlockState());
        if (condition == 0) layout.bed(2, 0, 0);
        else layout.put(2, 0, 0, UpperFarmContent.EMBER_WOOL.get().defaultBlockState());
        if (condition < 2) layout.barrel(1, 0, -2);
        layout.lantern(-1, 2, 3);
        if (condition == 1) {
            layout.put(3, 1, -1, Blocks.CAVE_AIR.defaultBlockState());
            layout.plant(4, -2);
        } else if (condition == 2) {
            layout.clear(3, 1, -2, 3, 2, 0);
            layout.clear(2, 4, -2, 4, 5, 0);
            layout.put(3, 1, 1, layout.palette.wood());
            layout.log(4, 0, 0, Direction.Axis.Z, true);
            layout.log(4, 0, 1, Direction.Axis.Z, true);
            layout.plant(4, -2);
            layout.plant(2, 4);
        }
        layout.plant(-5, 2);
    }

    private static void abandonedMine(Layout layout, int condition) {
        layout.ground(-5, -5, 5, 5);
        layout.clear(-5, 0, -5, 5, 4, 5);
        layout.fill(-4, -4, -5, 4, -1, 3, layout.palette.rock());
        layout.fill(-2, -3, -4, 2, 1, -1, Blocks.CAVE_AIR.defaultBlockState());
        for (int positionZ = 3; positionZ >= 0; positionZ--) {
            int floorY = positionZ - 4;
            layout.clear(-1, floorY + 1, positionZ, 1, 2, positionZ);
            layout.fill(-1, floorY, positionZ, 1, floorY, positionZ, layout.stairs(Direction.SOUTH));
        }
        layout.path(-1, 4, 1, 6);
        layout.fill(-4, 0, -5, 4, 2, -5, layout.palette.rock());
        layout.fill(-3, 3, -5, 3, 3, -4, layout.palette.band());
        layout.fill(-4, 0, -4, -3, 1, -2, layout.palette.rock());
        layout.fill(3, 0, -4, 4, 1, -2, layout.palette.rock());
        for (int frameZ : new int[]{-3, 1}) {
            int footY = frameZ < 0 ? -3 : -2;
            layout.column(-2, footY, 1, frameZ, layout.palette.log());
            layout.column(2, footY, 1, frameZ, layout.palette.log());
            layout.fill(-2, 2, frameZ, 2, 2, frameZ, layout.axisLog(Direction.Axis.X, false));
        }
        layout.fill(-2, 2, -4, -2, 2, 1, layout.axisLog(Direction.Axis.Z, false));
        layout.fill(2, 2, -4, 2, 2, 1, layout.axisLog(Direction.Axis.Z, false));
        layout.put(-1, -2, -5, layout.palette.ore());
        layout.put(1, -3, -5, layout.palette.ore());
        if (condition == 0) {
            layout.put(-3, -2, -2, layout.palette.ore());
            layout.lantern(-1, 1, 1);
            layout.barrel(-4, 0, 3);
        } else if (condition == 1) {
            layout.fill(1, -3, -4, 2, -2, -4, layout.palette.rock());
            layout.barrel(-4, 0, 3);
            layout.plant(-5, 1);
        } else {
            layout.fill(1, -3, -4, 2, -1, -4, layout.palette.rock());
            layout.put(-2, -3, -4, layout.palette.band());
            layout.fill(3, 0, 1, 4, 0, 2, layout.palette.rock());
            layout.log(4, 1, 1, Direction.Axis.Z, true);
            layout.log(4, 1, 2, Direction.Axis.Z, true);
            layout.plant(-5, 1);
            layout.plant(5, -2);
        }
        layout.fill(-5, 0, -1, -4, 0, 0, layout.palette.rock());
        layout.put(-4, 1, -1, layout.palette.band());
    }

    private static BlockState sinkingWater() {
        return UpperFluidContent.SINKING_WATER.get().defaultFluidState().createLegacyBlock();
    }

    private record Palette(BlockState soil, BlockState rock, BlockState band, BlockState wood,
                           BlockState log, BlockState fence, BlockState gate, BlockState stair,
                           BlockState slab, BlockState door, BlockState ore, CropKind crop,
                           BlockState plant, BlockState plantSoil) {
        private static Palette forHabitat(String habitat) {
            BlockState soil = NetherTerrainBlocks.ASHEN_TURF.get().defaultBlockState();
            BlockState rock = NetherTerrainBlocks.CINDERSTONE.get().defaultBlockState();
            BlockState band = NetherTerrainBlocks.BANDED_CINDERSTONE.get().defaultBlockState();
            BlockState wood = NetherVegetation.DUSKROOT_PLANKS.get().defaultBlockState();
            BlockState log = NetherVegetation.DUSKROOT_LOG.get().defaultBlockState();
            Block fence = Blocks.SPRUCE_FENCE;
            Block gate = Blocks.SPRUCE_FENCE_GATE;
            Block stair = Blocks.SPRUCE_STAIRS;
            Block slab = Blocks.SPRUCE_SLAB;
            Block door = Blocks.SPRUCE_DOOR;
            BlockState ore = UpperMiningContent.EMBER_IRON_ORE.get().defaultBlockState();
            CropKind crop = CropKind.WHEAT;
            BlockState plant = NetherVegetation.ASH_GRASS.get().defaultBlockState();
            BlockState plantSoil = soil;
            switch (habitat) {
                case "duskroot_woodland" -> {
                    soil = NetherTerrainBlocks.ASH_SOIL.get().defaultBlockState();
                    band = NetherTerrainBlocks.POROUS_CINDERSTONE.get().defaultBlockState();
                    ore = Blocks.NETHER_GOLD_ORE.defaultBlockState();
                    crop = CropKind.BEAN;
                    plant = NetherVegetation.SOUL_BELL.get().defaultBlockState();
                    plantSoil = soil;
                }
                case "cinder_hills" -> {
                    soil = NetherTerrainBlocks.PACKED_ASH.get().defaultBlockState();
                    wood = Blocks.CRIMSON_PLANKS.defaultBlockState();
                    log = Blocks.CRIMSON_STEM.defaultBlockState();
                    fence = Blocks.CRIMSON_FENCE;
                    gate = Blocks.CRIMSON_FENCE_GATE;
                    stair = Blocks.CRIMSON_STAIRS;
                    slab = Blocks.CRIMSON_SLAB;
                    door = Blocks.CRIMSON_DOOR;
                    ore = NetherTerrainBlocks.NETHER_SULFUR_ORE.get().defaultBlockState();
                    crop = CropKind.POTATO;
                    plant = NetherVegetation.SULFUR_BLOOM.get().defaultBlockState();
                    plantSoil = rock;
                }
                case "soullight_hollows" -> {
                    soil = NetherTerrainBlocks.SOUL_SILT.get().defaultBlockState();
                    rock = NetherTerrainBlocks.PALE_SOULSTONE.get().defaultBlockState();
                    band = NetherTerrainBlocks.CINDERSTONE.get().defaultBlockState();
                    wood = Blocks.WARPED_PLANKS.defaultBlockState();
                    log = Blocks.WARPED_STEM.defaultBlockState();
                    fence = Blocks.WARPED_FENCE;
                    gate = Blocks.WARPED_FENCE_GATE;
                    stair = Blocks.WARPED_STAIRS;
                    slab = Blocks.WARPED_SLAB;
                    door = Blocks.WARPED_DOOR;
                    ore = NetherTerrainBlocks.QUARTZ_CINDERSTONE.get().defaultBlockState();
                    crop = CropKind.FRUIT;
                    plant = NetherVegetation.SOUL_BELL.get().defaultBlockState();
                    plantSoil = soil;
                }
                case "obsidian_tables" -> {
                    soil = NetherTerrainBlocks.OBSIDIAN_SCREE.get().defaultBlockState();
                    rock = Blocks.BLACKSTONE.defaultBlockState();
                    band = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
                    stair = Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS;
                    slab = Blocks.POLISHED_BLACKSTONE_BRICK_SLAB;
                    ore = UpperMiningContent.EMBER_GEM_ORE.get().defaultBlockState();
                    crop = CropKind.PEPPER;
                    plant = NetherVegetation.SULFUR_BLOOM.get().defaultBlockState();
                    plantSoil = NetherTerrainBlocks.CINDERSTONE.get().defaultBlockState();
                }
                default -> { }
            }
            return new Palette(soil, rock, band, wood, log, fence.defaultBlockState(), gate.defaultBlockState(),
                    stair.defaultBlockState(), slab.defaultBlockState(), door.defaultBlockState(), ore, crop, plant, plantSoil);
        }
    }

    private static final class Layout {
        private static final BlockState AIR = Blocks.CAVE_AIR.defaultBlockState();
        private final LinkedHashMap<BlockPos, BlockState> placements = new LinkedHashMap<>();
        private final Palette palette;

        private Layout(Palette palette) {
            this.palette = palette;
        }

        private void put(int positionX, int height, int positionZ, BlockState state) {
            if (Math.abs(positionX) > 6 || Math.abs(positionZ) > 6 || height < -4 || height > 11) {
                throw new IllegalArgumentException("Wild site exceeds its local bounds");
            }
            placements.put(new BlockPos(positionX, height, positionZ), state);
        }

        private void fill(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, BlockState state) {
            for (int height = minY; height <= maxY; height++) {
                for (int positionX = minX; positionX <= maxX; positionX++) {
                    for (int positionZ = minZ; positionZ <= maxZ; positionZ++) {
                        put(positionX, height, positionZ, state);
                    }
                }
            }
        }

        private void ground(int minX, int minZ, int maxX, int maxZ) {
            fill(minX, -1, minZ, maxX, -1, maxZ, palette.soil());
        }

        private void clear(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
            fill(minX, minY, minZ, maxX, maxY, maxZ, AIR);
        }

        private void path(int minX, int minZ, int maxX, int maxZ) {
            fill(minX, -1, minZ, maxX, -1, maxZ, NetherTerrainBlocks.PACKED_ASH.get().defaultBlockState());
            clear(minX, 0, minZ, maxX, 2, maxZ);
        }

        private void column(int positionX, int minY, int maxY, int positionZ, BlockState state) {
            fill(positionX, minY, positionZ, positionX, maxY, positionZ, state);
        }

        private void disk(int centerX, int height, int centerZ, int radius, BlockState state) {
            for (int positionX = centerX - radius; positionX <= centerX + radius; positionX++) {
                for (int positionZ = centerZ - radius; positionZ <= centerZ + radius; positionZ++) {
                    if (Math.abs(positionX - centerX) + Math.abs(positionZ - centerZ) <= radius + 1) {
                        put(positionX, height, positionZ, state);
                    }
                }
            }
        }

        private BlockState axisLog(Direction.Axis axis, boolean stripped) {
            BlockState state = stripped && palette.log().is(NetherVegetation.DUSKROOT_LOG.get())
                    ? NetherVegetation.STRIPPED_DUSKROOT_LOG.get().defaultBlockState() : palette.log();
            return state.setValue(RotatedPillarBlock.AXIS, axis);
        }

        private void log(int positionX, int height, int positionZ, Direction.Axis axis, boolean stripped) {
            put(positionX, height, positionZ, axisLog(axis, stripped));
        }

        private BlockState stairs(Direction facing) {
            return palette.stair().setValue(StairBlock.FACING, facing).setValue(StairBlock.HALF, Half.BOTTOM)
                    .setValue(StairBlock.SHAPE, StairsShape.STRAIGHT).setValue(StairBlock.WATERLOGGED, false);
        }

        private BlockState slab(boolean upper) {
            return palette.slab().setValue(SlabBlock.TYPE, upper ? SlabType.TOP : SlabType.BOTTOM)
                    .setValue(SlabBlock.WATERLOGGED, false);
        }

        private void gate(int positionX, int height, int positionZ, boolean open) {
            put(positionX, height, positionZ, palette.gate().setValue(FenceGateBlock.FACING, Direction.SOUTH)
                    .setValue(FenceGateBlock.OPEN, open).setValue(FenceGateBlock.POWERED, false)
                    .setValue(FenceGateBlock.IN_WALL, false));
        }

        private void door(int positionX, int height, int positionZ) {
            BlockState state = palette.door().setValue(DoorBlock.FACING, Direction.SOUTH)
                    .setValue(DoorBlock.HINGE, DoorHingeSide.LEFT).setValue(DoorBlock.OPEN, false)
                    .setValue(DoorBlock.POWERED, false);
            put(positionX, height, positionZ, state.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
            put(positionX, height + 1, positionZ, state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        }

        private void bed(int positionX, int height, int footZ) {
            BlockState state = UpperSettlementContent.EMBER_WOOL_BED.get().defaultBlockState()
                    .setValue(BedBlock.FACING, Direction.NORTH).setValue(BedBlock.OCCUPIED, false);
            put(positionX, height, footZ, state.setValue(BedBlock.PART, BedPart.FOOT));
            put(positionX, height, footZ - 1, state.setValue(BedBlock.PART, BedPart.HEAD));
        }

        private void barrel(int positionX, int height, int positionZ) {
            put(positionX, height, positionZ, Blocks.BARREL.defaultBlockState()
                    .setValue(BarrelBlock.FACING, Direction.SOUTH).setValue(BarrelBlock.OPEN, false));
        }

        private void lantern(int positionX, int height, int positionZ) {
            put(positionX, height, positionZ, Blocks.LANTERN.defaultBlockState()
                    .setValue(LanternBlock.HANGING, true).setValue(LanternBlock.WATERLOGGED, false));
        }

        private void plant(int positionX, int positionZ) {
            put(positionX, -1, positionZ, palette.plantSoil());
            put(positionX, 0, positionZ, palette.plant());
        }

        private void wildCrop(int positionX, int positionZ) {
            put(positionX, -1, positionZ, palette.soil());
            put(positionX, 0, positionZ, palette.crop().wild().defaultBlockState());
        }

        private Map<BlockPos, BlockState> finish() {
            for (var entry : new ArrayList<>(placements.entrySet())) {
                if (!(entry.getValue().getBlock() instanceof FenceBlock)) continue;
                BlockPos position = entry.getKey();
                BlockState state = entry.getValue()
                        .setValue(FenceBlock.NORTH, connects(position.north()))
                        .setValue(FenceBlock.SOUTH, connects(position.south()))
                        .setValue(FenceBlock.WEST, connects(position.west()))
                        .setValue(FenceBlock.EAST, connects(position.east()));
                placements.put(position, state);
            }
            List<Map.Entry<BlockPos, BlockState>> ordered = new ArrayList<>(placements.entrySet());
            ordered.sort(Comparator.comparingInt((Map.Entry<BlockPos, BlockState> entry) -> placementOrder(entry.getValue()))
                    .thenComparingInt(entry -> entry.getKey().getY()));
            LinkedHashMap<BlockPos, BlockState> result = new LinkedHashMap<>();
            for (var entry : ordered) result.put(entry.getKey(), entry.getValue());
            return Collections.unmodifiableMap(result);
        }

        private boolean connects(BlockPos position) {
            BlockState state = placements.get(position);
            if (state == null || state.isAir()) return false;
            Block block = state.getBlock();
            return block instanceof FenceBlock || block instanceof FenceGateBlock
                    || !(block instanceof BushBlock || block instanceof DoorBlock || block instanceof BedBlock
                    || block instanceof LanternBlock || block instanceof LeavesBlock || block instanceof SlabBlock
                    || block instanceof StairBlock) && state.getFluidState().isEmpty();
        }

        private static int placementOrder(BlockState state) {
            if (state.isAir()) return 0;
            if (!state.getFluidState().isEmpty()) return 3;
            Block block = state.getBlock();
            if (block instanceof BushBlock || block instanceof DoorBlock || block instanceof BedBlock
                    || block instanceof LanternBlock || block instanceof FenceBlock || block instanceof FenceGateBlock) return 2;
            return 1;
        }
    }
}
