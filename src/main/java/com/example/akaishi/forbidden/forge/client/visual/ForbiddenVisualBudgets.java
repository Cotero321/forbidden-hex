package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import net.minecraft.resources.ResourceLocation;

/** Forbidden Hex particle budget channels in the local visual library; limits stay in {@code forbidden_hex-client.toml}. */
public final class ForbiddenVisualBudgets {
    /** Spell decoration particles per client tick. */
    public static final ClientVisualBudget.Channel SPELL = ClientVisualBudget.registerChannel(
            new ResourceLocation(AkaishiMod.MOD_ID, "spell"), () -> ForbiddenVisualConfig.SPELL_PARTICLE_BUDGET.get());
    /** Brewing aura, ripple and mist particles per client tick. */
    public static final ClientVisualBudget.Channel BREWING = ClientVisualBudget.registerChannel(
            new ResourceLocation(AkaishiMod.MOD_ID, "brewing"), () -> ForbiddenVisualConfig.PARTICLE_BUDGET.get());

    private ForbiddenVisualBudgets() { }
}
