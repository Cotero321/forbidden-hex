package com.example.akaishi.forbidden.item;



import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.function.Consumer;

/** Opens the hand-held codex through the client input callback. */
public class AkaishiCodexItem extends Item {

    /** 客户端注入：手持翻开 / 合上（common 不引客户端类；专用服务端上保持空操作） */
    private static Consumer<InteractionHand> heldToggle = hand -> {
    };

    public AkaishiCodexItem(Properties properties) {
        super(properties);
    }

    /** 客户端启动时装入手持翻书回调 */
    public static void installHeldToggle(Consumer<InteractionHand> toggle) {
        heldToggle = toggle == null ? hand -> {
        } : toggle;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide) {
            heldToggle.accept(hand);
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.forbidden_hex.forbidden_hex_forbidden_codex.hint"));
        tooltip.add(Component.translatable("codex.forbidden_hex.projection.hint",
                Component.keybind("key.forbidden_hex.codex_projection")));
    }
}
