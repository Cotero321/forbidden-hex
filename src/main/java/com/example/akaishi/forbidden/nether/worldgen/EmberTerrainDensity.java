package com.example.akaishi.forbidden.nether.worldgen;

import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;

/** Signed rock density at the interpolation lattice. All column inputs are horizontal fields. */
public record EmberTerrainDensity(DensityFunction surface, DensityFunction cliff, DensityFunction chamber,
                                  DensityFunction fold, DensityFunction fault, DensityFunction habitat,
                                  DensityFunction shaft, DensityFunction sinkhole, DensityFunction channel)
        implements DensityFunction {
    public static final KeyDispatchDataCodec<EmberTerrainDensity> CODEC = KeyDispatchDataCodec.of(
            RecordCodecBuilder.create(i -> i.group(
                    HOLDER_HELPER_CODEC.fieldOf("surface").forGetter(EmberTerrainDensity::surface),
                    HOLDER_HELPER_CODEC.fieldOf("cliff").forGetter(EmberTerrainDensity::cliff),
                    HOLDER_HELPER_CODEC.fieldOf("chamber").forGetter(EmberTerrainDensity::chamber),
                    HOLDER_HELPER_CODEC.fieldOf("fold").forGetter(EmberTerrainDensity::fold),
                    HOLDER_HELPER_CODEC.fieldOf("fault").forGetter(EmberTerrainDensity::fault),
                    HOLDER_HELPER_CODEC.fieldOf("habitat").forGetter(EmberTerrainDensity::habitat),
                    HOLDER_HELPER_CODEC.fieldOf("shaft").forGetter(EmberTerrainDensity::shaft),
                    HOLDER_HELPER_CODEC.fieldOf("sinkhole").forGetter(EmberTerrainDensity::sinkhole),
                    HOLDER_HELPER_CODEC.fieldOf("channel").forGetter(EmberTerrainDensity::channel)
            ).apply(i, EmberTerrainDensity::new)));

    private record Column(int x, int z, double fold, double fault, double moisture, double shaft,
                          double sinkhole, double channel) {}

    private Column column(FunctionContext p) {
        return new Column(p.blockX(), p.blockZ(), fold.compute(p), fault.compute(p), habitat.compute(p),
                shaft.compute(p), sinkhole.compute(p), channel.compute(p));
    }

    @Override public double compute(FunctionContext p) {
        if (p.blockY() <= -248) return 1;
        if (p.blockY() >= 222) return -1;
        return density(p, column(p));
    }

    @Override public void fillArray(double[] values, ContextProvider provider) {
        // NoiseChunk visits a vertical slice. Keep it local even when different chunks run concurrently.
        Column c = null;
        for (int i = 0; i < values.length; i++) {
            var p = provider.forIndex(i);
            // Preserve the first sample of each column for data pack inputs.
            if (c == null || c.x != p.blockX() || c.z != p.blockZ()) c = column(p);
            if (p.blockY() <= -248) {
                values[i] = 1;
                continue;
            }
            if (p.blockY() >= 222) {
                values[i] = -1;
                continue;
            }
            values[i] = density(p, c);
        }
    }

    private double density(FunctionContext p, Column c) {
        int y = p.blockY();
        double cover = surface.compute(p);
        double rock = Math.min(.04 * cover, Mth.clampedMap(y, 214, 222, 1, -1));
        double floor = Mth.clampedMap(y, -248, -224, 1, -1);
        // The roof protects ordinary slopes. Only rare sinkholes may breach it.
        rock = Math.min(rock, Math.max(c.sinkhole, Mth.clampedMap(y, -144, -80, 1, -1)));
        double roof = .36 - .025 * cover;
        if (rock > roof) rock = Math.min(rock, Math.max(roof, cavities(p, c)));
        return Math.max(floor, rock);
    }

    private double cavities(FunctionContext p, Column c) {
        int y = p.blockY();
        double warp = cliff.compute(p);
        // Two rolling galleries, with narrower branches in the abyss. Their separation forms ledges.
        double upper = Math.abs(Mth.clamp((y + 2) / 128., -1, 1) + .72 * c.fold);
        double lower = Math.abs(Mth.clamp((y + 132) / 124., -1, 1) + .68 * c.shaft);
        double deep = .10 + Math.abs(Mth.clamp((y + 205) / 56., -1, 1) + .70 * c.fold - .35 * c.fault);
        double strata = Mth.clamp(-.095 + .42 * Math.min(upper, Math.min(lower, deep)), -.052, .25);
        double vault = Math.abs(chamber.compute(p)) - .214 + .18 * warp + strata
                + Mth.clampedMap(y, -240, -195, .235, 0);

        // Continue the surface fault downwards, bending both the walls and the vertical limits.
        double wall = c.fault + .21 * warp + Mth.clampedMap(y, -184, 26, -.086, .086);
        double bottom = Mth.clampedMap(y, -218, -116, .4, -.4) + .27 * c.fold;
        double top = Mth.clampedMap(y, -82, 50, -.4, .4) + .36 * c.shaft;
        double ravine = Math.max(Math.max(bottom, top), Math.abs(wall) - .044 + .065 * c.moisture);
        double tube = Mth.clamp((y + 90) / 64., -1, 1) + Mth.clamp(.8 * c.shaft, -.5, .5);
        double throat = Math.max(c.channel, Math.abs(tube)) - .085;
        return Math.min(vault, Math.min(ravine, throat));
    }

    @Override public DensityFunction mapAll(Visitor v) {
        return v.apply(new EmberTerrainDensity(surface.mapAll(v), cliff.mapAll(v), chamber.mapAll(v),
                fold.mapAll(v), fault.mapAll(v), habitat.mapAll(v), shaft.mapAll(v),
                sinkhole.mapAll(v), channel.mapAll(v)));
    }

    @Override public double minValue() { return -1; }
    @Override public double maxValue() { return 1; }
    @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() { return CODEC; }
}
