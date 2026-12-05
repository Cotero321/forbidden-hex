package com.example.akaishi.forbidden.cinematic;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.example.akaishi.forbidden.cinematic.CinematicDefinition.*;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class CinematicDefinitionLoader extends SimplePreparableReloadListener<Map<ResourceLocation, CinematicDefinition>> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new Gson();
    private static final FileToIdConverter FILES = FileToIdConverter.json("cinematics");
    private static final CinematicDefinitionLoader SERVER = new CinematicDefinitionLoader();
    private static volatile Map<ResourceLocation, CinematicDefinition> definitions = Map.of();

    private CinematicDefinitionLoader() {
    }

    @SubscribeEvent
    public static void addReloadListener(AddReloadListenerEvent event) {
        event.addListener(SERVER);
    }

    @SubscribeEvent
    public static void clear(ServerStoppedEvent event) {
        definitions = Map.of();
    }

    public static Set<ResourceLocation> ids() {
        return definitions.keySet();
    }

    public static Optional<CinematicDefinition> get(ResourceLocation id) {
        return Optional.ofNullable(definitions.get(id));
    }

    @Override
    protected Map<ResourceLocation, CinematicDefinition> prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, CinematicDefinition> loaded = new LinkedHashMap<>();
        FILES.listMatchingResources(manager).forEach((file, resource) -> {
            ResourceLocation id = FILES.fileToId(file);
            try (Reader reader = resource.openAsReader()) {
                loaded.put(id, parseDefinition(id, readObject(reader)));
            } catch (IOException | JsonParseException error) {
                LOGGER.error("Ignoring invalid cinematic definition {} from {}: {}", id, resource.sourcePackId(), error.getMessage());
            }
        });
        return Map.copyOf(loaded);
    }

    @Override
    protected void apply(Map<ResourceLocation, CinematicDefinition> loaded, ResourceManager manager, ProfilerFiller profiler) {
        definitions = loaded;
    }

    /** Call with the client's assets manager. Missing and malformed presentations allow the caller to fall back. */
    public static Optional<Presentation> loadPresentation(ResourceManager assets, ResourceLocation id) {
        var resource = assets.getResource(FILES.idToFile(id));
        if (resource.isEmpty()) {
            return Optional.empty();
        }
        try (Reader reader = resource.get().openAsReader()) {
            return Optional.of(parsePresentation(id, readObject(reader)));
        } catch (IOException | JsonParseException error) {
            LOGGER.warn("Ignoring invalid cinematic presentation {} from {}: {}", id, resource.get().sourcePackId(), error.getMessage());
            return Optional.empty();
        }
    }

    public static CinematicDefinition parseDefinition(ResourceLocation id, JsonObject json) {
        Fields root = new Fields(json, id.toString());
        CinematicType type = root.choice("type", CinematicType.class);
        int duration = root.integer("duration_ticks", 1, Integer.MAX_VALUE);
        Fields roleFields = root.object("roles");
        Map<String, RoleSettings> roles = new LinkedHashMap<>();
        for (String name : roleFields.json.keySet()) {
            Fields role = roleFields.object(name);
            roles.put(name, new RoleSettings(role.bool("required", false), role.bool("decoy", false),
                    role.choice("lock", Lock.class, Lock.NONE),
                    role.choice("invulnerable", Invulnerability.class, Invulnerability.NONE)));
        }

        List<Viewer> viewers = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonElement element : root.array("viewers")) {
            String selector = root.text("viewers", element);
            if (!seen.add(selector)) {
                throw root.error("viewers", "duplicate selector " + selector);
            }
            if (selector.equals("prison_all")) {
                viewers.add(Viewer.Group.PRISON_ALL);
            } else if (roles.containsKey(selector)) {
                viewers.add(new Viewer.Actor(selector));
            } else {
                throw root.error("viewers", "unknown selector " + selector);
            }
        }
        if (viewers.isEmpty()) {
            throw root.error("viewers", "expected at least one viewer selector");
        }

        Fields skip = root.optionalObject("skip").orElseGet(() -> root.empty("skip"));
        List<CinematicEvent> events = events(root, duration);
        Map<String, Branch> branches = new LinkedHashMap<>();
        Fields branchFields = root.optionalObject("branches").orElseGet(() -> root.empty("branches"));
        for (String name : branchFields.json.keySet()) {
            Fields branch = branchFields.object(name);
            String from = branch.text("from_event");
            if (events.stream().noneMatch(event -> namesEvent(event, from))) {
                throw branch.error("from_event", "no main timeline event named " + from);
            }
            int branchDuration = branch.integer("duration_ticks", 1, Integer.MAX_VALUE);
            branches.put(name, new Branch(from, branch.text("clip"), branchDuration, events(branch, branchDuration)));
        }

        Fields endFields = root.optionalObject("end").orElseGet(() -> root.empty("end"));
        Map<String, Vec3> end = new LinkedHashMap<>();
        for (String key : endFields.json.keySet()) {
            if (!key.endsWith("_offset") || !roles.containsKey(key.substring(0, key.length() - "_offset".length()))) {
                throw endFields.error(key, "expected <declared_role>_offset");
            }
            end.put(key.substring(0, key.length() - "_offset".length()), endFields.vector(key));
        }

        return new CinematicDefinition(id, type, root.resource("animation"), root.text("clip"), duration,
                root.optionalInt("lead_in_ticks", 2, 0), roles, eligibility(root), viewers,
                new Skip(skip.choice("policy", SkipPolicy.class, SkipPolicy.AFTER_FIRST_VIEW),
                        skip.optionalInt("hold_ticks", 15, 1)), events, branches, end);
    }

    private static Eligibility eligibility(Fields root) {
        Fields eligibility = root.optionalObject("eligibility").orElseGet(() -> root.empty("eligibility"));
        Optional<Clearance> clearance = eligibility.optionalObject("clearance").map(fields ->
                new Clearance(fields.number("radius", 0, Double.MAX_VALUE), fields.number("height", 0, Double.MAX_VALUE)));
        return new Eligibility(eligibility.choices("victim_game_modes", GameType.class),
                eligibility.choices("forbid", Restriction.class), clearance);
    }

    private static List<CinematicEvent> events(Fields timeline, int duration) {
        List<CinematicEvent> events = new ArrayList<>();
        JsonArray entries = timeline.optionalArray("events");
        for (int i = 0; i < entries.size(); i++) {
            Fields event = timeline.object("events[" + i + "]", entries.get(i));
            int tick = event.integer("tick", 0, duration);
            CinematicEvent.Type type = event.choice("type", CinematicEvent.Type.class);
            boolean mandatory = event.bool("mandatory", false);
            if ((type == CinematicEvent.Type.KILL || type == CinematicEvent.Type.COMMIT_DEATH) && !mandatory) {
                throw event.error("mandatory", "lethal events must also run on skip");
            }
            if (event.has("name")) {
                event.text("name");
            }
            if (event.has("audience")) {
                event.choice("audience", CinematicEvent.Audience.class);
            }
            switch (type) {
                case DAMAGE -> {
                    event.number("amount_ratio", 0, 1);
                    event.number("min_remaining", 1, Double.MAX_VALUE);
                }
                case KILL -> event.resource("damage_type");
                case SOUND -> {
                    event.resource("sound");
                    if (event.has("volume")) event.number("volume", 0, 4);
                }
                default -> {
                }
            }
            JsonObject parameters = event.json.deepCopy();
            parameters.remove("tick");
            parameters.remove("type");
            parameters.remove("mandatory");
            events.add(new CinematicEvent(tick, type, mandatory, parameters));
        }
        events.sort(Comparator.comparingInt(CinematicEvent::tick));
        return events;
    }

    private static boolean namesEvent(CinematicEvent event, String name) {
        if (event.type().name().toLowerCase(Locale.ROOT).equals(name)) {
            return true;
        }
        JsonElement explicitName = event.parameters().get("name");
        return explicitName != null && explicitName.getAsString().equals(name);
    }

    public static Presentation parsePresentation(ResourceLocation id, JsonObject json) {
        Fields root = new Fields(json, id.toString());
        Optional<Letterbox> letterbox = root.optionalObject("letterbox").map(fields ->
                new Letterbox(fields.optionalInt("in_ticks", 0, 0), fields.optionalInt("out_ticks", 0, 0),
                        fields.number("ratio", 1, Double.MAX_VALUE)));
        Optional<Music> music = root.optionalObject("music").map(fields ->
                new Music(fields.resource("sound"), fields.optionalInt("fade_out_ticks", 0, 0)));
        List<Subtitle> subtitles = new ArrayList<>();
        JsonArray entries = root.optionalArray("subtitles");
        for (int i = 0; i < entries.size(); i++) {
            Fields subtitle = root.object("subtitles[" + i + "]", entries.get(i));
            int tick = subtitle.integer("tick", 0, Integer.MAX_VALUE - 1);
            subtitles.add(new Subtitle(tick, subtitle.integer("until", tick + 1, Integer.MAX_VALUE), subtitle.text("key")));
        }
        subtitles.sort(Comparator.comparingInt(Subtitle::tick));
        return new Presentation(id, root.resource("geo"), root.text("camera_bone"),
                root.has("lens_bone") ? Optional.of(root.text("lens_bone")) : Optional.empty(),
                root.has("base_fov") ? root.number("base_fov", 1, 179) : 70,
                root.choice("collision", Collision.class, Collision.NONE), letterbox,
                root.choices("hide", Hidden.class), music, subtitles, root.optionalInt("blend_out_ticks", 0, 0),
                root.choice("fallback", Fallback.class, Fallback.NONE));
    }

    private static JsonObject readObject(Reader reader) throws IOException {
        JsonReader json = new JsonReader(reader);
        JsonObject result = GSON.getAdapter(JsonObject.class).read(json);
        if (result == null || json.peek() != JsonToken.END_DOCUMENT) {
            throw new JsonParseException("expected exactly one JSON object");
        }
        return result;
    }

    private record Fields(JsonObject json, String path) {
        boolean has(String key) {
            return json.has(key);
        }

        Fields object(String key) {
            return object(key, json.get(key));
        }

        Fields object(String key, JsonElement value) {
            if (value == null || !value.isJsonObject()) {
                throw error(key, "expected an object");
            }
            return new Fields(value.getAsJsonObject(), path + "." + key);
        }

        Optional<Fields> optionalObject(String key) {
            return has(key) ? Optional.of(object(key)) : Optional.empty();
        }

        Fields empty(String key) {
            return new Fields(new JsonObject(), path + "." + key);
        }

        JsonArray array(String key) {
            JsonElement value = json.get(key);
            if (value == null || !value.isJsonArray()) {
                throw error(key, "expected an array");
            }
            return value.getAsJsonArray();
        }

        JsonArray optionalArray(String key) {
            return has(key) ? array(key) : new JsonArray();
        }

        String text(String key) {
            return text(key, json.get(key));
        }

        String text(String key, JsonElement value) {
            if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                    || value.getAsString().isBlank()) {
                throw error(key, "expected a nonempty string");
            }
            return value.getAsString();
        }

        boolean bool(String key, boolean fallback) {
            if (!has(key)) {
                return fallback;
            }
            JsonElement value = json.get(key);
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
                throw error(key, "expected a boolean");
            }
            return value.getAsBoolean();
        }

        int optionalInt(String key, int fallback, int min) {
            return has(key) ? integer(key, min, Integer.MAX_VALUE) : fallback;
        }

        int integer(String key, int min, int max) {
            JsonElement value = json.get(key);
            if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
                try {
                    int exact = value.getAsBigDecimal().intValueExact();
                    if (exact >= min && exact <= max) {
                        return exact;
                    }
                } catch (ArithmeticException | NumberFormatException invalid) {
                    // Report the field path and expected range below.
                }
            }
            throw error(key, "expected an integer in [" + min + ", " + max + "]");
        }

        double number(String key, double min, double max) {
            return number(key, json.get(key), min, max);
        }

        double number(String key, JsonElement value, double min, double max) {
            if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
                throw error(key, "expected a number");
            }
            double number = value.getAsDouble();
            if (!Double.isFinite(number) || number < min || number > max) {
                throw error(key, "expected a finite number in [" + min + ", " + max + "]");
            }
            return number;
        }

        ResourceLocation resource(String key) {
            ResourceLocation id = ResourceLocation.tryParse(text(key));
            if (id == null || id.getPath().isEmpty()) {
                throw error(key, "expected a resource ID");
            }
            return id;
        }

        Vec3 vector(String key) {
            JsonArray values = array(key);
            if (values.size() != 3) {
                throw error(key, "expected three components");
            }
            return new Vec3(number(key + "[0]", values.get(0), -Double.MAX_VALUE, Double.MAX_VALUE),
                    number(key + "[1]", values.get(1), -Double.MAX_VALUE, Double.MAX_VALUE),
                    number(key + "[2]", values.get(2), -Double.MAX_VALUE, Double.MAX_VALUE));
        }

        <E extends Enum<E>> E choice(String key, Class<E> type) {
            return choice(key, text(key), type);
        }

        <E extends Enum<E>> E choice(String key, Class<E> type, E fallback) {
            return has(key) ? choice(key, type) : fallback;
        }

        <E extends Enum<E>> Set<E> choices(String key, Class<E> type) {
            Set<E> values = new HashSet<>();
            for (JsonElement entry : optionalArray(key)) {
                E value = choice(key, text(key, entry), type);
                if (!values.add(value)) {
                    throw error(key, "duplicate value " + entry);
                }
            }
            return values;
        }

        private <E extends Enum<E>> E choice(String key, String value, Class<E> type) {
            try {
                return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException invalid) {
                throw error(key, "unsupported value " + value);
            }
        }

        JsonParseException error(String key, String message) {
            return new JsonParseException(path + "." + key + ": " + message);
        }
    }
}
