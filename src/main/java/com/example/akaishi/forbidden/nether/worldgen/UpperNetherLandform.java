package com.example.akaishi.forbidden.nether.worldgen;

import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;

/** Surface height in blocks. Climate transitions follow the priorities of EcologicalNetherBiomeSource. */
public record UpperNetherLandform(DensityFunction rawHeight, DensityFunction humidity,
                                 DensityFunction hillRegion, DensityFunction tableRegion,
                                 NoiseHolder broadNoise, NoiseHolder ridgeNoise) implements DensityFunction {
    public static final KeyDispatchDataCodec<UpperNetherLandform> CODEC = KeyDispatchDataCodec.of(
            RecordCodecBuilder.create(instance -> instance.group(
                    DensityFunction.HOLDER_HELPER_CODEC.fieldOf("raw_height").forGetter(UpperNetherLandform::rawHeight),
                    DensityFunction.HOLDER_HELPER_CODEC.fieldOf("humidity").forGetter(UpperNetherLandform::humidity),
                    DensityFunction.HOLDER_HELPER_CODEC.fieldOf("hill_region").forGetter(UpperNetherLandform::hillRegion),
                    DensityFunction.HOLDER_HELPER_CODEC.fieldOf("table_region").forGetter(UpperNetherLandform::tableRegion),
                    NoiseHolder.CODEC.fieldOf("broad_noise").forGetter(UpperNetherLandform::broadNoise),
                    NoiseHolder.CODEC.fieldOf("ridge_noise").forGetter(UpperNetherLandform::ridgeNoise)
            ).apply(instance, UpperNetherLandform::new)));

    @Override
    public double compute(FunctionContext context) {
        int x = context.blockX();
        int z = context.blockZ();
        // Keep the royal basin, its transition and the nearby shaft approaches intact.
        // Elsewhere T1 still needs solid ground at Y=138 (feet at 139).
        int dx = x - NetherLandmarkPlanner.SINGLE_PALACE_CORE_X;
        int dz = z - NetherLandmarkPlanner.SINGLE_PALACE_CORE_Z;
        int distance = Math.max(Math.max(-dx, -dz), Math.max(dx, dz) - NetherLandmarkPlanner.PALACE_SIZE);
        int margin = NetherLandmarkPlanner.PALACE_TRANSITION + 128;
        double retain = 1 - smooth(margin, margin + 192, distance);
        if (retain == 0) return 139;
        double broad = broadNoise.getValue(x, 0, z);
        // Stretch and rotate the valley axis. The same winding contours run through adjacent biomes.
        double ridge = ridgeNoise.getValue(.85 * x + .35 * z, 0, .42 * z - .18 * x);
        double raw = rawHeight.compute(context);
        double moisture = humidity.compute(context);

        // Wide meadow floors allow the existing settlement terrain survey to find level ground.
        double meadow = 150 + 12 * smooth(.02, .59, broad) + ridge;
        double valleyShoulder = smooth(.07, .58, Math.abs(ridge));
        double woodland = 145 + 20 * valleyShoulder + 5 * smooth(-.40, .50, broad);
        double height = Mth.lerp(smooth(-.04, .14, moisture), meadow, woodland);

        double hollow = 140 + 14 * smooth(-.28, .39, broad) + 2 * valleyShoulder;
        double hollowWeight = (1 - smooth(147, 153, raw)) * smooth(.04, .16, moisture);
        height = Mth.lerp(hollowWeight, height, hollow);
        // Preserve the lowest continuous valley floors across climate borders. The original shallow
        // foundations can carry a whole farm village, while the surrounding banks rise into relief.
        height = Mth.lerp(smooth(146.5, 150, raw), raw, height);

        double crest = 1 - smooth(.02, .66, Math.abs(ridge));
        double saddle = smooth(-.50, .16, broad);
        double hills = 156 + 5 * smooth(-.50, .45, broad) + crest * (19 + 18 * saddle);
        height = Mth.lerp(smooth(.06, .34, hillRegion.compute(context)), height, hills);

        // Three broad shelves. Where the ridge noise changes sign the step faces widen into ramps.
        double ramp = smooth(-.40, .38, ridge);
        double edgeWidth = .075 + .20 * ramp;
        double terrace = 157 + 12 * smooth(-.31 - edgeWidth, -.31 + edgeWidth, broad)
                + 12 * smooth(.03 - edgeWidth, .03 + edgeWidth, broad)
                + 11 * smooth(.39 - edgeWidth, .39 + edgeWidth, broad);
        double original = Mth.lerp(smooth(.40, .70, tableRegion.compute(context)), height, terrace);
        return retain == 1 ? original : Mth.lerp(retain, 139, original);
    }

    private static double smooth(double start, double end, double value) {
        double t = Mth.clamp((value - start) / (end - start), 0, 1);
        return t * t * (3 - 2 * t);
    }

    @Override public DensityFunction mapAll(Visitor visitor) {
        return visitor.apply(new UpperNetherLandform(rawHeight.mapAll(visitor), humidity.mapAll(visitor),
                hillRegion.mapAll(visitor), tableRegion.mapAll(visitor),
                visitor.visitNoise(broadNoise), visitor.visitNoise(ridgeNoise)));
    }

    @Override public void fillArray(double[] values, ContextProvider provider) { provider.fillAllDirectly(values, this); }
    @Override public double minValue() { return 139; }
    @Override public double maxValue() { return 198; }
    @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() { return CODEC; }
}
