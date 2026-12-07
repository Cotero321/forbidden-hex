package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.ecology.RemnantRoutine.Profession;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent;
import com.example.akaishi.forbidden.nether.survival.UpperFarmContent.CropKind;
import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import com.example.akaishi.forbidden.nether.survival.UpperSettlementContent;
import com.example.akaishi.forbidden.nether.survival.UpperWeatherContent;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.SlabType;

final class UpperVillageBuildings {
    private static final BlockState AIR = Blocks.CAVE_AIR.defaultBlockState();
    private static final BlockState BRICK = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();

    static void buildRefined(NetherSettlementLayout.Plan plan, NetherSettlementLayout.Builder builder) {
        boolean hamlet = plan.kind() == NetherSettlementLayout.Kind.HAMLET;
        boolean town = plan.kind() == NetherSettlementLayout.Kind.MARKET_TOWN;
        int extent = town ? 35 : hamlet ? 20 : 24;
        builder.path(-extent, -11, extent, -11);
        builder.path(-extent, 11, extent, 11);
        builder.path(0, -11, 0, -8);
        for (int roadX : new int[]{-8, 8}) builder.path(roadX, -11, roadX, 11);
        if (!hamlet) {
            builder.path(-extent, 32, extent, 32);
            for (int roadX : new int[]{-24, 24}) {
                builder.path(roadX, 11, roadX, 32);
                builder.path(Math.min(roadX, 0), 11, Math.max(roadX, 0), 11);
            }
        }
        var localCrop = switch (plan.biome()) {
            case "soullight_hollows" -> CropKind.FRUIT;
            case "obsidian_tables" -> CropKind.PEPPER;
            case "duskroot_woodland" -> CropKind.BEAN;
            default -> CropKind.POTATO;
        };
        field(builder, -7, 16, CropKind.WHEAT, 7);
        field(builder, 7, 16, hamlet ? localCrop : CropKind.WHEAT, 2);
        builder.foundation(11, 11, 11, 19);
        builder.fill(11, 0, 11, 11, 2, 19, AIR);
        builder.put(10, 0, 16, Blocks.COMPOSTER.defaultBlockState());
        if (!hamlet) {
            field(builder, -7, 25, CropKind.BEAN, 5);
            field(builder, 7, 25, localCrop, 6);
        }
        if (town) {
            field(builder, -34, 3, CropKind.WHEAT, 6);
            field(builder, 34, 3, localCrop, 3);
            field(builder, -26, -3, CropKind.FRUIT, 4);
            field(builder, 26, -3, CropKind.PEPPER, 5);
            builder.path(-30, 3, -30, 11);
            builder.put(-31, 0, 3, Blocks.COMPOSTER.defaultBlockState());
            storage(builder, 0, 34);
        }
        for (var house : UpperVillagePlan.houses(plan)) refinedHouse(plan, builder, house);
        int guestZ = hamlet ? 16 : 24;
        guestRoom(builder, 0, guestZ, hamlet ? 1 : town ? 3 : 2);
        gableRoof(builder, 0, guestZ, 0, 3, 4, false, false);
        builder.path(0, guestZ + 4, 0, hamlet ? guestZ + 5 : 32);
        if (hamlet) builder.path(0, 11, 0, guestZ - 4);
        builder.foundation(-5, -32, 5, -26);
        builder.fill(-5, 0, -32, 5, 2, -26, AIR);
        builder.fill(-2, -1, -30, 2, -1, -30, BRICK);
        builder.put(-2, -1, -30, UpperFluidContent.SINKING_WATER.get().defaultFluidState().createLegacyBlock());
        for (int channel = 1; channel <= 3; channel++)
            builder.put(-2 + channel, -1, -30, UpperFluidContent.FLOWING.get()
                    .getFlowing(8 - 2 * channel, false).createLegacyBlock());
        builder.put(0, 0, -29, Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState());
        builder.path(-7, -31, -7, -11);
        builder.path(-7, -31, -4, -31);
        if (!hamlet) {
            builder.path(-7, -33, 7, -33);
            builder.path(7, -33, 7, -11);
            builder.put(0, 0, -30, Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState());
            builder.fill(-1, 0, -31, 1, 0, -31, Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState());
            marketStall(builder, 2, -36, Blocks.SMOKER);
            if (town) marketStall(builder, -4, -36, Blocks.SMITHING_TABLE);
        }
        builder.foundation(23, -25, 25, -23);
        builder.fill(24, 0, -24, 24, 2, -24, BRICK);
        builder.put(24, 3, -24, Blocks.LIGHTNING_ROD.defaultBlockState());
    }

    private static BlockState masonry(NetherSettlementLayout.Plan plan) {
        return switch (plan.biome()) {
            case "soullight_hollows" -> NetherTerrainBlocks.PALE_SOULSTONE.get().defaultBlockState();
            case "cinder_hills" -> NetherTerrainBlocks.CINDERSTONE.get().defaultBlockState();
            default -> BRICK;
        };
    }

    private static void refinedHouse(NetherSettlementLayout.Plan plan, NetherSettlementLayout.Builder builder,
                                     UpperVillagePlan.House house) {
        int centerX = house.x();
        int centerZ = house.z();
        int floor = UpperVillagePlan.floorHeight(plan, house);
        int court = UpperVillagePlan.courtyardHeight(plan);
        boolean lowStone = plan.biome().equals("cinder_hills");
        int eave = lowStone ? 3 : 4;
        var stone = masonry(plan);
        var wall = lowStone ? stone : builder.wood();
        builder.villagePlatform(centerX - 4, centerZ - 4, centerX + 4, centerZ + 4, floor, builder.wood());
        builder.fill(centerX - 4, floor, centerZ - 4, centerX + 4, floor + eave, centerZ + 4, AIR);
        for (int wallLevel = 0; wallLevel < eave; wallLevel++) {
            var course = wallLevel == 0 || plan.biome().equals("obsidian_tables") && wallLevel == 1 ? stone : wall;
            builder.fill(centerX - 4, floor + wallLevel, centerZ - 4, centerX + 4, floor + wallLevel, centerZ - 4, course);
            builder.fill(centerX - 4, floor + wallLevel, centerZ + 4, centerX + 4, floor + wallLevel, centerZ + 4, course);
            builder.fill(centerX - 4, floor + wallLevel, centerZ - 4, centerX - 4, floor + wallLevel, centerZ + 4, course);
            builder.fill(centerX + 4, floor + wallLevel, centerZ - 4, centerX + 4, floor + wallLevel, centerZ + 4, course);
        }
        for (int side : new int[]{-4, 4}) {
            builder.fill(centerX + side, floor + eave - 1, centerZ - 4, centerX + side, floor + eave - 1, centerZ + 4,
                    builder.log().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
            builder.fill(centerX - 4, floor + eave - 1, centerZ + side, centerX + 4, floor + eave - 1, centerZ + side,
                    builder.log().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
            for (int end : new int[]{-4, 4})
                builder.fill(centerX + side, floor, centerZ + end, centerX + side, floor + eave - 1, centerZ + end, builder.log());
            for (int jamb : new int[]{-2, 2})
                builder.fill(centerX + side, floor + 1, centerZ + jamb, centerX + side, floor + 2, centerZ + jamb, builder.log());
            builder.fill(centerX + side, floor + 1, centerZ - 1, centerX + side, floor + 2, centerZ + 1,
                    Blocks.GRAY_STAINED_GLASS.defaultBlockState());
        }
        for (int jamb : new int[]{-2, 2})
            builder.fill(centerX + jamb, floor, centerZ + 4, centerX + jamb, floor + 2, centerZ + 4, builder.log());
        builder.fill(centerX - 1, floor, centerZ + 4, centerX + 1, floor + 2, centerZ + 4, AIR);
        builder.fill(centerX - 1, floor + 3, centerZ + 4, centerX + 1, floor + 3, centerZ + 4,
                builder.log().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        int overhang = plan.biome().equals("duskroot_woodland") ? 6 : 5;
        if (house.trade() == Profession.FARMER) shedRoof(builder, centerX, centerZ, floor, eave, overhang);
        else gableRoof(builder, centerX, centerZ, floor, eave, overhang,
                house.trade() == Profession.WEAVER || house.trade() == Profession.ARTISAN,
                house.trade() == Profession.COOK && !lowStone);
        for (int bedIndex = 0; bedIndex < house.beds(); bedIndex++)
            raisedBed(builder, centerX + (bedIndex == 0 ? -3 : 3), floor, centerZ - 2);
        builder.put(centerX + 1, floor, centerZ - 3, Blocks.BARREL.defaultBlockState());
        builder.put(centerX + 2, floor, centerZ + 2, station(house.trade()));
        courtyard(plan, builder, house, floor, court, stone);
        switch (house.trade()) {
            case FARMER -> farmerYard(builder, centerX, centerZ, floor);
            case HERDER -> connectedPen(builder, centerX, centerZ, floor);
            case WEAVER -> dryingYard(builder, centerX, centerZ, court);
            case COOK -> cookYard(builder, centerX, centerZ, floor, court, stone);
            case ARTISAN -> workshop(builder, centerX, centerZ, floor);
            case GROCER -> shopfront(builder, centerX, centerZ, floor);
        }
        builder.put(centerX + 3, floor + 2, centerZ + 3,
                (plan.biome().equals("soullight_hollows") ? Blocks.SOUL_LANTERN : Blocks.LANTERN)
                        .defaultBlockState().setValue(LanternBlock.HANGING, true));
        builder.put(centerX + 3, floor + 3, centerZ + 3, builder.log());
    }

    private static void courtyard(NetherSettlementLayout.Plan plan, NetherSettlementLayout.Builder builder,
                                  UpperVillagePlan.House house, int floor, int court, BlockState stone) {
        int centerX = house.x();
        int centerZ = house.z();
        int width = plan.biome().equals("ashen_meadow") ? 5 : 4;
        builder.villagePlatform(centerX - width, centerZ + 5, centerX + width, centerZ + 7, court,
                plan.biome().equals("soullight_hollows") ? builder.wood() : stone);
        if (floor > court) builder.villageStair(centerX - 1, centerX + 1, court, centerZ + 5, Direction.NORTH);
        if (court > 0) builder.villageStair(centerX - 1, centerX + 1, 0, centerZ + 7, Direction.NORTH);
        if (plan.biome().equals("obsidian_tables")) {
            builder.fill(centerX + 4, court, centerZ + 5, centerX + 4, court + 1, centerZ + 7, stone);
            builder.fill(centerX + 4, court + 2, centerZ + 5, centerX + 4, court + 2, centerZ + 7,
                    Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState());
        }
        builder.path(centerX, centerZ + 8, centerX, centerZ + 8);
    }

    private static void shedRoof(NetherSettlementLayout.Builder builder, int centerX, int centerZ,
                                 int floor, int eave, int overhang) {
        for (int offset = -overhang; offset <= overhang; offset++) {
            int rise = (offset + overhang) / 2;
            int roofY = floor + eave + rise;
            if (Math.abs(offset) <= 4) {
                builder.fill(centerX + offset, floor + eave, centerZ - 4, centerX + offset, roofY - 1, centerZ - 4, builder.wood());
                builder.fill(centerX + offset, floor + eave, centerZ + 4, centerX + offset, roofY - 1, centerZ + 4, builder.wood());
                if (Math.abs(offset) == 4)
                    builder.fill(centerX + offset, floor + eave, centerZ - 4, centerX + offset, roofY - 1, centerZ + 4, builder.wood());
            }
            var roof = (offset + overhang) % 2 == 0
                    ? Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST)
                    : Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
            builder.fill(centerX + offset, roofY, centerZ - overhang, centerX + offset, roofY, centerZ + overhang, roof);
        }
    }

    private static void gableRoof(NetherSettlementLayout.Builder builder, int centerX, int centerZ,
                                  int floor, int eave, int overhang, boolean acrossZ, boolean steep) {
        for (int offset = -overhang; offset <= overhang; offset++) {
            int distance = overhang - Math.abs(offset);
            int rise = steep ? distance : distance / 2;
            int roofY = floor + eave + rise;
            if (Math.abs(offset) <= 4) for (int end : new int[]{-4, 4}) {
                int wallX = centerX + (acrossZ ? end : offset);
                int wallZ = centerZ + (acrossZ ? offset : end);
                builder.fill(wallX, floor + eave, wallZ, wallX, roofY - 1, wallZ, builder.wood());
            }
            if (Math.abs(offset) == 4) {
                if (acrossZ) builder.fill(centerX - 4, floor + eave, centerZ + offset, centerX + 4, roofY - 1, centerZ + offset, builder.wood());
                else builder.fill(centerX + offset, floor + eave, centerZ - 4, centerX + offset, roofY - 1, centerZ + 4, builder.wood());
            }
            var roof = Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,
                    offset == 0 && (steep || overhang % 2 == 0) ? SlabType.BOTTOM : SlabType.TOP);
            if (offset != 0 && (steep || distance % 2 == 0))
                roof = Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,
                        acrossZ ? offset < 0 ? Direction.SOUTH : Direction.NORTH : offset < 0 ? Direction.EAST : Direction.WEST);
            if (acrossZ) builder.fill(centerX - overhang, roofY, centerZ + offset, centerX + overhang, roofY, centerZ + offset, roof);
            else builder.fill(centerX + offset, roofY, centerZ - overhang, centerX + offset, roofY, centerZ + overhang, roof);
        }
    }

    private static void raisedBed(NetherSettlementLayout.Builder builder, int bedX, int floor, int headZ) {
        var state = UpperSettlementContent.EMBER_WOOL_BED.get().defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        builder.put(bedX, floor, headZ + 1, state.setValue(BedBlock.PART, BedPart.FOOT));
        builder.put(bedX, floor, headZ, state.setValue(BedBlock.PART, BedPart.HEAD));
    }

    private static void farmerYard(NetherSettlementLayout.Builder builder, int centerX, int centerZ, int floor) {
        builder.villagePlatform(centerX - 7, centerZ - 2, centerX - 5, centerZ + 4, floor, BRICK);
        builder.put(centerX - 5, floor, centerZ + 2, UpperWeatherContent.RAIN_CISTERN.get().defaultBlockState());
        builder.fill(centerX - 7, floor + 2, centerZ + 2, centerX - 5, floor + 2, centerZ + 2,
                UpperWeatherContent.STONE_GUTTER.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        builder.fill(centerX - 7, floor, centerZ + 2, centerX - 7, floor + 1, centerZ + 2, builder.log());
        builder.put(centerX - 6, floor + 1, centerZ + 2, builder.wood());
        builder.put(centerX - 6, floor, centerZ + 2, Blocks.CAULDRON.defaultBlockState());
        builder.put(centerX + 3, floor, centerZ - 3, Blocks.HAY_BLOCK.defaultBlockState());
    }

    private static void connectedPen(NetherSettlementLayout.Builder builder, int centerX, int centerZ, int floor) {
        builder.villagePlatform(centerX - 4, centerZ - 10, centerX + 4, centerZ - 5, floor,
                NetherTerrainBlocks.ASHEN_TURF.get().defaultBlockState());
        var fence = Blocks.CRIMSON_FENCE.defaultBlockState();
        var alongX = fence.setValue(FenceBlock.WEST, true).setValue(FenceBlock.EAST, true);
        var alongZ = fence.setValue(FenceBlock.NORTH, true).setValue(FenceBlock.SOUTH, true);
        builder.fill(centerX - 3, floor, centerZ - 10, centerX + 3, floor, centerZ - 10, alongX);
        for (int side : new int[]{-4, 4}) {
            builder.fill(centerX + side, floor, centerZ - 9, centerX + side, floor, centerZ - 5, alongZ);
            builder.put(centerX + side, floor, centerZ - 10, fence.setValue(FenceBlock.SOUTH, true)
                    .setValue(side < 0 ? FenceBlock.EAST : FenceBlock.WEST, true));
            builder.fill(centerX + side, floor, centerZ - 5, centerX + side, floor + 2, centerZ - 5, builder.log());
        }
        builder.fill(centerX - 1, floor, centerZ - 4, centerX + 1, floor + 2, centerZ - 4, AIR);
        builder.put(centerX, floor, centerZ - 4, Blocks.CRIMSON_FENCE_GATE.defaultBlockState()
                .setValue(FenceGateBlock.OPEN, true).setValue(FenceGateBlock.FACING, Direction.NORTH));
        builder.put(centerX + 4, floor, centerZ - 8, Blocks.CRIMSON_FENCE_GATE.defaultBlockState()
                .setValue(FenceGateBlock.FACING, Direction.EAST));
        builder.villagePlatform(centerX + 5, centerZ - 8, centerX + 6, centerZ - 8, 0, BRICK);
        if (floor > 0) builder.villageStair(centerX + 5, centerX + 5, 0, centerZ - 8, Direction.WEST);
        builder.fill(centerX - 4, floor + 3, centerZ - 7, centerX + 4, floor + 3, centerZ - 5,
                Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState());
        builder.fill(centerX - 4, floor + 2, centerZ - 5, centerX + 4, floor + 2, centerZ - 5,
                builder.log().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        builder.fill(centerX - 1, floor, centerZ - 5, centerX + 1, floor + 2, centerZ - 5, AIR);
        builder.put(centerX - 3, floor, centerZ - 8, Blocks.HAY_BLOCK.defaultBlockState());
        builder.put(centerX + 3, floor, centerZ - 8, Blocks.CAULDRON.defaultBlockState());
    }

    private static void dryingYard(NetherSettlementLayout.Builder builder, int centerX, int centerZ, int court) {
        for (int rackX : new int[]{-4, -2})
            builder.fill(centerX + rackX, court, centerZ + 6, centerX + rackX, court + 3, centerZ + 6, builder.log());
        builder.fill(centerX - 4, court + 3, centerZ + 6, centerX - 2, court + 3, centerZ + 6,
                builder.log().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        builder.fill(centerX - 3, court + 1, centerZ + 6, centerX - 3, court + 2, centerZ + 6,
                UpperFarmContent.EMBER_WOOL.get().defaultBlockState());
        builder.put(centerX + 3, court, centerZ + 6, Blocks.CAULDRON.defaultBlockState());
    }

    private static void cookYard(NetherSettlementLayout.Builder builder, int centerX, int centerZ,
                                 int floor, int court, BlockState stone) {
        builder.foundation(centerX + 2, centerZ - 5, centerX + 4, centerZ - 3);
        builder.fill(centerX + 2, -1, centerZ - 5, centerX + 4, floor - 1, centerZ - 3, stone);
        builder.fill(centerX + 2, floor, centerZ - 5, centerX + 4, floor + 8, centerZ - 3, stone);
        builder.fill(centerX + 3, floor + 1, centerZ - 4, centerX + 3, floor + 10, centerZ - 4, AIR);
        builder.put(centerX + 3, floor, centerZ - 4, Blocks.CAMPFIRE.defaultBlockState());
        for (int chimneyX = 2; chimneyX <= 4; chimneyX++) for (int chimneyZ = -5; chimneyZ <= -3; chimneyZ++)
            if (chimneyX != 3 || chimneyZ != -4)
                builder.put(centerX + chimneyX, floor + 9, centerZ + chimneyZ, Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState());
        builder.put(centerX + 3, court, centerZ + 6, Blocks.BARREL.defaultBlockState());
        builder.put(centerX + 2, court, centerZ + 6, Blocks.CRAFTING_TABLE.defaultBlockState());
    }

    private static void workshop(NetherSettlementLayout.Builder builder, int centerX, int centerZ, int floor) {
        builder.villagePlatform(centerX + 5, centerZ - 1, centerX + 6, centerZ + 5, floor, BRICK);
        builder.fill(centerX + 4, floor, centerZ, centerX + 4, floor + 2, centerZ + 3, AIR);
        for (int end : new int[]{-1, 5})
            builder.fill(centerX + 6, floor, centerZ + end, centerX + 6, floor + 3, centerZ + end, builder.log());
        builder.fill(centerX + 4, floor + 4, centerZ - 1, centerX + 6, floor + 4, centerZ + 5,
                Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState());
        builder.fill(centerX + 6, floor + 3, centerZ - 1, centerX + 6, floor + 3, centerZ + 5,
                builder.log().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
        builder.put(centerX + 5, floor, centerZ + 2, Blocks.ANVIL.defaultBlockState());
        builder.put(centerX + 5, floor, centerZ, Blocks.SMITHING_TABLE.defaultBlockState());
    }

    private static void shopfront(NetherSettlementLayout.Builder builder, int centerX, int centerZ, int floor) {
        builder.fill(centerX - 3, floor + 1, centerZ + 4, centerX - 2, floor + 2, centerZ + 4, AIR);
        builder.fill(centerX - 3, floor, centerZ + 4, centerX - 2, floor, centerZ + 4, Blocks.BARREL.defaultBlockState());
        builder.villagePlatform(centerX - 6, centerZ - 3, centerX - 5, centerZ + 4, floor, BRICK);
        for (int end : new int[]{-3, 4})
            builder.fill(centerX - 6, floor, centerZ + end, centerX - 6, floor + 3, centerZ + end, builder.log());
        builder.fill(centerX - 6, floor + 3, centerZ - 3, centerX - 6, floor + 3, centerZ + 4,
                builder.log().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
        builder.fill(centerX - 6, floor + 4, centerZ - 3, centerX - 4, floor + 4, centerZ + 4,
                Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState());
        builder.fill(centerX - 5, floor, centerZ - 2, centerX - 5, floor, centerZ + 1, Blocks.BARREL.defaultBlockState());
        builder.fill(centerX - 4, floor + 3, centerZ + 5, centerX + 4, floor + 3, centerZ + 5,
                builder.log().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        for (int postX : new int[]{-4, 4})
            builder.fill(centerX + postX, floor, centerZ + 5, centerX + postX, floor + 2, centerZ + 5, builder.log());
    }

    static void buildLegacy(NetherSettlementLayout.Plan plan, NetherSettlementLayout.Builder b) {
        boolean hamlet = plan.kind() == NetherSettlementLayout.Kind.HAMLET;
        boolean town = plan.kind() == NetherSettlementLayout.Kind.MARKET_TOWN;
        int extent = town ? 35 : 20;
        b.path(-extent,-11,extent,-11);
        b.path(-extent,11,extent,11);
        b.path(0,-11,0,-8);
        for (int x : new int[]{-8,8}) b.path(x,-11,x,11);
        if (!hamlet) {
            b.path(-extent,32,extent,32);
            for (int x : new int[]{-24,24}) {
                b.path(x,11,x,32);
                b.path(Math.min(x,0),11,Math.max(x,0),11);
            }
        }
        for (var h : UpperVillagePlan.houses(plan)) {
            house(b,h);
            if (h.trade() == Profession.HERDER) pen(b,h.x(),h.z());
            b.path(h.x(),h.z()+5,h.x(),h.z()+8);
        }
        var local = switch (plan.biome()) {
            case "soullight_hollows" -> CropKind.FRUIT;
            case "obsidian_tables" -> CropKind.PEPPER;
            case "duskroot_woodland" -> CropKind.BEAN;
            default -> CropKind.POTATO;
        };
        field(b, -7, 16, CropKind.WHEAT, 7);
        field(b, 7, 16, hamlet ? local : CropKind.WHEAT, 2);
        b.foundation(11,11,11,19);
        b.fill(11,0,11,11,2,19,AIR);
        b.put(10,0,16,Blocks.COMPOSTER.defaultBlockState());
        if (!hamlet) {
            field(b,-7,25,CropKind.BEAN,5);
            field(b,7,25,local,6);
        }
        if (town) {
            field(b,-34,3,CropKind.WHEAT,6);
            field(b,34,3,local,3);
            field(b,-26,-3,CropKind.FRUIT,4);
            field(b,26,-3,CropKind.PEPPER,5);
            b.path(-30,3,-30,11);
            b.put(-31,0,3,Blocks.COMPOSTER.defaultBlockState());
            storage(b,0,34);
        }
        // Roofed guest room has its own front door and no resident bed claim.
        int guestZ = hamlet ? 16 : 24;
        guestRoom(b,0,guestZ,hamlet ? 1 : town ? 3 : 2);
        b.path(0,guestZ+4,0,hamlet ? guestZ+5 : 32);
        if (hamlet) b.path(0,11,0,guestZ-4);
        // A planted village has a separate, bounded public spring and a short gravity-fed channel.
        b.foundation(-5,-32,5,-26);
        b.fill(-5,0,-32,5,2,-26,AIR);
        b.fill(-2,-1,-30,2,-1,-30,BRICK);
        b.put(-2,-1,-30,UpperFluidContent.SINKING_WATER.get().defaultFluidState().createLegacyBlock());
        for (int n=1;n<=3;n++) b.put(-2+n,-1,-30,UpperFluidContent.FLOWING.get()
                .getFlowing(8-2*n,false).createLegacyBlock());
        b.put(0,0,-29,Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState());
        b.path(-7,-31,-7,-11);
        b.path(-7,-31,-4,-31);
        if (!hamlet) {
            b.path(-7,-33,7,-33);
            b.path(7,-33,7,-11);
            b.put(0,0,-30,Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState());
            b.fill(-1,0,-31,1,0,-31,Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState());
            marketStall(b,4,-33,Blocks.SMOKER);
            if (town) marketStall(b,-4,-26,Blocks.SMITHING_TABLE);
        }
        b.foundation(23,-25,25,-23);
        b.fill(24,0,-24,24,2,-24,BRICK);
        b.put(24,3,-24,Blocks.LIGHTNING_ROD.defaultBlockState());
    }

    private static void house(NetherSettlementLayout.Builder b, UpperVillagePlan.House h) {
        int x = h.x(), z = h.z();
        int depth = h.trade() == Profession.HERDER || h.trade() == Profession.WEAVER ? 5 : 4;
        b.foundation(x-4,z-depth,x+4,z+4);
        b.fill(x-4,0,z-depth,x+4,4,z+4,AIR);
        b.fill(x-3,-1,z-depth+1,x+3,-1,z+3,b.wood());
        for (int y=0;y<4;y++) {
            var wall = y == 0 || h.trade() == Profession.ARTISAN ? BRICK : b.wood();
            b.fill(x-4,y,z-depth,x+4,y,z-depth,wall);
            b.fill(x-4,y,z+4,x+4,y,z+4,wall);
            b.fill(x-4,y,z-depth,x-4,y,z+4,wall);
            b.fill(x+4,y,z-depth,x+4,y,z+4,wall);
        }
        for (int dx:new int[]{-4,4}) {
            for (int dz:new int[]{-depth,4}) b.fill(x+dx,0,z+dz,x+dx,3,z+dz,b.log());
            b.fill(x+dx,2,z-2,x+dx,2,z+1,Blocks.GRAY_STAINED_GLASS.defaultBlockState());
        }
        for (int dx=-5;dx<=5;dx++) {
            int y = h.trade() == Profession.FARMER ? 4+(dx+5)/3
                    : 4+(5-Math.abs(dx))/(h.trade()==Profession.COOK ? 1 : 2);
            if (Math.abs(dx)<=4) {
                b.fill(x+dx,4,z-depth,x+dx,y,z-depth,b.wood());
                b.fill(x+dx,4,z+4,x+dx,y,z+4,b.wood());
            }
            b.fill(x+dx,y,z-depth-1,x+dx,y,z+5,BRICK);
        }
        b.fill(x,0,z+4,x,2,z+4,AIR);
        for(int i=0;i<h.beds();i++) bed(b,x+(i==0?-3:3),z-2);
        b.put(x+1,0,z-3,Blocks.BARREL.defaultBlockState());
        b.put(x+2,0,z+2,station(h.trade()));
        b.put(x-2,3,z+3,Blocks.SHROOMLIGHT.defaultBlockState());
        switch (h.trade()) {
            case FARMER -> {
                b.fill(x-4,0,z+1,x-4,2,z+1,AIR);
                b.put(x-5,0,z+2,UpperWeatherContent.RAIN_CISTERN.get().defaultBlockState());
                b.fill(x-6,3,z+2,x-5,3,z+2,UpperWeatherContent.STONE_GUTTER.get().defaultBlockState());
                b.put(x+2,1,z-3,Blocks.HAY_BLOCK.defaultBlockState());
            }
            case HERDER -> {
                b.fill(x,0,z-depth,x,2,z-depth,AIR);
                b.put(x,0,z-depth,Blocks.CRIMSON_FENCE_GATE.defaultBlockState());
                b.put(x+3,0,z+3,Blocks.CAULDRON.defaultBlockState());
            }
            case GROCER -> {
                b.fill(x-3,1,z+4,x-1,2,z+4,AIR);
                b.fill(x-3,0,z+4,x-1,0,z+4,Blocks.BARREL.defaultBlockState());
                b.fill(x-3,3,z+5,x+3,3,z+6,b.wood());
            }
            case ARTISAN, COOK -> {
                b.fill(x+3,0,z-3,x+3,h.trade()==Profession.COOK ? 8 : 6,z-3,BRICK);
                b.put(x+2,0,z-3,Blocks.FURNACE.defaultBlockState().setValue(FurnaceBlock.FACING,Direction.WEST));
                b.fill(x+1,1,z+4,x+3,2,z+4,AIR);
                if (h.trade()==Profession.ARTISAN) b.put(x+3,0,z+5,Blocks.ANVIL.defaultBlockState());
                else b.fill(x+1,0,z+5,x+3,0,z+5,Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState());
            }
            case WEAVER -> {
                b.fill(x+1,2,z+4,x+3,2,z+4,UpperFarmContent.EMBER_WOOL.get().defaultBlockState());
                b.fill(x-3,2,z-depth+1,x-1,2,z-depth+1,b.wood());
                b.put(x-2,3,z-depth+1,UpperFarmContent.EMBER_WOOL.get().defaultBlockState());
            }
        }
    }

    private static BlockState station(Profession trade) {
        return switch(trade) {
            case GROCER, HERDER -> Blocks.BARREL.defaultBlockState();
            case ARTISAN -> Blocks.CRAFTING_TABLE.defaultBlockState();
            case FARMER -> Blocks.COMPOSTER.defaultBlockState();
            case COOK -> Blocks.SMOKER.defaultBlockState();
            case WEAVER -> Blocks.LOOM.defaultBlockState();
        };
    }

    private static void bed(NetherSettlementLayout.Builder b,int x,int headZ) {
        var state = UpperSettlementContent.EMBER_WOOL_BED.get().defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH);
        b.put(x,0,headZ+1,state.setValue(BedBlock.PART,BedPart.FOOT));
        b.put(x,0,headZ,state.setValue(BedBlock.PART,BedPart.HEAD));
    }

    private static void pen(NetherSettlementLayout.Builder b,int x,int z) {
        b.foundation(x-4,z-12,x+4,z-6);
        b.fill(x-4,-1,z-12,x+4,-1,z-6,NetherTerrainBlocks.ASHEN_TURF.get().defaultBlockState());
        b.fill(x-4,0,z-12,x+4,2,z-6,AIR);
        var fence = Blocks.CRIMSON_FENCE.defaultBlockState();
        var alongX = fence.setValue(FenceBlock.WEST,true).setValue(FenceBlock.EAST,true);
        var alongZ = fence.setValue(FenceBlock.NORTH,true).setValue(FenceBlock.SOUTH,true);
        b.fill(x-3,0,z-12,x+3,0,z-12,alongX);
        for (int side:new int[]{-4,4}) {
            b.fill(x+side,0,z-11,x+side,0,z-6,alongZ);
            b.put(x+side,0,z-12,fence.setValue(FenceBlock.SOUTH,true)
                    .setValue(side < 0 ? FenceBlock.EAST : FenceBlock.WEST,true));
        }
        b.put(x,0,z-12,Blocks.CRIMSON_FENCE_GATE.defaultBlockState());
        b.fill(x-4,3,z-8,x+4,3,z-6,b.wood());
        b.put(x-3,0,z-7,Blocks.HAY_BLOCK.defaultBlockState());
    }

    private static void field(NetherSettlementLayout.Builder b,int x,int z,CropKind crop,int age) {
        b.foundation(x-3,z-3,x+3,z+3);
        b.fill(x-3,0,z-3,x+3,2,z+3,AIR);
        var soil = UpperFarmContent.FARMLAND.get().defaultBlockState().setValue(FarmBlock.MOISTURE,7);
        for (int dx=-2;dx<=2;dx++) for(int dz=-2;dz<=2;dz++) {
            if (dx==0 && dz==0) b.put(x,-1,z,UpperFluidContent.SINKING_WATER.get().defaultFluidState().createLegacyBlock());
            else {
                b.put(x+dx,-1,z+dz,soil);
                b.put(x+dx,0,z+dz,crop.crop().getStateForAge(age));
            }
        }
    }

    private static void guestRoom(NetherSettlementLayout.Builder b,int x,int z,int beds) {
        b.foundation(x-3,z-3,x+3,z+3);
        b.fill(x-3,0,z-3,x+3,3,z+3,AIR);
        for(int side:new int[]{-3,3}) {
            b.fill(x+side,0,z-3,x+side,2,z+3,b.wood());
            b.fill(x-3,0,z+side,x+3,2,z+side,b.wood());
            b.fill(x,0,z+side,x,1,z+side,AIR);
        }
        b.fill(x-3,3,z-3,x+3,3,z+3,BRICK);
        b.put(x,2,z-2,Blocks.SHROOMLIGHT.defaultBlockState());
        for(int i=0;i<beds;i++) bed(b,x+(i==0?-2:i==1?2:0),z-1);
    }

    private static void storage(NetherSettlementLayout.Builder b,int x,int z) {
        b.foundation(x-4,z,x+4,z+6);
        b.fill(x-4,0,z,x+4,4,z+6,AIR);
        for(int dx:new int[]{-4,4}) for(int dz:new int[]{0,6})
            b.fill(x+dx,0,z+dz,x+dx,3,z+dz,b.log());
        b.fill(x-4,4,z,x+4,4,z+6,BRICK);
        b.fill(x-3,0,z+4,x-1,1,z+5,Blocks.HAY_BLOCK.defaultBlockState());
        b.fill(x+1,0,z+4,x+3,0,z+5,Blocks.BARREL.defaultBlockState());
    }

    private static void marketStall(NetherSettlementLayout.Builder b,int x,int z,Block counter) {
        b.foundation(x-2,z-2,x+2,z+1);
        b.fill(x-2,0,z-2,x+2,3,z+1,AIR);
        for (int side : new int[]{-2,2}) b.fill(x+side,0,z-2,x+side,2,z-2,b.log());
        b.fill(x-2,3,z-2,x+2,3,z+1,b.wood());
        b.fill(x-1,0,z-1,x+1,0,z-1,Blocks.BARREL.defaultBlockState());
        b.put(x,0,z-1,counter.defaultBlockState());
    }
}
