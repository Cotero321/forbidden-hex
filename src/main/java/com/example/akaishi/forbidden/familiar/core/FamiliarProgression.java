package com.example.akaishi.forbidden.familiar.core;

/** The Experience field holds unspent progress toward the next level. */
public final class FamiliarProgression {
    private FamiliarProgression() { }

    /** Returns zero when there is no next level. */
    public static int experienceToNextLevel(int level) {
        return level >= FamiliarData.MAX_LEVEL ? 0 : 24 + 12 * Math.max(0, level);
    }
}
