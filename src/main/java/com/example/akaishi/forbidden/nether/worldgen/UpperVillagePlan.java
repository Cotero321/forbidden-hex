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
        return pos(plan, x, 0, z);
    }

    static BlockPos pos(NetherSettlementLayout.Plan plan, int x, int height, int z) {
        var p = plan.passage();
        return new BlockPos(p.x()+x, plan.feet()+height, p.z()+z*p.exitSign());
    }

    static int courtyardHeight(NetherSettlementLayout.Plan plan) {
        if (plan.version() < 3) return 0;
        return plan.biome().equals("soullight_hollows") || plan.biome().equals("obsidian_tables") ? 1 : 0;
    }

    static int floorHeight(NetherSettlementLayout.Plan plan, House house) {
        if (plan.version() < 3) return 0;
        if (plan.biome().equals("cinder_hills")) return 0;
        return courtyardHeight(plan) + (plan.biome().equals("soullight_hollows")
                || house.trade() == Profession.ARTISAN || house.trade() == Profession.WEAVER
                || house.trade() == Profession.GROCER ? 1 : 0);
    }

    public static List<Resident> residents(NetherSettlementLayout.Plan plan) {
        if (plan.version() >= 3) return refinedResidents(plan);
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

    private static List<Resident> refinedResidents(NetherSettlementLayout.Plan plan) {
        var slots = new ArrayList<Resident>();
        for (var house : houses(plan)) for (int bedIndex = 0; bedIndex < house.beds(); bedIndex++) {
            int side = bedIndex == 0 ? -1 : 1;
            int floor = floorHeight(plan, house);
            var work = pos(plan, house.x() + 1, floor, house.z() + 2 + bedIndex);
            if (house.trade() == Profession.FARMER)
                work = house.x() > 0 ? pos(plan, 10, 16 + side) : pos(plan, -31, 3 + side);
            slots.add(new Resident(pos(plan, house.x() + 2 * side, floor, house.z() + 1), work,
                    pos(plan, house.x() + side, courtyardHeight(plan), house.z() + 6),
                    pos(plan, house.x() + 2 * side, floor, house.z() - 2),
                    pos(plan, house.x() + 3 * side, floor, house.z() - 2),
                    pos(plan, house.x(), floor, house.z() - 6), house.trade()));
        }
        return List.copyOf(slots);
    }

    private UpperVillagePlan() {}
}
