package com.example.akaishi.forbidden.nether;

import com.example.akaishi.forbidden.api.sanity.SanityCallbacks;
import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.sanity.content.SanityBuiltinRules;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;

/** Ember dimension habitat and sanity roof-rule compatibility. */
public final class NetherSurvivalRules {
    private static final SanityCallbacks.EnvironmentListener ROOF_COMPATIBILITY = (player, rule, ctx, amount) ->
            !(amount > 0) || !rule.id().equals(SanityBuiltinRules.NETHER_ROOF) || ctx == null
                    || !isUpperHabitat(ctx.level().dimension(), ctx.level().getChunkSource().getGenerator(), ctx.pos().getY());

    private NetherSurvivalRules() { }

    public static void register() {
        // The callback registry de-duplicates this same immutable listener instance.
        SanityCallbacks.registerEnvironmentListener(ROOF_COMPATIBILITY);
    }

    /** No block/biome scan or world mutation; only the Ember dimension grants this habitat status. */
    public static boolean isUpperHabitat(ResourceKey<Level> dimension, ChunkGenerator generator, int feetY) {
        return EmberGate.EMBER.equals(dimension);
    }
}
