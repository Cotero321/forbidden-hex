package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.item.MagicCoreItem;
import com.example.akaishi.forbidden.wand.WandItem;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/** Shared, world-free input decoding for server casting and client previews. Never authorizes or pays a cast. */
public final class ReworkCorePlans {
    private ReworkCorePlans() {}

    public record Input(ReworkPlanCompiler.Request request, Component issue) {}
    public record Preview(ReworkCompiledPlan plan, Component issue) {}

    public static Input input(ItemStack wand, ItemStack core) {
        if (!(core.getItem() instanceof MagicCoreItem)) return failed("no_spell");
        int version = MagicCoreItem.semanticVersion(core);
        if (version != MagicCoreItem.REWORK_VERSION)
            return failed(version == MagicCoreItem.LEGACY_VERSION ? "legacy_core" : "core_unsupported");
        if (!MagicCoreItem.validStoredTarget(core)) return failed("not_admitted");
        String target = MagicCoreItem.rawTargetWord(core);
        List<String> tokens = new ArrayList<>();
        Map<String, String> slotInks = new HashMap<>();
        for (int slot = 0; slot < MagicCoreItem.SLOTS; slot++) {
            String word = MagicCoreItem.rawWord(core, slot);
            if (word.isEmpty()) continue;
            if (!target.isEmpty() && ReworkWordCatalog.isTargetWord(word)) return failed("not_admitted");
            tokens.add(word);
            slotInks.putIfAbsent(word, MagicCoreItem.rawInk(core, slot));
        }
        if (tokens.isEmpty()) return failed("no_spell");
        var syntax = new ReworkSpellNormalizer.Request(ReworkInscription.withTarget(tokens, target));
        var normalized = ReworkSpellNormalizer.normalize(syntax);
        if (normalized.semanticStatus() != ReworkSpellNormalizer.SemanticStatus.NORMALIZED) {
            var diagnostic = normalized.diagnostics().stream().filter(ReworkSpellNormalizer.Diagnostic::blocksNormalization)
                    .findFirst().or(() -> normalized.diagnostics().stream().findFirst());
            return new Input(null, refused(diagnostic.map(d -> d.reason() + " " + d.suggestion()).orElse("")));
        }
        Map<String, String> inks = new LinkedHashMap<>();
        for (var word : normalized.normalizedWords()) {
            String ink = slotInks.getOrDefault(word.id(), "");
            if (ink.isEmpty()) return failed("no_ink");
            inks.put(word.id(), ink);
        }
        try {
            var profile = ReworkWandProfile.of(WandItem.tipId(wand), WandItem.handleId(wand), WandItem.coreId(wand));
            return new Input(new ReworkPlanCompiler.Request(syntax, profile, MagicCoreItem.source(core).id(),
                    inks, Map.of(), 0, 0, ExactValue.ZERO, false, Set.of()), null);
        } catch (IllegalArgumentException invalid) {
            return new Input(null, refused(invalid.getMessage()));
        }
    }

    public static Preview preview(ItemStack wand, ItemStack core) {
        Input input = input(wand, core);
        if (input.issue() != null) return new Preview(null, input.issue());
        try {
            var plan = ReworkPlanCompiler.compile(input.request());
            return supported(plan) ? new Preview(plan, null) : new Preview(null, unsupported());
        } catch (IllegalArgumentException invalid) {
            return new Preview(null, refused(invalid.getMessage()));
        }
    }

    /** Same structural gates as the hand dispatch. No world, target, resource or cooldown checks. */
    static boolean supported(ReworkCompiledPlan plan) {
        return switch (plan.syntax().mainDelivery()) {
            case PROJECT, SWEEP -> ReworkProjectiles.supported(plan);
            case ORBIT -> ReworkProjectiles.supported(plan) || ReworkDirectCasts.supported(plan);
            case PLACE -> ReworkPlacements.supported(plan);
            case CHANNEL -> ReworkChannels.supported(plan);
            case ATTACH -> ReworkAttachedFields.fieldSyntax(plan.syntax())
                    ? ReworkAttachedFields.supported(plan) : ReworkDirectCasts.supported(plan);
            case SELF, SELF_PULSE, FRONT -> ReworkDirectCasts.supported(plan);
            default -> false;
        };
    }

    static Component unsupported() {
        return Component.translatable("gui.forbidden_hex.wand.cast.unsupported_words");
    }

    private static Input failed(String key) {
        return new Input(null, Component.translatable("gui.forbidden_hex.wand.cast." + key));
    }

    private static Component refused(String detail) {
        return Component.translatable("gui.forbidden_hex.wand.cast.rework_refused", detail);
    }
}
