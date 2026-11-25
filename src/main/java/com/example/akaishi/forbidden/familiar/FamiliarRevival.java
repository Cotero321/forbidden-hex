package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.familiar.core.FamiliarData;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.material.MaterialCatalog;
import net.minecraft.world.item.ItemStack;

/** Revival rules for the level and material slots captured at death. */
public final class FamiliarRevival {
    private FamiliarRevival() { }

    public enum Tier { NATURAL, FLEXIBLE, MATERIAL_ONLY }

    public record Quote(Tier tier, int seconds, int biomass, int compressedBiomass) {
        public long remainingTicks(FamiliarData data, long gameTime) {
            if (tier == Tier.MATERIAL_ONLY || data.deathGameTime() < 0) return seconds * 20L;
            long elapsed = Math.max(0L, gameTime - data.deathGameTime());
            return Math.max(0L, seconds * 20L - elapsed);
        }
    }

    public static Quote quote(FamiliarData data) {
        int materialValue = 0;
        int highestTier = 0;
        int ultimateSlots = 0;
        int activatedSlots = 0;
        for (int slot = 0; slot < Math.min(5, data.materials().size()); slot++) {
            var definition = FamiliarMaterialItems.definition(data.materials().get(slot));
            int rank = materialRank(definition);
            highestTier = Math.max(highestTier, rank);
            if (rank == 4) ultimateSlots++;
            boolean activated = data.isMaterialActivated(slot);
            if (activated) activatedSlots++;
            materialValue += rank + (activated ? 2 : 0);
        }
        int level = data.level();
        int biomass = 4 + level + materialValue;
        if (level >= 8 || highestTier == 5 || ultimateSlots >= 2 || activatedSlots >= 3) {
            return quote(data, Tier.MATERIAL_ONLY, 0, biomass, 1);
        }
        if (level <= 2 && highestTier <= 2 && activatedSlots == 0) {
            return quote(data, Tier.NATURAL, 60 + 15 * level + 5 * materialValue, 0, 0);
        }
        return quote(data, Tier.FLEXIBLE, 180 + 20 * level + 10 * materialValue, biomass, 0);
    }

    private static Quote quote(FamiliarData data, Tier tier, int seconds, int biomass, int compressed) {
        if (FamiliarBond.Tier.at(data.affection()) == FamiliarBond.Tier.BONDED) {
            seconds = (seconds * 80 + 99) / 100;
            biomass = (biomass * 85 + 99) / 100;
        }
        return new Quote(tier, seconds, biomass, compressed);
    }

    private static int materialRank(FamiliarMaterialItems.Definition definition) {
        if (definition == null) return 3; // Unrecognized legacy materials still permit recovery.
        ItemStack stack = new ItemStack(definition.item().get());
        var tiers = MaterialCatalog.Tier.values();
        for (int index = tiers.length - 1; index >= 0; index--) {
            if (stack.is(tiers[index].tag())) return index + 1;
        }
        return Math.max(1, Math.min(3, definition.biomassCost() - 2));
    }
}
