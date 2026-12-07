package com.example.akaishi.forbidden.boss.agaitolos.arena;

import com.example.akaishi.forbidden.nether.worldgen.PalacePrototypeLayout;
import net.minecraft.core.BlockPos;

/**
 * 本源王座殿的<b>殿堂战场几何</b>（v2 方案 §2）。
 * <p>
 * 坐标约定：宫城局部 (u, localY, v)，u 向东、v 向南，原点为宫城西北角；世界 y = localY + 128
 * （{@link PalacePrototypeLayout#ORIGIN_Y}）。整座宫城共用一个 {@code quarterTurns}，
 * 局部 ↔ 世界的换算<b>直接复用</b> {@link PalacePrototypeLayout.Plan#world} / {@link PalacePrototypeLayout.Plan#source}，
 * 与 {@code PalaceBlueprint#visit} 写方块用的是同一套变换，保证战场与世界中的建筑朝向一致。
 * <p>
 * <b>2026-11-25 按精修蓝图 ember_court_v10 实测校正</b>（{@code tools/inspect_palace_region.py} 剖面、
 * {@code tools/flood_palace_hall.py} 泛洪）：design.json 的 {@code player_entry [256,288]} 落在殿内，
 * 真实殿门墙在 v300–302（门洞 u244–267、尖拱顶 localY57），外门罩 v304–307；殿堂矩形收到礼拜室外墙以内
 * （原 160..352 把外扶壁之间的露天也算进来了）。
 * <p>
 * {@link #SEAL_BOXES} 是泛洪导出的 44 处「通往其它室内空间」的开口（正门、侧门、楼座口、王座后方）。
 * 全部封上后泛洪不再到达任何别的房间，只剩 29 处通往露天的高窗/山墙窗，那部分由服务端边界兜底
 * （见 {@link ThroneHallArena}）。矩形一律半开区间 {@code [u0, v0, u1, v1)}；封门盒为闭区间。
 */
public record ThroneHall(PalacePrototypeLayout.Plan transform) {

    public static final int LOCAL_Y_OFFSET = PalacePrototypeLayout.ORIGIN_Y;
    /** 主殿脚面 localY 24 / 王座台脚面 localY 32 / 拱顶 localY 104（含）/ 殿内最高可达 localY 110（山墙窗）。 */
    public static final int FEET_Y = 24 + LOCAL_Y_OFFSET;
    public static final int THRONE_FEET_Y = 32 + LOCAL_Y_OFFSET;
    public static final int CEILING_Y = 104 + LOCAL_Y_OFFSET;
    public static final int HALL_TOP_Y = 110 + LOCAL_Y_OFFSET;

    /** 中央无柱战斗带 64×112。 */
    static final int[] COMBAT_CORE = {224, 136, 288, 248};
    /** 含侧廊的扩展殿室。 */
    static final int[] EXTENDED_ROOM = {192, 128, 320, 272};
    /** 王座长厅全幅：礼拜室外墙以内（u171/u340 为侧墙，v63 为王座后墙，v304 为外门罩）。 */
    static final int[] NAVE = {172, 64, 340, 304};
    /** 王座台。 */
    static final int[] THRONE_DAIS = {232, 80, 280, 112};
    /** 殿门：门洞 u244–267（中心 256，宽 24）；玩家入口取门墙内侧 v296。 */
    static final int DOOR_CENTER_U = 256, DOOR_V = 296, DOOR_WIDTH = 24;

    /** 封门盒 {u0,u1,v0,v1,y0,y1}（闭区间，y 为 localY），由 flood_palace_hall.py --emit 生成。 */
    static final int[][] SEAL_BOXES = {
            {171, 171, 87, 89, 46, 54}, {171, 171, 111, 113, 46, 54}, {171, 171, 134, 145, 24, 38},
            {171, 171, 135, 137, 46, 54}, {171, 171, 159, 161, 46, 54}, {171, 171, 178, 189, 24, 38},
            {171, 171, 183, 185, 47, 54}, {171, 171, 207, 209, 46, 54}, {171, 171, 231, 233, 46, 54},
            {171, 171, 246, 257, 24, 38}, {171, 171, 255, 257, 46, 54}, {171, 171, 278, 290, 24, 40},
            {171, 171, 283, 293, 46, 62}, {171, 171, 283, 293, 64, 82}, {171, 171, 283, 293, 84, 87},
            {171, 171, 293, 293, 24, 42},
            {179, 189, 304, 304, 70, 82}, {180, 188, 304, 304, 84, 86}, {190, 191, 304, 304, 24, 52},
            {213, 216, 304, 304, 53, 53}, {229, 283, 63, 63, 32, 82}, {244, 267, 304, 304, 24, 49},
            {249, 258, 304, 304, 53, 53}, {252, 260, 304, 304, 56, 57}, {254, 257, 304, 304, 68, 110},
            {261, 263, 304, 304, 53, 53}, {296, 300, 304, 304, 53, 53}, {320, 321, 304, 304, 24, 52},
            {323, 333, 304, 304, 70, 82},
            {340, 340, 87, 89, 46, 54}, {340, 340, 111, 113, 46, 54}, {340, 340, 134, 145, 24, 38},
            {340, 340, 135, 137, 46, 54}, {340, 340, 159, 161, 46, 54}, {340, 340, 178, 189, 24, 38},
            {340, 340, 183, 185, 47, 54}, {340, 340, 207, 209, 46, 54}, {340, 340, 231, 233, 46, 54},
            {340, 340, 246, 257, 24, 38}, {340, 340, 255, 257, 46, 54}, {340, 340, 278, 290, 24, 40},
            {340, 340, 282, 294, 46, 62}, {340, 340, 282, 294, 64, 82}, {340, 340, 293, 294, 24, 42},
    };
    private static final int[] SEAL_PREFIX = new int[SEAL_BOXES.length + 1];

    static {
        for (int i = 0; i < SEAL_BOXES.length; i++) {
            int[] b = SEAL_BOXES[i];
            SEAL_PREFIX[i + 1] = SEAL_PREFIX[i] + (b[1] - b[0] + 1) * (b[3] - b[2] + 1) * (b[5] - b[4] + 1);
        }
    }

    public static ThroneHall of(int coreX, int coreZ, int quarterTurns) {
        return new ThroneHall(new PalacePrototypeLayout.Plan(coreX, coreZ, quarterTurns, 0, 0));
    }

    /** 由宫城分块的落盘计划构造（同一宫城任一分块给出相同结果）。 */
    public static ThroneHall of(PalacePrototypeLayout.Plan partition) {
        return of(partition.coreX(), partition.coreZ(), partition.quarterTurns());
    }

    public int quarterTurns() {
        return transform.quarterTurns();
    }

    public BlockPos toWorld(int u, int localY, int v) {
        return transform.world(u, localY + LOCAL_Y_OFFSET, v);
    }

    /** 世界坐标 → 宫城局部 {u, v}。 */
    public int[] toLocal(BlockPos pos) {
        return transform.source(pos.getX(), pos.getZ());
    }

    /** 御座（开场、转阶段、大招的舞台中心）。 */
    public BlockPos throneSeat() {
        return toWorld(256, 32, 88);
    }

    /** 站在王座前的台面，避开御座本身的碰撞箱。 */
    BlockPos throneStand() {
        return toWorld(256, 32, 111);
    }

    /** 开战后女王的落脚点（design.json planned_boss_feet_xyz）。 */
    public BlockPos bossStart() {
        return toWorld(256, 24, 192);
    }

    /** 玩家入口：殿门内侧中央（越界玩家被送回这里）。 */
    public BlockPos entry() {
        return toWorld(DOOR_CENTER_U, 24, DOOR_V);
    }

    /** 殿门横向跨度在局部 u 轴上的半开区间。 */
    public int doorMinU() {
        return DOOR_CENTER_U - DOOR_WIDTH / 2;
    }

    public int doorMaxU() {
        return DOOR_CENTER_U + DOOR_WIDTH / 2;
    }

    enum EntranceSection { ELSEWHERE, APPROACH, PASSAGE, INSIDE }

    EntranceSection entranceSection(BlockPos pos) {
        if (pos.getY() < FEET_Y || pos.getY() >= FEET_Y + 8) return EntranceSection.ELSEWHERE;
        int[] local = toLocal(pos);
        if (local[0] < doorMinU() || local[0] >= doorMaxU() || local[1] < DOOR_V - 4 || local[1] >= 320) {
            return EntranceSection.ELSEWHERE;
        }
        if (local[1] >= 307) return EntranceSection.APPROACH;
        return local[1] >= 300 ? EntranceSection.PASSAGE : EntranceSection.INSIDE;
    }

    BlockPos entranceApproach() {
        return toWorld(DOOR_CENTER_U, 24, 312);
    }

    /** 是否在王座长厅内（脚面至拱顶）。 */
    public boolean inNave(BlockPos pos) {
        return inRect(NAVE, pos, FEET_Y, CEILING_Y);
    }

    /** 战场边界：长厅矩形、脚面至殿内最高处（含山墙窗高度）。越出即视为离场。 */
    public boolean inHall(BlockPos pos) {
        return inRect(NAVE, pos, FEET_Y, HALL_TOP_Y);
    }

    public boolean inExtendedRoom(BlockPos pos) {
        return inRect(EXTENDED_ROOM, pos, FEET_Y, CEILING_Y);
    }

    public boolean inCombatCore(BlockPos pos) {
        return inRect(COMBAT_CORE, pos, FEET_Y, CEILING_Y);
    }

    public boolean onThroneDais(BlockPos pos) {
        return inRect(THRONE_DAIS, pos, THRONE_FEET_Y, CEILING_Y);
    }

    /** 封门格总数（含原本就是实心、不必放方块的格子）。 */
    public static int sealCellCount() {
        return SEAL_PREFIX[SEAL_BOXES.length];
    }

    public static int sealBoxCount() {
        return SEAL_BOXES.length;
    }

    /** 封门盒副本 {u0,u1,v0,v1,y0,y1}（localY）。 */
    public static int[] sealBox(int i) {
        return SEAL_BOXES[i].clone();
    }

    /** 第 index 个封门格的局部坐标，写入 out = {u, localY, v}；顺序为盒→y→v→u，确定且可续做。 */
    public static void sealCell(int index, int[] out) {
        int box = 0;
        while (SEAL_PREFIX[box + 1] <= index) box++;
        int[] b = SEAL_BOXES[box];
        int k = index - SEAL_PREFIX[box];
        int nu = b[1] - b[0] + 1, nv = b[3] - b[2] + 1;
        out[0] = b[0] + k % nu;
        out[2] = b[2] + (k / nu) % nv;
        out[1] = b[4] + k / (nu * nv);
    }

    private boolean inRect(int[] rect, BlockPos pos, int minY, int maxY) {
        if (pos.getY() < minY || pos.getY() > maxY) {
            return false;
        }
        int[] local = toLocal(pos);
        return local[0] >= rect[0] && local[0] < rect[2] && local[1] >= rect[1] && local[1] < rect[3];
    }
}
