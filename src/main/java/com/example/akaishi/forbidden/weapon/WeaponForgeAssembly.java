package com.example.akaishi.forbidden.weapon;

import com.example.akaishi.forbidden.armor.ArmorForgePart;
import com.example.akaishi.forbidden.armor.ForgeAssembly;
import com.example.akaishi.forbidden.armor.ForgeAssemblyPart;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import static com.example.akaishi.forbidden.armor.ArmorForgeSlotLayout.*;

/** Five existing wells, with the armor forge's shared fasteners, lining and stitches. */
public enum WeaponForgeAssembly implements ForgeAssembly {
    SWORD("sword", WeaponForgePart.STRAIGHT_BLADE, WeaponForgePart.SHORT_GRIP, 1, 1, 1, 1.0D, 1.6D, 1.0D),
    SPEAR("spear", WeaponForgePart.SPEARHEAD, WeaponForgePart.LONG_HAFT, 1, 1, 2, 1.15D, 1.2D, 1.0D),
    WARHAMMER("warhammer", WeaponForgePart.HAMMER_HEAD, WeaponForgePart.LONG_HAFT, 2, 2, 2, 1.6D, 0.8D, 1.5D);

    public record Requirement(int slot, ForgeAssemblyPart part, int count, String role)
            implements ForgeAssembly.Requirement { }

    private final String id;
    private final List<Requirement> requirements;
    private final double damageMultiplier;
    private final double attackSpeed;
    private final double durabilityMultiplier;

    WeaponForgeAssembly(String id, WeaponForgePart head, WeaponForgePart handle, int fasteners,
                        int lining, int thread, double damageMultiplier, double attackSpeed, double durabilityMultiplier) {
        this.id = id;
        this.damageMultiplier = damageMultiplier;
        this.attackSpeed = attackSpeed;
        this.durabilityMultiplier = durabilityMultiplier;
        this.requirements = List.of(
                new Requirement(ASSEMBLY_MAIN, head, 1, "head"),
                new Requirement(ASSEMBLY_MAIN_TWO, ArmorForgePart.METAL_FASTENER, fasteners, "fastener"),
                new Requirement(ASSEMBLY_SECONDARY, handle, 1, "grip"),
                new Requirement(ASSEMBLY_LINING, ArmorForgePart.LINING, lining, "wrap"),
                new Requirement(ASSEMBLY_THREAD, ArmorForgePart.STITCH_BUNDLE, thread, "thread"));
    }

    public String id() { return id; }
    public double damageMultiplier() { return damageMultiplier; }
    public double attackSpeed() { return attackSpeed; }
    public double durabilityMultiplier() { return durabilityMultiplier; }
    @Override public long sourceCost() { return 0L; }
    @Override public List<Requirement> requirements() { return requirements; }
    @Override public ItemStack preview() { return new ItemStack(WeaponForgeContent.weapon(this).get()); }

    @Nullable
    @Override
    public Requirement requirementAt(int slot) {
        for (Requirement required : requirements) if (required.slot() == slot) return required;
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
