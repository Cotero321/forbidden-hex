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

final class UpperVillageBuildings {
    private static final BlockState AIR = Blocks.CAVE_AIR.defaultBlockState();
    private static final BlockState BRICK = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();

    static void build(NetherSettlementLayout.Plan plan, NetherSettlementLayout.Builder b) {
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
