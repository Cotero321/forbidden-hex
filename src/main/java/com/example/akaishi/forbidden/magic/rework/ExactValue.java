package com.example.akaishi.forbidden.magic.rework;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Objects;

/** Immutable reduced rational value for prices, allocations and payment ratios.
 * Decimal inputs must be original decimal tokens, never a formatted binary calculation.
 */
public final class ExactValue implements Comparable<ExactValue> {
    public static final ExactValue ZERO = new ExactValue(BigInteger.ZERO, BigInteger.ONE);
    public static final ExactValue ONE = new ExactValue(BigInteger.ONE, BigInteger.ONE);

    private final BigInteger numerator;
    private final BigInteger denominator;

    private ExactValue(BigInteger numerator, BigInteger denominator) {
        Objects.requireNonNull(numerator, "numerator");
        Objects.requireNonNull(denominator, "denominator");
        if (denominator.signum() == 0) throw new ArithmeticException("Zero denominator");
        if (denominator.signum() < 0) {
            numerator = numerator.negate();
            denominator = denominator.negate();
        }
        BigInteger gcd = numerator.gcd(denominator);
        this.numerator = numerator.divide(gcd);
        this.denominator = denominator.divide(gcd);
    }

    public static ExactValue of(long value) {
        return of(BigInteger.valueOf(value), BigInteger.ONE);
    }

    public static ExactValue of(long numerator, long denominator) {
        return of(BigInteger.valueOf(numerator), BigInteger.valueOf(denominator));
    }

    public static ExactValue of(BigInteger numerator, BigInteger denominator) {
        return new ExactValue(numerator, denominator);
    }

    /** Accepts finite decimal syntax, including exponent notation; no binary-number overload. */
    public static ExactValue decimal(String originalDecimalToken) {
        BigDecimal value = new BigDecimal(Objects.requireNonNull(originalDecimalToken, "decimal"));
        int scale = value.scale();
        return scale < 0
                ? of(value.unscaledValue().multiply(BigInteger.TEN.pow(Math.negateExact(scale))), BigInteger.ONE)
                : of(value.unscaledValue(), BigInteger.TEN.pow(scale));
    }

    public BigInteger numerator() { return numerator; }
    public BigInteger denominator() { return denominator; }
    public int signum() { return numerator.signum(); }

    public ExactValue add(ExactValue other) {
        return of(numerator.multiply(other.denominator).add(other.numerator.multiply(denominator)),
                denominator.multiply(other.denominator));
    }

    public ExactValue subtract(ExactValue other) {
        return add(other.negate());
    }

    public ExactValue multiply(ExactValue other) {
        return of(numerator.multiply(other.numerator), denominator.multiply(other.denominator));
    }

    public ExactValue multiply(long other) { return multiply(of(other)); }

    public ExactValue divide(ExactValue other) {
        return of(numerator.multiply(other.denominator), denominator.multiply(other.numerator));
    }

    public ExactValue divide(long other) { return divide(of(other)); }
    public ExactValue negate() { return of(numerator.negate(), denominator); }

    public ExactValue min(ExactValue other) { return compareTo(other) <= 0 ? this : other; }
    public ExactValue max(ExactValue other) { return compareTo(other) >= 0 ? this : other; }

    public ExactValue clamp(ExactValue minimum, ExactValue maximum) {
        if (minimum.compareTo(maximum) > 0) throw new IllegalArgumentException("Reversed bounds");
        return max(minimum).min(maximum);
    }

    /** Integer ceiling for signed values. Prices should use ceilNonNegativePrice instead. */
    public BigInteger ceil() {
        BigInteger[] qr = numerator.divideAndRemainder(denominator);
        return qr[1].signum() > 0 ? qr[0].add(BigInteger.ONE) : qr[0];
    }

    public BigInteger ceilNonNegativePrice() {
        if (signum() < 0) throw new IllegalArgumentException("Negative price");
        return ceil();
    }

    /** Explicit overflow detection when an existing consumer needs an int price. */
    public int ceilPriceIntExact() { return ceilNonNegativePrice().intValueExact(); }

    @Override
    public int compareTo(ExactValue other) {
        return numerator.multiply(other.denominator).compareTo(other.numerator.multiply(denominator));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ExactValue value
                && numerator.equals(value.numerator) && denominator.equals(value.denominator);
    }

    @Override
    public int hashCode() { return 31 * numerator.hashCode() + denominator.hashCode(); }

    @Override
    public String toString() {
        return denominator.equals(BigInteger.ONE) ? numerator.toString() : numerator + "/" + denominator;
    }
}
