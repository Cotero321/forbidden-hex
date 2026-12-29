package com.example.akaishi.forbidden.weapon;

import com.example.akaishi.forbidden.ForbiddenItemTags;
import com.example.akaishi.forbidden.armor.ArmorForgePart;
import com.example.akaishi.forbidden.armor.ForgeAssembly;
import com.example.akaishi.forbidden.armor.ForgeAssemblyPart;
import com.example.akaishi.forbidden.equipment.EquipmentBalance;
import com.example.akaishi.forbidden.magic.table.StartupTable;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import com.example.akaishi.forbidden.weapon.ForgedWeaponActions.Template;
import com.google.gson.JsonObject;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout.*;

/** Five existing wells, with the armor forge's shared fasteners, lining and stitches. */
public enum WeaponForgeAssembly implements ForgeAssembly {
    // These identities and their order are part of the registered item and forge menu contracts.
    SWORD, SPEAR, WARHAMMER;

    public enum Technique { STANDARD, SWEEP, HEAVY_STRIKE }

    public record Requirement(int slot, ForgeAssemblyPart part, int count, String role)
            implements ForgeAssembly.Requirement { }

    private record Assembly(WeaponForgeAssembly weapon, Template action, Technique technique,
                            ForgedWeaponActions.Binding binding, List<Requirement> requirements) {}

    private static final Map<WeaponForgeAssembly, Assembly> ASSEMBLIES =
            StartupTable.load("weapon_assemblies.json", values().length, WeaponForgeAssembly::decode).stream()
                    .collect(Collectors.toUnmodifiableMap(Assembly::weapon, entry -> entry));

    private final String id = name().toLowerCase(Locale.ROOT);

    private static Assembly decode(StartupTable.Row row) {
        WeaponForgeAssembly weapon = Arrays.stream(values()).filter(w -> w.id.equals(row.id())).findFirst()
                .orElseThrow(() -> row.invalid("id", "unknown forged item"));
        Template action = row.choice("action", Template.class);
        Technique technique = row.choice("technique", Technique.class);
        boolean heavy = technique == Technique.HEAVY_STRIKE;
        if (heavy && action.feedback() != ForgedWeaponActions.HitFeedback.HEAVY_SHOCKWAVE)
            throw row.invalid("action", "heavy strike requires a shockwave template");
        // Keep the sound registry lazy. The common content phase precedes content.sounds.
        Supplier<SoundEvent> sound = switch (row.location("impact_sound").toString()) {
            case "forbidden_hex:weapon.forged.sword_slash" -> () -> AkaishiForbiddenSounds.WEAPON_FORGED_SWORD_SLASH.getOrNull();
            case "forbidden_hex:weapon.forged.spear_thrust" -> () -> AkaishiForbiddenSounds.WEAPON_FORGED_SPEAR_THRUST.getOrNull();
            case "forbidden_hex:weapon.forged.warhammer_slam" -> () -> AkaishiForbiddenSounds.WEAPON_FORGED_WARHAMMER_SLAM.getOrNull();
            default -> throw row.invalid("impact_sound", "unknown forged weapon sound");
        };
        var binding = new ForgedWeaponActions.Binding(action.spec(), sound, row.positive("volume"), heavy);
        var balance = weapon.template();
        if (balance == null || !balance.has("parts") || balance.getAsJsonArray("parts").size() != 5)
            throw row.invalid("id", "missing five-part equipment balance");
        // Preserve the existing component NBT order. Balance indices put the grip before the fastener.
        List<Requirement> requirements = List.of(
                requirement(row, balance, 0, ASSEMBLY_MAIN, "head", "metal", weaponPart(row, "head")),
                requirement(row, balance, 2, ASSEMBLY_MAIN_TWO, "fastener", "metal", ArmorForgePart.METAL_FASTENER),
                requirement(row, balance, 1, ASSEMBLY_SECONDARY, "grip", "handle", weaponPart(row, "grip")),
                requirement(row, balance, 3, ASSEMBLY_LINING, "wrap", "leather", ArmorForgePart.LINING),
                requirement(row, balance, 4, ASSEMBLY_THREAD, "thread", "thread", ArmorForgePart.STITCH_BUNDLE));
        return new Assembly(weapon, action, technique, binding, requirements);
    }

    private static WeaponForgePart weaponPart(StartupTable.Row row, String role) {
        String partId = row.text(role);
        var tag = role.equals("grip") ? WeaponForgeMaterials.HANDLES : ForbiddenItemTags.MATERIAL_METALS;
        for (WeaponForgePart part : WeaponForgePart.values()) {
            if (part.id().equals(partId) && part.materialTag().equals(tag)) return part;
        }
        throw row.invalid(role, "invalid part for slot " + partId);
    }

    private static Requirement requirement(StartupTable.Row row, JsonObject balance, int index, int slot,
                                           String role, String material, ForgeAssemblyPart part) {
        String partId;
        if (part instanceof ArmorForgePart armor) {
            partId = armor.id();
            if (!row.text(role).equals(partId)) throw row.invalid(role, "expected " + partId);
        } else {
            partId = ((WeaponForgePart) part).id();
        }
        int count = row.count(role + "_count", 64);
        var expected = balance.getAsJsonArray("parts").get(index).getAsJsonArray();
        if (!partId.equals(expected.get(0).getAsString()) || !material.equals(expected.get(2).getAsString()))
            throw row.invalid(role, "part or material conflicts with equipment_balance.json");
        if (count != expected.get(1).getAsInt())
            throw row.invalid(role + "_count", "count conflicts with equipment_balance.json");
        return new Requirement(slot, part, count, role);
    }

    public String id() { return id; }
    public Template action() { return ASSEMBLIES.get(this).action(); }
    public Technique technique() { return ASSEMBLIES.get(this).technique(); }
    public ForgedWeaponActions.Binding binding() { return ASSEMBLIES.get(this).binding(); }
    JsonObject template() { return EquipmentBalance.table("weapons").getAsJsonObject(id); }
    public double damageMultiplier() { return template().get("baseDamage").getAsDouble() / 6; }
    public double attackSpeed() { return template().get("baseSpeed").getAsDouble(); }
    public double durabilityMultiplier() { return template().get("lifeScale").getAsDouble(); }
    @Override public long sourceCost() { return 0L; }
    @Override public List<Requirement> requirements() { return ASSEMBLIES.get(this).requirements(); }
    @Override public ItemStack preview() { return new ItemStack(WeaponForgeContent.weapon(this).get()); }

    @Nullable
    @Override
    public Requirement requirementAt(int slot) {
        for (Requirement required : requirements()) if (required.slot() == slot) return required;
        return null;
    }

    @Override
    public boolean acceptsContents(Container storage, int replacingSlot) {
        if (storage == null || storage.getContainerSize() <= ASSEMBLY_THREAD) return false;
        for (int slot = ASSEMBLY_MAIN; slot <= ASSEMBLY_THREAD; slot++) {
            ItemStack stack = storage.getItem(slot);
            if (slot == replacingSlot || stack.isEmpty()) continue;
            Requirement required = requirementAt(slot);
            if (required == null || WeaponForgeMaterials.fromPart(required.part(), stack).isEmpty()) return false;
        }
        return true;
    }

    /** Pure result calculation; the block entity owns the eventual atomic input consumption. */
    @Override
    public ItemStack assemble(Container storage) {
        if (!acceptsContents(storage, -1)) return ItemStack.EMPTY;
        var requirements = requirements();
        List<ItemStack> materials = new ArrayList<>(requirements.size());
        for (Requirement required : requirements) {
            ItemStack part = storage.getItem(required.slot());
            if (part.getCount() < required.count()) return ItemStack.EMPTY;
            ItemStack material = WeaponForgeMaterials.fromPart(required.part(), part);
            if (material.isEmpty()) return ItemStack.EMPTY;
            materials.add(material);
        }
        return ForgedWeaponItem.create(this, materials);
    }
}
