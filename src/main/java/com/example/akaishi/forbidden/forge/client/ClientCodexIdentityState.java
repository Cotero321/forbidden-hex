package com.example.akaishi.forbidden.forge.client;

import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.forge.CodexIdentitySync;
import com.example.akaishi.forbidden.forge.CodexMaterials;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.common.MinecraftForge;

import java.util.Set;

public final class ClientCodexIdentityState {
    private static final CodexIdentitySync.Snapshot EMPTY = new CodexIdentitySync.Snapshot(Set.of(), Set.of(), Set.of());
    private static CodexIdentitySync.Snapshot snapshot = EMPTY;
    private static long revision;

    private ClientCodexIdentityState() {}

    public static void register() {
        CodexIdentitySync.registerClient(ClientCodexIdentityState::replace);
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> replace(EMPTY));
    }

    private static void replace(CodexIdentitySync.Snapshot next) {
        if (!next.equals(snapshot)) {
            snapshot = next;
            revision++;
        }
    }

    public static long revision() {
        return revision;
    }

    public static boolean learned(ResourceLocation chapter) {
        return snapshot.learned().contains(chapter.toString());
    }

    public static boolean encountered(ItemStack stack) {
        return encountered(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), FamiliarMaterialItems.isActivated(stack));
    }

    public static boolean encountered(String item, boolean active) {
        return !CodexMaterials.requiresChapter(item) || snapshot.encountered().contains(CodexMaterials.key(item, active));
    }

    public static boolean identified(ItemStack stack) {
        return identified(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), FamiliarMaterialItems.isActivated(stack));
    }

    public static boolean identified(String item, boolean active) {
        return !CodexMaterials.requiresChapter(item) || snapshot.identified().contains(CodexMaterials.key(item, active));
    }
}
