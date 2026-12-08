package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldIndex.Entry;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldNav.Level;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldNav.View;
import com.example.akaishi.forbidden.magic.ClientMagicData;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Search and bookmarks only resolve through the current reader's knowledge and page layout. */
final class CodexReadingCatalog {
    record Target(ResourceLocation chapter, String anchor, int spread) {}
    record Row(Target target, Component label) {}

    private static final ResourceLocation CODEX = new ResourceLocation(AkaishiMod.MOD_ID, "forbidden_codex");
    private static final String PROSE = "prose";
    private static final String ENTRY = "entry";
    private static final String SPECIMEN = "specimen/";
    private static final String APPENDIX = "appendix/";
    private static final String SOURCE_ALTAR = "source_altar";
    private static final String PREFIX = "front_matter";
    private static final String REFERENCE = "reference/";

    private CodexReadingCatalog() {}

    static long revision() {
        long knowledge = CodexHeldIndex.visibilityRevision() + CodexIdentification.revision()
                + CodexHeldReferencePages.revision();
        return (knowledge * 31 + ClientMagicData.snapshot().level()) * 31 + System.identityHashCode(Language.getInstance());
    }

    static List<Row> search(String query) {
        if (!CodexHeldIndex.ready()) return List.of();
        String term = query.strip().toLowerCase(Locale.ROOT);
        List<Row> rows = new ArrayList<>();
        for (int volume = 0; volume < CodexHeldIndex.volumes(); volume++) {
            for (int i = 0; i < CodexHeldIndex.size(volume); i++) {
                Entry entry = CodexHeldIndex.entry(volume, i);
                if (entry.state() != CodexHeldIndex.State.KNOWN) continue;
                addMatch(rows, term, new Target(entry.node().id(), ENTRY, 0),
                        Component.translatable(entry.node().nameKey()));
            }
        }
        for (String key : CodexHeldIndex.knownMaterialKeys()) {
            ItemStack stack = knownSpecimen(key);
            if (!stack.isEmpty()) {
                addMatch(rows, term, specimenTarget(key, stack), materialName(key, stack));
            }
        }
        rows.sort(Comparator.comparing(row -> row.label().getString(), String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(rows);
    }

    private static void addMatch(List<Row> rows, String term, Target target, Component label) {
        if (label.getString().toLowerCase(Locale.ROOT).contains(term)) rows.add(new Row(target, label));
    }

    private static Component materialName(String key, ItemStack stack) {
        Component name = CodexIdentification.name(stack);
        return key.endsWith("/active") ? Component.translatable("tooltip.forbidden_hex.forged_heavy.activated", name) : name;
    }

    private static Target specimenTarget(String key, ItemStack stack) {
        var article = CodexIdentification.article(stack);
        return new Target(article == null ? CODEX : article.chapter(), SPECIMEN + key, 0);
    }

    private static ItemStack knownSpecimen(String key) {
        if (!key.contains(":") || !CodexHeldIndex.knownMaterialKeys().contains(key)
                || !CodexHeldIndex.knowsMaterial(key)) return ItemStack.EMPTY;
        return CodexIdentification.specimen(key);
    }

    static Target capture(View view) {
        if (!CodexHeldIndex.ready()) return null;
        if (view.level() == Level.SPECIMEN) {
            var stack = knownSpecimen(view.material());
            return stack.isEmpty() ? null : specimenTarget(view.material(), stack);
        }
        if (view.level() != Level.BODY || view.volume() < 0 || view.volume() >= CodexHeldIndex.volumes()
                || view.entry() < 0 || view.entry() >= CodexHeldIndex.size(view.volume()) || view.page() < 0) return null;
        Entry entry = CodexHeldIndex.entry(view.volume(), view.entry());
        if (!entry.state().readable()) return null;
        ResourceLocation chapter = entry.node().id();
        int prose = CodexHeldPages.proseSpreads(entry);
        if (view.page() < prose) return CodexHeldPages.readableProseSpread(entry, view.page())
                ? new Target(chapter, PROSE, view.page()) : null;
        int index = view.page() - prose;
        var appendices = CodexHeldPages.appendices(entry);
        if (index < appendices.size()) {
            String key = CodexIdentification.materialKey(appendices.get(index));
            return CodexHeldIndex.knowsMaterial(key) ? new Target(chapter, APPENDIX + key, 0) : null;
        }
        index -= appendices.size();
        if (CodexSourceAltarPage.applies(entry)) {
            if (index == 0) return new Target(chapter, SOURCE_ALTAR, 0);
            index--;
        }
        int prefix = CodexHeldReferencePages.prefixFaces(entry);
        if (readablePrefix(entry, index, prefix)) return new Target(chapter, PREFIX, index);
        var references = CodexHeldReferencePages.references(entry);
        int first = 2 * index - prefix;
        for (int i = Math.max(first, 0); i < references.size() && i <= first + 1; i++) {
            var key = references.get(i).key();
            if (key == null) continue;
            int occurrence = 0;
            for (int j = 0; j < i; j++) {
                if (key.equals(references.get(j).key())) occurrence++;
            }
            if (CodexHeldReferencePages.spread(entry, key, occurrence) != view.page()) continue;
            return new Target(chapter, REFERENCE + key.kind().name().toLowerCase(Locale.ROOT) + "/" + key.id(), occurrence);
        }
        return null;
    }

    static View resolve(Target target) {
        if (!CodexHeldIndex.ready() || target == null || target.chapter() == null
                || target.anchor() == null || target.spread() < 0) return null;
        if (target.anchor().equals(PREFIX)) {
            if (target.chapter().equals(CodexGuideReferences.id("words"))) {
                target = CodexWordPages.legacyTarget(target.spread());
                if (target == null) return null;
            } else if (target.chapter().equals(CodexGuideReferences.id("ritual"))) {
                target = new Target(CodexGuideReferences.id("ritual_layout"), PREFIX, target.spread());
            } else if (target.chapter().equals(CodexGuideReferences.id("life_fusion"))) {
                target = new Target(CodexGuideReferences.id("life_furnace_area"), PREFIX, target.spread());
            }
        }
        if (target.anchor().startsWith(REFERENCE)) {
            var key = CodexGuideReferences.Key.parse(target.anchor().substring(REFERENCE.length()));
            var owner = CodexTopicReferences.owner(target.chapter(), key);
            if (!owner.equals(target.chapter())) target = new Target(owner, target.anchor(), target.spread());
        }
        if (target.anchor().startsWith(APPENDIX)) {
            var owner = CodexTopicReferences.appendixOwner(target.chapter(), target.anchor().substring(APPENDIX.length()));
            if (!owner.equals(target.chapter())) target = new Target(owner, target.anchor(), target.spread());
        }
        View base = CodexHeldIndex.locate(target.chapter());
        if (base == null) return null;
        String anchor = target.anchor();
        if (anchor.startsWith(SPECIMEN)) {
            String key = anchor.substring(SPECIMEN.length());
            var stack = knownSpecimen(key);
            return !stack.isEmpty() && target.equals(specimenTarget(key, stack))
                    ? new View(Level.SPECIMEN, base.volume(), base.entry(), 0, key) : null;
        }
        Entry entry = CodexHeldIndex.entry(base.volume(), base.entry());
        if (!entry.state().readable()) return null;
        int page = resolvePage(target, entry);
        return page < 0 ? null : new View(Level.BODY, base.volume(), base.entry(), page);
    }

    private static int resolvePage(Target target, Entry entry) {
        String anchor = target.anchor();
        if (anchor.equals(ENTRY)) return entry.state() == CodexHeldIndex.State.KNOWN && target.spread() == 0 ? 0 : -1;
        if (anchor.equals(PROSE)) {
            for (int page = Math.min(target.spread(), CodexHeldPages.proseSpreads(entry) - 1); page >= 0; page--) {
                if (CodexHeldPages.readableProseSpread(entry, page)) return page;
            }
            return -1;
        }
        if (anchor.startsWith(APPENDIX) && target.spread() == 0) {
            String key = anchor.substring(APPENDIX.length());
            if (!CodexHeldIndex.knowsMaterial(key)) return -1;
            int page = CodexHeldPages.proseSpreads(entry);
            for (var stack : CodexHeldPages.appendices(entry)) {
                if (CodexIdentification.materialKey(stack).equals(key)) return page;
                page++;
            }
            return -1;
        }
        if (anchor.equals(SOURCE_ALTAR) && target.spread() == 0 && CodexSourceAltarPage.applies(entry)) {
            return CodexHeldPages.textSpreads(entry);
        }
        if (anchor.equals(PREFIX) && readablePrefix(entry, target.spread(), CodexHeldReferencePages.prefixFaces(entry))) {
            return CodexHeldPages.textSpreads(entry) + (CodexSourceAltarPage.applies(entry) ? 1 : 0) + target.spread();
        }
        if (anchor.startsWith(REFERENCE)) {
            var key = CodexGuideReferences.Key.parse(anchor.substring(REFERENCE.length()));
            if (key != null) return CodexHeldReferencePages.spread(entry, key, target.spread());
        }
        return -1;
    }

    private static boolean readablePrefix(Entry entry, int spread, int prefixFaces) {
        if (spread >= (prefixFaces + 1) / 2) return false;
        int words = CodexWordPages.count(entry);
        for (int face = spread * 2; face < Math.min(prefixFaces, spread * 2 + 2); face++) {
            if (face >= words || CodexWordPages.readable(entry, face)) return true;
        }
        return false;
    }

    static Row describe(Target target) {
        View view = resolve(target);
        if (view == null) return null;
        if (view.level() == Level.SPECIMEN || target.anchor().startsWith(APPENDIX)) {
            String key = view.level() == Level.SPECIMEN ? view.material() : target.anchor().substring(APPENDIX.length());
            return new Row(target, materialName(key, CodexIdentification.specimen(key)));
        }
        Entry entry = CodexHeldIndex.entry(view.volume(), view.entry());
        Component name = Component.translatable(entry.node().nameKey()).append(" · " + (view.page() * 2 + 1));
        return new Row(target, name);
    }
}
