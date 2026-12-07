package com.example.akaishi.forbidden.transmutation;

/** Fixed source-energy costs and processing times assigned by transmutation recipes. */
public enum TransmutationEnergyTiers {
    LOW(500, 20),
    MEDIUM(1000, 40),
    HIGH(1500, 60);

    private final int halfUnits;
    private final int processingTicks;

    TransmutationEnergyTiers(int halfUnits, int processingTicks) {
        this.halfUnits = halfUnits;
        this.processingTicks = processingTicks;
    }

    public int halfUnits() {
        return halfUnits;
    }

    public int processingTicks() {
        return processingTicks;
    }

}
