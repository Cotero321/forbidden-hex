package com.example.akaishi.forbidden.familiar.core;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.armor.ForgeFabrication;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Stable positions in the contract's Materials list and ActivatedMaterialSlots bit mask. */
public enum FamiliarPartSlot implements ForgeFabrication {
    EYES(0, "eyes"),
    HEAD(1, "head"),
    BODY(2, "body"),
    LIMBS(3, "limbs"),
    TRIM(4, "trim");

    public static final List<FamiliarPartSlot> ORDER = List.of(EYES, HEAD, BODY, LIMBS, TRIM);
    private static final String INGREDIENT = "PartMaterial";
    private final int index;
    private final String id;
    private RegistrySupplier<Item> item;
    private RegistrySupplier<Item> template;

    FamiliarPartSlot(int index, String id) {
        this.index = index;
        this.id = id;
    }

    public int index() { return index; }
    public String id() { return id; }
    public Item templateItem() { return template.get(); }
    public Component label() { return Component.translatable("gui.forbidden_hex.familiar_part." + id); }

    public static void register() {
        var items = RegistrarManager.get(AkaishiMod.MOD_ID).get(Registries.ITEM);
        for (var slot : ORDER) {
            slot.template = items.register(new ResourceLocation(AkaishiMod.MOD_ID, "familiar_part_template_" + slot.id),
                    () -> new Item(new Item.Properties().stacksTo(1)) {
                        @Override public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
                            lines.add(Component.translatable("item.forbidden_hex.familiar_part_template.hint"));
                        }
                    });
            slot.item = items.register(new ResourceLocation(AkaishiMod.MOD_ID, "familiar_part_" + slot.id),
                    () -> new Item(new Item.Properties()) {
                        @Override public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
                            ItemStack raw = slot.material(stack);
                            if (raw.isEmpty()) return;
                            lines.add(Component.translatable(FamiliarMaterialItems.isActivated(raw)
                                    ? "gui.forbidden_hex.familiar_refitter.activated" : "item.forbidden_hex.armor_part.material",
                                    raw.getHoverName()));
                        }
                    });
        }
    }

    @Nullable
    public static FamiliarPartSlot forTemplate(ItemStack stack) {
        if (stack.getCount() != 1) return null;
        for (var slot : ORDER) {
            if (stack.is(slot.template.get())) return slot;
        }
        return null;
    }

    @Override public Item item() { return item.get(); }
    @Override public int inputCount() { return 1; }
    @Override public int outputCount() { return 1; }
    @Override public Component materialHint() {
        return Component.translatable("gui.forbidden_hex.armor_forge.fabrication.material.familiar", inputCount());
    }

    @Override public boolean acceptsMaterial(ItemStack raw) {
        if (!FamiliarMaterialItems.isFamiliarMaterial(raw)) return false;
        var definition = FamiliarMaterialItems.definition(FamiliarMaterialItems.materialId(raw));
        if (definition == null || !raw.is(definition.item().get())) return false;
        if (!FamiliarMaterialItems.isActivated(raw)) return true;
        return definition.activationAllowed() && definition.activationBiomassCost() > 0
                && ("activated:" + definition.id()).equals(raw.getTag().getString(FamiliarMaterialItems.ACTIVATION_TRAIT_TAG));
    }

    @Override public ItemStack craft(ItemStack raw) {
        if (!acceptsMaterial(raw)) return ItemStack.EMPTY;
        ItemStack result = new ItemStack(item());
        result.getOrCreateTag().put(INGREDIENT, raw.copyWithCount(1).save(new CompoundTag()));
        return result;
    }

    /** Rejects mismatched parts and obsolete or malformed source materials on every input path. */
    public ItemStack material(ItemStack part) {
        if (!part.is(item()) || !part.hasTag()) return ItemStack.EMPTY;
        ItemStack raw = ItemStack.of(part.getTag().getCompound(INGREDIENT));
        return raw.getCount() == 1 && acceptsMaterial(raw) ? raw : ItemStack.EMPTY;
    }
}
