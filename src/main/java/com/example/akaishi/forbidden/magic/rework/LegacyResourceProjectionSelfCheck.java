package com.example.akaishi.forbidden.magic.rework;

import java.math.BigInteger;
import java.util.Random;

import static com.example.akaishi.forbidden.magic.rework.LegacyResourceProjection.*;

/** Pure Java projection/arithmetic checks. Does not load Minecraft/NBT or mutate player health. */
public final class LegacyResourceProjectionSelfCheck {
    private LegacyResourceProjectionSelfCheck() {}
    public static void run() {
        check(importFiniteFloat(.1f).equals(ExactValue.decimal("0.1")), "Legacy float imports its decimal text semantics");
        check(importFiniteFloat(-0.0f).equals(ExactValue.ZERO), "Signed zero has zero resource value");
        ExactValue san = ExactValue.ONE, hp = ExactValue.of(20);
        for (int i = 0; i < 100; i++) san = san.subtract(ExactValue.of(1, 100));
        for (int i = 0; i < 200; i++) hp = hp.subtract(ExactValue.of(1, 200));
        check(san.equals(ExactValue.ZERO) && hp.equals(ExactValue.of(19)), "1U SAN/100 and LIFE/200 accumulate exactly");
        for (float value : new float[]{0, -0.0f, .1f, 1, -1, 1.234567f, 1000.125f,
                Float.MAX_VALUE, -Float.MAX_VALUE, Float.MIN_VALUE, -Float.MIN_VALUE,
                Float.MIN_NORMAL, -Float.MIN_NORMAL, Float.intBitsToFloat(0x00800001)}) roundTrip(value);
        Random random = new Random(20261117);
        int samples = 0;
        for (int i = 0; i < 10000; i++) {
            float value = Float.intBitsToFloat(random.nextInt());
            if (Float.isFinite(value)) { roundTrip(value); samples++; }
        }
        check(samples > 9900, "Broad finite float sample coverage");
        rejects(() -> importFiniteFloat(Float.NaN), "NaN legacy resource");
        rejects(() -> importFiniteFloat(Float.POSITIVE_INFINITY), "Infinite legacy resource");
        rejects(() -> importFiniteFloat(Float.NEGATIVE_INFINITY), "Negative infinite legacy resource");
        rejects(() -> projectForDisplay(null), "Missing exact value");
        rejects(() -> projectForDisplay(ExactValue.of(BigInteger.ONE.shiftLeft(128), BigInteger.ONE)), "Finite display overflow rejected");

        BigInteger huge = BigInteger.ONE.shiftLeft(1000);
        check(projectForDisplay(ExactValue.of(huge.add(BigInteger.ONE), huge)) == 1.0f, "Large numerator/denominator projection avoids inf/inf");
        ExactValue tiny = ExactValue.of(BigInteger.ONE, BigInteger.ONE.shiftLeft(200));
        check(projectForDisplay(tiny) == 0.0f && tiny.signum() > 0, "Underflow is display-only");
        check(Float.floatToRawIntBits(projectForDisplay(ExactValue.ONE.add(ExactValue.of(1, 1L << 24)))) == 0x3f800000,
                "Normal tie rounds to even lower significand");
        check(Float.floatToRawIntBits(projectForDisplay(ExactValue.ONE.add(ExactValue.of(3, 1L << 24)))) == 0x3f800002,
                "Normal tie rounds to even upper significand");
        check(Float.floatToRawIntBits(projectForDisplay(ExactValue.of(BigInteger.ONE, BigInteger.ONE.shiftLeft(150)))) == 0,
                "Half minimum subnormal rounds to zero");
        check(Float.floatToRawIntBits(projectForDisplay(ExactValue.of(BigInteger.valueOf(3), BigInteger.ONE.shiftLeft(150)))) == 2,
                "Subnormal odd tie rounds upward to even");

        // A real LIFE/200 payment is smaller than one float step at this legacy HP scale.
        ExactValue preciseHp = ExactValue.of(100_000_000).subtract(ExactValue.of(1, 200));
        float last = projectForDisplay(preciseHp);
        check(last == 100_000_000f && !preciseHp.equals(importFiniteFloat(last)), "Sub-display paid residual exists");
        Alignment hurt = alignExternalDelta(preciseHp, last, 99_999_992f, ExactValue.ZERO, ExactValue.of(100_000_000));
        check(hurt.externalDelta().equals(ExactValue.of(-8))
                && hurt.value().equals(preciseHp.subtract(ExactValue.of(8))), "External hurt adds only observed decimal delta");
        check(hurt.value().subtract(importFiniteFloat(hurt.projection())).equals(ExactValue.of(-1, 200)), "Hurt preserves paid residual");
        Alignment heal = alignExternalDelta(hurt.value(), hurt.projection(), last, ExactValue.ZERO, ExactValue.of(100_000_000));
        check(heal.value().equals(preciseHp) && heal.externalDelta().equals(ExactValue.of(8)), "External heal preserves residual and reverses hurt");
        Alignment unchanged = alignExternalDelta(preciseHp, last, last);
        check(unchanged.value().equals(preciseHp) && unchanged.externalDelta().equals(ExactValue.ZERO), "Unchanged legacy float never overwrites exact balance");
        Alignment deathBound = alignExternalDelta(preciseHp, last, 0, ExactValue.ZERO, ExactValue.of(100_000_000));
        check(deathBound.value().equals(ExactValue.ZERO) && deathBound.clampAdjustment().equals(ExactValue.of(1, 200)), "Owner-supplied lower bound explicit");
        Alignment maxHealth = alignExternalDelta(ExactValue.decimal("19.995"), 19.995f, 19.995f, ExactValue.ZERO, ExactValue.of(10));
        check(maxHealth.value().equals(ExactValue.of(10)) && maxHealth.clampAdjustment().equals(ExactValue.decimal("-9.995")), "Current max-health clamp explicit");
        for (Alignment alignment : new Alignment[]{hurt, heal, unchanged, deathBound, maxHealth})
            check(Float.isFinite(alignment.projection()), "All reported projections finite");
        check(preciseHp.add(hurt.externalDelta()).add(hurt.clampAdjustment()).equals(hurt.value()), "Delta reconciliation conservation");
        check(ExactValue.decimal("19.995").add(maxHealth.externalDelta()).add(maxHealth.clampAdjustment()).equals(maxHealth.value()), "Clamp adjustment conservation");
        rejects(() -> alignExternalDelta(ExactValue.ONE, Float.NaN, 1), "Nonfinite old projection");
        rejects(() -> alignExternalDelta(ExactValue.ONE, 1, Float.POSITIVE_INFINITY), "Nonfinite current projection");
        rejects(() -> alignExternalDelta(ExactValue.ONE, 1, 1, ExactValue.of(2), ExactValue.ONE), "Reversed resource-owner bounds");
    }
    public static void main(String[] args) {
        run();
        System.out.println("LegacyResourceProjectionSelfCheck passed (projection only; NBT/player lifecycle not checked)");
    }
    private static void roundTrip(float value) {
        ExactValue imported = importFiniteFloat(value);
        check(imported.equals(ExactValue.decimal(Float.toString(value))), "Textual compatibility boundary");
        float projected = projectForDisplay(imported);
        check(Float.isFinite(projected) && (value == 0 ? projected == 0
                : Float.floatToRawIntBits(projected) == Float.floatToRawIntBits(value)), "Finite float round trip " + value);
    }
    private static void check(boolean value, String message) {
        if (!value) throw new IllegalStateException("[LegacyResourceProjection] " + message);
    }
    private static void rejects(Runnable action, String message) {
        try { action.run(); } catch (IllegalArgumentException expected) { return; }
        throw new IllegalStateException("[LegacyResourceProjection] Invalid input accepted: " + message);
    }
}
