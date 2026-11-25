package com.example.akaishi.forbidden.familiar.item;

import com.example.akaishi.forbidden.familiar.ChimeraCoreData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import java.util.List;
import java.util.Locale;

public final class ChimeraCoreItem extends Item {
    public ChimeraCoreItem(Properties properties) { super(properties); }
    /** Legacy/creative blank cores are rolled once on the server; malformed partial NBT is rejected. */
    @Override public void inventoryTick(ItemStack stack, Level level, Entity holder, int slot, boolean selected) {
        if (!level.isClientSide && (!stack.hasTag() || !stack.getTag().contains(ChimeraCoreData.KEY)))
            ChimeraCoreData.write(stack, ChimeraCoreData.random(level.random));
    }
    public static void appendModifiers(List<Component> tooltip, String requirement, double[] modifiers) {
        tooltip.add(Component.translatable("item.forbidden_hex.chimera_core.requirement",
                Component.translatable("chimera.forbidden_hex.requirement." + requirement)).withStyle(ChatFormatting.GOLD));
        String[] attributes = {"health", "attack", "spell_power", "armor", "attack_speed", "move_speed"};
        for (int i = 0; i < attributes.length; i++)
            tooltip.add(Component.translatable("item.forbidden_hex.chimera_core.modifier",
                    Component.translatable("chimera.forbidden_hex.stat." + attributes[i]),
                    String.format(Locale.ROOT, "%+.1f%%", modifiers[i] * 100)).withStyle(ChatFormatting.GRAY));
    }
    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        var core = ChimeraCoreData.read(stack);
        if (core == null) { tooltip.add(Component.translatable("item.forbidden_hex.chimera_core.unformed").withStyle(ChatFormatting.GRAY)); return; }
        appendModifiers(tooltip, core.requirement(), core.modifiers());
        tooltip.add(Component.translatable("item.forbidden_hex.soul_crystal.affinity",
                Component.translatable(core.affinity().translationKey())).withStyle(ChatFormatting.LIGHT_PURPLE));
    }
}
