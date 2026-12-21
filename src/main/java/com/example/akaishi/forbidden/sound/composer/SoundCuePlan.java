package com.example.akaishi.forbidden.sound.composer;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 一次法术/交互事件编排出的多层音效计划（支持 0..N 个错峰层）。
 */
public record SoundCuePlan(List<SoundLayer> layers) {
    private static final SoundCuePlan EMPTY = new SoundCuePlan(List.of());

    public SoundCuePlan {
        Objects.requireNonNull(layers, "layers");
        layers = List.copyOf(layers);
    }

    public static SoundCuePlan empty() {
        return EMPTY;
    }

    public static SoundCuePlan of(SoundLayer... layers) {
        if (layers == null || layers.length == 0) return EMPTY;
        return new SoundCuePlan(List.of(layers));
    }

    public static Builder builder() {
        return new Builder();
    }

    public boolean isEmpty() {
        return layers.isEmpty();
    }

    public int size() {
        return layers.size();
    }

    public SoundCuePlan shiftedBy(int extraDelayTicks) {
        if (extraDelayTicks == 0 || layers.isEmpty()) return this;
        List<SoundLayer> shifted = new ArrayList<>(layers.size());
        for (SoundLayer layer : layers) shifted.add(layer.withDelay(extraDelayTicks));
        return new SoundCuePlan(shifted);
    }

    public static final class Builder {
        private final List<SoundLayer> layers = new ArrayList<>();

        public Builder add(SoundLayer layer) {
            if (layer != null) layers.add(layer);
            return this;
        }

        public Builder addAll(SoundCuePlan other) {
            if (other != null && !other.isEmpty()) layers.addAll(other.layers());
            return this;
        }

        public SoundCuePlan build() {
            return layers.isEmpty() ? EMPTY : new SoundCuePlan(layers);
        }
    }
}
