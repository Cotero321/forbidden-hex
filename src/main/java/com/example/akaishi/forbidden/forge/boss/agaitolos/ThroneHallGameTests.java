package com.example.akaishi.forbidden.forge.boss.agaitolos;

import com.example.akaishi.forbidden.boss.agaitolos.arena.ThroneHall;
import com.example.akaishi.forbidden.nether.worldgen.PalaceProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.Set;

/** 殿堂战场几何与王庭保护预筛的纯计算检查（不生成宫城、不改世界）。 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ThroneHallGameTests {

    private ThroneHallGameTests() {
    }

    @GameTest(template = "brewing_empty")
    public static void throneHallGeometryFollowsPalaceRotation(GameTestHelper h) {
        Set<BlockPos> seats = new HashSet<>();
        int[][] samples = {{102, 68}, {153, 135}, {128, 41}, {128, 140}, {0, 0}, {255, 255}, {94, 34}, {161, 143}};
        for (int turns = 0; turns < 4; turns++) {
            ThroneHall hall = ThroneHall.of(PalaceProtection.CORE_MIN_X, PalaceProtection.CORE_MIN_Z, turns);
            for (int[] p : samples) {
                BlockPos world = hall.toWorld(p[0], 20, p[1]);
                int[] back = hall.toLocal(world);
                h.assertTrue(back[0] == p[0] && back[1] == p[1], "Local round trip failed t=" + turns + " at " + p[0] + "," + p[1]);
                h.assertTrue(PalaceProtection.inCoreEnvelope(world.getX(), world.getY(), world.getZ()),
                        "Hall point left the palace core t=" + turns + " at " + world);
            }
            h.assertTrue(hall.inCombatCore(hall.bossStart()), "Boss start outside combat core t=" + turns);
            h.assertTrue(!hall.inCombatCore(hall.throneSeat()) && hall.onThroneDais(hall.throneSeat()),
                    "Throne seat misplaced t=" + turns);
            h.assertTrue(hall.onThroneDais(hall.throneStand()), "Throne stand outside dais t=" + turns);
            h.assertTrue(hall.inNave(hall.entry()) && hall.inNave(hall.throneSeat()), "Entry/throne outside nave t=" + turns);
            h.assertTrue(!hall.inNave(hall.toWorld(128, 20, 20)), "Point north of the nave accepted t=" + turns);
            h.assertTrue(!hall.inNave(hall.toWorld(128, 67, 100)) && !hall.inNave(hall.toWorld(128, 19, 100)),
                    "Nave height bounds wrong t=" + turns);
            h.assertTrue(hall.inCombatCore(hall.toWorld(102, 20, 68)) && !hall.inCombatCore(hall.toWorld(154, 20, 68))
                    && !hall.inCombatCore(hall.toWorld(102, 20, 136)), "Combat core is not half-open t=" + turns);
            h.assertTrue(hall.doorMaxU() - hall.doorMinU() == 16, "Door width");
            seats.add(hall.throneSeat());
        }
        h.assertTrue(seats.size() == 4, "Rotation does not move the throne: " + seats);
        h.succeed();
    }

    /**
     * 封门表的纯计算检查：逐格枚举不重不漏、全部落在长厅矩形之外（封门绝不往殿内放方块）、
     * 封门方块不在蓝图调色板里（撤封只认它，不会误拆建筑），入口在长厅内且门墙内侧可站立。
     */
    @GameTest(template = "brewing_empty")
    public static void throneHallSealTableStaysOutsideTheHall(GameTestHelper h) {
        var blueprint = com.example.akaishi.forbidden.nether.worldgen.PalaceBlueprint.get();
        var reader = blueprint.reader(0);
        ThroneHall hall = ThroneHall.of(PalaceProtection.CORE_MIN_X, PalaceProtection.CORE_MIN_Z, 0);
        Set<Long> seen = new HashSet<>();
        int[] c = new int[3];
        int expected = 0;
        for (int i = 0; i < ThroneHall.sealBoxCount(); i++) {
            int[] b = ThroneHall.sealBox(i);
            expected += (b[1] - b[0] + 1) * (b[3] - b[2] + 1) * (b[5] - b[4] + 1);
        }
        h.assertTrue(expected == ThroneHall.sealCellCount() && expected == 1134, "Seal cell count " + expected);
        int openCells = 0;
        for (int i = 0; i < ThroneHall.sealCellCount(); i++) {
            ThroneHall.sealCell(i, c);
            BlockPos world = hall.toWorld(c[0], c[1], c[2]);
            h.assertTrue(seen.add(world.asLong()), "Seal cell repeated at " + c[0] + "," + c[1] + "," + c[2]);
            h.assertTrue(!hall.inHall(world), "Seal cell inside the hall at " + c[0] + "," + c[1] + "," + c[2]);
            var state = reader.state(c[0], c[1], c[2]);
            h.assertTrue(!state.is(com.example.akaishi.forbidden.boss.agaitolos.arena.ThroneHallArena.SEAL.getBlock()),
                    "Seal block already in the blueprint");
            if (com.example.akaishi.forbidden.boss.agaitolos.arena.ThroneHallArena.passable(state)) openCells++;
        }
        h.assertTrue(openCells > 200, "Too few open seal cells: " + openCells);
        h.assertTrue(hall.inHall(hall.entry()) && hall.inHall(hall.bossStart()), "Entry/boss start outside hall");
        BlockPos e = hall.entry();
        int[] el = hall.toLocal(e);
        h.assertTrue(com.example.akaishi.forbidden.boss.agaitolos.arena.ThroneHallArena.passable(reader.state(el[0], 20, el[1]))
                && com.example.akaishi.forbidden.boss.agaitolos.arena.ThroneHallArena.passable(reader.state(el[0], 21, el[1]))
                && !com.example.akaishi.forbidden.boss.agaitolos.arena.ThroneHallArena.passable(reader.state(el[0], 19, el[1])),
                "Entry is not a standable floor cell");
        h.succeed();
    }

    @GameTest(template = "brewing_empty")
    public static void palaceProtectionEnvelopeMatchesFixedCore(GameTestHelper h) {
        h.assertTrue(PalaceProtection.CORE_MIN_X == 1920 && PalaceProtection.CORE_MIN_Z == 1920,
                "Palace centre must be (2048,2048)");
        h.assertTrue(PalaceProtection.inCoreEnvelope(1920, 96, 1920) && PalaceProtection.inCoreEnvelope(2175, 199, 2175),
                "Core corners rejected");
        h.assertTrue(!PalaceProtection.inCoreEnvelope(1919, 120, 2048) && !PalaceProtection.inCoreEnvelope(2176, 120, 2048)
                && !PalaceProtection.inCoreEnvelope(2048, 120, 1919) && !PalaceProtection.inCoreEnvelope(2048, 120, 2176),
                "Envelope leaks horizontally");
        h.assertTrue(!PalaceProtection.inCoreEnvelope(2048, 95, 2048) && !PalaceProtection.inCoreEnvelope(2048, 200, 2048),
                "Envelope leaks vertically");
        h.assertTrue(PalaceProtection.chunkInCore(new ChunkPos(120, 120))
                && PalaceProtection.chunkInCore(new ChunkPos(135, 135))
                && !PalaceProtection.chunkInCore(new ChunkPos(119, 120))
                && PalaceProtection.chunkReserved(new ChunkPos(119, 120), 16),
                "Chunk core/reservation check wrong");
        // GameTest 主世界没有宫城结构：同一坐标必须放行，证明判据依赖实际结构与维度而非仅凭矩形
        h.assertTrue(!PalaceProtection.isProtected(h.getLevel(), new BlockPos(2048, 120, 2048)),
                "Overworld coordinates protected without a palace");
        h.succeed();
    }

    /** 2026-11-25 用户确认：创造模式或管理员（权限等级 ≥ 2）亲手改方块豁免；生存普通玩家与非玩家实体不豁免。 */
    @GameTest(template = "brewing_empty")
    public static void palaceExemptionCoversCreativeAndAdminOnly(GameTestHelper h) {
        h.assertTrue(AgaitolosArenaEvents.exempt(probe(h, true, 0)), "Creative player not exempt");
        h.assertTrue(AgaitolosArenaEvents.exempt(probe(h, false, 2)), "Survival admin (level 2) not exempt");
        h.assertTrue(AgaitolosArenaEvents.exempt(probe(h, false, 4)), "Survival owner (level 4) not exempt");
        h.assertTrue(!AgaitolosArenaEvents.exempt(probe(h, false, 1)), "Level-1 survival player exempt");
        h.assertTrue(!AgaitolosArenaEvents.exempt(probe(h, false, 0)), "Survival player exempt");
        h.assertTrue(!AgaitolosArenaEvents.exempt(null), "Missing actor exempt");
        h.assertTrue(!AgaitolosArenaEvents.exempt(new net.minecraft.world.entity.item.ItemEntity(h.getLevel(), 0, 0, 0,
                net.minecraft.world.item.ItemStack.EMPTY)), "Non-player entity exempt");
        h.succeed();
    }

    private static net.minecraft.world.entity.player.Player probe(GameTestHelper h, boolean creative, int level) {
        return new net.minecraft.world.entity.player.Player(h.getLevel(), BlockPos.ZERO, 0,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "palace_exempt_probe")) {
            @Override public boolean isSpectator() { return false; }
            @Override public boolean isCreative() { return creative; }
            @Override public boolean hasPermissions(int required) { return level >= required; }
        };
    }
}
