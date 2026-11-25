package com.example.akaishi.forbidden.forge.boss.agaitolos;

/** Animation envelopes in action ticks. Pure geometry inputs, with no effect on combat. */
final class AgaitolosRoyalChoreography {
    record Quarter(float radius, float height, float angle, float sweep, float alpha, float rise, float spread) { }

    private AgaitolosRoyalChoreography() { }

    static Quarter quarter(boolean shatter, float age, int index) {
        float length = shatter ? 32 : 30;
        float alpha = smooth(age, 1, shatter ? 9 : 8) * (1 - smooth(age, shatter ? 22 : 23, length));
        float lag = (index & 1) * 2;
        if (shatter) {
            float draw = smooth(age, 3, 14);
            float split = smooth(age - lag, 14, 27);
            return new Quarter(.91f - .17f * draw + .50f * split, .60f + .27f * draw - .30f * split,
                    index * 90 + 8 - 13 * draw + (index % 2 == 0 ? -18 : 16) * split,
                    49 - 23 * split, alpha, .16f * draw * (1 - split), split);
        }
        float join = smooth(age - lag, 2, 19);
        return new Quarter(1.08f - .33f * join, .38f + .51f * join,
                index * 90 - 35 + 18 * join, 31 + 23 * join, alpha,
                .10f + .16f * join, join);
    }

    static float sealCharge(double remaining) {
        return 1 - smooth((float) remaining, 1, 12);
    }

    private static float smooth(float age, float from, float to) {
        float t = Math.max(0, Math.min(1, (age - from) / (to - from)));
        return t * t * (3 - 2 * t);
    }
}
