package com.example.akaishi.forbidden.engine;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import net.minecraft.resources.ResourceLocation;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/** Strict, built-in flat declarations under {@code data/forbidden_hex/engine/}. No datapack access or registry writes during decoding. */
public final class StartupTable {
    private static final Pattern POSITIVE_INT = Pattern.compile("[1-9][0-9]{0,8}");
    private static final Pattern NON_NEGATIVE_INT = Pattern.compile("0|[1-9][0-9]{0,8}");
    private static final Pattern HEX_COLOR = Pattern.compile("^(?:#|0[xX])([0-9a-fA-F]{6})$");

    /** 开放计数标记：允许数据包覆写自由增减条目数，但至少保留 1 条合法记录。 */
    public static final int OPEN_COUNT = -1;

    private StartupTable() {}

    /** 读取内置 {@code data/forbidden_hex/engine/<file>} 原始 UTF-8 字节，供启动加载与热重载基线比对复用。 */
    public static byte[] readBuiltinBytes(String file) throws IOException {
        String path = "/data/forbidden_hex/engine/" + file;
        try (var stream = StartupTable.class.getResourceAsStream(path)) {
            if (stream == null) throw new IOException("Missing resource");
            return stream.readAllBytes();
        }
    }

    /** 严格解码 UTF-8 字节流；{@code expected > 0} 校验精确条数，{@code expected <= 0} 校验至少 1 条。 */
    public static <T> List<T> parse(String sourceLabel, byte[] utf8Bytes, int expected, Function<Row, T> decode) {
        if (utf8Bytes == null || utf8Bytes.length == 0) {
            throw new IllegalArgumentException(sourceLabel + ": empty json payload");
        }
        try (var in = new JsonReader(new InputStreamReader(new ByteArrayInputStream(utf8Bytes), StandardCharsets.UTF_8))) {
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
                            row.verifyConsumed();
                        }
                        in.endArray();
                    }
                    default -> throw new IllegalArgumentException("Unknown field " + field);
                }
            }
            in.endObject();
            if (!fields.contains("schema_version")) throw new IllegalArgumentException("Missing schema_version");
            if (in.peek() != JsonToken.END_DOCUMENT) throw new IllegalArgumentException("Trailing data");
            if (expected > 0) {
                if (entries.size() != expected) {
                    throw new IllegalArgumentException("Expected " + expected + " entries, found " + entries.size());
                }
            } else if (entries.isEmpty()) {
                throw new IllegalArgumentException("Expected at least 1 entry, found 0");
            }
            return List.copyOf(entries);
        } catch (IOException failure) {
            throw new IllegalArgumentException(failure.getMessage(), failure);
        }
    }

    public static <T> List<T> load(String file, int expected, Function<Row, T> decode) {
        String path = "/data/forbidden_hex/engine/" + file;
        try {
            return parse(path, readBuiltinBytes(file), expected, decode);
        } catch (IOException | RuntimeException failure) {
            EngineDiagnostics.failure("gameplay", "startup", path, failure.getMessage(), failure);
            throw new IllegalStateException(path + ": " + failure.getMessage(), failure);
        }
    }

    private record Cell(JsonToken type, String value) {}

    /** Flat scalar map for nested one-level sub-objects (e.g., named material budget blocks). */
    public static final class Fields {
        private final Map<String, Cell> cells = new LinkedHashMap<>();
        private final String path;
        private final String ownerId;

        private Fields(JsonReader in, String ownerId) throws IOException {
            this.path = in.getPath();
            this.ownerId = ownerId;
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
        }

        public boolean has(String field) { return cells.containsKey(field); }

        public IllegalArgumentException invalid(String field, String reason) {
            return new IllegalArgumentException(path + "." + field + (ownerId == null ? "" : " [" + ownerId + "]") + ": " + reason);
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
            if (!POSITIVE_INT.matcher(value).matches() || Integer.parseInt(value) > max)
                throw invalid(field, "expected integer in 1.." + max);
            return Integer.parseInt(value);
        }

        public int nonNegativeInt(String field, int max) {
            String value = take(field, JsonToken.NUMBER);
            if (!NON_NEGATIVE_INT.matcher(value).matches() || Integer.parseInt(value) > max)
                throw invalid(field, "expected integer in 0.." + max);
            return Integer.parseInt(value);
        }

        public float positive(String field) {
            float value = Float.parseFloat(take(field, JsonToken.NUMBER));
            if (!Float.isFinite(value) || value <= 0) throw invalid(field, "expected positive finite number");
            return value;
        }

        public float nonNegative(String field) {
            float value = Float.parseFloat(take(field, JsonToken.NUMBER));
            if (!Float.isFinite(value) || value < 0) throw invalid(field, "expected non-negative finite number");
            return value;
        }

        public double nonNegativeDouble(String field) {
            double value = Double.parseDouble(take(field, JsonToken.NUMBER));
            if (!Double.isFinite(value) || value < 0) throw invalid(field, "expected non-negative finite number");
            return value;
        }

        public double optionalNonNegativeDouble(String field, double defaultValue) {
            return has(field) ? nonNegativeDouble(field) : defaultValue;
        }

        public int hexColor(String field) {
            String value = text(field);
            var matcher = HEX_COLOR.matcher(value);
            if (!matcher.matches()) throw invalid(field, "expected #RRGGBB or 0xRRGGBB hex color");
            return Integer.parseInt(matcher.group(1), 16);
        }

        public <E extends Enum<E>> E choice(String field, Class<E> type) {
            String value = text(field);
            for (E option : type.getEnumConstants()) if (option.name().equals(value)) return option;
            throw invalid(field, "unknown " + type.getSimpleName() + " " + value);
        }

        public ResourceLocation location(String field) {
            String value = text(field);
            ResourceLocation key = ResourceLocation.tryParse(value);
            if (key == null || key.getPath().isEmpty() || !value.equals(key.toString()))
                throw invalid(field, "invalid resource id " + value);
            return key;
        }

        public Map<String, String> drainNumbers() {
            Map<String, String> result = new LinkedHashMap<>(cells.size());
            for (var entry : cells.entrySet()) {
                Cell cell = entry.getValue();
                if (cell.type != JsonToken.NUMBER) throw invalid(entry.getKey(), "expected NUMBER");
                double parsed = Double.parseDouble(cell.value);
                if (!Double.isFinite(parsed)) throw invalid(entry.getKey(), "expected finite number");
                result.put(entry.getKey(), cell.value);
            }
            cells.clear();
            return Collections.unmodifiableMap(result);
        }

        void verifyConsumed() {
            if (!cells.isEmpty()) throw invalid(cells.keySet().iterator().next(), "unknown field");
        }
    }

    public static final class Row {
        private final Map<String, Cell> cells = new HashMap<>();
        private final Map<String, Fields> objects = new HashMap<>();
        private final Map<String, List<Fields>> objectArrays = new HashMap<>();
        private final Map<String, List<String>> stringArrays = new HashMap<>();
        private final Map<String, List<String>> numberArrays = new HashMap<>();
        private final Set<String> emptyArrays = new HashSet<>();
        private final String path;
        private final String id;

        private Row(JsonReader in) throws IOException {
            path = in.getPath();
            in.beginObject();
            while (in.hasNext()) {
                String key = in.nextName();
                if (cells.containsKey(key) || objects.containsKey(key) || objectArrays.containsKey(key)
                        || stringArrays.containsKey(key) || numberArrays.containsKey(key) || emptyArrays.contains(key)) {
                    throw invalid(key, "duplicate field");
                }
                JsonToken type = in.peek();
                switch (type) {
                    case STRING, NUMBER -> cells.put(key, new Cell(type, in.nextString()));
                    case BOOLEAN -> cells.put(key, new Cell(type, Boolean.toString(in.nextBoolean())));
                    case BEGIN_OBJECT -> objects.put(key, new Fields(in, null));
                    case BEGIN_ARRAY -> {
                        in.beginArray();
                        if (!in.hasNext()) {
                            in.endArray();
                            emptyArrays.add(key);
                        } else if (in.peek() == JsonToken.BEGIN_OBJECT) {
                            List<Fields> list = new ArrayList<>();
                            while (in.hasNext()) {
                                if (in.peek() != JsonToken.BEGIN_OBJECT) {
                                    throw invalid(key, "expected array of flat objects");
                                }
                                list.add(new Fields(in, null));
                            }
                            in.endArray();
                            objectArrays.put(key, List.copyOf(list));
                        } else if (in.peek() == JsonToken.STRING) {
                            List<String> list = new ArrayList<>();
                            while (in.hasNext()) {
                                if (in.peek() != JsonToken.STRING) {
                                    throw invalid(key, "expected array of strings");
                                }
                                String value = in.nextString();
                                if (value.isBlank()) throw invalid(key, "empty string in array");
                                list.add(value);
                            }
                            in.endArray();
                            stringArrays.put(key, List.copyOf(list));
                        } else if (in.peek() == JsonToken.NUMBER) {
                            List<String> list = new ArrayList<>();
                            while (in.hasNext()) {
                                if (in.peek() != JsonToken.NUMBER) {
                                    throw invalid(key, "expected array of numbers");
                                }
                                list.add(in.nextString());
                            }
                            in.endArray();
                            numberArrays.put(key, List.copyOf(list));
                        } else {
                            throw invalid(key, "expected array of strings, numbers, or flat objects");
                        }
                    }
                    default -> throw invalid(key, "expected scalar, flat object, or flat array");
                }
            }
            in.endObject();
            id = text("id");
        }

        public String id() { return id; }
        public boolean has(String field) {
            return cells.containsKey(field) || objects.containsKey(field) || objectArrays.containsKey(field)
                    || stringArrays.containsKey(field) || numberArrays.containsKey(field) || emptyArrays.contains(field);
        }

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

        public String optionalText(String field, String defaultValue) {
            return cells.containsKey(field) ? text(field) : defaultValue;
        }

        public boolean flag(String field) { return Boolean.parseBoolean(take(field, JsonToken.BOOLEAN)); }

        public int count(String field, int max) {
            String value = take(field, JsonToken.NUMBER);
            if (!POSITIVE_INT.matcher(value).matches() || Integer.parseInt(value) > max)
                throw invalid(field, "expected integer in 1.." + max);
            return Integer.parseInt(value);
        }

        public int nonNegativeInt(String field, int max) {
            String value = take(field, JsonToken.NUMBER);
            if (!NON_NEGATIVE_INT.matcher(value).matches() || Integer.parseInt(value) > max)
                throw invalid(field, "expected integer in 0.." + max);
            return Integer.parseInt(value);
        }

        public int optionalNonNegativeInt(String field, int max, int defaultValue) {
            return cells.containsKey(field) ? nonNegativeInt(field, max) : defaultValue;
        }

        public float positive(String field) {
            float value = Float.parseFloat(take(field, JsonToken.NUMBER));
            if (!Float.isFinite(value) || value <= 0) throw invalid(field, "expected positive finite number");
            return value;
        }

        public float nonNegative(String field) {
            float value = Float.parseFloat(take(field, JsonToken.NUMBER));
            if (!Float.isFinite(value) || value < 0) throw invalid(field, "expected non-negative finite number");
            return value;
        }

        public float optionalNonNegative(String field, float defaultValue) {
            return cells.containsKey(field) ? nonNegative(field) : defaultValue;
        }

        public int hexColor(String field) {
            String value = text(field);
            var matcher = HEX_COLOR.matcher(value);
            if (!matcher.matches()) throw invalid(field, "expected #RRGGBB or 0xRRGGBB hex color");
            return Integer.parseInt(matcher.group(1), 16);
        }

        public int optionalHexColor(String field, int defaultValue) {
            return cells.containsKey(field) ? hexColor(field) : defaultValue;
        }

        public <E extends Enum<E>> E choice(String field, Class<E> type) {
            String value = text(field);
            for (E option : type.getEnumConstants()) if (option.name().equals(value)) return option;
            throw invalid(field, "unknown " + type.getSimpleName() + " " + value);
        }

        public <E extends Enum<E>> E optionalChoice(String field, Class<E> type, E defaultValue) {
            return cells.containsKey(field) ? choice(field, type) : defaultValue;
        }

        public ResourceLocation location(String field) {
            String value = field.equals("id") ? id : text(field);
            ResourceLocation key = ResourceLocation.tryParse(value);
            if (key == null || key.getPath().isEmpty() || !value.equals(key.toString()))
                throw invalid(field, "invalid resource id " + value);
            return key;
        }

        public <T> T object(String field, Function<Fields, T> decode) {
            Fields sub = objects.remove(field);
            if (sub == null) throw invalid(field, "expected object");
            T result = decode.apply(sub);
            sub.verifyConsumed();
            return result;
        }

        public <T> T optionalObject(String field, Function<Fields, T> decode) {
            if (!objects.containsKey(field)) {
                if (cells.containsKey(field)) throw invalid(field, "expected object");
                return null;
            }
            return object(field, decode);
        }

        public List<String> strings(String field) {
            if (emptyArrays.remove(field)) return List.of();
            List<String> items = stringArrays.remove(field);
            if (items == null) throw invalid(field, "expected array of strings");
            return items;
        }

        public List<String> optionalStrings(String field) {
            if (!stringArrays.containsKey(field) && !emptyArrays.contains(field)) {
                if (cells.containsKey(field) || objects.containsKey(field)
                        || objectArrays.containsKey(field) || numberArrays.containsKey(field)) {
                    throw invalid(field, "expected array of strings");
                }
                return List.of();
            }
            return strings(field);
        }

        public float[] nonNegativeFloats(String field) {
            if (emptyArrays.remove(field)) return new float[0];
            List<String> raw = numberArrays.remove(field);
            if (raw == null) throw invalid(field, "expected array of numbers");
            float[] values = new float[raw.size()];
            for (int i = 0; i < raw.size(); i++) {
                float value = Float.parseFloat(raw.get(i));
                if (!Float.isFinite(value) || value < 0f) {
                    throw invalid(field, "expected non-negative finite float at index " + i);
                }
                values[i] = value;
            }
            return values;
        }

        public <T> List<T> objects(String field, Function<Fields, T> decode) {
            if (emptyArrays.remove(field)) return List.of();
            List<Fields> items = objectArrays.remove(field);
            if (items == null) throw invalid(field, "expected array of objects");
            List<T> result = new ArrayList<>(items.size());
            for (Fields sub : items) {
                result.add(decode.apply(sub));
                sub.verifyConsumed();
            }
            return List.copyOf(result);
        }

        private void verifyConsumed() {
            if (!cells.isEmpty()) throw invalid(cells.keySet().iterator().next(), "unknown field");
            if (!objects.isEmpty()) throw invalid(objects.keySet().iterator().next(), "unknown field");
            if (!objectArrays.isEmpty()) throw invalid(objectArrays.keySet().iterator().next(), "unknown field");
            if (!stringArrays.isEmpty()) throw invalid(stringArrays.keySet().iterator().next(), "unknown field");
            if (!numberArrays.isEmpty()) throw invalid(numberArrays.keySet().iterator().next(), "unknown field");
            if (!emptyArrays.isEmpty()) throw invalid(emptyArrays.iterator().next(), "unknown field");
        }
    }
}
