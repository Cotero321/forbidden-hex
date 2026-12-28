package com.example.akaishi.forbidden.projection;

import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Opens a blueprint from a codex chapter's prose pages.
 *
 * @param minStage      knowledge stage the reader needs before the projection key works
 * @param variant       variant chosen when selection starts
 * @param cycleVariants whether sneak + projection key may switch variants
 * @param variantStages optional knowledge stage required per variant; missing entries use {@code minStage}
 */
public record CodexProjectionBinding(ResourceLocation entry, ResourceLocation blueprint, int minStage, int variant,
                                     boolean cycleVariants, List<Integer> variantStages) {
    public CodexProjectionBinding {
        minStage = Math.max(1, minStage);
        variant = Math.max(0, variant);
        variantStages = List.copyOf(variantStages);
    }

    public static CodexProjectionBinding of(ResourceLocation entry, ResourceLocation blueprint, int minStage) {
        return new CodexProjectionBinding(entry, blueprint, minStage, 0, true, List.of());
    }

    public static CodexProjectionBinding fixed(ResourceLocation entry, ResourceLocation blueprint, int minStage,
                                               int variant) {
        return new CodexProjectionBinding(entry, blueprint, minStage, variant, false, List.of());
    }

    public CodexProjectionBinding withVariantStages(List<Integer> stages) {
        return new CodexProjectionBinding(entry, blueprint, minStage, variant, cycleVariants, stages);
    }

    /** Whether a reader at {@code stage} may use this variant. */
    public boolean allows(int variantIndex, int stage) {
        if (!cycleVariants && variantIndex != variant) return false;
        int needed = variantIndex < variantStages.size() ? variantStages.get(variantIndex) : minStage;
        return stage >= Math.max(minStage, needed);
    }
}
