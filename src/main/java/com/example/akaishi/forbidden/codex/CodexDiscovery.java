package com.example.akaishi.forbidden.codex;

import com.example.akaishi.forbidden.api.sanity.SanityCallbacks;
import com.example.akaishi.forbidden.api.sanity.SanityFirstRegistry;
import com.example.akaishi.forbidden.item.AkaishiCodexItems;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import dev.architectury.event.events.common.PlayerEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public final class CodexDiscovery {
    public static final ResourceLocation FIRST_WORD = new ResourceLocation("forbidden_hex", "first_word");
    private static final ResourceLocation WORDS = new ResourceLocation("forbidden_hex", "words");
    private static final String INTRODUCTION = "forbidden_hex:forbidden_codex";
    private static final String BOOK_GRANTED = "forbidden_hex:codex/book_granted";

    private CodexDiscovery() { }

    public static void register() {
        SanityCallbacks.registerFirstEncounterListener((player, encounter) -> {
            if (player instanceof ServerPlayer server) deliver(server);
        });
        PlayerEvent.PLAYER_JOIN.register(player -> {
            var state = SanityServiceImpl.state(player);
            if (state == null || state.hasFirstSeen(BOOK_GRANTED)) return;
            for (var encounter : SanityFirstRegistry.getAll()) {
                if (state.hasFirstSeen(encounter.id().toString())) {
                    deliver(player);
                    return;
                }
            }
        });
    }

    private static void deliver(ServerPlayer player) {
        var state = SanityServiceImpl.state(player);
        if (state == null || !state.markFirstSeen(BOOK_GRANTED)) return;
        if (!player.getInventory().contains(new ItemStack(AkaishiCodexItems.forbiddenCodex.get()))) {
            player.getInventory().placeItemBackInInventory(new ItemStack(AkaishiCodexItems.forbiddenCodex.get()));
        }
        learnIntroduction(player);
    }

    public static void learnIntroduction(ServerPlayer player) {
        var state = SanityServiceImpl.state(player);
        if (state != null && !state.hasCodexNode(INTRODUCTION)) {
            state.setCodexStage(INTRODUCTION, 1);
            state.markCodexNodeLearned(INTRODUCTION);
        }
        if (state != null && state.hasFirstSeen(FIRST_WORD.toString())) learnWordStage(player);
    }

    public static void learnFirstWord(ServerPlayer player) {
        var state = SanityServiceImpl.state(player);
        if (state == null || !state.markFirstSeen(FIRST_WORD.toString())) return;
        if (state.hasCodexNode(INTRODUCTION)) learnWordStage(player);
    }

    private static void learnWordStage(ServerPlayer player) {
        var state = SanityServiceImpl.state(player);
        if (state.codexStage(WORDS.toString()) == 0) CodexService.study(player, WORDS);
    }
}
