package com.example.akaishi.forbidden.familiar.core;

/** Runtime-facing state derived from the contract's persisted lifecycle fields. */
public enum FamiliarContractState {
    UNCONFIGURED,
    STORED,
    STORED_LEGACY_MATERIALS,
    SUMMONED,
    DEATH_PENDING;

    public boolean canBeProcessed() {
        return this == STORED;
    }
}
