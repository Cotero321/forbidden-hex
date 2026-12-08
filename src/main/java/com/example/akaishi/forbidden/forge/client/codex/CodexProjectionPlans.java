package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.altar.SourceAltarRules;
import com.example.akaishi.forbidden.ritual.RitualCategory;
import com.example.akaishi.forbidden.ritual.RitualLayout;
import com.example.akaishi.forbidden.transmutation.LifeFurnaceRules;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The world projection to open from each unlocked reference entry. */
final class CodexProjectionPlans {
    private static final String KEY = "codex.forbidden_hex.projection.";
    private static final int INK = CodexHeldPages.INK;
    private static final int CORE = 0xFF2E2343;
    private static final int PEDESTAL = 0xFF996D3D;
    private static final int[] STABILIZERS = {0xFF476256, 0xFF70907F, 0xFF9BB0A3};

    enum Plan {
        NONE, SOURCE, MOTHER, LIGHTS, OFFERINGS, FURNACE,
        RITUAL, SKIP_NIGHT, SUMMON_LIGHTNING, RETURN, CHIMERA;

        boolean ritual() {
            return ordinal() >= RITUAL.ordinal();
        }

        RitualCategory chalk() {
            return switch (this) {
                case SUMMON_LIGHTNING -> RitualCategory.NETHER;
                case RETURN -> RitualCategory.END;
                default -> RitualCategory.OVERWORLD;
            };
        }

        Item centerItem() {
            return switch (this) {
                case SKIP_NIGHT -> Items.BELL;
                case SUMMON_LIGHTNING -> Items.LIGHTNING_ROD;
                case RETURN -> Items.ENDER_EYE;
                case CHIMERA -> Items.NETHER_STAR;
                default -> Items.AIR;
            };
        }
    }

    private CodexProjectionPlans() {}

    static Plan structureOn(CodexHeldNav.View view, CodexHeldIndex.Entry entry) {
        if (CodexSourceAltarPage.isOpen(view)) return entry.progress().visibleStages() >= 2 ? Plan.SOURCE : Plan.NONE;
        // Keep the chapter's original text shortcut. Its structure guide precedes the recipe and loot appendices.
        return view.page() < CodexHeldPages.proseSpreads(entry) ? plan(entry) : Plan.NONE;
    }

    static Plan plan(CodexHeldIndex.Entry entry) {
        if (!entry.state().readable()) return Plan.NONE;
        int stage = entry.progress().visibleStages();
        if (stage == 0) return Plan.NONE;
        return switch (entry.node().id().getPath()) {
            case "black_goat_mother" -> Plan.MOTHER;
            case "candles" -> Plan.LIGHTS;
            case "life_furnace_area" -> stage >= 2 ? Plan.FURNACE : Plan.NONE;
            case "ritual_layout" -> stage >= 2 ? Plan.RITUAL : Plan.NONE;
            case "white_skip_night" -> Plan.SKIP_NIGHT;
            case "red_summon_lightning" -> Plan.SUMMON_LIGHTNING;
            case "ender_return_to_respawn" -> Plan.RETURN;
            case "summon_chimera" -> Plan.CHIMERA;
            default -> Plan.NONE;
        };
    }

    static boolean hasGuide(CodexHeldIndex.Entry entry) {
        Plan plan = plan(entry);
        return plan == Plan.LIGHTS || plan == Plan.FURNACE || plan.ritual();
    }

    static void drawGuide(CodexHeldPages.Page page, CodexHeldIndex.Entry entry) {
        Plan plan = plan(entry);
        Component button = CodexBookKeys.PROJECTION.getTranslatedKeyMessage();
        if (!CodexHeldReferencePages.currentMobDrops().isEmpty()) {
            // Both facing pages have an action. Show the existing sneak modifier on the structure side.
            button = Minecraft.getInstance().options.keyShift.getTranslatedKeyMessage().copy().append(" + ").append(button);
        }
        if (plan.ritual()) {
            drawRitual(page, plan, button);
            return;
        }
        if (plan == Plan.FURNACE) {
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
            return;
        }
        page.center(text("lights_title"), 8, 0.82f, INK);
        float y = page.wrap(text("lights_guide", button, SourceAltarRules.RADIUS, SourceAltarRules.BASE_HEIGHT,
                SourceAltarRules.EXTENDED_HEIGHT), 6, 25, 68, 74, 0.63f, 7, INK, false);
        if (entry.progress().visibleStages() >= 3) {
            page.wrap(text("offerings_guide", button, SourceAltarRules.PEDESTAL_RADIUS,
                    SourceAltarRules.PEDESTAL_HEIGHT), 6, y + 7, 68, 119, 0.63f, 7, INK, false);
        }
    }

    private static void drawRitual(CodexHeldPages.Page page, Plan plan, Component button) {
        page.center(text("ritual_title"), 8, 0.81f, INK);
        if (plan.centerItem() != Items.AIR) {
            ItemStack stack = new ItemStack(plan.centerItem());
            page.item(stack, 14, 24, 11);
            page.fit(stack.getHoverName(), 22, 30, 0.65f, 0.47f, 5, INK);
        }
        int chalk = 0xFF000000 | plan.chalk().rgb();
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
            int color = STABILIZERS[i];
            RitualLayout.STABILIZER_TIERS.get(i).forEach(offset -> drawCell(page, offset[0], offset[1], color));
        }
        page.wrap(text(plan == Plan.RITUAL ? "ritual_general_guide" : "ritual_guide", button),
                6, 90, 68, 122, 0.62f, 6.5f, INK, false);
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
