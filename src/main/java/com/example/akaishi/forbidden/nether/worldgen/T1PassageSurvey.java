package com.example.akaishi.forbidden.nether.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.NoiseColumn;

import java.util.HashMap;
import java.util.Map;

/** G09 checks the complete write program and its one-block fluid shell before registering any piece. */
public final class T1PassageSurvey {
    public enum Status { ACCEPTED, BASE_REJECTED, NO_NATURAL_EXIT, FULL_FOOTPRINT_FLUID, BUDGET, PALACE_CONFLICT, PROTECTED_STRUCTURE }
    public record Result(Status status, T1PassageLayout.Plan plan, int columns, String detail) { }
    private T1PassageSurvey() { }

    public static Result survey(NetherLandmarkPlanner.PassageCandidate candidate, NetherSiteSampler.Columns source,
                                NetherLandmarkPlanner planner) {
        Memo memo=new Memo(source);
        try {
            if(Math.abs(candidate.x())>NetherLandmarkPlanner.WORLD_LIMIT-64L||Math.abs(candidate.z())>NetherLandmarkPlanner.WORLD_LIMIT-64L)
                return new Result(Status.BASE_REJECTED,null,0,"full footprint world edge");
            var base=new NetherSiteSampler(memo::at).passage(candidate);
            if(base.status()!=NetherSiteSampler.Status.GEOMETRY_CANDIDATE)return new Result(Status.BASE_REJECTED,null,memo.size(),base.status().name());
            int x=(int)base.shaftX(),z=(int)base.shaftZ(),upper=base.upperFeet(),lower=base.lowerFeet();
            // Surface porch must finish flush with naturally supported three-wide open terrain.
            boolean fluid=false;
            for(int extra=0;extra<=candidate.horizontalBudget();extra+=8)for(int sign:new int[]{1,-1}) {
                if(!naturalExit(memo,x,z-sign*9,upper,true))continue;
                int ez=z+sign*(8+extra);
                if(!naturalExit(memo,x,ez,lower,false))continue;
                var plan=new T1PassageLayout.Plan(x,z,lower,upper,sign,extra);
                var layout=new T1PassageLayout(plan);var box=layout.box();
                var area=new NetherLandmarkPlanner.Area(box.minX()-1L,box.minZ()-1L,box.maxX()+2L,box.maxZ()+2L);
                if(planner.nearbyPalaces(x,z).stream().anyMatch(p->p.status()==NetherLandmarkPlanner.Status.PENDING_TERRAIN&&area.overlaps(p.reservation())))
                    return new Result(Status.PALACE_CONFLICT,null,memo.size(),"full footprint reservation");
                // Protect every write including liner/rail/roof, plus all six touching neighboring positions.
                boolean dry=true;
                outer: for(var pos:layout.blocks().keySet()) {
                    if(!memo.at(pos.getX(),pos.getZ()).getBlock(pos.getY()).getFluidState().isEmpty()){dry=false;break;}
                    for(Direction dir:Direction.values()) {var n=pos.relative(dir);
                        if(!memo.at(n.getX(),n.getZ()).getBlock(n.getY()).getFluidState().isEmpty()){dry=false;break outer;}
                    }
                }
                if(dry)return new Result(Status.ACCEPTED,plan,memo.size(),candidate.id());
                fluid=true;
            }
            return new Result(fluid?Status.FULL_FOOTPRINT_FLUID:Status.NO_NATURAL_EXIT,null,memo.size(),"lower egress/full liner");
        } catch(Budget exhausted){return new Result(Status.BUDGET,null,memo.size(),"512 columns");}
    }
    private static boolean naturalExit(Memo memo,int x,int z,int feet,boolean surface) {
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++) {
            var c=memo.at(x+dx,z+dz);var floor=c.getBlock(feet-1);
            if(floor.isAir()||!floor.getFluidState().isEmpty())return false;
            for(int y=feet;y<=feet+2;y++)if(!c.getBlock(y).isAir()||!c.getBlock(y).getFluidState().isEmpty())return false;
            if(surface)for(int y=feet+3;y<256;y++)if(!c.getBlock(y).isAir())return false;
        }
        return true;
    }
    private static final class Memo {
        private final NetherSiteSampler.Columns source;
        private final Map<Long,NoiseColumn> columns=new HashMap<>();
        Memo(NetherSiteSampler.Columns source){this.source=source;}
        NoiseColumn at(int x,int z){long k=((long)x<<32)^(z&0xffffffffL);var c=columns.get(k);if(c!=null)return c;
            if(columns.size()>=NetherSiteSampler.MAX_COLUMNS)throw new Budget();c=source.at(x,z);columns.put(k,c);return c;}
        int size(){return columns.size();}
    }
    private static final class Budget extends RuntimeException { }
}
