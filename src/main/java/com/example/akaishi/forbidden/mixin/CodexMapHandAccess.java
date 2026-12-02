package com.example.akaishi.forbidden.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 手持秘典第一人称"双手托书"：直接调原版双手拿地图的手臂绘制与俯仰倾角，
 * 让托书姿势、皮肤、袖套与原版地图完全一致（不复制原版实现）。
 */
@Mixin(ItemInHandRenderer.class)
public interface CodexMapHandAccess {
    @Invoker("renderMapHand")
    void forbiddenHex$renderMapHand(PoseStack pose, MultiBufferSource buffers, int light, HumanoidArm arm);

    @Invoker("calculateMapTilt")
    float forbiddenHex$mapTilt(float pitch);
}
