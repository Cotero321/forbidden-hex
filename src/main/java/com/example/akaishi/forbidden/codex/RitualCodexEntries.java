package com.example.akaishi.forbidden.codex;

import com.example.akaishi.AkaishiMod;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/** Research rewards use the same unlock keys as the individual ritual definitions. */
final class RitualCodexEntries {
    private static final ResourceLocation RITUAL = new ResourceLocation(AkaishiMod.MOD_ID, "ritual");

    private RitualCodexEntries() {}

    static List<CodexNode> appendTo(List<CodexNode> existing) {
        List<CodexNode> nodes = new ArrayList<>(existing);
        nodes.add(node("red_drain_life", "stage1", "chapter.transfer"));
        nodes.add(node("red_infernal_empower", "stage1", "chapter.field"));
        nodes.add(node("red_bound_equal_wound", "stage1", "chapter.settlement"));
        nodes.add(node("red_withering_curse", "stage1", "chapter.entity"));
        nodes.add(node("red_life_to_source", "stage1", "chapter.conversion"));
        for (String id : com.example.akaishi.forbidden.ritual.ManuscriptRites.ids()) {
            nodes.add(node(id, "stage1", "chapter.practice"));
        }
        return List.copyOf(nodes);
    }

    private static CodexNode node(String path, String entry, String detail) {
        ResourceLocation id = new ResourceLocation(AkaishiMod.MOD_ID, path);
        ResourceLocation unlock = new ResourceLocation(AkaishiMod.MOD_ID, "codex/" + path);
        return new CodexNode(id, CodexFamily.WITCHCRAFT, false, 32f, List.of(), List.of(RITUAL),
                List.of(CodexStage.of()), List.of(new CodexPage(0, entry), new CodexPage(0, detail)),
                List.of(), CodexReward.unlock(unlock));
    }
}
