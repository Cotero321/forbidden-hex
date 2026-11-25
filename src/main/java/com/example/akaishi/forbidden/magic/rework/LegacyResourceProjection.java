package com.example.akaishi.forbidden.magic.rework;

import java.math.BigInteger;

/** Explicit compatibility boundary for old finite float resource APIs/storage.
 * Float.toString imports their decimal semantics; never use this to generate new spell quotes.
 * Display projection is not a balance, payment comparator or new authoritative resource value.
 * No player lifecycle, health mutation or persistence is performed here.
 */
public final class LegacyResourceProjection {
    private LegacyResourceProjection() {}
    public record Alignment(ExactValue value, ExactValue externalDelta,
                            ExactValue clampAdjustment, float projection) {}

    public static ExactValue importFiniteFloat(float legacyValue) {
        if (!Float.isFinite(legacyValue)) throw invalid("Nonfinite legacy resource");
        return ExactValue.decimal(Float.toString(legacyValue));
    }
    /** Exact round-to-nearest/ties-to-even IEEE binary32 projection, avoiding inf/inf division.
     * Finite overflow is rejected. Underflow may display zero while the exact value is retained.
     */
    public static float projectForDisplay(ExactValue exact) {
        if (exact == null) throw invalid("Missing exact resource");
        if (exact.signum() == 0) return 0.0f;
        int signBit = exact.signum() < 0 ? 0x80000000 : 0;
        BigInteger numerator = exact.numerator().abs(), denominator = exact.denominator();
        int exponent = numerator.bitLength() - denominator.bitLength();
        int comparison = exponent >= 0 ? numerator.compareTo(denominator.shiftLeft(exponent))
                : numerator.shiftLeft(-exponent).compareTo(denominator);
        if (comparison < 0) exponent--;
        if (exponent > 127) throw invalid("Exact resource exceeds finite float projection range");
        if (exponent < -150) return Float.intBitsToFloat(signBit);
        if (exponent < -126) {
            BigInteger subnormal = roundedQuotient(numerator.shiftLeft(149), denominator);
            return Float.intBitsToFloat(signBit | subnormal.intValueExact());
        }
        int shift = 23 - exponent;
        BigInteger significand = shift >= 0 ? roundedQuotient(numerator.shiftLeft(shift), denominator)
                : roundedQuotient(numerator, denominator.shiftLeft(-shift));
        if (significand.bitLength() > 24) {
            significand = significand.shiftRight(1);
            exponent++;
        }
        if (exponent > 127) throw invalid("Exact resource rounds outside finite float projection range");
        int bits = signBit | ((exponent + 127) << 23) | (significand.intValueExact() & 0x007fffff);
        return Float.intBitsToFloat(bits);
    }
    public static Alignment alignExternalDelta(ExactValue exact, float lastProjection, float currentFloat) {
        return alignExternalDelta(exact, lastProjection, currentFloat, null, null);
    }
    /** Add only an external old-API delta, preserving the exact residual beneath its display.
     * Optional bounds are supplied by the resource owner (e.g. zero/current max health).
     * value = old exact + externalDelta + clampAdjustment. Current lifecycle remains the caller's.
     */
    public static Alignment alignExternalDelta(ExactValue exact, float lastProjection, float currentFloat,
                                                ExactValue minimum, ExactValue maximum) {
        if (exact == null) throw invalid("Missing exact resource");
        if (minimum != null && maximum != null && minimum.compareTo(maximum) > 0)
            throw invalid("Reversed resource bounds");
        ExactValue delta = importFiniteFloat(currentFloat).subtract(importFiniteFloat(lastProjection));
        ExactValue unbounded = exact.add(delta);
        ExactValue aligned = unbounded;
        if (minimum != null) aligned = aligned.max(minimum);
        if (maximum != null) aligned = aligned.min(maximum);
        return new Alignment(aligned, delta, aligned.subtract(unbounded), projectForDisplay(aligned));
    }
    private static BigInteger roundedQuotient(BigInteger numerator, BigInteger denominator) {
        BigInteger[] quotient = numerator.divideAndRemainder(denominator);
        int half = quotient[1].shiftLeft(1).compareTo(denominator);
        return half > 0 || (half == 0 && quotient[0].testBit(0)) ? quotient[0].add(BigInteger.ONE) : quotient[0];
    }
    private static IllegalArgumentException invalid(String message) { return new IllegalArgumentException(message); }
}
