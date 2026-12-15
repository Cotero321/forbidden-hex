package com.example.akaishi.forbidden.visual.internal.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.example.akaishi.forbidden.visual.api.client.render.ItemSurfaces;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Collections;

public final class ItemSurfaceDispatcher {
    private record Scope(ItemDisplayContext display, MultiBufferSource buffers) { }
    private static final Map<Item, ItemSurfaces.Surface> SURFACES = new IdentityHashMap<>();
    private static final Set<Item> FAILED = Collections.newSetFromMap(new IdentityHashMap<>());
    private static Scope scope;

    private ItemSurfaceDispatcher() { }

    public static void register(Item item, ItemSurfaces.Surface surface) {
        SURFACES.put(Objects.requireNonNull(item), Objects.requireNonNull(surface));
        FAILED.remove(item);
    }

    public static void withContext(ItemDisplayContext display, MultiBufferSource buffers, Runnable draw) {
        Scope previous = scope;
        scope = new Scope(display, buffers);
        try { draw.run(); }
        finally { scope = previous; }
    }

    public static boolean afterModel(ItemStack stack, BakedModel model, PoseStack pose, int light, int overlay) {
        Scope current = scope;
        ItemSurfaces.Surface surface = SURFACES.get(stack.getItem());
        if (current == null || surface == null || FAILED.contains(stack.getItem())) return false;
        try {
            surface.render(new ItemSurfaces.Context(stack, model, pose, current.buffers(), current.display(), light, overlay));
            return true;
        } catch (RuntimeException failure) {
            if (FAILED.add(stack.getItem())) LogUtils.getLogger().error("Item surface failed; base retained until reload", failure);
            return false;
        }
    }

    public static void reload() { FAILED.clear(); }
}
