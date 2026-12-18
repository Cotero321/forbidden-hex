package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.ritual.RitualCategory;
import com.example.akaishi.forbidden.ritual.RitualChalkBlockEntity;
import com.example.akaishi.forbidden.ritual.RitualCoreBlockEntity;
import com.example.akaishi.forbidden.ritual.RitualFxHooks;
import com.example.akaishi.forbidden.ritual.RitualLayout;
import com.example.akaishi.forbidden.ritual.RitualRun;
import com.example.akaishi.forbidden.ritual.RitualStabilizerKind;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.particle.GlowMoteParticle;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.render.VisualSigilRenderer;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.math.VisualColor;
import com.example.akaishi.forbidden.visual.api.particle.GlowMoteOptions;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 仪式演出调度器：把 v4「光尘」第 6–10 条接到真实仪式（docs/ritual-runtime-flow.md §11；
 * visual/仪式演出_01/视觉规格-v4-光尘.md §5）。时间表与粒子参数沿用 {@link ClientFxPreview} 的 v4 代表稿，
 * 锚点换成真实核心、基座和同步摘要里的稳固物槽位。
 *
 * <ul>
 *   <li>第 7、8、10 条：核心同步的演出状态驱动，每个游戏 tick 发射一次（暂停时游戏时间不走，不重复）。</li>
 *   <li>第 6 条：核心同步里的吞噬批次；同批多件按吞噬顺序每 5 tick 起飞一件。</li>
 *   <li>第 9 条与第 10 条“释放”：结算方块事件；失败 / 中止播反冲，成功播共鸣释放。</li>
 * </ul>
 *
 * 与预览的差别：运行时长不定，星流和供能按滑动窗口只算正在飞的几颗（循环量不随时长增长）；
 * 远景按散列丢颗粒、不改下标，星流不跳；稳固物起始槽位按 tick 轮换，配额紧张时不总饿死后面的槽位。
 * 每颗过 SPELL 本地闸门逐颗扣，拒绝即停本批。只是演出：不改玩法、不新增网络包、不放音效（R01 未试听）。
 */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT)
public final class RitualClientFx implements RitualFxHooks.Client {
    public static final RitualClientFx INSTANCE = new RitualClientFx();

    private static final MultiBufferSource.BufferSource BUFFER = MultiBufferSource.immediate(new BufferBuilder(4096));
    private static final Tesselator GLOW_BATCH = new Tesselator(4096);
    private static final List<Particle> GLOW = new ArrayList<>();
    private static GlowMoteParticle.Provider glowProvider;
    private static ClientLevel glowLevel;
    private static final RandomSource RANDOM = RandomSource.create();
    private static final RitualStabilizerKind[] KINDS = RitualStabilizerKind.values();

    /** 第 10 条（v4 §5，沿用 v3 时间表）。 */
    private static final int IGNITE_TICKS = 10;
    private static final int INTERVAL_MATCHED = 10;
    private static final int INTERVAL_OTHER = 20;
    private static final int FLIGHT_MATCHED = 16;
    private static final int FLIGHT_OTHER = 20;
    private static final int RISE_FROM = 20;
    /** 聚核强度 = 最近 40 tick 的到达数 / 12（预览是 60 tick 累计；运行时改成滑动窗口，稳态不再增长）。 */
    private static final int GATHER_WINDOW = 40;
    /** 第 7 条：供能光点飞行时长；每 tick 出生数上限（≈ 20 点/秒），超出不再更密。 */
    private static final int CHANNEL_FLIGHT_TICKS = 18;
    private static final double CHANNEL_MAX_PER_TICK = 4d;
    /** 第 6 条。 */
    private static final int ABSORB_FLIGHT_TICKS = RitualOfferingFlight.TICKS;
    private static final int ABSORB_SETTLE_TICKS = 6;
    private static final int ABSORB_STAGGER_TICKS = 5;
    /** 第 9 条。 */
    private static final int BACKLASH_TICKS = 28;
    /** 同时排队的一次性演出上限，防止异常连发堆积。 */
    private static final int MAX_JOBS = 48;

    private static final int SOURCE_VIOLET = 0x9B7CEB;
    private static final int EMBER_RGB = 0xE0703A;
    private static final int DIM_RGB = 0x6A4652;
    private static final int GLINT_RGB = 0xFFE2C0;
    private static final int CORAL_RGB = 0xC1798E;
    private static final int GLOW_DIM = glowRgb(DIM_RGB, 0.85f);
    private static final int GLOW_GLINT = glowRgb(GLINT_RGB, 0.85f);
    private static final int GLOW_VIOLET = glowRgb(SOURCE_VIOLET, 0.85f);
    private static final int GLOW_CORAL = glowRgb(CORAL_RGB, 0.85f);
    private static final int GLOW_HAZE_VIOLET = glowRgb(SOURCE_VIOLET, 0.5f);
    private static final int GLOW_HAZE_CORAL = glowRgb(VisualColor.mix(CORAL_RGB, SOURCE_VIOLET, 0.4f), 0.55f);
    private static final Map<RitualCategory, Palette> PALETTES = new EnumMap<>(RitualCategory.class);
    private static final Palette DEFAULT_PALETTE = palette(EMBER_RGB);

    static {
        for (RitualCategory category : RitualCategory.values()) {
            // 红系沿用预览的余烬色；白、末影两类先用粉笔身份色（待美术确认）
            PALETTES.put(category, palette(category == RitualCategory.NETHER ? EMBER_RGB : category.rgb()));
        }
    }

    private static final Map<RitualCoreBlockEntity, Track> TRACKS = new HashMap<>();
    private static final List<Job> JOBS = new ArrayList<>();
    private static long lastTick = Long.MIN_VALUE;

    private RitualClientFx() { }

    /** 身份色的流层与尘层（v4 §4：流 ×0.85；尘混冷紫再压暗）。 */
    private record Palette(int stream, int haze) { }

    private static Palette palette(int identity) {
        return new Palette(glowRgb(identity, 0.85f), glowRgb(VisualColor.mix(identity, SOURCE_VIOLET, 0.45f), 0.55f));
    }

    private static Palette paletteOf(@Nullable RitualCategory category) {
        return category == null ? DEFAULT_PALETTE : PALETTES.getOrDefault(category, DEFAULT_PALETTE);
    }

    /** 一座正在运行的核心；各时刻以首次看到运行的 tick 为 0。 */
    private static final class Track {
        final long start;
        @Nullable
        RitualRun.Hold hold;
        int holdAt;
        int resumeAt;
        boolean energized;
        int energizedAt;

        Track(long start) {
            this.start = start;
        }
    }

    private enum Kind { ABSORB, BACKLASH, RELEASE }

    private record Job(ClientLevel level, BlockPos core, long start, int duration, Kind kind, int pedestal,
                       ItemStack item, @Nullable RitualCategory category) { }

    // ------------------------------------------------------------------ 挂钩（客户端主线程）

    @Override
    public void coreSynced(RitualCoreBlockEntity core) {
        if (!core.fxRunning()) {
            TRACKS.remove(core);
            return;
        }
        if (!TRACKS.containsKey(core)) TRACKS.put(core, new Track(gameTime(core)));
    }

    @Override
    public void absorb(RitualCoreBlockEntity core, int pedestal, ItemStack item, int order) {
        if (!(core.getLevel() instanceof ClientLevel level) || item.isEmpty()
                || pedestal < 0 || pedestal >= RitualLayout.PEDESTALS.size()) return;
        queue(new Job(level, core.getBlockPos().immutable(),
                level.getGameTime() + (long) Math.max(0, order) * ABSORB_STAGGER_TICKS,
                ABSORB_FLIGHT_TICKS + ABSORB_SETTLE_TICKS, Kind.ABSORB, pedestal, item.copyWithCount(1), null));
    }

    @Override
    public void ended(RitualCoreBlockEntity core, int outcome) {
        TRACKS.remove(core);
        if (!(core.getLevel() instanceof ClientLevel level)) return;
        boolean success = outcome == RitualFxHooks.END_SUCCESS;
        if (!success) {
            RitualReplay.cancel(level, core.getBlockPos());
            JOBS.removeIf(job -> job.kind() == Kind.ABSORB && job.level() == level
                    && job.core().equals(core.getBlockPos()));
        }
        queue(new Job(level, core.getBlockPos().immutable(), level.getGameTime(), success ? 1 : BACKLASH_TICKS,
                success ? Kind.RELEASE : Kind.BACKLASH, -1, ItemStack.EMPTY, core.fxCategory()));
    }

    private static void queue(Job job) {
        if (JOBS.size() >= MAX_JOBS) return;
        JOBS.add(job);
        if (job.kind() == Kind.ABSORB && !net.minecraftforge.fml.loading.FMLEnvironment.production)
            RitualReplay.record(job.level(), job.core(), job.start(), pedestalPoint(job),
                    corePoint(base(job.core())), job.item());
    }

    @Override
    public void chalkMotes(RitualChalkBlockEntity mark, RitualCategory category, RandomSource random) {
        if (!(mark.getLevel() instanceof ClientLevel level)) return;
        BlockPos pos = mark.getBlockPos();
        double x = pos.getX() + .5 + (random.nextDouble() - .5) * .34;
        double y = pos.getY() + .045;
        double z = pos.getZ() + .5 + (random.nextDouble() - .5) * .34;
        if (!ForbiddenVisualBudgets.SPELL.reserveLocal(level, x, y, z)) return;
        double dx = (random.nextDouble() - .5) * .026;
        double dz = (random.nextDouble() - .5) * .026;
        if (category == RitualCategory.NETHER) {
            level.addParticle(ParticleTypes.SMALL_FLAME, x, y, z, dx, .024 + .018 * random.nextDouble(), dz);
        } else if (category == RitualCategory.END) {
            level.addParticle(ParticleTypes.PORTAL, x, y, z, dx * 9, .08 + .12 * random.nextDouble(), dz * 9);
        }
    }

    private static long gameTime(RitualCoreBlockEntity core) {
        if (core.getLevel() != null) return core.getLevel().getGameTime();
        ClientLevel level = Minecraft.getInstance().level;
        return level == null ? 0L : level.getGameTime();
    }

    public static void bindGlowProvider(GlowMoteParticle.Provider provider) {
        glowProvider = provider;
    }

    public static void registerWorld() {
        var graph = VisualRenderGraph.<VisualPipelineFrame>builder()
                .resource(VisualRenderGraph.HOST_OUTPUT, VisualRenderGraph.ResourceKind.EXTERNAL)
                .pass("ritual_fx", pass -> {
                    renderScene(pass.frame(), pass);
                    if (PostComposite.inScope()) ChalkSheen.flush(pass.frame().level());
                },
                        VisualRenderGraph.ResourceUse.write(VisualRenderGraph.HOST_OUTPUT))
                .compile();
        com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline.registerWorld(
                new ResourceLocation(AkaishiMod.MOD_ID, "ritual_fx"),
                () -> !TRACKS.isEmpty() || !JOBS.isEmpty() || !GLOW.isEmpty()
                        || !RitualFeatherAfterimage.isEmpty() || ChalkSheen.hasPending(),
                frame -> graph);
    }

    private static void clear() {
        ChalkSheen.clear();
        RitualFeatherAfterimage.clear();
        GLOW.clear();
        glowLevel = null;
        TRACKS.clear();
        JOBS.clear();
        lastTick = Long.MIN_VALUE;
    }

    // ------------------------------------------------------------------ 调度

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            if (!TRACKS.isEmpty() || !JOBS.isEmpty() || glowLevel != null) clear();
            return;
        }
        if (glowLevel != level) {
            RitualFeatherAfterimage.clear();
            GLOW.clear();
            glowLevel = level;
            lastTick = Long.MIN_VALUE;
        }
        long now = level.getGameTime();
        if (now == lastTick) return; // 暂停时游戏时间不走：每个游戏 tick 只发射一次
        lastTick = now;
        RitualFeatherAfterimage.tick(level);
        GLOW.forEach(Particle::tick);
        GLOW.removeIf(particle -> !particle.isAlive());
        Iterator<Map.Entry<RitualCoreBlockEntity, Track>> tracks = TRACKS.entrySet().iterator();
        while (tracks.hasNext()) {
            Map.Entry<RitualCoreBlockEntity, Track> entry = tracks.next();
            RitualCoreBlockEntity core = entry.getKey();
            if (core.isRemoved() || core.getLevel() != level || !core.fxRunning()) {
                tracks.remove();
                continue;
            }
            running(level, core, entry.getValue(), now);
        }
        JOBS.removeIf(job -> {
            if (job.level() != level || now - job.start() >= job.duration()) return true;
            if (job.kind() != Kind.ABSORB || level.hasChunkAt(job.core())
                    && level.getBlockEntity(job.core()) instanceof RitualCoreBlockEntity) return false;
            if (!net.minecraftforge.fml.loading.FMLEnvironment.production) RitualReplay.cancel(level, job.core());
            return true;
        });
        for (Job job : JOBS) {
            long age = now - job.start();
            if (age < 0) continue;
            switch (job.kind()) {
                case ABSORB -> absorbTick(level, job, (int) age);
                case BACKLASH -> backlashTick(level, job.core(), (int) age);
                case RELEASE -> release(level, job.core(), paletteOf(job.category()));
            }
        }
    }

    private static void running(ClientLevel level, RitualCoreBlockEntity core, Track track, long now) {
        int age = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, now - track.start));
        RitualRun.Hold hold = core.fxHold();
        if (hold != track.hold) {
            if (track.hold == null) track.holdAt = age;
            if (hold == null) track.resumeAt = age; // 恢复：共鸣从起势重新开始
            track.hold = hold;
        }
        boolean energized = hold == null && core.fxEnergized();
        if (energized && !track.energized) track.energizedAt = age;
        track.energized = energized;

        Vec3 base = base(core.getBlockPos());
        float detail = ClientVisualBudget.detailScale(level, base);
        if (detail <= 0f) return;
        int[] summary = core.fxSummary();
        int matched = core.fxMatched();
        if (hold != null) {
            holdTick(level, base, summary, matched, hold, age - track.holdAt, detail);
            return;
        }
        resonanceTick(level, base, summary, matched, paletteOf(core.fxCategory()), age - track.resumeAt, now, detail);
        if (energized) channelTick(level, base, core.fxEnergyPerSecond(), age - track.energizedAt, detail);
    }

    // ------------------------------------------------------------------ 第 10 条 稳固物共鸣

    private static void resonanceTick(ClientLevel level, Vec3 base, int[] summary, int matched, Palette palette,
                                      int age, long now, float detail) {
        boolean near = detail >= 0.75f;
        boolean sparse = detail < 0.4f;
        Vec3 core = nebula(base);
        int slots = Math.min(summary.length, RitualLayout.STABILIZER_SLOT_COUNT);
        if (slots <= 0) return;

        // 第一遍（焦点，最先扣配额）：最近窗口里到达的对口彗星数；本 tick 到达的打闪点
        int charged = 0;
        for (int slot = 0; slot < slots; slot++) {
            if (!occupied(summary, slot) || !isMatched(matched, slot)) continue;
            int first = firstLaunch(slot, true);
            int arrivedLaunch = age - FLIGHT_MATCHED;
            charged += launchesIn(first, INTERVAL_MATCHED, arrivedLaunch - GATHER_WINDOW + 1, arrivedLaunch);
            if (launchAt(first, INTERVAL_MATCHED, arrivedLaunch) && !glowArrival(level, core, palette)) return;
        }
        if (charged > 0 && !glowGather(level, core, age, charged, near, palette)) return;

        // 第二遍：星流与起势；起始槽位按 tick 轮换
        int offset = (int) Math.floorMod(now, (long) slots);
        for (int n = 0; n < slots; n++) {
            int slot = (n + offset) % slots;
            if (!occupied(summary, slot)) continue;
            boolean on = isMatched(matched, slot);
            if (!on && !near) continue;
            Vec3 top = stabilizerTop(base, slot, KINDS[summary[slot]]);
            int first = firstLaunch(slot, on);
            int interval = on ? INTERVAL_MATCHED : INTERVAL_OTHER;
            int flight = on ? FLIGHT_MATCHED : FLIGHT_OTHER;
            for (int k = Math.max(0, ceilDiv(age - flight + 1 - first, interval)); ; k++) {
                int launch = first + k * interval;
                if (launch > age) break;
                int t = age - launch;
                if (!glowComet(level, top, core, on ? 1.1d : 0.7d,
                        (double) t / flight, (double) (t + 1) / flight, on, near, sparse, palette)) return;
            }
            if (age >= IGNITE_TICKS) continue;
            if (on) {
                // 起势火星：稳固物顶冒出上浮的光点，阻尼收住，像被点燃
                if (!glow(level, AkaishiMagicParticles.GLOW_DOT, palette.stream(), 0.05f, 14, 0.9f, 0f, 0,
                        top.x + jit(0.12d), top.y + 0.05d, top.z + jit(0.12d), jit(0.01d), 0.06d, jit(0.01d))) return;
            } else if (age % 3 == 0) {
                if (!glow(level, AkaishiMagicParticles.GLOW_DUST, GLOW_DIM, 0.035f, 16, 0.92f, -0.001f,
                        GlowMoteOptions.TWINKLE, top.x + jit(0.1d), top.y + 0.05d, top.z + jit(0.1d),
                        0d, 0.03d, 0d)) return;
            }
        }
    }

    /** 一颗彗星本 tick 走过的一段（同预览 glowComet）；返回闸门是否仍放行。 */
    private static boolean glowComet(ClientLevel level, Vec3 top, Vec3 core, double lift, double s0, double s1,
                                     boolean matched, boolean near, boolean sparse, Palette palette) {
        Vec3 from = streamPoint(top, core, s0, lift);
        Vec3 to = streamPoint(top, core, s1, lift);
        if (!matched) {
            return glow(level, AkaishiMagicParticles.GLOW_DUST, GLOW_DIM, 0.035f, 9, 0.9f, 0f, 0,
                    to.x, to.y, to.z, jit(0.004d), jit(0.004d), jit(0.004d));
        }
        if (!glow(level, AkaishiMagicParticles.GLOW_SPARK, GLOW_GLINT, 0.085f, 3, 1f, 0f,
                GlowMoteOptions.NO_SHRINK, to.x, to.y, to.z, 0d, 0d, 0d)) return false;
        double spacing = sparse ? 0.36d : 0.18d;
        int steps = Math.max(1, Math.min(2, (int) Math.ceil(from.distanceTo(to) / spacing)));
        for (int i = 1; i <= steps; i++) {
            Vec3 point = from.lerp(to, (double) i / steps);
            if (!glow(level, AkaishiMagicParticles.GLOW_DOT, palette.stream(), 0.04f + 0.015f * RANDOM.nextFloat(),
                    10, 0.9f, 0f, 0, point.x, point.y, point.z, jit(0.006d), jit(0.006d), jit(0.006d))) return false;
        }
        if (near && RANDOM.nextFloat() < 0.3f) {
            return glow(level, AkaishiMagicParticles.GLOW_DUST, palette.haze(), 0.03f, 22, 0.94f, 0.0015f,
                    GlowMoteOptions.TWINKLE, to.x, to.y, to.z, jit(0.01d), 0d, jit(0.01d));
        }
        return true;
    }

    /** 彗星到达核心：一颗大闪点 + 四颗向外迸的小光点。 */
    private static boolean glowArrival(ClientLevel level, Vec3 core, Palette palette) {
        if (!glow(level, AkaishiMagicParticles.GLOW_SPARK, GLOW_GLINT, 0.13f, 5, 1f, 0f, 0,
                core.x, core.y, core.z, 0d, 0d, 0d)) return false;
        for (int i = 0; i < 4; i++) {
            double z = 1d - 2d * RANDOM.nextDouble();
            double theta = Math.PI * 2d * RANDOM.nextDouble();
            double ring = Math.sqrt(1d - z * z);
            if (!glow(level, AkaishiMagicParticles.GLOW_DOT, palette.stream(), 0.04f, 9, 0.86f, 0f, 0,
                    core.x, core.y, core.z, ring * Math.cos(theta) * 0.08d, z * 0.08d, ring * Math.sin(theta) * 0.08d)) {
                return false;
            }
        }
        return true;
    }

    /** 聚核：绕转颗粒环 + 中心闪点按强度增大；起势 20 tick 后螺旋升腾。 */
    private static boolean glowGather(ClientLevel level, Vec3 core, int age, int charged, boolean near, Palette palette) {
        float strength = Math.min(1f, charged / 12f);
        if (!glow(level, AkaishiMagicParticles.GLOW_SPARK, GLOW_GLINT, 0.06f + 0.09f * strength, 3, 1f, 0f,
                GlowMoteOptions.NO_SHRINK | GlowMoteOptions.TWINKLE, core.x, core.y, core.z, 0d, 0d, 0d)) return false;
        int orbit = near ? 6 : 4;
        double phase = age * 0.32d;
        for (int k = 0; k < orbit; k++) {
            double angle = phase + k * Math.PI * 2d / orbit;
            double radius = 0.4d + 0.05d * Math.sin(age * 0.21d + k);
            if (!glow(level, AkaishiMagicParticles.GLOW_DOT, k % 2 == 0 ? palette.stream() : GLOW_VIOLET,
                    0.035f + 0.02f * strength, 4, 1f, 0f, 0,
                    core.x + Math.cos(angle) * radius, core.y + 0.08d * Math.sin(angle * 2d), core.z + Math.sin(angle) * radius,
                    -Math.sin(angle) * 0.03d, 0d, Math.cos(angle) * 0.03d)) return false;
        }
        if (age < RISE_FROM) return true;
        int rise = RANDOM.nextFloat() < strength ? 2 : 1;
        for (int i = 0; i < rise; i++) {
            double angle = RANDOM.nextDouble() * Math.PI * 2d;
            double radius = 0.18d * Math.sqrt(RANDOM.nextDouble());
            if (!glow(level, AkaishiMagicParticles.GLOW_DOT, i == 0 ? palette.stream() : GLOW_GLINT,
                    0.03f + 0.015f * strength, 26, 0.95f, -0.004f, GlowMoteOptions.TWINKLE,
                    core.x + Math.cos(angle) * radius, core.y + 0.1d, core.z + Math.sin(angle) * radius,
                    -Math.sin(angle) * 0.025d, 0.02d, Math.cos(angle) * 0.025d)) return false;
        }
        return true;
    }

    /** 仪式成功：共鸣释放（24 颗火花水平散开 + 星屑上抛缓落）。 */
    private static void release(ClientLevel level, BlockPos pos, Palette palette) {
        Vec3 base = base(pos);
        float detail = ClientVisualBudget.detailScale(level, base);
        if (detail <= 0f) return;
        boolean near = detail >= 0.75f;
        Vec3 core = nebula(base);
        for (int i = 0; i < 24; i++) {
            double angle = Math.PI * 2d * i / 24d + jit(0.08d);
            double speed = 0.15d + 0.04d * RANDOM.nextDouble();
            if (!glow(level, AkaishiMagicParticles.GLOW_SPARK, i % 3 == 0 ? GLOW_VIOLET : palette.stream(),
                    0.06f, 16, 0.88f, 0f, 0, core.x, core.y, core.z,
                    Math.cos(angle) * speed, jit(0.012d), Math.sin(angle) * speed)) return;
        }
        for (int i = 0; i < (near ? 12 : 6); i++) {
            if (!glow(level, AkaishiMagicParticles.GLOW_DUST, i % 2 == 0 ? GLOW_GLINT : palette.haze(), 0.035f, 32,
                    0.93f, 0.003f, GlowMoteOptions.TWINKLE, core.x, core.y + 0.1d, core.z,
                    jit(0.05d), 0.06d + 0.04d * RANDOM.nextDouble(), jit(0.05d))) return;
        }
    }

    // ------------------------------------------------------------------ 第 8 条 卡住

    private static void holdTick(ClientLevel level, Vec3 base, int[] summary, int matched, RitualRun.Hold hold,
                                 int holdAge, float detail) {
        if (holdAge % 20 != 5) return; // 与 holdRing 闪烁的正弦峰值同相（每秒第 5 tick）
        boolean near = detail >= 0.75f;
        int holdRgb = holdRgb(hold);
        int rgb = glowRgb(holdRgb, 0.85f);
        Vec3 core = nebula(base);
        if (!glow(level, AkaishiMagicParticles.GLOW_SPARK, glowRgb(VisualColor.mix(holdRgb, GLINT_RGB, 0.4f), 0.85f),
                0.05f, 18, 1f, 0f, GlowMoteOptions.NO_SHRINK | GlowMoteOptions.TWINKLE,
                core.x, core.y, core.z, 0d, 0d, 0d)) return;
        for (int i = 0; i < 3; i++) {
            if (!glow(level, AkaishiMagicParticles.GLOW_DUST, rgb, 0.035f, 14, 0.96f, 0.01f, 0,
                    core.x + jit(0.15d), core.y, core.z + jit(0.15d), 0d, 0d, 0d)) return;
        }
        int slots = Math.min(summary.length, RitualLayout.STABILIZER_SLOT_COUNT);
        for (int slot = 0; slot < slots; slot++) {
            if (!occupied(summary, slot)) continue;
            boolean on = isMatched(matched, slot);
            if (!on && !near) continue;
            Vec3 top = stabilizerTop(base, slot, KINDS[summary[slot]]);
            for (int i = 0; i < (on ? 2 : 1); i++) {
                if (!glow(level, AkaishiMagicParticles.GLOW_DUST, rgb, on ? 0.035f : 0.025f, 14, 0.96f, 0.01f, 0,
                        top.x + jit(0.1d), top.y + 0.1d, top.z + jit(0.1d), 0d, 0d, 0d)) return;
            }
        }
    }

    /** 卡住原因色（视觉规格 v1 提议色，待用户确认）。 */
    private static int holdRgb(RitualRun.Hold hold) {
        return switch (hold) {
            case NO_ENERGY -> 0x726D98;
            case STRUCTURE -> 0xC58B3A;
            case CONDITION, WEATHER, CONVERSION_ALTAR, CONVERSION_FULL, CONVERSION_DONOR, DRAIN_FULL, DONOR_BUSY, DESTINATION -> 0x7F95B5;
            case NO_OFFERING -> 0xC9B37A;
        };
    }

    // ------------------------------------------------------------------ 第 7 条 供能

    private static void channelTick(ClientLevel level, Vec3 base, int energyPerSecond, int onAge, float detail) {
        if (energyPerSecond <= 0) return;
        boolean near = detail >= 0.75f;
        boolean sparse = detail < 0.4f;
        Vec3 core = base.add(0d, 1.2d, 0d);
        if (onAge % 20 == 0) {
            // 扣能心跳：核心一闪 + 6 颗短促外溅
            if (!glow(level, AkaishiMagicParticles.GLOW_SPARK, GLOW_GLINT, 0.11f, 5, 1f, 0f, GlowMoteOptions.NO_SHRINK,
                    core.x, core.y, core.z, 0d, 0d, 0d)) return;
            for (int i = 0; i < 6; i++) {
                double angle = Math.PI * 2d * i / 6d + onAge;
                if (!glow(level, AkaishiMagicParticles.GLOW_DOT, GLOW_VIOLET, 0.035f, 7, 0.85f, 0f, 0,
                        core.x, core.y, core.z, Math.cos(angle) * 0.09d, 0.02d, Math.sin(angle) * 0.09d)) return;
            }
        }
        // 无状态星流：第 i 颗的出生 tick、旋臂、半径、高度都由 i 决定；只遍历正在飞的那几颗
        double perTick = Math.min(CHANNEL_MAX_PER_TICK, 4d * energyPerSecond / 20d);
        double keep = detail * (sparse ? 0.5d : 1d);
        int firstIndex = (int) Math.max(0d, Math.ceil((onAge - CHANNEL_FLIGHT_TICKS + 1) * perTick));
        for (int i = firstIndex; ; i++) {
            int launch = (int) Math.floor(i / perTick);
            if (launch > onAge) break;
            int t = onAge - launch;
            if (t >= CHANNEL_FLIGHT_TICKS || hash01(i, 5) >= keep) continue; // 远景按散列丢，不改下标
            double angle0 = Math.PI * 2d * (i % 3) / 3d + 0.5d * hash01(i, 1);
            double r0 = 3d + 2d * hash01(i, 2);
            double y0 = -1.2d + hash01(i, 3);
            Vec3 from = channelPoint(core, angle0, r0, y0, (double) t / CHANNEL_FLIGHT_TICKS);
            Vec3 to = channelPoint(core, angle0, r0, y0, (double) (t + 1) / CHANNEL_FLIGHT_TICKS);
            if (!glow(level, AkaishiMagicParticles.GLOW_DOT, hash01(i, 4) < 0.2d ? GLOW_GLINT : GLOW_VIOLET,
                    0.04f, 6, 1f, 0f, 0, to.x, to.y, to.z, 0d, 0d, 0d)) return;
            if (!sparse && from.distanceTo(to) > 0.2d) {
                Vec3 mid = from.lerp(to, 0.5d);
                if (!glow(level, AkaishiMagicParticles.GLOW_DOT, GLOW_VIOLET, 0.03f, 5, 1f, 0f, 0,
                        mid.x, mid.y, mid.z, 0d, 0d, 0d)) return;
            }
        }
        if (!near) return;
        double groundY = base.y + 0.15d;
        for (int i = 0; i < 2; i++) {
            double angle = RANDOM.nextDouble() * Math.PI * 2d;
            double r = 4d + jit(0.3d);
            if (!glow(level, AkaishiMagicParticles.GLOW_DUST, GLOW_HAZE_VIOLET, 0.03f, 20, 1f, 0f,
                    GlowMoteOptions.TWINKLE, core.x + Math.cos(angle) * r, groundY, core.z + Math.sin(angle) * r,
                    Math.sin(angle) * 0.012d, 0.002d, -Math.cos(angle) * 0.012d)) return;
        }
    }

    // ------------------------------------------------------------------ 第 6 条 祭品吸入

    private static void absorbTick(ClientLevel level, Job job, int age) {
        Vec3 base = base(job.core());
        float detail = ClientVisualBudget.detailScale(level, base);
        if (detail <= 0f) return;
        boolean near = detail >= 0.75f;
        if (age == 0) {
            Vec3 ring = pedestalPoint(job).add(0d, -0.3d, 0d);
            int n = near ? 10 : 6;
            for (int i = 0; i < n; i++) {
                double angle = Math.PI * 2d * i / n + jit(0.2d);
                double c = Math.cos(angle);
                double sn = Math.sin(angle);
                if (!glow(level, AkaishiMagicParticles.GLOW_DUST, GLOW_VIOLET, 0.035f, 16, 0.9f, -0.001f,
                        GlowMoteOptions.TWINKLE, ring.x + c * 0.45d, ring.y, ring.z + sn * 0.45d,
                        -c * 0.03d, 0.035d, -sn * 0.03d)) return;
            }
        }
        if (age < ABSORB_FLIGHT_TICKS) {
            Vec3 at = absorbPoint(job, age);
            Vec3 back = at.subtract(absorbPoint(job, age + 1));
            double length = back.length();
            Vec3 dir = length > 1.0e-4d ? back.scale(1d / length) : Vec3.ZERO;
            for (int i = 0; i < (detail < 0.4f ? 1 : 2); i++) {
                Vec3 point = at.add(back.scale(i * 0.5d));
                if (!glow(level, AkaishiMagicParticles.GLOW_DOT, i == 0 ? GLOW_VIOLET : GLOW_GLINT,
                        0.035f + 0.012f * RANDOM.nextFloat(), 8, 0.9f, 0f, 0, point.x, point.y, point.z,
                        dir.x * 0.02d + jit(0.004d), dir.y * 0.02d + jit(0.004d), dir.z * 0.02d + jit(0.004d))) return;
            }
            if (near) {
                glow(level, AkaishiMagicParticles.GLOW_DUST, GLOW_HAZE_VIOLET, 0.03f, 18, 0.94f, 0.0008f,
                        GlowMoteOptions.TWINKLE, at.x, at.y, at.z, jit(0.01d), jit(0.006d), jit(0.01d));
            }
            return;
        }
        Vec3 core = corePoint(base);
        if (age == ABSORB_FLIGHT_TICKS) {
            int n = near ? 12 : 6;
            for (int i = 0; i < n; i++) {
                double angle = Math.PI * 2d * i / n + jit(0.2d);
                double c = Math.cos(angle);
                double sn = Math.sin(angle);
                if (!glow(level, AkaishiMagicParticles.GLOW_DOT, i % 3 == 0 ? GLOW_GLINT : GLOW_VIOLET, 0.04f, 8,
                        0.88f, 0f, 0, core.x + c * 0.7d, core.y + 0.12d + jit(0.08d), core.z + sn * 0.7d,
                        -c * 0.13d - sn * 0.08d, -0.012d, -sn * 0.13d + c * 0.08d)) return;
            }
        } else if (age == ABSORB_FLIGHT_TICKS + 2) {
            glow(level, AkaishiMagicParticles.GLOW_SPARK, GLOW_GLINT, 0.15f, 5, 1f, 0f, GlowMoteOptions.NO_SHRINK,
                    core.x, core.y, core.z, 0d, 0d, 0d);
        }
    }

    /** 基座悬浮点（与 RitualPedestalRenderer 的 0.95 一致）。 */
    private static Vec3 pedestalPoint(Job job) {
        int[] at = RitualLayout.PEDESTALS.get(job.pedestal());
        BlockPos core = job.core();
        return new Vec3(core.getX() + at[0] + 0.5d, core.getY() + 0.95d, core.getZ() + at[1] + 0.5d);
    }

    /** 二次贝塞尔，中点抬高 0.6 格；进度二次缓入（同预览）。 */
    private static Vec3 absorbPoint(Job job, float age) {
        return RitualOfferingFlight.point(pedestalPoint(job), corePoint(base(job.core())), age);
    }

    // ------------------------------------------------------------------ 第 9 条 失败反冲

    private static void backlashTick(ClientLevel level, BlockPos pos, int age) {
        Vec3 base = base(pos);
        float detail = ClientVisualBudget.detailScale(level, base);
        if (detail <= 0f) return;
        boolean near = detail >= 0.75f;
        Vec3 core = nebula(base);
        Vec3 ground = base.add(0d, 0.15d, 0d);
        if (age == 0) {
            if (!glow(level, AkaishiMagicParticles.GLOW_SPARK, GLOW_GLINT, 0.22f, 4, 1f, 0f,
                    GlowMoteOptions.NO_SHRINK, core.x, core.y, core.z, 0d, 0d, 0d)) return;
            int burst = near ? 36 : 20;
            double golden = Math.PI * (3d - Math.sqrt(5d));
            for (int i = 0; i < burst; i++) {
                double y = 1d - 2d * (i + 0.5d) / burst;
                double ring = Math.sqrt(1d - y * y);
                double theta = golden * i + jit(0.2d);
                double speed = 0.24d + 0.08d * RANDOM.nextDouble();
                if (!glow(level, AkaishiMagicParticles.GLOW_DOT, i % 4 == 0 ? GLOW_GLINT : GLOW_CORAL,
                        0.04f + 0.02f * RANDOM.nextFloat(), 18 + RANDOM.nextInt(8), 0.86f, 0.012f,
                        i % 3 == 0 ? GlowMoteOptions.TWINKLE : 0, core.x, core.y, core.z,
                        ring * Math.cos(theta) * speed, y * speed * 0.8d + 0.05d, ring * Math.sin(theta) * speed)) return;
            }
            for (int i = 0; i < 8; i++) {
                double angle = Math.PI * 2d * i / 8d + jit(0.25d);
                double speed = 0.18d + 0.06d * RANDOM.nextDouble();
                if (!glow(level, AkaishiMagicParticles.GLOW_RUNE, GLOW_VIOLET, 0.07f, 24, 0.9f, 0.008f,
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
                double angle = spin + Math.PI * 2d * i / points + jit(0.06d);
                if (!glow(level, AkaishiMagicParticles.GLOW_DUST, s < 0.5d ? GLOW_CORAL : GLOW_HAZE_CORAL,
                        0.045f - 0.015f * (float) s, 8, 0.9f, 0f, 0,
                        ground.x + Math.cos(angle) * radius, ground.y, ground.z + Math.sin(angle) * radius,
                        Math.cos(angle) * 0.02d, 0.008d, Math.sin(angle) * 0.02d)) return;
            }
        }
        if (near && age >= 6 && age <= 24) {
            for (int i = 0; i < 2; i++) {
                double r = 2.2d * Math.cbrt(RANDOM.nextDouble());
                double angle = RANDOM.nextDouble() * Math.PI * 2d;
                if (!glow(level, AkaishiMagicParticles.GLOW_DUST, GLOW_HAZE_CORAL, 0.03f, 14, 0.95f, 0.002f,
                        GlowMoteOptions.TWINKLE, core.x + Math.cos(angle) * r, core.y - 0.2d + jit(0.6d),
                        core.z + Math.sin(angle) * r, 0d, -0.005d, 0d)) return;
            }
        }
    }

    // ------------------------------------------------------------------ 渲染：卡住法阵环（第 8 条保留的唯一几何）与飞行中的祭品

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) ChalkSheen.beginFrame();
    }

    private static void renderScene(VisualPipelineFrame frame,
                                    VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        ClientLevel level = frame.level();
        PoseStack pose = frame.poseStack();
        Camera view = frame.camera();
        float partialTick = frame.partialTick();
        if (level == null || (TRACKS.isEmpty() && JOBS.isEmpty() && GLOW.isEmpty()
                && RitualFeatherAfterimage.isEmpty())) return;
        Vec3 camera = view.getPosition();
        double now = level.getGameTime() + partialTick;
        boolean depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        if (PostComposite.inScope()) RenderSystem.depthMask(false);
        try {
            renderGeometry(level, pose, camera, now, pass);
            if (!RitualFeatherAfterimage.isEmpty()) RitualFeatherAfterimage.render(level, pose, view, partialTick, BUFFER);
            if (level == glowLevel && !GLOW.isEmpty()) renderGlow(pose, view, partialTick);
        } finally {
            RenderSystem.depthMask(depthWrite);
        }
    }

    private static void renderGeometry(ClientLevel level, PoseStack pose, Vec3 camera, double now,
                                       VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        for (Map.Entry<RitualCoreBlockEntity, Track> entry : TRACKS.entrySet()) {
            Track track = entry.getValue();
            RitualCoreBlockEntity core = entry.getKey();
            if (track.hold == null || core.isRemoved() || core.getLevel() != level) continue;
            Vec3 center = base(core.getBlockPos()).add(0d, 0.09d, 0d);
            float detail = ClientVisualBudget.detailScale(level, center);
            if (detail <= 0f) continue;
            holdRing(pass, pose, center.subtract(camera), (float) (now - track.start - track.holdAt), detail,
                    holdRgb(track.hold));
        }
        for (Job job : JOBS) {
            if (job.kind() != Kind.ABSORB || job.level() != level) continue;
            float age = (float) (now - job.start());
            if (age < 0f || age >= ABSORB_FLIGHT_TICKS) continue;
            RitualOfferingFlight.draw(level, BUFFER, pose, camera, job.item(), pedestalPoint(job),
                    corePoint(base(job.core())), age, true);
        }
    }

    private static void renderGlow(PoseStack pose, Camera camera, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        var lightTexture = minecraft.gameRenderer.lightTexture();
        var shader = RenderSystem.getShader();
        int texture = RenderSystem.getShaderTexture(0);
        int lightSampler = RenderSystem.getShaderTexture(2);
        float[] color = RenderSystem.getShaderColor().clone();
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        int depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        PoseStack modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        try {
            modelView.setIdentity();
            modelView.mulPoseMatrix(pose.last().pose());
            RenderSystem.applyModelViewMatrix();
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            lightTexture.turnOnLightLayer();
            RenderSystem.setShader(GameRenderer::getParticleShader);
            BufferBuilder buffer = GLOW_BATCH.getBuilder();
            GlowMoteParticle.ADDITIVE.begin(buffer, minecraft.getTextureManager());
            try {
                for (Particle particle : GLOW) particle.render(buffer, camera, partialTick);
            } finally {
                GlowMoteParticle.ADDITIVE.end(GLOW_BATCH);
            }
        } finally {
            lightTexture.turnOffLightLayer();
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.setShaderTexture(2, lightSampler);
            RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
            RenderSystem.depthFunc(depthFunc);
            if (!depth) RenderSystem.disableDepthTest();
            if (!blend) RenderSystem.disableBlend();
            RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
        }
    }

    /** 卡住：法阵环停转，alpha 1 Hz 在 0.25–0.45 间闪烁，颜色按原因（同预览 holdRing）。 */
    private static void holdRing(VisualRenderGraph.PassContext<VisualPipelineFrame> pass, PoseStack pose,
                                 Vec3 offset, float age, float detail, int rgb) {
        pose.pushPose();
        try {
            pose.translate(offset.x, offset.y, offset.z);
            if (!GeometryPass.supportsMaterial(VisualMaterials.SIGIL_WEAVE)) return;
            GeometryPass.tryEffect(pass, VisualMaterials.SIGIL_WEAVE, EnergyGeometry.WHITE,
                    Map.of(), false, out -> {
                        int vertices = VisualSigilRenderer.paintRing(pose, out, 1.66f, 0.19f,
                                detail >= 0.7f ? 8 : 4, 1f,
                                0.35f + 0.10f * (float) Math.sin(Math.PI * 2d * age / 20d), rgb, 0f);
                        PostComposite.sample("ritual-hold", vertices);
                    });
        } finally {
            pose.popPose();
        }
    }

    // ------------------------------------------------------------------ 几何与工具

    /** 核心方块底面中心（与预览 center − 0.09 一致）。 */
    private static Vec3 base(BlockPos pos) {
        return new Vec3(pos.getX() + 0.5d, pos.getY(), pos.getZ() + 0.5d);
    }

    /** 核心顶盘（方块底 +1.0）。 */
    private static Vec3 corePoint(Vec3 base) {
        return base.add(0d, 1.0d, 0d);
    }

    /** 聚核点：顶盘上方 0.35 格。 */
    private static Vec3 nebula(Vec3 base) {
        return base.add(0d, 1.35d, 0d);
    }

    private static Vec3 stabilizerTop(Vec3 base, int slot, RitualStabilizerKind kind) {
        int[] at = RitualLayout.STABILIZER_SLOTS.get(slot);
        return new Vec3(base.x + at[0], base.y + kind.body()[4] / 16d, base.z + at[1]);
    }

    private static boolean occupied(int[] summary, int slot) {
        int ordinal = summary[slot];
        return ordinal >= 0 && ordinal < KINDS.length;
    }

    private static boolean isMatched(int mask, int slot) {
        return (mask >>> slot & 1) != 0;
    }

    /** 各槽位首发 tick（同预览）：对口 6–15，不对口 10–23，错开不齐射。 */
    private static int firstLaunch(int slot, boolean matched) {
        return matched ? 6 + (slot * 3) % 10 : 10 + (slot * 5) % 14;
    }

    /** first + k·interval（k ≥ 0）落在 [lo, hi] 的个数。 */
    private static int launchesIn(int first, int interval, int lo, int hi) {
        if (hi < first || hi < lo) return 0;
        int kLo = Math.max(0, ceilDiv(lo - first, interval));
        int kHi = Math.floorDiv(hi - first, interval);
        return Math.max(0, kHi - kLo + 1);
    }

    private static boolean launchAt(int first, int interval, int tick) {
        return tick >= first && (tick - first) % interval == 0;
    }

    private static int ceilDiv(int a, int b) {
        return -Math.floorDiv(-a, b);
    }

    /** 星流路径：水平半径向核心收拢、同向旋 0.9 rad，中段抬高 lift 格；smoothstep 缓动（同预览）。 */
    private static Vec3 streamPoint(Vec3 top, Vec3 target, double s, double lift) {
        double e = s * s * (3d - 2d * s);
        double dx = top.x - target.x;
        double dz = top.z - target.z;
        double radius = Math.sqrt(dx * dx + dz * dz) * (1d - e);
        double angle = Math.atan2(dz, dx) + 0.9d * e;
        double y = top.y + (target.y - top.y) * e + lift * Math.sin(Math.PI * s);
        return new Vec3(target.x + radius * Math.cos(angle), y, target.z + radius * Math.sin(angle));
    }

    /** 供能旋臂：半径收拢、旋入 0.6 rad、高度汇到核心（同预览）。 */
    private static Vec3 channelPoint(Vec3 core, double angle0, double r0, double y0, double s) {
        double e = s * s * (3d - 2d * s);
        double radius = r0 * (1d - e);
        double angle = angle0 + 0.6d * e;
        return new Vec3(core.x + radius * Math.cos(angle), core.y + y0 * (1d - e), core.z + radius * Math.sin(angle));
    }

    /** 确定性散列 → [0,1)（同预览）。 */
    private static double hash01(int i, int salt) {
        int h = i * 0x9E3779B1 + salt * 0x85EBCA6B;
        h ^= h >>> 16;
        h *= 0x7FEB352D;
        h ^= h >>> 15;
        h *= 0x846CA68B;
        h ^= h >>> 16;
        return (h >>> 8) / (double) (1 << 24);
    }

    private static double jit(double scale) {
        return (RANDOM.nextDouble() - 0.5d) * 2d * scale;
    }

    /** 一颗加色光尘（size 为半边长，格）；返回 SPELL 闸门是否放行。 */
    private static boolean glow(ClientLevel level, int variant, int rgb, float size, int life, float drag, float gravity,
                                int flags, double x, double y, double z, double vx, double vy, double vz) {
        var options = AkaishiMagicParticles.glowOptions(variant, rgb, size, life, drag, gravity, flags);
        if (glowProvider == null) return AkaishiMagicParticles.glow(level, options, x, y, z, vx, vy, vz);
        if (!options.type().allowLocal(level, x, y, z)) return false;
        // Own these particular particles so they follow the same stage as the rest of the rite on a live shader toggle.
        Particle particle = glowProvider.createParticle(options, level, x, y, z, vx, vy, vz);
        if (particle != null) GLOW.add(particle);
        return true;
    }

    /** 加色下颜色会被提亮：按 k 向黑压暗。 */
    private static int glowRgb(int rgb, float k) {
        return VisualColor.mix(0x000000, rgb, k);
    }
}
