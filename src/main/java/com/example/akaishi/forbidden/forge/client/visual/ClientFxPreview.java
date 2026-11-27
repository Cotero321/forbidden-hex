package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.ssakuracotero.umbralib.api.client.geometry.EnergyGeometry;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import com.ssakuracotero.umbralib.api.client.ClientVisualBudget;
import com.ssakuracotero.umbralib.api.emission.FxEmission;
import com.ssakuracotero.umbralib.api.client.geometry.PathRibbon;
import com.ssakuracotero.umbralib.api.client.render.VisualFxRenderer;
import com.ssakuracotero.umbralib.api.client.render.VisualMaterials;
import com.ssakuracotero.umbralib.api.client.geometry.VisualPulseRenderer;
import com.ssakuracotero.umbralib.api.client.render.VisualSigilRenderer;

@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT)
public final class ClientFxPreview {
    private static final MultiBufferSource.BufferSource BUFFER = MultiBufferSource.immediate(new BufferBuilder(8192));
    private static final int CHARGE_TICKS = 60;
    private static final int INTERRUPT_TICK = 34;
    private static final VisualPulseRenderer.Profile GROUND_PULSE =
            new VisualPulseRenderer.Profile(2.9f, 0.32f, 34, 0x483477, 0xC0A3FF);
    private static final VisualPulseRenderer.Profile IMPACT_PULSE =
            new VisualPulseRenderer.Profile(1.75f, 0.27f, 28, 0x8F4928, 0xFFD39B);
    /** 仪式失败反冲代表稿（visual/仪式演出_01/视觉规格.md 第 9 条）：后缘源能冷紫、前锋失败珊瑚。只是演出，与扣 SAN 范围无关。 */
    private static final VisualPulseRenderer.Profile RITUAL_BACKLASH_PULSE =
            new VisualPulseRenderer.Profile(6f, 1.4f, 28, 0x9B7CEB, 0xC1798E);
    private static Preview active;

    private enum Style { SLASH, FLOW, PULSE_GROUND, PULSE_IMPACT, PULSE_BACKLASH, SUCCESS, FAILURE, INTERRUPTED }

    private record Preview(ClientLevel level, long start, Style style, Vec3 center, Vec3 forward, Vec3 side,
                           FxEmission emission, RandomSource random) {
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
                default -> resultTick() + 20;
            };
        }

        boolean isRitual() {
            return style == Style.SUCCESS || style == Style.FAILURE || style == Style.INTERRUPTED;
        }

        Vec3 arrival() {
            return center.add(side.scale(3.1));
        }
    }

    private ClientFxPreview() { }

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        if (FMLEnvironment.production) return;
        event.getDispatcher().register(Commands.literal("fh_vfx_preview")
                .then(Commands.literal("slash").executes(context -> start(Style.SLASH)))
                .then(Commands.literal("flow").executes(context -> start(Style.FLOW)))
                .then(Commands.literal("pulse")
                        .then(Commands.literal("ground").executes(context -> start(Style.PULSE_GROUND)))
                        .then(Commands.literal("impact").executes(context -> start(Style.PULSE_IMPACT))))
                .then(Commands.literal("ritual")
                        .then(Commands.literal("success").executes(context -> start(Style.SUCCESS)))
                        .then(Commands.literal("failure").executes(context -> start(Style.FAILURE)))
                        .then(Commands.literal("interrupted").executes(context -> start(Style.INTERRUPTED)))
                        .then(Commands.literal("backlash").executes(context -> start(Style.PULSE_BACKLASH))))
                .then(Commands.literal("budget").executes(context -> budget()))
                .then(Commands.literal("stop").executes(context -> {
                    active = null;
                    return 1;
                })));
    }

    /** Read-only budget/compatibility snapshot; prints to local chat and never changes budgets or effects. */
    private static int budget() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return 0;
        for (String line : ClientVisualBudget.diagnostics()) {
            minecraft.player.displayClientMessage(Component.literal("[fh vfx] " + line), false);
        }
        return 1;
    }

    private static int start(Style style) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) return 0;
        Vec3 look = minecraft.player.getLookAngle();
        Vec3 forward = new Vec3(look.x, 0d, look.z).normalize();
        if (forward.lengthSqr() < 0.5d) forward = Vec3.directionFromRotation(0f, minecraft.player.getYRot());
        Vec3 side = forward.cross(new Vec3(0d, 1d, 0d));
        Vec3 center = minecraft.player.position().add(forward.scale(6d)).add(0d, 0.09d, 0d);
        if (style == Style.PULSE_IMPACT) center = center.add(0d, 1.65d, 0d);
        active = new Preview(minecraft.level, minecraft.level.getGameTime(), style, center, forward, side,
                new FxEmission(20), RandomSource.create(1729L));
        minecraft.player.displayClientMessage(Component.literal("Forbidden Hex: local VFX preview only"), true);
        return 1;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        active = null;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        Preview preview = active;
        if (event.phase != TickEvent.Phase.END || preview == null) return;
        long elapsed = preview.level().getGameTime() - preview.start();
        if (preview.level() != Minecraft.getInstance().level || elapsed < 0 || elapsed >= preview.duration()) {
            active = null;
            return;
        }
        int age = (int) elapsed;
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

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        Preview preview = active;
        if (preview == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || Minecraft.getInstance().level != preview.level()) return;
        float age = preview.level().getGameTime() - preview.start() + event.getPartialTick();
        if (age < 0f || age >= preview.duration()) return;
        float detail = VisualFxRenderer.detailScale(preview.level(), preview.center());
        if (detail <= 0f) return;
        PoseStack pose = event.getPoseStack();
        Vec3 offset = preview.center().subtract(event.getCamera().getPosition());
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
