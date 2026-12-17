package com.example.akaishi.forbidden.visual.internal.client;

import java.util.List;

/** CPU-only check for the bounded bloom graph topology. It does not initialize an OpenGL context. */
public final class VisualBloomProbeGraphSelfTest {
    private VisualBloomProbeGraphSelfTest() { }

    public static void main(String[] args) {
        var graph = VisualBloomProbe.graphForSelfTest();
        List<String> expected = List.of("capture", "effect_instances", "extract", "blur_horizontal", "blur_vertical", "present");
        if (!graph.passOrder().equals(expected)) {
            throw new AssertionError("Unexpected bloom pass order " + graph.passOrder());
        }
        var resources = graph.resourceLifetimes();
        if (resources.stream().filter(lifetime -> lifetime.resourceId().equals("bloom_extract"))
                .noneMatch(lifetime -> lifetime.firstPass() == 2 && lifetime.lastPass() == 3)
                || resources.stream().filter(lifetime -> lifetime.resourceId().equals("bloom_vertical"))
                .noneMatch(lifetime -> lifetime.firstPass() == 4 && lifetime.lastPass() == 5)) {
            throw new AssertionError("Bloom scratch resource lifetimes do not match the separable blur graph");
        }
        System.out.println("VisualBloomProbeGraphSelfTest: six-pass graph and scratch lifetimes passed");
    }
}
