package com.example.akaishi.forbidden.action.client.render;

import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.render.SurfaceLayers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 动作随姿态表面层桥接，统一委托给本体 {@link SurfaceLayers}，自动跳过光影阴影阶段采集。
 */
public final class ActionSurfaceBridge {
    private ActionSurfaceBridge() {
    }

    public static boolean shouldSkipCapture() {
        return PostComposite.deferred() && ClientShaderCompatibility.shadowPass();
    }

    /** 必绘发光遮罩（在强制原版或着色器缺失时仍保留安全材质）。 */
    public static void emissive(String host, ResourceLocation material, ResourceLocation texture,
                                MultiBufferSource base, Consumer<VertexConsumer> geometry) {
        if (shouldSkipCapture()) {
            return;
        }
        SurfaceLayers.emissive(host, material, texture, base, geometry);
    }

    /** 跟随当前姿态的多层材质覆盖（需提交完整 NEW_ENTITY 四边形，顶点数为 4 的倍数）。 */
    public static void layers(String host, MultiBufferSource base, Consumer<SurfaceLayers.Layers> geometry) {
        if (shouldSkipCapture()) {
            return;
        }
        SurfaceLayers.layers(host, base, geometry);
    }

    /** 仅拷贝当前视图矩阵的延后局部绘制，回调必须只读且不得保留外部缓冲。 */
    public static void posed(ResourceLocation host, PoseStack pose, MultiBufferSource base,
                             BiConsumer<PoseStack, MultiBufferSource> draw) {
        if (shouldSkipCapture()) {
            return;
        }
        SurfaceLayers.posed(host, pose, base, draw);
    }
}
