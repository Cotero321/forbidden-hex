package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.codex.CodexFamily;
import com.example.akaishi.forbidden.codex.CodexNode;
import com.example.akaishi.forbidden.codex.CodexNodeState;
import com.example.akaishi.forbidden.codex.CodexTable;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.forge.CodexMaterials;
import com.example.akaishi.forbidden.forge.CodexResearchSync.Progress;
import com.example.akaishi.forbidden.forge.CodexResearchSync.Snapshot;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RecipesUpdatedEvent;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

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

        boolean canReadStage(int stage) {
            return stage > 0 && state().readable() && progress.visibleStages() >= stage;
        }

        boolean unread() {
            return state().readable() && progress.unread();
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
    private static Set<String> words = Set.of();
    private static Set<String> materials = Set.of();
    private static long visibilityRevision;

    private CodexHeldIndex() {}

    static void accept(Snapshot data) {
        boolean changed = !words.equals(data.words()) || !materials.equals(data.materials())
                || snapshot.size() != data.progress().size()
                || data.progress().entrySet().stream().anyMatch(entry ->
                        readingChanged(snapshot.getOrDefault(entry.getKey(), LOCKED), entry.getValue()));
        snapshot = data.progress();
        words = data.words();
        if (!materials.equals(data.materials())) materials = data.materials();
        if (changed) {
            invalidateVisibility();
        }
    }

    private static boolean readingChanged(Progress before, Progress after) {
        return before.state() != after.state() || before.stage() != after.stage()
                || before.visibleStages() != after.visibleStages() || before.understood() != after.understood();
    }

    static void recipesUpdated(RecipesUpdatedEvent event) {
        invalidateVisibility();
    }

    private static void invalidateVisibility() {
        visibilityRevision++;
        CodexHeldPages.clearBodyCache();
    }

    static long visibilityRevision() { return visibilityRevision; }
    static Set<String> knownMaterialKeys() { return materials; }
    static boolean knowsMaterial(String key) {
        boolean active = key.endsWith("/active");
        String item = active ? key.substring(0, key.length() - "/active".length()) : key;
        return CodexMaterials.requiresChapter(item)
                ? com.example.akaishi.forbidden.forge.client.ClientCodexIdentityState.identified(item, active)
                : materials.contains(key);
    }
    static boolean canShowItem(String item, boolean activated) {
        return !CodexMaterials.requiresChapter(item) || knowsMaterial(CodexMaterials.key(item, activated));
    }
    static boolean canShowItem(ItemStack stack) {
        return stack.isEmpty() || canShowItem(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                FamiliarMaterialItems.isActivated(stack));
    }
    static boolean knowsWord(String id) { return words.contains(id); }
    static int visibleStages(ResourceLocation node) {
        return snapshot.getOrDefault(node, LOCKED).visibleStages();
    }
    static boolean unread(ResourceLocation node) {
        return snapshot.getOrDefault(node, LOCKED).unread();
    }
    static boolean learned(ResourceLocation node) {
        return snapshot.getOrDefault(node, LOCKED).state() == CodexNodeState.LEARNED;
    }

    static boolean ready() { return !snapshot.isEmpty(); }

    static CodexHeldNav.View locate(ResourceLocation node) {
        for (int volume = 0; volume < VOLUME_NODES.size(); volume++) {
            var nodes = VOLUME_NODES.get(volume);
            for (int entry = 0; entry < nodes.size(); entry++) {
                if (nodes.get(entry).id().equals(node)) {
                    return new CodexHeldNav.View(CodexHeldNav.Level.BODY, volume, entry, 0);
                }
            }
        }
        return null;
    }

    static void clear() {
        accept(new Snapshot(Map.of(), Set.of(), Set.of()));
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

    static boolean volumeUnread(int volume) {
        return VOLUME_NODES.get(volume).stream()
                .anyMatch(node -> unread(node.id()));
    }
}
