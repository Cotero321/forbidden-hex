package com.example.akaishi.forbidden.armor;

import com.example.akaishi.forbidden.engine.StartupTable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout.*;

/** 12 套锻造护甲装配声明（从 {@code data/forbidden_hex/engine/armor_assemblies.json} 加载，与 {@code weapon_assemblies.json} 统一口径）。 */
public enum ArmorForgeAssembly implements ForgeAssembly {
    HELMET, CHEST, HEAVY_LEGS, HEAVY_BOOTS,
    LIGHT_HELMET, LIGHT_CHEST, LIGHT_LEGS, LIGHT_BOOTS,
    ROBE_HELMET, ROBE_CHEST, ROBE_BOTTOM, ROBE_BOOTS;

    public record Requirement(int slot, ArmorForgePart part, int count, String role) implements ForgeAssembly.Requirement { }

    /** 离线可解析的纯数据需求声明（不触发 Minecraft 注册表 Bootstrap）。 */
    public record SlotSpec(int slot, String partId, int count, String role) { }

    /** 离线可解析的护甲装配声明。 */
    public record Spec(String id, ArmorStyle style, ArmorPart equipment, List<SlotSpec> requirements) {
        @Nullable
        public SlotSpec requirementAt(int slot) {
            for (SlotSpec req : requirements) if (req.slot() == slot) return req;
            return null;
        }
    }

    private enum Slot {
        MAIN(ASSEMBLY_MAIN),
        MAIN_TWO(ASSEMBLY_MAIN_TWO),
        SECONDARY(ASSEMBLY_SECONDARY),
        LINING(ASSEMBLY_LINING),
        THREAD(ASSEMBLY_THREAD);

        final int index;

        Slot(int index) { this.index = index; }
    }

    private record Assembly(ArmorForgeAssembly assembly, ArmorStyle style, ArmorPart equipment,
                            List<Requirement> requirements) { }

    /** 延迟绑定到 {@link ArmorForgePart}（避免离线自检调用 {@link #loadSpecs()} 时触发 Minecraft 注册表）。 */
    private static final class Holder {
        private static final Map<ArmorForgeAssembly, Assembly> ASSEMBLIES = bindAssemblies();
    }

    private final String id = name().toLowerCase(Locale.ROOT);

    /** 纯数据加载与校验 {@code data/forbidden_hex/engine/armor_assemblies.json}（离线安全）。 */
    public static List<Spec> loadSpecs() {
        var specs = StartupTable.load("armor_assemblies.json", values().length, ArmorForgeAssembly::decodeSpec);
        Set<String> equipmentKeys = new HashSet<>();
        for (var spec : specs) {
            if (!equipmentKeys.add(spec.style().id() + ":" + spec.equipment().id())) {
                throw new IllegalStateException("Duplicate armor equipment mapping in armor_assemblies.json: "
                        + spec.style() + " / " + spec.equipment());
            }
        }
        return specs;
    }

    private static Map<ArmorForgeAssembly, Assembly> bindAssemblies() {
        var specs = loadSpecs();
        Map<String, ArmorForgePart> partsById = Arrays.stream(ArmorForgePart.values())
                .collect(Collectors.toMap(ArmorForgePart::id, p -> p));
        return specs.stream().map(spec -> {
            ArmorForgeAssembly assembly = Arrays.stream(values()).filter(a -> a.id.equals(spec.id())).findFirst()
                    .orElseThrow(() -> new IllegalStateException("Unknown armor assembly " + spec.id()));
            List<Requirement> reqs = spec.requirements().stream().map(slotSpec -> {
                ArmorForgePart part = partsById.get(slotSpec.partId());
                if (part == null) {
                    throw new IllegalStateException("Unknown ArmorForgePart " + slotSpec.partId() + " in " + spec.id());
                }
                String expectedTagPath = expectedMaterialTagPath(slotSpec.role());
                if (!expectedTagPath.equals(part.materialTagId().getPath())) {
                    throw new IllegalStateException("Role " + slotSpec.role() + " conflicts with part "
                            + slotSpec.partId() + " (" + part.materialTagId().getPath() + ")");
                }
                return new Requirement(slotSpec.slot(), part, slotSpec.count(), slotSpec.role());
            }).toList();
            return new Assembly(assembly, spec.style(), spec.equipment(), reqs);
        }).collect(Collectors.toUnmodifiableMap(Assembly::assembly, entry -> entry));
    }

    private static Spec decodeSpec(StartupTable.Row row) {
        String id = row.id();
        boolean known = Arrays.stream(values()).anyMatch(a -> a.id.equals(id));
        if (!known) throw row.invalid("id", "unknown armor assembly");
        ArmorStyle style = row.choice("style", ArmorStyle.class);
        ArmorPart equipment = row.choice("equipment", ArmorPart.class);
        List<SlotSpec> requirements = row.objects("requirements", ArmorForgeAssembly::decodeSlotSpec);
        if (requirements.size() < 3 || requirements.size() > 5) {
            throw row.invalid("requirements", "expected 3..5 requirements, got " + requirements.size());
        }
        Set<Integer> seenSlots = new HashSet<>();
        for (SlotSpec req : requirements) {
            if (!seenSlots.add(req.slot())) {
                throw row.invalid("requirements", "duplicate slot " + req.slot());
            }
        }
        return new Spec(id, style, equipment, requirements);
    }

    private static SlotSpec decodeSlotSpec(StartupTable.Fields fields) {
        Slot slot = fields.choice("slot", Slot.class);
        String partId = fields.text("part");
        int count = fields.count("count", 64);
        String role = fields.text("role");
        if (expectedMaterialTagPath(role) == null) {
            throw fields.invalid("role", "unknown armor role " + role);
        }
        return new SlotSpec(slot.index, partId, count, role);
    }

    @Nullable
    private static String expectedMaterialTagPath(String role) {
        return switch (role) {
            case "metal", "secondary_metal", "back_plate" -> "materials/metals";
            case "leather", "sole" -> "materials/leathers";
            case "silk" -> "materials/silks";
            case "thread" -> "materials/threads";
            default -> null;
        };
    }

    public String id() { return id; }
    public ArmorStyle style() { return Holder.ASSEMBLIES.get(this).style(); }
    public ArmorPart equipment() { return Holder.ASSEMBLIES.get(this).equipment(); }
    public List<Requirement> requirements() { return Holder.ASSEMBLIES.get(this).requirements(); }
    public long sourceCost() { return ArmorForgeRules.sourceCost(style(), equipment()); }

    public ItemStack preview() { return new ItemStack(ArmorForgeContent.armor(style(), equipment()).get()); }

    @Nullable
    static ArmorForgeAssembly forEquipment(ArmorStyle style, ArmorPart part) {
        for (ArmorForgeAssembly recipe : values()) {
            if (recipe.style() == style && recipe.equipment() == part) return recipe;
        }
        return null;
    }

    @Nullable
    public Requirement requirementAt(int slot) {
        for (Requirement requirement : requirements()) {
            if (requirement.slot() == slot) return requirement;
        }
        return null;
    }

    public ItemStack assemble(Container storage) {
        if (!acceptsContents(storage, -1)) return ItemStack.EMPTY;
        var requirements = requirements();
        ItemStack[] materials = new ItemStack[requirements.size()];
        for (int index = 0; index < requirements.size(); index++) {
            Requirement required = requirements.get(index);
            ItemStack stack = storage.getItem(required.slot());
            if (stack.getCount() < required.count()) return ItemStack.EMPTY;
            materials[index] = required.part().material(stack);
            if (materials[index].isEmpty() || com.example.akaishi.forbidden.equipment.EquipmentBalance.material(
                    net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(materials[index].getItem()).toString(),
                    com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems.isActivated(materials[index])) == null) {
                return ItemStack.EMPTY;
            }
        }
        ItemStack result = preview();
        ForgedArmorItem.writeAssemblyData(result, this, materials);
        return result;
    }

    record SealedMaterial(String id, boolean activated) { }

    List<SealedMaterial> materials(ListTag components) {
        var requirements = requirements();
        var equipment = equipment();
        List<SealedMaterial> materials = new java.util.ArrayList<>(requirements.size());
        int index = 0;
        for (Requirement required : requirements) {
            if (index + required.count() > components.size()) return List.of();
            CompoundTag first = components.getCompound(index);
            String material = first.getString(ForgedArmorItem.COMPONENT_MATERIAL);
            boolean active = first.getBoolean(ForgedArmorItem.COMPONENT_ACTIVATED);
            if (required.part().rawMaterial(material).isEmpty()) return List.of();
            for (int i = 0; i < required.count(); i++) {
                CompoundTag component = components.getCompound(index++);
                if (!required.role().equals(component.getString(ForgedArmorItem.COMPONENT_TYPE))
                        || !equipment.id().equals(component.getString(ForgedArmorItem.COMPONENT_PART))
                        || !required.part().id().equals(component.getString(ForgedArmorItem.COMPONENT_ID))
                        || !material.equals(component.getString(ForgedArmorItem.COMPONENT_MATERIAL))
                        || active != component.getBoolean(ForgedArmorItem.COMPONENT_ACTIVATED)) {
                    return List.of();
                }
            }
            materials.add(new SealedMaterial(material, active));
        }
        return index == components.size() ? materials : List.of();
    }

    ArmorMaterialStats.Budget contribution(ListTag components) {
        ArmorMaterialStats.Budget total = ArmorMaterialStats.Budget.ZERO;
        var requirements = requirements();
        List<SealedMaterial> materials = materials(components);
        for (int i = 0; i < materials.size(); i++) {
            SealedMaterial material = materials.get(i);
            total = total.plus(ArmorMaterialStats.forId(material.id(), material.activated()).scale(requirements.get(i).count()));
        }
        return total;
    }
}
