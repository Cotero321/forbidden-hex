package com.example.akaishi.forbidden.visual.api.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.example.akaishi.forbidden.visual.internal.client.ItemSurfaceDispatcher;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Client-only, additive baked-item surface hooks. Register during client setup. */
public final class ItemSurfaces {
    private ItemSurfaces() { }

    public interface Surface {
        /** Base geometry has already been submitted. Do not modify the stack or model. */
        default void render(Context context) { }
    }

    public record Context(ItemStack stack, BakedModel model, PoseStack pose,
                          MultiBufferSource buffers, ItemDisplayContext display, int light, int overlay) { }

    public static void register(Item item, Surface surface) {
        ItemSurfaceDispatcher.register(item, surface);
    }

    /** Used by the item-renderer mixin and custom renderers; scope always restores on exceptions. */
    public static void withContext(ItemDisplayContext display, MultiBufferSource buffers, Runnable draw) {
        ItemSurfaceDispatcher.withContext(display, buffers, draw);
    }

    /**
     * Called by the item-renderer mixin after renderModelLists. True means the registered overlay was handled;
     * the already-submitted vanilla base is retained. Custom renderers can use withContext around their draws.
     */
    public static boolean afterModel(ItemStack stack, BakedModel model, PoseStack pose, int light, int overlay) {
        return ItemSurfaceDispatcher.afterModel(stack, model, pose, light, overlay);
    }
}
