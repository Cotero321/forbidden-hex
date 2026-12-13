package com.example.akaishi.forbidden.magic.rework;

import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.MainDelivery;
import java.util.List;
import java.util.Map;

public record ReworkFxDescriptor(String source, String tip, String handle, String core, String delivery,
                                 List<Layer> shapes, List<Layer> timing, List<Layer> modifiers,
                                 List<Effect> effects, int windupTicks, List<WordCue> words, Map<String,String> inks,
                                 boolean singleTarget) {
    public enum Anchor { OUTLET, CARRIER, CONTACT, TARGET, FIELD, LINK, OWNER }
    public enum Trigger { COMMIT, CHARGING, DELIVERY, PAID_PULSE, CONTACT, APPLIED, STATE, ARM, TURN, BOUNCE }
    public enum Audience { NEARBY, OWNER, AUTHORIZED }
    public record WordCue(String id, Layer layer, Anchor anchor, Trigger trigger, Audience audience) {}
    public record Layer(String primitive, double size, double width, int ticks, int count) {}
    public record Effect(String word, Layer motif, String ink, String texture, boolean darkBody, int stage,
                         ReworkSpatialPlan.Spatial space, ReworkSchedule.Schedule clock, int durationTicks) {}
    public record Emphasis(float alpha, float scale) {}

    public Emphasis emphasis(int effectIndex, int targetId, int primaryTargetId) {
        return effectIndex>0 && targetId>=0 && targetId==primaryTargetId ? new Emphasis(.5f,.7f) : new Emphasis(1,1);
    }

    private static final Map<String,String> TEXTURES = Map.ofEntries(Map.entry("chi","comet"), Map.entry("rang","shard"),
            Map.entry("ju","streak"), Map.entry("man","wisp"), Map.entry("shi","spray"), Map.entry("xu","rune"),
            Map.entry("hun","spark"), Map.entry("yuan","shard"), Map.entry("yao","glow"), Map.entry("an","wisp"), Map.entry("xing","filament"));

    public static String texture(String ink) { return TEXTURES.getOrDefault(ink,"glow"); }
    public static boolean darkBody(String ink) { return List.of("yuan","an","rang","shi").contains(ink); }

    public static WordCue wordCue(ReworkWordCatalog.Word word) {
        var traits = word.traits();
        if (traits == null) throw new IllegalArgumentException("Missing visual anchor: " + word.id());
        return new WordCue(word.id(), traits.layer(), traits.anchor(), traits.trigger(), traits.audience());
    }

    public static ReworkFxDescriptor compile(ReworkCompiledPlan plan) {
        return compile(plan, Map.of());
    }

    static ReworkFxDescriptor compile(ReworkCompiledPlan plan, Map<String,String> inks) {
        var syntax = plan.syntax();
        var parts = plan.wand().parts();
        var effects = plan.effects().stream().map(effect -> {
            String ink = effect.context().wordInk().id();
            return new Effect(effect.word().id(), layer(effect.word().label()), ink, texture(ink),
                    darkBody(ink), effect.stage(), effect.spatial(), effect.schedule(),
                    effect.output().finalDurationTicks());
        }).toList();
        return new ReworkFxDescriptor(plan.sourceId(), parts.get(0).id(), parts.get(1).id(), parts.get(2).id(),
                syntax.mainDelivery().label(), layers(syntax.shapes()), layers(syntax.timing()), layers(syntax.modifiers()), effects, plan.windupTicks(),
                syntax.normalizedWords().stream().map(ReworkFxDescriptor::wordCue).toList(), Map.copyOf(inks), syntax.single());
    }

    public Layer carrier() { return layer(delivery); }

    private static List<Layer> layers(List<ReworkWordCatalog.Word> words) {
        return words.stream().map(word -> layer(word.label())).toList();
    }

    /** 词的图层取自词表；三个投送族名没有对应词，保留中性占位图层。 */
    public static Layer layer(String label) {
        var word = ReworkWordCatalog.byLabel(label);
        if (word != null) return word.traits().layer();
        var delivery = MainDelivery.of(label);
        if (delivery == MainDelivery.SELF || delivery == MainDelivery.FRONT || delivery == MainDelivery.SELF_PULSE)
            return new Layer(label, 1, 0, 0, 1);
        throw new IllegalArgumentException("Unknown visual word: " + label);
    }
}
