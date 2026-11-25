package com.example.akaishi.forbidden.magic.rework;

import java.util.HashSet;
import java.util.Set;

import static com.example.akaishi.forbidden.magic.rework.ReworkEffectPlan.Mode;
import static com.example.akaishi.forbidden.magic.rework.ReworkEffectPlan.Unit;

/** Exact numeric-contract checks only; no world, resistance, payment or actual status execution. */
public final class ReworkEffectPlanSelfCheck {
    private ReworkEffectPlanSelfCheck() {}
    public static void run() {
        Set<Unit> units=new HashSet<>(); int effects=0;
        for(var word:ReworkWordCatalog.all()) if(word.effect()) {
            var result=normal(word.label(),"1",false,word.label().equals("感")?4:1);
            check(result.effect()==word && !result.worldExecutable(),"Canonical identity/world boundary");
            check(result.nominalBudget().equals(ExactValue.decimal(word.base())),"Base amount "+word.label());
            check(result.usableRatio().equals(ExactValue.ONE),"Base effect unexpectedly hard-capped "+word.label());
            check(result.ledgerBudget().signum()>0,"Missing ledger quantity "+word.label());
            check(result.durationCostFactor().equals(ExactValue.ONE),"Unextended effect charged duration "+word.label());
            units.add(result.unit()); effects++;
        }
        check(effects==23 && units.contains(Unit.INTERCEPT_IP) && units.contains(Unit.TARGET_TICKS),"23 routes/unit coverage");
        var strike=normal("击","1.245",false,1);
        equal(strike.nominalBudget(),"7.47","Strike G2 once");
        check(strike.baseDurationTicks()==0 && !strike.sustainEffective(),"Instant strike cannot gain sustain");
        var heal=normal("愈","1.54",false,1);
        equal(heal.ledgerBudget(),"7.7","Heal HP not damage units");
        check(heal.unit()==Unit.HEAL_HP,"Heal typed unit");
        var ward=normal("护","1.245",true,1);
        equal(ward.ledgerBudget(),"12.45","Sustain cannot refill capacity");
        check(ward.baseDurationTicks()==80 && ward.finalDurationTicks()==160 && ward.sustainEffective(),"Ward sustain window");
        check(ward.durationCostFactor().equals(SpellReworkMath.costSqrt(ExactValue.of(2))),"Ward sqrt2 duration price");
        var erode=normal("蚀","1.54",true,1);
        check(erode.finalDurationTicks()==160 && erode.durationCostFactor().equals(ExactValue.ONE),"Erode spreads fixedB, no duration multiplier");
        equal(erode.ledgerBudget(),"12.32","Erode sustain does not repeat damage");

        var ordinaryBind=normal("缚","1",false,1);
        check(ordinaryBind.baseDurationTicks()==40 && ordinaryBind.finalDurationTicks()==40,"Bind base40");
        equal(ordinaryBind.parameters().get("planned_strength_ratio"),".45","Bind base45percent");
        var partialBind=normal("缚","1.54",false,1);
        check(partialBind.baseDurationTicks()==61,"Bind floors lifetime before100");
        equal(partialBind.parameters().get("planned_strength_ratio"),".45","Incomplete tick cannot raise bind strength early");
        equal(partialBind.parameters().get("planned_strength_ratio").multiply(partialBind.finalDurationTicks()),"27.45","Bind full-tick allocation");
        equal(partialBind.parameters().get("planned_unallocated_ratio_ticks"),".27","Bind fractional tick remainder is discarded");
        equal(partialBind.usableBudget(),"27.72","Remainder remains in purchased budget until discard");
        equal(partialBind.usableRatio(),"1","Discarded tick remainder never becomes hard-cap discount");
        var partialBindSustain=normal("缚","1.54",true,1);
        check(partialBindSustain.parameters().get("planned_strength_ratio").compareTo(v(".45"))<=0,"Sustain must not increase bind intensity");
        var grownBind=normal("缚","3",false,1);
        check(grownBind.baseDurationTicks()==100,"Bind grows duration first");
        equal(grownBind.parameters().get("planned_strength_ratio"),".54","Bind strength after100");
        var cappedBind=normal("缚","5",false,1);
        equal(cappedBind.usableBudget(),"65","Bind hard cap integral");
        check(cappedBind.usableRatio().equals(ExactValue.of(13,18)),"Bind cap discount");
        var c1=field("缚","1.54",false,1,40);
        var c4=field("缚","1.54",false,4,40);
        equal(c1.nominalBudget(),"27.72","Field nominal control");equal(c1.usableBudget(),"26","C1 finite control limit");
        equal(c4.usableBudget(),"27.72","Purchased C4 not repriced for future empty targets");
        check(c1.usableRatio().equals(ExactValue.of(650,693)),"Exact C1 bind ratio");
        var extendedField=field("缚","1.54",true,1,40);
        check(extendedField.finalDurationTicks()==80 && extendedField.sustainEffective(),"Field extension");
        check(extendedField.durationCostFactor().equals(ExactValue.ONE),"Fixed field window hasD1");
        var flowBind=flow("缚","2",true,1,6);
        equal(flowBind.nominalBudget(),"216","Flow completeM nominal");
        equal(flowBind.usableBudget(),"78","Flow cap across whole120tick, not six new sessions");

        var push=flow("斥","1",true,1,6);
        equal(push.nominalBudget(),"18","Flow displacement six packages");equal(push.usableBudget(),"4","Whole session4blocks");
        check(push.usableRatio().equals(ExactValue.of(2,9)),"Whole-session denominator");
        var pushC4=flow("斥","1",true,4,6);
        equal(pushC4.usableBudget(),"16","Purchased capacity, not per package cap");
        var shift=normal("折","2",false,1);
        equal(shift.nominalBudget(),"10","Shift nominal");equal(shift.usableBudget(),"8","Shift8limit");equal(shift.usableRatio(),".8","Shift K discount");

        var pressure=normal("压","1",false,1);
        check(pressure.components().size()==2 && pressure.unit()==Unit.CONTROL_POINTS,"Pressure component units");
        equal(pressure.components().get(0).usable(),"1","Pressure downward block");
        equal(pressure.components().get(1).usable(),"5","Pressure slow ratio*ticks");
        check(pressure.baseDurationTicks()==20,"Pressure base slow window");
        var hugePressure=normal("压","10",false,1);
        equal(hugePressure.components().get(0).usable(),"1.5","Pressure down cap");
        equal(hugePressure.components().get(1).usable(),"21","Pressure slow cap .35*60");
        equal(hugePressure.usableRatio(),".285","Pressure independent equal-price component ratios");
        equal(hugePressure.usableBudget(),"22.8","Pressure explicit inverse control-point conversion");
        rejects(()->field("压","1",false,1,40),"Pressure field missing executor contract");

        var weaken=normal("削","2",false,1);
        check(weaken.baseDurationTicks()==120,"Weaken grows lifetime before magnitude");
        equal(weaken.parameters().get("planned_armor_points_per_target"),"4","Weaken constant4points until120");
        var partialWeaken=normal("削","1.54",false,1);
        check(partialWeaken.baseDurationTicks()==92,"Weaken floors lifetime before120");
        equal(partialWeaken.parameters().get("planned_armor_points_per_target"),"4","Incomplete tick cannot raise armor reduction early");
        equal(partialWeaken.parameters().get("planned_armor_points_per_target").multiply(partialWeaken.finalDurationTicks()),"368","Weaken full-tick allocation");
        equal(partialWeaken.parameters().get("planned_unallocated_armor_point_ticks"),"1.6","Weaken fractional tick remainder");
        equal(partialWeaken.usableBudget(),"369.6","Weaken retains purchased remainder until discard");
        equal(partialWeaken.usableRatio(),"1","Weaken fractional tick does not reprice");
        var partialWeakenSustain=normal("削","1.54",true,1);
        check(partialWeakenSustain.parameters().get("planned_armor_points_per_target").compareTo(ExactValue.of(4))<=0,"Sustain must not raise armor intensity");
        var strongWeaken=normal("削","3",false,1);
        equal(strongWeaken.parameters().get("planned_armor_points_per_target"),"6","Weaken intensity after120");
        equal(strongWeaken.usableRatio(),"1","Unknown target armor never pre-discounts");

        var mark=normal("标","1.245",false,1);
        check(mark.baseDurationTicks()==249,"Exact integer lifetime boundary249");
        var markSustain=normal("标","1.245",true,1);
        equal(markSustain.ledgerBudget(),"400","Mark final ledger tracks paid sustain lifetime");
        equal(markSustain.usableBudget(),"249","Mark growth budget separate from sustain");
        equal(markSustain.usableRatio(),"1","Sustain must not make R exceed1");
        check(markSustain.durationCostFactor().equals(SpellReworkMath.costSqrt(ExactValue.of(400,249))),"Mark own400cap durationprice");
        var maxMark=normal("标","3",true,1);
        check(!maxMark.sustainEffective() && maxMark.finalDurationTicks()==400,"Saturated mark cannot brush N with sustain");
        check(maxMark.usableRatio().equals(ExactValue.of(2,3)),"Mark known lifetime cap discount");
        var decoy=normal("影","4",false,1);equal(decoy.usableBudget(),"200","One decoy200cap");
        var conceal=normal("隐","2",true,1);
        check(conceal.baseDurationTicks()==160 && conceal.finalDurationTicks()==200,"Conceal own200cap");
        var sense=normal("感","1",true,4);
        equal(sense.nominalBudget(),"240","Sense base target*ticks");
        equal(sense.ledgerBudget(),"480","Sense sustain pays actual four-target120 lifetime");
        check(sense.finalDurationTicks()==120 && sense.durationCostFactor().equals(SpellReworkMath.costSqrt(ExactValue.of(2))),"Sense D follows lifetime");
        var senseCap=normal("感","4",false,4);
        equal(senseCap.usableBudget(),"480","Sense cannot borrow unpurchased eight-target capacity");
        var boughtEight=normal("感","4",false,8);equal(boughtEight.usableBudget(),"960","Explicit eight-target capacity");

        var reflect=normal("反","1.1205",false,1);
        equal(reflect.ledgerBudget(),"6.723","Reflect pool includes quick output reduction once");
        equal(reflect.components().get(1).usable(),"2.241","Reflect counter same snapshot");
        var cappedReflect=normal("反","3",true,1);
        equal(cappedReflect.ledgerBudget(),"18","Reflect mitigation pool grows");
        equal(cappedReflect.components().get(1).usable(),"4","Reflect counter hard cap");
        check(cappedReflect.usableRatio().equals(ExactValue.of(11,12)),"Reflect75/25 price attribution");
        check(!cappedReflect.sustainEffective() && cappedReflect.finalDurationTicks()==20,"Reflect safety30 is not hidden duration growth");
        var siphon=normal("汲","2",false,1);
        equal(siphon.parameters().get("heal_actual_damage_ratio"),".25","Siphon no second growth on actual healing");
        equal(siphon.parameters().get("session_heal_cap_hp"),"2","Siphon whole session heal cap");
        var flowedErode=flow("蚀","1",false,1,3);
        equal(flowedErode.parameters().get("has_trailing_dot"),"0","Flow erode cannot leave full80tick extraDOT");
        check(flowedErode.durationCostFactor().equals(ExactValue.ONE),"Flow D1");
        rejects(()->normal("折","1",false,2),"Shift first version one target");
        rejects(()->normal("标","1",false,2),"Mark single instance");
        rejects(()->flow("击","1",false,1,4),"Long flow without sustain");
        rejects(()->flow("击","1",true,1,7),"Flow package bound");
        rejects(()->new ReworkEffectPlan.Request(ReworkWordCatalog.byLabel("投"),ExactValue.ONE,false,Mode.NORMAL,1,0,1),"Structure isn't effect");
        rejects(()->normal("击","0",false,1),"Zero factor");
        rejects(()->normal("击","65",false,1),"Technical factor limit");
        rejects(()->new ReworkEffectPlan.Request(ReworkWordCatalog.byLabel("击"),ExactValue.ONE,false,Mode.NORMAL,1,20,1),"Normal cannot hide field");
        rejects(()->field("标","1",false,1,40),"Instance cannot get second field scheduler");
    }
    public static void main(String[] args) {run();System.out.println("PASS: 23 typed effect budgets, hard limits, components and lifetime contracts (world not executed)");}
    private static ReworkEffectPlan.Result normal(String label,String factor,boolean sustain,int capacity) {
        return ReworkEffectPlan.compile(new ReworkEffectPlan.Request(ReworkWordCatalog.byLabel(label),v(factor),sustain,Mode.NORMAL,capacity,0,1));
    }
    private static ReworkEffectPlan.Result field(String label,String factor,boolean sustain,int capacity,int ticks) {
        return ReworkEffectPlan.compile(new ReworkEffectPlan.Request(ReworkWordCatalog.byLabel(label),v(factor),sustain,Mode.PREPAID_FIELD,capacity,ticks,1));
    }
    private static ReworkEffectPlan.Result flow(String label,String factor,boolean sustain,int capacity,int packages) {
        return ReworkEffectPlan.compile(new ReworkEffectPlan.Request(ReworkWordCatalog.byLabel(label),v(factor),sustain,Mode.FLOW,capacity,packages*20,packages));
    }
    private static ExactValue v(String token){return ExactValue.decimal(token);}
    private static void equal(ExactValue value,String expected,String message){check(value.equals(v(expected)),message+": "+value+" != "+expected);}
    private static void check(boolean condition,String message){if(!condition)throw new IllegalStateException("[EffectPlan] "+message);}
    private static void rejects(Runnable action,String message){try{action.run();}catch(IllegalArgumentException expected){return;}throw new IllegalStateException("[EffectPlan] accepted "+message);}
}
