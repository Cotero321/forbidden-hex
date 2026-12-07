package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.codex.CodexFamily;
import com.example.akaishi.forbidden.codex.CodexNode;
import com.example.akaishi.forbidden.codex.CodexNodeState;
import com.example.akaishi.forbidden.codex.CodexTable;
import com.example.akaishi.forbidden.forge.CodexResearchSync.Progress;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** The five local directories and the server snapshot for this reader. */
final class CodexHeldIndex {
    enum State {
        KNOWN, PARTIAL, LOCKED, HIDDEN;

        boolean readable() {
            return this == KNOWN || this == PARTIAL;
        }
    }

    record Entry(CodexNode node, Progress progress) {
        State state() {
            return switch (progress.state()) {
                case LEARNED -> State.KNOWN;
                case AVAILABLE -> State.PARTIAL;
                case LOCKED -> node.forbidden() ? State.HIDDEN : State.LOCKED;
            };
        }

        Component hint() {
            if (snapshot.isEmpty()) {
                return Component.translatable(HELD + "loading");
            }
            if (state().readable()) {
                return Component.translatable(HELD + "nav.open");
            }
            if (state() == State.HIDDEN) {
                return Component.translatable(HELD + "hidden");
            }
            net.minecraft.network.chat.MutableComponent missing = Component.empty();
            for (ResourceLocation id : node.requiredNodes()) {
                CodexNode prerequisite = CodexTable.get(id);
                Progress prerequisiteProgress = snapshot.getOrDefault(id, LOCKED);
                if (prerequisite != null && prerequisiteProgress.state() != CodexNodeState.LEARNED) {
                    if (!missing.getSiblings().isEmpty()) {
                        missing.append(Component.translatable(HELD + "prerequisite_separator"));
                    }
                    if (prerequisite.forbidden() && prerequisiteProgress.state() == CodexNodeState.LOCKED) {
                        missing.append(Component.translatable(HELD + "unknown_entry"));
                    } else {
                        missing.append(Component.translatable(HELD + "prerequisite_name",
                                Component.translatable("codex.forbidden_hex.family." + prerequisite.family()),
                                Component.translatable(prerequisite.nameKey())));
                    }
                }
            }
            return missing.getSiblings().isEmpty()
                    ? Component.translatable(node.hintKey())
                    : Component.translatable(HELD + "prerequisites", missing);
        }
    }

    private static final String HELD = "gui.forbidden_hex.codex.held.";
    static final String[] VOLUMES = {
            CodexFamily.WORLD, CodexFamily.SPELLCRAFT, CodexFamily.SOURCE, CodexFamily.ALCHEMY, CodexFamily.WITCHCRAFT};
    private static final List<List<CodexNode>> VOLUME_NODES =
            Arrays.stream(VOLUMES).map(CodexTable::byFamily).toList();
    private static final Progress LOCKED = new Progress(CodexNodeState.LOCKED, 0, 0, false);

    private static Map<ResourceLocation, Progress> snapshot = Map.of();

    private CodexHeldIndex() {}

    static void accept(Map<ResourceLocation, Progress> progress) {
        snapshot = progress;
    }

    static void clear() {
        snapshot = Map.of();
    }

    static int volumes() {
        return VOLUMES.length;
    }

    static int size(int volume) {
        return VOLUME_NODES.get(volume).size();
    }

    static Entry entry(int volume, int index) {
        CodexNode node = VOLUME_NODES.get(volume).get(index);
        return new Entry(node, snapshot.getOrDefault(node.id(), LOCKED));
    }

    static long learned(int volume) {
        return VOLUME_NODES.get(volume).stream()
                .filter(node -> snapshot.getOrDefault(node.id(), LOCKED).state() == CodexNodeState.LEARNED)
                .count();
    }
}
