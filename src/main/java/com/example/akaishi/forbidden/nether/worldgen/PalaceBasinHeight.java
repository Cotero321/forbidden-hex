package com.example.akaishi.forbidden.nether.worldgen;

import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

import java.util.Optional;

/** Seed-bound 2D G08 height node. Its raw child always references frozen G05 height, not itself. */
public final class PalaceBasinHeight implements DensityFunction {
    public static final KeyDispatchDataCodec<PalaceBasinHeight> CODEC = KeyDispatchDataCodec.of(
            RecordCodecBuilder.create(instance -> instance.group(
                    DensityFunction.HOLDER_HELPER_CODEC.fieldOf("raw_terrain").forGetter(node -> node.raw),
                    NoiseHolder.CODEC.fieldOf("palace_x").forGetter(node -> node.palaceX),
                    NoiseHolder.CODEC.fieldOf("palace_z").forGetter(node -> node.palaceZ),
                    NoiseHolder.CODEC.fieldOf("palace_rotation").forGetter(node -> node.rotation),
                    DensityFunction.HOLDER_HELPER_CODEC.optionalFieldOf("relief_terrain").forGetter(node -> node.relief)
            ).apply(instance, PalaceBasinHeight::new)));

    private final DensityFunction raw;
    private final Optional<DensityFunction> relief;
    private final NoiseHolder palaceX, palaceZ, rotation;
    private final PalaceTerrainField terrain;

    public PalaceBasinHeight(DensityFunction raw, NoiseHolder palaceX, NoiseHolder palaceZ, NoiseHolder rotation) {
        this(raw, palaceX, palaceZ, rotation, Optional.empty());
    }

    private PalaceBasinHeight(DensityFunction raw, NoiseHolder palaceX, NoiseHolder palaceZ,
                              NoiseHolder rotation, Optional<DensityFunction> relief) {
        if (!palaceX.noiseData().unwrapKey().orElseThrow().equals(NetherPlanningContext.PALACE_X)
                || !palaceZ.noiseData().unwrapKey().orElseThrow().equals(NetherPlanningContext.PALACE_Z)
                || !rotation.noiseData().unwrapKey().orElseThrow().equals(NetherPlanningContext.PALACE_ROTATION)) {
            throw new IllegalArgumentException("G08 palace height requires the frozen G07 keyed noises");
        }
        this.raw = raw; this.palaceX = palaceX; this.palaceZ = palaceZ; this.rotation = rotation;
        this.relief = relief;
        var planner = new NetherLandmarkPlanner((x, z) -> palaceX.getValue(x, 0, z),
                (x, z) -> palaceZ.getValue(x, 0, z), (x, z) -> rotation.getValue(x, 0, z),
                (x, z) -> 0, (x, z) -> raw.compute(new SinglePointContext(x, 160, z)));
        this.terrain = new PalaceTerrainField(planner);
    }

    @Override public double compute(FunctionContext context) {
        if (palaceX.noise() == null || palaceZ.noise() == null || rotation.noise() == null) {
            throw new IllegalStateException("Unbound G08 planning noises; visitNoise must run before sampling");
        }
        double rawHeight = raw.compute(context);
        double reliefHeight = relief.isPresent() ? relief.get().compute(context) : rawHeight;
        return terrain.height(context.blockX(), context.blockZ(), rawHeight, reliefHeight);
    }

    @Override public void fillArray(double[] values, ContextProvider provider) {
        // This node is explicitly 2D. A batch may revisit the same XZ at many different Y values.
        var columns = new java.util.HashMap<Long, Double>();
        for (int i = 0; i < values.length; i++) {
            var context = provider.forIndex(i);
            long key = ((long) context.blockX() << 32) ^ (context.blockZ() & 0xffffffffL);
            Double value = columns.get(key);
            if (value == null) { value = compute(context); columns.put(key, value); }
            values[i] = value;
        }
    }

    @Override public DensityFunction mapAll(Visitor visitor) {
        return visitor.apply(new PalaceBasinHeight(raw.mapAll(visitor), visitor.visitNoise(palaceX),
                visitor.visitNoise(palaceZ), visitor.visitNoise(rotation), relief.map(node -> node.mapAll(visitor))));
    }
    @Override public double minValue() { return relief.isPresent() ? Math.min(140, relief.get().minValue()) : 140; }
    @Override public double maxValue() { return relief.isPresent() ? Math.max(184, relief.get().maxValue()) : 184; }
    @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() { return CODEC; }
}
