package com.example.akaishi.forbidden.projection.data;

import com.example.akaishi.forbidden.projection.CodexProjectionBinding;
import com.example.akaishi.forbidden.projection.ProjectionApi;
import com.example.akaishi.forbidden.projection.ProjectionSpecimen;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.JsonOps;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Parses {@code data/<namespace>/forbidden_hex_projections/<path>.json}. Format reference:
 * {@code docs/projection-api.md}. Layers are listed bottom to top, rows north to south, characters west to east.
 */
public final class ProjectionJson {
    private static final Set<Block> TEMPLATE_SKIPPED = Set.of(Blocks.STRUCTURE_VOID, Blocks.JIGSAW, Blocks.STRUCTURE_BLOCK);

    private ProjectionJson() {
    }

    public static final class ProjectionDataException extends Exception {
        public ProjectionDataException(String message) {
            super(message);
        }
    }

    public static DataBlueprint parse(ResourceLocation id, JsonElement json, ResourceManager resources)
            throws ProjectionDataException {
        try {
            return parseObject(id, GsonHelper.convertToJsonObject(json, "projection"), resources);
        } catch (ProjectionDataException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new ProjectionDataException(exception.getMessage() == null ? exception.toString() : exception.getMessage());
        }
    }

    private static DataBlueprint parseObject(ResourceLocation id, JsonObject root, ResourceManager resources)
            throws ProjectionDataException {
        Component title = root.has("title") ? component(root.get("title")) : Component.literal(id.toString());
        boolean rotatable = GsonHelper.getAsBoolean(root, "rotatable", true);
        boolean mirrorable = GsonHelper.getAsBoolean(root, "mirrorable", rotatable);
        boolean buildable = GsonHelper.getAsBoolean(root, "buildable", true);
        boolean clears = GsonHelper.getAsBoolean(root, "clear_when_complete", true);
        DataBlueprint.Match defaultMatch = match(GsonHelper.getAsString(root, "match", "block"));
        boolean includeAir = GsonHelper.getAsBoolean(root, "include_air", false);
        Set<Block> ignored = new HashSet<>(TEMPLATE_SKIPPED);
        for (JsonElement element : GsonHelper.getAsJsonArray(root, "ignore", new JsonArray())) {
            ignored.add(block(GsonHelper.convertToString(element, "ignore")));
        }

        List<Component> stageNames = new ArrayList<>();
        for (JsonElement element : GsonHelper.getAsJsonArray(root, "stages", new JsonArray())) {
            stageNames.add(component(element));
        }

        Palette palette = new Palette(defaultMatch);
        Map<Character, Integer> symbols = new HashMap<>();
        JsonObject paletteJson = GsonHelper.getAsJsonObject(root, "palette", new JsonObject());
        for (Map.Entry<String, JsonElement> entry : paletteJson.entrySet()) {
            if (entry.getKey().length() != 1) {
                throw new ProjectionDataException("Palette key '" + entry.getKey() + "' must be one character");
            }
            symbols.put(entry.getKey().charAt(0), palette.add(entry(entry.getValue(), defaultMatch)));
        }

        List<DataBlueprint.Variant> variants = new ArrayList<>();
        if (root.has("variants")) {
            for (JsonElement element : GsonHelper.getAsJsonArray(root, "variants")) {
                JsonObject variant = GsonHelper.convertToJsonObject(element, "variant");
                variants.add(variant(variant, root, palette, symbols, resources, includeAir, ignored));
            }
        } else {
            variants.add(variant(root, root, palette, symbols, resources, includeAir, ignored));
        }

        List<CodexProjectionBinding> bindings = new ArrayList<>();
        if (root.has("codex")) {
            JsonElement codex = root.get("codex");
            JsonArray list = codex.isJsonArray() ? codex.getAsJsonArray() : wrap(codex);
            for (JsonElement element : list) {
                JsonObject binding = GsonHelper.convertToJsonObject(element, "codex");
                List<Integer> stages = new ArrayList<>();
                for (JsonElement stage : GsonHelper.getAsJsonArray(binding, "variant_stages", new JsonArray())) {
                    stages.add(GsonHelper.convertToInt(stage, "variant_stages"));
                }
                bindings.add(new CodexProjectionBinding(new ResourceLocation(GsonHelper.getAsString(binding, "entry")), id,
                        GsonHelper.getAsInt(binding, "min_stage", 1), GsonHelper.getAsInt(binding, "variant", 0),
                        GsonHelper.getAsBoolean(binding, "cycle_variants", true), stages));
            }
        }
        return new DataBlueprint(id, title, rotatable, mirrorable, buildable, clears, stageNames, palette.entries,
                variants, bindings);
    }

    private static DataBlueprint.Variant variant(JsonObject json, JsonObject root, Palette palette,
                                                 Map<Character, Integer> symbols, ResourceManager resources,
                                                 boolean includeAir, Set<Block> ignored) throws ProjectionDataException {
        Component name = json.has("name") ? component(json.get("name")) : Component.empty();
        BlockPos anchor = json.has("anchor") ? blockPos(json.get("anchor"))
                : root.has("anchor") ? blockPos(root.get("anchor")) : BlockPos.ZERO;
        Map<BlockPos, Integer> cells = new LinkedHashMap<>();
        if (json.has("structure")) {
            readStructure(new ResourceLocation(GsonHelper.getAsString(json, "structure")), resources, palette,
                    includeAir, ignored, cells);
        }
        if (json.has("pattern")) {
            JsonArray layers = GsonHelper.getAsJsonArray(json, "pattern");
            for (int y = 0; y < layers.size(); y++) {
                JsonArray rows = GsonHelper.convertToJsonArray(layers.get(y), "pattern layer");
                for (int z = 0; z < rows.size(); z++) {
                    String row = GsonHelper.convertToString(rows.get(z), "pattern row");
                    for (int x = 0; x < row.length(); x++) {
                        char symbol = row.charAt(x);
                        if (symbol == ' ' || symbol == '.') continue;
                        Integer index = symbols.get(symbol);
                        if (index == null) throw new ProjectionDataException("Pattern uses undefined symbol '" + symbol + "'");
                        cells.put(new BlockPos(x, y, z), index);
                    }
                }
            }
        }
        if (cells.size() > ProjectionApi.MAX_CELLS) {
            throw new ProjectionDataException("Variant has " + cells.size() + " cells, limit " + ProjectionApi.MAX_CELLS);
        }
        long[] positions = new long[cells.size()];
        int[] entries = new int[cells.size()];
        int i = 0;
        for (Map.Entry<BlockPos, Integer> cell : cells.entrySet()) {
            positions[i] = cell.getKey().subtract(anchor).asLong();
            entries[i++] = cell.getValue();
        }
        List<ProjectionSpecimen> specimens = new ArrayList<>();
        JsonArray specimenJson = json.has("specimens") ? GsonHelper.getAsJsonArray(json, "specimens")
                : json == root ? new JsonArray() : GsonHelper.getAsJsonArray(root, "specimens", new JsonArray());
        for (JsonElement element : specimenJson) {
            ProjectionSpecimen specimen = specimen(GsonHelper.convertToJsonObject(element, "specimen"));
            specimens.add(specimen.withOffset(specimen.offset().subtract(anchor.getX(), anchor.getY(), anchor.getZ())));
        }
        if (positions.length == 0 && specimens.isEmpty()) {
            throw new ProjectionDataException("Variant declares neither blocks nor specimens");
        }
        return new DataBlueprint.Variant(name, positions, entries, specimens);
    }

    /** Reads a vanilla structure template, upgrading old data versions the same way the template manager does. */
    private static void readStructure(ResourceLocation id, ResourceManager resources, Palette palette, boolean includeAir,
                                      Set<Block> ignored, Map<BlockPos, Integer> cells) throws ProjectionDataException {
        ResourceLocation file = new ResourceLocation(id.getNamespace(), "structures/" + id.getPath() + ".nbt");
        Optional<Resource> resource = resources.getResource(file);
        if (resource.isEmpty()) throw new ProjectionDataException("Missing structure " + file);
        CompoundTag tag;
        try (InputStream in = resource.get().open()) {
            tag = NbtIo.readCompressed(in);
        } catch (IOException exception) {
            throw new ProjectionDataException("Cannot read structure " + file + ": " + exception.getMessage());
        }
        tag = DataFixTypes.STRUCTURE.updateToCurrentVersion(DataFixers.getDataFixer(), tag, NbtUtils.getDataVersion(tag, 500));
        ListTag states = tag.contains("palettes", Tag.TAG_LIST) ? tag.getList("palettes", Tag.TAG_LIST).getList(0)
                : tag.getList("palette", Tag.TAG_COMPOUND);
        int[] entryOf = new int[states.size()];
        for (int i = 0; i < states.size(); i++) {
            BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), states.getCompound(i));
            boolean skip = ignored.contains(state.getBlock()) || (!includeAir && DataBlueprint.isAir(state));
            entryOf[i] = skip ? -1 : palette.stateEntry(state);
        }
        for (Tag raw : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag block = (CompoundTag) raw;
            int state = block.getInt("state");
            if (state < 0 || state >= entryOf.length || entryOf[state] < 0) continue;
            ListTag pos = block.getList("pos", Tag.TAG_INT);
            cells.put(new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2)), entryOf[state]);
            if (cells.size() > ProjectionApi.MAX_CELLS) {
                throw new ProjectionDataException("Structure " + id + " exceeds " + ProjectionApi.MAX_CELLS + " cells");
            }
        }
    }

    private static DataBlueprint.Entry entry(JsonElement json, DataBlueprint.Match defaultMatch) throws ProjectionDataException {
        if (json.isJsonPrimitive()) {
            String value = json.getAsString();
            BlockStateParser.BlockResult state = state(value);
            DataBlueprint.Match match = state.properties().isEmpty() ? defaultMatch : DataBlueprint.Match.PROPERTIES;
            return new DataBlueprint.Entry(state.blockState(), match, names(state), List.of(), List.of(), null, 1, 0);
        }
        JsonObject object = GsonHelper.convertToJsonObject(json, "palette entry");
        List<Block> alternatives = new ArrayList<>();
        List<TagKey<Block>> tags = new ArrayList<>();
        for (JsonElement element : GsonHelper.getAsJsonArray(object, "alternatives", new JsonArray())) {
            String value = GsonHelper.convertToString(element, "alternative");
            if (value.startsWith("#")) tags.add(TagKey.create(Registries.BLOCK, new ResourceLocation(value.substring(1))));
            else alternatives.add(block(value));
        }
        if (object.has("tag")) {
            tags.add(TagKey.create(Registries.BLOCK, new ResourceLocation(GsonHelper.getAsString(object, "tag"))));
        }
        BlockStateParser.BlockResult state;
        if (object.has("state")) {
            state = state(GsonHelper.getAsString(object, "state"));
        } else if (!alternatives.isEmpty()) {
            state = new BlockStateParser.BlockResult(alternatives.remove(0).defaultBlockState(), Map.of(), null);
        } else {
            throw new ProjectionDataException("Palette entry needs a state or alternatives");
        }
        DataBlueprint.Match match = object.has("match") ? match(GsonHelper.getAsString(object, "match"))
                : state.properties().isEmpty() ? defaultMatch : DataBlueprint.Match.PROPERTIES;
        Item cost = object.has("cost") ? item(GsonHelper.getAsString(object, "cost")) : null;
        return new DataBlueprint.Entry(state.blockState(), match, names(state), alternatives, tags, cost,
                GsonHelper.getAsInt(object, "count", 1), GsonHelper.getAsInt(object, "stage", 0));
    }

    private static ProjectionSpecimen specimen(JsonObject json) throws ProjectionDataException {
        ResourceLocation typeId = new ResourceLocation(GsonHelper.getAsString(json, "entity"));
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(typeId)
                .orElseThrow(() -> new ProjectionDataException("Unknown entity " + typeId));
        CompoundTag nbt = new CompoundTag();
        if (json.has("nbt")) {
            JsonElement raw = json.get("nbt");
            try {
                Tag parsed = raw.isJsonPrimitive() ? TagParser.parseTag(raw.getAsString())
                        : JsonOps.INSTANCE.convertTo(NbtOps.INSTANCE, raw);
                if (!(parsed instanceof CompoundTag compound)) throw new ProjectionDataException("Specimen nbt must be an object");
                nbt = compound;
            } catch (CommandSyntaxException exception) {
                throw new ProjectionDataException("Bad specimen nbt: " + exception.getMessage());
            }
        }
        Vec3 offset = Vec3.ZERO;
        if (json.has("offset")) {
            JsonArray array = GsonHelper.getAsJsonArray(json, "offset");
            if (array.size() != 3) throw new ProjectionDataException("Specimen offset needs three numbers");
            offset = new Vec3(array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble());
        }
        Pose pose = null;
        if (json.has("pose")) {
            String name = GsonHelper.getAsString(json, "pose").toUpperCase(Locale.ROOT);
            try {
                pose = Pose.valueOf(name);
            } catch (IllegalArgumentException exception) {
                throw new ProjectionDataException("Unknown pose " + name);
            }
        }
        return new ProjectionSpecimen(type, nbt, offset, GsonHelper.getAsFloat(json, "yaw", 0),
                GsonHelper.getAsFloat(json, "scale", 1), json.has("caption") ? component(json.get("caption")) : null,
                pose, json.has("animation") ? GsonHelper.getAsString(json, "animation") : null,
                GsonHelper.getAsBoolean(json, "walking", false), GsonHelper.getAsInt(json, "stage", 0));
    }

    private static final class Palette {
        private final List<DataBlueprint.Entry> entries = new ArrayList<>();
        private final Map<BlockState, Integer> byState = new HashMap<>();
        private final DataBlueprint.Match match;

        Palette(DataBlueprint.Match match) {
            this.match = match;
        }

        int add(DataBlueprint.Entry entry) {
            entries.add(entry);
            return entries.size() - 1;
        }

        int stateEntry(BlockState state) {
            return byState.computeIfAbsent(state, ignored -> add(new DataBlueprint.Entry(state,
                    match == DataBlueprint.Match.PROPERTIES ? DataBlueprint.Match.STATE : match, List.of(), List.of(),
                    List.of(), null, 1, 0)));
        }
    }

    private static BlockStateParser.BlockResult state(String value) throws ProjectionDataException {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), value, false);
        } catch (CommandSyntaxException exception) {
            throw new ProjectionDataException("Bad block state '" + value + "': " + exception.getMessage());
        }
    }

    private static List<String> names(BlockStateParser.BlockResult state) {
        return state.properties().keySet().stream().map(property -> property.getName()).toList();
    }

    private static Block block(String id) throws ProjectionDataException {
        ResourceLocation key = new ResourceLocation(id);
        return BuiltInRegistries.BLOCK.getOptional(key).orElseThrow(() -> new ProjectionDataException("Unknown block " + key));
    }

    private static Item item(String id) throws ProjectionDataException {
        ResourceLocation key = new ResourceLocation(id);
        return BuiltInRegistries.ITEM.getOptional(key).orElseThrow(() -> new ProjectionDataException("Unknown item " + key));
    }

    private static DataBlueprint.Match match(String name) throws ProjectionDataException {
        try {
            return DataBlueprint.Match.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new ProjectionDataException("Unknown match mode " + name + " (block, state, properties)");
        }
    }

    private static BlockPos blockPos(JsonElement json) throws ProjectionDataException {
        JsonArray array = GsonHelper.convertToJsonArray(json, "anchor");
        if (array.size() != 3) throw new ProjectionDataException("Anchor needs three integers");
        return new BlockPos(array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt());
    }

    private static Component component(JsonElement json) {
        Component parsed = Component.Serializer.fromJson(json);
        return parsed == null ? Component.empty() : parsed;
    }

    private static JsonArray wrap(JsonElement element) {
        JsonArray array = new JsonArray();
        array.add(element);
        return array;
    }
}
