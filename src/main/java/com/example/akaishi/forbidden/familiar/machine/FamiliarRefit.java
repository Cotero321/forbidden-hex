package com.example.akaishi.forbidden.familiar.machine;

import com.example.akaishi.forbidden.familiar.FamiliarContent;
import com.example.akaishi.forbidden.familiar.core.FamiliarContractState;
import com.example.akaishi.forbidden.familiar.core.FamiliarData;
import com.example.akaishi.forbidden.familiar.item.FamiliarContractItem;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Material-only refit. A menu owns its staging container and invokes the transaction on the server thread. */
public final class FamiliarRefit {
    public static final int CONTRACT = 0;
    public static final int MATERIALS = FamiliarWorkbenchSlotLayout.MATERIAL_SLOT_COUNT;
    public static final int SLOT_COUNT = 1 + MATERIALS;

    public enum Status { READY, NO_CONTRACT, NOT_OWNER, NOT_STORED, INVALID_MATERIAL, LEGACY_REMAINS, NO_CHANGES, MISSING_BIOMASS, DONE }
    public record Quote(Status status, int biomass) { }
    private record Plan(Quote quote, List<String> materials, int activated, int changed, int revivalCost) { }

    private FamiliarRefit() { }

    /** Validates the registered item as well as its family and optional activation identity. */
    public static boolean acceptsMaterial(ItemStack stack) {
        if (!FamiliarMaterialItems.isFamiliarMaterial(stack)) return false;
        var definition = FamiliarMaterialItems.definition(FamiliarMaterialItems.materialId(stack));
        if (definition == null || !stack.is(definition.item().get())) return false;
        if (!FamiliarMaterialItems.isActivated(stack)) return true;
        return definition.activationAllowed() && definition.activationBiomassCost() > 0
                && ("activated:" + definition.id()).equals(stack.getTag().getString(FamiliarMaterialItems.ACTIVATION_TRAIT_TAG));
    }

    public static Quote quote(Container slots, ServerPlayer player) { return plan(slots, player).quote(); }

    public static Quote apply(Container slots, ServerPlayer player) {
        var plan = plan(slots, player);
        if (plan.quote().status() != Status.READY) return plan.quote();
        // Edit only the material keys. This preserves unknown metadata, souls, Chimera data
        // and exactly the same contract identity, even in old saves.
        ItemStack contract = slots.getItem(CONTRACT);
        CompoundTag data = contract.getTag().getCompound(FamiliarContractItem.DATA_KEY);
        var original = FamiliarContractItem.readData(contract).materials();
        CompoundTag history = data.getCompound("ReplacedLegacyMaterials");
        for (int i = 0; i < MATERIALS; i++) {
            if ((plan.changed() & (1 << i)) != 0 && !isCurrentMaterial(original.get(i))) {
                history.putString(Integer.toString(i), original.get(i));
            }
        }
        if (!history.isEmpty()) data.put("ReplacedLegacyMaterials", history);
        data.putString("Materials", String.join("\u0000", plan.materials()));
        data.putInt("MaterialBiomassCost", plan.revivalCost());
        if (plan.activated() == 0) data.remove("ActivatedMaterialSlots");
        else data.putInt("ActivatedMaterialSlots", plan.activated());
        int remaining = plan.quote().biomass();
        for (int i = 0; remaining > 0 && i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.is(LifeFurnaceContent.BIOMASS.get())) continue;
            int used = Math.min(stack.getCount(), remaining);
            player.getInventory().removeItem(i, used);
            remaining -= used;
        }
        for (int index = 0; index < MATERIALS; index++) {
            if ((plan.changed() & (1 << index)) != 0) slots.removeItem(index + 1, 1);
        }
        slots.setChanged();
        player.getInventory().setChanged();
        return new Quote(Status.DONE, plan.quote().biomass());
    }

    private static Plan plan(Container slots, ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator()) return rejected(Status.NOT_OWNER);
        if (slots.getContainerSize() != SLOT_COUNT) return rejected(Status.INVALID_MATERIAL);
        ItemStack contract = slots.getItem(CONTRACT);
        if (!contract.is(FamiliarContent.FAMILIAR_CONTRACT.get()) || contract.getCount() != 1 || !contract.hasTag()
                || !contract.getTag().contains(FamiliarContractItem.DATA_KEY, Tag.TAG_COMPOUND)) return rejected(Status.NO_CONTRACT);
        FamiliarData data = FamiliarContractItem.readData(contract);
        if (!data.isOwnedBy(player.getUUID())) return rejected(Status.NOT_OWNER);
        var state = data.contractState();
        if (state != FamiliarContractState.STORED && state != FamiliarContractState.STORED_LEGACY_MATERIALS) return rejected(Status.NOT_STORED);
        if (data.materials().size() != MATERIALS) return rejected(Status.INVALID_MATERIAL);
        var materials = new ArrayList<>(data.materials());
        int changed = 0, activation = data.activatedMaterialSlots(), biomass = 0, revivalCost = 0;
        for (int index = 0; index < MATERIALS; index++) {
            ItemStack input = slots.getItem(index + 1);
            int bit = 1 << index;
            String original = materials.get(index);
            if (!input.isEmpty()) {
                if (input.getCount() != 1 || !acceptsMaterial(input)) return rejected(Status.INVALID_MATERIAL);
                String replacement = FamiliarMaterialItems.materialId(input);
                boolean active = FamiliarMaterialItems.isActivated(input);
                if (!replacement.equals(FamiliarMaterialItems.canonicalId(original)) || data.isMaterialActivated(index) != active) {
                    changed |= bit;
                    activation = active ? activation | bit : activation & ~bit;
                    materials.set(index, replacement);
                    biomass += FamiliarMaterialItems.definition(replacement).biomassCost();
                }
            }
            // Old or no-longer-tagged materials remain in the pact until the player
            // stages legal replacements for every invalid slot in one transaction.
            if (!isCurrentMaterial(materials.get(index))) return rejected(Status.LEGACY_REMAINS);
            revivalCost += FamiliarMaterialItems.definition(materials.get(index)).biomassCost();
        }
        if (changed == 0) return rejected(Status.NO_CHANGES);
        int available = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(LifeFurnaceContent.BIOMASS.get())) available += stack.getCount();
        }
        return new Plan(new Quote(available >= biomass ? Status.READY : Status.MISSING_BIOMASS, biomass), materials, activation, changed, revivalCost);
    }

    private static boolean isCurrentMaterial(String material) {
        return FamiliarMaterialItems.isFamiliarMaterial(FamiliarMaterialItems.stack(material));
    }

    private static Plan rejected(Status status) { return new Plan(new Quote(status, 0), List.of(), 0, 0, 0); }
}
