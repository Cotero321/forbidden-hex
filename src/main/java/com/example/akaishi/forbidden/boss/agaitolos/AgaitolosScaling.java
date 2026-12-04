package com.example.akaishi.forbidden.boss.agaitolos;

import com.example.akaishi.forbidden.boss.agaitolos.arena.ArenaGeometry;
import com.example.akaishi.forbidden.boss.agaitolos.arena.ArenaRecord;
import com.example.akaishi.forbidden.boss.agaitolos.arena.ArenaSnapshotStore;
import com.example.akaishi.forbidden.boss.agaitolos.arena.ThroneHallArena;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

/**
 * 阿盖托洛丝「随在场玩家数增强」（设计文档 §0 第 71 行 / §1 定案表第 11 条）的<b>唯一口径</b>。
 * <p>
 * 开战时根据场内人数确定攻击力属性及适用的招式、召唤物数值：
 * <ul>
 *   <li><b>生命</b>：固定为 {@link #BASE_HEALTH}；</li>
 *   <li><b>固定数值伤害</b>：{@code × (1 + 0.15 × (n − 1))}；</li>
 *   <li><b>召唤物</b>：血量与伤害按 {@code (1 + 0.30 × (n − 1))} 放大，并按同一 {@code n} 提高召唤数量。</li>
 * </ul>
 * <p>
 * 以玩家最大生命为基准的伤害沿用对应招式的百分比。开战时记录人数并随实体存档。
 */
public final class AgaitolosScaling {

    // ---------------------------------------------------------------- 手感常量（待调手感值 / P8 转配置项）

    /**
     * 基础生命：与 {@code AgaitolosEntity.createAttributes} 的 {@code MAX_HEALTH} 基础值<b>同源</b>
     * 只在这里留一份，避免基础值和多人缩放不一致。
     */
    public static final double BASE_HEALTH = 999.0D;

    /** 基础攻击力：与 {@code createAttributes} 的 {@code ATTACK_DAMAGE} 基础值同源（规格「基础攻击 30」） */
    public static final double BASE_ATTACK_DAMAGE = 30.0D;

    /**
     * 每多 1 名在场玩家的<b>固定数值伤害</b>加成比例：+15%（用户拍板，保留定案表原提案）。
     * <p>只作用于"写死的数值"：BOSS 攻击力（普攻物理段）、普攻真实段、凋零头爆炸 5 / 真实 2。
     * 百分比最大生命的招式不乘（理由见类注释）。待调手感值 / P8 转配置项
     */
    public static final double DAMAGE_PER_EXTRA_PLAYER = 0.15D;

    /**
     * 计入缩放的玩家数<b>硬上限</b>：8。
     * 超出部分的玩家仍能正常输出与承伤，只是不再继续抬高数值。待调手感值 / P8 转配置项
     */
    public static final int MAX_SCALED_PLAYERS = 8;

    /** 召唤物血量及伤害的放大比例（每多一人增加 30%）。 */
    public static final double MINION_ATTR_PER_EXTRA_PLAYER = 0.30D;

    /**
     * 每多 1 人额外召唤的<b>近战</b>凋零骷髅数：+1。
     * <p>取值依据：基准 5 只（规格）已够围住 BOSS，增量取 1 是"多一个人多一个对手"的最小可见台阶；
     * 取 2 会让 4 人局一次刷 11 只近战，在牢狱半径 50 的封闭场地里形成纯粹的物理挤压。待调手感值 / P8 转配置项
     */
    public static final int MINION_EXTRA_MELEE_PER_PLAYER = 1;

    /** 每多 1 人额外召唤的<b>远程</b>凋零骷髅数：+1（理由同近战）。待调手感值 / P8 转配置项 */
    public static final int MINION_EXTRA_RANGED_PER_PLAYER = 1;

    /**
     * 近战召唤数的<b>硬上限</b>：9。
     * <p>取值依据：① 性能 —— 加上远程 9 只，整场召唤物封顶 18 只，仍低于原版"一次袭击"的量级；
     * ② 阵型 —— 半径 {@code AgaitolosMinionSkill.RING_RADIUS}（4 格）均分 9 只时相邻弧长
     * {@code 2π × 4 / 9 ≈ 2.8} 格，远大于凋零骷髅 0.7 的碰撞宽度，落位仍不互相挤压。待调手感值 / P8 转配置项
     */
    public static final int MINION_MAX_MELEE = 9;

    /** 远程召唤数的硬上限：9（半径 6 格时相邻弧长 ≈ 4.2 格，理由同近战）。待调手感值 / P8 转配置项 */
    public static final int MINION_MAX_RANGED = 9;

    /**
     * 无牢狱记录时的人数判据半径（格）：64。
     * <p>刻意复用既有的 64（{@code AgaitolosMinionSkill.ALIVE_CHECK_RADIUS} 与
     * {@code Attributes.FOLLOW_RANGE} 同值，也是本 BOSS 的索敌/搜寻尺度）：
     * 召唤物追人追不出这个范围，超出 64 格的玩家本来也打不到 BOSS，
     * 不另造一个"防重复半径"式的数字。待调手感值 / P8 转配置项
     */
    public static final double FALLBACK_PLAYER_RADIUS = 64.0D;

    private AgaitolosScaling() {
    }

    // ---------------------------------------------------------------- 在场玩家数判据

    /**
     * 数出本 BOSS 的「场内人数」n（仅服务端权威；客户端返回 1，因为该值只在服务端被消费）。
     * <p>
     * <b>两条路径（用户拍板）</b>：
     * <ol>
     *   <li><b>有牢狱记录</b>（本 BOSS 名下存在 {@link ArenaRecord}）⇒ 取牢狱几何
     *       {@link ArenaGeometry#box}（中心 ±50 格圆盘、垂直 ±20 层）内的玩家数 ——
     *       与上一轮场地系统<b>同一个</b> {@code box}，不另写一套"牢狱范围"判定；</li>
     *   <li><b>无牢狱记录</b>（{@code /summon} 旁路、或本维度已有牢狱导致 {@code begin} 跳过铺场）
     *       ⇒ 退化为"以 BOSS 为中心、半径 {@link #FALLBACK_PLAYER_RADIUS} 内的玩家数"。</li>
     * </ol>
     * <p>
     * <b>为什么只数"生存/冒险"</b>：创造模式玩家不受伤害（放大 BOSS 只会让真正在打的人更难受），
     * 旁观者更是纯粹的观测者 —— 两者都不构成"必须增强"的理由，故与 {@code isAlive()} 一并筛掉。
     * 结果是"至少 1"（{@link #clampPlayerCount} 兜底），单人场景与改动前逐位一致。
     */
    public static int countPresentPlayers(AgaitolosEntity boss) {
        if (!(boss.level() instanceof ServerLevel level)) {
            return 1;
        }
        int inThroneHall = ThroneHallArena.countPresentPlayers(level, boss);
        if (inThroneHall >= 0) return clampPlayerCount(inThroneHall);
        ArenaRecord record = ArenaSnapshotStore.get(level).findForBoss(boss.getUUID());
        if (record != null) {
            return clampPlayerCount(countParticipants(level, ArenaGeometry.box(record.center())));
        }
        double radiusSqr = FALLBACK_PLAYER_RADIUS * FALLBACK_PLAYER_RADIUS;
        int count = 0;
        // 包围盒粗筛（方盒）+ 球半径精筛：与 AgaitolosEntity#knockbackNearbyPlayers 等既有查询同一手法
        for (Player player : level.getEntitiesOfClass(Player.class, boss.getBoundingBox().inflate(FALLBACK_PLAYER_RADIUS))) {
            if (isParticipant(player) && player.distanceToSqr(boss) <= radiusSqr) {
                count++;
            }
        }
        return clampPlayerCount(count);
    }

    /** 盒内"参与战斗的玩家"计数（牢狱路径：box 已是圆盘外接方盒，与场地系统同义，不再做二次球筛） */
    private static int countParticipants(ServerLevel level, AABB box) {
        int count = 0;
        for (Player player : level.getEntitiesOfClass(Player.class, box)) {
            if (isParticipant(player)) {
                count++;
            }
        }
        return count;
    }

    /** 是否算"在场参战"：存活 + 生存/冒险（排除创造与旁观，理由见 {@link #countPresentPlayers}） */
    private static boolean isParticipant(Player player) {
        return player.isAlive() && !player.isCreative() && !player.isSpectator();
    }

    // ---------------------------------------------------------------- 缩放算式

    /** 玩家数下界保护：至少 1、至多 {@link #MAX_SCALED_PLAYERS}（负值/0 一律回退 1，防坏数据把血量算成 0） */
    public static int clampPlayerCount(int rawPlayers) {
        return Math.max(1, Math.min(MAX_SCALED_PLAYERS, rawPlayers));
    }

    /** 固定数值伤害缩放系数：{@code 1 + 0.15 × (n − 1)} */
    public static double damageScale(int players) {
        return 1.0D + DAMAGE_PER_EXTRA_PLAYER * (clampPlayerCount(players) - 1);
    }

    /** 召唤物属性缩放系数：{@code 1 + 0.30 × (n − 1)}。 */
    public static double minionAttributeScale(int players) {
        return 1.0D + MINION_ATTR_PER_EXTRA_PLAYER * (clampPlayerCount(players) - 1);
    }

    /**
     * 召唤数量：{@code min(硬上限, 基准 + 每人增量 × (n − 1))}。
     * <p>基准数与上限都取常量（{@code AgaitolosMinionSkill.MELEE_COUNT} 等），
     * n = 1 时结果恒等于基准 ⇒ 单人场景与改动前逐位一致。
     */
    public static int scaledMinionCount(int baseCount, int perPlayer, int hardCap, int players) {
        return Math.min(hardCap, baseCount + perPlayer * (clampPlayerCount(players) - 1));
    }

    // ---------------------------------------------------------------- 缩放落点（修饰符挂载，2026-09-24 拆分轮自实体搬入）

    /** 攻击力缩放修饰符的 UUID。 */
    private static final UUID UUID_SCALE_ATTACK = UUID.fromString("a1c2e3f4-0b17-4c58-9d6e-2f3a4b5c6d72");

    /** ???????????????????????? */
    public static void applyPlayerCountScaling(AgaitolosEntity boss) {
        applyFor(boss, countPresentPlayers(boss));
    }

    /** ?????????????????????????? */
    public static void applyFor(AgaitolosEntity boss, int players) {
        boss.scaledPlayerCount = clampPlayerCount(players);
        float healthRatio = boss.getHealth() / boss.getMaxHealth();
        AttributeInstance health = boss.getAttribute(Attributes.MAX_HEALTH);
        health.setBaseValue(BASE_HEALTH);
        health.removeModifiers();
        setScalingBonus(boss, Attributes.ATTACK_DAMAGE, UUID_SCALE_ATTACK, "Agaitolos player scaling attack",
                BASE_ATTACK_DAMAGE * (damageScale(boss.scaledPlayerCount) - 1.0D));
        // 上限变了：按旧比例搬回当前血量（setHealth 内部按新上限夹取，故缩小时也不会超上限）
        boss.setEncounterHealth((float) BASE_HEALTH * healthRatio);
    }

    /**
     * 幂等地设置一条属性加成：先按 UUID 摘掉旧值，再按需挂新值。
     * <p>用 {@code addPermanentModifier} 而非 {@code addTransientModifier}：前者会被
     * {@code AttributeInstance#save()} 序列化 ⇒ 区块卸载/读档后加成<b>不丢</b>
     * （原版 {@code Mob#finalizeSpawn} 的刷怪加成正是这么做的）。
     * <p>加成为 0（单人局）时<b>不挂</b>：少一条无意义的修饰符，也让存档里的属性块保持干净。
     */
    private static void setScalingBonus(AgaitolosEntity boss, Attribute attribute, UUID id, String name, double bonus) {
        AttributeInstance instance = boss.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        instance.removeModifier(id);
        if (bonus > 1.0E-6D) {
            instance.addPermanentModifier(new AttributeModifier(id, name, bonus, AttributeModifier.Operation.ADDITION));
        }
    }
}
