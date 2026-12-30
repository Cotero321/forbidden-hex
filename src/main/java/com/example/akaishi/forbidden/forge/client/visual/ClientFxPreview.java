package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.action.client.preview.ActionPreviewScene;
import com.example.akaishi.forbidden.action.core.ActionBuiltins;
import com.example.akaishi.forbidden.action.core.ActionRegistry;
import com.example.akaishi.forbidden.action.core.ActionSpec;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.magic.visual.SpellCircleAnimation;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.magic.visual.SpellCarrierForm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.example.akaishi.forbidden.ritual.RitualLayout;
import com.example.akaishi.forbidden.ritual.RitualStabilizerKind;
import com.example.akaishi.forbidden.ritual.RitualTrait;
import java.util.List;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.effect.VisualEffectPlayer;
import com.example.akaishi.forbidden.visual.api.client.particle.GpuParticles;
import com.example.akaishi.forbidden.visual.internal.client.VisualBloomProbe;
import com.example.akaishi.forbidden.visual.internal.client.VisualPipelineShaders;
import net.minecraft.resources.ResourceLocation;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.emission.FxEmission;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.VisualFxRenderer;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.geometry.VisualPulseRenderer;
import com.example.akaishi.forbidden.visual.api.client.render.VisualSigilRenderer;
import com.example.akaishi.forbidden.visual.api.math.VisualColor;
import com.example.akaishi.forbidden.visual.api.particle.GlowMoteOptions;

@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT)
public final class ClientFxPreview {
    private static final MultiBufferSource.BufferSource BUFFER = MultiBufferSource.immediate(new BufferBuilder(8192));
    private static final VisualRenderGraph<VisualPipelineFrame> PREVIEW_GRAPH = VisualRenderGraph.<VisualPipelineFrame>builder()
            .resource(VisualRenderGraph.HOST_OUTPUT, VisualRenderGraph.ResourceKind.EXTERNAL)
            .pass("preview_scene", pass -> render(pass.frame()),
                    VisualRenderGraph.ResourceUse.write(VisualRenderGraph.HOST_OUTPUT))
            .compile();
    private static final ResourceLocation GEOMETRY_PREVIEW_ID = ResourceLocation.tryBuild(AkaishiMod.MOD_ID,
            "pipeline_geometry_preview");
    private static final VisualRenderGraph<VisualPipelineFrame> GEOMETRY_PREVIEW_GRAPH = VisualRenderGraph.<VisualPipelineFrame>builder()
            .resource(VisualRenderGraph.HOST_OUTPUT, VisualRenderGraph.ResourceKind.EXTERNAL)
            .pass("geometry_preview", ClientFxPreview::drawPipelineGeometry,
                    VisualRenderGraph.ResourceUse.write(VisualRenderGraph.HOST_OUTPUT))
            .compile();
    private static ClientLevel geometryLevel;
    private static Vec3 geometryCenter;
    private static long geometryStartTick;
    private static long geometryEndTick;
    private static boolean manualReviewPreviewStarted;
    private static final int CHARGE_TICKS = 60;
    private static final int INTERRUPT_TICK = 34;
    private static final VisualPulseRenderer.Profile GROUND_PULSE =
            new VisualPulseRenderer.Profile(2.9f, 0.32f, 34, 0x483477, 0xC0A3FF);
    private static final VisualPulseRenderer.Profile IMPACT_PULSE =
            new VisualPulseRenderer.Profile(1.75f, 0.27f, 28, 0x8F4928, 0xFFD39B);
    /** 仪式失败反冲代表稿（visual/仪式演出_01/视觉规格.md 第 9 条）：后缘源能冷紫、前锋失败珊瑚。只是演出，与扣 SAN 范围无关。 */
    private static final VisualPulseRenderer.Profile RITUAL_BACKLASH_PULSE =
            new VisualPulseRenderer.Profile(6f, 1.4f, 28, 0x9B7CEB, 0xC1798E);
    /** 祭品吸入代表稿（视觉规格.md 第 6 条）：20 tick 飞行 + 6 tick 落点汇聚。只在本地客户端演示。 */
    private static final int ABSORB_FLIGHT_TICKS = RitualOfferingFlight.TICKS;
    private static final int ABSORB_SETTLE_TICKS = 6;
    private static final int SOURCE_VIOLET = 0x9B7CEB;
    /** 稳固物连线代表稿（视觉规格.md 第 10 条）：红色召雷仪式，16 槽交替摆对口/不对口的非底座稳固物。 */
    private static final int STABILIZER_TICKS = 60;
    private static final int NETHER_RGB = 0xA8432A; // RitualCategory.NETHER
    private static final List<RitualStabilizerKind> DEMO_KINDS = List.of(
            RitualStabilizerKind.SOUL_CANDLE_CLUSTER, RitualStabilizerKind.HANGING_LANTERN,
            RitualStabilizerKind.SLAG_CRUCIBLE, RitualStabilizerKind.FANG_CAGE);
    /** 供能代表稿（第 7 条）：前 40 tick 有源能（energized），后 20 tick 停发，看“立即停、自然消退”。 */
    private static final int CHANNEL_TICKS = 60;
    private static final int CHANNEL_ON_TICKS = 40;
    private static final int CHANNEL_ENERGY_PER_SECOND = 3;
    /** 卡住代表稿（第 8 条）：法阵环与稳固物连线一起变暗，1 Hz 闪烁；颜色按原因（提议色，待用户确认）。 */
    private static final int HOLD_TICKS = 60;
    /** 稳固物共鸣 v3（全粒子）时间表，单位 tick；见 ritual-preview/v3-particles/视觉规格-v3-稳固物共鸣.md。 */
    private static final int RESONANCE_IGNITE_END = 10;
    private static final int RESONANCE_INTERVAL_MATCHED = 10;
    private static final int RESONANCE_INTERVAL_OTHER = 20;
    private static final int RESONANCE_FLIGHT_MATCHED = 16;
    private static final int RESONANCE_FLIGHT_OTHER = 20;
    private static final int RESONANCE_LAST_LAUNCH = 34;
    private static final int RESONANCE_RELEASE_TICK = 52;
    private static final int EMBER_RGB = 0xE0703A;
    private static final int DIM_RGB = 0x6A4652;
    private static final int GLINT_RGB = 0xFFE2C0;
    /** 每个 tick 只发射一次（暂停时游戏时间不走）；start 时复位。 */
    private static int lastResonanceTick = -1;
    private static int holdRgb = 0x726D98;
    /** true 时重放 v3（A/B 对照用）；start 时复位为 v4。 */
    private static boolean legacyV3;
    private static Preview active;
    /** v4 光尘配色（视觉规格-v4-光尘 §4）：加色会提亮，身份色先 ×0.85。 */
    private static final int GLOW_EMBER = glowRgb(EMBER_RGB, 0.85f);
    private static final int GLOW_DIM = glowRgb(DIM_RGB, 0.85f);
    private static final int GLOW_GLINT = glowRgb(GLINT_RGB, 0.85f);
    private static final int GLOW_VIOLET = glowRgb(SOURCE_VIOLET, 0.85f);
    /** 尘层：身份色混冷紫、再压暗，铺氛围不抢主体。 */
    private static final int GLOW_HAZE = glowRgb(VisualColor.mix(EMBER_RGB, SOURCE_VIOLET, 0.45f), 0.55f);
    /** 失败珊瑚（RITUAL_BACKLASH_PULSE 前锋色 C1798E）与其尘层（混冷紫、压暗）。 */
    private static final int GLOW_CORAL = glowRgb(0xC1798E, 0.85f);
    private static final int GLOW_HAZE_VIOLET = glowRgb(SOURCE_VIOLET, 0.5f);
    private static final int GLOW_HAZE_CORAL = glowRgb(VisualColor.mix(0xC1798E, SOURCE_VIOLET, 0.4f), 0.55f);

    private enum Style { SLASH, FLOW, PULSE_GROUND, PULSE_IMPACT, PULSE_BACKLASH, ABSORB, STABILIZERS, CHANNEL, HOLD, SUCCESS, FAILURE, INTERRUPTED }

    private record Preview(ClientLevel level, long start, Style style, Vec3 center, Vec3 forward, Vec3 side,
                           FxEmission emission, RandomSource random, ItemStack item) {
        int resultTick() {
            return style == Style.INTERRUPTED ? INTERRUPT_TICK : CHARGE_TICKS;
        }

        int duration() {
            return switch (style) {
                case FLOW -> 40;
                case SLASH -> 20;
                case PULSE_GROUND -> GROUND_PULSE.durationTicks();
                case PULSE_IMPACT -> IMPACT_PULSE.durationTicks();
                case PULSE_BACKLASH -> RITUAL_BACKLASH_PULSE.durationTicks();
                case ABSORB -> ABSORB_FLIGHT_TICKS + ABSORB_SETTLE_TICKS;
                case STABILIZERS -> STABILIZER_TICKS;
                case CHANNEL -> CHANNEL_TICKS;
                case HOLD -> HOLD_TICKS;
                default -> resultTick() + 20;
            };
        }

        boolean isRitual() {
            return style == Style.SUCCESS || style == Style.FAILURE || style == Style.INTERRUPTED;
        }

        Vec3 arrival() {
            return center.add(side.scale(3.1));
        }

        /** 假想基座悬浮点（方块底 +0.95）；center 本身在地面 +0.09。 */
        Vec3 pedestalPoint() {
            return center.add(side.scale(3d)).add(0d, 0.95d - 0.09d, 0d);
        }

        /** 假想核心中心物品下方（方块底 +1.0）。 */
        Vec3 corePoint() {
            return center.add(0d, 1.0d - 0.09d, 0d);
        }

        /** 二次贝塞尔，中点抬高 0.6 格；进度二次缓入：起步慢、后段加速。 */
        Vec3 absorbPoint(float age) {
            return RitualOfferingFlight.point(pedestalPoint(), corePoint(), age);
        }
    }

    private ClientFxPreview() { }

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        if (FMLEnvironment.production) return;
        event.getDispatcher().register(Commands.literal("fh_vfx_preview")
                .then(Commands.literal("studio").executes(ctx -> studio(false, true)))
                .then(Commands.literal("action")
                        .executes(ctx -> listActions())
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests((ctx, builder) -> {
                                    ActionBuiltins.register();
                                    ActionRegistry.all().stream()
                                            .map(spec -> spec.id().getPath())
                                            .sorted()
                                            .forEach(builder::suggest);
                                    return builder.buildFuture();
                                })
                                .executes(ctx -> startActionPreview(StringArgumentType.getString(ctx, "id"), true))
                                .then(Commands.literal("hud").executes(ctx ->
                                        startActionPreview(StringArgumentType.getString(ctx, "id"), false)))))
                .then(Commands.literal("timeline")
                        .executes(ctx -> display(FxStudio.status()))
                        .then(Commands.literal("start").executes(ctx -> studio(false, false)))
                        .then(Commands.literal("record").executes(ctx -> {
                            var level = Minecraft.getInstance().level;
                            if (level == null) return 0;
                            active = null;
                            FxStudio.stop();
                            RitualReplay.arm(level);
                            return display(List.of(RitualReplay.status()));
                        }))
                        .then(Commands.literal("discard").executes(ctx -> {
                            FxStudio.stop();
                            RitualReplay.reset();
                            return 1;
                        }))
                        .then(Commands.literal("replay").executes(ctx -> studio(true, true)))
                        .then(Commands.literal("play").executes(ctx -> control(() -> FxStudio.play(true))))
                        .then(Commands.literal("pause").executes(ctx -> control(() -> FxStudio.play(false))))
                        .then(Commands.literal("step").executes(ctx -> control(() -> FxStudio.seek(FxStudio.time() + 1))))
                        .then(Commands.literal("loop").executes(ctx -> control(() -> FxStudio.loop = !FxStudio.loop)))
                        .then(Commands.literal("edit").executes(ctx -> control(FxStudio::show)))
                        .then(Commands.literal("speed").then(Commands.argument("rate", FloatArgumentType.floatArg(.1f, 2))
                                .executes(ctx -> control(() -> FxStudio.speed = FloatArgumentType.getFloat(ctx, "rate")))))
                        .then(Commands.literal("seek").then(Commands.argument("tick", IntegerArgumentType.integer(0, 1200))
                                .executes(ctx -> control(() -> FxStudio.seek(IntegerArgumentType.getInteger(ctx, "tick")))))))
                .then(Commands.literal("slash").executes(context -> start(Style.SLASH)))
                .then(Commands.literal("flow").executes(context -> start(Style.FLOW)))
                .then(Commands.literal("pulse")
                        .then(Commands.literal("ground").executes(context -> start(Style.PULSE_GROUND)))
                        .then(Commands.literal("impact").executes(context -> start(Style.PULSE_IMPACT))))
                .then(Commands.literal("ritual")
                        .then(Commands.literal("success").executes(context -> start(Style.SUCCESS)))
                        .then(Commands.literal("failure").executes(context -> start(Style.FAILURE)))
                        .then(Commands.literal("interrupted").executes(context -> start(Style.INTERRUPTED)))
                        .then(Commands.literal("backlash").executes(context -> start(Style.PULSE_BACKLASH))
                                .then(Commands.literal("v3").executes(context -> startV3(Style.PULSE_BACKLASH, 6d))))
                        .then(Commands.literal("absorb").executes(context -> start(Style.ABSORB))
                                .then(Commands.literal("v3").executes(context -> startV3(Style.ABSORB, 6d))))
                        .then(Commands.literal("stabilizers").executes(context -> start(Style.STABILIZERS))
                                .then(Commands.literal("v3").executes(context -> startV3(Style.STABILIZERS, 6d)))
                                .then(Commands.literal("far").executes(context -> start(Style.STABILIZERS, 14d))
                                        .then(Commands.literal("v3").executes(context -> startV3(Style.STABILIZERS, 14d)))))
                        .then(Commands.literal("channel").executes(context -> start(Style.CHANNEL))
                                .then(Commands.literal("v3").executes(context -> startV3(Style.CHANNEL, 6d))))
                        .then(Commands.literal("hold")
                                .then(Commands.literal("no_energy").executes(context -> hold(0x726D98)))
                                .then(Commands.literal("structure").executes(context -> hold(0xC58B3A)))
                                .then(Commands.literal("condition").executes(context -> hold(0x7F95B5)))
                                .then(Commands.literal("no_offering").executes(context -> hold(0xC9B37A)))))
                .then(Commands.literal("trace").executes(ctx -> trace("", 1))
                        .then(Commands.argument("filter", StringArgumentType.word())
                                .executes(ctx -> trace(StringArgumentType.getString(ctx, "filter"), 1))
                                .then(Commands.argument("page", IntegerArgumentType.integer(1, 100))
                                        .executes(ctx -> trace(StringArgumentType.getString(ctx, "filter"),
                                                IntegerArgumentType.getInteger(ctx, "page")))))
                        .then(Commands.literal("start").executes(ctx -> display(PostComposite.diagnostics(true)))))
                .then(Commands.literal("material")
                        .then(Commands.literal("export").executes(ctx -> exportMaterial()))
                        .then(Commands.literal("reset").executes(ctx -> {
                            VisualMaterials.clearPreview();
                            return display(List.of(VisualMaterials.status()));
                        }))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ctx -> material(StringArgumentType.getString(ctx, "id"), null, 0f))
                                .then(Commands.argument("control", StringArgumentType.word())
                                        .then(Commands.argument("value", FloatArgumentType.floatArg(-64, 64))
                                                .executes(ctx -> material(StringArgumentType.getString(ctx, "id"),
                                                        StringArgumentType.getString(ctx, "control"),
                                                        FloatArgumentType.getFloat(ctx, "value")))))))
                .then(Commands.literal("pipeline")
                        .then(Commands.literal("probe").executes(ctx -> {
                            var player = Minecraft.getInstance().player;
                            if (player == null) return 0;
                            long handle = VisualEffectPlayer.play(
                                    ResourceLocation.tryBuild(AkaishiMod.MOD_ID, "engine_probe"),
                                    player.getEyePosition().add(player.getLookAngle().scale(4d)).add(0, -.8d, 0));
                            boolean bloom = handle >= 0 && VisualBloomProbe.activate(80);
                            return display(List.of(handle >= 0
                                    ? "Started data-driven pipeline probe " + handle + (bloom ? " with graph bloom" : " without bloom shader")
                                    : "Pipeline probe asset is not loaded or instance budget is full"));
                        }))
                        .then(Commands.literal("effect")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .executes(ctx -> {
                                            var player = Minecraft.getInstance().player;
                                            if (player == null) return 0;
                                            String name = StringArgumentType.getString(ctx, "id");
                                            ResourceLocation id = ResourceLocation.tryBuild(AkaishiMod.MOD_ID, name);
                                            Vec3 look = player.getLookAngle();
                                            Vec3 origin = player.getEyePosition().add(look.scale(4.2d)).add(0, -.5d, 0);
                                            VisualEffectPlayer.Params params = "word_tether_surge".equals(name)
                                                    ? VisualEffectPlayer.Params.span(-1, -1, 1.0f, 1.0f,
                                                            origin.add(look.scale(5.5d)), 26, 0.48f)
                                                    : VisualEffectPlayer.Params.optical(-1, -1, 1.0f, 1.0f,
                                                            look, 28, 0.55f);
                                            long handle = VisualEffectPlayer.play(id, origin, params);
                                            return display(List.of(handle >= 0
                                                    ? "Started declarative visual effect " + id + " (handle=" + handle + ")"
                                                    : "Effect asset " + id + " not found or budget full (try: ancient_meteor_cataclysm, ancient_solar_judgement, ancient_abyssal_verdict, word_cast_bloom, word_impact_bloom, word_blast_cataclysm, word_field_sanctum, word_bind_snare, word_blessing_bloom, word_vortex_tempest, word_barrier_ripple, word_tether_surge, word_sever_erosion, word_force_shockwave, word_gravity_crush, word_skyfall_plunge, word_astral_scan, word_empower_corona, word_sweep_crescent, word_charge_gather, word_arm_sigil, word_cast_fizzle, spell_source_impact, spell_chain_arc_burst, ritual_triumph_ascension, ritual_backlash_fracture, engine_probe)"));
                                        })))
                        .then(Commands.literal("bloom").executes(ctx -> display(List.of(
                                VisualBloomProbe.activate(80)
                                        ? "Enabled bloom on data-driven effects for 80 client ticks"
                                        : "Pipeline bloom shaders are unavailable"))))
                        .then(Commands.literal("geometry").executes(ctx -> startPipelineGeometry()))
                        .then(Commands.literal("stop").executes(ctx -> {
                            VisualEffectPlayer.stopAll();
                            VisualBloomProbe.stop();
                            GpuParticles.clear();
                            stopPipelineGeometry();
                            return display(List.of("Stopped data-driven pipeline instances"));
                        })))
                .then(Commands.literal("gpu")
                        .then(Commands.literal("nova").executes(ctx -> previewGpuParticles("nova")))
                        .then(Commands.literal("vortex").executes(ctx -> previewGpuParticles("vortex")))
                        .then(Commands.literal("fountain").executes(ctx -> previewGpuParticles("fountain")))
                        .then(Commands.literal("clear").executes(ctx -> {
                            GpuParticles.clear();
                            return display(List.of("Cleared GPU particle pool (" + GpuParticles.stats().backend() + ")"));
                        })))
                .then(Commands.literal("budget").executes(context -> budget()))
                .then(Commands.literal("stop").executes(context -> {
                    active = null;
                    FxStudio.stop();
                    RitualReplay.finish();
                    VisualEffectPlayer.stopAll();
                    VisualBloomProbe.stop();
                    GpuParticles.clear();
                    stopPipelineGeometry();
                    return 1;
                })));
    }

    /** Read-only budget/compatibility snapshot; prints to local chat and never changes budgets or effects. */
    private static int budget() {
        return display(ClientVisualBudget.diagnostics());
    }

    private static int previewGpuParticles(String style) {
        var player = Minecraft.getInstance().player;
        if (player == null) return 0;
        Vec3 look = player.getLookAngle();
        Vec3 origin = player.getEyePosition().add(look.scale(5.0d)).add(0, -0.4d, 0);
        switch (style) {
            case "nova" -> {
                GpuParticles.emit(GpuParticles.EmitRequest.burst(
                        origin.x, origin.y, origin.z, 1800, 6.5f, 0.45f,
                        0xFFE4D8FF, 0xFF6B4CF6, 2.2f, 0.095f, 2.8f, GpuParticles.Mode.SPARK));
                GpuParticles.emit(GpuParticles.EmitRequest.burst(
                        origin.x, origin.y, origin.z, 600, 2.8f, 0.25f,
                        0xFFFFF4CC, 0xFF38BDF8, 2.8f, 0.14f, 1.9f, GpuParticles.Mode.BILLBOARD));
                GpuParticles.addForceField(new GpuParticles.ForceField(
                        origin.x, origin.y, origin.z, 8.0f, 5.5f, 4.0f, 0.8f, 1.4f));
            }
            case "vortex" -> {
                GpuParticles.emit(GpuParticles.EmitRequest.vortex(
                        origin.x, origin.y - 0.8d, origin.z, 2400, 2.2f, 2.4f,
                        0xFFB8F3FF, 0xFF6366F1, 3.6f, 0.085f, 5.5f, 2.4f));
                GpuParticles.addForceField(new GpuParticles.ForceField(
                        origin.x, origin.y + 0.8d, origin.z, 9.0f, -4.5f, 8.5f, 2.2f, 3.2f));
            }
            case "fountain" -> {
                GpuParticles.emit(GpuParticles.EmitRequest.fountain(
                        origin.x, origin.y - 0.6d, origin.z, 0f, 1f, 0f, 1600, 9.5f, 24f,
                        0xFFFFE7A8, 0xFFF97316, 2.4f, 0.075f));
            }
            default -> {
                return 0;
            }
        }
        VisualBloomProbe.activate(70);
        GpuParticles.Stats s = GpuParticles.stats();
        return display(List.of("Spawned GPU particle preview [" + style + "] backend=" + s.backend()
                + " cap=" + s.maxCapacity() + " totalEmitted=" + s.totalEmitted()));
    }

    private static int trace(String filter, int page) {
        var lines = PostComposite.diagnostics(false);
        if (lines.isEmpty()) return 0;
        var rows = java.util.stream.Stream.concat(lines.stream().skip(1), VisualMaterials.errors().stream())
                .filter(line -> filter.equals("all") || line.contains(filter)).toList();
        int pages = Math.max(1, (rows.size() + 6) / 7);
        if (page > pages) return display(List.of("Pages: 1.." + pages));
        display(List.of(lines.get(0), "trace " + page + "/" + pages + " rows=" + rows.size()));
        return display(rows.subList((page - 1) * 7, Math.min(rows.size(), page * 7)));
    }

    private static int exportMaterial() {
        try {
            return display(List.of("resourcepacks/" + VisualMaterials.exportPreview().getFileName()));
        } catch (java.io.IOException | IllegalStateException | IllegalArgumentException error) {
            display(List.of("Export failed: " + error.getMessage()));
            return 0;
        }
    }

    private static int material(String id, String name, float value) {
        try {
            ResourceLocation key = ResourceLocation.tryBuild(AkaishiMod.MOD_ID, id);
            if (key == null) throw new IllegalArgumentException("Invalid material name");
            if (name != null) VisualMaterials.preview(key, name, value);
            return display(VisualMaterials.inspect(key));
        } catch (IllegalArgumentException error) {
            display(List.of(error.getMessage()));
            return 0;
        }
    }

    private static int display(List<String> lines) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return 0;
        for (String line : lines) {
            minecraft.player.displayClientMessage(Component.literal("[fh vfx] " + line), false);
        }
        return 1;
    }

    private static int studio(boolean replay, boolean screen) {
        if (!FxStudio.start(replay, screen)) {
            display(List.of(RitualReplay.status()));
            return 0;
        }
        active = null;
        return 1;
    }

    private static int listActions() {
        ActionBuiltins.register();
        var specs = ActionRegistry.all().stream()
                .sorted(java.util.Comparator.comparing(spec -> spec.id().toString()))
                .toList();
        if (specs.isEmpty()) {
            return display(List.of("No registered ActionSpec entries"));
        }
        List<String> lines = new java.util.ArrayList<>(specs.size() + 1);
        lines.add("Registered actions (" + specs.size() + "): /fh_vfx_preview action <id> [hud]");
        for (ActionSpec spec : specs) {
            lines.add(" - " + spec.id().getPath() + " [" + spec.channel() + "] " + spec.durationTicks() + "t"
                    + (spec.impactCount() > 0 ? " impacts=" + java.util.Arrays.toString(spec.impactTicksCopy()) : ""));
        }
        return display(lines);
    }

    private static int startActionPreview(String rawId, boolean withScreen) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return 0;
        }
        ActionBuiltins.register();
        ResourceLocation key = rawId.contains(":")
                ? ResourceLocation.tryParse(rawId)
                : ResourceLocation.tryBuild(AkaishiMod.MOD_ID, rawId);
        ActionSpec spec = key == null ? null : ActionRegistry.get(key);
        if (spec == null) {
            display(List.of("Unknown action spec: " + rawId + " (use /fh_vfx_preview action to list)"));
            return 0;
        }
        Vec3 forward = Vec3.directionFromRotation(0f, minecraft.player.getYRot()).normalize();
        Vec3 anchor = minecraft.player.position().add(forward.scale(4.5d));
        ActionPreviewScene preview = ActionPreviewScene.create(spec, anchor, forward);
        if (!FxStudio.openPreview(preview, withScreen)) {
            preview.clear();
            display(List.of("Failed to open action preview: " + spec.id()));
            return 0;
        }
        active = null;
        return display(List.of("Action preview opened: " + spec.id() + " (" + spec.durationTicks() + "t, "
                + spec.channel() + ")"));
    }

    private static int control(Runnable action) {
        if (!FxStudio.active()) return 0;
        action.run();
        return 1;
    }

    private static int start(Style style) {
        return start(style, 6d);
    }

    /** A/B 对照：同机位重放 v3（稳固物共鸣 = photon 普通混合；反冲 = 几何冲击环）；默认为 v4 光尘。 */
    private static int startV3(Style style, double distance) {
        int result = start(style, distance);
        legacyV3 = result == 1;
        return result;
    }

    /** distance：核心在玩家前方的水平距离（格）；仪式半径约 10 格，far 机位用 14 格让玩家站在法阵外。 */
    private static int start(Style style, double distance) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) return 0;
        FxStudio.stop();
        Vec3 look = minecraft.player.getLookAngle();
        Vec3 forward = new Vec3(look.x, 0d, look.z).normalize();
        if (forward.lengthSqr() < 0.5d) forward = Vec3.directionFromRotation(0f, minecraft.player.getYRot());
        Vec3 side = forward.cross(new Vec3(0d, 1d, 0d));
        Vec3 center = minecraft.player.position().add(forward.scale(distance)).add(0d, 0.09d, 0d);
        if (style == Style.PULSE_IMPACT) center = center.add(0d, 1.65d, 0d);
        ItemStack held = minecraft.player.getMainHandItem();
        ItemStack item = held.isEmpty() ? new ItemStack(Items.BONE_MEAL) : held.copyWithCount(1);
        lastResonanceTick = -1;
        legacyV3 = false;
        active = new Preview(minecraft.level, minecraft.level.getGameTime(), style, center, forward, side,
                new FxEmission(20), RandomSource.create(1729L), item);
        minecraft.player.displayClientMessage(Component.literal("Forbidden Hex: local VFX preview only"), true);
        return 1;
    }

    public static void clearClientState() {
        if (!FMLEnvironment.production) FxStudio.logout();
        active = null;
        stopPipelineGeometry();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!FMLEnvironment.production) FxStudio.tick();
        if (!manualReviewPreviewStarted && Boolean.getBoolean("forbidden_hex.visualManualReview")) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level != null && minecraft.player != null) {
                manualReviewPreviewStarted = true;
                startPipelineGeometry();
            }
        }
        if (geometryLevel != null && (geometryLevel != Minecraft.getInstance().level
                || geometryLevel.getGameTime() >= geometryEndTick)) stopPipelineGeometry();
        Preview preview = active;
        if (preview == null) return;
        long elapsed = preview.level().getGameTime() - preview.start();
        if (preview.level() != Minecraft.getInstance().level || elapsed < 0 || elapsed >= preview.duration()) {
            active = null;
            return;
        }
        int age = (int) elapsed;
        if (preview.style() == Style.ABSORB || preview.style() == Style.CHANNEL) {
            if (legacyV3) {
                if (preview.style() == Style.ABSORB) absorbTick(preview, age);
                else channelTick(preview, age);
                return;
            }
            if (age <= lastResonanceTick) return; // v4 每个游戏 tick 只发一次（暂停不重复）
            lastResonanceTick = age;
            if (preview.style() == Style.ABSORB) glowAbsorbTick(preview, age);
            else glowChannelTick(preview, age);
            return;
        }
        if (preview.style() == Style.PULSE_BACKLASH) {
            if (legacyV3 || age <= lastResonanceTick) return; // v3 只有 render 里的几何冲击环
            lastResonanceTick = age;
            glowBacklashTick(preview, age);
            return;
        }
        if (preview.style() == Style.STABILIZERS || preview.style() == Style.HOLD) {
            if (age <= lastResonanceTick) return;
            lastResonanceTick = age;
            if (preview.style() == Style.STABILIZERS) {
                if (legacyV3) resonanceTick(preview, age);
                else glowResonanceTick(preview, age);
            } else if (legacyV3) {
                holdTick(preview, age);
            } else {
                glowHoldTick(preview, age);
            }
            return;
        }
        if (!preview.isRitual()) return;
        int result = preview.resultTick();
        double rate = age < result ? 0.35d + 1.45d * ease((double) age / CHARGE_TICKS) : 0d;
        boolean terminal = preview.emission().crosses(age, result) && age - result <= 4;
        int burst = terminal ? switch (preview.style()) {
            case SUCCESS -> 16;
            case FAILURE -> 10;
            case INTERRUPTED -> 4;
            default -> 0;
        } : 0;
        int count = preview.emission().sample(age, rate, burst);
        boolean arriving = terminal && preview.style() == Style.SUCCESS;
        Vec3 anchor = arriving ? preview.arrival() : preview.center();
        float detail = ClientVisualBudget.detailScale(preview.level(), anchor);
        int visibleCount = Math.round(detail * count);
        if (visibleCount == 0 || !ForbiddenVisualBudgets.SPELL.reserve(preview.level(), anchor, visibleCount)) return;
        for (int particle = 0; particle < visibleCount; particle++) {
            double angle = preview.random().nextDouble() * Math.PI * 2d;
            double radius = age < result ? 1.2d + 0.6d * preview.random().nextDouble() : 0.45d;
            double offsetX = Math.cos(angle) * radius;
            double offsetZ = Math.sin(angle) * radius;
            double velocity = age < result ? -0.10d : 0.25d;
            var type = arriving ? ParticleTypes.END_ROD : age < result ? ParticleTypes.PORTAL : ParticleTypes.SMOKE;
            preview.level().addParticle(type, anchor.x + offsetX, anchor.y + 0.22d, anchor.z + offsetZ,
                    offsetX * velocity, 0.035d, offsetZ * velocity);
        }
    }

    public static void registerWorld() {
        if (!FMLEnvironment.production) {
            VisualPipeline.registerWorld(ResourceLocation.tryBuild(AkaishiMod.MOD_ID, "fx_preview"),
                    () -> active != null || FxStudio.active(), PREVIEW_GRAPH);
            VisualPipeline.registerWorld(GEOMETRY_PREVIEW_ID,
                    () -> geometryLevel != null && VisualPipelineShaders.canPreview()
                            && geometryLevel == Minecraft.getInstance().level
                            && geometryLevel.getGameTime() < geometryEndTick,
                    GEOMETRY_PREVIEW_GRAPH);
        }
    }

    private static int startPipelineGeometry() {
        Minecraft minecraft = Minecraft.getInstance();
        if (FMLEnvironment.production || minecraft.player == null || minecraft.level == null) return 0;
        if (!VisualPipelineShaders.canPreview()) {
            return display(List.of("Pipeline geometry shader is unavailable"));
        }
        geometryLevel = minecraft.level;
        geometryStartTick = geometryLevel.getGameTime();
        geometryEndTick = geometryStartTick + 80;
        geometryCenter = minecraft.player.position().add(minecraft.player.getLookAngle().scale(3.5d))
                .add(0, 0.8d, 0);
        return display(List.of("Started an 80-tick native geometry pass preview"));
    }

    private static void stopPipelineGeometry() {
        geometryLevel = null;
        geometryCenter = null;
        geometryStartTick = 0;
        geometryEndTick = 0;
    }

    private static void drawPipelineGeometry(VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        VisualPipelineFrame frame = pass.frame();
        if (frame.level() != geometryLevel || geometryCenter == null) return;
        var shader = VisualPipelineShaders.geometry();
        if (shader == null) return;
        Vec3 center = geometryCenter.subtract(frame.camera().getPosition());
        double age = frame.level().getGameTime() - geometryStartTick + frame.partialTick();
        double fade = Math.min(1d, Math.min(age / 5d, (80d - age) / 8d));
        if (fade <= 0d) return;
        float radius = (float) (0.72d + 0.08d * Math.sin(age * 0.11d));
        float inner = radius - 0.055f;
        int segments = 48;
        int alpha = (int) Math.round(190d * fade);
        int color = (alpha << 24) | 0x8C72E8;
        GeometryPass.draw(shader, pass, GeometryPass.Primitive.QUADS, GeometryPass.BlendMode.ADDITIVE,
                writer -> {
                    for (int i = 0; i < segments; i++) {
                        double a0 = Math.PI * 2d * i / segments + age * 0.018d;
                        double a1 = Math.PI * 2d * (i + 1) / segments + age * 0.018d;
                        writer.vertex((float) (center.x + Math.cos(a0) * inner), (float) center.y,
                                (float) (center.z + Math.sin(a0) * inner), color);
                        writer.vertex((float) (center.x + Math.cos(a0) * radius), (float) center.y,
                                (float) (center.z + Math.sin(a0) * radius), color);
                        writer.vertex((float) (center.x + Math.cos(a1) * radius), (float) center.y,
                                (float) (center.z + Math.sin(a1) * radius), color);
                        writer.vertex((float) (center.x + Math.cos(a1) * inner), (float) center.y,
                                (float) (center.z + Math.sin(a1) * inner), color);
                    }
                });
    }

    private static void render(VisualPipelineFrame event) {
        if (FxStudio.active()) {
            FxStudio.draw(event);
            return;
        }
        Preview preview = active;
        if (preview == null || event.level() != preview.level()) return;
        float age = preview.level().getGameTime() - preview.start() + event.partialTick();
        if (age < 0f || age >= preview.duration()) return;
        float detail = VisualFxRenderer.detailScale(preview.level(), preview.center());
        if (detail <= 0f) return;
        PoseStack pose = event.poseStack();
        Vec3 offset = preview.center().subtract(event.camera().getPosition());
        if (preview.style() == Style.STABILIZERS) return; // v3：全部是粒子，在 tick 里生成
        if (preview.style() == Style.HOLD) {
            holdRing(pose, offset, age, detail);
            return;
        }
        if (preview.style() == Style.CHANNEL) return; // 供能只有粒子，在 tick 里生成
        if (preview.style() == Style.PULSE_BACKLASH && !legacyV3) return; // v4：反冲全部是光尘，在 tick 里生成
        if (preview.style() == Style.ABSORB) {
            if (age < ABSORB_FLIGHT_TICKS) absorbItem(preview, pose, event.camera().getPosition(), age);
            return;
        }
        if (preview.style() == Style.PULSE_GROUND || preview.style() == Style.PULSE_IMPACT
                || preview.style() == Style.PULSE_BACKLASH) {
            boolean ground = preview.style() != Style.PULSE_IMPACT;
            VisualPulseRenderer.Profile profile = switch (preview.style()) {
                case PULSE_IMPACT -> IMPACT_PULSE;
                case PULSE_BACKLASH -> RITUAL_BACKLASH_PULSE;
                default -> GROUND_PULSE;
            };
            RenderType pulseType = VisualFxRenderer.material(VisualMaterials.PULSE_FRONT, EnergyGeometry.WHITE);
            pose.pushPose();
            try {
                pose.translate(offset.x, offset.y, offset.z);
                VisualPulseRenderer.paint(BUFFER.getBuffer(pulseType), pose.last().pose(),
                        ground ? new Vec3(0d, 1d, 0d) : preview.forward(),
                        profile, age, detail);
            } finally {
                pose.popPose();
                BUFFER.endBatch(pulseType);
            }
            return;
        }
        if (preview.style() == Style.FLOW) {
            RenderType flowType = VisualFxRenderer.material(VisualMaterials.FLOW_ACCENT, EnergyGeometry.WHITE);
            pose.pushPose();
            try {
                pose.translate(offset.x, offset.y, offset.z);
                slash(preview, pose, BUFFER.getBuffer(flowType), age * 0.5f, detail);
            } finally {
                pose.popPose();
                BUFFER.endBatch(flowType);
            }
            return;
        }
        pose.pushPose();
        try {
            pose.translate(offset.x, offset.y, offset.z);
            if (preview.style() == Style.SLASH) {
                slash(preview, pose, BUFFER.getBuffer(VisualSigilRenderer.ringType()), age, detail);
            } else {
                ritual(preview, pose, age, detail);
            }
        } finally {
            pose.popPose();
            BUFFER.endBatch();
        }
    }

    private static void slash(Preview preview, PoseStack pose, VertexConsumer vertices, float age, float detail) {
        double head = ease((age - 2d) / 5d);
        float fade = (float) (1d - ease((age - 7d) / 12d));
        Vec3 vertical = new Vec3(0d, 1d, 0d);
        Vec3 tilted = preview.forward().scale(0.475d).add(vertical.scale(0.88d));
        Vec3 pivot = new Vec3(0d, 1.36d, 0d);
        int segments = detail >= 0.7f ? 38 : 22;
        for (int layer = 0; layer < 2; layer++) {
            boolean edge = layer == 1;
            PathRibbon.emit(vertices, pose.last().pose(), segments, head, 1d, fraction -> {
                double angle = Math.toRadians(-77d + 154d * fraction);
                Vec3 radial = preview.side().scale(Math.cos(angle)).add(tilted.scale(Math.sin(angle)));
                double taper = Math.pow(Math.sin(Math.PI * fraction), 0.76d);
                double radius = 1.55d + taper * 0.3d;
                double width = taper * (0.07d + 0.39d * (1d - fraction));
                double rim = radius - width * 0.18d;
                float cover = fade * (float) taper;
                return new PathRibbon.Section(
                        new PathRibbon.Edge(pivot.add(radial.scale(edge ? rim : radius - width)),
                                edge ? 0x9378E8 : 0x423165, edge ? cover * 0.64f : 0f),
                        new PathRibbon.Edge(pivot.add(radial.scale(edge ? radius : rim)),
                                edge ? 0xEEE5FF : 0x9378E8, edge ? cover : cover * 0.64f));
            });
        }
    }

    private static void ritual(Preview preview, PoseStack pose, float age, float detail) {
        double progress = ease(age / CHARGE_TICKS);
        float after = age - preview.resultTick();
        float fade = after < 0f ? 1f : (float) (1d - ease(after / 17d));
        int color = switch (preview.style()) {
            case FAILURE -> after < 0f ? 0x9B7CEB : 0xC1798E;
            case INTERRUPTED -> after < 0f ? 0x9B7CEB : 0x726D98;
            default -> 0x9B7CEB;
        };
        float reveal = (float) (360d * ease(age / 13d));
        VertexConsumer vertices = BUFFER.getBuffer(EnergyGeometry.energyType());
        ring(pose, vertices, Vec3.ZERO, 1.88f, 0.072f, 36, -90f, reveal, fade * 0.88f, color);
        if (detail > 0.5f) {
            ring(pose, vertices, new Vec3(0d, 0.016d, 0d), 1.45f - (float) progress * 0.3f,
                    0.039f, 24, age * 2f, reveal, fade * 0.63f, 0xC9ACEF);
        }
        for (int stabilizer = 0; stabilizer < 4; stabilizer++) {
            ring(pose, vertices, stabilizerDirection(stabilizer).scale(2.1d),
                    0.18f, 0.034f, 10, 0f, 360f, fade, color);
        }
        if (after >= 0f && preview.style() == Style.SUCCESS) {
            Vec3 arrival = preview.arrival().subtract(preview.center());
            float expansion = (float) ease(after / 11d);
            ring(pose, vertices, arrival, 0.18f + 1.05f * expansion, 0.075f, 32, 0f, 360f,
                    fade, 0xDFCBFF);
            ring(pose, vertices, arrival.add(0d, 0.24d + expansion * 0.48d, 0d),
                    0.16f + 0.69f * expansion, 0.05f, 24, 0f, 360f, fade * 0.68f, 0xAA8EFA);
        }
        VertexConsumer weave = BUFFER.getBuffer(VisualSigilRenderer.ringType());
        VisualSigilRenderer.paintRing(pose, weave, 1.66f, 0.19f, detail >= 0.7f ? 8 : 4,
                (float) progress, fade * 0.82f, color, age * 0.012f);
        if (after < 0f && age >= 6f) {
            VertexConsumer flow = BUFFER.getBuffer(VisualFxRenderer.material(VisualMaterials.FLOW_ACCENT, EnergyGeometry.WHITE));
            for (int stabilizer = 0; stabilizer < 4; stabilizer += detail > 0.5f ? 1 : 2) {
                drawFlow(pose, flow, stabilizerDirection(stabilizer), age, progress, color);
            }
        }
    }

    /** 吸入：飞行途中每 tick 1 颗冷紫拖尾（只在近景）；落点那一 tick 汇聚 4 颗。都先过客户端预算。 */
    private static void absorbTick(Preview preview, int age) {
        ClientLevel level = preview.level();
        if (age < ABSORB_FLIGHT_TICKS) {
            Vec3 at = preview.absorbPoint(age);
            if (ClientVisualBudget.detailScale(level, at) < 0.6f || !ForbiddenVisualBudgets.SPELL.reserve(level, at, 1)) return;
            AkaishiMagicParticles.trail(level, MagicSource.DARK, "an", SpellCarrierForm.BEAM, SOURCE_VIOLET,
                    at.x, at.y, at.z, 1, 0.02d);
            return;
        }
        if (age != ABSORB_FLIGHT_TICKS) return;
        Vec3 core = preview.corePoint();
        int count = Math.round(4 * ClientVisualBudget.detailScale(level, core));
        if (count == 0 || !ForbiddenVisualBudgets.SPELL.reserve(level, core, count)) return;
        for (int i = 0; i < count; i++) {
            double angle = Math.PI * 2d * i / count + preview.random().nextDouble() * 0.6d;
            Vec3 from = core.add(Math.cos(angle) * 0.6d, 0.15d, Math.sin(angle) * 0.6d);
            AkaishiMagicParticles.converge(level, MagicSource.DARK, "an", SpellCarrierForm.ORB, SOURCE_VIOLET,
                    from.x, from.y, from.z, core.x, core.y, core.z, 0.08d);
        }
    }

    private static void absorbItem(Preview preview, PoseStack pose, Vec3 camera, float age) {
        RitualOfferingFlight.draw(preview.level(), BUFFER, pose, camera, preview.item(),
                preview.pedestalPoint(), preview.corePoint(), age, !legacyV3);
    }

    private static boolean matchedDemo(RitualStabilizerKind kind) {
        return kind == RitualStabilizerKind.SOUL_CANDLE_CLUSTER || kind.has(RitualTrait.FLAME);
    }

    /*
     * 稳固物共鸣 v3（视觉规格 v3，2026-11-26）：用户退回 v2 的光带、光柱、晶体几何，改为全部由发光颗粒组成。
     *   起势  0–10 tick   稳固物顶部冒火星：哪些稳固物在参与（对口亮，不对口暗而稀）
     *   星流  6–50 tick   彗星颗粒沿收拢旋涡飞向核心：能量从稳固物流向核心
     *   聚核  首次到达–52  核心上方旋转光点环 + 中心闪烁：到达越多越密越大
     *   升腾  20–52 tick  星屑余烬螺旋上升（取代 v2 光柱）
     *   释放  52 tick      水平一圈火花 + 星屑散开：本次共鸣完成
     * 全部在客户端 tick 生成，render 不画。每颗都经 photon/mote 本地闸门逐颗扣 spell 配额，不再整批 reserve（避免双重扣账）。
     * 远景（detail < 0.75）去掉不对口星流和星屑装饰，保留对口星流、聚核与释放。
     */
    private static void resonanceTick(Preview preview, int age) {
        ClientLevel level = preview.level();
        float detail = ClientVisualBudget.detailScale(level, preview.center());
        if (detail <= 0f) return;
        boolean near = detail >= 0.75f;
        Vec3 core = nebulaPoint(preview);
        int charged = 0;
        for (int slot = 0; slot < RitualLayout.STABILIZER_SLOT_COUNT; slot++) {
            boolean matched = matchedDemo(DEMO_KINDS.get(slot % DEMO_KINDS.size()));
            Vec3 top = stabilizerTop(preview, slot);
            int first = matched ? 6 + (slot * 3) % 10 : 10 + (slot * 5) % 14;
            int interval = matched ? RESONANCE_INTERVAL_MATCHED : RESONANCE_INTERVAL_OTHER;
            int flight = matched ? RESONANCE_FLIGHT_MATCHED : RESONANCE_FLIGHT_OTHER;
            for (int launch = first; launch <= RESONANCE_LAST_LAUNCH; launch += interval) {
                int t = age - launch;
                if (t < 0) break;
                if (t >= flight) {
                    if (matched) {
                        charged++;
                        if (t == flight) arrivalSpark(preview, core);
                    }
                    continue;
                }
                if (!matched && !near) continue;
                cometStep(preview, top, core, matched ? 1.1d : 0.7d,
                        (double) t / flight, (double) (t + 1) / flight, matched, near);
            }
            if (age < RESONANCE_IGNITE_END && (matched || near && age % 3 == 0)) {
                AkaishiMagicParticles.photon(level, matched ? EMBER_RGB : DIM_RGB,
                        top.x + jit(preview, 0.12d), top.y + 0.05d, top.z + jit(preview, 0.12d),
                        jit(preview, 0.01d), 0.045d, jit(preview, 0.01d), matched ? 1.6f : 0.9f, 1f);
            }
        }
        if (charged > 0 && age < RESONANCE_RELEASE_TICK) gatherAndRise(preview, core, age, charged, near);
        if (age == RESONANCE_RELEASE_TICK) release(preview, core, near);
    }

    /** 一颗彗星本 tick 走过的一段：按路程间距落余辉颗粒（photon 寿命 6–8 tick 自然成渐隐彗尾），头部一颗亮点。 */
    private static void cometStep(Preview preview, Vec3 top, Vec3 core, double lift, double s0, double s1,
                                  boolean matched, boolean near) {
        ClientLevel level = preview.level();
        Vec3 from = streamPoint(top, core, s0, lift);
        Vec3 to = streamPoint(top, core, s1, lift);
        double spacing = matched ? (near ? 0.2d : 0.3d) : 0.32d;
        int steps = Math.max(1, Math.min(3, (int) Math.ceil(from.distanceTo(to) / spacing)));
        int rgb = matched ? EMBER_RGB : DIM_RGB;
        for (int i = 1; i <= steps; i++) {
            Vec3 point = from.lerp(to, (double) i / steps);
            AkaishiMagicParticles.photon(level, rgb, point.x, point.y, point.z,
                    jit(preview, 0.006d), jit(preview, 0.006d), jit(preview, 0.006d),
                    matched ? 1.1f + 0.5f * preview.random().nextFloat() : 0.7f, 1f);
        }
        if (!matched) return;
        AkaishiMagicParticles.photon(level, GLINT_RGB, to.x, to.y, to.z, 0d, 0d, 0d, 2.4f, 1f);
        if (near && preview.random().nextFloat() < 0.4f) {
            AkaishiMagicParticles.trail(level, MagicSource.DARK, "an", SpellCarrierForm.ORB, EMBER_RGB,
                    to.x, to.y, to.z, 1, 0.02d);
        }
    }

    /** 彗星到达核心：一颗大亮点 + 四颗向外迸的小火花（球面均匀方向）。 */
    private static void arrivalSpark(Preview preview, Vec3 core) {
        for (int i = 0; i < 5; i++) {
            double z = 1d - 2d * preview.random().nextDouble();
            double theta = Math.PI * 2d * preview.random().nextDouble();
            double ring = Math.sqrt(1d - z * z);
            AkaishiMagicParticles.photon(preview.level(), i == 0 ? GLINT_RGB : EMBER_RGB, core.x, core.y, core.z,
                    ring * Math.cos(theta) * 0.07d, z * 0.07d, ring * Math.sin(theta) * 0.07d,
                    i == 0 ? 2.5f : 1.2f, 1f);
        }
    }

    /** 聚核光点环（同向旋转，橙紫交替）、中心闪点、螺旋上升的星屑余烬；强度随已到达彗星数增长。 */
    private static void gatherAndRise(Preview preview, Vec3 core, int age, int charged, boolean near) {
        ClientLevel level = preview.level();
        float strength = Math.min(1f, charged / 12f);
        int ringCount = near ? 3 : 2;
        double phase = age * 0.32d;
        for (int k = 0; k < ringCount; k++) {
            double angle = phase + k * Math.PI * 2d / ringCount;
            double radius = 0.38d + 0.06d * Math.sin(age * 0.21d + k);
            AkaishiMagicParticles.photon(level, k % 2 == 0 ? EMBER_RGB : SOURCE_VIOLET,
                    core.x + Math.cos(angle) * radius, core.y + 0.08d * Math.sin(angle * 2d),
                    core.z + Math.sin(angle) * radius,
                    -Math.sin(angle) * 0.015d, 0d, Math.cos(angle) * 0.015d, 0.9f + 0.6f * strength, 1f);
        }
        if (preview.random().nextFloat() < 0.4f + 0.5f * strength) {
            AkaishiMagicParticles.photon(level, GLINT_RGB, core.x + jit(preview, 0.08d), core.y + jit(preview, 0.08d),
                    core.z + jit(preview, 0.08d), 0d, 0d, 0d, 1.6f + 0.8f * strength, 1f);
        }
        if (age >= 20 && preview.random().nextFloat() < 0.35f + 0.6f * strength) {
            double angle = preview.random().nextDouble() * Math.PI * 2d;
            double radius = 0.22d * Math.sqrt(preview.random().nextDouble());
            double x = core.x + Math.cos(angle) * radius;
            double z = core.z + Math.sin(angle) * radius;
            double speed = 0.05d + 0.03d * preview.random().nextDouble();
            AkaishiMagicParticles.converge(level, MagicSource.DARK, "an", SpellCarrierForm.ORB, EMBER_RGB,
                    x, core.y + 0.1d, z, x - Math.sin(angle) * 0.4d, core.y + 1.1d, z + Math.cos(angle) * 0.4d, speed);
        }
    }

    /** 共鸣完成：18 颗火花水平散成一圈（每 3 颗一颗冷紫），近景再上抛 8 颗星屑。 */
    private static void release(Preview preview, Vec3 core, boolean near) {
        ClientLevel level = preview.level();
        for (int i = 0; i < 18; i++) {
            double angle = Math.PI * 2d * i / 18d + jit(preview, 0.1d);
            AkaishiMagicParticles.photon(level, i % 3 == 0 ? SOURCE_VIOLET : EMBER_RGB, core.x, core.y, core.z,
                    Math.cos(angle) * 0.16d, 0.01d, Math.sin(angle) * 0.16d, 1.5f, 1f);
        }
        for (int i = 0; i < (near ? 8 : 4); i++) {
            AkaishiMagicParticles.trail(level, MagicSource.DARK, "an", SpellCarrierForm.ORB, 0xFFC08A,
                    core.x, core.y + 0.1d, core.z, 1, 0.05d);
        }
    }

    /*
     * 稳固物共鸣 v4「光尘」（视觉规格-v4-光尘 §5 第 10 条，2026-11-26）：时间表与路径沿用 v3，粒子全部换成加色光尘
     * forbidden_hex:glow_mote——只提亮背后画面，白天天空上也读作发光颗粒，不再是黑灰碎点（v3 实拍失败根因 R1–R3）。
     * 三层亮度：芯 glow_spark（近白）→ 流 glow_dot（身份色）→ 尘 glow_dust（混冷紫、压暗、长寿命）。
     * 尺寸参数均为半边长（格）。发射顺序 = 重要度：到达闪点 → 聚核 → 星流 → 装饰；SPELL 闸门拒绝即停本批，
     * 超额时先丢装饰，不丢焦点。远景（detail < 0.75）去尘层与不对口星流；detail < 0.4 星流间距加倍。
     */
    private static void glowResonanceTick(Preview preview, int age) {
        ClientLevel level = preview.level();
        float detail = ClientVisualBudget.detailScale(level, preview.center());
        if (detail <= 0f) return;
        boolean near = detail >= 0.75f;
        boolean sparse = detail < 0.4f;
        Vec3 core = nebulaPoint(preview);

        // 第一遍：统计已到达的对口彗星，本 tick 到达的打闪点（焦点，最先扣配额）
        int charged = 0;
        for (int slot = 0; slot < RitualLayout.STABILIZER_SLOT_COUNT; slot++) {
            if (!matchedDemo(DEMO_KINDS.get(slot % DEMO_KINDS.size()))) continue;
            for (int launch = 6 + (slot * 3) % 10; launch <= RESONANCE_LAST_LAUNCH; launch += RESONANCE_INTERVAL_MATCHED) {
                int t = age - launch;
                if (t < RESONANCE_FLIGHT_MATCHED) continue;
                charged++;
                if (t == RESONANCE_FLIGHT_MATCHED) glowArrival(preview, core);
            }
        }
        if (age == RESONANCE_RELEASE_TICK) glowRelease(preview, core, near);
        if (charged > 0 && age < RESONANCE_RELEASE_TICK) glowGather(preview, core, age, charged, near);

        // 第二遍：星流与起势
        for (int slot = 0; slot < RitualLayout.STABILIZER_SLOT_COUNT; slot++) {
            boolean matched = matchedDemo(DEMO_KINDS.get(slot % DEMO_KINDS.size()));
            if (!matched && !near) continue;
            Vec3 top = stabilizerTop(preview, slot);
            int first = matched ? 6 + (slot * 3) % 10 : 10 + (slot * 5) % 14;
            int interval = matched ? RESONANCE_INTERVAL_MATCHED : RESONANCE_INTERVAL_OTHER;
            int flight = matched ? RESONANCE_FLIGHT_MATCHED : RESONANCE_FLIGHT_OTHER;
            for (int launch = first; launch <= RESONANCE_LAST_LAUNCH; launch += interval) {
                int t = age - launch;
                if (t < 0) break;
                if (t >= flight) continue;
                if (!glowComet(preview, top, core, matched ? 1.1d : 0.7d,
                        (double) t / flight, (double) (t + 1) / flight, matched, near, sparse)) return;
            }
            if (age < RESONANCE_IGNITE_END) {
                if (matched) {
                    // 起势火星：稳固物顶冒出上浮的光点，阻尼收住，像被点燃
                    if (!glow(preview, AkaishiMagicParticles.GLOW_DOT, GLOW_EMBER, 0.05f, 14, 0.9f, 0f, 0,
                            top.x + jit(preview, 0.12d), top.y + 0.05d, top.z + jit(preview, 0.12d),
                            jit(preview, 0.01d), 0.06d, jit(preview, 0.01d))) return;
                } else if (age % 3 == 0) {
                    if (!glow(preview, AkaishiMagicParticles.GLOW_DUST, GLOW_DIM, 0.035f, 16, 0.92f, -0.001f,
                            GlowMoteOptions.TWINKLE, top.x + jit(preview, 0.1d), top.y + 0.05d,
                            top.z + jit(preview, 0.1d), 0d, 0.03d, 0d)) return;
                }
            }
        }
    }

    /**
     * 一颗彗星本 tick 走过的一段：头部一颗 glow_spark，身后按路程间距落 glow_dot（寿命 10 自然成渐隐彗尾），
     * 近景对口彗星 30% 掉一颗带微重力下坠的余烬尘。不对口彗星只有暗色细尘、无头部，表示“在流但不出力”。
     *
     * @return 闸门是否仍放行
     */
    private static boolean glowComet(Preview preview, Vec3 top, Vec3 core, double lift, double s0, double s1,
                                     boolean matched, boolean near, boolean sparse) {
        Vec3 from = streamPoint(top, core, s0, lift);
        Vec3 to = streamPoint(top, core, s1, lift);
        if (!matched) {
            return glow(preview, AkaishiMagicParticles.GLOW_DUST, GLOW_DIM, 0.035f, 9, 0.9f, 0f, 0,
                    to.x, to.y, to.z, jit(preview, 0.004d), jit(preview, 0.004d), jit(preview, 0.004d));
        }
        if (!glow(preview, AkaishiMagicParticles.GLOW_SPARK, GLOW_GLINT, 0.085f, 3, 1f, 0f,
                GlowMoteOptions.NO_SHRINK, to.x, to.y, to.z, 0d, 0d, 0d)) return false;
        double spacing = sparse ? 0.36d : 0.18d;
        int steps = Math.max(1, Math.min(2, (int) Math.ceil(from.distanceTo(to) / spacing)));
        for (int i = 1; i <= steps; i++) {
            Vec3 point = from.lerp(to, (double) i / steps);
            float size = 0.04f + 0.015f * preview.random().nextFloat();
            if (!glow(preview, AkaishiMagicParticles.GLOW_DOT, GLOW_EMBER, size, 10, 0.9f, 0f, 0,
                    point.x, point.y, point.z,
                    jit(preview, 0.006d), jit(preview, 0.006d), jit(preview, 0.006d))) return false;
        }
        if (near && preview.random().nextFloat() < 0.3f) {
            return glow(preview, AkaishiMagicParticles.GLOW_DUST, GLOW_HAZE, 0.03f, 22, 0.94f, 0.0015f,
                    GlowMoteOptions.TWINKLE, to.x, to.y, to.z,
                    jit(preview, 0.01d), 0d, jit(preview, 0.01d));
        }
        return true;
    }

    /** 彗星到达核心：一颗大闪点（3 tick 不缩）+ 四颗向外迸的小光点（球面均匀方向）。 */
    private static void glowArrival(Preview preview, Vec3 core) {
        if (!glow(preview, AkaishiMagicParticles.GLOW_SPARK, GLOW_GLINT, 0.13f, 5, 1f, 0f, 0,
                core.x, core.y, core.z, 0d, 0d, 0d)) return;
        for (int i = 0; i < 4; i++) {
            double z = 1d - 2d * preview.random().nextDouble();
            double theta = Math.PI * 2d * preview.random().nextDouble();
            double ring = Math.sqrt(1d - z * z);
            if (!glow(preview, AkaishiMagicParticles.GLOW_DOT, GLOW_EMBER, 0.04f, 9, 0.86f, 0f, 0, core.x, core.y, core.z,
                    ring * Math.cos(theta) * 0.08d, z * 0.08d, ring * Math.sin(theta) * 0.08d)) return;
        }
    }

    /**
     * 聚核：核心上方 6 颗光点同向绕转（每 tick 重发、寿命 4，读作连续的颗粒光环——是颗粒，不是几何环），
     * 橙紫交替；中心闪点随已到达数增大；第 20 tick 起光点螺旋升腾。强度 = 到达数 / 12。
     */
    private static void glowGather(Preview preview, Vec3 core, int age, int charged, boolean near) {
        float strength = Math.min(1f, charged / 12f);
        if (!glow(preview, AkaishiMagicParticles.GLOW_SPARK, GLOW_GLINT, 0.06f + 0.09f * strength, 3, 1f, 0f,
                GlowMoteOptions.NO_SHRINK | GlowMoteOptions.TWINKLE, core.x, core.y, core.z, 0d, 0d, 0d)) return;
        int orbit = near ? 6 : 4;
        double phase = age * 0.32d;
        for (int k = 0; k < orbit; k++) {
            double angle = phase + k * Math.PI * 2d / orbit;
            double radius = 0.4d + 0.05d * Math.sin(age * 0.21d + k);
            if (!glow(preview, AkaishiMagicParticles.GLOW_DOT, k % 2 == 0 ? GLOW_EMBER : GLOW_VIOLET,
                    0.035f + 0.02f * strength, 4, 1f, 0f, 0,
                    core.x + Math.cos(angle) * radius, core.y + 0.08d * Math.sin(angle * 2d),
                    core.z + Math.sin(angle) * radius,
                    -Math.sin(angle) * 0.03d, 0d, Math.cos(angle) * 0.03d)) return;
        }
        if (age < 20) return;
        int rise = preview.random().nextFloat() < strength ? 2 : 1;
        for (int i = 0; i < rise; i++) {
            double angle = preview.random().nextDouble() * Math.PI * 2d;
            double radius = 0.18d * Math.sqrt(preview.random().nextDouble());
            // 切向初速 + 负重力：沿扩口螺旋上升，阻尼让上段放慢、散开成火星
            if (!glow(preview, AkaishiMagicParticles.GLOW_DOT, i == 0 ? GLOW_EMBER : GLOW_GLINT,
                    0.03f + 0.015f * strength, 26, 0.95f, -0.004f, GlowMoteOptions.TWINKLE,
                    core.x + Math.cos(angle) * radius, core.y + 0.1d, core.z + Math.sin(angle) * radius,
                    -Math.sin(angle) * 0.025d, 0.02d, Math.cos(angle) * 0.025d)) return;
        }
    }

    /** 共鸣完成：24 颗火花水平散成一圈（每 3 颗一颗冷紫），再上抛 12 颗（远景 6）星屑缓落熄灭。 */
    private static void glowRelease(Preview preview, Vec3 core, boolean near) {
        for (int i = 0; i < 24; i++) {
            double angle = Math.PI * 2d * i / 24d + jit(preview, 0.08d);
            double speed = 0.15d + 0.04d * preview.random().nextDouble();
            if (!glow(preview, AkaishiMagicParticles.GLOW_SPARK, i % 3 == 0 ? GLOW_VIOLET : GLOW_EMBER,
                    0.06f, 16, 0.88f, 0f, 0, core.x, core.y, core.z,
                    Math.cos(angle) * speed, jit(preview, 0.012d), Math.sin(angle) * speed)) return;
        }
        for (int i = 0; i < (near ? 12 : 6); i++) {
            if (!glow(preview, AkaishiMagicParticles.GLOW_DUST, i % 2 == 0 ? GLOW_GLINT : GLOW_HAZE, 0.035f, 32,
                    0.93f, 0.003f, GlowMoteOptions.TWINKLE, core.x, core.y + 0.1d, core.z,
                    jit(preview, 0.05d), 0.06d + 0.04d * preview.random().nextDouble(), jit(preview, 0.05d))) return;
        }
    }

    /*
     * 失败反冲 v4「光尘」（视觉规格-v4-光尘 §5 第 9 条，28 tick）：光尘被震散、坠落熄灭。
     *   0      核心大闪 + 36 颗珊瑚光点球面迸散后下坠 + 8 颗冷紫符尘水平甩出——“符尘被震碎”
     *   2–14   地面波前改为颗粒：沿 r(t)（0→6 格，ease-out）均匀 18 点贴地光尘，读作一圈扩散的光尘涟漪
     *   6–28   空中残尘随机闪烁熄灭，不截断
     * 规格里的尺寸是整颗边长，这里传半边长。符尘没有自旋（粒子 roll 固定 0），靠甩出 + 下坠 + 闪烁读“碎”。
     * 远景（detail < 0.75）：波前减半、去残尘。
     */
    private static void glowBacklashTick(Preview preview, int age) {
        float detail = ClientVisualBudget.detailScale(preview.level(), preview.center());
        if (detail <= 0f) return;
        boolean near = detail >= 0.75f;
        Vec3 core = preview.corePoint().add(0d, 0.35d, 0d);
        Vec3 ground = preview.center().add(0d, 0.06d, 0d);
        if (age == 0) {
            if (!glow(preview, AkaishiMagicParticles.GLOW_SPARK, GLOW_GLINT, 0.22f, 4, 1f, 0f,
                    GlowMoteOptions.NO_SHRINK, core.x, core.y, core.z, 0d, 0d, 0d)) return;
            int burst = near ? 36 : 20;
            double golden = Math.PI * (3d - Math.sqrt(5d));
            for (int i = 0; i < burst; i++) {
                // 斐波那契球面：方向均匀，不成簇也不成规则网格
                double y = 1d - 2d * (i + 0.5d) / burst;
                double ring = Math.sqrt(1d - y * y);
                double theta = golden * i + jit(preview, 0.2d);
                double speed = 0.24d + 0.08d * preview.random().nextDouble();
                if (!glow(preview, AkaishiMagicParticles.GLOW_DOT, i % 4 == 0 ? GLOW_GLINT : GLOW_CORAL,
                        0.04f + 0.02f * preview.random().nextFloat(), 18 + preview.random().nextInt(8), 0.86f, 0.012f,
                        i % 3 == 0 ? GlowMoteOptions.TWINKLE : 0, core.x, core.y, core.z,
                        ring * Math.cos(theta) * speed, y * speed * 0.8d + 0.05d, ring * Math.sin(theta) * speed)) return;
            }
            for (int i = 0; i < 8; i++) {
                double angle = Math.PI * 2d * i / 8d + jit(preview, 0.25d);
                double speed = 0.18d + 0.06d * preview.random().nextDouble();
                if (!glow(preview, AkaishiMagicParticles.GLOW_RUNE, GLOW_VIOLET, 0.07f, 24, 0.9f, 0.008f,
                        GlowMoteOptions.TWINKLE, core.x, core.y, core.z,
                        Math.cos(angle) * speed, 0.06d, Math.sin(angle) * speed)) return;
            }
            return;
        }
        if (age >= 2 && age <= 14) {
            double s = (age - 2) / 12d;
            double radius = 0.4d + 5.6d * (1d - (1d - s) * (1d - s));
            int points = near ? 18 : 9;
            double spin = age * 0.13d;
            for (int i = 0; i < points; i++) {
                double angle = spin + Math.PI * 2d * i / points + jit(preview, 0.06d);
                double x = ground.x + Math.cos(angle) * radius;
                double z = ground.z + Math.sin(angle) * radius;
                // 波前尘向外缓推、微微浮起，越远越暗越小：涟漪在扩散中衰减
                if (!glow(preview, AkaishiMagicParticles.GLOW_DUST, s < 0.5d ? GLOW_CORAL : GLOW_HAZE_CORAL,
                        0.045f - 0.015f * (float) s, 8, 0.9f, 0f, 0, x, ground.y, z,
                        Math.cos(angle) * 0.02d, 0.008d, Math.sin(angle) * 0.02d)) return;
            }
        }
        if (near && age >= 6 && age <= 24) {
            for (int i = 0; i < 2; i++) {
                double r = 2.2d * Math.cbrt(preview.random().nextDouble());
                double angle = preview.random().nextDouble() * Math.PI * 2d;
                if (!glow(preview, AkaishiMagicParticles.GLOW_DUST, GLOW_HAZE_CORAL, 0.03f, 14, 0.95f, 0.002f,
                        GlowMoteOptions.TWINKLE, core.x + Math.cos(angle) * r,
                        core.y - 0.2d + jit(preview, 0.6d), core.z + Math.sin(angle) * r,
                        0d, -0.005d, 0d)) return;
            }
        }
    }

    /*
     * 祭品吸入 v4「光尘」（视觉规格-v4-光尘 §5 第 6 条，20 + 6 tick）：物品本体仍由 render 画（原版 FIXED）。
     *   0      基座上一圈光尘内吸后上浮——祭品被“拾起”
     *   飞行   物品身后每 tick 2 颗光点逆着飞行方向缓退成光尾，近景再漂 1 颗细尘
     *   20     12 颗光点从核心外 0.7 格螺旋汇入；22 一闪
     */
    private static void glowAbsorbTick(Preview preview, int age) {
        float detail = ClientVisualBudget.detailScale(preview.level(), preview.center());
        if (detail <= 0f) return;
        boolean near = detail >= 0.75f;
        if (age == 0) {
            Vec3 base = preview.pedestalPoint().add(0d, -0.3d, 0d);
            int n = near ? 10 : 6;
            for (int i = 0; i < n; i++) {
                double angle = Math.PI * 2d * i / n + jit(preview, 0.2d);
                double c = Math.cos(angle);
                double sn = Math.sin(angle);
                if (!glow(preview, AkaishiMagicParticles.GLOW_DUST, GLOW_VIOLET, 0.035f, 16, 0.9f, -0.001f,
                        GlowMoteOptions.TWINKLE, base.x + c * 0.45d, base.y, base.z + sn * 0.45d,
                        -c * 0.03d, 0.035d, -sn * 0.03d)) return;
            }
        }
        if (age < ABSORB_FLIGHT_TICKS) {
            Vec3 at = preview.absorbPoint(age);
            Vec3 back = at.subtract(preview.absorbPoint(age + 1));
            double length = back.length();
            Vec3 dir = length > 1.0e-4d ? back.scale(1d / length) : Vec3.ZERO;
            for (int i = 0; i < (detail < 0.4f ? 1 : 2); i++) {
                Vec3 point = at.add(back.scale(i * 0.5d));
                if (!glow(preview, AkaishiMagicParticles.GLOW_DOT, i == 0 ? GLOW_VIOLET : GLOW_GLINT,
                        0.035f + 0.012f * preview.random().nextFloat(), 8, 0.9f, 0f, 0, point.x, point.y, point.z,
                        dir.x * 0.02d + jit(preview, 0.004d), dir.y * 0.02d + jit(preview, 0.004d),
                        dir.z * 0.02d + jit(preview, 0.004d))) return;
            }
            if (near) {
                glow(preview, AkaishiMagicParticles.GLOW_DUST, GLOW_HAZE_VIOLET, 0.03f, 18, 0.94f, 0.0008f,
                        GlowMoteOptions.TWINKLE, at.x, at.y, at.z,
                        jit(preview, 0.01d), jit(preview, 0.006d), jit(preview, 0.01d));
            }
            return;
        }
        Vec3 core = preview.corePoint();
        if (age == ABSORB_FLIGHT_TICKS) {
            int n = near ? 12 : 6;
            for (int i = 0; i < n; i++) {
                double angle = Math.PI * 2d * i / n + jit(preview, 0.2d);
                double c = Math.cos(angle);
                double sn = Math.sin(angle);
                // drag 0.88、寿命 8：径向 0.13 约走完 0.7 格；切向 0.08 带出旋入
                if (!glow(preview, AkaishiMagicParticles.GLOW_DOT, i % 3 == 0 ? GLOW_GLINT : GLOW_VIOLET, 0.04f, 8,
                        0.88f, 0f, 0, core.x + c * 0.7d, core.y + 0.12d + jit(preview, 0.08d), core.z + sn * 0.7d,
                        -c * 0.13d - sn * 0.08d, -0.012d, -sn * 0.13d + c * 0.08d)) return;
            }
        } else if (age == ABSORB_FLIGHT_TICKS + 2) {
            glow(preview, AkaishiMagicParticles.GLOW_SPARK, GLOW_GLINT, 0.15f, 5, 1f, 0f, GlowMoteOptions.NO_SHRINK,
                    core.x, core.y, core.z, 0d, 0d, 0d);
        }
    }

    /** 供能一颗光点从外环飞到核心的时长（tick）。 */
    private static final int CHANNEL_FLIGHT_TICKS = 18;

    /*
     * 供能 v4「光尘」（视觉规格-v4-光尘 §5 第 7 条，40 供能 + 20 停发）：
     *   星流   数量规则不变（4 × energyPerSecond × detail / 秒），每颗沿 3 条旋臂之一从 3–5 格外旋入 0.6 rad 飞向核心；
     *          无状态：第 i 颗的出生 tick、旋臂、半径、高度都由 i 决定，每 tick 在当前位置重发短寿命光点，自然成渐隐光尾，到达即止
     *   心跳   每 20 tick（扣能）核心一闪 + 6 颗短促外溅
     *   地面   近景半径 4 格每 tick 2 颗细尘逆旋缓漂——标出范围，是颗粒不是环线
     *   40 起  全部停发，已发颗粒自然熄灭
     */
    private static void glowChannelTick(Preview preview, int age) {
        if (age >= CHANNEL_ON_TICKS) return;
        float detail = ClientVisualBudget.detailScale(preview.level(), preview.center());
        if (detail <= 0f) return;
        boolean near = detail >= 0.75f;
        boolean sparse = detail < 0.4f;
        Vec3 core = preview.corePoint().add(0d, 0.2d, 0d);
        if (age % 20 == 0) {
            if (!glow(preview, AkaishiMagicParticles.GLOW_SPARK, GLOW_GLINT, 0.11f, 5, 1f, 0f, GlowMoteOptions.NO_SHRINK,
                    core.x, core.y, core.z, 0d, 0d, 0d)) return;
            for (int i = 0; i < 6; i++) {
                double angle = Math.PI * 2d * i / 6d + age;
                if (!glow(preview, AkaishiMagicParticles.GLOW_DOT, GLOW_VIOLET, 0.035f, 7, 0.85f, 0f, 0,
                        core.x, core.y, core.z, Math.cos(angle) * 0.09d, 0.02d, Math.sin(angle) * 0.09d)) return;
            }
        }
        double perTick = 4d * CHANNEL_ENERGY_PER_SECOND / 20d * detail * (sparse ? 0.5d : 1d);
        for (int i = 0; ; i++) {
            int launch = (int) Math.floor(i / perTick);
            if (launch > age) break;
            int t = age - launch;
            if (t >= CHANNEL_FLIGHT_TICKS) continue;
            double angle0 = Math.PI * 2d * (i % 3) / 3d + 0.5d * hash01(i, 1);
            double r0 = 3d + 2d * hash01(i, 2);
            double y0 = -1.2d + hash01(i, 3);
            Vec3 from = channelPoint(core, angle0, r0, y0, (double) t / CHANNEL_FLIGHT_TICKS);
            Vec3 to = channelPoint(core, angle0, r0, y0, (double) (t + 1) / CHANNEL_FLIGHT_TICKS);
            if (!glow(preview, AkaishiMagicParticles.GLOW_DOT, hash01(i, 4) < 0.2d ? GLOW_GLINT : GLOW_VIOLET,
                    0.04f, 6, 1f, 0f, 0, to.x, to.y, to.z, 0d, 0d, 0d)) return;
            if (!sparse && from.distanceTo(to) > 0.2d) {
                Vec3 mid = from.lerp(to, 0.5d);
                if (!glow(preview, AkaishiMagicParticles.GLOW_DOT, GLOW_VIOLET, 0.03f, 5, 1f, 0f, 0,
                        mid.x, mid.y, mid.z, 0d, 0d, 0d)) return;
            }
        }
        if (!near) return;
        double groundY = preview.center().y + 0.06d;
        for (int i = 0; i < 2; i++) {
            double angle = preview.random().nextDouble() * Math.PI * 2d;
            double r = 4d + jit(preview, 0.3d);
            // 星流按 +角度旋入，地面尘逆向（−角度）切向缓漂
            if (!glow(preview, AkaishiMagicParticles.GLOW_DUST, GLOW_HAZE_VIOLET, 0.03f, 20, 1f, 0f,
                    GlowMoteOptions.TWINKLE, core.x + Math.cos(angle) * r, groundY, core.z + Math.sin(angle) * r,
                    Math.sin(angle) * 0.012d, 0.002d, -Math.cos(angle) * 0.012d)) return;
        }
    }

    /** 供能旋臂：半径向核心收拢、角度旋入 0.6 rad、高度汇到核心；s∈[0,1]，smoothstep 缓动。 */
    private static Vec3 channelPoint(Vec3 core, double angle0, double r0, double y0, double s) {
        double e = s * s * (3d - 2d * s);
        double radius = r0 * (1d - e);
        double angle = angle0 + 0.6d * e;
        return new Vec3(core.x + radius * Math.cos(angle), core.y + y0 * (1d - e), core.z + radius * Math.sin(angle));
    }

    /** 确定性散列 → [0,1)：让无状态的星流每颗有固定的旋臂/半径/高度。 */
    private static double hash01(int i, int salt) {
        int h = i * 0x9E3779B1 + salt * 0x85EBCA6B;
        h ^= h >>> 16;
        h *= 0x7FEB352D;
        h ^= h >>> 15;
        h *= 0x846CA68B;
        h ^= h >>> 16;
        return (h >>> 8) / (double) (1 << 24);
    }

    /*
     * 卡住 v4「光尘」（视觉规格-v4-光尘 §5 第 8 条）：星流停；每秒闪烁峰值稳固物顶漏光尘下坠（原因色），核心漏 3 颗；
     * 核心中心一颗小火花每秒熄—亮一次（twinkle）——“还活着但卡住”。holdRing 不变（render 里画）。
     */
    private static void glowHoldTick(Preview preview, int age) {
        if (age % 20 != 5) return; // holdFlicker 的正弦峰值在每秒第 5 tick
        float detail = ClientVisualBudget.detailScale(preview.level(), preview.center());
        if (detail <= 0f) return;
        boolean near = detail >= 0.75f;
        int rgb = glowRgb(holdRgb, 0.85f);
        Vec3 core = nebulaPoint(preview);
        if (!glow(preview, AkaishiMagicParticles.GLOW_SPARK, glowRgb(VisualColor.mix(holdRgb, GLINT_RGB, 0.4f), 0.85f),
                0.05f, 18, 1f, 0f, GlowMoteOptions.NO_SHRINK | GlowMoteOptions.TWINKLE,
                core.x, core.y, core.z, 0d, 0d, 0d)) return;
        for (int i = 0; i < 3; i++) {
            if (!glow(preview, AkaishiMagicParticles.GLOW_DUST, rgb, 0.035f, 14, 0.96f, 0.01f, 0,
                    core.x + jit(preview, 0.15d), core.y, core.z + jit(preview, 0.15d), 0d, 0d, 0d)) return;
        }
        for (int slot = 0; slot < RitualLayout.STABILIZER_SLOT_COUNT; slot++) {
            boolean matched = matchedDemo(DEMO_KINDS.get(slot % DEMO_KINDS.size()));
            if (!matched && !near) continue;
            Vec3 top = stabilizerTop(preview, slot);
            for (int i = 0; i < (matched ? 2 : 1); i++) {
                if (!glow(preview, AkaishiMagicParticles.GLOW_DUST, rgb, matched ? 0.035f : 0.025f, 14, 0.96f, 0.01f, 0,
                        top.x + jit(preview, 0.1d), top.y + 0.1d, top.z + jit(preview, 0.1d), 0d, 0d, 0d)) return;
            }
        }
    }

    /** 一颗加色光尘（size 为半边长，格）；返回 SPELL 闸门是否放行。 */
    private static boolean glow(Preview preview, int variant, int rgb, float size, int life, float drag, float gravity,
                                int flags, double x, double y, double z, double vx, double vy, double vz) {
        return AkaishiMagicParticles.glow(preview.level(),
                AkaishiMagicParticles.glowOptions(variant, rgb, size, life, drag, gravity, flags), x, y, z, vx, vy, vz);
    }

    /** 加色下颜色会被提亮：按 k 向黑压暗（k=1 不变）。 */
    private static int glowRgb(int rgb, float k) {
        return VisualColor.mix(0x000000, rgb, k);
    }

    /** 卡住 v3：星流停止；每秒闪烁峰值时稳固物顶部冒下坠暗点，核心漏出几颗：能量卡住、正在流失。 */
    private static void holdTick(Preview preview, int age) {
        if (age % 20 != 5) return; // holdFlicker 的正弦峰值在每秒第 5 tick
        ClientLevel level = preview.level();
        float detail = ClientVisualBudget.detailScale(level, preview.center());
        if (detail <= 0f) return;
        boolean near = detail >= 0.75f;
        for (int slot = 0; slot < RitualLayout.STABILIZER_SLOT_COUNT; slot++) {
            boolean matched = matchedDemo(DEMO_KINDS.get(slot % DEMO_KINDS.size()));
            if (!matched && !near) continue;
            Vec3 top = stabilizerTop(preview, slot);
            for (int i = 0; i < (matched ? 2 : 1); i++) {
                AkaishiMagicParticles.photon(level, holdRgb, top.x + jit(preview, 0.1d), top.y + 0.1d,
                        top.z + jit(preview, 0.1d), 0d, -0.025d, 0d, matched ? 1.1f : 0.7f, 1f);
            }
        }
        Vec3 core = nebulaPoint(preview);
        for (int i = 0; i < 3; i++) {
            AkaishiMagicParticles.photon(level, holdRgb, core.x + jit(preview, 0.15d), core.y,
                    core.z + jit(preview, 0.15d), 0d, -0.03d, 0d, 1.2f, 1f);
        }
    }

    /** 稳固物顶部的世界坐标（预览不放方块，按种类形状高度）。 */
    private static Vec3 stabilizerTop(Preview preview, int slot) {
        RitualStabilizerKind kind = DEMO_KINDS.get(slot % DEMO_KINDS.size());
        int[] at = RitualLayout.STABILIZER_SLOTS.get(slot);
        return preview.center().add(at[0], kind.body()[4] / 16d - 0.09d, at[1]);
    }

    /** 聚核点：核心顶盘上方 0.35 格。 */
    private static Vec3 nebulaPoint(Preview preview) {
        return preview.corePoint().add(0d, 0.35d, 0d);
    }

    /** 星流路径：水平半径向核心收拢、同向旋 0.9 rad，中段抬高 lift 格；s∈[0,1]，smoothstep 缓动。 */
    private static Vec3 streamPoint(Vec3 top, Vec3 target, double s, double lift) {
        double e = s * s * (3d - 2d * s);
        double dx = top.x - target.x;
        double dz = top.z - target.z;
        double radius = Math.sqrt(dx * dx + dz * dz) * (1d - e);
        double angle = Math.atan2(dz, dx) + 0.9d * e;
        double y = top.y + (target.y - top.y) * e + lift * Math.sin(Math.PI * s);
        return new Vec3(target.x + radius * Math.cos(angle), y, target.z + radius * Math.sin(angle));
    }

    private static double jit(Preview preview, double scale) {
        return (preview.random().nextDouble() - 0.5d) * 2d * scale;
    }

    private static int hold(int rgb) {
        holdRgb = rgb;
        return start(Style.HOLD);
    }

    /** 卡住闪烁：1 Hz，在 0.25–0.45 之间。 */
    private static float holdFlicker(float age) {
        return 0.35f + 0.10f * (float) Math.sin(Math.PI * 2d * age / 20d);
    }

    /** 卡住：核心法阵环停转（phase 固定），alpha 跟着闪烁，颜色按原因。 */
    private static void holdRing(PoseStack pose, Vec3 offset, float age, float detail) {
        pose.pushPose();
        try {
            pose.translate(offset.x, offset.y, offset.z);
            VertexConsumer weave = BUFFER.getBuffer(VisualSigilRenderer.ringType());
            VisualSigilRenderer.paintRing(pose, weave, 1.66f, 0.19f, detail >= 0.7f ? 8 : 4,
                    1f, holdFlicker(age), holdRgb, 0f);
        } finally {
            pose.popPose();
            BUFFER.endBatch();
        }
    }

    /**
     * 供能：从核心下方和四周半径 3–5 格的环带汇向核心顶盘，冷紫。
     * 每秒出生 4 × energyPerSecond × detailScale 颗（3 点/秒 → 近景 12 颗/秒）；energized 结束立即停发。
     */
    private static void channelTick(Preview preview, int age) {
        if (age >= CHANNEL_ON_TICKS) return;
        ClientLevel level = preview.level();
        Vec3 core = preview.corePoint().add(0d, 0.2d, 0d);
        float detail = ClientVisualBudget.detailScale(level, core);
        int count = preview.emission().sample(age, 4d * CHANNEL_ENERGY_PER_SECOND / 20d, 0);
        int visible = Math.round(detail * count);
        if (visible == 0 || !ForbiddenVisualBudgets.SPELL.reserve(level, core, visible)) return;
        for (int i = 0; i < visible; i++) {
            double angle = preview.random().nextDouble() * Math.PI * 2d;
            double radius = 3d + 2d * preview.random().nextDouble();
            Vec3 from = core.add(Math.cos(angle) * radius, -1.2d + preview.random().nextDouble(), Math.sin(angle) * radius);
            AkaishiMagicParticles.converge(level, MagicSource.DARK, "an", SpellCarrierForm.FIELD, SOURCE_VIOLET,
                    from.x, from.y, from.z, core.x, core.y, core.z, 0.18d);
        }
    }

    private static int mix(int from, int to, float amount) {
        int r = Math.round((from >> 16 & 255) + ((to >> 16 & 255) - (from >> 16 & 255)) * amount);
        int g = Math.round((from >> 8 & 255) + ((to >> 8 & 255) - (from >> 8 & 255)) * amount);
        int b = Math.round((from & 255) + ((to & 255) - (from & 255)) * amount);
        return r << 16 | g << 8 | b;
    }

    private static Vec3 stabilizerDirection(int stabilizer) {
        double angle = stabilizer * Math.PI * 0.5d + Math.PI * 0.25d;
        return new Vec3(Math.cos(angle), 0d, Math.sin(angle));
    }

    private static void drawFlow(PoseStack pose, VertexConsumer vertices, Vec3 outward,
                                 float age, double progress, int color) {
        double head = (age % 18f) / 18d;
        Vec3 widthAxis = new Vec3(-outward.z, 0d, outward.x);
        PathRibbon.emit(vertices, pose.last().pose(), 18, 1d, 1d, fraction -> {
            Vec3 point = outward.scale(2.1d * (1d - fraction)).add(0d, 0.1d + 0.65d * Math.sin(Math.PI * fraction), 0d);
            float pulse = (float) Math.pow(Math.max(0d, 1d - Math.abs(fraction - head) * 2.3d), 2d);
            double resetFade = ease(head * 7d) * ease((1d - head) * 7d);
            float alpha = (float) (pulse * resetFade * (0.35d + 0.65d * progress));
            double width = (0.014d + 0.033d * pulse) * Math.sin(Math.PI * fraction);
            return new PathRibbon.Section(new PathRibbon.Edge(point.subtract(widthAxis.scale(width)), color, alpha),
                    new PathRibbon.Edge(point.add(widthAxis.scale(width)), 0xD2B6FA, alpha * 0.72f));
        });
    }

    private static void ring(PoseStack pose, VertexConsumer vertices, Vec3 center, float radius, float width,
                             int segments, float start, float sweep, float alpha, int rgb) {
        if (alpha <= 0f || sweep <= 0f) return;
        pose.pushPose();
        try {
            pose.translate(center.x, center.y, center.z);
            pose.mulPose(Axis.XP.rotationDegrees(90f));
            EnergyGeometry.ringBand(vertices, pose.last().pose(), radius - width, radius, segments, start, sweep,
                    alpha, alpha * 0.32f, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
        } finally {
            pose.popPose();
        }
    }

    private static double ease(double value) {
        return SpellCircleAnimation.smooth((float) value);
    }
}
