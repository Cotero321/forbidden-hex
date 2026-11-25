package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.forbidden.soul.SoulAffinity;
import net.minecraft.network.chat.Component;

/** Dossier descriptions for the triggers in FamiliarSoulAbilityService, without client-side simulation. */
final class FamiliarSkillText {
    static final String PREFIX = "gui.forbidden_hex.familiar_info.skill.";

    record Effects(Component base, Component auxiliary) { }

    private FamiliarSkillText() { }

    static Effects describe(SoulAffinity affinity, int tier, boolean echo, boolean parrot) {
        String key = affinity.id();
        return switch (affinity) {
            case PRIDE -> effects(key, parrot, args(tier, echo, 4, 8), args(tier, echo, 10, 20));
            case ENVY -> effects(key, parrot, args(tier, echo, parrot ? 3 : 6, parrot ? 5 : 10),
                    parrot ? null : args(tier, echo, 3, 5));
            case WRATH -> effects(key, parrot, args(tier, echo, 4, 8),
                    parrot ? null : args(tier, echo, 4, 8));
            case SLOTH -> effects(key, false, args(tier, echo, 20, 35), args(tier, echo, 1, 2));
            case LUST -> effects(key, parrot, new Object[]{amount(tier, echo, 15, 25), tier == 3 ? 3 : 2},
                    args(tier, echo, 4, 6));
            case GLUTTONY -> effects(key, parrot, args(tier, echo, 2, 4), args(tier, echo, 2, 4));
            case GREED -> effects(key, false, args(tier, echo, 1, 2), args(tier, echo, 2, 4));
            case HUMILITY -> effects(key, false, args(tier, echo, 10, 20), args(tier, echo, 2, 4));
            case CHARITY -> effects(key, false, args(tier, echo, 2, 4), args(tier, echo, 2, 4));
            case CHASTITY -> new Effects(text(key + ".base", amount(tier, echo, 10, 20)),
                    text(key + (tier == 3 ? ".third" : ".aux")));
            case PATIENCE -> effects(key, false, args(tier, echo, 4, 8), args(tier, echo, 20, 40));
            case KINDNESS -> effects(key, false, args(tier, echo, 2, 4), args(tier, echo, 2, 4));
            case TEMPERANCE -> effects(key, false, args(tier, echo, 10, 20), args(tier, echo, 10, 20));
            case DILIGENCE -> effects(key, parrot, new Object[]{amount(tier, echo, 5, 10), tier == 3 ? 5 : 4},
                    args(tier, echo, 6, 12));
        };
    }

    static Component progression(SoulAffinity affinity) {
        return text(affinity.id() + ".parrot.progress");
    }

    private static Effects effects(String key, boolean parrot, Object[] base, Object[] aux) {
        String variant = parrot ? key + ".parrot" : key;
        return new Effects(text(variant + ".base", base), aux == null ? null : text(variant + ".aux", aux));
    }

    private static Object[] args(int tier, boolean echo, int first, int third) {
        return new Object[]{amount(tier, echo, first, third)};
    }

    private static String amount(int tier, boolean echo, int first, int third) {
        int doubled = (tier == 3 ? third : first) * (echo ? 1 : 2);
        return doubled / 2 + (doubled % 2 == 0 ? "" : ".5");
    }

    static Component text(String key, Object... args) {
        return Component.translatable(PREFIX + key, args);
    }
}
