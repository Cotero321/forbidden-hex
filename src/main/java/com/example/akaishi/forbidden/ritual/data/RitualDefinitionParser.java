package com.example.akaishi.forbidden.ritual.data;

import com.example.akaishi.forbidden.ritual.RitualCategory;
import com.example.akaishi.forbidden.ritual.ManuscriptRites;
import com.example.akaishi.forbidden.ritual.RitualStabilizerKind;
import com.example.akaishi.forbidden.ritual.RitualTrait;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition.Bonus;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition.Conditions;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition.Fx;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition.Offering;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition.Outcome;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition.Stage;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition.Success;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * 仪式 JSON → {@link RitualDefinition}。任何不合法的地方抛 {@link RitualDataException}，消息带字段路径。
 * 规则：未知字段直接拒绝（拼错字段名不能被悄悄忽略）；数值给出范围；引用的物品、方块、生物必须存在。
 */
public final class RitualDefinitionParser {
    public static final int MAX_STAGES = 8;
    public static final int MAX_OUTCOMES = 8;
    public static final int DEFAULT_HOLD_TICKS = 1200;

    /** 数据校验失败。重载时捕获、写日志并跳过该仪式，不会让存档崩溃。 */
    public static final class RitualDataException extends RuntimeException {
        public RitualDataException(String message) {
            super(message);
        }
    }

    /** 引用校验的接缝：测试可以替换成假实现。 */
    public interface References {
        boolean item(ResourceLocation id);

        boolean block(ResourceLocation id);

        boolean entity(ResourceLocation id);
    }

    private static final ResourceLocation AIR = new ResourceLocation("minecraft", "air");

    public static final References BUILT_IN = new References() {
        @Override
        public boolean item(ResourceLocation id) {
            return !AIR.equals(id) && BuiltInRegistries.ITEM.containsKey(id);
        }

        @Override
        public boolean block(ResourceLocation id) {
            return !AIR.equals(id) && BuiltInRegistries.BLOCK.containsKey(id);
        }

        @Override
        public boolean entity(ResourceLocation id) {
            return BuiltInRegistries.ENTITY_TYPE.containsKey(id);
        }
    };

    private RitualDefinitionParser() {
    }

    public static RitualDefinition parse(ResourceLocation id, JsonElement json, References refs) {
        final String root = "$";
        JsonObject o = asObject(json, root);
        only(o, root, "id", "category", "center_item", "unlock_key", "conditions", "success", "stages", "fail_at_stage",
                "hold_ticks", "san_loss", "outcomes");
        if (o.has("id")) {
            ResourceLocation declared = location(string(o, root, "id"), at(root, "id"));
            if (!declared.equals(id)) throw fail(at(root, "id"), "must equal the file id " + id);
        }
        RitualCategory category = byId(RitualCategory.values(), RitualCategory::id, string(o, root, "category"),
                at(root, "category"), "category");
        ResourceLocation centerItem = reference(o, root, "center_item", refs::item, "item");
        String unlock = optString(o, root, "unlock_key");
        ResourceLocation unlockKey = unlock == null ? null : location(unlock, at(root, "unlock_key"));
        Conditions conditions = conditions(o, root);
        Success success = success(o, root);
        List<Stage> stages = stages(o, root, refs);
        int failAt = integer(o, root, "fail_at_stage", 1, stages.size(), stages.size());
        int hold = integer(o, root, "hold_ticks", 0, 72000, DEFAULT_HOLD_TICKS);
        int san = integer(o, root, "san_loss", 0, 100, 0);
        List<Outcome> outcomes = outcomes(o, root);
        Outcome primary = outcomes.get(0);
        if (primary instanceof Outcome.Manuscript rite && ManuscriptRites.category(rite.type()) != category)
            throw fail(at(root, "category"), "incorrect circle for " + rite.type());
        if (primary instanceof Outcome.Recall || primary instanceof Outcome.FollowBond
                || primary instanceof Outcome.Swap || primary instanceof Outcome.MutationFeather
                || primary instanceof Outcome.BoundWound || primary instanceof Outcome.WitheringCurse) {
            ResourceLocation pact = new ResourceLocation("forbidden_hex", "forbidden_hex_life_pact");
            long credentials = stages.get(0).offerings().stream()
                    .filter(offering -> offering instanceof Offering.Credential credential && credential.id().equals(pact)).count();
            if (credentials != 1) throw fail(at(root, "stages"), "pact outcomes require one Life Pact credential in stage one");
            for (Stage stage : stages) {
                if (stage.offerings().stream().anyMatch(offering -> offering instanceof Offering.Item item && item.id().equals(pact))) {
                    throw fail(at(root, "stages"), "pact outcomes must not consume a Life Pact");
                }
            }
        }
        // Freeze the same canonical ID and recipe for in-flight runs and authorized diagram snapshots.
        JsonObject recipe = o.deepCopy();
        recipe.addProperty("id", id.toString());
        return new RitualDefinition(id, category, centerItem, unlockKey, conditions, success, stages, failAt, hold, san,
                outcomes, recipe.toString());
    }

    /**
     * 识别冲突：返回每个与别人识别组合相同的仪式 id，以及与它冲突的其他 id。
     * 调用方应把这些仪式全部跳过（不保留先加载的那个），结果不依赖数据包加载顺序。
     */
    public static java.util.Map<ResourceLocation, java.util.List<ResourceLocation>> identityConflicts(
            java.util.Collection<RitualDefinition> definitions) {
        java.util.Map<RitualDefinition.Identity, java.util.List<ResourceLocation>> byIdentity = new java.util.HashMap<>();
        for (RitualDefinition def : definitions) {
            byIdentity.computeIfAbsent(def.identity(), ignored -> new java.util.ArrayList<>()).add(def.id());
        }
        java.util.Map<ResourceLocation, java.util.List<ResourceLocation>> conflicts = new java.util.TreeMap<>();
        for (java.util.List<ResourceLocation> ids : byIdentity.values()) {
            if (ids.size() < 2) continue;
            for (ResourceLocation id : ids) {
                conflicts.put(id, ids.stream().filter(other -> !other.equals(id)).sorted().toList());
            }
        }
        return conflicts;
    }

    // ------------------------------------------------------------------ 条件

    private static Conditions conditions(JsonObject root, String path) {
        if (!root.has("conditions")) return Conditions.NONE;
        String p = at(path, "conditions");
        JsonObject o = asObject(root.get("conditions"), p);
        only(o, p, "time", "weather", "moon_phase", "biomes", "dimensions", "start_only");
        String time = optString(o, p, "time");
        if (time != null && !time.equals("day") && !time.equals("night")) throw fail(at(p, "time"), "expected day or night");
        String weather = optString(o, p, "weather");
        if (weather != null && !Set.of("clear", "rain", "thunder").contains(weather)) {
            throw fail(at(p, "weather"), "expected clear, rain or thunder");
        }
        Set<Integer> phases = new TreeSet<>();
        if (o.has("moon_phase")) {
            JsonArray array = asArray(o.get("moon_phase"), at(p, "moon_phase"));
            for (int i = 0; i < array.size(); i++) phases.add(integer(array.get(i), at(at(p, "moon_phase"), i), 0, 7));
        }
        Set<ResourceLocation> biomes = locations(o, p, "biomes");
        Set<ResourceLocation> dimensions = locations(o, p, "dimensions");
        Set<String> startOnly = new LinkedHashSet<>();
        if (o.has("start_only")) {
            JsonArray array = asArray(o.get("start_only"), at(p, "start_only"));
            for (int i = 0; i < array.size(); i++) {
                String ip = at(at(p, "start_only"), i);
                JsonElement e = array.get(i);
                if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) throw fail(ip, "expected a string");
                String name = e.getAsString();
                if (name.equals("start_only") || !Set.of("time", "weather", "moon_phase", "biomes", "dimensions").contains(name)) {
                    throw fail(ip, "unknown condition '" + name + "'");
                }
                if (!o.has(name)) throw fail(ip, "'" + name + "' is not set in this ritual's conditions");
                startOnly.add(name);
            }
        }
        return new Conditions(time, weather, Set.copyOf(phases), Set.copyOf(biomes), Set.copyOf(dimensions), Set.copyOf(startOnly));
    }

    // ------------------------------------------------------------------ 成功率

    private static Success success(JsonObject root, String path) {
        String p = at(path, "success");
        JsonObject o = asObject(required(root, path, "success"), p);
        only(o, p, "base", "cap", "per_stabilizer", "prefer_kind", "prefer_trait", "avoid_trait");
        double base = number(o, p, "base", 0, 1, null);
        double cap = number(o, p, "cap", 0, 1, 1.0);
        if (cap < base) throw fail(at(p, "cap"), "must not be below base");
        double per = number(o, p, "per_stabilizer", 0, 1, 0.0);
        return new Success(base, cap, per,
                bonuses(o, p, "prefer_kind", "kind", "bonus",
                        (text, ip) -> byId(RitualStabilizerKind.values(), RitualStabilizerKind::id, text, ip, "stabilizer kind")),
                bonuses(o, p, "prefer_trait", "trait", "bonus",
                        (text, ip) -> byId(RitualTrait.values(), RitualTrait::id, text, ip, "trait")),
                bonuses(o, p, "avoid_trait", "trait", "penalty",
                        (text, ip) -> byId(RitualTrait.values(), RitualTrait::id, text, ip, "trait")));
    }

    private static <E> List<Bonus<E>> bonuses(JsonObject o, String path, String key, String keyField, String valueField,
                                              BiFunction<String, String, E> lookup) {
        if (!o.has(key)) return List.of();
        String p = at(path, key);
        JsonArray array = asArray(o.get(key), p);
        List<Bonus<E>> result = new ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            String ip = at(p, i);
            JsonObject entry = asObject(array.get(i), ip);
            only(entry, ip, keyField, valueField);
            E value = lookup.apply(string(entry, ip, keyField), at(ip, keyField));
            result.add(new Bonus<>(value, number(entry, ip, valueField, 0, 1, null)));
        }
        return List.copyOf(result);
    }

    // ------------------------------------------------------------------ 阶段与祭品

    private static List<Stage> stages(JsonObject root, String path, References refs) {
        String p = at(path, "stages");
        JsonArray array = asArray(required(root, path, "stages"), p);
        if (array.isEmpty() || array.size() > MAX_STAGES) throw fail(p, "expected 1 to " + MAX_STAGES + " stages");
        List<Stage> result = new ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            String sp = at(p, i);
            JsonObject s = asObject(array.get(i), sp);
            only(s, sp, "duration_s", "energy_per_s", "offerings", "fx");
            int duration = integer(s, sp, "duration_s", 1, 3600, null);
            int energy = integer(s, sp, "energy_per_s", 0, 64, null);
            List<Offering> offerings = offerings(s, sp, refs);
            int items = 0;
            for (Offering offering : offerings) {
                if (offering instanceof Offering.Item item) items += item.count();
                else if (offering instanceof Offering.Credential) items++;
            }
            // 每座基座只放 1 件，共 8 座
            if (items > 8) throw fail(at(sp, "offerings"), "item offerings need " + items + " pedestals, only 8 exist");
            result.add(new Stage(duration, energy, offerings, fx(s, sp)));
        }
        return List.copyOf(result);
    }

    private static Fx fx(JsonObject stage, String path) {
        if (!stage.has("fx")) return Fx.NONE;
        String p = at(path, "fx");
        JsonObject o = asObject(stage.get("fx"), p);
        only(o, p, "effect", "sound");
        return new Fx(optString(o, p, "effect"), optString(o, p, "sound"));
    }

    private static List<Offering> offerings(JsonObject stage, String path, References refs) {
        if (!stage.has("offerings")) return List.of();
        String p = at(path, "offerings");
        JsonArray array = asArray(stage.get("offerings"), p);
        List<Offering> result = new ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            String op = at(p, i);
            JsonObject o = asObject(array.get(i), op);
            String type = string(o, op, "type");
            switch (type) {
                case "item" -> {
                    only(o, op, "type", "id", "count");
                    ResourceLocation id = reference(o, op, "id", refs::item, "item");
                    result.add(new Offering.Item(id, integer(o, op, "count", 1, 64, 1)));
                }
                case "credential" -> {
                    only(o, op, "type", "id");
                    ResourceLocation id = reference(o, op, "id", refs::item, "item");
                    result.add(new Offering.Credential(id));
                }
                case "block" -> {
                    only(o, op, "type", "id", "offset");
                    ResourceLocation id = reference(o, op, "id", refs::block, "block");
                    String offsetPath = at(op, "offset");
                    JsonArray offset = asArray(required(o, op, "offset"), offsetPath);
                    if (offset.size() != 3) throw fail(offsetPath, "expected [x, y, z]");
                    int[] xyz = new int[3];
                    for (int k = 0; k < 3; k++) xyz[k] = integer(offset.get(k), at(offsetPath, k), -8, 8);
                    result.add(new Offering.Block(id, xyz));
                }
                case "entity" -> {
                    only(o, op, "type", "id", "count");
                    ResourceLocation id = reference(o, op, "id", refs::entity, "entity type");
                    result.add(new Offering.Entity(id, integer(o, op, "count", 1, 16, 1)));
                }
                case "health" -> {
                    only(o, op, "type", "amount");
                    result.add(new Offering.Health((float) number(o, op, "amount", 0.5, 40, null)));
                }
                default -> throw fail(at(op, "type"), "unknown offering type '" + type + "'");
            }
        }
        return List.copyOf(result);
    }

    private static ResourceLocation reference(JsonObject o, String path, String key,
                                              java.util.function.Predicate<ResourceLocation> exists, String what) {
        ResourceLocation id = location(string(o, path, key), at(path, key));
        if (!exists.test(id)) throw fail(at(path, key), "unknown " + what + " '" + id + "'");
        return id;
    }

    // ------------------------------------------------------------------ 产出

    private static List<Outcome> outcomes(JsonObject root, String path) {
        String p = at(path, "outcomes");
        JsonArray array = asArray(required(root, path, "outcomes"), p);
        if (array.isEmpty() || array.size() > MAX_OUTCOMES) throw fail(p, "expected 1 to " + MAX_OUTCOMES + " outcomes");
        List<Outcome> result = new ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            String op = at(p, i);
            JsonObject o = asObject(array.get(i), op);
            String type = string(o, op, "type");
            switch (type) {
                case "set_time" -> {
                    only(o, op, "type", "time", "dimension");
                    String dim = optString(o, op, "dimension");
                    result.add(new Outcome.SetTime(integer(o, op, "time", 0, 23999, null),
                            dim == null ? new ResourceLocation("minecraft", "overworld") : location(dim, at(op, "dimension"))));
                }
                case "lightning" -> {
                    only(o, op, "type", "count", "interval_ticks", "min_radius", "max_radius", "avoid_player_radius",
                            "retries", "ignite");
                    int min = integer(o, op, "min_radius", 0, 64, 6);
                    int max = integer(o, op, "max_radius", 0, 64, 12);
                    if (max < min) throw fail(at(op, "max_radius"), "must not be below min_radius");
                    result.add(new Outcome.Lightning(integer(o, op, "count", 1, 16, 1),
                            integer(o, op, "interval_ticks", 0, 200, 10), min, max,
                            integer(o, op, "avoid_player_radius", 0, 16, 4), integer(o, op, "retries", 0, 32, 8),
                            bool(o, op, "ignite", true)));
                }
                case "teleport" -> {
                    only(o, op, "type", "destination", "targets", "radius", "policy");
                    String destination = string(o, op, "destination");
                    if (!destination.equals("respawn")) throw fail(at(op, "destination"), "expected respawn");
                    String targets = optString(o, op, "targets");
                    if (targets == null) targets = "initiator";
                    if (!targets.equals("initiator")) {
                        throw fail(at(op, "targets"), "unsupported target '" + targets + "'; only initiator is implemented");
                    }
                    if (o.has("radius")) throw fail(at(op, "radius"), "not supported for initiator");
                    String policy = string(o, op, "policy");
                    Outcome.TravelPolicy travel = switch (policy) {
                        case "distance" -> Outcome.TravelPolicy.DISTANCE;
                        case "fixed" -> Outcome.TravelPolicy.FIXED;
                        default -> throw fail(at(op, "policy"), "expected distance or fixed");
                    };
                    if (travel == Outcome.TravelPolicy.DISTANCE && array.size() != 1) {
                        throw fail(at(op, "policy"), "distance teleport must be the sole outcome");
                    }
                    result.add(new Outcome.Teleport(destination, targets, 3, travel));
                }
                case "recall", "follow_bond", "swap" -> {
                    only(o, op, "type");
                    if (array.size() != 1) throw fail(p, type + " must be the sole outcome");
                    result.add(switch (type) {
                        case "recall" -> new Outcome.Recall();
                        case "follow_bond" -> new Outcome.FollowBond();
                        default -> new Outcome.Swap();
                    });
                }
                case "mutation_feather" -> {
                    only(o, op, "type", "duration_s");
                    if (array.size() != 1) throw fail(p, type + " must be the sole outcome");
                    result.add(new Outcome.MutationFeather(integer(o, op, "duration_s", 1, 3600, null)));
                }
                case "life_drain" -> {
                    only(o, op, "type", "donor_radius", "half_hp_per_s", "max_total_half_hp");
                    if (array.size() != 1) throw fail(p, type + " must be the sole outcome");
                    result.add(new Outcome.LifeDrain(integer(o, op, "donor_radius", 1, 16, null),
                            integer(o, op, "half_hp_per_s", 1, 2, null),
                            integer(o, op, "max_total_half_hp", 1, 20, null)));
                }
                case "infernal_empower" -> {
                    only(o, op, "type", "radius", "duration_s", "energy_per_s");
                    if (array.size() != 1) throw fail(p, type + " must be the sole outcome");
                    result.add(new Outcome.InfernalEmpower(integer(o, op, "radius", 1, 16, null),
                            integer(o, op, "duration_s", 1, 3600, null),
                            integer(o, op, "energy_per_s", 1, 64, null)));
                }
                case "bound_wound" -> {
                    only(o, op, "type", "radius", "amount_half_hp");
                    if (array.size() != 1) throw fail(p, type + " must be the sole outcome");
                    result.add(new Outcome.BoundWound(integer(o, op, "amount_half_hp", 1, 16, null),
                            integer(o, op, "radius", 1, 64, null)));
                }
                case "withering_curse" -> {
                    only(o, op, "type", "radius", "duration_s");
                    if (array.size() != 1) throw fail(p, type + " must be the sole outcome");
                    result.add(new Outcome.WitheringCurse(integer(o, op, "radius", 1, 64, null),
                            integer(o, op, "duration_s", 1, 3600, null)));
                }
                case "weather" -> {
                    only(o, op, "type", "target", "duration_s");
                    if (array.size() != 1) throw fail(p, "weather must be the sole outcome");
                    String target = string(o, op, "target");
                    if (!target.equals("rain") && !target.equals("clear")) {
                        throw fail(at(op, "target"), "expected rain or clear");
                    }
                    result.add(new Outcome.Weather(target.equals("rain"),
                            integer(o, op, "duration_s", 1, 3600, null)));
                }
                case "life_energy" -> {
                    only(o, op, "type", "donor_radius", "altar_radius", "half_hp_per_s", "units_per_half_hp", "donors");
                    if (array.size() != 1) throw fail(p, "life_energy must be the sole outcome");
                    JsonArray donors = asArray(required(o, op, "donors"), at(op, "donors"));
                    if (donors.isEmpty() || donors.size() > 32) throw fail(at(op, "donors"), "expected 1 to 32 donors");
                    Set<ResourceLocation> whitelist = new java.util.HashSet<>();
                    for (int j = 0; j < donors.size(); j++) {
                        String key = at(at(op, "donors"), j);
                        JsonElement element = donors.get(j);
                        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
                            throw fail(key, "expected a string");
                        }
                        ResourceLocation donor = location(element.getAsString(), key);
                        if (!BuiltInRegistries.ENTITY_TYPE.containsKey(donor) || !whitelist.add(donor)) {
                            throw fail(key, "unknown or duplicate donor");
                        }
                    }
                    result.add(new Outcome.LifeEnergy(integer(o, op, "donor_radius", 1, 16, null),
                            integer(o, op, "altar_radius", 1, 64, null),
                            integer(o, op, "half_hp_per_s", 1, 20, null),
                            integer(o, op, "units_per_half_hp", 1, 1000, null), Set.copyOf(whitelist)));
                }
                case "summon_chimera" -> {
                    only(o, op, "type");
                    if (array.size() != 1) throw fail(p, "summon_chimera must be the sole outcome");
                    result.add(new Outcome.SummonChimera());
                }
                default -> {
                    if (!ManuscriptRites.ids().contains(type)) throw fail(at(op, "type"), "unknown outcome '" + type + "'");
                    only(o, op, "type");
                    if (array.size() != 1) throw fail(p, type + " must be the sole outcome");
                    result.add(new Outcome.Manuscript(type));
                }
            }
        }
        return List.copyOf(result);
    }

    // ------------------------------------------------------------------ 读取工具

    private static String at(String path, String key) {
        return path + "." + key;
    }

    private static String at(String path, int index) {
        return path + "[" + index + "]";
    }

    private static RitualDataException fail(String path, String message) {
        return new RitualDataException(path + ": " + message);
    }

    private static JsonObject asObject(JsonElement e, String path) {
        if (e == null || !e.isJsonObject()) throw fail(path, "expected an object");
        return e.getAsJsonObject();
    }

    private static JsonArray asArray(JsonElement e, String path) {
        if (e == null || !e.isJsonArray()) throw fail(path, "expected an array");
        return e.getAsJsonArray();
    }

    private static void only(JsonObject o, String path, String... allowed) {
        Set<String> keys = Set.of(allowed);
        for (String key : o.keySet()) if (!keys.contains(key)) throw fail(at(path, key), "unknown field");
    }

    private static JsonElement required(JsonObject o, String path, String key) {
        JsonElement e = o.get(key);
        if (e == null || e.isJsonNull()) throw fail(at(path, key), "missing");
        return e;
    }

    private static String string(JsonObject o, String path, String key) {
        JsonElement e = required(o, path, key);
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) throw fail(at(path, key), "expected a string");
        return e.getAsString();
    }

    private static String optString(JsonObject o, String path, String key) {
        return o.has(key) ? string(o, path, key) : null;
    }

    private static double number(JsonElement e, String path, double min, double max) {
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) throw fail(path, "expected a number");
        double v = e.getAsDouble();
        if (!Double.isFinite(v) || v < min || v > max) throw fail(path, "must be between " + min + " and " + max);
        return v;
    }

    private static int integer(JsonElement e, String path, int min, int max) {
        double v = number(e, path, min, max);
        if (v != Math.rint(v)) throw fail(path, "expected an integer");
        return (int) v;
    }

    private static double number(JsonObject o, String path, String key, double min, double max, Double fallback) {
        JsonElement e = o.get(key);
        if (e == null) {
            if (fallback == null) throw fail(at(path, key), "missing");
            return fallback;
        }
        return number(e, at(path, key), min, max);
    }

    private static int integer(JsonObject o, String path, String key, int min, int max, Integer fallback) {
        JsonElement e = o.get(key);
        if (e == null) {
            if (fallback == null) throw fail(at(path, key), "missing");
            return fallback;
        }
        return integer(e, at(path, key), min, max);
    }

    private static boolean bool(JsonObject o, String path, String key, boolean fallback) {
        JsonElement e = o.get(key);
        if (e == null) return fallback;
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isBoolean()) throw fail(at(path, key), "expected true or false");
        return e.getAsBoolean();
    }

    private static ResourceLocation location(String text, String path) {
        ResourceLocation id = ResourceLocation.tryParse(text);
        if (id == null) throw fail(path, "invalid identifier '" + text + "'");
        return id;
    }

    private static Set<ResourceLocation> locations(JsonObject o, String path, String key) {
        Set<ResourceLocation> result = new LinkedHashSet<>();
        if (!o.has(key)) return result;
        String p = at(path, key);
        JsonArray array = asArray(o.get(key), p);
        for (int i = 0; i < array.size(); i++) {
            JsonElement e = array.get(i);
            if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) throw fail(at(p, i), "expected a string");
            result.add(location(e.getAsString(), at(p, i)));
        }
        return result;
    }

    private static <E> E byId(E[] values, Function<E, String> idOf, String text, String path, String what) {
        for (E value : values) if (idOf.apply(value).equals(text)) return value;
        throw fail(path, "unknown " + what + " '" + text + "'");
    }
}
