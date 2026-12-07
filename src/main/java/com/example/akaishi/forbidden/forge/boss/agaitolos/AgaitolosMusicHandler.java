package com.example.akaishi.forbidden.forge.boss.agaitolos;

import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity;
import com.example.akaishi.forbidden.boss.agaitolos.AgaitolosPhase;
import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 阿盖托洛丝战斗音乐管理器（仅客户端）：按出场 / 阶段 / 阵亡切换「幽冥王冠」七曲套曲。
 * <p>
 * <b>曲目编排</b>（时值取自套曲 cue-sheet 的乐句长度）：
 * <ul>
 *   <li>首次看到 BOSS 且出场演出进行中：01 登场（12 秒乐句后接入一阶段循环，余音自然衰减）；</li>
 *   <li>中途进入战斗：直接淡入当前阶段的循环；</li>
 *   <li>阶段 1→2 / →3：当前循环 0.75 秒淡出，03 / 05 转阶段乐句全量起奏，4.5 秒后接入下一阶段循环；</li>
 *   <li>BOSS 阵亡（血量归零即触发）：循环 0.5 秒淡出，07 胜利收束完整播放，不随实体移除而中断。</li>
 * </ul>
 * <b>空间处理</b>：套曲为立体声，引擎不做距离衰减，故以非定位方式播放，在
 * {@link #FULL_RADIUS}~{@link #MUSIC_RADIUS} 格之间按距离线性淡出，超出半径或换维度即淡出停止。
 * <p>
 * <b>与原版音乐</b>：套曲任一音轨在响时停掉原版背景音乐，并拦下新的原版 MUSIC 通道播放；
 * 唱片机（RECORDS 通道）不受影响。套曲全部结束后原版音乐按其自身间隔恢复。
 * <p>
 * <b>单条保证</b>：同一时刻只绑定一只 BOSS；暂停时不推进乐句计时，与声音引擎的暂停一致。
 */
public final class AgaitolosMusicHandler {

    public static final AgaitolosMusicHandler INSTANCE = new AgaitolosMusicHandler();

    /** 音乐维持半径（格），超出即淡出停止。与旧版同口径 */
    private static final double MUSIC_RADIUS = 64.0D;
    /** 此半径内保持满音量，向外线性淡出到 {@link #MUSIC_RADIUS} */
    private static final double FULL_RADIUS = 40.0D;
    /** 基础音量（MUSIC 通道还会再乘玩家"音乐"滑块）。待调手感值 */
    private static final float MUSIC_VOLUME = 0.8F;

    private static final int LOOP_FADE_IN_TICKS = 20;
    private static final int PHASE_CUT_FADE_TICKS = 15;
    private static final int DEATH_CUT_FADE_TICKS = 10;
    private static final int LEAVE_FADE_TICKS = 30;
    /** 一次性音轨在启动后多少 tick 仍未被引擎接管即视为失效并清理 */
    private static final int START_GRACE_TICKS = 40;

    /** 套曲曲目：一次性乐句记录其"接入下一曲"的乐句长度（tick） */
    private enum Cue {
        ENTRANCE(AkaishiForbiddenSounds.AGAITOLOS_MUSIC_ENTRANCE, false, 240),
        PHASE_ONE(AkaishiForbiddenSounds.AGAITOLOS_MUSIC_PHASE_ONE, true, 0),
        TRANSITION_ONE(AkaishiForbiddenSounds.AGAITOLOS_MUSIC_TRANSITION_ONE, false, 90),
        PHASE_TWO(AkaishiForbiddenSounds.AGAITOLOS_MUSIC_PHASE_TWO, true, 0),
        TRANSITION_TWO(AkaishiForbiddenSounds.AGAITOLOS_MUSIC_TRANSITION_TWO, false, 90),
        PHASE_THREE(AkaishiForbiddenSounds.AGAITOLOS_MUSIC_PHASE_THREE, true, 0),
        VICTORY(AkaishiForbiddenSounds.AGAITOLOS_MUSIC_VICTORY, false, 0);

        final RegistrySupplier<net.minecraft.sounds.SoundEvent> event;
        final boolean loop;
        final int phraseTicks;

        Cue(RegistrySupplier<net.minecraft.sounds.SoundEvent> event, boolean loop, int phraseTicks) {
            this.event = event;
            this.loop = loop;
            this.phraseTicks = phraseTicks;
        }

        static Cue loopFor(AgaitolosPhase phase) {
            return switch (phase) {
                case PHASE_2 -> PHASE_TWO;
                case PHASE_3 -> PHASE_THREE;
                default -> PHASE_ONE;
            };
        }
    }

    /** 一条在响的音轨及其管理器侧的计时 */
    private static final class Playing {
        final AgaitolosMusicTrack track;
        /** 是否跟随绑定 BOSS 的距离增益（胜利曲在阵亡后固定增益） */
        final boolean followsBoss;
        int age;

        Playing(AgaitolosMusicTrack track, boolean followsBoss) {
            this.track = track;
            this.followsBoss = followsBoss;
        }
    }

    private final List<Playing> playing = new ArrayList<>();
    /** 当前主音轨（循环或正在起奏的乐句）；其余在 {@link #playing} 中的为余音或淡出 */
    private Playing lead;
    private AgaitolosEntity bound;
    private AgaitolosPhase seenPhase;
    /** 乐句结束后待接入的循环；null = 无 */
    private Cue pendingLoop;
    private int pendingTicks;
    private float lastGain = 1.0F;

    private AgaitolosMusicHandler() {
    }

    public boolean isPlayingMusic() {
        return !playing.isEmpty();
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            stopAll();
            return;
        }
        if (minecraft.isPaused()) {
            return;
        }
        SoundManager sounds = minecraft.getSoundManager();
        prune(sounds);

        if (bound != null) {
            if (bound.isDeadOrDying() && bound.level() == player.level()
                    && player.distanceToSqr(bound) <= MUSIC_RADIUS * MUSIC_RADIUS) {
                playVictory(minecraft);
            } else if (!isAudible(player, bound)) {
                fadeOutAll(LEAVE_FADE_TICKS);
                unbind();
            }
        }

        if (bound == null) {
            AgaitolosEntity target = findNearest(player);
            if (target != null) {
                bind(minecraft, target);
            }
        }

        if (bound != null) {
            AgaitolosPhase phase = bound.getPhase();
            if (phase != seenPhase) {
                onPhaseChanged(minecraft, seenPhase, phase);
                seenPhase = phase;
            }
            if (pendingLoop != null && --pendingTicks <= 0) {
                Cue next = pendingLoop;
                pendingLoop = null;
                // 乐句的余音留在 playing 中自然衰减，循环从首个样本全量接入
                lead = start(minecraft, next, 0, true);
            }
            lastGain = distanceGain(player, bound);
        }

        for (Playing p : playing) {
            if (p.followsBoss) {
                p.track.setGain(lastGain);
            }
        }
    }

    /** 套曲在响时拦下原版背景音乐（唱片机为 RECORDS 通道，不受影响） */
    @SubscribeEvent
    public void onPlaySound(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        if (sound == null || playing.isEmpty() || sound instanceof AgaitolosMusicTrack) {
            return;
        }
        if (sound.getSource() == SoundSource.MUSIC) {
            event.setSound(null);
        }
    }

    private void bind(Minecraft minecraft, AgaitolosEntity target) {
        bound = target;
        seenPhase = target.getPhase();
        pendingLoop = null;
        minecraft.getMusicManager().stopPlaying();
        if (target.isIntroPlaying()) {
            lead = start(minecraft, Cue.ENTRANCE, 0, true);
            pendingLoop = Cue.loopFor(seenPhase);
            pendingTicks = Cue.ENTRANCE.phraseTicks;
        } else {
            lead = start(minecraft, Cue.loopFor(seenPhase), LOOP_FADE_IN_TICKS, true);
        }
    }

    private void onPhaseChanged(Minecraft minecraft, AgaitolosPhase from, AgaitolosPhase to) {
        fadeOutAll(PHASE_CUT_FADE_TICKS);
        lead = null;
        Cue transition = to == AgaitolosPhase.PHASE_3 ? Cue.TRANSITION_TWO
                : to == AgaitolosPhase.PHASE_2 ? Cue.TRANSITION_ONE : null;
        boolean advancing = from != null && to.combatOrdinal() > from.combatOrdinal();
        if (transition != null && advancing) {
            lead = start(minecraft, transition, 0, true);
            pendingLoop = Cue.loopFor(to);
            pendingTicks = transition.phraseTicks;
        } else {
            pendingLoop = null;
            lead = start(minecraft, Cue.loopFor(to), LOOP_FADE_IN_TICKS, true);
        }
    }

    private void playVictory(Minecraft minecraft) {
        fadeOutAll(DEATH_CUT_FADE_TICKS);
        pendingLoop = null;
        Playing victory = start(minecraft, Cue.VICTORY, 0, false);
        victory.track.setGain(lastGain);
        lead = null;
        unbind();
    }

    private Playing start(Minecraft minecraft, Cue cue, int fadeInTicks, boolean followsBoss) {
        AgaitolosMusicTrack track = new AgaitolosMusicTrack(cue.event.get(), cue.loop, MUSIC_VOLUME,
                fadeInTicks, minecraft.player != null ? minecraft.player.getRandom().nextLong() : 0L);
        track.setGain(lastGain);
        Playing p = new Playing(track, followsBoss);
        playing.add(p);
        minecraft.getMusicManager().stopPlaying();
        minecraft.getSoundManager().play(track);
        return p;
    }

    /** 清掉已停止、或启动宽限期后引擎已不再持有的音轨（一次性乐句自然播完即属后者） */
    private void prune(SoundManager sounds) {
        Iterator<Playing> it = playing.iterator();
        while (it.hasNext()) {
            Playing p = it.next();
            p.age++;
            if (p.track.isStopped() || (p.age > START_GRACE_TICKS && !sounds.isActive(p.track))) {
                if (p == lead) {
                    lead = null;
                }
                it.remove();
            }
        }
    }

    private void fadeOutAll(int ticks) {
        for (Playing p : playing) {
            p.track.fadeOut(ticks);
        }
    }

    private void unbind() {
        bound = null;
        seenPhase = null;
        pendingLoop = null;
    }

    /** 离开世界 / 回主菜单：立即停掉全部音轨 */
    private void stopAll() {
        if (!playing.isEmpty()) {
            SoundManager sounds = Minecraft.getInstance().getSoundManager();
            for (Playing p : playing) {
                p.track.fadeOut(0);
                sounds.stop(p.track);
            }
            playing.clear();
        }
        lead = null;
        unbind();
    }

    private static float distanceGain(LocalPlayer player, AgaitolosEntity boss) {
        double distance = Math.sqrt(player.distanceToSqr(boss));
        if (distance <= FULL_RADIUS) {
            return 1.0F;
        }
        double t = (distance - FULL_RADIUS) / (MUSIC_RADIUS - FULL_RADIUS);
        return (float) Math.max(0.0D, 1.0D - t);
    }

    /** 半径内最近的一只"存活且未被移除"的 BOSS；一只都没有则返回 null */
    private static AgaitolosEntity findNearest(LocalPlayer player) {
        Level level = player.level();
        List<AgaitolosEntity> candidates = level.getEntitiesOfClass(AgaitolosEntity.class,
                player.getBoundingBox().inflate(MUSIC_RADIUS));
        AgaitolosEntity nearest = null;
        double nearestSqr = MUSIC_RADIUS * MUSIC_RADIUS;
        for (AgaitolosEntity candidate : candidates) {
            if (!isAliveBoss(candidate)) {
                continue;
            }
            double distanceSqr = candidate.distanceToSqr(player);
            if (distanceSqr <= nearestSqr) {
                nearestSqr = distanceSqr;
                nearest = candidate;
            }
        }
        return nearest;
    }

    private static boolean isAliveBoss(AgaitolosEntity boss) {
        return boss != null && !boss.isRemoved() && !boss.isDeadOrDying() && boss.isAlive()
                && !boss.isRestingAtThrone();
    }

    private static boolean isAudible(LocalPlayer player, AgaitolosEntity boss) {
        return isAliveBoss(boss)
                && boss.level() == player.level()
                && player.distanceToSqr(boss) <= MUSIC_RADIUS * MUSIC_RADIUS;
    }
}
