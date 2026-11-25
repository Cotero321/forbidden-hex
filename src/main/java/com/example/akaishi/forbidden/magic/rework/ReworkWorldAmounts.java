package com.example.akaishi.forbidden.magic.rework;

import java.math.BigInteger;

/** Native HP is binary32. Drop projection dust rather than round above a purchased amount. */
public final class ReworkWorldAmounts {
    private ReworkWorldAmounts() {}
    public static float hp(ExactValue amount) {
        if (amount==null || amount.signum()<0) throw new IllegalArgumentException("Nonnegative HP required");
        float result=LegacyResourceProjection.projectForDisplay(amount);
        if (binary(result).compareTo(amount)>0) result=Math.nextDown(result);
        return result;
    }
    public static ExactValue binary(float value) {
        if (!Float.isFinite(value) || value<0) throw new IllegalArgumentException("Finite nonnegative binary32 required");
        int bits=Float.floatToRawIntBits(value), exponent=(bits>>>23)&255;
        int significand=bits&0x7fffff;
        if (exponent!=0) significand|=0x800000;
        int power=exponent==0?-149:exponent-150;
        BigInteger number=BigInteger.valueOf(significand);
        return power>=0?ExactValue.of(number.shiftLeft(power),BigInteger.ONE)
                :ExactValue.of(number,BigInteger.ONE.shiftLeft(-power));
    }
}
