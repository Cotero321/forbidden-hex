package com.example.akaishi.forbidden.magic.rework;

import java.math.BigInteger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Bounded exact-resource codec. Resource owners supply fallback and optional gameplay bounds.
 * A valid exact compound is authoritative; legacy float siblings are never inspected here.
 */
public final class ExactResourceNbt {
    public static final int MAX_RATIONAL_BITS = 256;
    public static final int MAX_NUMERATOR_CHARACTERS = 79; // sign + 78 decimal digits
    public static final int MAX_DENOMINATOR_CHARACTERS = 78;
    private static final String NUMERATOR = "numerator", DENOMINATOR = "denominator";
    private ExactResourceNbt() {}

    /** Technical persistence eligibility only; callers still apply their resource's gameplay bounds.
     * Check every arithmetic result before mutating an authoritative account or its float mirror.
     */
    public static boolean canPersist(ExactValue value) {
        return value != null && value.denominator().signum() > 0
                && bounded(value.numerator()) && bounded(value.denominator());
    }

    /** No invented gameplay ceiling. Reject values outside this codec's technical bit limit. */
    public static CompoundTag save(ExactValue value) {
        CompoundTag tag = new CompoundTag();
        if (value == null) return tag;
        if (!canPersist(value))
            throw new IllegalArgumentException("Exact resource exceeds 256-bit NBT codec limit");
        tag.putString(NUMERATOR, value.numerator().toString());
        tag.putString(DENOMINATOR, value.denominator().toString());
        return tag;
    }
    /** Null/unknown destination/value is a no-op; false makes that outcome explicit. */
    public static boolean write(CompoundTag parent, String key, ExactValue value) {
        if (parent == null || key == null || key.isBlank() || value == null) return false;
        CompoundTag encoded = save(value); // validate completely before mutating the destination
        parent.put(key, encoded);
        return true;
    }
    public static ExactValue read(CompoundTag parent, String key, ExactValue fallback,
                                   ExactValue minimum, ExactValue maximum) {
        CompoundTag value = parent != null && key != null && !key.isBlank() && parent.contains(key, Tag.TAG_COMPOUND)
                ? parent.getCompound(key) : null;
        return readCompound(value, fallback, minimum, maximum);
    }
    /** Unknown fields are ignored; missing/wrong/oversized/malformed fields use fallback.
     * Null fallback means zero; null bound means unbounded. Both valid and fallback values clamp.
     * Invalid caller bounds are programming errors, independent of untrusted NBT contents.
     */
    public static ExactValue readCompound(CompoundTag tag, ExactValue fallback,
                                           ExactValue minimum, ExactValue maximum) {
        if (minimum != null && maximum != null && minimum.compareTo(maximum) > 0)
            throw new IllegalArgumentException("Reversed exact resource bounds");
        ExactValue result = fallback == null ? ExactValue.ZERO : fallback;
        if (tag != null && tag.contains(NUMERATOR, Tag.TAG_STRING) && tag.contains(DENOMINATOR, Tag.TAG_STRING)) {
            String n = tag.getString(NUMERATOR), d = tag.getString(DENOMINATOR);
            if (decimal(n, true, MAX_NUMERATOR_CHARACTERS) && decimal(d, false, MAX_DENOMINATOR_CHARACTERS)) {
                try {
                    BigInteger numerator = new BigInteger(n), denominator = new BigInteger(d);
                    // Check raw values before reduction, preventing oversized common-factor inputs.
                    if (denominator.signum() > 0 && bounded(numerator) && bounded(denominator))
                        result = ExactValue.of(numerator, denominator);
                } catch (NumberFormatException invalid) { /* explicit fallback remains authoritative */ }
            }
        }
        if (minimum != null) result = result.max(minimum);
        if (maximum != null) result = result.min(maximum);
        return result;
    }
    private static boolean bounded(BigInteger value) { return value.abs().bitLength() <= MAX_RATIONAL_BITS; }
    private static boolean decimal(String token, boolean signed, int maximumLength) {
        if (token == null || token.isEmpty() || token.length() > maximumLength) return false;
        int start = signed && token.charAt(0) == '-' ? 1 : 0;
        if (start == token.length()) return false;
        for (int i = start; i < token.length(); i++) if (token.charAt(i) < '0' || token.charAt(i) > '9') return false;
        return true;
    }
}
