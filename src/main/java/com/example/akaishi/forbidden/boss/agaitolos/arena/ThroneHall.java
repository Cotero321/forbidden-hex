package com.example.akaishi.forbidden.boss.agaitolos.arena;

import com.example.akaishi.forbidden.nether.worldgen.PalacePrototypeLayout;
import net.minecraft.core.BlockPos;

/**
 * 本源王座殿的<b>殿堂战场几何</b>（对齐新版 256×104×256 {@code ember_court_v2.fhpl}）。
 * <p>
 * 坐标约定：宫城局部 (u, localY, v)，u 向东、v 向南，原点为宫城西北角；世界 y = localY + 96
 * （{@link PalacePrototypeLayout#ORIGIN_Y}）。整座宫城共用一个 {@code quarterTurns}，
 * 局部 ↔ 世界的换算直接复用 {@link PalacePrototypeLayout.Plan#world} / {@link PalacePrototypeLayout.Plan#source}。
 * <p>
 * {@link #SEAL_BOXES} 对应王座长厅全部 5 处通往其他室内空间的门洞（南正门、东西翼一层门洞、东西二层楼座口），
 * 全部严格落在长厅矩形之外。矩形一律半开区间 {@code [u0, v0, u1, v1)}；封门盒为闭区间。
 */
public record ThroneHall(PalacePrototypeLayout.Plan transform) {

    public static final int LOCAL_Y_OFFSET = PalacePrototypeLayout.ORIGIN_Y;
    /** 主殿脚面 localY 20 / 王座台脚面 localY 28 / 拱顶 localY 66（含）/ 殿内最高可达 localY 67。 */
    public static final int FEET_Y = 20 + LOCAL_Y_OFFSET;
    public static final int THRONE_FEET_Y = 28 + LOCAL_Y_OFFSET;
    public static final int CEILING_Y = 66 + LOCAL_Y_OFFSET;
    public static final int HALL_TOP_Y = 67 + LOCAL_Y_OFFSET;

    /** 中央无柱战斗带 52×68（u 102..153, v 68..135）。 */
    static final int[] COMBAT_CORE = {102, 68, 154, 136};
    /** 含侧廊的扩展殿室。 */
    static final int[] EXTENDED_ROOM = {94, 58, 162, 140};
    /** 王座长厅全幅（u 94..161, v 34..143）。 */
    static final int[] NAVE = {94, 34, 162, 144};
    /** 王座台（u 112..144, v 34..58）。 */
    static final int[] THRONE_DAIS = {112, 34, 145, 59};
    /** 殿门：门洞 u 120..135（中心 128，宽 16）；玩家入口取门墙内侧 v 140。 */
    static final int DOOR_CENTER_U = 128, DOOR_V = 140, DOOR_WIDTH = 16;

    /** 封门盒 {u0,u1,v0,v1,y0,y1}（闭区间，y 为 localY），共 5 处门洞 1134 格。 */
    static final int[][] SEAL_BOXES = {
            {120, 136, 144, 145, 20, 32},
            {92, 93, 91, 101, 20, 32},
            {162, 163, 91, 101, 20, 32},
            {92, 93, 94, 98, 35, 40},
            {162, 163, 94, 98, 35, 40},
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
        return toWorld(128, 28, 41);
    }

    /** 站在王座前的台面，避开御座本身的碰撞箱（亦供开场过场舞台锚点复用）。 */
    public BlockPos throneStand() {
        return toWorld(128, 28, 55);
    }

    /** 开战后女王的落脚点。 */
    public BlockPos bossStart() {
        return toWorld(128, 20, 100);
    }

    /** 玩家入口：殿门内侧中央（越界玩家被送回这里）。 */
    public BlockPos entry() {
        return toWorld(DOOR_CENTER_U, 20, DOOR_V);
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
        if (local[0] < doorMinU() || local[0] >= doorMaxU() || local[1] < DOOR_V - 4 || local[1] >= 156) {
            return EntranceSection.ELSEWHERE;
        }
        if (local[1] >= 149) return EntranceSection.APPROACH;
        return local[1] >= 144 ? EntranceSection.PASSAGE : EntranceSection.INSIDE;
    }

    BlockPos entranceApproach() {
        return toWorld(DOOR_CENTER_U, 20, 150);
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
