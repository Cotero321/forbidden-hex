package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.item.AkaishiCodexItems;
import com.example.akaishi.forbidden.menu.AkaishiCodexMenu;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldNav.Level;
import com.ssakuracotero.umbralib.api.client.VisualConfig;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import net.minecraftforge.common.MinecraftForge;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 开发期实机复核：手持秘典翻开 / 滚轮与方向键翻页 / 合上 / 换栏 / 自动合上 / 潜行开界面。
 *
 * <p>只在 {@code -PcodexHeldReview}（系统属性 {@code forbidden_hex.codexHeldReview=true}）且当前世界是隔离存档
 * {@code build/codex-held-run/saves/codex_held_world} 时运行；其他任何世界都不动。输入走真实链路：
 * 右键 / 方向键 / 数字键用 {@link KeyMapping#click} 交给原版 {@code handleKeybinds} 消费，
 * 滚轮直接调原版 {@code MouseHandler#onScroll}（含原版累计、Forge 钩子与换栏）。每步结束断言书的状态、
 * 快捷栏位置与翻页 / 合书音效计数，左上角显示当前步骤，日志打 {@code CODEX_HELD_*} 标记，跑完自行退出。
 */
@Mod.EventBusSubscriber(modid = AkaishiForbiddenMod.MOD_ID, value = Dist.CLIENT)
public final class CodexHeldClientReview {

    private static final Logger LOGGER = LoggerFactory.getLogger("ForbiddenHex/CodexHeldReview");
    private static final boolean ENABLED = Boolean.getBoolean("forbidden_hex.codexHeldReview");
    private static final boolean HOST = Boolean.getBoolean("forbidden_hex.codexHostReview");
    private static final boolean OBSERVER = Boolean.getBoolean("forbidden_hex.codexObserverReview");
    private static boolean observerSawReading;
    private static boolean observerSawTurn;
    private static int observerTicks;
    private static final Path WORLD = Path.of("build", "codex-held-run", "saves", "codex_held_world");
    /**
     * 新开存档复核（{@code -PcodexHeldFresh}）：启动后停在标题画面时，由这里用原版流程新建 {@value #FRESH_ID}
     * （创造、和平、默认世界类型、随机种子），进世界后跑同一套步骤。旧的同名存档由外部脚本先移到存档目录外归档
     */
    private static final boolean FRESH = Boolean.getBoolean("forbidden_hex.codexHeldFresh");
    private static final String FRESH_ID = "codex_held_fresh";
    private static final Path FRESH_WORLD = Path.of("build", "codex-held-run", "saves", FRESH_ID);
    private static boolean freshRequested;
    /** 进世界后先等这么久：给外部脚本启动录像、给区块与背包同步留时间 */
    private static final int LEAD_IN = 200;
    private static final ResourceLocation PAGE_TURN = SoundEvents.BOOK_PAGE_TURN.getLocation();
    private static final ResourceLocation BOOK_PUT = SoundEvents.BOOK_PUT.getLocation();

    @FunctionalInterface
    private interface Act {
        void run(Minecraft mc, int t);
    }

    /** 返回 null = 通过，否则为失败原因 */
    @FunctionalInterface
    private interface Check {
        String run(Minecraft mc);
    }

    private record Step(String label, int ticks, Act act, Check check) {
    }

    private static final List<Step> STEPS = new ArrayList<>();
    private static final List<String> FAILURES = new ArrayList<>();

    private static Method onScroll;
    private static MinecraftServer owner;
    private static Boolean originalPause;
    /** -1 未开始；进世界后从 0 计 */
    private static int tick = -1;
    private static int step;
    private static int stepTick;
    private static boolean finished;
    private static int pageTurns;
    private static int bookPuts;
    private static int pass;
    private static int fail;
    private static int baseNext;
    private static int basePrev;
    private static int baseTurns;
    private static int basePuts;
    private static int baseMoves;
    private static int baseRefusals;
    /** 低头左键前准星对着的方块与其状态（断言没被挖掉） */
    private static BlockPos target;
    private static BlockState targetState;

    private CodexHeldClientReview() {
    }

    // ===== 输入（真实链路） =====

    /** 左键走原版 handleKeybinds → startAttack → Forge 点击钩子 */
    private static void attack(Minecraft mc) {
        KeyMapping.click(mc.options.keyAttack.getKey());
    }

    /** 直接设俯仰（连同上一帧值，免得插值） */
    private static void pitch(Minecraft mc, float degrees) {
        mc.player.setXRot(degrees);
        mc.player.xRotO = degrees;
    }

    private static void aim(Minecraft mc) {
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            target = hit.getBlockPos();
            targetState = mc.level.getBlockState(target);
        } else {
            target = null;
        }
    }

    /** 截图到运行目录 screenshots/（取上一帧画面） */
    /** 待截的图名：下一帧画 HUD 之前截（见 {@link #onRenderGuiPre}），图里只有世界与手持的书 */
    private static String pendingShot;

    private static void shot(Minecraft mc, String name) {
        if (pendingShot != null) {
            LOGGER.warn("CODEX_HELD_SHOT_DROPPED {} (replaced by {})", pendingShot, name);
        }
        pendingShot = name;
    }

    /**
     * 世界与第一人称手持已画完、HUD 与复核文字还没画：此刻截主画面，状态文字和快捷栏不挡书。LOWEST：排在矢量叠字
     * （{@link CodexHeldVectorText}，HIGH）之后，截到的画面含矢量字；{@code vector=} 是本帧实际叠上的字数
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        if (!(ENABLED || OBSERVER) || pendingShot == null) {
            return;
        }
        if ("codex_closed_inventory".equals(pendingShot)) {
            return;
        }
        captureShot();
    }

    @SubscribeEvent
    public static void onInventoryRendered(ScreenEvent.Render.Post event) {
        if (ENABLED && event.getScreen() instanceof AbstractContainerScreen<?>
                && "codex_closed_inventory".equals(pendingShot)) {
            event.getGuiGraphics().flush();
            captureShot();
        }
    }

    private static void captureShot() {
        String name = pendingShot;
        pendingShot = null;
        Minecraft mc = Minecraft.getInstance();
        int vector = CodexHeldVectorText.lastDrawn();
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(),
                message -> LOGGER.info("CODEX_HELD_SHOT {} vector={} fps=[{}] {}", name, vector, mc.fpsString,
                        message.getString()));
    }

    private static String nav(Level level, int volume, int entry) {
        CodexHeldNav.View v = CodexHeldBook.view();
        return all(expect(v.level() == level, "层级应为 " + level + "，实际 " + v.level()),
                expect(v.volume() == volume, "册应为 " + (volume + 1) + "，实际 " + (v.volume() + 1)),
                expect(entry < 0 || v.entry() == entry, "篇应为 " + (entry + 1) + "，实际 " + (v.entry() + 1)));
    }

    private static String counts(int moves, int refusals) {
        int dm = CodexHeldBook.moves() - baseMoves;
        int dr = CodexHeldBook.refusals() - baseRefusals;
        return all(expect(dm == moves, "选框移动应 +" + moves + "，实际 +" + dm),
                expect(dr == refusals, "拒绝应 +" + refusals + "，实际 +" + dr));
    }

    private static void use(Minecraft mc) {
        KeyMapping.click(mc.options.keyUse.getKey());
    }

    private static void hotbar(Minecraft mc, int slot) {
        KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
    }

    private static void key(KeyMapping mapping) {
        KeyMapping.click(mapping.getKey());
    }

    private static void swipe(double dx, double dy) {
        int button = GLFW.GLFW_MOUSE_BUTTON_RIGHT;
        boolean pressed = MinecraftForge.EVENT_BUS.post(new InputEvent.MouseButton.Pre(button, GLFW.GLFW_PRESS, 0));
        boolean captured = CodexHeldBook.captureSwipe(dx, dy);
        boolean released = MinecraftForge.EVENT_BUS.post(new InputEvent.MouseButton.Pre(button, GLFW.GLFW_RELEASE, 0));
        if (!pressed || !captured || !released) {
            throw new IllegalStateException("秘典未接管完整的鼠标手势");
        }
    }

    private static void turningShot(Minecraft mc, String name) {
        if (!CodexHeldBookRenderer.lastTurningSheet()) {
            throw new IllegalStateException("翻页纸两段未进入实际绘制：" + name);
        }
        shot(mc, name);
    }

    private static int rewindFrom;

    /** 走原版 onScroll：灵敏度、细粒度累计、Forge 钩子、观察者处理与换栏全部照原样 */
    private static void scroll(Minecraft mc, double y) {
        try {
            if (onScroll == null) {
                onScroll = ObfuscationReflectionHelper.findMethod(MouseHandler.class, "m_91526_",
                        long.class, double.class, double.class);
            }
            onScroll.invoke(mc.mouseHandler, mc.getWindow().getWindow(), 0.0, y);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("调用 MouseHandler#onScroll 失败", e);
        }
    }

    // ===== 断言辅助 =====

    private static int slot(Minecraft mc) {
        return mc.player.getInventory().selected;
    }

    /** 复核前 forceVanillaRendering 的原值；首次切换时记下，{@link #restore} 还原（配置会自动存盘） */
    private static Boolean originalForceVanilla;

    /** 运行时切 UmbralLib 的 forceVanillaRendering；VectorText 每帧读这个开关 */
    private static void forceVanilla(boolean on) {
        if (!VisualConfig.SPEC.isLoaded()) {
            LOGGER.warn("CODEX_HELD_FORCE_VANILLA skipped: umbralib-client config not loaded");
            return;
        }
        if (originalForceVanilla == null) {
            originalForceVanilla = VisualConfig.FORCE_VANILLA_RENDERING.get();
        }
        VisualConfig.FORCE_VANILLA_RENDERING.set(on);
        LOGGER.info("CODEX_HELD_FORCE_VANILLA {} (original {})", on, originalForceVanilla);
    }

    private static String expect(boolean ok, String what) {
        return ok ? null : what;
    }

    /** 依次检查，返回第一条失败 */
    private static String all(String... results) {
        for (String r : results) {
            if (r != null) {
                return r;
            }
        }
        return null;
    }

    private static String state(Minecraft mc, String phase, int slot, int next, int prev, int turns, int puts) {
        int dn = CodexHeldBook.flipsNext() - baseNext;
        int dp = CodexHeldBook.flipsPrev() - basePrev;
        return all(
                expect(CodexHeldBook.phaseName().equals(phase), "状态应为 " + phase + "，实际 " + CodexHeldBook.phaseName()),
                expect(slot(mc) == slot, "快捷栏应在第 " + (slot + 1) + " 格，实际第 " + (slot(mc) + 1) + " 格"),
                expect(dn == next, "下一页应 +" + next + "，实际 +" + dn),
                expect(dp == prev, "上一页应 +" + prev + "，实际 +" + dp),
                expect(pageTurns - baseTurns == turns, "翻页声应 +" + turns + "，实际 +" + (pageTurns - baseTurns)),
                expect(bookPuts - basePuts == puts, "合书声应 +" + puts + "，实际 +" + (bookPuts - basePuts)));
    }

    // ===== 步骤表（每步第 0 tick 起每 tick 调 act，最后一 tick 断言；计数按本步增量） =====

    private static void add(String label, int ticks, Act act, Check check) {
        STEPS.add(new Step(label, ticks, act, check));
    }

    private static void at(int t, int when, Runnable r) {
        if (t == when) {
            r.run();
        }
    }

    static {
        add("合上时使用立体物品模型，检查手持和物品栏", 36, (mc, t) -> {
            at(t, 0, () -> hotbar(mc, 0));
            at(t, 5, () -> shot(mc, "codex_closed_first_person"));
            at(t, 7, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
            at(t, 13, () -> shot(mc, "codex_closed_third_person"));
            at(t, 16, () -> mc.options.setCameraType(CameraType.FIRST_PERSON));
            at(t, 19, () -> mc.setScreen(new InventoryScreen(mc.player)));
            at(t, 25, () -> shot(mc, "codex_closed_inventory"));
            at(t, 30, () -> mc.setScreen(null));
        }, mc -> all(expect(CodexHeldBook.isCodex(mc.player.getMainHandItem()), "主手不是秘典"),
                        expect(mc.getItemRenderer().getModel(mc.player.getMainHandItem(), mc.level, mc.player, 0)
                                .isGui3d(), "合上的秘典未加载立体模型"),
                        state(mc, "CLOSED", 0, 0, 0, 0, 0)));
        add("右键 → 翻开，停在册目录第 1 册", 30, (mc, t) -> at(t, 0, () -> use(mc)),
                mc -> all(state(mc, "OPEN", 0, 0, 0, 1, 0), nav(Level.VOLUMES, 0, -1), counts(0, 0)));
        add("向下滚 1 格 → 选框移到第 2 册（不翻页），快捷栏不动", 20, (mc, t) -> at(t, 0, () -> scroll(mc, -1)),
                mc -> all(state(mc, "OPEN", 0, 0, 0, 1, 0), nav(Level.VOLUMES, 1, -1), counts(1, 0)));
        add("向上滚 1 格 → 回第 1 册", 20, (mc, t) -> at(t, 0, () -> scroll(mc, 1)),
                mc -> all(state(mc, "OPEN", 0, 0, 0, 1, 0), nav(Level.VOLUMES, 0, -1), counts(1, 0)));
        add("细粒度：连滚 3 次 0.4 → 恰好移 1 行", 20, (mc, t) -> {
            at(t, 0, () -> scroll(mc, -0.4));
            at(t, 2, () -> scroll(mc, -0.4));
            at(t, 4, () -> scroll(mc, -0.4));
        }, mc -> all(state(mc, "OPEN", 0, 0, 0, 1, 0), nav(Level.VOLUMES, 1, -1), counts(1, 0)));
        add("下方向键 2 次 → 第 4 册", 20, (mc, t) -> {
            at(t, 0, () -> key(CodexBookKeys.DOWN));
            at(t, 2, () -> key(CodexBookKeys.DOWN));
        }, mc -> all(state(mc, "OPEN", 0, 0, 0, 2, 0), nav(Level.VOLUMES, 3, -1), counts(2, 0)));
        add("上方向键 → 第 3 册", 20, (mc, t) -> at(t, 0, () -> key(CodexBookKeys.UP)),
                mc -> all(state(mc, "OPEN", 0, 0, 0, 1, 0), nav(Level.VOLUMES, 2, -1), counts(1, 0)));
        add("左键 → 翻进第 3 册篇目录；翻页途中连滚 2 格只补 1 行", 40, (mc, t) -> {
            at(t, 0, () -> attack(mc));
            at(t, 3, () -> scroll(mc, -1));
            at(t, 6, () -> scroll(mc, -1));
        }, mc -> all(state(mc, "OPEN", 0, 1, 0, 2, 0), nav(Level.ENTRIES, 2, 1), counts(1, 0)));
        add("向下滚 → 第 3 篇（领悟不足）", 20, (mc, t) -> at(t, 0, () -> scroll(mc, -1)),
                mc -> all(state(mc, "OPEN", 0, 0, 0, 1, 0), nav(Level.ENTRIES, 2, 2), counts(1, 0)));
        add("左键 → 翻进正文", 30, (mc, t) -> at(t, 0, () -> attack(mc)),
                mc -> all(state(mc, "OPEN", 0, 1, 0, 1, 0), nav(Level.BODY, 2, 2), counts(0, 0)));
        add("右方向键翻完正文 → 回到册目录（第 3 册仍选中）", 180, (mc, t) -> {
            if (t % 20 == 0 && CodexHeldBook.view().level() == Level.BODY) {
                key(CodexBookKeys.NEXT);
            }
        }, mc -> {
            int dn = CodexHeldBook.flipsNext() - baseNext;
            LOGGER.info("CODEX_HELD_BODY_FLIPS {}", dn);
            return all(expect(CodexHeldBook.phaseName().equals("OPEN"), "书应仍翻开"),
                    expect(slot(mc) == 0, "快捷栏动了"), expect(dn >= 1 && dn <= 8, "往后翻次数异常：" + dn),
                    expect(CodexHeldBook.flipsPrev() == basePrev, "不应往前翻"), nav(Level.VOLUMES, 2, 2),
                    counts(0, 0));
        });
        add("左键进篇目录（保留第 3 篇），向下滚 2 格 → 第 5 篇（未解锁）", 40, (mc, t) -> {
            at(t, 0, () -> attack(mc));
            at(t, 25, () -> scroll(mc, -1));
            at(t, 28, () -> scroll(mc, -1));
        }, mc -> all(state(mc, "OPEN", 0, 1, 0, 3, 0), nav(Level.ENTRIES, 2, 4), counts(2, 0)));
        add("左键未解锁篇 → 书一抖、低沉纸声，不进入", 20, (mc, t) -> at(t, 0, () -> attack(mc)),
                mc -> all(state(mc, "OPEN", 0, 0, 0, 0, 1), nav(Level.ENTRIES, 2, 4), counts(0, 1)));
        add("向下滚到隐藏篇，左键 → 同样拒绝", 25, (mc, t) -> {
            at(t, 0, () -> scroll(mc, -1));
            at(t, 5, () -> attack(mc));
        }, mc -> all(state(mc, "OPEN", 0, 0, 0, 1, 1), nav(Level.ENTRIES, 2, 5), counts(1, 1)));
        add("潜行 + 左键 → 回册目录", 30, (mc, t) -> {
            at(t, 0, () -> KeyMapping.set(mc.options.keyShift.getKey(), true));
            at(t, 5, () -> attack(mc));
            at(t, 12, () -> KeyMapping.set(mc.options.keyShift.getKey(), false));
        }, mc -> all(state(mc, "OPEN", 0, 0, 1, 1, 0), nav(Level.VOLUMES, 2, 5), counts(0, 0)));
        add("册目录里潜行 + 左键、左方向键 → 不动", 30, (mc, t) -> {
            at(t, 0, () -> KeyMapping.set(mc.options.keyShift.getKey(), true));
            at(t, 5, () -> attack(mc));
            at(t, 10, () -> KeyMapping.set(mc.options.keyShift.getKey(), false));
            at(t, 15, () -> key(CodexBookKeys.PREV));
        }, mc -> all(state(mc, "OPEN", 0, 0, 0, 0, 0), nav(Level.VOLUMES, 2, 5), counts(0, 0)));
        // —— 视角曲线 ——
        add("抬头 12° → 书不画字", 15, (mc, t) -> at(t, 0, () -> pitch(mc, -12)),
                mc -> expect(!CodexHeldBookRenderer.lastText(), "抬头时不应画字"));
        add("平视 → 书放低，可见页仍画字", 15, (mc, t) -> {
            at(t, 0, () -> pitch(mc, 0));
            at(t, 10, () -> shot(mc, "codex_level_text"));
        }, mc -> all(expect(CodexHeldBookRenderer.lastText(), "平视可见页应画字"),
                        expect(CodexHeldBookRenderer.lastRise() < 0.01f, "平视抬书进度应为 0，实际 "
                                + CodexHeldBookRenderer.lastRise())));
        add("低头 20° → 书半抬（进度约 0.5），仍画字", 15, (mc, t) -> {
            at(t, 0, () -> pitch(mc, 20));
            at(t, 10, () -> shot(mc, "codex_support_half_raised"));
        },
                mc -> all(expect(CodexHeldBookRenderer.lastText(), "半抬可见页应画字"),
                        expect(CodexHeldBookRenderer.lastRise() > 0.3f && CodexHeldBookRenderer.lastRise() < 0.7f,
                                "抬书进度应约 0.5，实际 " + CodexHeldBookRenderer.lastRise())));
        add("低头 40° → 阅读位，画字；截图册目录", 25, (mc, t) -> {
            at(t, 0, () -> pitch(mc, 40));
            at(t, 15, () -> shot(mc, "codex_volumes"));
        }, mc -> all(expect(CodexHeldBookRenderer.lastText(), "阅读位应画字"),
                expect(CodexHeldBookRenderer.lastRise() > 0.99f, "阅读位抬书进度应为 1，实际 "
                        + CodexHeldBookRenderer.lastRise())));
        add("抬到 10° 仍显示文字，第三人称可看持书动作", 42, (mc, t) -> {
            at(t, 0, () -> pitch(mc, 10));
            at(t, 7, () -> {
                if (!CodexHeldBookRenderer.lastText()) {
                    throw new IllegalStateException("抬头后可见书页没有字迹");
                }
                shot(mc, "codex_look_up_text");
            });
            at(t, 10, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
            at(t, 18, () -> shot(mc, "codex_third_front"));
            at(t, 22, () -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
            at(t, 30, () -> shot(mc, "codex_third_back"));
            at(t, 34, () -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                pitch(mc, 40);
            });
        }, mc -> expect(CodexHeldBookRenderer.lastText(), "恢复第一人称后应显示书页字迹"));
        add("低头 40° 左键对着地面 → 不挖方块，翻进篇目录；截图隐藏篇线索", 35, (mc, t) -> {
            at(t, 0, () -> aim(mc));
            at(t, 2, () -> attack(mc));
            at(t, 30, () -> shot(mc, "codex_entries_hidden"));
        }, mc -> all(expect(target != null, "低头 40° 准星没对着方块"),
                target == null ? null : expect(mc.level.getBlockState(target) == targetState, "方块被挖了"),
                state(mc, "OPEN", 0, 1, 0, 1, 0), nav(Level.ENTRIES, 2, 5), counts(0, 0)));
        add("向上滚 2 格 → 将解锁篇；截图提示", 20, (mc, t) -> {
            at(t, 0, () -> scroll(mc, 1));
            at(t, 3, () -> scroll(mc, 1));
            at(t, 15, () -> shot(mc, "codex_entries_near"));
        }, mc -> all(state(mc, "OPEN", 0, 0, 0, 2, 0), nav(Level.ENTRIES, 2, 3), counts(2, 0)));
        add("向上滚 → 领悟不足篇，左键进正文；截图字号 0.60 / 0.55", 40, (mc, t) -> {
            at(t, 0, () -> scroll(mc, 1));
            at(t, 3, () -> attack(mc));
            at(t, 25, () -> shot(mc, "codex_body_partial_0.60"));
            at(t, 26, () -> CodexHeldPages.reviewBodyScale(0.55f));
            at(t, 31, () -> shot(mc, "codex_body_partial_0.55"));
            at(t, 34, () -> CodexHeldPages.reviewBodyScale(0.6f));
        }, mc -> all(state(mc, "OPEN", 0, 1, 0, 2, 0), nav(Level.BODY, 2, 2), counts(1, 0)));
        add("潜行左键回篇目录，上滚 2 格到第 1 篇，左键进正文；截图字号 0.60 / 0.55", 70, (mc, t) -> {
            at(t, 0, () -> KeyMapping.set(mc.options.keyShift.getKey(), true));
            at(t, 3, () -> attack(mc));
            at(t, 8, () -> KeyMapping.set(mc.options.keyShift.getKey(), false));
            at(t, 25, () -> scroll(mc, 1));
            at(t, 28, () -> scroll(mc, 1));
            at(t, 31, () -> attack(mc));
            at(t, 55, () -> shot(mc, "codex_body_known_0.60"));
            at(t, 56, () -> CodexHeldPages.reviewBodyScale(0.55f));
            at(t, 61, () -> shot(mc, "codex_body_known_0.55"));
            at(t, 64, () -> CodexHeldPages.reviewBodyScale(0.6f));
        }, mc -> all(state(mc, "OPEN", 0, 1, 1, 4, 0), nav(Level.BODY, 2, 0), counts(2, 0)));
        // —— 强制原版渲染开关：开 → 矢量字停画、书页退回原版字形；关 → 矢量字恢复（每帧读开关，不需重载） ——
        add("强制原版渲染开 → 矢量字停画，书页仍画原版字；截图", 30, (mc, t) -> {
            at(t, 0, () -> forceVanilla(true));
            at(t, 20, () -> shot(mc, "codex_body_known_force_vanilla"));
        }, mc -> all(state(mc, "OPEN", 0, 0, 0, 0, 0), nav(Level.BODY, 2, 0),
                expect(CodexHeldVectorText.lastDrawn() == 0, "强制原版时不应叠矢量字，实际 "
                        + CodexHeldVectorText.lastDrawn()),
                expect(CodexHeldBookRenderer.lastText(), "强制原版时书页应改用原版字形")));
        add("强制原版渲染关 → 矢量字恢复；截图", 30, (mc, t) -> {
            at(t, 0, () -> forceVanilla(false));
            at(t, 20, () -> shot(mc, "codex_body_known_vector_restored"));
        }, mc -> all(state(mc, "OPEN", 0, 0, 0, 0, 0), nav(Level.BODY, 2, 0),
                expect(CodexHeldVectorText.lastDrawn() > 0, "关掉强制原版后矢量字应恢复，实际 "
                        + CodexHeldVectorText.lastDrawn())));
        add("抬头 12°，右键 → 合上（合书声 1 次）", 30, (mc, t) -> {
            at(t, 0, () -> pitch(mc, -12));
            at(t, 3, () -> use(mc));
        }, mc -> state(mc, "CLOSED", 0, 0, 0, 0, 1));
        // —— 换栏 / 副手 / 界面（沿用） ——
        add("合着时向下滚 → 照常换到第 2 格", 20, (mc, t) -> at(t, 0, () -> scroll(mc, -1)),
                mc -> state(mc, "CLOSED", 1, 0, 0, 0, 0));
        add("数字键 1 → 回第 1 格", 15, (mc, t) -> at(t, 0, () -> hotbar(mc, 0)),
                mc -> state(mc, "CLOSED", 0, 0, 0, 0, 0));
        add("右键 → 再翻开，仍停在第 1 篇正文", 30, (mc, t) -> at(t, 0, () -> use(mc)),
                mc -> all(state(mc, "OPEN", 0, 0, 0, 1, 0), nav(Level.BODY, 2, 0)));
        add("翻开时按数字键 2 → 换栏并立即自动合上（不播合书声）", 20, (mc, t) -> at(t, 0, () -> hotbar(mc, 1)),
                mc -> state(mc, "CLOSED", 1, 0, 0, 0, 0));
        add("回第 1 格并翻开", 35, (mc, t) -> {
            at(t, 0, () -> hotbar(mc, 0));
            at(t, 5, () -> use(mc));
        }, mc -> state(mc, "OPEN", 0, 0, 0, 1, 0));
        add("右键合上，合书途中向下滚 → 不拦截，照常换栏，书随即收起", 30, (mc, t) -> {
            at(t, 0, () -> use(mc));
            at(t, 4, () -> scroll(mc, -1));
        }, mc -> state(mc, "CLOSED", 1, 0, 0, 0, 1));
        add("副手：回第 1 格，F 键把秘典换到副手，右键翻开", 40, (mc, t) -> {
            at(t, 0, () -> hotbar(mc, 0));
            at(t, 5, () -> key(mc.options.keySwapOffhand));
            at(t, 15, () -> use(mc));
            at(t, 17, () -> pitch(mc, 40));
            at(t, 23, () -> shot(mc, "codex_support_offhand_opening"));
            at(t, 37, () -> shot(mc, "codex_support_offhand_open"));
            at(t, 39, () -> pitch(mc, -12));
        }, mc -> all(expect(CodexHeldBook.isCodex(mc.player.getOffhandItem()), "副手不是秘典"),
                state(mc, "OPEN", 0, 0, 0, 1, 0)));
        add("副手翻开时向下滚 → 正文往后翻，快捷栏不动", 30, (mc, t) -> at(t, 0, () -> scroll(mc, -1)),
                mc -> state(mc, "OPEN", 0, 1, 0, 1, 0));
        add("F 键换回主手（书仍在手上，保持翻开），右键合上", 40, (mc, t) -> {
            at(t, 0, () -> key(mc.options.keySwapOffhand));
            at(t, 10, () -> use(mc));
        }, mc -> all(expect(CodexHeldBook.isCodex(mc.player.getMainHandItem()), "秘典没回到主手"),
                state(mc, "CLOSED", 0, 0, 0, 0, 1)));
        add("潜行 + 右键 → 打开秘典界面，书不翻开", 50, (mc, t) -> {
            at(t, 0, () -> KeyMapping.set(mc.options.keyShift.getKey(), true));
            at(t, 12, () -> use(mc));
            at(t, 30, () -> KeyMapping.set(mc.options.keyShift.getKey(), false));
        }, mc -> all(expect(mc.player.containerMenu instanceof AkaishiCodexMenu,
                        "未打开秘典界面（containerMenu=" + mc.player.containerMenu.getClass().getSimpleName() + "）"),
                state(mc, "CLOSED", 0, 0, 0, 0, 0)));
        add("关闭秘典界面", 20, (mc, t) -> at(t, 0, () -> {
            KeyMapping.set(mc.options.keyShift.getKey(), false);
            mc.player.closeContainer();
        }), mc -> all(expect(mc.screen == null, "界面没关掉"), state(mc, "CLOSED", 0, 0, 0, 0, 0)));
        add("按住右键向左拖 → 下一页；拍起页、半翻、落页", 48, (mc, t) -> {
            at(t, 0, () -> pitch(mc, 40));
            at(t, 2, () -> use(mc));
            at(t, 25, () -> swipe(-40, 3));
            at(t, 26, () -> turningShot(mc, "codex_turn_forward_start"));
            at(t, 32, () -> turningShot(mc, "codex_turn_forward_middle"));
            at(t, 37, () -> turningShot(mc, "codex_turn_forward_land"));
        }, mc -> all(state(mc, "OPEN", 0, 1, 0, 2, 0), nav(Level.ENTRIES, 2, 0),
                expect(!CodexHeldBookRenderer.lastTurningSheet(), "静止之后仍显示翻页纸")));
        add("按住右键向右拖 → 上一页；拍反向起页、半翻、落页", 24, (mc, t) -> {
            at(t, 0, () -> swipe(40, 3));
            at(t, 1, () -> turningShot(mc, "codex_turn_backward_start"));
            at(t, 7, () -> turningShot(mc, "codex_turn_backward_middle"));
            at(t, 13, () -> turningShot(mc, "codex_turn_backward_land"));
        }, mc -> all(state(mc, "OPEN", 0, 0, 1, 1, 0), nav(Level.VOLUMES, 2, 0)));
        add("Home 从正文直接回册目录，保留册与篇的选中项", 65, (mc, t) -> {
            at(t, 0, () -> key(CodexBookKeys.NEXT));
            at(t, 15, () -> key(CodexBookKeys.NEXT));
            at(t, 35, () -> key(CodexBookKeys.CONTENTS));
        }, mc -> all(state(mc, "OPEN", 0, 2, 1, 3, 0), nav(Level.VOLUMES, 2, 0)));
        add("阅读位右键短按 → 只合书一次", 25, (mc, t) -> {
            at(t, 0, () -> swipe(2, 1));
            at(t, 7, () -> shot(mc, "codex_support_closing"));
        },
                mc -> state(mc, "CLOSED", 0, 0, 0, 0, 1));
        add("打开第二篇，翻到正文后面的跨页（如有）", 90, (mc, t) -> {
            at(t, 0, () -> use(mc));
            at(t, 20, () -> key(CodexBookKeys.NEXT));
            at(t, 37, () -> key(CodexBookKeys.DOWN));
            at(t, 43, () -> key(CodexBookKeys.NEXT));
            if (t == 60 || t == 75) {
                CodexHeldNav.View v = CodexHeldBook.view();
                if (v.level() == Level.BODY && v.page() + 1 < CodexHeldPages.bodySpreads(v)) {
                    key(CodexBookKeys.NEXT);
                }
            }
        }, mc -> {
            rewindFrom = CodexHeldBook.view().page();
            return all(nav(Level.BODY, 2, 1), state(mc, "OPEN", 0, 2 + rewindFrom, 0, 4 + rewindFrom, 0));
        });
        add("Home 逐张快翻回册目录，每次只翻一张", 50, (mc, t) -> at(t, 0, () -> key(CodexBookKeys.CONTENTS)),
                mc -> all(state(mc, "OPEN", 0, 0, rewindFrom + 1, rewindFrom + 1, 0),
                        nav(Level.VOLUMES, 2, 1), expect(!CodexHeldBookRenderer.lastTurningSheet(), "翻页纸未收起")));
    }

    // ===== 主循环 =====

    /** 全部步骤跑完后停留这么久再退出（录像里留出总结画面） */
    private static final int EXIT_DELAY = 60;
    private static final List<String> RESULTS = new ArrayList<>();
    private static int exitTicks;
    private static CameraType originalCamera;
    private static String lastFailure;

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (OBSERVER && event.phase == TickEvent.Phase.END) {
            observe(Minecraft.getInstance());
            return;
        }
        if (!ENABLED || event.phase != TickEvent.Phase.END || finished) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.level == null || mc.player == null) {
            if (owner != null) {
                abort(mc, "世界已退出");
            } else if (FRESH && !freshRequested && mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
                createFresh(mc);
            }
            return;
        }
        if (owner == null) {
            if (owned(server) && mc.screen == null && mc.getOverlay() == null) {
                begin(mc, server);
            }
            return;
        }
        if (owner != server) {
            abort(mc, "世界已切换");
            return;
        }
        tick++;
        if (HOST && tick == LEAD_IN && server.getPlayerList().getPlayerByName("CodexObserver") == null) {
            tick--;
            return;
        }
        if (tick < LEAD_IN) {
            return;
        }
        if (step >= STEPS.size()) {
            if (++exitTicks == 1) {
                complete(mc);
            }
            if (exitTicks >= EXIT_DELAY) {
                restore(mc);
                finished = true;
                LOGGER.info("CODEX_HELD_EXIT");
                mc.stop();
            }
            return;
        }
        Step s = STEPS.get(step);
        if (stepTick == 0) {
            baseNext = CodexHeldBook.flipsNext();
            basePrev = CodexHeldBook.flipsPrev();
            baseTurns = pageTurns;
            basePuts = bookPuts;
            baseMoves = CodexHeldBook.moves();
            baseRefusals = CodexHeldBook.refusals();
            LOGGER.info("CODEX_HELD_STEP_BEGIN {} {}", step + 1, s.label());
        }
        String error = null;
        try {
            s.act().run(mc, stepTick);
        } catch (RuntimeException e) {
            error = "操作抛异常：" + e;
            LOGGER.error("CODEX_HELD_STEP_ERROR {}", step + 1, e);
        }
        if (++stepTick < s.ticks() && error == null) {
            return;
        }
        if (error == null) {
            try {
                error = s.check().run(mc);
            } catch (RuntimeException e) {
                error = "断言抛异常：" + e;
            }
        }
        String line = String.format("%02d %s %s%s", step + 1, error == null ? "PASS" : "FAIL", s.label(),
                error == null ? "" : " —— " + error);
        RESULTS.add(line);
        if (error == null) {
            pass++;
            LOGGER.info("CODEX_HELD_STEP {}", line);
        } else {
            fail++;
            lastFailure = line;
            LOGGER.warn("CODEX_HELD_STEP {}", line);
        }
        step++;
        stepTick = 0;
    }

    @SubscribeEvent
    public static void onSound(PlaySoundEvent event) {
        if (!ENABLED || owner == null || event.getSound() == null) {
            return;
        }
        ResourceLocation id = event.getSound().getLocation();
        if (PAGE_TURN.equals(id)) {
            pageTurns++;
        } else if (BOOK_PUT.equals(id)) {
            bookPuts++;
        }
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (!ENABLED || owner == null || mc.player == null) {
            return;
        }
        GuiGraphics g = event.getGuiGraphics();
        String head;
        if (step >= STEPS.size()) {
            head = "秘典手持复核完成：通过 " + pass + " / 失败 " + fail;
        } else if (tick < LEAD_IN) {
            head = "秘典手持复核：准备中 " + ((LEAD_IN - tick) / 20 + 1) + " s";
        } else {
            head = "步骤 " + (step + 1) + "/" + STEPS.size() + "：" + STEPS.get(step).label();
        }
        g.drawString(mc.font, head, 6, 6, 0xFFFFE070, true);
        g.drawString(mc.font, "书 " + CodexHeldBook.phaseName() + " · 快捷栏第 " + (slot(mc) + 1) + " 格 · 下一页 "
                + CodexHeldBook.flipsNext() + " · 上一页 " + CodexHeldBook.flipsPrev() + " · 翻页声 " + pageTurns
                + " · 合书声 " + bookPuts, 6, 18, 0xFFE0E0E0, true);
        CodexHeldNav.View v = CodexHeldBook.view();
        g.drawString(mc.font, "层级 " + v.level() + " · 册 " + (v.volume() + 1) + " · 篇 " + (v.entry() + 1)
                + " · 页 " + (v.page() + 1) + " · 选框移动 " + CodexHeldBook.moves() + " · 拒绝 "
                + CodexHeldBook.refusals(), 6, 54, 0xFFC0D0FF, true);
        g.drawString(mc.font, "通过 " + pass + "  失败 " + fail, 6, 30, fail == 0 ? 0xFF80FF80 : 0xFFFF8080, true);
        if (lastFailure != null) {
            g.drawString(mc.font, lastFailure, 6, 42, 0xFFFF8080, true);
        }
    }

    // ===== 开始 / 收尾 =====

    /** 进世界后一次性准备：客户端选项 + 服务端布置（白天、创造、清背包、秘典放第 1 格、站到地表、略抬头看天） */
    private static void begin(Minecraft mc, MinecraftServer server) {
        owner = server;
        tick = 0;
        originalPause = mc.options.pauseOnLostFocus;
        mc.options.pauseOnLostFocus = false;
        originalCamera = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        mc.getToasts().clear();
        UUID id = mc.player.getUUID();
        server.execute(() -> {
            ServerPlayer sp = server.getPlayerList().getPlayer(id);
            if (sp == null) {
                return;
            }
            ServerLevel level = sp.serverLevel();
            level.setDayTime(6000);
            level.setWeatherParameters(12000, 0, false, false);
            sp.setGameMode(GameType.CREATIVE);
            // 复核存档会复用：先清掉上次留下的效果，再把 SAN 补到有效上限——否则低理智每秒续上「不可名状」，
            // 屏幕上的呓语（……▓▒░……）会混进书页截图
            sp.removeAllEffects();
            var sanity = SanityServices.get();
            float sanBefore = sanity.getSan(sp);
            sanity.setSan(sp, sanity.getEffectiveMax(sp));
            LOGGER.info("CODEX_HELD_SANITY before={} after={} sanc={} effectiveMax={}", sanBefore, sanity.getSan(sp),
                    sanity.getSanc(sp), sanity.getEffectiveMax(sp));
            sp.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 20 * 600, 0, false, false));
            var inv = sp.getInventory();
            inv.clearContent();
            inv.setItem(0, new ItemStack(AkaishiCodexItems.forbiddenCodex.get()));
            inv.setItem(2, new ItemStack(Items.WRITABLE_BOOK));
            inv.selected = 0;
            sp.connection.send(new ClientboundSetCarriedItemPacket(0));
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, sp.blockPosition());
            // 略抬头：准星落在天空，右键不会先点到方块
            sp.teleportTo(level, top.getX() + 0.5, top.getY(), top.getZ() + 0.5, sp.getYRot(), -12.0f);
            sp.inventoryMenu.broadcastChanges();
            if (HOST) {
                try {
                    server.setUsesAuthentication(false);
                    server.getConnection().startTcpServerListener(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), 25594);
                    LOGGER.info("CODEX_REVIEW_LOOPBACK_READY");
                } catch (IOException e) {
                    LOGGER.error("CODEX_REVIEW_LOOPBACK_FAILED", e);
                    mc.execute(mc::stop);
                }
            }
        });
        LOGGER.info("CODEX_HELD_BEGIN steps={} world={}", STEPS.size(),
                server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize());
    }

    @SubscribeEvent
    public static void onServerPlayerTick(TickEvent.PlayerTickEvent event) {
        if (!HOST || owner == null || event.phase != TickEvent.Phase.END
                || !(event.player instanceof ServerPlayer observer) || observer.getServer() != owner
                || !"CodexObserver".equals(observer.getGameProfile().getName()) || observer.isSpectator()) {
            return;
        }
        ServerPlayer reader = observer.server.getPlayerList().getPlayers().stream()
                .filter(p -> p != observer).findFirst().orElse(null);
        if (reader == null) {
            return;
        }
        observer.setGameMode(GameType.SPECTATOR);
        float yaw = reader.getYRot() + 42f;
        float radians = yaw * net.minecraft.util.Mth.DEG_TO_RAD;
        observer.teleportTo(reader.serverLevel(), reader.getX() - 2.3 * Math.sin(radians), reader.getY() + 0.34,
                reader.getZ() + 2.3 * Math.cos(radians), yaw + 180f, 16f);
    }

    private static void observe(Minecraft mc) {
        if (finished || mc.level == null || mc.player == null) {
            return;
        }
        mc.options.pauseOnLostFocus = false;
        observerTicks++;
        for (var reader : mc.level.players()) {
            if (reader == mc.player) {
                continue;
            }
            CodexHeldBook book = CodexHeldBook.visibleBook(reader);
            if (book != null && !observerSawReading && book.openness(0) >= 1f && !book.turning(0)) {
                observerSawReading = true;
                shot(mc, "codex_remote_open");
            }
            if (book != null && !observerSawTurn && book.turning(0) && book.turnProgress(0) >= 0.45f) {
                observerSawTurn = true;
                shot(mc, "codex_remote_turn");
            }
            if (book == null && observerSawReading && observerSawTurn) {
                LOGGER.info("CODEX_REMOTE_COMPLETE reading=true turning=true closed=true");
                finished = true;
                mc.stop();
                return;
            }
        }
        if (observerTicks > 2500) {
            LOGGER.error("CODEX_REMOTE_INCOMPLETE reading={} turning={}", observerSawReading, observerSawTurn);
            finished = true;
            mc.stop();
        }
    }

    private static void complete(Minecraft mc) {
        String head = "CODEX_HELD_COMPLETE pass=" + pass + " fail=" + fail + " total=" + STEPS.size();
        LOGGER.info(head);
        writeResults(mc, head);
    }

    private static void abort(Minecraft mc, String reason) {
        String head = "CODEX_HELD_ABORT " + reason + " step=" + (step + 1) + " pass=" + pass + " fail=" + fail;
        LOGGER.warn(head);
        writeResults(mc, head);
        restore(mc);
        finished = true;
        mc.stop();
    }

    /** 结果另写一份到运行目录，供外部脚本读取（日志之外的第二证据） */
    private static void writeResults(Minecraft mc, String head) {
        List<String> lines = new ArrayList<>();
        lines.add(head);
        lines.addAll(RESULTS);
        try {
            Files.write(mc.gameDirectory.toPath().resolve("codex_held_results.txt"), lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.error("CODEX_HELD_RESULTS_WRITE_FAILED", e);
        }
    }

    private static void restore(Minecraft mc) {
        if (originalPause != null) {
            mc.options.pauseOnLostFocus = originalPause;
            originalPause = null;
        }
        if (originalCamera != null) {
            mc.options.setCameraType(originalCamera);
            originalCamera = null;
        }
        KeyMapping.set(mc.options.keyShift.getKey(), false);
        if (originalForceVanilla != null && VisualConfig.SPEC.isLoaded()) {
            VisualConfig.FORCE_VANILLA_RENDERING.set(originalForceVanilla);
            originalForceVanilla = null;
        }
        owner = null;
    }

    /** 只认隔离存档 build/codex-held-run/saves/codex_held_world */
    private static boolean owned(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().endsWith(FRESH ? FRESH_WORLD : WORLD);
    }

    /** 原版新建世界流程：创造、和平、允许作弊、默认世界类型、随机种子、生成结构、无奖励箱 */
    private static void createFresh(Minecraft mc) {
        freshRequested = true;
        if (mc.getLevelSource().levelExists(FRESH_ID)) {
            LOGGER.warn("CODEX_HELD_ABORT 新存档 {} 已存在，应由外部脚本先归档", FRESH_ID);
            finished = true;
            mc.stop();
            return;
        }
        LevelSettings settings = new LevelSettings(FRESH_ID, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                new GameRules(), WorldDataConfiguration.DEFAULT);
        WorldOptions options = new WorldOptions(WorldOptions.randomSeed(), true, false);
        LOGGER.info("CODEX_HELD_FRESH_CREATE {} seed={}", FRESH_ID, options.seed());
        mc.createWorldOpenFlows().createFreshLevel(FRESH_ID, settings, options, WorldPresets::createNormalWorldDimensions);
    }
}
