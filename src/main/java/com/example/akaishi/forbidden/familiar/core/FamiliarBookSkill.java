package com.example.akaishi.forbidden.familiar.core;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.engine.ReloadableEngineRegistry;
import com.example.akaishi.forbidden.engine.ReloadableEngineTable;
import com.example.akaishi.forbidden.engine.StartupTable;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import static com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId.*;

/** 64 本使魔技能书静态数值表（从 {@code data/forbidden_hex/engine/familiar_skills.json} 加载）。 */
public enum FamiliarBookSkill {
    TRAIL_CLAW, AMBUSH_CLAW, TETHER_TONGUE, WHEELING_SWEEP, TRIPPING_POUNCE, DISRUPTING_TAIL, SHIELDBREAKER_CLAW, SHADOW_FEINT,
    SPIRIT_BOLT, ECHO_DISCIPLINE, EMBER_BRAND, CRYSTAL_FAN, STILL_FOCUS, SILENCING_CALL, TIDAL_ECHO, TWIN_SOUL_REPRISE,
    GUARDIAN_STEP, WOUND_LICK, VENOM_CLEANSE, SHELTERING_WING, HEALING_CHORUS, NIGHT_VIGIL, STITCHED_GUARD, TWIN_SOUL_AEGIS,
    LILY_CROSSING, FLEET_FOLLOW, STEPPING_STONE, CURRENT_GUIDE, ROPE_CROSSING, FEATHER_FALL, UNDERTOW_ESCAPE, ARROW_TURN,
    SCENT_TRAIL, TREETOP_SENTRY, WALL_ECHO, ORE_SIGHT, POLLEN_TRAIL, HOMEWARD_MARKS, EMBER_SCENT, TREMOR_WATCH,
    RIPE_GRAIN, SEED_ROW, HERD_HOME, HONEY_SCOUT, WOOL_SHEAR, FRUIT_PICK, HARVEST_ROW, FLOCK_BELL,
    FETCH_ITEM, SORT_CHEST, TORCH_SUPPLY, CHEST_INDEX, FURNACE_TENDER, PACK_RUN, RATION_DELIVERY, CRAFT_SUPPLIES,
    FIRE_WATCH, SNOW_PROBE, EXTINGUISH, TRIPWIRE_TRACE, AIR_GUIDE, BLAST_ESCAPE, SAND_RESCUE, RESCUE_LINE;

    private enum Form {
        ANY(), CLAWS(WOLF, CAT, DRAGON), FLIGHT(BAT, PARROT, DRAGON), WOLF_CAT(WOLF, CAT),
        BAT_PARROT(BAT, PARROT), PARROT_FROG(PARROT, FROG), CAT_FROG(CAT, FROG),
        WOLF_PARROT(WOLF, PARROT), WOLF_DRAGON(WOLF, DRAGON), FROG_FLIGHT(FROG, BAT, PARROT, DRAGON),
        CAT_BAT(CAT, BAT), ONLY_FROG(FROG), ONLY_BAT(BAT), ONLY_CAT(CAT), ONLY_DRAGON(DRAGON), ONLY_WOLF(WOLF);
        final List<FamiliarTemplateId> templates;
        Form(FamiliarTemplateId... values) { templates = List.of(values); }
    }

    private record Spec(FamiliarBookSkill skill, int rank, int cost, int cooldownSeconds, Form form, int requiredTraits) {}

    private static final Map<String, FamiliarBookSkill> BY_ID = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(FamiliarBookSkill::id, Function.identity()));
    private static final ReloadableEngineTable<Map<FamiliarBookSkill, Spec>> TABLE = ReloadableEngineRegistry.register(
            "familiar_skills", "familiar_skills.json",
            ReloadableEngineTable.SyncMode.SERVER_AND_CLIENT, false,
            (bytes, strict) -> buildSpecs(StartupTable.parse("familiar_skills.json", bytes,
                    values().length, FamiliarBookSkill::decode)),
            Map::size, null);

    private final String id = name().toLowerCase(Locale.ROOT);
    private RegistrySupplier<Item> book;

    private static Map<FamiliarBookSkill, Spec> buildSpecs(List<Spec> specs) {
        EnumMap<FamiliarBookSkill, Spec> map = new EnumMap<>(FamiliarBookSkill.class);
        for (Spec spec : specs) {
            map.put(spec.skill(), spec);
        }
        if (map.size() != values().length) {
            throw new IllegalArgumentException("familiar_skills.json must define all " + values().length + " skills");
        }
        return Map.copyOf(map);
    }

    private static Spec decode(StartupTable.Row row) {
        FamiliarBookSkill skill = BY_ID.get(row.id());
        if (skill == null) throw row.invalid("id", "unknown familiar skill");
        return new Spec(skill, row.count("rank", 4), row.nonNegativeInt("cost", 1000),
                row.nonNegativeInt("cooldown_seconds", 3600), row.choice("form", Form.class),
                row.nonNegativeInt("required_traits", 255));
    }

    public String id() { return id; }
    public int rank() { return TABLE.get().get(this).rank(); }
    public int minLevel() { return (rank() - 1) * 3; }
    public int cost() { return TABLE.get().get(this).cost(); }
    public int cooldownTicks() { return TABLE.get().get(this).cooldownSeconds() * 20; }
    public Item item() { return book.get(); }
    public boolean craftable() { return ordinal() % 8 < 6; }
    public int group() { return ordinal() / 8; }

    public boolean supports(FamiliarTemplateId template) {
        Form form = TABLE.get().get(this).form();
        return template != null && template.isConfigured() && (form == Form.ANY || form.templates.contains(template));
    }

    public boolean supports(FamiliarTemplateId template, int traits) {
        int requiredTraits = TABLE.get().get(this).requiredTraits();
        return supports(template) && (traits & requiredTraits) == requiredTraits;
    }

    public static FamiliarBookSkill byId(String id) {
        return BY_ID.get(id);
    }

    public static void register() {
        var items = RegistrarManager.get(AkaishiMod.MOD_ID).get(Registries.ITEM);
        for (var skill : values()) {
            skill.book = items.register(new ResourceLocation(AkaishiMod.MOD_ID, "familiar_skill_book_" + skill.id),
                    () -> new Item(new Item.Properties().stacksTo(1)) {
                        @Override public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
                            String base = "gui.forbidden_hex.familiar_info.book.";
                            lines.add(Component.translatable(base + "requirements", skill.rank(), skill.minLevel(),
                                    Component.translatable(base + "form." + skill.id)).withStyle(ChatFormatting.GOLD));
                            lines.add(Component.translatable(base + "source." + skill.id).withStyle(ChatFormatting.GRAY));
                            lines.add(Component.translatable(base + "cost", skill.cost(), TABLE.get().get(skill).cooldownSeconds()).withStyle(ChatFormatting.DARK_AQUA));
                        }
                    });
        }
    }
}
