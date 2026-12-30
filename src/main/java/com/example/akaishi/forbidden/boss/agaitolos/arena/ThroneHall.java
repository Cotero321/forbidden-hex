package com.example.akaishi.forbidden.boss.agaitolos.arena;

import com.example.akaishi.forbidden.nether.worldgen.BlueprintMetadata;
import com.example.akaishi.forbidden.nether.worldgen.PalaceBlueprint;
import com.example.akaishi.forbidden.nether.worldgen.PalacePrototypeLayout;
import net.minecraft.core.BlockPos;

import java.util.List;

/**
 * 本源王座殿的<b>殿堂战场几何</b>（完全由 FHPL v3 {@code ember_court_v3.fhpl} 内嵌元数据驱动）。
 * <p>
 * 坐标约定：宫城局部 (u, localY, v)，u 向东、v 向南，原点为宫城西北角；世界 y = localY + 96
 * （{@link PalacePrototypeLayout#ORIGIN_Y}）。整座宫城共用一个 {@code quarterTurns}，
 * 局部 ↔ 世界的换算直接复用 {@link PalacePrototypeLayout.Plan#world} / {@link PalacePrototypeLayout.Plan#source}。
 * <p>
 * 全部功能锚点、区域盒与 5 处门洞封门盒均在首次访问时惰性读取自 {@link PalaceBlueprint#metadata()}，
 * 既零硬编码，又不提前触发注册表未就绪时的蓝图加载。
 */
public record ThroneHall(PalacePrototypeLayout.Plan transform) {

    public static final int LOCAL_Y_OFFSET = PalacePrototypeLayout.ORIGIN_Y;
    /** 主殿脚面 localY 20 / 王座台脚面 localY 28 / 拱顶 localY 66（含）/ 殿内最高可达 localY 67。 */
    public static final int FEET_Y = 20 + LOCAL_Y_OFFSET;
    public static final int THRONE_FEET_Y = 28 + LOCAL_Y_OFFSET;
    public static final int CEILING_Y = 66 + LOCAL_Y_OFFSET;
    public static final int HALL_TOP_Y = 67 + LOCAL_Y_OFFSET;
    static final int DOOR_WIDTH = 16;

    /** 惰性缓存 FHPL v3 内嵌元数据中的殿堂锚点、区域盒与封门盒前缀和。 */
    private static final class MetaHolder {
        static final BlueprintMetadata META = PalaceBlueprint.get().metadata();
        static final BlueprintMetadata.Anchor THRONE_SEAT = META.requireAnchor("throne_seat");
        static final BlueprintMetadata.Anchor THRONE_STAND = META.requireAnchor("throne_stand");
        static final BlueprintMetadata.Anchor BOSS_START = META.requireAnchor("boss_start");
        static final BlueprintMetadata.Anchor ENTRY = META.requireAnchor("entry");
        static final BlueprintMetadata.Anchor ENTRANCE_APPROACH = META.requireAnchor("entrance_approach");
        static final BlueprintMetadata.Box3i COMBAT_CORE = META.requireRegion("combat_core");
        static final BlueprintMetadata.Box3i EXTENDED_ROOM = META.requireRegion("extended_room");
        static final BlueprintMetadata.Box3i NAVE = META.requireRegion("nave");
        static final BlueprintMetadata.Box3i HALL_BOUNDS = META.requireRegion("hall_bounds");
        static final BlueprintMetadata.Box3i THRONE_DAIS = META.requireRegion("throne_dais");
        static final List<BlueprintMetadata.Box3i> SEAL_BOXES = META.sealBoxes();
        static final int[] SEAL_PREFIX = buildPrefix(SEAL_BOXES);

        private static int[] buildPrefix(List<BlueprintMetadata.Box3i> boxes) {
            int[] prefix = new int[boxes.size() + 1];
            for (int i = 0; i < boxes.size(); i++) {
                prefix[i + 1] = prefix[i] + boxes.get(i).volume();
            }
            return prefix;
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

    private BlockPos toWorld(BlueprintMetadata.Anchor anchor) {
        return toWorld(anchor.u(), anchor.localY(), anchor.v());
    }

    /** 世界坐标 → 宫城局部 {u, v}。 */
    public int[] toLocal(BlockPos pos) {
        return transform.source(pos.getX(), pos.getZ());
    }

    /** 御座（开场、转阶段、大招的舞台中心）。 */
    public BlockPos throneSeat() {
        return toWorld(MetaHolder.THRONE_SEAT);
    }

    /** 站在王座前的台面，避开御座本身的碰撞箱（亦供开场过场舞台锚点复用）。 */
    public BlockPos throneStand() {
        return toWorld(MetaHolder.THRONE_STAND);
    }

    /** 开战后女王的落脚点。 */
    public BlockPos bossStart() {
        return toWorld(MetaHolder.BOSS_START);
    }

    /** 玩家入口：殿门内侧中央（越界玩家被送回这里）。 */
    public BlockPos entry() {
        return toWorld(MetaHolder.ENTRY);
    }

    /** 殿门横向跨度在局部 u 轴上的半开区间。 */
    public int doorMinU() {
        return MetaHolder.ENTRY.u() - DOOR_WIDTH / 2;
    }

    public int doorMaxU() {
        return MetaHolder.ENTRY.u() + DOOR_WIDTH / 2;
    }

    enum EntranceSection { ELSEWHERE, APPROACH, PASSAGE, INSIDE }

    EntranceSection entranceSection(BlockPos pos) {
        if (pos.getY() < FEET_Y || pos.getY() >= FEET_Y + 8) return EntranceSection.ELSEWHERE;
        int[] local = toLocal(pos);
        int doorV = MetaHolder.ENTRY.v();
        if (local[0] < doorMinU() || local[0] >= doorMaxU() || local[1] < doorV - 4 || local[1] >= doorV + 16) {
            return EntranceSection.ELSEWHERE;
        }
        if (local[1] >= doorV + 9) return EntranceSection.APPROACH;
        return local[1] >= doorV + 4 ? EntranceSection.PASSAGE : EntranceSection.INSIDE;
    }

    BlockPos entranceApproach() {
        return toWorld(MetaHolder.ENTRANCE_APPROACH);
    }

    /** 是否在王座长厅内（脚面至拱顶）。 */
    public boolean inNave(BlockPos pos) {
        return inBox(MetaHolder.NAVE, pos);
    }

    /** 战场边界：长厅矩形、脚面至殿内最高处（含山墙窗高度）。越出即视为离场。 */
    public boolean inHall(BlockPos pos) {
        return inBox(MetaHolder.HALL_BOUNDS, pos);
    }

    public boolean inExtendedRoom(BlockPos pos) {
        return inBox(MetaHolder.EXTENDED_ROOM, pos);
    }

    public boolean inCombatCore(BlockPos pos) {
        return inBox(MetaHolder.COMBAT_CORE, pos);
    }

    public boolean onThroneDais(BlockPos pos) {
        return inBox(MetaHolder.THRONE_DAIS, pos);
    }

    /** 封门格总数（含原本就是实心、不必放方块的格子）。 */
    public static int sealCellCount() {
        return MetaHolder.SEAL_PREFIX[MetaHolder.SEAL_BOXES.size()];
    }

    public static int sealBoxCount() {
        return MetaHolder.SEAL_BOXES.size();
    }

    /** 封门盒副本 {u0,u1,v0,v1,y0,y1}（localY）。 */
    public static int[] sealBox(int i) {
        return MetaHolder.SEAL_BOXES.get(i).toArray();
    }

    /** 第 index 个封门格的局部坐标，写入 out = {u, localY, v}；顺序为盒→y→v→u，确定且可续做。 */
    public static void sealCell(int index, int[] out) {
        int box = 0;
        while (MetaHolder.SEAL_PREFIX[box + 1] <= index) box++;
        BlueprintMetadata.Box3i b = MetaHolder.SEAL_BOXES.get(box);
        int k = index - MetaHolder.SEAL_PREFIX[box];
        int nu = b.maxU() - b.minU() + 1;
        int nv = b.maxV() - b.minV() + 1;
        out[0] = b.minU() + k % nu;
        out[2] = b.minV() + (k / nu) % nv;
        out[1] = b.minY() + k / (nu * nv);
    }

    private boolean inBox(BlueprintMetadata.Box3i box, BlockPos pos) {
        int localY = pos.getY() - LOCAL_Y_OFFSET;
        int[] local = toLocal(pos);
        return box.contains(local[0], localY, local[1]);
    }
}
