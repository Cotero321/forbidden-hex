package com.example.akaishi.forbidden.boss.agaitolos;

import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 出场二期「王庭先醒」与三期「王冠先至」（纯表现，服务端 sendParticles，所有在场玩家可见，2026-12-01）。
 *
 * <ul>
 *   <li><b>王庭先醒</b>（0~18t，每 2t 一圈，共 {@link #IGNITE_RINGS} 圈）：以女王为中心，由外向内逐圈点起魂火焰；
 *       0t 在中心地面播放引燃音效（CC0 火焰实录 + CC0 金属门实录）。2026-12-01 用户要求解除封闭场地后，
 *       不再依赖牢狱地板：每个火点自行向下找地面，找不到就跳过，不穿墙、不悬空。</li>
 *   <li><b>王冠先至</b>（0~40t，每 2t 一帧）：BOSS 头顶上方的青蓝冠形虚影（冠环 + 五齿），比本体降得更快，
 *       40t 落定时正好扣在头顶并散为一簇光点。程序几何为代表稿，正式美术待用户确认。</li>
 * </ul>
 * 不参与任何结算，也不改变方块、实体位置、血量或判定。
 */
final class AgaitolosIntroCourtFx {

    static final int IGNITE_INTERVAL_TICKS = 2;
    static final int IGNITE_RINGS = 10;
    /** 外圈半径（格）：不再有 50 格场地，收到 24 格，室内（王座殿）也大致落在厅内 */
    static final double IGNITE_OUTER_RADIUS = 24.0D;
    static final double IGNITE_INNER_RADIUS = 4.0D;
    /** 每圈采样点间距（格）与上下限：点数决定发包数，外圈封顶 */
    static final double IGNITE_SPACING = 6.0D;
    static final int IGNITE_MIN_POINTS = 8;
    static final int IGNITE_MAX_POINTS = 24;
    /** 火点找地面的范围：从女王脚下上方 4 格向下最多 24 格 */
    static final int GROUND_SEARCH_UP = 4;
    static final int GROUND_SEARCH_DOWN = 24;
    private static final int NO_GROUND = Integer.MIN_VALUE;

    static final int CROWN_END_TICKS = AgaitolosEntity.INTRO_DESCENT_TICKS;
    static final int CROWN_INTERVAL_TICKS = 2;
    /** 起始时王冠比头顶高出的距离（格）；本体自身另降 3.5 格，合计王冠先下沉得更多 */
    static final double CROWN_START_LIFT = 1.6D;
    static final double CROWN_RADIUS = 0.55D;
    static final int CROWN_RING_POINTS = 10;
    static final int CROWN_TINES = 5;
    static final double CROWN_TINE_HEIGHT = 0.35D;
    private static final DustParticleOptions CROWN_DUST =
            new DustParticleOptions(new Vector3f(0.45F, 0.88F, 1.0F), 0.9F);

    private AgaitolosIntroCourtFx() {
    }

    static void tick(AgaitolosEntity boss, int introAge) {
        if (!(boss.level() instanceof ServerLevel level)) {
            return;
        }
        courtIgnite(level, boss, introAge);
        crown(level, boss, introAge);
    }

    private static void courtIgnite(ServerLevel level, AgaitolosEntity boss, int introAge) {
        if (introAge % IGNITE_INTERVAL_TICKS != 0) {
            return;
        }
        int ring = introAge / IGNITE_INTERVAL_TICKS;
        if (ring >= IGNITE_RINGS) {
            return;
        }
        double cx = boss.getX();
        double cz = boss.getZ();
        int fromY = Mth.floor(boss.getY());
        if (ring == 0) {
            int gy = groundY(level, Mth.floor(cx), fromY, Mth.floor(cz));
            double sy = gy == NO_GROUND ? boss.getY() : gy + 1.0D;
            AgaitolosBattleSounds.play(level, new Vec3(cx, sy, cz),
                    AkaishiForbiddenSounds.AGAITOLOS_SFX_ENTRANCE_COURT_IGNITE);
        }
        double t = ring / (double) (IGNITE_RINGS - 1);
        double radius = Mth.lerp(t, IGNITE_OUTER_RADIUS, IGNITE_INNER_RADIUS);
        int points = Mth.clamp((int) Math.round(Mth.TWO_PI * radius / IGNITE_SPACING),
                IGNITE_MIN_POINTS, IGNITE_MAX_POINTS);
        // 每圈错开半个间隔，相邻两圈的火点不排成放射直线
        double phase = (ring % 2) * Math.PI / points;
        for (int i = 0; i < points; i++) {
            double a = phase + Mth.TWO_PI * i / points;
            double px = cx + Math.cos(a) * radius;
            double pz = cz + Math.sin(a) * radius;
            int gy = groundY(level, Mth.floor(px), fromY, Mth.floor(pz));
            if (gy == NO_GROUND) {
                continue;
            }
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, px, gy + 1.1D, pz, 3, 0.15D, 0.1D, 0.15D, 0.01D);
        }
    }

    /** 自上而下找第一处“上方可通行、本格有碰撞”的地面；区块未加载或范围内没有地面时返回 {@link #NO_GROUND}。 */
    private static int groundY(ServerLevel level, int x, int fromY, int z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, fromY + GROUND_SEARCH_UP, z);
        if (!level.hasChunkAt(pos)) {
            return NO_GROUND;
        }
        boolean openAbove = open(level, pos);
        for (int i = 0; i < GROUND_SEARCH_UP + GROUND_SEARCH_DOWN; i++) {
            pos.move(0, -1, 0);
            boolean open = open(level, pos);
            if (openAbove && !open) {
                return pos.getY();
            }
            openAbove = open;
        }
        return NO_GROUND;
    }

    private static boolean open(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private static void crown(ServerLevel level, AgaitolosEntity boss, int introAge) {
        if (introAge > CROWN_END_TICKS) {
            return;
        }
        double headY = boss.getY() + boss.getBbHeight();
        if (introAge == CROWN_END_TICKS) {
            // 落定：王冠扣上头顶并散去
            level.sendParticles(ParticleTypes.END_ROD, boss.getX(), headY + 0.15D, boss.getZ(),
                    14, CROWN_RADIUS * 0.6D, 0.12D, CROWN_RADIUS * 0.6D, 0.03D);
            return;
        }
        if (introAge % CROWN_INTERVAL_TICKS != 0) {
            return;
        }
        double progress = introAge / (double) CROWN_END_TICKS;
        // 缓入：前段悬停感，后段加速扣下
        double eased = progress * progress;
        double baseY = headY + 0.1D + CROWN_START_LIFT * (1.0D - eased);
        double x = boss.getX();
        double z = boss.getZ();
        // 冠环缓慢自转，读作“有形之物”而非静态贴片
        double spin = introAge * 0.06D;
        for (int i = 0; i < CROWN_RING_POINTS; i++) {
            double a = spin + Mth.TWO_PI * i / CROWN_RING_POINTS;
            level.sendParticles(CROWN_DUST, x + Math.cos(a) * CROWN_RADIUS, baseY,
                    z + Math.sin(a) * CROWN_RADIUS, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        for (int i = 0; i < CROWN_TINES; i++) {
            double a = spin + Mth.TWO_PI * i / CROWN_TINES;
            double tx = x + Math.cos(a) * CROWN_RADIUS;
            double tz = z + Math.sin(a) * CROWN_RADIUS;
            level.sendParticles(CROWN_DUST, tx, baseY + CROWN_TINE_HEIGHT * 0.5D, tz, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            level.sendParticles(CROWN_DUST, tx, baseY + CROWN_TINE_HEIGHT, tz, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }
}
