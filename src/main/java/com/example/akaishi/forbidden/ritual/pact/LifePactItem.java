package com.example.akaishi.forbidden.ritual.pact;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class LifePactItem extends Item {
    public LifePactItem() {
        super(new Item.Properties().stacksTo(1));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown() || player.isSpectator()) return InteractionResultHolder.pass(stack);
        if (player instanceof ServerPlayer binder) LifePactBindings.bindSelf(binder, stack);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity holder, int slot, boolean selected) {
        if (!(holder instanceof ServerPlayer player) || player.tickCount % 20 != 0) return;
        LifePact.ReadResult read = LifePact.read(stack);
        if (read.status() != LifePact.Status.OK) return;
        var identity = read.identity();
        var pact = stack.getTagElement(LifePact.ROOT);
        if (identity.ownerId().equals(player.getUUID()) && !pact.getBoolean(LifePact.BROKEN)
                && LifePactDeaths.contains(player.serverLevel(), identity.targetId())) {
            pact.putBoolean(LifePact.BROKEN, true);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        LifePact.ReadResult read = LifePact.read(stack);
        if (read.status() != LifePact.Status.OK) {
            tooltip.add(read.status().message().copy().withStyle(ChatFormatting.GRAY));
            return;
        }
        var pact = stack.getTagElement(LifePact.ROOT);
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(read.identity().entityType());
        Component target = pact.contains(LifePact.NAME, Tag.TAG_STRING)
                ? Component.literal(pact.getString(LifePact.NAME))
                : type.map(EntityType::getDescription)
                      .orElseGet(() -> Component.literal(read.identity().entityType().toString()));
        if (pact.getBoolean(LifePact.BROKEN)) {
            tooltip.add(LifePact.Status.TARGET_DEAD.message().copy().withStyle(ChatFormatting.RED));
        }
        tooltip.add(Component.translatable(LifePact.MESSAGE + "target", target).withStyle(ChatFormatting.GRAY));
    }
}
