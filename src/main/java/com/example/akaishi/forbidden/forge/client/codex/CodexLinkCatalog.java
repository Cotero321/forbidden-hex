package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.brewing.BrewingFumeItem;
import com.example.akaishi.forbidden.familiar.item.FamiliarMaterialItems;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellCoreItem;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Registry IDs map to authored sections independently of game language and paper layout. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CodexLinkCatalog {
    private static final ResourceLocation RESOURCE = new ResourceLocation(AkaishiMod.MOD_ID, "codex/links.json");
    private static final ResourceLocation ANCIENT = new ResourceLocation(AkaishiMod.MOD_ID, "ancient_spells");
    private static final Map<String, Map<ResourceLocation, Target>> EMPTY = Map.of();
    private static Map<String, Map<ResourceLocation, Target>> links = EMPTY;

    record Target(ResourceLocation node, int stage, int paragraph, @Nullable CodexGuideReferences.Key reference) {}

    private CodexLinkCatalog() {}

    @Nullable
    static Target item(ItemStack stack) {
        if (stack.isEmpty()) return null;
        if (FamiliarMaterialItems.isActivated(stack)) {
            String material = FamiliarMaterialItems.materialId(stack);
            if (material != null) {
                return new Target(CodexGuideReferences.id("transmutation"), 2, -1,
                        new CodexGuideReferences.Key(CodexGuideReferences.Kind.PROCESS, CodexGuideProcesses.activationPage(material)));
            }
        }
        var spell = AncientSpellCoreItem.spell(stack);
        if (spell != null) {
            var stages = CodexGuideText.stages(ANCIENT);
            for (int stage = 0; stage < stages.size(); stage++) {
                var paragraphs = stages.get(stage);
                for (int i = 0; i < paragraphs.size(); i++) {
                    var paragraph = paragraphs.get(i);
                    if (paragraph.condition().equals("ancient") && paragraph.value().equals(spell.id())) {
                        return new Target(ANCIENT, stage + 1, i, null);
                    }
                }
            }
        }

        if (stack.getItem() instanceof BrewingFumeItem) {
            var kind = BrewingFumeItem.kind(stack);
            Target target = kind == null ? null : lookup("fumes", kind);
            if (target != null) return target;
        }
        if (stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION)
                || stack.is(Items.LINGERING_POTION) || stack.is(Items.TIPPED_ARROW)) {
            Target target = lookup("potions", BuiltInRegistries.POTION.getKey(PotionUtils.getPotion(stack)));
            if (target != null) return target;
        }
        Target target = lookup("items", BuiltInRegistries.ITEM.getKey(stack.getItem()));
        if (target != null) return target;
        if (stack.getItem() instanceof BlockItem block) {
            return lookup("blocks", BuiltInRegistries.BLOCK.getKey(block.getBlock()));
        }
        if (stack.getItem() instanceof SpawnEggItem egg) {
            return lookup("entities", BuiltInRegistries.ENTITY_TYPE.getKey(egg.getType(stack.getTag())));
        }
        return null;
    }

    @Nullable
    static Target block(BlockState state) {
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        Target target = lookup("blocks", id);
        return target != null ? target : lookup("items", BuiltInRegistries.ITEM.getKey(state.getBlock().asItem()));
    }

    @Nullable
    static Target entity(Entity entity) {
        return lookup("entities", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
    }

    @Nullable
    private static Target lookup(String registry, ResourceLocation id) {
        return id == null ? null : links.getOrDefault(registry, Map.of()).get(id);
    }

    @SubscribeEvent
    public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) CodexLinkCatalog::reload);
    }

    private static void reload(ResourceManager manager) {
        var resource = manager.getResource(RESOURCE);
        if (resource.isEmpty()) {
            links = EMPTY;
            return;
        }
        try (var reader = resource.get().openAsReader()) {
            JsonObject data = JsonParser.parseReader(reader).getAsJsonObject();
            Map<String, Map<ResourceLocation, Target>> loaded = new HashMap<>();
            for (var category : data.entrySet()) {
                Map<ResourceLocation, Target> registry = new HashMap<>();
                for (var entry : category.getValue().getAsJsonObject().entrySet()) {
                    JsonArray address = entry.getValue().getAsJsonArray();
                    String chapter = address.get(0).getAsString();
                    int stage = address.get(1).getAsInt();
                    var page = address.get(2).getAsJsonPrimitive();
                    var reference = page.isString() ? CodexGuideReferences.Key.parse(page.getAsString()) : null;
                    if (page.isString() && reference == null) throw new IllegalArgumentException("Invalid diagram " + page);
                    int paragraph = page.isNumber() ? page.getAsInt() : -1;
                    if (stage < 1 || paragraph < -1) {
                        throw new IllegalArgumentException("Invalid codex link for " + entry.getKey());
                    }
                    registry.put(new ResourceLocation(entry.getKey()),
                            new Target(new ResourceLocation(AkaishiMod.MOD_ID, chapter), stage, paragraph, reference));
                }
                loaded.put(category.getKey(), Map.copyOf(registry));
            }
            links = Map.copyOf(loaded);
        } catch (IOException | RuntimeException error) {
            links = EMPTY;
            LogUtils.getLogger().error("Could not load codex link catalog {}", RESOURCE, error);
        }
    }
}
