package com.example.akaishi.forbidden.familiar.core;

import com.example.akaishi.AkaishiMod;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.Locale;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import static com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId.*;

public enum FamiliarBookSkill {
    TRAIL_CLAW(1, 8, 10, Form.CLAWS, 0),
    AMBUSH_CLAW(2, 12, 12, Form.CLAWS, 0),
    TETHER_TONGUE(2, 12, 10, Form.ONLY_FROG, 0),
    WHEELING_SWEEP(3, 24, 18, Form.FLIGHT, 0),
    TRIPPING_POUNCE(1, 10, 12, Form.WOLF_CAT, 0),
    DISRUPTING_TAIL(4, 30, 28, Form.ONLY_DRAGON, 8),
    SHIELDBREAKER_CLAW(4, 32, 25, Form.CLAWS, 0),
    SHADOW_FEINT(3, 22, 20, Form.ONLY_CAT, 0),
    SPIRIT_BOLT(1, 8, 6, Form.ANY, 0),
    ECHO_DISCIPLINE(2, 0, 0, Form.ONLY_BAT, 0),
    EMBER_BRAND(2, 16, 12, Form.ANY, 0),
    CRYSTAL_FAN(3, 22, 12, Form.ANY, 1),
    STILL_FOCUS(3, 10, 20, Form.ANY, 0),
    SILENCING_CALL(4, 32, 30, Form.BAT_PARROT, 2),
    TIDAL_ECHO(3, 22, 12, Form.ONLY_FROG, 0),
    TWIN_SOUL_REPRISE(4, 28, 24, Form.ANY, 32),
    GUARDIAN_STEP(1, 8, 12, Form.ANY, 0),
    WOUND_LICK(1, 10, 24, Form.WOLF_CAT, 0),
    VENOM_CLEANSE(2, 16, 22, Form.ONLY_FROG, 0),
    SHELTERING_WING(2, 14, 20, Form.FLIGHT, 0),
    HEALING_CHORUS(3, 24, 30, Form.ANY, 2),
    NIGHT_VIGIL(4, 34, 40, Form.ANY, 4),
    STITCHED_GUARD(3, 18, 20, Form.ANY, 4),
    TWIN_SOUL_AEGIS(4, 36, 45, Form.ANY, 32),
    LILY_CROSSING(2, 18, 24, Form.ONLY_FROG, 0),
    FLEET_FOLLOW(1, 6, 12, Form.ANY, 0),
    STEPPING_STONE(2, 12, 12, Form.CLAWS, 8),
    CURRENT_GUIDE(2, 14, 18, Form.ONLY_FROG, 0),
    ROPE_CROSSING(3, 20, 24, Form.FLIGHT, 0),
    FEATHER_FALL(3, 18, 22, Form.FLIGHT, 0),
    UNDERTOW_ESCAPE(2, 14, 15, Form.ONLY_FROG, 0),
    ARROW_TURN(2, 20, 18, Form.FLIGHT, 0),
    SCENT_TRAIL(1, 6, 10, Form.WOLF_CAT, 0),
    TREETOP_SENTRY(1, 6, 12, Form.FLIGHT, 0),
    WALL_ECHO(2, 12, 16, Form.ONLY_BAT, 0),
    ORE_SIGHT(2, 12, 18, Form.ANY, 1),
    POLLEN_TRAIL(2, 10, 16, Form.PARROT_FROG, 0),
    HOMEWARD_MARKS(3, 16, 15, Form.ANY, 0),
    EMBER_SCENT(3, 16, 20, Form.CLAWS, 0),
    TREMOR_WATCH(4, 26, 30, Form.ONLY_BAT, 2),
    RIPE_GRAIN(1, 6, 10, Form.ANY, 0),
    SEED_ROW(1, 6, 8, Form.ANY, 0),
    HERD_HOME(2, 12, 18, Form.ONLY_WOLF, 0),
    HONEY_SCOUT(1, 6, 12, Form.BAT_PARROT, 0),
    WOOL_SHEAR(2, 10, 15, Form.ANY, 0),
    FRUIT_PICK(3, 14, 18, Form.CAT_FROG, 0),
    HARVEST_ROW(3, 20, 25, Form.ANY, 8),
    FLOCK_BELL(4, 26, 35, Form.WOLF_PARROT, 0),
    FETCH_ITEM(1, 6, 8, Form.ANY, 0),
    SORT_CHEST(2, 12, 12, Form.ANY, 0),
    TORCH_SUPPLY(1, 4, 8, Form.ANY, 0),
    CHEST_INDEX(2, 8, 12, Form.ANY, 0),
    FURNACE_TENDER(3, 12, 16, Form.ANY, 0),
    PACK_RUN(4, 28, 32, Form.WOLF_DRAGON, 4),
    RATION_DELIVERY(2, 12, 24, Form.FLIGHT, 0),
    CRAFT_SUPPLIES(3, 20, 20, Form.ANY, 1),
    FIRE_WATCH(1, 5, 8, Form.ANY, 0),
    SNOW_PROBE(1, 6, 10, Form.CLAWS, 0),
    EXTINGUISH(2, 14, 18, Form.FROG_FLIGHT, 0),
    TRIPWIRE_TRACE(2, 10, 14, Form.CAT_BAT, 0),
    AIR_GUIDE(3, 18, 20, Form.ONLY_FROG, 0),
    BLAST_ESCAPE(4, 30, 32, Form.ANY, 8),
    SAND_RESCUE(3, 22, 24, Form.CLAWS, 8),
    RESCUE_LINE(4, 40, 60, Form.FLIGHT, 4);

    private enum Form {
        ANY(), CLAWS(WOLF, CAT, DRAGON), FLIGHT(BAT, PARROT, DRAGON), WOLF_CAT(WOLF, CAT),
        BAT_PARROT(BAT, PARROT), PARROT_FROG(PARROT, FROG), CAT_FROG(CAT, FROG),
        WOLF_PARROT(WOLF, PARROT), WOLF_DRAGON(WOLF, DRAGON), FROG_FLIGHT(FROG, BAT, PARROT, DRAGON),
        CAT_BAT(CAT, BAT), ONLY_FROG(FROG), ONLY_BAT(BAT), ONLY_CAT(CAT), ONLY_DRAGON(DRAGON), ONLY_WOLF(WOLF);
        final List<FamiliarTemplateId> templates;
        Form(FamiliarTemplateId... values) { templates = List.of(values); }
    }

    private final String id = name().toLowerCase(Locale.ROOT);
    private final int rank, cost, cooldownSeconds, requiredTraits;
    private final Form form;
    private RegistrySupplier<Item> book;

    FamiliarBookSkill(int rank, int cost, int cooldownSeconds, Form form, int requiredTraits) {
        this.rank = rank;
        this.cost = cost;
        this.cooldownSeconds = cooldownSeconds;
        this.form = form;
        this.requiredTraits = requiredTraits;
    }

    public String id() { return id; }
    public int rank() { return rank; }
    public int minLevel() { return (rank - 1) * 3; }
    public int cost() { return cost; }
    public int cooldownTicks() { return cooldownSeconds * 20; }
    public Item item() { return book.get(); }
    public boolean craftable() { return ordinal() % 8 < 6; }
    public int group() { return ordinal() / 8; }

    public boolean supports(FamiliarTemplateId template) {
        return template != null && template.isConfigured() && (form == Form.ANY || form.templates.contains(template));
    }

    public boolean supports(FamiliarTemplateId template, int traits) {
        return supports(template) && (traits & requiredTraits) == requiredTraits;
    }

    public static FamiliarBookSkill byId(String id) {
        for (var skill : values()) if (skill.id.equals(id)) return skill;
        return null;
    }

    public static void register() {
        var items = RegistrarManager.get(AkaishiMod.MOD_ID).get(Registries.ITEM);
        for (var skill : values()) {
            skill.book = items.register(new ResourceLocation(AkaishiMod.MOD_ID, "familiar_skill_book_" + skill.id),
                    () -> new Item(new Item.Properties().stacksTo(1)) {
                        @Override public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
                            String base = "gui.forbidden_hex.familiar_info.book.";
                            lines.add(Component.translatable(base + "requirements", skill.rank, skill.minLevel(),
                                    Component.translatable(base + "form." + skill.id)).withStyle(ChatFormatting.GOLD));
                            lines.add(Component.translatable(base + "source." + skill.id).withStyle(ChatFormatting.GRAY));
                            lines.add(Component.translatable(base + "cost", skill.cost, skill.cooldownSeconds).withStyle(ChatFormatting.DARK_AQUA));
                        }
                    });
        }
    }
}
