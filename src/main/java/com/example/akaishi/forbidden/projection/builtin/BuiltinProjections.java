package com.example.akaishi.forbidden.projection.builtin;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.projection.CodexProjectionBinding;
import com.example.akaishi.forbidden.projection.ProjectionApi;
import com.example.akaishi.forbidden.ritual.RitualCategory;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Registers the mod's own projection blueprints and the codex chapters that open them. */
public final class BuiltinProjections {
    public static final ResourceLocation MOTHER_ALTAR = id("black_goat_mother_altar");
    public static final ResourceLocation SOURCE_ALTAR = id("source_altar");
    public static final ResourceLocation RITUAL_CIRCLE = id("ritual_circle");
    public static final ResourceLocation SOURCE_ALTAR_ENVIRONMENT = id("source_altar_environment");
    public static final ResourceLocation LIFE_FURNACE_AREA = id("life_furnace_area");
    /** Knowledge stage of the source energy chapter that unlocks the altar projection on its plan page. */
    public static final int SOURCE_ALTAR_STAGE = 2;

    private static boolean registered;

    private BuiltinProjections() {
    }

    public static synchronized void register() {
        if (registered) return;
        registered = true;
        ProjectionApi.register(MOTHER_ALTAR, new MotherAltarBlueprint());
        ProjectionApi.register(SOURCE_ALTAR, new SourceAltarBlueprint());
        ProjectionApi.register(RITUAL_CIRCLE, new RitualCircleBlueprint());
        ProjectionApi.register(SOURCE_ALTAR_ENVIRONMENT, new SourceAltarEnvironmentBlueprint());
        ProjectionApi.register(LIFE_FURNACE_AREA, new LifeFurnaceAreaBlueprint());

        ProjectionApi.bindCodexEntry(CodexProjectionBinding.of(id("black_goat_mother"), MOTHER_ALTAR, 1));
        ProjectionApi.bindCodexEntry(CodexProjectionBinding.of(id("candles"), SOURCE_ALTAR_ENVIRONMENT, 1)
                .withVariantStages(List.of(1, 3)));
        ProjectionApi.bindCodexEntry(CodexProjectionBinding.of(id("life_furnace_area"), LIFE_FURNACE_AREA, 2));
        ProjectionApi.bindCodexEntry(new CodexProjectionBinding(id("ritual_layout"), RITUAL_CIRCLE, 2,
                chalk(RitualCategory.OVERWORLD), true, List.of()));
        ProjectionApi.bindCodexEntry(CodexProjectionBinding.fixed(id("white_skip_night"), RITUAL_CIRCLE, 1,
                chalk(RitualCategory.OVERWORLD)));
        ProjectionApi.bindCodexEntry(CodexProjectionBinding.fixed(id("red_summon_lightning"), RITUAL_CIRCLE, 1,
                chalk(RitualCategory.NETHER)));
        ProjectionApi.bindCodexEntry(CodexProjectionBinding.fixed(id("ender_return_to_respawn"), RITUAL_CIRCLE, 1,
                chalk(RitualCategory.END)));
        ProjectionApi.bindCodexEntry(CodexProjectionBinding.fixed(id("summon_chimera"), RITUAL_CIRCLE, 1,
                chalk(RitualCategory.OVERWORLD)));
    }

    public static int chalk(RitualCategory category) {
        return RitualCircleBlueprint.variantOf(category);
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(AkaishiMod.MOD_ID, path);
    }
}
