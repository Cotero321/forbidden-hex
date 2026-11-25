package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.item.MagicCoreItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

public final class AncientSpellCoreItem extends Item {
    public static final String SPELL_TAG = "AncientSpell";

    public AncientSpellCoreItem(Properties properties) { super(properties); }

    public static AncientSpell spell(ItemStack stack) {
        return stack.getItem() instanceof AncientSpellCoreItem && stack.hasTag()
                ? AncientSpell.byId(stack.getTag().getString(SPELL_TAG)) : null;
    }

    public static boolean canSocket(ItemStack stack) {
        return stack.getItem() instanceof MagicCoreItem || spell(stack) != null;
    }

    @Override
    public Component getName(ItemStack stack) {
        AncientSpell spell = spell(stack);
        return spell == null ? super.getName(stack) : Component.translatable(spell.translationKey());
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        AncientSpell spell = spell(stack);
        if (spell == null) return;
        tooltip.add(Component.translatable("item.forbidden_hex.ancient_spell_core.info", spell.tier(),
                Component.translatable("item.forbidden_hex.ancient_spell_core.source." + spell.source().id()),
                spell.price()).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(spell.translationKey() + ".effect").withStyle(ChatFormatting.DARK_AQUA));
    }
}
