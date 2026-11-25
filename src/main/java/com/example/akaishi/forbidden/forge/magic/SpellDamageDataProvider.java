package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.magic.MagicDamageTypes;
import com.example.akaishi.forbidden.magic.rework.ReworkDamageTypes;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** 法术子类型及父级标签由主墨映射生成，避免注册和数据包名单分叉。 */
public final class SpellDamageDataProvider implements DataProvider {
    private final Path root;

    public SpellDamageDataProvider(PackOutput output) {
        root = output.getOutputFolder();
    }

    @Override
    public CompletableFuture<?> run(CachedOutput output) {
        List<CompletableFuture<?>> writes = new ArrayList<>();
        List<String> ordinary = new ArrayList<>();
        ordinary.add(MagicDamageTypes.SPELL.location().toString());
        MagicDamageTypes.INK_TYPES.values().stream().sorted(java.util.Comparator.comparing(key -> key.location().toString()))
                .forEach(key -> {
                    boolean psychic = key.equals(MagicDamageTypes.SPELL_PSYCHIC);
                    JsonObject type = new JsonObject();
                    type.addProperty("exhaustion", 0f);
                    type.addProperty("message_id", psychic ? "forbidden_hex.psychic" : "forbidden_hex.spell");
                    type.addProperty("scaling", psychic ? "always" : "when_caused_by_living_non_player");
                    writes.add(DataProvider.saveStable(output, type,
                            root.resolve("data/forbidden_hex/damage_type/" + key.location().getPath() + ".json")));
                    if (!psychic) ordinary.add(key.location().toString());
                });
        // Freeze the legacy family before extending magic resistance: the old family bypasses armor.
        List<String> legacyFamily = new ArrayList<>(ordinary);
        legacyFamily.add("forbidden_hex:spell_psychic");
        List<String> reworkOrdinary = new ArrayList<>();
        ReworkDamageTypes.INK_TYPES.entrySet().stream().sorted(java.util.Map.Entry.comparingByKey()).forEach(entry -> {
            boolean psychic=entry.getKey().equals("xing");
            JsonObject type=new JsonObject();
            type.addProperty("exhaustion",0f);
            type.addProperty("message_id",psychic?"forbidden_hex.psychic":"forbidden_hex.spell");
            type.addProperty("scaling","never");
            writes.add(DataProvider.saveStable(output,type,root.resolve("data/forbidden_hex/damage_type/"+entry.getValue().location().getPath()+".json")));
            if (!psychic) reworkOrdinary.add(entry.getValue().location().toString());
        });
        ordinary.add("#forbidden_hex:rework_spell_ordinary");
        writes.add(tag(output, "magic_resistible", ordinary));
        writes.add(tag(output, "spell", legacyFamily));
        writes.add(tag(output, "rework_spell_ordinary", reworkOrdinary));
        writes.add(tag(output, "rework_spell", List.of("#forbidden_hex:rework_spell_ordinary", "forbidden_hex:rework_spell_psychic")));
        writes.add(tag(output, "psychic", List.of("forbidden_hex:psychic", "forbidden_hex:spell_psychic", "forbidden_hex:rework_spell_psychic")));
        return CompletableFuture.allOf(writes.toArray(CompletableFuture[]::new));
    }

    private CompletableFuture<?> tag(CachedOutput output, String name, List<String> entries) {
        JsonObject tag = new JsonObject();
        tag.addProperty("replace", false);
        JsonArray values = new JsonArray();
        entries.forEach(values::add);
        tag.add("values", values);
        return DataProvider.saveStable(output, tag, root.resolve("data/forbidden_hex/tags/damage_type/" + name + ".json"));
    }

    @Override
    public String getName() {
        return "Forbidden Hex spell damage types";
    }
}
