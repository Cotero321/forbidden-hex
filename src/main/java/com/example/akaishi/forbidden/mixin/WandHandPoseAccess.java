package com.example.akaishi.forbidden.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ItemInHandRenderer.class)
public interface WandHandPoseAccess {
    @Accessor("mainHandItem") ItemStack forbiddenHex$mainHandItem();
    @Accessor("offHandItem") ItemStack forbiddenHex$offHandItem();
    @Accessor("oMainHandHeight") float forbiddenHex$previousMainHeight();
    @Accessor("mainHandHeight") float forbiddenHex$mainHeight();
    @Accessor("oOffHandHeight") float forbiddenHex$previousOffHeight();
    @Accessor("offHandHeight") float forbiddenHex$offHeight();
    @Invoker("renderArmWithItem")
    void forbiddenHex$sampleArm(AbstractClientPlayer player, float partial, float pitch, InteractionHand hand,
            float swing, ItemStack stack, float equip, PoseStack pose, MultiBufferSource noVertices, int light);
}
