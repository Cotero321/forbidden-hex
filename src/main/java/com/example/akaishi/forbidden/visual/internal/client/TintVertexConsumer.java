package com.example.akaishi.forbidden.visual.internal.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraftforge.client.model.pipeline.VertexConsumerWrapper;

/** Multiplies a vertex stream by an ARGB color. */
public final class TintVertexConsumer extends VertexConsumerWrapper {
    private final int argb;

    public TintVertexConsumer(VertexConsumer delegate, int argb) {
        super(delegate);
        this.argb = argb;
    }

    @Override
    public VertexConsumer color(int red, int green, int blue, int alpha) {
        super.color(red * (argb >>> 16 & 0xFF) / 255, green * (argb >>> 8 & 0xFF) / 255,
                blue * (argb & 0xFF) / 255, alpha * (argb >>> 24) / 255);
        return this;
    }
}
