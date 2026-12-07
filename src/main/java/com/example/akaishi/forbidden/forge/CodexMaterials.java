package com.example.akaishi.forbidden.forge;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.codex.CodexTable;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellCoreItem;
import com.example.akaishi.forbidden.wand.WandItem;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.wand.WandPartCatalog;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Persistent first possession, including ordinary and activated forms of the same item. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID)
public final class CodexMaterials {
    private static final String PREFIX = "forbidden_hex:codex/seen_material/";
    private static final Set<String> MATERIALS = catalog();
    static final List<String> ORDER = List.copyOf(MATERIALS);

    private CodexMaterials() {}

    public static String key(String item, boolean activated) {
        return activated ? item + "/active" : item;
    }

    public static String appendixItem(String suffix) {
        String path = suffix.substring("appendix.".length());
        return AkaishiMod.MOD_ID + ":" + switch (path) {
            case "moon_salt", "sulfurous_acid", "quicklime", "philosophers_stone", "slaked_lime_bottle",
                    "wood_ash", "grass_ash", "transmutation_dust" -> "forbidden_hex_" + path;
            default -> path;
        };
    }

    private static Set<String> catalog() {
        Set<String> result = new TreeSet<>();
        for (var part : WandPartCatalog.all().values()) {
            result.add(key(part.materialItem(), part.activated()));
        }
        for (var node : CodexTable.all()) {
            for (var page : node.pages()) {
                if (page.suffix().startsWith("appendix.")) {
                    result.add(appendixItem(page.suffix()));
                }
            }
        }
        for (AncientSpell spell : AncientSpell.values()) {
            result.add("ancient/" + spell.id());
        }
        return result;
    }

    static String savedKey(String material) {
        return PREFIX + material.replace(':', '/');
    }

    static void observe(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) return;
        String item = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        String key = key(item, FamiliarMaterialItems.isActivated(stack));
        var state = SanityServiceImpl.state(player);
        if (state == null) return;
        if (MATERIALS.contains(key)) state.markCodexUnlock(savedKey(key));
        ItemStack core = stack.getItem() instanceof WandItem ? WandItem.spell(stack) : stack;
        AncientSpell spell = AncientSpellCoreItem.spell(core);
        if (spell != null) {
            state.markCodexUnlock(savedKey("ancient/" + spell.id()));
            CodexReadingProgress.mark(player, "ancient_core");
        }
        CodexReadingProgress.observe(player, stack, item);
    }

    private static void watch(ServerPlayer player, AbstractContainerMenu menu) {
        menu.addSlotListener(new ContainerListener() {
            @Override
            public void slotChanged(AbstractContainerMenu changed, int slot, ItemStack stack) {
                if (changed.getSlot(slot).container == player.getInventory()) observe(player, stack);
            }

            @Override
            public void dataChanged(AbstractContainerMenu changed, int field, int value) {}
        });
    }

    private static void join(ServerPlayer player) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) observe(player, inventory.getItem(i));
        watch(player, player.inventoryMenu);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) join(player);
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) join(player);
    }

    @SubscribeEvent
    public static void openMenu(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player) watch(player, event.getContainer());
    }

    @SubscribeEvent
    public static void pickUp(PlayerEvent.ItemPickupEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) observe(player, event.getStack());
    }

    @SubscribeEvent
    public static void craft(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) observe(player, event.getCrafting());
    }
}
