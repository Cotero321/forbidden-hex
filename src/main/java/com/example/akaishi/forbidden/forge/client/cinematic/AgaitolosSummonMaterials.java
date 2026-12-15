package com.example.akaishi.forbidden.forge.client.cinematic;

import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.material.VisualMaterial;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.Map;

public final class AgaitolosSummonMaterials {
    public static final ResourceLocation ROYAL_SUMMON_RIFT = id("royal_summon_rift");
    public static final ResourceLocation ROYAL_SUMMON_BLADE = id("royal_summon_blade");

    public static final ResourceLocation VOID_CORE = id("agaitolos_summon_void_core");
    public static final ResourceLocation VOID_HALO = id("agaitolos_summon_void_halo");
    public static final ResourceLocation RIFT_RIM = id("agaitolos_summon_rift_rim");
    public static final ResourceLocation RIFT_RIM_SURGE = id("agaitolos_summon_rift_rim_surge");
    public static final ResourceLocation VORTEX_ARM = id("agaitolos_summon_vortex_arm");
    public static final ResourceLocation CONTACT_PULSE = id("agaitolos_summon_contact_pulse");
    public static final ResourceLocation CONTACT_FLASH = id("agaitolos_summon_contact_flash");
    public static final ResourceLocation BLADE_WAKE = id("agaitolos_summon_blade_wake");
    public static final ResourceLocation BLADE_TIP_THREAD = id("agaitolos_summon_blade_tip_thread");

    public static final int BLADE_PULSE_STEPS = 12;
    private static final ResourceLocation[] BLADE_SHEEN_STEPS = new ResourceLocation[BLADE_PULSE_STEPS + 1];

    public static final ResourceLocation TEX_VOID_CORE = texture("void_core");
    public static final ResourceLocation TEX_RIFT_RIM = texture("rift_rim");
    public static final ResourceLocation TEX_VORTEX_ARC = texture("vortex_arc");
    public static final ResourceLocation TEX_BLADE_SHEEN = texture("blade_sheen");
    public static final ResourceLocation TEX_PULSE_RING = texture("pulse_ring");
    public static final ResourceLocation TEX_FLASH_CORE = texture("flash_core");

    private static boolean shadersRegistered;
    private static boolean materialsRegistered;

    static {
        for (int stepIndex = 0; stepIndex <= BLADE_PULSE_STEPS; stepIndex++) {
            BLADE_SHEEN_STEPS[stepIndex] = id("agaitolos_summon_blade_sheen_" + stepIndex);
        }
    }

    private AgaitolosSummonMaterials() {
    }

    public static synchronized void register() {
        registerShaders();
        registerMaterials();
    }

    public static synchronized void registerShaders() {
        if (shadersRegistered) {
            return;
        }
        shadersRegistered = true;
        ClientVisualShaders.register(ROYAL_SUMMON_RIFT, Map.of(
                "GlowStrength", 1.0F,
                "forbidden_hex_SummonMode", 0.0F,
                "forbidden_hex_TearIntensity", 1.0F,
                "forbidden_hex_SwirlSpeed", 0.85F,
                "forbidden_hex_RiftOpen", 1.0F
        ));
        ClientVisualShaders.register(ROYAL_SUMMON_BLADE, Map.of(
                "GlowStrength", 1.0F,
                "forbidden_hex_BladeMode", 0.0F,
                "forbidden_hex_BladeFlow", 1.1F,
                "forbidden_hex_BladePulse", 0.0F
        ));
    }

    public static synchronized void registerMaterials() {
        if (materialsRegistered) {
            return;
        }
        materialsRegistered = true;
        VisualMaterials.register(VOID_CORE, new VisualMaterial(
                VisualMaterial.Pipeline.SHADER_ALPHA,
                ROYAL_SUMMON_RIFT,
                Map.of(
                        "GlowStrength", 0.85F,
                        "forbidden_hex_SummonMode", 0.0F,
                        "forbidden_hex_TearIntensity", 0.88F,
                        "forbidden_hex_SwirlSpeed", 0.90F,
                        "forbidden_hex_RiftOpen", 1.0F
                )
        ));
        VisualMaterials.register(VOID_HALO, new VisualMaterial(
                VisualMaterial.Pipeline.SHADER_ALPHA,
                ROYAL_SUMMON_RIFT,
                Map.of(
                        "GlowStrength", 0.72F,
                        "forbidden_hex_SummonMode", 0.0F,
                        "forbidden_hex_TearIntensity", 0.30F,
                        "forbidden_hex_SwirlSpeed", 0.60F,
                        "forbidden_hex_RiftOpen", 0.68F
                )
        ));
        VisualMaterials.register(RIFT_RIM, new VisualMaterial(
                VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ROYAL_SUMMON_RIFT,
                Map.of(
                        "GlowStrength", 1.32F,
                        "forbidden_hex_SummonMode", 1.0F,
                        "forbidden_hex_TearIntensity", 1.08F,
                        "forbidden_hex_SwirlSpeed", 1.00F,
                        "forbidden_hex_RiftOpen", 1.0F
                )
        ));
        VisualMaterials.register(RIFT_RIM_SURGE, new VisualMaterial(
                VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ROYAL_SUMMON_RIFT,
                Map.of(
                        "GlowStrength", 1.62F,
                        "forbidden_hex_SummonMode", 1.0F,
                        "forbidden_hex_TearIntensity", 1.36F,
                        "forbidden_hex_SwirlSpeed", 1.45F,
                        "forbidden_hex_RiftOpen", 1.18F
                )
        ));
        VisualMaterials.register(VORTEX_ARM, new VisualMaterial(
                VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ROYAL_SUMMON_RIFT,
                Map.of(
                        "GlowStrength", 1.18F,
                        "forbidden_hex_SummonMode", 2.0F,
                        "forbidden_hex_TearIntensity", 0.96F,
                        "forbidden_hex_SwirlSpeed", 1.15F,
                        "forbidden_hex_RiftOpen", 1.0F
                )
        ));
        VisualMaterials.register(CONTACT_PULSE, new VisualMaterial(
                VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ROYAL_SUMMON_RIFT,
                Map.of(
                        "GlowStrength", 1.28F,
                        "forbidden_hex_SummonMode", 3.0F,
                        "forbidden_hex_TearIntensity", 0.85F,
                        "forbidden_hex_SwirlSpeed", 1.10F,
                        "forbidden_hex_RiftOpen", 1.0F
                )
        ));
        VisualMaterials.register(CONTACT_FLASH, new VisualMaterial(
                VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ROYAL_SUMMON_RIFT,
                Map.of(
                        "GlowStrength", 1.42F,
                        "forbidden_hex_SummonMode", 3.0F,
                        "forbidden_hex_TearIntensity", 1.25F,
                        "forbidden_hex_SwirlSpeed", 1.30F,
                        "forbidden_hex_RiftOpen", 1.0F
                )
        ));
        for (int stepIndex = 0; stepIndex <= BLADE_PULSE_STEPS; stepIndex++) {
            float pulsePhase = stepIndex == 0 ? 0.0F : stepIndex / (float) BLADE_PULSE_STEPS;
            float glowStrength = stepIndex == 0 ? 1.16F : 1.34F;
            VisualMaterials.register(BLADE_SHEEN_STEPS[stepIndex], new VisualMaterial(
                    VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                    ROYAL_SUMMON_BLADE,
                    Map.of(
                            "GlowStrength", glowStrength,
                            "forbidden_hex_BladeMode", 0.0F,
                            "forbidden_hex_BladeFlow", 1.15F,
                            "forbidden_hex_BladePulse", pulsePhase
                    )
            ));
        }
        VisualMaterials.register(BLADE_WAKE, new VisualMaterial(
                VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ROYAL_SUMMON_BLADE,
                Map.of(
                        "GlowStrength", 1.14F,
                        "forbidden_hex_BladeMode", 1.0F,
                        "forbidden_hex_BladeFlow", 1.20F,
                        "forbidden_hex_BladePulse", 0.0F
                )
        ));
        VisualMaterials.register(BLADE_TIP_THREAD, new VisualMaterial(
                VisualMaterial.Pipeline.ENERGY_ADDITIVE,
                ROYAL_SUMMON_BLADE,
                Map.of(
                        "GlowStrength", 1.38F,
                        "forbidden_hex_BladeMode", 2.0F,
                        "forbidden_hex_BladeFlow", 1.35F,
                        "forbidden_hex_BladePulse", 0.0F
                )
        ));
    }

    public static ResourceLocation bladeSheen(float pulseProgress) {
        if (pulseProgress <= 0.0F) {
            return BLADE_SHEEN_STEPS[0];
        }
        int index = Mth.clamp(Math.round(pulseProgress * BLADE_PULSE_STEPS), 1, BLADE_PULSE_STEPS);
        return BLADE_SHEEN_STEPS[index];
    }

    public static ResourceLocation present(ResourceLocation textureLocation) {
        if (textureLocation == null || textureLocation.equals(EnergyGeometry.WHITE)) {
            return EnergyGeometry.WHITE;
        }
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.getResourceManager() == null) {
            return EnergyGeometry.WHITE;
        }
        return client.getResourceManager().getResource(textureLocation).isPresent()
                ? textureLocation
                : EnergyGeometry.WHITE;
    }

    private static ResourceLocation texture(String suffix) {
        return id("textures/visual/agaitolos_summon_" + suffix + ".png");
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation("forbidden_hex", path);
    }
}