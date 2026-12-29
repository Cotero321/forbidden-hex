package com.example.akaishi.forbidden.projection.data;

import com.example.akaishi.forbidden.projection.BlockMatcher;
import com.example.akaishi.forbidden.projection.BuildOption;
import com.example.akaishi.forbidden.projection.CodexProjectionBinding;
import com.example.akaishi.forbidden.projection.ProjectionBlueprint;
import com.example.akaishi.forbidden.projection.ProjectionCell;
import com.example.akaishi.forbidden.projection.ProjectionSpecimen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A blueprint read from a datapack. The parsed form is also the network form: the server sends this NBT to clients
 * so both logical sides build identical cells and the server can re-derive them for one-click builds.
 */
public final class DataBlueprint implements ProjectionBlueprint {
    private static final int ROTATABLE = 1, MIRRORABLE = 2, BUILDABLE = 4, CLEARS = 8;

    public enum Match { BLOCK, STATE, PROPERTIES }

    /** One palette entry: the preview, how the world block is matched, and what a build spends. */
    public record Entry(BlockState preview, Match match, List<String> properties, List<Block> alternatives,
                        List<TagKey<Block>> tags, Item cost, int count, int stage) {
        public Entry {
            properties = List.copyOf(properties);
            alternatives = List.copyOf(alternatives);
            tags = List.copyOf(tags);
            cost = cost == null ? preview.getBlock().asItem() : cost;
            count = Math.max(1, count);
            stage = Math.max(0, stage);
        }

        BlockMatcher matcher() {
            List<BlockMatcher> any = new ArrayList<>();
            any.add(switch (match) {
                case STATE -> BlockMatcher.state(preview);
                case PROPERTIES -> {
                    List<Property<?>> checked = new ArrayList<>();
                    for (String name : properties) {
                        Property<?> property = preview.getBlock().getStateDefinition().getProperty(name);
                        if (property != null) checked.add(property);
                    }
                    yield BlockMatcher.properties(preview, checked);
                }
                case BLOCK -> BlockMatcher.block(preview.getBlock());
            });
            for (Block block : alternatives) any.add(BlockMatcher.block(block));
            for (TagKey<Block> tag : tags) any.add(BlockMatcher.tag(tag));
            return any.size() == 1 ? any.get(0) : BlockMatcher.anyOf(any);
        }

        List<BuildOption> options() {
            // A tag widens world matching only. Never turn a reloadable tag into implicit placement/cost rules.
            List<BuildOption> options = new ArrayList<>();
            options.add(BuildOption.of(preview).withCost(cost, count));
            for (Block block : alternatives) {
                if (block.asItem() != Items.AIR) options.add(BuildOption.of(block.defaultBlockState()));
            }
            return options;
        }
    }

    public record Variant(Component name, long[] positions, int[] entries, List<ProjectionSpecimen> specimens) {
        public Variant {
            if (positions.length != entries.length) throw new IllegalArgumentException("Cell arrays differ in length");
            specimens = List.copyOf(specimens);
        }
    }

    private final ResourceLocation id;
    private final Component title;
    private final int flags;
    private final List<Component> stageNames;
    private final List<Entry> palette;
    private final List<Variant> variants;
    private final List<CodexProjectionBinding> bindings;
    private final List<List<ProjectionCell>> cells;

    public DataBlueprint(ResourceLocation id, Component title, boolean rotatable, boolean mirrorable, boolean buildable,
                         boolean clearsWhenComplete, List<Component> stageNames, List<Entry> palette,
                         List<Variant> variants, List<CodexProjectionBinding> bindings) {
        if (variants.isEmpty()) throw new IllegalArgumentException("Blueprint has no variants");
        this.id = id;
        this.title = title;
        this.flags = (rotatable ? ROTATABLE : 0) | (mirrorable ? MIRRORABLE : 0) | (buildable ? BUILDABLE : 0)
                | (clearsWhenComplete ? CLEARS : 0);
        this.stageNames = List.copyOf(stageNames);
        this.palette = List.copyOf(palette);
        this.variants = List.copyOf(variants);
        this.bindings = List.copyOf(bindings);
        List<BlockMatcher> matchers = this.palette.stream().map(Entry::matcher).toList();
        List<List<BuildOption>> options = this.palette.stream().map(Entry::options).toList();
        List<List<ProjectionCell>> built = new ArrayList<>(this.variants.size());
        for (Variant variant : this.variants) {
            List<ProjectionCell> list = new ArrayList<>(variant.positions().length);
            for (int i = 0; i < variant.positions().length; i++) {
                int index = variant.entries()[i];
                if (index < 0 || index >= this.palette.size()) {
                    throw new IllegalArgumentException("Palette index " + index + " out of range");
                }
                Entry entry = this.palette.get(index);
                list.add(new ProjectionCell(BlockPos.of(variant.positions()[i]), entry.preview(), matchers.get(index),
                        options.get(index), entry.stage()));
            }
            built.add(List.copyOf(list));
        }
        this.cells = List.copyOf(built);
    }

    public ResourceLocation id() {
        return id;
    }

    public List<CodexProjectionBinding> bindings() {
        return bindings;
    }

    @Override
    public Component title() {
        return title;
    }

    @Override
    public int variants() {
        return variants.size();
    }

    @Override
    public Component variantName(int variant) {
        return variants.get(variant).name();
    }

    @Override
    public int stages(int variant) {
        int stages = Math.max(1, stageNames.size());
        for (ProjectionCell cell : cells.get(variant)) stages = Math.max(stages, cell.stage() + 1);
        for (ProjectionSpecimen specimen : variants.get(variant).specimens()) stages = Math.max(stages, specimen.stage() + 1);
        return stages;
    }

    @Override
    public Component stageName(int variant, int stage) {
        return stage < stageNames.size() ? stageNames.get(stage) : Component.empty();
    }

    @Override
    public List<ProjectionCell> cells(int variant) {
        return cells.get(variant);
    }

    @Override
    public List<ProjectionSpecimen> specimens(int variant) {
        return variants.get(variant).specimens();
    }

    @Override
    public boolean rotatable() {
        return (flags & ROTATABLE) != 0;
    }

    @Override
    public boolean mirrorable() {
        return (flags & MIRRORABLE) != 0;
    }

    @Override
    public boolean buildable() {
        return (flags & BUILDABLE) != 0;
    }

    @Override
    public boolean clearsWhenComplete() {
        return (flags & CLEARS) != 0;
    }

    // ---- network form ----

    public CompoundTag write() {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id.toString());
        tag.putString("title", Component.Serializer.toJson(title));
        tag.putByte("flags", (byte) flags);
        ListTag stages = new ListTag();
        stageNames.forEach(name -> stages.add(StringTag.valueOf(Component.Serializer.toJson(name))));
        tag.put("stages", stages);
        ListTag entries = new ListTag();
        for (Entry entry : palette) {
            CompoundTag e = new CompoundTag();
            e.put("preview", NbtUtils.writeBlockState(entry.preview()));
            e.putByte("match", (byte) entry.match().ordinal());
            e.put("props", strings(entry.properties()));
            e.put("blocks", strings(entry.alternatives().stream().map(b -> BuiltInRegistries.BLOCK.getKey(b).toString()).toList()));
            e.put("tags", strings(entry.tags().stream().map(t -> t.location().toString()).toList()));
            e.putString("cost", BuiltInRegistries.ITEM.getKey(entry.cost()).toString());
            e.putInt("count", entry.count());
            e.putInt("stage", entry.stage());
            entries.add(e);
        }
        tag.put("palette", entries);
        ListTag variantTags = new ListTag();
        for (Variant variant : variants) {
            CompoundTag v = new CompoundTag();
            v.putString("name", Component.Serializer.toJson(variant.name()));
            v.put("pos", new LongArrayTag(variant.positions()));
            v.put("idx", new IntArrayTag(variant.entries()));
            ListTag specimens = new ListTag();
            variant.specimens().forEach(specimen -> specimens.add(writeSpecimen(specimen)));
            v.put("specimens", specimens);
            variantTags.add(v);
        }
        tag.put("variants", variantTags);
        ListTag bindingTags = new ListTag();
        for (CodexProjectionBinding binding : bindings) {
            CompoundTag b = new CompoundTag();
            b.putString("entry", binding.entry().toString());
            b.putInt("min", binding.minStage());
            b.putInt("variant", binding.variant());
            b.putBoolean("cycle", binding.cycleVariants());
            b.putIntArray("stages", binding.variantStages().stream().mapToInt(Integer::intValue).toArray());
            bindingTags.add(b);
        }
        tag.put("bindings", bindingTags);
        return tag;
    }

    public static DataBlueprint read(CompoundTag tag) {
        ResourceLocation id = new ResourceLocation(tag.getString("id"));
        int flags = tag.getByte("flags");
        List<Component> stageNames = new ArrayList<>();
        for (Tag name : tag.getList("stages", Tag.TAG_STRING)) stageNames.add(component(name.getAsString()));
        List<Entry> palette = new ArrayList<>();
        for (Tag raw : tag.getList("palette", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) raw;
            BlockState preview = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), e.getCompound("preview"));
            Match[] matches = Match.values();
            int match = e.getByte("match");
            List<Block> alternatives = new ArrayList<>();
            for (String block : readStrings(e.getList("blocks", Tag.TAG_STRING))) {
                BuiltInRegistries.BLOCK.getOptional(new ResourceLocation(block)).ifPresent(alternatives::add);
            }
            List<TagKey<Block>> tags = new ArrayList<>();
            for (String name : readStrings(e.getList("tags", Tag.TAG_STRING))) {
                tags.add(TagKey.create(Registries.BLOCK, new ResourceLocation(name)));
            }
            Item cost = BuiltInRegistries.ITEM.getOptional(new ResourceLocation(e.getString("cost"))).orElse(Items.AIR);
            palette.add(new Entry(preview, match >= 0 && match < matches.length ? matches[match] : Match.BLOCK,
                    readStrings(e.getList("props", Tag.TAG_STRING)), alternatives, tags, cost, e.getInt("count"),
                    e.getInt("stage")));
        }
        List<Variant> variants = new ArrayList<>();
        for (Tag raw : tag.getList("variants", Tag.TAG_COMPOUND)) {
            CompoundTag v = (CompoundTag) raw;
            List<ProjectionSpecimen> specimens = new ArrayList<>();
            for (Tag specimen : v.getList("specimens", Tag.TAG_COMPOUND)) {
                ProjectionSpecimen read = readSpecimen((CompoundTag) specimen);
                if (read != null) specimens.add(read);
            }
            variants.add(new Variant(component(v.getString("name")), v.getLongArray("pos"), v.getIntArray("idx"), specimens));
        }
        List<CodexProjectionBinding> bindings = new ArrayList<>();
        for (Tag raw : tag.getList("bindings", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) raw;
            List<Integer> stages = new ArrayList<>();
            for (int stage : b.getIntArray("stages")) stages.add(stage);
            bindings.add(new CodexProjectionBinding(new ResourceLocation(b.getString("entry")), id, b.getInt("min"),
                    b.getInt("variant"), b.getBoolean("cycle"), stages));
        }
        return new DataBlueprint(id, component(tag.getString("title")), (flags & ROTATABLE) != 0,
                (flags & MIRRORABLE) != 0, (flags & BUILDABLE) != 0, (flags & CLEARS) != 0, stageNames, palette,
                variants, bindings);
    }

    public static CompoundTag writeSpecimen(ProjectionSpecimen specimen) {
        CompoundTag s = new CompoundTag();
        s.putString("type", BuiltInRegistries.ENTITY_TYPE.getKey(specimen.type()).toString());
        s.put("nbt", specimen.nbt());
        s.putDouble("x", specimen.offset().x);
        s.putDouble("y", specimen.offset().y);
        s.putDouble("z", specimen.offset().z);
        s.putFloat("yaw", specimen.yaw());
        s.putFloat("scale", specimen.scale());
        if (specimen.caption() != null) s.putString("caption", Component.Serializer.toJson(specimen.caption()));
        if (specimen.pose() != null) s.putString("pose", specimen.pose().name());
        if (specimen.animation() != null) s.putString("animation", specimen.animation());
        s.putBoolean("walking", specimen.walking());
        s.putInt("stage", specimen.stage());
        return s;
    }

    @Nullable
    public static ProjectionSpecimen readSpecimen(CompoundTag s) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(new ResourceLocation(s.getString("type"))).orElse(null);
        if (type == null) return null;
        Pose pose = null;
        if (s.contains("pose", Tag.TAG_STRING)) {
            try {
                pose = Pose.valueOf(s.getString("pose").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                // Unknown pose names keep the entity's default pose.
            }
        }
        return new ProjectionSpecimen(type, s.getCompound("nbt"), new Vec3(s.getDouble("x"), s.getDouble("y"), s.getDouble("z")),
                s.getFloat("yaw"), s.getFloat("scale"),
                s.contains("caption", Tag.TAG_STRING) ? component(s.getString("caption")) : null, pose,
                s.contains("animation", Tag.TAG_STRING) ? s.getString("animation") : null, s.getBoolean("walking"),
                s.getInt("stage"));
    }

    private static Component component(String json) {
        Component parsed = null;
        try {
            parsed = Component.Serializer.fromJson(json);
        } catch (RuntimeException ignored) {
            // Corrupt text falls back to empty rather than dropping the blueprint.
        }
        return parsed == null ? Component.empty() : parsed;
    }

    private static ListTag strings(List<String> values) {
        ListTag list = new ListTag();
        values.forEach(value -> list.add(StringTag.valueOf(value)));
        return list;
    }

    private static List<String> readStrings(ListTag list) {
        List<String> values = new ArrayList<>(list.size());
        for (Tag tag : list) values.add(tag.getAsString());
        return values;
    }

    /** True for air, cave air, void air and structure voids, which a template never asks the reader to place. */
    static boolean isAir(BlockState state) {
        return state.isAir() || state.is(Blocks.STRUCTURE_VOID);
    }
}
