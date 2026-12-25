package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.mixin.EmberSurfaceContextAccessor;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SurfaceRules;

import java.util.Map;
import java.util.function.Supplier;

/** Selects floor materials with one biome lookup, and applies the two rock strata. */
public final class EmberStrataRule extends SurfaceRules implements SurfaceRules.RuleSource {
    private static final Codec<Map<ResourceKey<Biome>, BlockState>> FLOOR_CODEC =
            Codec.unboundedMap(ResourceKey.codec(Registries.BIOME), BlockState.CODEC);

    public static final KeyDispatchDataCodec<EmberStrataRule> CODEC = KeyDispatchDataCodec.of(
            RecordCodecBuilder.create(instance -> instance.group(
                    Codec.INT.fieldOf("bottom_y").forGetter(rule -> rule.bottomY),
                    BlockState.CODEC.fieldOf("bottom").forGetter(rule -> rule.bottom),
                    Codec.INT.fieldOf("deep_y").forGetter(rule -> rule.deepY),
                    BlockState.CODEC.fieldOf("deep").forGetter(rule -> rule.deep),
                    FLOOR_CODEC.fieldOf("floors").forGetter(rule -> rule.floors)
            ).apply(instance, EmberStrataRule::new)));

    private final int bottomY;
    private final BlockState bottom;
    private final int deepY;
    private final BlockState deep;
    private final Map<ResourceKey<Biome>, BlockState> floors;

    private EmberStrataRule(int bottomY, BlockState bottom, int deepY, BlockState deep,
                           Map<ResourceKey<Biome>, BlockState> floors) {
        this.bottomY = bottomY;
        this.bottom = bottom;
        this.deepY = deepY;
        this.deep = deep;
        this.floors = Map.copyOf(floors);
    }

    @Override
    public SurfaceRule apply(Context context) {
        var column = (EmberSurfaceContextAccessor) (Object) context;
        return (x, y, z) -> material(y, column.forbiddenHex$stoneDepthAbove(),
                column.forbiddenHex$biome());
    }

    BlockState material(int y, int stoneDepthAbove, Supplier<Holder<Biome>> biomeGetter) {
        if (y < bottomY) return bottom;
        // Equivalent to the floor stone-depth condition with offset 1 and no surface-depth addition.
        if (stoneDepthAbove <= 2) {
            var biome = biomeGetter.get().unwrapKey();
            if (biome.isPresent()) {
                var paint = floors.get(biome.get());
                if (paint != null) return paint;
            }
        }
        return y < deepY ? deep : null;
    }

    public static int bottomY(EmberStrataRule rule) { return rule.bottomY; }
    public static BlockState bottom(EmberStrataRule rule) { return rule.bottom; }
    public static int deepY(EmberStrataRule rule) { return rule.deepY; }
    public static BlockState deep(EmberStrataRule rule) { return rule.deep; }
    public static Map<ResourceKey<Biome>, BlockState> floors(EmberStrataRule rule) { return rule.floors; }

    @Override
    public KeyDispatchDataCodec<? extends RuleSource> codec() {
        return CODEC;
    }
}
