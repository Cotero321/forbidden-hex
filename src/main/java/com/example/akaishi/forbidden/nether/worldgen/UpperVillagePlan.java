package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.ecology.RemnantRoutine.Profession;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

/** Coordinates are local to the surveyed shaft and reflected with its exit direction. */
public final class UpperVillagePlan {
    public record House(int x, int z, Profession trade, int beds) {}
    public record Resident(BlockPos home, BlockPos work, BlockPos meeting, BlockPos refuge,
                           BlockPos bed, BlockPos sheepShelter, Profession trade) {}

    public static List<House> houses(NetherSettlementLayout.Plan plan) {
        var kind = plan.kind();
        boolean small = kind == NetherSettlementLayout.Kind.HAMLET;
        boolean town = kind == NetherSettlementLayout.Kind.MARKET_TOWN;
        boolean weaver = Math.floorMod(plan.passage().x() / 16 + plan.passage().z() / 16, 2) == 0;
        var houses = new ArrayList<House>();
        houses.add(new House(-16, -19, Profession.GROCER, 1));
        houses.add(new House(16, -19, Profession.ARTISAN, 1));
        houses.add(new House(-16, 3, Profession.HERDER, 1));
        houses.add(new House(16, 3, Profession.FARMER, small ? 1 : 2));
        houses.add(new House(0, -19, small && weaver ? Profession.WEAVER : Profession.COOK, 1));
        if (!small) {
            houses.add(new House(-16, 24, Profession.WEAVER, 1));
            houses.add(new House(16, 24, Profession.HERDER, 1));
        }
        if (town) {
            houses.add(new House(-33, -19, Profession.GROCER, 2));
            houses.add(new House(33, -19, Profession.ARTISAN, 1));
            houses.add(new House(-33, 24, Profession.FARMER, 2));
            houses.add(new House(33, 24, Profession.COOK, 1));
        }
        return List.copyOf(houses);
    }

    static BlockPos pos(NetherSettlementLayout.Plan plan, int x, int z) {
        var p = plan.passage();
        return new BlockPos(p.x()+x, plan.feet(), p.z()+z*p.exitSign());
    }

    public static List<Resident> residents(NetherSettlementLayout.Plan plan) {
        var slots = new ArrayList<Resident>();
        for (var h : houses(plan)) for (int i = 0; i < h.beds; i++) {
            int side = i == 0 ? -1 : 1;
            var work = i == 0 ? pos(plan,h.x+1,h.z+2) : pos(plan,h.x+2,h.z+3);
            if (h.trade == Profession.FARMER) work = h.x > 0 ? pos(plan,10,16+side) : pos(plan,-31,3+side);
            slots.add(new Resident(pos(plan,h.x+2*side,h.z+1), work,
                    pos(plan,h.x+side,h.z+7), pos(plan,h.x+2*side,h.z-2),
                    pos(plan,h.x+3*side,h.z-2), pos(plan,h.x,h.z-6), h.trade));
        }
        return List.copyOf(slots);
    }

    private UpperVillagePlan() {}
}
