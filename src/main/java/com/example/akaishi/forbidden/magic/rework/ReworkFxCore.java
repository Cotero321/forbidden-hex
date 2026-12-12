package com.example.akaishi.forbidden.magic.rework;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.zip.CRC32;

public final class ReworkFxCore {
    public static final String CORE_TAG = "ReworkFxV3";

    private ReworkFxCore() {}

    public static CompoundTag snapshot(ReworkPlanCompiler.Request request) {
        var tag = new CompoundTag();
        tag.putInt("version", ReworkWordCatalog.SEMANTIC_VERSION);
        tag.put("words", strings(request.syntax().tokens()));
        var stages = new CompoundTag();
        request.syntax().effectStages().forEach(stages::putInt);
        tag.put("stages", stages);
        tag.put("ramp", strings(request.syntax().rampEffects().stream().sorted().toList()));
        tag.putString("source", request.sourceId());
        var inks = new CompoundTag();
        request.wordInks().forEach(inks::putString);
        tag.put("inks", inks);
        var capacities = new CompoundTag();
        request.targetCapacities().forEach(capacities::putInt);
        tag.put("capacities", capacities);
        tag.put("parts", strings(request.wand().parts().stream().map(ReworkPartCatalog.Part::id).toList()));
        tag.putInt("packages", request.channelPackages());
        tag.putInt("charged", request.chargedTicks());
        tag.putString("sanNumerator",request.sanityFraction().numerator().toString());
        tag.putString("sanDenominator",request.sanityFraction().denominator().toString());
        tag.putBoolean("third", request.thirdSubmission());
        tag.put("variants", strings(request.selectedVariants().stream().map(Enum::name).sorted().toList()));
        return tag;
    }

    public static int digest(CompoundTag snapshot) {
        var checksum = new CRC32();
        checksum.update(snapshot.getAsString().getBytes(StandardCharsets.UTF_8));
        return (int) checksum.getValue();
    }

    public static ReworkFxDescriptor compile(CompoundTag tag) {
        if (tag.getInt("version") != ReworkWordCatalog.SEMANTIC_VERSION) throw new IllegalArgumentException("Visual core version");
        var parts = list(tag, "parts", 3);
        if (parts.size() != 3) throw new IllegalArgumentException("Visual core parts");
        var syntax = new ReworkSpellNormalizer.Request(list(tag, "words", ReworkSpellNormalizer.MAX_INPUT_TOKENS),
                integers(tag.getCompound("stages")), Set.copyOf(list(tag, "ramp", 2)));
        var inks = tag.getCompound("inks");
        if (inks.size() > 8) throw new IllegalArgumentException("Visual core inks");
        var variants = list(tag,"variants",1).stream().map(ReworkWandProfile.PlanCapability::valueOf).collect(Collectors.toSet());
        var request = new ReworkPlanCompiler.Request(syntax, ReworkWandProfile.of(parts.get(0),parts.get(1),parts.get(2)),
                tag.getString("source"), inks.getAllKeys().stream().collect(Collectors.toMap(key -> key, inks::getString)),
                integers(tag.getCompound("capacities")), tag.getInt("packages"), tag.getInt("charged"), sanity(tag),
                tag.getBoolean("third"), variants);
        return ReworkFxDescriptor.compile(ReworkPlanCompiler.compile(request), request.wordInks());
    }

    private static ExactValue sanity(CompoundTag tag) {
        if (!tag.contains("sanNumerator") && !tag.contains("sanDenominator")) return ExactValue.ONE;
        String numerator=tag.getString("sanNumerator"), denominator=tag.getString("sanDenominator");
        if (numerator.length()>256 || denominator.length()>256) throw new IllegalArgumentException("Visual SAN fraction");
        return ExactValue.of(new java.math.BigInteger(numerator),new java.math.BigInteger(denominator));
    }

    private static Map<String,Integer> integers(CompoundTag tag) {
        if (tag.size() > 2) throw new IllegalArgumentException("Visual core effect count");
        var result = new TreeMap<String,Integer>();
        tag.getAllKeys().forEach(key -> result.put(key,tag.getInt(key)));
        return result;
    }

    private static ListTag strings(Collection<String> values) {
        var list = new ListTag();
        values.forEach(value -> list.add(StringTag.valueOf(value)));
        return list;
    }

    private static List<String> list(CompoundTag tag, String key, int max) {
        var list = tag.getList(key, Tag.TAG_STRING);
        if (list.size() > max) throw new IllegalArgumentException("Visual core list size");
        return list.stream().map(Tag::getAsString).toList();
    }
}
