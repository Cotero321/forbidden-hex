package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.MainDelivery;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import java.util.*;
import static com.example.akaishi.forbidden.magic.rework.ReworkWandProfile.PlanCapability;

/** Frozen dimensions and purchased capacities, never world coordinates or target permission. */
public final class ReworkSpatialPlan {
    public enum Footprint { POINT, BLAST, VOLUME, RING, CURTAIN, DOME, LINE, VORTEX, WAVE, FALL, RISE, RAIN, SCREEN }
    public record Spatial(Footprint footprint, ExactValue radius, ExactValue range, ExactValue speed,
                          int targetCapacity, int branches, ExactValue coverageFactor,
                          Map<String,ExactValue> dimensions, Set<PlanCapability> selectedVariants) {
        public Spatial { dimensions=Map.copyOf(dimensions); selectedVariants=Set.copyOf(selectedVariants); }
    }
    private ReworkSpatialPlan() {}
    public static Spatial freeze(ReworkSpellNormalizer.Result syntax, ReworkWordCatalog.Word effect,
                                  ReworkWandProfile profile, ReworkWandProfile.EffectContext context,
                                  int requestedTargets, Set<PlanCapability> selected) {
        Set<String> words=new HashSet<>();syntax.normalizedWords().forEach(w->words.add(w.label()));
        Footprint footprint=effect.label().equals(WordKey.BLAST.label())?Footprint.BLAST:
                effect.label().equals(WordKey.SCREEN.label())?Footprint.SCREEN:Footprint.POINT;
        for(var shape:syntax.shapes()) footprint=switch(shape.key()) {
            case VOLUME->Footprint.VOLUME; case RING->Footprint.RING; case CURTAIN->Footprint.CURTAIN;
            case DOME->Footprint.DOME; case LINE->Footprint.LINE; case VORTEX->Footprint.VORTEX;
            case WAVE->Footprint.WAVE; case FALL->footprint==Footprint.BLAST?Footprint.BLAST:Footprint.FALL; case RISE->Footprint.RISE;
            case RAIN->Footprint.RAIN; default->footprint;
        };
        boolean area=!Set.of(Footprint.POINT,Footprint.FALL,Footprint.RISE).contains(footprint);
        int branches=words.contains(WordKey.SCATTER.label())||words.contains(WordKey.FORK.label())?3:syntax.mainDelivery() == MainDelivery.ORBIT?2:1;
        boolean chain=words.contains(WordKey.CHAIN.label()), pierce=words.contains(WordKey.PIERCE.label());
        int normalCapacity=chain?3:area||effect.label().equals(WordKey.SENSE.label())?4:branches>1?branches:pierce?3:1;
        int maximum=chain?4:area||effect.label().equals(WordKey.SENSE.label())?8:branches>1||pierce?3:1;
        int capacity=requestedTargets==0?normalCapacity:requestedTargets;
        if(capacity<1||capacity>maximum) throw bad("当前形态不能购买这个目标容量；最多"+maximum+"个。");
        if((chain||pierce)&&capacity<2)throw bad("链或贯至少要购买两个不同目标容量，否则不能增加有效词数。");
        if(Set.of(WordKey.SHIFT.label(),WordKey.DECOY.label(),WordKey.MARK.label(),WordKey.CONCEAL.label(),WordKey.GUARD_LINK.label()).contains(effect.label()) && capacity!=1)
            throw bad("此效果首版固定一个目标或实例，不能按范围复制。");
        ExactValue baseRadius=switch(footprint) {
            case POINT,FALL,RISE->ExactValue.ZERO; case LINE->v(".15");case SCREEN->ExactValue.ONE;
            case WAVE->v("1.5");default->ExactValue.of(2);
        };
        ExactValue radius=baseRadius.multiply(context.radiusFactor()).min(ExactValue.of(6));
        ExactValue before=radius;
        if(words.contains(WordKey.EXPAND.label())) radius=radius.multiply(v("1.5")).min(ExactValue.of(6));
        if(words.contains(WordKey.FOCUS.label())) radius=radius.multiply(v(".65"));
        if((words.contains(WordKey.EXPAND.label())||words.contains(WordKey.FOCUS.label()))&&radius.equals(before))
            throw bad("范围修饰没有实际改变作用半径，请删除该词。");
        MainDelivery delivery=syntax.mainDelivery();
        ExactValue baseRange=switch(delivery) {
            case PROJECT->ExactValue.of(24);case CHANNEL->ExactValue.of(16);case ATTACH,PLACE->ExactValue.of(12);
            case SWEEP->v("2.5");case ORBIT->v("1.2");case SELF_PULSE->ExactValue.of(8);
            case NONE,SELF,FRONT,SHIFT_DECOY->ExactValue.ZERO;
        };
        ExactValue rangeCap=switch(delivery) {case PROJECT->ExactValue.of(48);case CHANNEL->ExactValue.of(24);
            case ATTACH,PLACE->ExactValue.of(18);default->baseRange;};
        ExactValue range=baseRange.multiply(context.rangeFactor()).min(rangeCap);
        before=range;
        if(words.contains(WordKey.REACH.label())) range=range.multiply(v("1.5")).min(rangeCap);
        if(words.contains(WordKey.REACH.label())&&range.equals(before)) throw bad("距离已达上限，远没有实际作用，请删除。");
        ExactValue speed=footprint==Footprint.WAVE?v(".2"):ExactValue.ONE;
        // Only the payload ink controls flight. Structural inks affect price and shared plan CD.
        if (delivery == MainDelivery.PROJECT) {
            speed = speed.multiply(switch (context.wordInk().id()) {
                case "rang" -> v(".92");
                case "ju" -> v("1.10");
                default -> ExactValue.ONE;
            });
        }
        if(words.contains(WordKey.HASTE.label()))speed=speed.multiply(v("1.4"));
        if(words.contains(WordKey.LINGER.label()))speed=speed.multiply(v(".55"));
        ExactValue coverage=ExactValue.ONE.add(v(".12").multiply(radius.multiply(radius).divide(4).subtract(ExactValue.ONE).max(ExactValue.ZERO)))
                .add(v(".04").multiply(capacity-1));
        if(coverage.compareTo(v("2.50"))>0)throw bad("当前覆盖超出可计价上限，缩小范围或目标容量。");
        if(selected.size()>1)throw bad("同一位置只能选一种部件几何变体。");
        for(var variant:selected) {
            if(!Set.of(PlanCapability.HEMISPHERE,PlanCapability.FORWARD_CONE).contains(variant))
                throw bad("该部件变体尚无完整类型计划，不能静默启用。");
            profile.selectedGeometryStructureFactor(variant);
            if(!words.contains(WordKey.VOLUME.label())||!Set.of(MainDelivery.PROJECT,MainDelivery.ATTACH,MainDelivery.PLACE).contains(delivery)
                    ||variant==PlanCapability.HEMISPHERE&&delivery == MainDelivery.PROJECT)
                throw bad("该几何变体需要支持的投送和显式域，不能作用其他形态。");
        }
        Map<String,ExactValue> dimensions=new LinkedHashMap<>();
        if(words.contains(WordKey.FALL.label()))dimensions.put("maximumDropHeight",ExactValue.of(4));
        switch(footprint) {
            case RING->{dimensions.put("innerRadius",radius.multiply(v(".6")));dimensions.put("height",ExactValue.ONE);}
            case CURTAIN->{dimensions.put("width",radius.multiply(2));dimensions.put("height",ExactValue.of(2));dimensions.put("thickness",v(".3"));}
            case VOLUME,SCREEN->dimensions.put("height",ExactValue.of(2));
            case VORTEX,RISE->dimensions.put("height",ExactValue.of(3));
            case FALL,RAIN->dimensions.put("maximumDropHeight",ExactValue.of(4));
            case WAVE->dimensions.put("travelDistance",ExactValue.of(8));
            case LINE->dimensions.put("lineLength",delivery == MainDelivery.CHANNEL?range:ExactValue.of(8));
            default->{}
        }
        return new Spatial(footprint,radius,range,speed,capacity,branches,coverage,dimensions,selected);
    }
    private static ExactValue v(String value){return ExactValue.decimal(value);}
    private static IllegalArgumentException bad(String reason){return new IllegalArgumentException(reason);}
}
