package com.example.akaishi.forbidden.forge.boss.agaitolos;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

import java.lang.ref.WeakReference;
import java.util.List;

/**
 * 阿盖托洛丝的<b>自定义铭牌式血条</b>（仅客户端 HUD），替换原版 {@code ServerBossEvent} 血条。
 * <p>
 * <b>为什么整套搬到客户端</b>：原版血条是「服务端下发事件 → 客户端用固定 182×5 的 bars.png 画」，
 * 形状、配色、阶段表现都改不了。这里改成纯客户端 overlay：<b>不占一条服务端 BossEvent，
 * 但按需求的铭牌式 HUD 自绘</b>，并按战斗阶段生成不同配色与光效。
 * <p>
 * <b>为什么不需要服务端参与</b>：客户端世界里的实体是服务端按 {@code clientTrackingRange}
 * 同步过来的，玩家身边没有该实体时，客户端根本没有这个对象 —— 于是「扫到了实体」与
 * 「玩家看得见它」天然等价，不需要再写一套参与者对账（早期服务端 BossEvent 那一套已整体移除）。
 * <p>
 * <b>数据来源</b>：阶段（{@code DATA_PHASE}）与复活（{@code DATA_RESPAWNING}）是同步数据，
 * 客户端可直接读；血量/最大血量走原版同步，也直接读。本类<b>只读不写</b>，不产生任何包。
 * <p>
 * 200×40 铭牌、血量槽和阶段装饰由 GUI 几何绘制，不依赖旧阶段图集。
 * 名字和百分比由游戏字体绘制，铭牌的文字区保留深色底。
 */
public final class AgaitolosBossBarOverlay implements IGuiOverlay {

    private static final int PLATE_W = 200;
    private static final int PLATE_H = 40;

    // 从可见槽口的第一列起算，确保残血不会藏在徽章下面。
    private static final int FILL_X = 29;
    private static final int FILL_Y = 24;
    private static final int FILL_W = 164;
    private static final int FILL_H = 16;
    private static final int PERCENT_RIGHT = 189;

    private static final int BAR_WIDTH = PLATE_W;
    private static final int BAR_HEIGHT = PLATE_H;
    /** 把铭牌水平居中于屏幕需要减掉的偏移（底板自身即占位，故就是半宽） */
    private static final int BAR_CENTER = PLATE_W / 2;

    /**
     * 铭牌左上角的屏幕 y（逻辑值，未缩放）。
     * <p>取值依据：与原版 Boss 血条同区（原版 {@code BOSS_EVENT_PROGRESS} 是 y=12 起），
     * 既不贴屏幕顶边挡 F3 首行，也不会和顶部其它 HUD 打架；铭牌本身高 40，占 y 12..51。
     */
    private static final int PLATE_Y = 12;

    /** 名称净区（plate 内 y 5..21）在屏幕上的文字基线 y（相对 py）：(17 - 9) / 2 = 4 ⇒ py+5+4 */
    private static final int NAME_OFFSET_Y = 9;

    /** 留出右侧百分比和名称之间的间距。太长的副标题折叠为名称。 */
    private static final int NAME_ZONE_WIDTH = 122;

    /** 名称与副标题的分隔符 */
    private static final String NAME_SEPARATOR = " · ";

    // ---------------------------------------------------------------- 兜底缩放
    /** 兜底缩放的左右/上下留白（逻辑像素）：缩到刚好不贴边 */
    private static final int EDGE_PADDING = 6;
    /** 最大占屏比上限（待调手感值）：常态不让铭牌超过 GUI 宽度的 40% */
    private static final float MAX_SCREEN_WIDTH_FRACTION = 0.40F;
    /** 最大占屏比上限（待调手感值）：常态不让铭牌超过 GUI 高度的 12% */
    private static final float MAX_SCREEN_HEIGHT_FRACTION = 0.12F;

    // ---------------------------------------------------------------- 目标选取
    /**
     * 客户端扫描半径（格）。取 96 = 6 区块，<b>依据</b>：
     * <ul>
     *   <li>本实体 {@code clientTrackingRange(12)} = 12 区块 = 192 格，即客户端最多能在 192 格内看到它；
     *       扫 96 格只会"漏掉 96~192 格之间那只"——那个距离上 BOSS 已是一个被雾遮住的小点，
     *       给它挂一条屏幕血条反而是误导（也与原版血条"隔半张地图还挂着一条"的观感一致地收敛）。</li>
     *   <li>反过来，任何被扫到的实体一定已在客户端世界里 = 已被服务端追踪，不会出现
     *       "玩家看不见 BOSS 却还挂着血条"。</li>
     *   <li>性能：96 格 = 12×12 个区块段，比按 192 扫少 4 倍的遍历量。逐帧一次，无缓存。</li>
     * </ul>
     */
    private static final double SCAN_RADIUS = 96.0D;

    // ---------------------------------------------------------------- 复活脉动（待调手感值）
    /** 复活/无敌期间的基础不透明度 */
    private static final float RESPAWN_ALPHA = 0.45F;
    /** 复活/无敌期间的正弦脉动幅度（±） */
    private static final float RESPAWN_PULSE_AMPLITUDE = 0.15F;
    /** 复活/无敌期间一个完整脉动周期的毫秒数 */
    private static final float RESPAWN_PULSE_PERIOD_MS = 1200.0F;

    /** 名称与百分比字色（仅 RGB，浅色、暗底可读；alpha 由复活脉动在绘制时按位或入高 8 位） */
    private static final int NAME_RGB = 0x00FFFFFF;
    private static final int PERCENT_RGB = 0x00E6F7FF;

    private static final int TRACK_TOP = 29;
    private static final int TRACK_BOTTOM = 34;
    private static final int[] PHASE_GLOW = {0xE9C7FF, 0xFFD1E8, 0xEEE6FF};
    private static final int[] DAMAGE_TRAIL = {0x73457F, 0x9E426B, 0x6B598F};
    private static final double TRAIL_HOLD_TICKS = 5;
    private static final double TRAIL_SETTLE_TICKS = 13;
    private static final double HIT_FLASH_TICKS = 8;
    private static final double PHASE_FLASH_TICKS = 22;

    private WeakReference<AgaitolosEntity> target = new WeakReference<>(null);
    private int phase;
    private float health;
    private float maxHealth;
    private float trailStart;
    private double hitAt = Double.NEGATIVE_INFINITY;
    private double phaseAt = Double.NEGATIVE_INFINITY;

    @Override
    public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        // F1 隐藏 HUD 时一并隐藏（与原版 BOSS_EVENT_PROGRESS overlay 的 hideGui 门控保持一致）
        if (player == null || minecraft.options.hideGui) {
            target.clear();
            return;
        }
        AgaitolosEntity boss = findNearest(player);
        // 血量归零 = 正在播死亡演出：此刻不该再挂一条血条（否则"血条满格却打不动"的误导，与旧实现同理）
        if (boss == null || boss.getHealth() <= 0.0F) {
            target.clear();
            return;
        }
        // 出场演出（0~80t）期间不画血条：名字横幅在 60~80t 出现，演出结束血条才登场
        if (boss.isIntroPlaying()) {
            return;
        }

        // 阶段样式直接由当前 HUD 几何生成，不依赖阶段贴图或旧图集回退。
        int phaseIndex = Mth.clamp(boss.getPhase().combatOrdinal() - 1, 0, PHASE_GLOW.length - 1);

        double time = boss.level().getGameTime() + partialTick;
        updateAnimation(boss, phaseIndex, time);
        float healthRatio = Mth.clamp(health / maxHealth, 0.0F, 1.0F);
        int fillWidth = visibleWidth(healthRatio);

        // 逻辑坐标（未缩放）：把铭牌中心对齐屏幕中线
        int px = screenWidth / 2 - BAR_CENTER;
        int py = PLATE_Y;

        // 兜底缩放：既不超出屏幕（fit），也不超过最大占屏比（cap）。四者取最小，且上限 1.0。
        // 不把系数揉进坐标常量：坐标保持可读的逻辑值，缩放只影响矩阵，
        // 于是 fill 宽度、文字居中、端帽偏移全都仍是同一套换算，不会因缩放而错位。
        float fitWidth = (screenWidth - 2.0F * EDGE_PADDING) / (float) BAR_WIDTH;
        float fitHeight = (screenHeight - 2.0F * EDGE_PADDING) / (float) (PLATE_Y + BAR_HEIGHT);
        float capWidth = screenWidth * MAX_SCREEN_WIDTH_FRACTION / (float) BAR_WIDTH;
        float capHeight = screenHeight * MAX_SCREEN_HEIGHT_FRACTION / (float) BAR_HEIGHT;
        float scale = Math.min(1.0F, Math.min(Math.min(fitWidth, fitHeight), Math.min(capWidth, capHeight)));

        // 复活/无敌阶段：降低不透明度 + 正弦脉动，表达"打不动"
        float alpha = 1.0F;
        if (boss.isRespawning()) {
            float progress = (Util.getMillis() % (long) RESPAWN_PULSE_PERIOD_MS) / RESPAWN_PULSE_PERIOD_MS;
            float pulse = Mth.sin(progress * Mth.TWO_PI);
            alpha = Mth.clamp(RESPAWN_ALPHA + RESPAWN_PULSE_AMPLITUDE * pulse, 0.05F, 1.0F);
        }

        PoseStack pose = graphics.pose();
        pose.pushPose();
        if (scale != 1.0F) {
            // 以「屏幕中竖线 + 屏幕顶边」为不动点缩放：水平仍居中，垂直只向下收，不会缩出屏幕
            pose.translate(screenWidth / 2.0F, 0.0F, 0.0F);
            pose.scale(scale, scale, 1.0F);
            pose.translate(-screenWidth / 2.0F, 0.0F, 0.0F);
        }

        try {
            gui.setupOverlayRenderState(true, false);
            graphics.setColor(1.0F, 1.0F, 1.0F, alpha);
            drawBar(graphics, px, py, fillWidth, phaseIndex);
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);

            drawMotionLayer(graphics, px, py, fillWidth, healthRatio, time, alpha);
            drawText(minecraft.font, graphics, px, py, healthRatio, alpha);
        } finally {
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            pose.popPose();
        }
    }

    private void updateAnimation(AgaitolosEntity boss, int currentPhase, double time) {
        float currentHealth = boss.getHealth();
        float currentMax = Math.max(1.0F, boss.getMaxHealth());
        if (target.get() != boss) {
            target = new WeakReference<>(boss);
            hitAt = phaseAt = Double.NEGATIVE_INFINITY;
            trailStart = 0;
        } else {
            if (phase != currentPhase) {
                phaseAt = time;
            }
            if (maxHealth != currentMax || currentHealth > health) {
                hitAt = Double.NEGATIVE_INFINITY;
                trailStart = 0;
            } else if (currentHealth < health) {
                float previous = Mth.clamp(health / maxHealth, 0, 1);
                trailStart = trailingRatio(previous, time);
                hitAt = time;
            }
        }
        phase = currentPhase;
        health = currentHealth;
        maxHealth = currentMax;
    }

    private float trailingRatio(float current, double time) {
        float t = (float) Mth.clamp((time - hitAt - TRAIL_HOLD_TICKS) / TRAIL_SETTLE_TICKS, 0, 1);
        float eased = t * t * (3 - 2 * t);
        return Mth.lerp(eased, Math.max(current, trailStart), current);
    }

    private static int visibleWidth(float ratio) {
        return ratio > 0 ? Math.max(1, (int) (FILL_W * ratio)) : 0;
    }

    // Draw the small colored quads as one vanilla GUI batch.
    @SuppressWarnings("deprecation") // Forge 1.20.1 GuiGraphics batching entry point.
    private void drawMotionLayer(GuiGraphics graphics, int px, int py, int fillWidth,
                                 float healthRatio, double time, float opacity) {
        graphics.drawManaged(() -> drawMotion(graphics, px, py, fillWidth, healthRatio, time, opacity));
    }

    private void drawMotion(GuiGraphics graphics, int px, int py, int fillWidth,
                            float healthRatio, double time, float opacity) {
        int left = px + FILL_X;
        int liveEdge = left + fillWidth;
        int trailEdge = left + visibleWidth(trailingRatio(healthRatio, time));
        int glow = PHASE_GLOW[phase];
        float impact = fade(time - hitAt, HIT_FLASH_TICKS);
        if (trailEdge > liveEdge) {
            float ember = fade(time - hitAt, TRAIL_HOLD_TICKS + TRAIL_SETTLE_TICKS);
            graphics.fill(liveEdge, py + TRACK_TOP, trailEdge, py + TRACK_BOTTOM - 1,
                    argb(DAMAGE_TRAIL[phase], (.36F + .40F * ember) * opacity));
            graphics.fill(liveEdge, py + TRACK_TOP + 1, trailEdge, py + TRACK_TOP + 2,
                    argb(glow, (.06F + .28F * impact) * opacity));
        }

        int sweepLength = Math.min(28, Math.max(5, fillWidth / 5));
        float ambient = (1 - .64F * impact) * opacity;
        drawSweep(graphics, left, py, fillWidth, sweepLength, time, 0, glow, .52F * ambient);
        drawSweep(graphics, left, py, fillWidth, Math.max(4, sweepLength / 2), time, .57, glow, .25F * ambient);
        float breath = .5F + .5F * Mth.sin((float) (time % 54 / 54 * Mth.TWO_PI));
        crownLight(graphics, px, py, glow, (.08F + .32F * breath * breath) * ambient);

        if (impact > 0) {
            // First read the new HP edge, then the short bevel and the dimming lost segment.
            float blade = impact * impact * opacity;
            int edge = fillWidth - 1;
            for (int row = 0; row < TRACK_BOTTOM - TRACK_TOP; row++) {
                int point = Math.max(0, edge - row / 2);
                sweepBand(graphics, left, py + TRACK_TOP + row, fillWidth,
                        point - 1, point + 1, 1, glow, .78F * blade);
            }
            sweepBand(graphics, left, py + 30, fillWidth, edge - 6, edge + 1, 1, 0xFFF3FF, .85F * blade);
            crownLight(graphics, px, py, 0xFFF3FF, .46F * blade);
        }

        if (time - phaseAt < PHASE_FLASH_TICKS) {
            for (int gem = 0; gem <= phase; gem++) {
                float flare = fade(time - phaseAt - gem * 4, 14);
                if (flare > 0) {
                    diamond(graphics, px + 176 + gem * 6, py + 23, 3, 2, glow, .92F * flare * opacity);
                }
            }
            float crown = fade(time - phaseAt, 15);
            crownLight(graphics, px, py, glow, .66F * crown * opacity);
        }
    }

    private static void crownLight(GuiGraphics graphics, int px, int py, int rgb, float opacity) {
        graphics.fill(px + 16, py + 13, px + 18, py + 17, argb(rgb, opacity));
        graphics.fill(px + 14, py + 17, px + 18, py + 19, argb(rgb, .68F * opacity));
        graphics.fill(px + 18, py + 20, px + 20, py + 23, argb(rgb, .36F * opacity));
    }

    private static void drawSweep(GuiGraphics graphics, int left, int py, int width, int length,
                                  double time, double offset, int rgb, float opacity) {
        double progress = (time / 52 + offset) % 1;
        int tip = (int) (progress * (width + length));
        sweepBand(graphics, left, py + 31, width, tip - length, tip - 1, 1, rgb, opacity * .30F);
        sweepBand(graphics, left, py + 30, width, tip - length * 2 / 3, tip, 1, rgb, opacity * .68F);
        sweepBand(graphics, left, py + 29, width, tip - 4, tip - 1, 1, rgb, opacity);
    }

    private static void sweepBand(GuiGraphics graphics, int left, int y, int width, int start,
                                  int end, int height, int rgb, float opacity) {
        int from = Math.max(0, start);
        int to = Math.min(width, end);
        if (to > from) {
            graphics.fill(left + from, y, left + to, y + height, argb(rgb, opacity));
        }
    }

    private static void diamond(GuiGraphics graphics, int x, int y, int height, int width,
                                int rgb, float opacity) {
        for (int dy = -height; dy <= height; dy++) {
            int span = width * (height - Math.abs(dy)) / height;
            graphics.fill(x - span, y + dy, x + span + 1, y + dy + 1, argb(rgb, opacity));
        }
    }

    private static float fade(double age, double lifetime) {
        return age < 0 ? 0 : (float) Mth.clamp(1 - age / lifetime, 0, 1);
    }

    private static int argb(int rgb, float opacity) {
        return (int) (opacity * 255) << 24 | rgb;
    }

    /** 单只最近目标：本帧找不到（或没有）就整条不画 */
    private static AgaitolosEntity findNearest(LocalPlayer player) {
        Level level = player.level();
        List<AgaitolosEntity> candidates = level.getEntitiesOfClass(AgaitolosEntity.class,
                player.getBoundingBox().inflate(SCAN_RADIUS));
        AgaitolosEntity nearest = null;
        double nearestSqr = Double.MAX_VALUE;
        for (AgaitolosEntity candidate : candidates) {
            if (candidate.isRestingAtThrone()) continue;
            double distanceSqr = candidate.distanceToSqr(player);
            if (distanceSqr < nearestSqr) {
                nearestSqr = distanceSqr;
                nearest = candidate;
            }
        }
        return nearest;
    }

    private static void drawBar(GuiGraphics graphics, int px, int py, int fillWidth, int phaseIndex) {
        int accent = PHASE_GLOW[phaseIndex];
        int shadow = switch (phaseIndex) {
            case 1 -> 0x27101D;
            case 2 -> 0x171325;
            default -> 0x1B1224;
        };
        int metal = switch (phaseIndex) {
            case 1 -> 0xA75E83;
            case 2 -> 0x8C82B4;
            default -> 0x887098;
        };

        // Layered GUI geometry replaces the retired phase atlases.
        graphics.fill(px + 4, py + 5, px + PLATE_W - 4, py + PLATE_H - 5, 0xFF08080D);
        graphics.fill(px + 6, py + 6, px + PLATE_W - 6, py + PLATE_H - 7, shadow | 0xFF000000);
        graphics.fill(px + 9, py + 8, px + PLATE_W - 9, py + 22, 0xD90A0910);
        graphics.fill(px + 7, py + 5, px + PLATE_W - 7, py + 6, argb(metal, .88F));
        graphics.fill(px + 5, py + 7, px + 6, py + PLATE_H - 7, argb(metal, .74F));
        graphics.fill(px + PLATE_W - 6, py + 7, px + PLATE_W - 5, py + PLATE_H - 7, argb(metal, .74F));
        graphics.fill(px + 7, py + PLATE_H - 6, px + PLATE_W - 7, py + PLATE_H - 5, argb(metal, .88F));
        graphics.fill(px + 10, py + 7, px + PLATE_W - 10, py + 8, argb(accent, .34F));

        int trackLeft = px + FILL_X;
        int trackTop = py + FILL_Y;
        graphics.fill(trackLeft - 2, trackTop - 1, trackLeft + FILL_W + 2, trackTop + FILL_H + 1,
                0xFF07070B);
        graphics.fill(trackLeft, trackTop, trackLeft + FILL_W, trackTop + FILL_H, 0xFF100D16);
        graphics.fill(trackLeft, trackTop, trackLeft + FILL_W, trackTop + 1, argb(metal, .72F));
        graphics.fill(trackLeft, trackTop + FILL_H - 1, trackLeft + FILL_W, trackTop + FILL_H,
                argb(metal, .56F));
        if (fillWidth > 0) {
            graphics.fill(trackLeft, trackTop + 1, trackLeft + fillWidth, trackTop + FILL_H - 1,
                    argb(accent, .92F));
            graphics.fill(trackLeft, trackTop + 1, trackLeft + fillWidth, trackTop + 3,
                    argb(0xFFF6EFFF, .46F));
            graphics.fill(trackLeft, trackTop + FILL_H - 3, trackLeft + fillWidth, trackTop + FILL_H - 1,
                    argb(shadow, .50F));
        }

        diamond(graphics, px + 17, py + 18, 7, 6, accent, .88F);
        diamond(graphics, px + 17, py + 18, 4, 3, 0xFFF4E9FF, .82F);
        graphics.fill(px + 24, py + 14, px + 26, py + 22, argb(metal, .74F));
        graphics.fill(px + PLATE_W - 10, py + 14, px + PLATE_W - 8, py + 22, argb(metal, .72F));
    }

    /**
     * 名称与血量百分比（用原版字体，不依赖贴图）。
     * <p>透明度<b>写进颜色 int 的 alpha 通道</b>而不是靠 shader 颜色：文字是缓入 bufferSource
     * 的，flush 时机在 GUI 帧末，那时 shader 颜色已被恢复成 1,1,1,1；而文字渲染类型带
     * TRANSLUCENT_TRANSPARENCY，顶点色 alpha 一定生效，是可靠做法。
     */
    private static void drawText(Font font, GuiGraphics graphics,
                                 int px, int py, float healthRatio, float alpha) {
        int alphaBits = Mth.clamp((int) (alpha * 255.0F), 0, 255) << 24;
        // 名称：居中于底板中线（px+100），落在净区 py+5..py+21 的中线上。
        // 副标题键 boss.forbidden_hex.agaitolos.subtitle 是既有双语键、此前全项目无人引用（孤儿键），
        // 这里用「名称 · 副标题」单行形式消费掉；超宽则退回只画名称（贴图净区不动）
        Component name = Component.translatable("entity.forbidden_hex.agaitolos");
        Component fullTitle = name.copy()
                .append(NAME_SEPARATOR)
                .append(Component.translatable("boss.forbidden_hex.agaitolos.subtitle"));
        Component title = font.width(fullTitle) <= NAME_ZONE_WIDTH ? fullTitle : name;
        graphics.drawCenteredString(font, title, px + BAR_CENTER, py + NAME_OFFSET_Y, alphaBits | NAME_RGB);
        // 百分比：对齐到右端信息区，用 ceil 保证"活着就不会显示 0%"
        String percent = Mth.ceil(healthRatio * 100.0F) + "%";
        int percentX = px + PERCENT_RIGHT - font.width(percent);
        graphics.drawString(font, percent, percentX, py + NAME_OFFSET_Y, alphaBits | PERCENT_RGB);
    }
}
