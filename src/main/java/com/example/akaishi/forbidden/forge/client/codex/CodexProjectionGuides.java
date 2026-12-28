package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.altar.SourceAltarRules;
import com.example.akaishi.forbidden.forge.client.projection.ProjectionKeys;
import com.example.akaishi.forbidden.projection.CodexProjectionBinding;
import com.example.akaishi.forbidden.projection.builtin.BuiltinProjections;
import com.example.akaishi.forbidden.ritual.RitualCategory;
import com.example.akaishi.forbidden.ritual.RitualLayout;
import com.example.akaishi.forbidden.transmutation.LifeFurnaceRules;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Book-page guides for the built-in projections: ritual circle, life furnace area and altar ranges. */
final class CodexProjectionGuides {
    private static final String KEY = "codex.forbidden_hex.projection.";
    private static final int INK = CodexHeldPages.INK;
    private static final int CORE = 0xFF2E2343;
    private static final int PEDESTAL = 0xFF996D3D;
    private static final int[] STABILIZERS = {0xFF476256, 0xFF70907F, 0xFF9BB0A3};

    private CodexProjectionGuides() {
    }

    static boolean hasGuide(CodexHeldIndex.Entry entry) {
        CodexProjectionBinding binding = CodexProjection.binding(entry);
        if (binding == null) return false;
        var id = binding.blueprint();
        return id.equals(BuiltinProjections.SOURCE_ALTAR_ENVIRONMENT) || id.equals(BuiltinProjections.LIFE_FURNACE_AREA)
                || id.equals(BuiltinProjections.RITUAL_CIRCLE);
    }

    static void drawGuide(CodexHeldPages.Page page, CodexHeldIndex.Entry entry) {
        CodexProjectionBinding binding = CodexProjection.binding(entry);
        if (binding == null) return;
        Component button = CodexBookKeys.PROJECTION.getTranslatedKeyMessage();
        if (!CodexHeldReferencePages.currentMobDrops().isEmpty()) {
            // Both facing pages have an action. Show the existing sneak modifier on the structure side.
            button = Minecraft.getInstance().options.keyShift.getTranslatedKeyMessage().copy().append(" + ").append(button);
        }
        var id = binding.blueprint();
        if (id.equals(BuiltinProjections.RITUAL_CIRCLE)) {
            drawRitual(page, entry, binding, button);
        } else if (id.equals(BuiltinProjections.LIFE_FURNACE_AREA)) {
            drawFurnace(page, button);
        } else {
            drawLights(page, entry, button);
        }
    }

    private static void drawFurnace(CodexHeldPages.Page page, Component button) {
        page.center(text("furnace_title"), 8, 0.8f, INK);
        for (int y = 0; y < LifeFurnaceRules.STRUCTURE_HEIGHT; y++) {
            for (int x = 0; x < LifeFurnaceRules.STRUCTURE_WIDTH; x++) {
                float px = 15 + x * 8;
                float py = 70 - y * 8;
                int color = x == 0 && y == 0 ? CORE : 0x37699F9C;
                page.box(px, py, px + 7, py + 7, color);
            }
        }
        page.wrap(text("furnace_dimensions", LifeFurnaceRules.STRUCTURE_WIDTH,
                LifeFurnaceRules.STRUCTURE_DEPTH, LifeFurnaceRules.STRUCTURE_HEIGHT), 50, 31, 26, 74, 0.58f, 6, INK, false);
        page.wrap(text("furnace_guide", button), 6, 83, 68, 120, 0.6f, 6.5f, INK, false);
    }

    private static void drawLights(CodexHeldPages.Page page, CodexHeldIndex.Entry entry, Component button) {
        page.center(text("lights_title"), 8, 0.82f, INK);
        float y = page.wrap(text("lights_guide", button, SourceAltarRules.RADIUS, SourceAltarRules.BASE_HEIGHT,
                SourceAltarRules.EXTENDED_HEIGHT), 6, 25, 68, 74, 0.63f, 7, INK, false);
        if (entry.progress().visibleStages() >= 3) {
            page.wrap(text("offerings_guide", button, SourceAltarRules.PEDESTAL_RADIUS,
                    SourceAltarRules.PEDESTAL_HEIGHT), 6, y + 7, 68, 119, 0.63f, 7, INK, false);
        }
    }

    private static void drawRitual(CodexHeldPages.Page page, CodexHeldIndex.Entry entry, CodexProjectionBinding binding,
                                   Component button) {
        page.center(text("ritual_title"), 8, 0.81f, INK);
        Item center = centerItem(entry.node().id().getPath());
        if (center != Items.AIR) {
            ItemStack stack = new ItemStack(center);
            page.item(stack, 14, 24, 11);
            page.fit(stack.getHoverName(), 22, 30, 0.65f, 0.47f, 5, INK);
        }
        RitualCategory[] chalks = RitualCategory.values();
        int chalk = 0xFF000000 | chalks[Math.min(binding.variant(), chalks.length - 1)].rgb();
        for (int z = -RitualLayout.REACH; z <= RitualLayout.REACH; z++) {
            for (int x = -RitualLayout.REACH; x <= RitualLayout.REACH; x++) {
                drawCell(page, x, z, 0x217C6048);
            }
        }
        drawCell(page, 0, 0, CORE);
        RitualLayout.CHALK.forEach(offset -> CodexChalkRunes.draw(page, offset[0], offset[1],
                15.5f + (offset[0] + RitualLayout.REACH) * 6,
                34.5f + (offset[1] + RitualLayout.REACH) * 6, 5.5f, chalk));
        RitualLayout.PEDESTALS.forEach(offset -> drawCell(page, offset[0], offset[1], PEDESTAL));
        for (int i = 0; i < RitualLayout.STABILIZER_TIERS.size(); i++) {
            int color = STABILIZERS[i % STABILIZERS.length];
            RitualLayout.STABILIZER_TIERS.get(i).forEach(offset -> drawCell(page, offset[0], offset[1], color));
        }
        Component stageKey = ProjectionKeys.LAYER.getTranslatedKeyMessage();
        page.wrap(text(binding.cycleVariants() ? "ritual_general_guide" : "ritual_guide", button, stageKey),
                6, 90, 68, 122, 0.62f, 6.5f, INK, false);
    }

    private static Item centerItem(String entry) {
        return switch (entry) {
            case "white_skip_night" -> Items.BELL;
            case "red_summon_lightning" -> Items.LIGHTNING_ROD;
            case "ender_return_to_respawn" -> Items.ENDER_EYE;
            case "summon_chimera" -> Items.NETHER_STAR;
            default -> Items.AIR;
        };
    }

    private static void drawCell(CodexHeldPages.Page page, int east, int south, int color) {
        float x = 13 + (east + RitualLayout.REACH) * 6;
        float y = 32 + (south + RitualLayout.REACH) * 6;
        page.box(x, y, x + 5, y + 5, color);
    }

    private static Component text(String key, Object... arguments) {
        return Component.translatable(KEY + key, arguments);
    }
}
