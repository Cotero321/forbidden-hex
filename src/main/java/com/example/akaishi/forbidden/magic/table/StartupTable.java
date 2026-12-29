package com.example.akaishi.forbidden.magic.table;

import com.example.akaishi.forbidden.engine.EngineDiagnostics;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Strict, built-in flat declarations. No datapack access or registry writes during decoding. */
public final class StartupTable {
    private StartupTable() {}

    public static <T> List<T> load(String file, int expected, Function<Row, T> decode) {
        String path = "/data/forbidden_hex/engine/" + file;
        try (var stream = StartupTable.class.getResourceAsStream(path)) {
            if (stream == null) throw new IOException("Missing resource");
            try (var in = new JsonReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                List<T> entries = new ArrayList<>();
                Set<String> ids = new HashSet<>();
                Set<String> fields = new HashSet<>();
                in.beginObject();
                while (in.hasNext()) {
                    String field = in.nextName();
                    if (!fields.add(field)) throw new IllegalArgumentException("Duplicate " + field);
                    switch (field) {
                        case "schema_version" -> {
                            if (in.peek() != JsonToken.NUMBER || !"1".equals(in.nextString()))
                                throw new IllegalArgumentException("Expected schema_version 1");
                        }
                        case "entries" -> {
                            in.beginArray();
                            while (in.hasNext()) {
                                Row row = new Row(in);
                                if (!ids.add(row.id())) throw row.invalid("id", "duplicate");
                                entries.add(decode.apply(row));
                                if (!row.cells.isEmpty()) throw row.invalid(row.cells.keySet().iterator().next(), "unknown field");
                            }
                            in.endArray();
                        }
                        default -> throw new IllegalArgumentException("Unknown field " + field);
                    }
                }
                in.endObject();
                if (!fields.contains("schema_version")) throw new IllegalArgumentException("Missing schema_version");
                if (in.peek() != JsonToken.END_DOCUMENT) throw new IllegalArgumentException("Trailing data");
                if (entries.size() != expected)
                    throw new IllegalArgumentException("Expected " + expected + " entries, found " + entries.size());
                return List.copyOf(entries);
            }
        } catch (IOException | RuntimeException failure) {
            EngineDiagnostics.failure("gameplay", "startup", path, failure.getMessage(), failure);
            throw new IllegalStateException(path + ": " + failure.getMessage(), failure);
        }
    }

    public static final class Row {
        private record Cell(JsonToken type, String value) {}
        private final Map<String, Cell> cells = new HashMap<>();
        private final String path;
        private final String id;

        private Row(JsonReader in) throws IOException {
            path = in.getPath();
            in.beginObject();
            while (in.hasNext()) {
                String key = in.nextName();
                JsonToken type = in.peek();
                String value = switch (type) {
                    case STRING, NUMBER -> in.nextString();
                    case BOOLEAN -> Boolean.toString(in.nextBoolean());
                    default -> throw invalid(key, "expected scalar");
                };
                if (cells.putIfAbsent(key, new Cell(type, value)) != null) throw invalid(key, "duplicate field");
            }
            in.endObject();
            id = text("id");
        }

        public String id() { return id; }
        public boolean has(String field) { return cells.containsKey(field); }

        public IllegalArgumentException invalid(String field, String reason) {
            return new IllegalArgumentException(path + "." + field + (id == null ? "" : " [" + id + "]") + ": " + reason);
        }

        private String take(String field, JsonToken type) {
            Cell cell = cells.remove(field);
            if (cell == null || cell.type != type) throw invalid(field, "expected " + type);
            return cell.value;
        }

        public String text(String field) {
            String value = take(field, JsonToken.STRING);
            if (value.isBlank()) throw invalid(field, "empty string");
            return value;
        }

        public boolean flag(String field) { return Boolean.parseBoolean(take(field, JsonToken.BOOLEAN)); }

        public int count(String field, int max) {
            String value = take(field, JsonToken.NUMBER);
            if (!value.matches("[1-9][0-9]{0,8}") || Integer.parseInt(value) > max)
                throw invalid(field, "expected integer in 1.." + max);
            return Integer.parseInt(value);
        }

        public float positive(String field) {
            float value = Float.parseFloat(take(field, JsonToken.NUMBER));
            if (!Float.isFinite(value) || value <= 0) throw invalid(field, "expected positive finite number");
            return value;
        }

        public <E extends Enum<E>> E choice(String field, Class<E> type) {
            String value = text(field);
            for (E option : type.getEnumConstants()) if (option.name().equals(value)) return option;
            throw invalid(field, "unknown " + type.getSimpleName() + " " + value);
        }

        public ResourceLocation location(String field) {
            String value = field.equals("id") ? id : text(field);
            ResourceLocation key = ResourceLocation.tryParse(value);
            if (key == null || key.getPath().isEmpty() || !value.equals(key.toString()))
                throw invalid(field, "invalid resource id " + value);
            return key;
        }
    }
}
