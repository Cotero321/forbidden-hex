package com.example.akaishi.forbidden.material;

import com.example.akaishi.forbidden.ForbiddenItemTags;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Frozen material identities, separate from item registration and stack activation state. */
public final class MaterialCatalog {
    private static final String RESOURCE = "/data/forbidden_hex/materials/catalog_v4.json";
    private static final Catalog DATA = load();

    private MaterialCatalog() { }

    public static List<Entry> entries() { return List.copyOf(DATA.entries().values()); }

    public static List<Entry> families() {
        return DATA.entries().values().stream().filter(entry -> entry.parentId() == null).toList();
    }

    public static Entry entry(String dossierId) { return DATA.entries().get(dossierId); }

    public static String motherSha256() { return DATA.motherSha256(); }

    /** Only explicitly bound item ids resolve. An unregistered family never resolves to another item. */
    public static Entry familyForItem(ResourceLocation itemId) { return DATA.itemFamilies().get(itemId); }

    /** Rejects impossible activation states, including activated apex materials. */
    public static Entry identityForItem(ResourceLocation itemId, boolean activated) {
        Entry family = familyForItem(itemId);
        if (family == null) return null;
        if (family.activated()) return activated ? family : null;
        return activated ? entry(family.activationTarget()) : family;
    }

    private static Catalog load() {
        try (InputStream stream = MaterialCatalog.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) throw new IllegalStateException("Missing material catalog: " + RESOURCE);
            JsonObject root = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.get("schema_version").getAsInt() != 1) throw new IllegalStateException("Unsupported material catalog");
            Map<String, Entry> entries = new LinkedHashMap<>();
            for (JsonElement element : root.getAsJsonArray("materials")) {
                JsonObject row = element.getAsJsonObject();
                String boundId = nullableString(row, "item_id");
                Entry entry = new Entry(row.get("dossier_id").getAsString(), row.get("name").getAsString(),
                        Category.valueOf(row.get("category").getAsString().toUpperCase(Locale.ROOT)),
                        Tier.valueOf(row.get("tier").getAsString().toUpperCase(Locale.ROOT)),
                        row.get("activated").getAsBoolean(), nullableString(row, "parent_id"),
                        nullableString(row, "activation_target"),
                        boundId == null ? null : new ResourceLocation(boundId));
                if (entries.putIfAbsent(entry.dossierId(), entry) != null)
                    throw new IllegalStateException("Duplicate material identity: " + entry.dossierId());
            }
            Map<ResourceLocation, Entry> itemFamilies = new LinkedHashMap<>();
            for (Entry entry : entries.values()) {
                if (entry.parentId() != null) {
                    Entry parent = entries.get(entry.parentId());
                    if (parent == null || !entry.activated() || parent.activated()
                            || !entry.dossierId().equals(parent.activationTarget())
                            || entry.category() != parent.category() || entry.tier() != parent.tier()
                            || !java.util.Objects.equals(entry.itemId(), parent.itemId()))
                        throw new IllegalStateException("Invalid activation parent: " + entry.dossierId());
                } else if (entry.itemId() != null && itemFamilies.putIfAbsent(entry.itemId(), entry) != null) {
                    throw new IllegalStateException("Duplicate family item binding: " + entry.itemId());
                }
                if (entry.activationTarget() != null) {
                    Entry target = entries.get(entry.activationTarget());
                    if (target == null || !entry.dossierId().equals(target.parentId()) || entry.activated())
                        throw new IllegalStateException("Invalid activation target: " + entry.dossierId());
                }
            }
            return new Catalog(root.get("mother_sha256").getAsString(),
                    Collections.unmodifiableMap(entries), Collections.unmodifiableMap(itemFamilies));
        } catch (Exception exception) {
            throw new IllegalStateException("Cannot load frozen material identities", exception);
        }
    }

    private static String nullableString(JsonObject row, String field) {
        JsonElement value = row.get(field);
        return value == null || value.isJsonNull() ? null : value.getAsString();
    }

    public enum Category {
        METALS(ForbiddenItemTags.MATERIAL_METALS), LEATHERS(ForbiddenItemTags.MATERIAL_LEATHERS),
        THREADS(ForbiddenItemTags.MATERIAL_THREADS), SILKS(ForbiddenItemTags.MATERIAL_SILKS);

        private final TagKey<Item> tag;
        Category(TagKey<Item> tag) { this.tag = tag; }
        public TagKey<Item> tag() { return tag; }
        public TagKey<Item> tierTag(Tier tier) {
            return TagKey.create(Registries.ITEM, new ResourceLocation("forbidden_hex",
                    "materials/" + name().toLowerCase(Locale.ROOT) + "/" + tier.name().toLowerCase(Locale.ROOT)));
        }
    }

    public enum Tier {
        BASIC(ForbiddenItemTags.TIER_BASIC), INTERMEDIATE(ForbiddenItemTags.TIER_INTERMEDIATE),
        ADVANCED(ForbiddenItemTags.TIER_ADVANCED), ULTIMATE(ForbiddenItemTags.TIER_ULTIMATE),
        APEX(ForbiddenItemTags.TIER_APEX);

        private final TagKey<Item> tag;
        Tier(TagKey<Item> tag) { this.tag = tag; }
        public TagKey<Item> tag() { return tag; }
    }

    public record Entry(String dossierId, String name, Category category, Tier tier, boolean activated,
                        String parentId, String activationTarget, ResourceLocation itemId) { }

    private record Catalog(String motherSha256, Map<String, Entry> entries,
                           Map<ResourceLocation, Entry> itemFamilies) { }
}
