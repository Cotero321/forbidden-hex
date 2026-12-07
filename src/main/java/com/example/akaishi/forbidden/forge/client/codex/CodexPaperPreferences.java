package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.codex.CodexFamily;
import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Reading preferences belong to the client and are keyed by stable family ID. */
public final class CodexPaperPreferences {
    private static final String KEY = "gui.forbidden_hex.codex.held.paper.";
    private static final Map<String, Options> VOLUMES = new HashMap<>();
    private static final CodexPaper[] PAPERS = CodexPaper.values();
    private static final int WEAR_LEVELS = 3;
    private static int feedbackVolume = -1;
    private static long feedbackUntil;

    private record Options(ForgeConfigSpec.EnumValue<CodexPaper> style, ForgeConfigSpec.ConfigValue<Integer> wear) {}

    private CodexPaperPreferences() {}

    public static void define(ForgeConfigSpec.Builder builder) {
        builder.push("codexPaper");
        defineVolume(builder, CodexFamily.WORLD, CodexPaper.ARCHIVE, 1);
        defineVolume(builder, CodexFamily.SPELLCRAFT, CodexPaper.ALMANAC, 0);
        defineVolume(builder, CodexFamily.SOURCE, CodexPaper.RUBBING, 1);
        defineVolume(builder, CodexFamily.ALCHEMY, CodexPaper.LEDGER, 1);
        defineVolume(builder, CodexFamily.WITCHCRAFT, CodexPaper.RITUAL, 2);
        builder.pop();
    }

    private static void defineVolume(ForgeConfigSpec.Builder builder, String family, CodexPaper style, int wear) {
        builder.push(family);
        var paperValue = builder.defineEnum("style", style);
        var wearValue = builder.define("wear", wear, value -> value instanceof Integer n && n >= 0 && n < WEAR_LEVELS);
        VOLUMES.put(family, new Options(paperValue, wearValue));
        builder.pop();
    }

    private static Options options(int volume) {
        return VOLUMES.get(CodexHeldIndex.VOLUMES[volume]);
    }

    static CodexPaper style(int volume) {
        return options(volume).style().get();
    }

    static int wear(int volume) {
        return options(volume).wear().get();
    }

    static void cycle(int volume, int papers, int wearSteps) {
        Options options = options(volume);
        if (papers != 0) {
            options.style().set(PAPERS[Math.floorMod(style(volume).ordinal() + papers, PAPERS.length)]);
        }
        if (wearSteps != 0) {
            options.wear().set(Math.floorMod(wear(volume) + wearSteps, WEAR_LEVELS));
        }
        ForbiddenVisualConfig.SPEC.save();
        feedbackVolume = volume;
        feedbackUntil = Util.getMillis() + 3000;
    }

    static Component controls() {
        return Component.translatable(KEY + "controls", CodexBookKeys.PAPER.getTranslatedKeyMessage(),
                CodexBookKeys.WEAR.getTranslatedKeyMessage(), Minecraft.getInstance().options.keyShift.getTranslatedKeyMessage());
    }

    @Nullable
    static Component feedback(int volume) {
        if (volume != feedbackVolume || Util.getMillis() >= feedbackUntil) return null;
        return Component.translatable(KEY + "selection",
                Component.translatable(KEY + "style." + style(volume).name().toLowerCase(Locale.ROOT)),
                Component.translatable(KEY + "wear." + wear(volume)));
    }
}
