package com.example.akaishi.forbidden.magic.rework;

import java.math.BigInteger;

public final class ReworkWorldAmountsSelfCheck {
    private ReworkWorldAmountsSelfCheck() {}
    public static void run(){
        for (int power=-150;power<=120;power+=3) for(int divisor:new int[]{1,3,7,10}){
            ExactValue value=power>=0?ExactValue.of(BigInteger.ONE.shiftLeft(power),BigInteger.valueOf(divisor))
                    :ExactValue.of(BigInteger.ONE,BigInteger.valueOf(divisor).shiftLeft(-power));
            float hp=ReworkWorldAmounts.hp(value);
            check(hp>=0&&ReworkWorldAmounts.binary(hp).compareTo(value)<=0,"HP rounded above purchased budget");
            check(ReworkWorldAmounts.binary(Math.nextUp(hp)).compareTo(value)>0,"HP dropped more than projection dust");
        }
        check(ReworkWorldAmounts.hp(ExactValue.ZERO)==0,"Zero HP projected nonzero");
        check(ReworkWorldAmounts.binary(1f).equals(ExactValue.ONE),"Binary32 decode wrong");
        check(ReworkWorldAmounts.binary(Float.MIN_VALUE).equals(ExactValue.of(BigInteger.ONE,BigInteger.ONE.shiftLeft(149))),"Subnormal decode wrong");
        boolean rejected=false;try{ReworkWorldAmounts.hp(ExactValue.of(-1));}catch(IllegalArgumentException expected){rejected=true;}
        check(rejected,"Negative HP accepted");
    }
    private static void check(boolean okay,String reason){if(!okay)throw new IllegalStateException("[WorldAmounts] "+reason);}
}
