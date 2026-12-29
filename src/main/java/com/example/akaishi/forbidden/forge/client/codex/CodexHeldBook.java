package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.forge.client.codex.CodexHeldNav.Outcome;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldNav.Step;
import com.example.akaishi.forbidden.forge.client.codex.CodexHeldNav.View;
import com.example.akaishi.forbidden.item.AkaishiCodexItems;
import com.example.akaishi.forbidden.forge.CodexReadingSync;
import com.example.akaishi.forbidden.forge.CodexResearchSync;
import com.example.akaishi.forbidden.forge.CodexReadingSync.Action;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animatable.instance.SingletonAnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.RenderUtils;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 手持秘典的客户端状态（本地玩家单例）：翻开 / 合上、三级导航，以及驱动 GeckoLib 书模型的动画控制器。
 *
 * <p><b>三态</b>：{@code CLOSED}（交还原版平面物品）→ 右键 → {@code OPEN}（open 播完接 idle 循环）→ 右键 →
 * {@code CLOSING}（close 播完 0.6 s 才回 {@code CLOSED}）。翻页和页面内容共用客户端时钟，
 * 书身仍由独立的 GeckoLib 控制器驱动。
 *
 * <p><b>导航</b>（用户 2026-11-27 定，逻辑见 {@link CodexHeldNav}）：册目录 → 篇目录 → 正文。
 * <ul>
 * <li>滚轮 / 上下方向键：目录里移动选框（不翻页，选框滑过去）；正文里翻页；</li>
 * <li>左键：目录里进入选中项；正文里下一页。潜行左键：回上一级。翻开时左键不挖方块、不攻击、不挥手；</li>
 * <li>左右方向键：正文里翻页；目录里 = 确认 / 返回；</li>
 * <li>右键：合上（物品本身的 use）。</li>
 * </ul>
 * 换级与正文翻页都播翻页动画；未解锁 / 隐藏篇确认时书一抖、低沉的纸声，不进入。
 * 翻页动画进行中的输入只记最近一次，播完立刻接上，不叠加、不打断翻到一半的纸。
 *
 * <p><b>滚轮</b>：只在书翻开且手里拿着秘典时拦截并取消，快捷栏不跟着换栏；合上 / 正在合上时照常换栏。
 * 原版已累计满 1 格才发滚动事件，这里每个事件只看方向。
 *
 * <p><b>自动合上</b>：两只手都不再拿着秘典（换栏、丢出、死亡）或退出世界时立即回 {@code CLOSED}，不播动画。
 * 合上再翻开仍停在原来那一页。
 *
 * <p>旁观仅同步开合与翻页动作。阅读内容及进度仍由本地处理。
 */
public final class CodexHeldBook implements GeoAnimatable {

    static final String CLIP = "animation.forbidden_codex_book.";
    private static final RawAnimation OPEN = RawAnimation.begin().thenPlay(CLIP + "open").thenLoop(CLIP + "idle");
    private static final RawAnimation CLOSE = RawAnimation.begin().thenPlayAndHold(CLIP + "close");
    private static final RawAnimation READ = RawAnimation.begin().thenLoop(CLIP + "idle");
    /** close 时长 0.6 s：播完才交还原版平面物品 */
    private static final int CLOSE_TICKS = CodexReadingSync.CLOSE_TICKS;
    private static final int OPEN_TICKS = CodexReadingSync.OPEN_TICKS;
    private static final int FLIP_TICKS = CodexReadingSync.TURN_TICKS;
    private static final int QUICK_FLIP_TICKS = CodexReadingSync.QUICK_TURN_TICKS;
    /** 选框滑到新行的时长（tick） */
    private static final float SELECT_TICKS = 3f;
    /** 拒绝进入时书一抖：时长（tick）与横向幅度（格） */
    private static final float SHAKE_TICKS = 6f;
    private static final float SHAKE_AMPLITUDE = 0.012f;
    /** 计时封顶，免得溢出 */
    private static final int IDLE = 1000;
    /** 一 tick 里最多处理的选框移动次数（方向键连发） */
    private static final int MAX_MOVES_PER_TICK = 4;
    private static final double SWIPE_THRESHOLD = 26;

    static final CodexHeldBook INSTANCE = new CodexHeldBook();
    private static final Map<Integer, Remote> REMOTE = new HashMap<>();
    private static ClientLevel remoteLevel;

    private record Remote(UUID owner, CodexHeldBook book, long received) {}

    private enum Phase { CLOSED, OPEN, CLOSING }

    /** 输入：选框上 / 下（滚轮、上下键）、右翻 / 左翻（左右键）、确认（左键）/ 返回（潜行左键） */
    private enum Input { UP, DOWN, NEXT, PREV, CONFIRM, BACK, CONTENTS }

    private final AnimatableInstanceCache cache = new SingletonAnimatableInstanceCache(this);
    private Phase phase = Phase.CLOSED;
    private RawAnimation wanted = OPEN;
    /** 下一次控制器求值时强制从头播 {@link #wanted}（同一段连播两次也要重播） */
    private boolean restart;
    private int phaseTicks;
    private boolean idleRequested;
    private int busyTicks;
    /** 翻页动画进行中收到的最近一次输入；null = 无 */
    @Nullable
    private Input pending;
    /** 书此刻摊开的内容，与最近一次翻页前的内容（翻页动画进行中，被翻起的那一面仍显示旧内容） */
    private View view = View.START;
    private View previous = View.START;
    private boolean lastForward = true;
    /** 距最近一次翻页开播的 tick 数 */
    private int flipAge = IDLE;
    private int flipDuration = FLIP_TICKS;
    private boolean returnToContents;
    private boolean awaitingBodyRead;
    /** 选框滑动的起点（行，可带小数）与距滑动开始的 tick 数 */
    private float selectFrom;
    private int selectAge = IDLE;
    /** 距最近一次拒绝进入的 tick 数 */
    private int shakeAge = IDLE;
    /** 本次按下的左键已处理过（按住不放时原版每 tick 再发一次攻击事件，只认第一次） */
    private boolean attackLatched;
    private int swipeButton = -1;
    private double swipeX;
    private double swipeY;
    /** 实际发生的翻页 / 选框移动 / 拒绝次数，只供开发期实机复核读取 */
    private int flipsNext;
    private int flipsPrev;
    private int moves;
    private int refusals;

    private CodexHeldBook() {
    }

    /** 统一注册秘典侧 7 个资源重载监听器（由 ForbiddenClientLifecycle 调用）。 */
    public static void registerReloadListeners(net.minecraftforge.client.event.RegisterClientReloadListenersEvent event) {
        CodexBookSurface.register(event);
        CodexChalkRunes.register(event);
        CodexComposedPages.register(event);
        CodexGuideText.register(event);
        CodexLinkCatalog.register(event);
        CodexPageIcons.register(event);
        CodexSupplementalGlyphs.register(event);
    }

    /** 运行期部分（forge 总线）：tick 推进、滚轮、左键、翻页键（退服复位由 ForbiddenClientLifecycle 统一调度） */
    public static void register(IEventBus forgeBus) {
        forgeBus.addListener(CodexHeldBook::onClientTick);
        forgeBus.addListener(CodexHeldBook::onMouseScroll);
        forgeBus.addListener(CodexHeldBook::onInteraction);
        forgeBus.addListener(CodexHeldBook::onMouseButton);
        forgeBus.addListener(CodexHeldBook::onEntityLeave);
        forgeBus.addListener(CodexHeldIndex::recipesUpdated);
        com.example.akaishi.forbidden.forge.client.projection.ProjectionClient.register(forgeBus);
        CodexProjection.register(forgeBus);
        CodexLinks.register(forgeBus);
        CodexGuideRituals.registerClient();
        CodexReadingSync.registerClient(CodexHeldBook::receivePose);
        CodexResearchSync.registerClient(CodexHeldIndex::accept);
    }

    /** 物品右键（客户端一侧，由 {@code AkaishiCodexItem} 经注入的回调调用）：翻开或合上 */
    public static void toggle(InteractionHand hand) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.isSpectator() || bookHand(player) == null) {
            return;
        }
        if (INSTANCE.phase == Phase.OPEN) {
            INSTANCE.play(Phase.CLOSING, CLOSE);
            CodexReadingSync.send(Action.CLOSE);
            sound(player, SoundEvents.BOOK_PUT, 0.8f, 0.9f);
        } else {
            INSTANCE.play(Phase.OPEN, OPEN);
            CodexHeldIndex.clear();
            CodexReadingSync.send(Action.OPEN);
            INSTANCE.busyTicks = OPEN_TICKS;
            sound(player, SoundEvents.BOOK_PAGE_TURN, 0.8f, 0.85f);
        }
    }

    static void followLink(LocalPlayer player, View destination, boolean returning) {
        var book = INSTANCE;
        if (book.phase != Phase.OPEN || book.view.equals(destination)) return;
        book.returnToContents = false;
        book.pending = null;
        book.apply(player, new Step(destination, returning ? Outcome.FLIP_PREV : Outcome.FLIP_NEXT));
    }

    static void prepareLink(LocalPlayer player) {
        if (INSTANCE.phase != Phase.OPEN) toggle(bookHand(player));
    }

    /** 书是否正画在手上（翻开中或正在合上） */
    static boolean shown() {
        return INSTANCE.phase != Phase.CLOSED;
    }

    static boolean isReading(Player player) {
        return INSTANCE.phase == Phase.OPEN && bookHand(player) != null;
    }

    // ===== 只读状态，仅供开发期实机复核（CodexHeldClientReview）断言 =====

    static String phaseName() {
        return INSTANCE.phase.name();
    }

    static int busyTicks() {
        return INSTANCE.busyTicks;
    }

    static String pendingName() {
        return INSTANCE.pending == null ? "-" : INSTANCE.pending.name();
    }

    static int flipsNext() {
        return INSTANCE.flipsNext;
    }

    static int flipsPrev() {
        return INSTANCE.flipsPrev;
    }

    static int moves() {
        return INSTANCE.moves;
    }

    static int refusals() {
        return INSTANCE.refusals;
    }

    static View view() {
        return INSTANCE.view;
    }

    // ===== 页面内容（CodexHeldBookRenderer 读取） =====

    /** 左页（书的 pages_left）此刻该画的那一面 */
    static CodexHeldPages.Face leftFace(float partialTick) {
        CodexHeldBook b = INSTANCE;
        b.acknowledgeSettledBody(partialTick);
        // 往后翻：左页要等翻过来的纸落下才换；往前翻：纸从左页掀起，下面立刻露出新左页
        return b.face(b.turning(partialTick) && b.lastForward ? b.previous : b.view, true, partialTick);
    }

    /** 右页（书的 pages_right）此刻该画的那一面 */
    static CodexHeldPages.Face rightFace(float partialTick) {
        CodexHeldBook b = INSTANCE;
        b.acknowledgeSettledBody(partialTick);
        return b.face(b.turning(partialTick) && !b.lastForward ? b.previous : b.view, false, partialTick);
    }

    private void acknowledgeSettledBody(float partialTick) {
        if (!awaitingBodyRead || phase != Phase.OPEN || busyTicks != 0 || turning(partialTick)
                || Minecraft.getInstance().screen != null) return;
        CodexHeldIndex.Entry entry = CodexHeldIndex.entry(view.volume(), view.entry());
        if (!entry.state().readable()) return;
        awaitingBodyRead = false;
        if (entry.unread()) {
            CodexResearchSync.sendRead(entry.node(), entry.progress().visibleStages());
        }
    }

    /** 翻页纸正面（静止时朝上、盖在右页上）：往后翻 = 被翻走的旧右页，往前翻 = 落下后的新右页 */
    static CodexHeldPages.Face sheetFront() {
        CodexHeldBook b = INSTANCE;
        return b.face(b.lastForward ? b.previous : b.view, false, 0);
    }

    /** 翻页纸背面（落到左页后朝上）：往后翻 = 新左页，往前翻 = 被掀起的旧左页 */
    static CodexHeldPages.Face sheetBack() {
        CodexHeldBook b = INSTANCE;
        return b.face(b.lastForward ? b.view : b.previous, true, 0);
    }

    /** 选框所在行：当前内容取滑动中的位置，旧内容（翻页纸上）停在它自己的选中行 */
    private CodexHeldPages.Face face(View v, boolean left, float partialTick) {
        boolean live = v.equals(view);
        float row = live ? selectRow(partialTick) : v.selection();
        return new CodexHeldPages.Face(v, left, row, live ? pulse(partialTick) : 0f);
    }

    private float selectRow(float partialTick) {
        float t = Mth.clamp((selectAge + partialTick) / SELECT_TICKS, 0f, 1f);
        t = t * t * (3f - 2f * t);
        return Mth.lerp(t, selectFrom, view.selection());
    }

    /** 选框呼吸：0–1，约 2.5 s 一周 */
    private static float pulse(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        float time = (mc.level == null ? 0 : mc.level.getGameTime() % 100000L) + partialTick;
        return 0.5f + 0.5f * Mth.sin(time * Mth.TWO_PI / 50f);
    }

    /** 拒绝进入时书的横向抖动（格，加在书的摆位上）；不抖时为 0 */
    static float shake(float partialTick) {
        float age = INSTANCE.shakeAge + partialTick;
        if (age >= SHAKE_TICKS) {
            return 0f;
        }
        float t = age / SHAKE_TICKS;
        return SHAKE_AMPLITUDE * (1f - t) * Mth.sin(t * Mth.PI * 6f);
    }

    /** 翻页纸此刻是否画出（flip 动画播放期间） */
    boolean turning(float partialTick) {
        return phase == Phase.OPEN && flipAge + partialTick < flipDuration;
    }

    boolean forward() {
        return lastForward;
    }

    float turnProgress(float partialTick) {
        return Mth.clamp((flipAge + partialTick) / flipDuration, 0f, 1f);
    }

    float pageBalance(float partialTick) {
        float to = bodyBalance(view);
        return turning(partialTick) ? Mth.lerp(turnProgress(partialTick), bodyBalance(previous), to) : to;
    }

    float openness(float partialTick) {
        if (phase == Phase.CLOSING) {
            return 1 - smooth((phaseTicks + partialTick) / CLOSE_TICKS);
        }
        return smooth((phaseTicks + partialTick) / OPEN_TICKS);
    }

    private static float smooth(float progress) {
        float t = Mth.clamp(progress, 0f, 1f);
        return t * t * (3 - 2 * t);
    }

    private static float bodyBalance(View view) {
        int spreads = CodexHeldPages.bodySpreads(view);
        return spreads > 1 ? (float) view.page() / (spreads - 1) : 0.5f;
    }

    /** 拿着秘典的那只手（主手优先），都没拿返回 {@code null} */
    @Nullable
    static InteractionHand bookHand(Player player) {
        if (isCodex(player.getMainHandItem())) {
            return InteractionHand.MAIN_HAND;
        }
        return isCodex(player.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
    }

    static boolean isCodex(ItemStack stack) {
        return AkaishiCodexItems.forbiddenCodex != null && !stack.isEmpty()
                && stack.is(AkaishiCodexItems.forbiddenCodex.get());
    }

    /** 立即回到合上态（书已不在手上，不播动画）；停在哪一页保留 */
    void hide() {
        phase = Phase.CLOSED;
        busyTicks = 0;
        phaseTicks = 0;
        wanted = OPEN;
        restart = true;
        settle();
        attackLatched = false;
    }

    private void play(Phase next, RawAnimation animation) {
        phase = next;
        phaseTicks = 0;
        wanted = animation;
        idleRequested = animation == READ;
        restart = true;
        // 翻开 / 合上打断正在飞的翻页纸与选框滑动：两页直接显示当前内容
        settle();
    }

    private void settle() {
        pending = null;
        returnToContents = false;
        awaitingBodyRead = phase == Phase.OPEN && view.level() == CodexHeldNav.Level.BODY;
        previous = view;
        flipAge = IDLE;
        selectFrom = view.selection();
        selectAge = IDLE;
        shakeAge = IDLE;
        swipeButton = -1;
    }

    /** 收到一次导航输入；翻页动画进行中只记最近一次，播完由 tick 接上 */
    private void input(LocalPlayer player, Input in) {
        if (phase != Phase.OPEN) {
            return;
        }
        returnToContents = false;
        if (busyTicks > 0) {
            pending = in;
            return;
        }
        pending = null;
        if (in == Input.CONTENTS) {
            returnToContents = true;
            rewind(player);
            return;
        }
        int spreads = CodexHeldPages.bodySpreads(view);
        Step step = switch (in) {
            case UP -> CodexHeldNav.move(view, -1, spreads);
            case DOWN -> CodexHeldNav.move(view, 1, spreads);
            case NEXT -> CodexHeldNav.page(view, true, spreads);
            case PREV -> CodexHeldNav.page(view, false, spreads);
            case CONFIRM -> CodexHeldNav.confirm(view, spreads);
            case BACK -> CodexHeldNav.back(view);
            case CONTENTS -> throw new IllegalStateException();
        };
        apply(player, step);
    }

    private void rewind(LocalPlayer player) {
        if (view.level() == CodexHeldNav.Level.BODY && view.page() > 0) {
            apply(player, CodexHeldNav.page(view, false, 1));
        } else {
            returnToContents = false;
            apply(player, CodexHeldNav.contents(view));
        }
    }

    private void apply(LocalPlayer player, Step step) {
        Outcome outcome = step.outcome();
        switch (outcome) {
            case NONE -> {
                // 已到首 / 末：不动、不出声（滚轮仍被拦截，免得书开着时误换栏）
            }
            case MOVE -> {
                // 选框从当前（可能还在滑的）位置接着滑，不跳
                selectFrom = selectRow(0);
                selectAge = 0;
                view = step.view();
                previous = view;
                moves++;
                sound(player, SoundEvents.BOOK_PAGE_TURN, 0.18f, 1.6f + player.getRandom().nextFloat() * 0.2f);
            }
            case FLIP_NEXT, FLIP_PREV -> {
                boolean forward = outcome == Outcome.FLIP_NEXT;
                previous = view;
                view = step.view();
                if (view.level() != CodexHeldNav.Level.BODY) {
                    awaitingBodyRead = false;
                } else if (previous.level() != CodexHeldNav.Level.BODY || previous.volume() != view.volume()
                        || previous.entry() != view.entry()) {
                    awaitingBodyRead = true;
                }
                lastForward = forward;
                flipAge = 0;
                flipDuration = returnToContents ? QUICK_FLIP_TICKS : FLIP_TICKS;
                busyTicks = flipDuration;
                CodexReadingSync.send(returnToContents
                        ? (forward ? Action.NEXT_QUICK : Action.PREVIOUS_QUICK)
                        : (forward ? Action.NEXT : Action.PREVIOUS));
                selectFrom = view.selection();
                selectAge = IDLE;
                if (forward) {
                    flipsNext++;
                } else {
                    flipsPrev++;
                }
                sound(player, SoundEvents.BOOK_PAGE_TURN, 0.8f, 0.9f + player.getRandom().nextFloat() * 0.2f);
            }
            case OPEN_READING_LIST -> Minecraft.getInstance().setScreen(new CodexReadingScreen(view.page()));
            case REFUSE -> {
                // 书一抖、低沉的纸声；抖完之前不接新输入
                shakeAge = 0;
                busyTicks = (int) SHAKE_TICKS;
                refusals++;
                sound(player, SoundEvents.BOOK_PUT, 0.5f, 0.6f);
            }
        }
    }

    private static void sound(LocalPlayer player, SoundEvent sound, float volume, float pitch) {
        // LocalPlayer#playSound 只在本地播放：翻书是自己的阅读动作，不打扰旁人
        player.playSound(sound, volume, pitch);
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        int next = CodexBookKeys.drain(CodexBookKeys.NEXT);
        int prev = CodexBookKeys.drain(CodexBookKeys.PREV);
        int up = CodexBookKeys.drain(CodexBookKeys.UP);
        int down = CodexBookKeys.drain(CodexBookKeys.DOWN);
        boolean contents = CodexBookKeys.drain(CodexBookKeys.CONTENTS) > 0;
        boolean bookmark = CodexBookKeys.drain(CodexBookKeys.BOOKMARK) > 0;
        boolean study = CodexBookKeys.drain(CodexBookKeys.STUDY) > 0;
        Minecraft mc = Minecraft.getInstance();
        tickRemote(mc.level);
        CodexLinks.tick(mc);
        CodexHeldBook b = INSTANCE;
        if (!mc.options.keyAttack.isDown()) {
            b.attackLatched = false;
        }
        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive() || player.isSpectator() || player.isSleeping() || bookHand(player) == null) {
            if (b.phase != Phase.CLOSED) {
                b.hide();
                if (player != null) {
                    CodexReadingSync.send(Action.CLOSED);
                }
            }
            return;
        }
        if (!canSwipe(mc, player)) {
            b.swipeButton = -1;
        }
        if (b.busyTicks > 0) {
            b.busyTicks--;
        }
        b.advancePose();
        b.selectAge = Math.min(IDLE, b.selectAge + 1);
        b.shakeAge = Math.min(IDLE, b.shakeAge + 1);
        if (mc.screen instanceof CodexReadingScreen) return;
        if (bookmark && mc.screen == null && b.phase == Phase.OPEN && b.busyTicks == 0) {
            CodexReadingScreen.toggleBookmark(player, b.view);
        }
        if (study && mc.screen == null && b.phase == Phase.OPEN && b.busyTicks == 0
                && b.view.level() == CodexHeldNav.Level.BODY) {
            CodexHeldIndex.Entry entry = CodexHeldIndex.entry(b.view.volume(), b.view.entry());
            if (entry.progress().canStudy()) {
                CodexResearchSync.sendStudy(entry.node(), entry.progress().stage());
            }
        }
        if (contents && mc.screen == null && !player.isSpectator()) {
            b.input(player, Input.CONTENTS);
            return;
        }
        if (next != prev) {
            b.input(player, next > prev ? Input.NEXT : Input.PREV);
        }
        int net = down - up;
        for (int i = 0; i < Math.min(Math.abs(net), MAX_MOVES_PER_TICK); i++) {
            b.input(player, net > 0 ? Input.DOWN : Input.UP);
        }
        if (b.busyTicks == 0) {
            if (b.pending != null) {
                b.input(player, b.pending);
            } else if (b.returnToContents) {
                b.rewind(player);
            }
        }
    }

    private static boolean canSwipe(Minecraft client, LocalPlayer player) {
        return player != null && !player.isSpectator() && !player.isShiftKeyDown()
                && client.screen == null && client.isWindowActive() && client.mouseHandler.isMouseGrabbed()
                && client.options.getCameraType().isFirstPerson() && INSTANCE.phase == Phase.OPEN
                && bookHand(player) != null && CodexHeldBookRenderer.rise(player.getXRot()) >= CodexHeldBookRenderer.SWIPE_RISE;
    }

    private static void onMouseButton(InputEvent.MouseButton.Pre event) {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        CodexHeldBook book = INSTANCE;
        int button = event.getButton();
        if (event.getAction() == GLFW.GLFW_RELEASE && button == book.swipeButton) {
            book.swipeButton = -1;
            event.setCanceled(true);
            if (canSwipe(client, player)) {
                double horizontal = Math.abs(book.swipeX);
                double vertical = Math.abs(book.swipeY);
                if (horizontal >= SWIPE_THRESHOLD && horizontal >= 1.25 * vertical) {
                    book.input(player, book.swipeX < 0 ? Input.NEXT : Input.PREV);
                } else if (Math.max(horizontal, vertical) < SWIPE_THRESHOLD) {
                    toggle(bookHand(player));
                }
            }
        } else if (event.getAction() == GLFW.GLFW_PRESS && client.options.keyUse.matchesMouse(button)
                && canSwipe(client, player)) {
            book.swipeButton = button;
            book.swipeX = 0;
            book.swipeY = 0;
            event.setCanceled(true);
        }
    }

    /** MouseHandler 在应用视角位移前调用；仅在翻页手势期间吃掉这帧的鼠标位移。 */
    public static boolean captureSwipe(double dx, double dy) {
        CodexHeldBook book = INSTANCE;
        Minecraft client = Minecraft.getInstance();
        if (book.swipeButton < 0 || !canSwipe(client, client.player)) {
            return false;
        }
        book.swipeX += dx;
        book.swipeY += dy;
        return true;
    }

    /**
     * 滚轮：只在书翻开（{@code OPEN}）且手里确实拿着秘典时拦截并取消，快捷栏不换栏。
     * 向下滚（delta 为负）= 选框下移 / 正文下一页。
     */
    private static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || INSTANCE.phase != Phase.OPEN || bookHand(player) == null || player.isSpectator()) {
            return;
        }
        event.setCanceled(true);
        double delta = event.getScrollDelta();
        if (delta != 0) {
            INSTANCE.input(player, delta < 0 ? Input.DOWN : Input.UP);
        }
    }

    /**
     * 左键：书翻开时取消原版攻击 / 挖掘 / 挥手，改作确认（潜行 = 返回）。按住不放时原版每 tick 再发一次，
     * 只认按下的第一次。右键（use）不拦，照常走物品的合上。
     */
    private static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack()) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || INSTANCE.phase != Phase.OPEN || bookHand(player) == null || player.isSpectator()) {
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(false);
        if (INSTANCE.attackLatched) {
            return;
        }
        INSTANCE.attackLatched = true;
        if (!player.isShiftKeyDown() && CodexLinks.openPointedLink()) return;
        INSTANCE.input(player, player.isShiftKeyDown() ? Input.BACK : Input.CONFIRM);
    }

    public static void clearClientState() {
        INSTANCE.hide();
        CodexHeldIndex.clear();
        CodexHeldAfterWorld.clear();
        CodexResearchSync.disconnectClient();
        CodexGuideRituals.clear();
        CodexLinks.clear();
        CodexHeldMiniature.clearSpecimen();
        REMOTE.clear();
        remoteLevel = null;
    }

    private static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() == remoteLevel) {
            REMOTE.remove(event.getEntity().getId());
        }
    }

    private void advancePose() {
        flipAge = Math.min(IDLE, flipAge + 1);
        phaseTicks = Math.min(IDLE, phaseTicks + 1);
        if (phase == Phase.CLOSING && phaseTicks >= CLOSE_TICKS) {
            phase = Phase.CLOSED;
        } else if (phase == Phase.OPEN && phaseTicks >= OPEN_TICKS && !idleRequested) {
            // Finish opening even if the model was outside the camera for the entire animation.
            wanted = READ;
            idleRequested = true;
        }
    }

    private static void tickRemote(ClientLevel level) {
        if (remoteLevel != level) {
            CodexHeldMiniature.clearSpecimen();
            REMOTE.clear();
            remoteLevel = level;
        }
        if (level == null) {
            return;
        }
        REMOTE.entrySet().removeIf(entry -> {
            Remote remote = entry.getValue();
            remote.book().advancePose();
            var entity = level.getEntity(entry.getKey());
            return remote.book().phase == Phase.CLOSED || (entity != null && !entity.getUUID().equals(remote.owner()))
                    || (entity == null && level.getGameTime() - remote.received() > 40);
        });
    }

    private static void receivePose(int id, UUID owner, Action action, int age) {
        Minecraft client = Minecraft.getInstance();
        ClientLevel level = client.level;
        if (level == null || client.player != null && client.player.getUUID().equals(owner)) {
            return;
        }
        if (remoteLevel != level) {
            REMOTE.clear();
            remoteLevel = level;
        }
        if (action == Action.CLOSED) {
            REMOTE.computeIfPresent(id, (key, current) -> current.owner().equals(owner) ? null : current);
            return;
        }
        Remote state = REMOTE.get(id);
        if (state == null || !state.owner().equals(owner)) {
            state = new Remote(owner, new CodexHeldBook(), level.getGameTime());
            REMOTE.put(id, state);
        }
        CodexHeldBook book = state.book();
        switch (action) {
            case OPEN -> {
                book.play(Phase.OPEN, OPEN);
                book.phaseTicks = age;
            }
            case CLOSE -> {
                book.play(Phase.CLOSING, CLOSE);
                book.phaseTicks = age;
            }
            case IDLE -> book.startRemoteIdle();
            case NEXT, PREVIOUS, NEXT_QUICK, PREVIOUS_QUICK -> {
                if (book.phase != Phase.OPEN) {
                    book.startRemoteIdle();
                }
                book.lastForward = action == Action.NEXT || action == Action.NEXT_QUICK;
                book.flipAge = age;
                book.flipDuration = CodexReadingSync.duration(action);
            }
            default -> { }
        }
    }

    private void startRemoteIdle() {
        play(Phase.OPEN, READ);
        phaseTicks = OPEN_TICKS;
    }

    static CodexHeldBook visibleBook(Player player) {
        if (!player.isAlive() || player.isSleeping() || player.isSpectator() || bookHand(player) == null) {
            return null;
        }
        if (player == Minecraft.getInstance().player) {
            return shown() ? INSTANCE : null;
        }
        Remote remote = REMOTE.get(player.getId());
        return remote != null && remote.owner().equals(player.getUUID()) && remote.book().phase != Phase.CLOSED
                ? remote.book() : null;
    }

    // ===== GeckoLib =====

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "book", 0, state -> {
            if (restart) {
                restart = false;
                state.getController().forceAnimationReset();
            }
            return state.setAndContinue(wanted);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public double getTick(Object object) {
        return RenderUtils.getCurrentTick();
    }
}
