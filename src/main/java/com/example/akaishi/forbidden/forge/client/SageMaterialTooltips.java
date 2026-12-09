package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.armor.ArmorForgePart;
import com.example.akaishi.forbidden.armor.ForgedArmorItem;
import com.example.akaishi.forbidden.familiar.core.FamiliarPartSlot;
import com.example.akaishi.forbidden.material.SageMaterialIdentity;
import com.example.akaishi.forbidden.wand.WandItem;
import com.example.akaishi.forbidden.wand.WandPartCatalog;
import com.example.akaishi.forbidden.wand.WandPartItem;
import com.example.akaishi.forbidden.weapon.ForgedWeaponItem;
import com.example.akaishi.forbidden.weapon.WeaponForgePart;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Locale;

/** Descriptions follow actual registered material and component identities, without changing item data. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SageMaterialTooltips {
    private SageMaterialTooltips() { }

    @SubscribeEvent
    public static void append(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty()) return;
        for (FamiliarPartSlot slot : FamiliarPartSlot.ORDER) {
            if (!stack.is(slot.item())) continue;
            if (!SageMaterialIdentity.isSageMaterial(slot.material(stack))) return;
            event.getToolTip().add(Component.translatable("tooltip.forbidden_hex.sage.familiar_part", slot.label())
                    .withStyle(ChatFormatting.GRAY));
            event.getToolTip().add(Component.translatable("tooltip.forbidden_hex.sage.circulation")
                    .withStyle(ChatFormatting.GOLD));
            return;
        }
        if (stack.getItem() instanceof WandPartItem) {
            WandPartCatalog.Entry entry = WandPartCatalog.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath());
            if (entry == null || !SageMaterialIdentity.isSageId(entry.materialItem())) return;
            var materialId = net.minecraft.resources.ResourceLocation.tryParse(entry.materialItem());
            var material = materialId == null ? ItemStack.EMPTY
                    : BuiltInRegistries.ITEM.getOptional(materialId).map(ItemStack::new).orElse(ItemStack.EMPTY);
            if (material.isEmpty()) return;
            event.getToolTip().add(Component.translatable("item.forbidden_hex.armor_part.material", material.getHoverName())
                    .withStyle(ChatFormatting.GRAY));
            event.getToolTip().add(Component.translatable("tooltip.forbidden_hex.sage.wand_part",
                    Component.translatable("tooltip.forbidden_hex.sage.wand_" + entry.kind().name().toLowerCase(Locale.ROOT)))
                    .withStyle(ChatFormatting.GRAY));
        } else if (!hasSageMaterial(stack)) {
            return;
        }
        // Armor and weapon parts already supply their material and recipe uses in appendHoverText.
        event.getToolTip().add(Component.translatable("tooltip.forbidden_hex.sage.circulation").withStyle(ChatFormatting.GOLD));
    }

    private static boolean hasSageMaterial(ItemStack stack) {
        if (SageMaterialIdentity.isSageMaterial(stack)) return true;
        for (ArmorForgePart part : ArmorForgePart.values()) {
            if (part.matches(stack)) return SageMaterialIdentity.isSageMaterial(part.material(stack));
        }
        WeaponForgePart weaponPart = WeaponForgePart.forPart(stack);
        if (weaponPart != null) return SageMaterialIdentity.isSageMaterial(weaponPart.material(stack));
        if (stack.getItem() instanceof ForgedWeaponItem) {
            for (String role : List.of("head", "grip", "fastener", "wrap", "thread")) {
                if (SageMaterialIdentity.isSageMaterial(ForgedWeaponItem.componentMaterial(stack, role))) return true;
            }
        }
        if (stack.getItem() instanceof WandItem) {
            for (String partId : List.of(WandItem.tipId(stack), WandItem.handleId(stack), WandItem.coreId(stack))) {
                WandPartCatalog.Entry part = WandPartCatalog.get(partId);
                if (part != null && SageMaterialIdentity.isSageId(part.materialItem())) return true;
            }
        }
        if (stack.getItem() instanceof ForgedArmorItem && stack.hasTag()) {
            for (String key : List.of(ForgedArmorItem.METAL, ForgedArmorItem.BACK_PLATE_METAL,
                    ForgedArmorItem.SECONDARY_METAL, ForgedArmorItem.LEATHER, ForgedArmorItem.THREAD, ForgedArmorItem.SILK)) {
                if (SageMaterialIdentity.isSageId(stack.getTag().getString(key))) return true;
            }
        }
        return false;
    }
}
