package com.example.akaishi.forbidden.nether.worldgen;

import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.ecology.LostTowner;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.Vec3;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import com.example.akaishi.forbidden.ember.EmberMasonry;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Shared by all chunks in one village cell. Coordinates are east, absolute Y, and
 * distance north from the descent landing. No neighbouring chunk reads or writes.
 */
final class EmberDeepLayout {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private final BlockState BASE = EmberMasonry.BRICKS.get().defaultBlockState();
    private final BlockState BEAM = EmberMasonry.BEAM.get().defaultBlockState();
    private final BlockState WORN = EmberMasonry.ERODED.get().defaultBlockState();
    private static final BlockState TILE = Blocks.DEEPSLATE_TILES.defaultBlockState();
    private static final BlockState TRIM = Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState();
    private static final BlockState GLASS = Blocks.GLASS.defaultBlockState();
    private static final BlockState LIGHT = Blocks.SHROOMLIGHT.defaultBlockState();
    private static final BlockState COPPER = Blocks.OXIDIZED_COPPER.defaultBlockState();
    private static final BlockState WOOD = Blocks.DARK_OAK_PLANKS.defaultBlockState();
    private final BlockState RAIL = EmberMasonry.WALL.get().defaultBlockState();
    private final BlockState water = UpperFluidContent.SINKING_WATER.get().defaultFluidState().createLegacyBlock();
    private final WorldGenLevel level;
    private final BlockPos site;
    private final int x0, x1, d0, d1;

    EmberDeepLayout(WorldGenLevel level, BlockPos site, ChunkPos chunk) {
        this.level = level;
        this.site = site;
        x0 = chunk.getMinBlockX() - site.getX();
        d0 = site.getZ() + 132 - chunk.getMaxBlockZ();
        x1 = x0 + 15;
        d1 = d0 + 15;
    }

    private boolean overlaps(int left, int near, int right, int far) {
        return x1 >= left && x0 <= right && d1 >= near && d0 <= far;
    }

    private BlockPos at(int x, int y, int d) {
        return new BlockPos(site.getX() + x, y, site.getZ() + 132 - d);
    }

    private void set(int x, int y, int d, BlockState state) {
        if (overlaps(x, d, x, d)) level.setBlock(at(x, y, d), state, 2);
    }

    private void fill(int xa, int ya, int da, int xb, int yb, int db, BlockState state) {
        if (!overlaps(xa, da, xb, db)) return;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = Math.max(xa, x0); x <= Math.min(xb, x1); x++) {
            for (int d = Math.max(da, d0); d <= Math.min(db, d1); d++) {
                for (int y = ya; y <= yb; y++) {
                    p.set(site.getX() + x, y, site.getZ() + 132 - d);
                    if (state != AIR || !level.isEmptyBlock(p)) level.setBlock(p, state, 2);
                }
            }
        }
    }

    private void loot(int x, int y, int d, String name) {
        if (!overlaps(x, d, x, d)) return;
        BlockPos p = at(x, y, d);
        level.setBlock(p, Blocks.CHEST.defaultBlockState(), 2);
        if (level.getBlockEntity(p) instanceof RandomizableContainerBlockEntity chest) {
            chest.setLootTable(new ResourceLocation("forbidden_hex", "chests/ember_" + name),
                    Mth.getSeed(p) ^ level.getSeed());
        }
    }

    void build() {
        if (d1 >= 86) city();
        if (d0 <= 208) roads();
        if (overlaps(-36, 8, 36, 89)) tomb();
    }

    // Site is at (8,8) within its chunk. Include the optional crypt in the same reservation.
    static boolean campChunk(int dx, int dz) {
        return dz == 8 && dx >= -3 && dx <= 0
                || dx == -3 && dz >= 4 && dz <= 7
                || dz >= 4 && dz <= 5 && dx >= -4 && dx <= -1;
    }

    void camp() {
        int landing = site.getY() - 47, turn = landing - 20, y = turn - 18;
        approach(landing, -48, turn);
        route(-48, turn, 6, -48, y, 48, true);
        coveredBend(-48, turn);
        returnMarker(-46, turn, 6, Direction.EAST);
        if (!overlaps(-60, 48, -10, 68)) return;

        chamber(-60, y, 48, -36, y+10, 68);
        fill(-50, y+1, 48, -46, y+5, 48, AIR);
        returnMarker(-48, y, 50, Direction.SOUTH);
        for (int x : new int[]{-56, -40}) {
            for (int d : new int[]{51, 64}) {
                fill(x, y+1, d, x, y+9, d, BEAM);
                set(x, y+4, d, LIGHT);
            }
            fill(x-2, y+5, 51, x+2, y+5, 64, WOOD);
            fill(x-1, y+1, 53, x+1, y+1, 53, WOOD);
        }
        fill(-59, y+1, 62, -56, y+2, 66, WORN);
        fill(-55, y+1, 63, -54, y+1, 65, WORN);
        fill(-52, y+1, 56, -52, y+1, 60, WOOD);
        fill(-46, y+1, 56, -46, y+1, 60, WOOD);
        set(-49, y+1, 58, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false));
        set(-41, y+1, 63, Blocks.CRAFTING_TABLE.defaultBlockState());
        loot(-39, y+1, 63, "waystation");
        // The failed excavation is the end of the road. Only a side entrance can open.
        for (int i = 0; i < 3; i++)
            fill(-52+i, y+1, 64+i, -44-i, y+1+i, 67, Blocks.COBBLED_DEEPSLATE.defaultBlockState());
        if (net.minecraft.util.RandomSource.create(level.getSeed() ^ Mth.getSeed(site)).nextInt(3) == 0)
            sideCrypt(y);
    }

    private void sideCrypt(int y) {
        route(-36, y, 58, -24, y-3, 58, true);
        y -= 3;
        chamber(-24, y, 49, -10, y+8, 67);
        fill(-24, y+1, 56, -24, y+4, 60, AIR);
        for (int d : new int[]{52, 64}) {
            for (int x : new int[]{-21, -17}) {
                fill(x-1, y+1, d-1, x+1, y+1, d+1, WORN);
                fill(x, y+2, d-1, x, y+2, d+1, TRIM);
            }
            set(-19, y+7, d, LIGHT);
        }
        fill(-15, y+1, 50, -15, y+7, 66, TILE);
        fill(-15, y+1, 57, -15, y+3, 59, AIR);
        set(-11, y+4, 58, LIGHT);
        loot(-12, y+1, 58, "tomb");
    }

    private void approach(int landing, int x, int y) {
        route(0, landing, 6, x, y, 6, true);
        fill(-3, landing+1, 4, 0, landing+5, 9, AIR);
        marker(-2, landing, 6, Direction.WEST);
        returnMarker(0, landing, 8, Direction.NORTH);
    }

    private void coveredBend(int x, int y) {
        chamber(x-3, y, 3, x+3, y+6, 9);
        fill(x+3, y+1, 4, x+3, y+5, 8, AIR);
        fill(x-2, y+1, 9, x+2, y+5, 9, AIR);
        set(x, y, 6, LIGHT);
    }

    private void roads() {
        // Open two connected galleries under the village. The west basin is sealed on all sides.
        fill(-46, -128, 30, 46, -91, 109, AIR);
        for (int x : new int[]{-24, 0, 24}) {
            fill(x-3, -140, 65, x+3, -85, 74, BASE);
            fill(x-5, -121, 63, x+5, -119, 76, TRIM);
            fill(x-5, -104, 63, x+5, -102, 76, TRIM);
        }
        chamber(-88, -172, 126, -22, -126, 206);
        fill(-87, -171, 127, -23, -158, 205, Blocks.LAVA.defaultBlockState());
        chamber(22, -187, 126, 88, -126, 206);
        for (int d = 134; d < 200; d += 24) {
            fill(-42, -171, d-1, -38, -150, d+1, BASE);
            fill(36, -186, d-3, 44, -151, d+3, Blocks.AMETHYST_BLOCK.defaultBlockState());
            for (int i = 0; i < 9; i++) {
                fill(-42, -151 + i / 3, d-i, -38, -149, d+i, TILE);
            }
        }

        int landing = site.getY() - 47;
        approach(landing, -62, -88);
        route(-62, -88, 6, -62, -100, 38, true);
        route(-62, -100, 38, 40, -100, 38, false);
        route(-40, -122, 102, 40, -122, 102, false);
        for (int s : new int[]{-1, 1}) {
            int a = s * 40, b = s * 76;
            route(a, -100, 38, a, -122, 102, false);
            route(a, -122, 102, a, -147, 164, false);
            route(a, -147, 164, a, -147, 196, false);
            route(a, -147, 196, b, -147, 196, false);
            route(b, -147, 196, b, -184, 36, true);
            route(b, -184, 36, 0, -184, 36, true);
            for (int d : new int[]{38, 102, 164, 196})
                junction(a, d == 38 ? -100 : d == 102 ? -122 : -147, d);
            junction(b, -147, 196);
            junction(b, -184, 36);
            // Covered bridge refuge, open down its axis.
            fill(a-5, -148, 159, a+5, -147, 169, BASE);
            for (int side : new int[]{-4,4}) for (int end : new int[]{159,169}) {
                fill(a+side, -146, end, a+side, -140, end, TRIM);
            }
            fill(a-5, -140, 158, a+5, -140, 170, TILE);
            set(a, -141, 164, LIGHT);
            loot(a+4, -146, 164, s < 0 ? "tomb" : "excavation");
        }
        coveredBend(-62, -88);
        junction(-62, -100, 38);
        route(40, -100, 38, 40, -100, 29, false);
        route(40, -100, 29, 64, -100, 29, true);
        junction(40, -100, 38);
        junction(40, -100, 29);
        junction(61, -100, 29);
        if (overlaps(-10, 41, 10, 59)) wayside();
        if (overlaps(-69, 150, -43, 178)) foundry();
        if (overlaps(43, 154, 67, 174)) surveyShaft();
        if (overlaps(-20,102,20,146)) bastion();
        // Lay the signs after all junctions have resurfaced their floors.
        returnMarker(-60, -88, 6, Direction.EAST);
        returnMarker(-62, -100, 36, Direction.SOUTH);
        returnMarker(42, -100, 29, Direction.EAST);
        for (int s : new int[]{-1, 1}) {
            int a = s * 40, b = s * 76;
            Direction outward = s < 0 ? Direction.WEST : Direction.EAST;
            marker(a, -100, 40, Direction.NORTH);
            returnMarker(a-2, -100, 38, Direction.WEST);
            marker(a, -122, 104, Direction.NORTH);
            returnMarker(a, -122, 100, Direction.SOUTH);
            marker(a + 2*s, -147, 196, outward);
            returnMarker(a, -147, 194, Direction.SOUTH);
            marker(b, -147, 194, Direction.SOUTH);
            returnMarker(b - 2*s, -147, 196, outward.getOpposite());
            marker(b - 2*s, -184, 36, outward.getOpposite());
            returnMarker(b, -184, 38, Direction.NORTH);
        }
    }

    private void bastion() {
        // The two great basins start at |x|=22. Leave their outer walls intact.
        chamber(-20,-123,109,20,-101,146);
        fill(-19,-122,110,19,-122,145,TILE);
        route(0,-122,102,0,-122,112,true);
        junction(0,-122,102);
        fill(-2,-121,102,2,-117,112,AIR);
        marker(0,-122,104,Direction.NORTH);
        returnMarker(0,-122,113,Direction.SOUTH);
        for (int s : new int[]{-1,1}) {
            int x = s*15;
            fill(x-1,-122,113,x+1,-113,142,BASE);
            fill(x-2,-113,113,x+2,-113,142,WORN);
            for (int d = 114; d <= 142; d += 2) set(x+s*2,-112,d,TRIM);
            for (int d : new int[]{115,140}) {
                chamber(x-3,-122,d-3,x+3,-107,d+3);
                fill(x-3*s,-121,d-1,x-3*s,-118,d+1,AIR);
                fill(x-2,-113,d-2,x+2,-113,d+2,TILE);
                for (int end : new int[]{-3,3}) fill(x-1,-112,d+end,x+1,-109,d+end,AIR);
                fill(x-3*s,-112,d-1,x-3*s,-109,d+1,AIR);
                fill(x+2*s,-121,d,x+2*s,-111,d,Blocks.LADDER.defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, s > 0 ? Direction.WEST : Direction.EAST));
                set(x,-108,d,LIGHT);
                set(x,-114,d,LIGHT);
            }
            for (int d : new int[]{121,127,133}) {
                fill(s*10,-121,d,s*10,-116,d,BEAM);
                set(s*10,-117,d,LIGHT);
                fill(Math.min(6*s,10*s),-116,d,Math.max(6*s,10*s),-116,d,WOOD);
                fill(s*8,-121,d,s*8,-121,d+2,Blocks.DARK_OAK_SLAB.defaultBlockState());
            }
            loot(x,-121,140,"waystation");
        }
        for (int d : new int[]{115,140}) {
            fill(-11,-113,d-1,11,-113,d+1,WORN);
            for (int side : new int[]{-1,1}) fill(-11,-112,d+2*side,11,-112,d+2*side,RAIL);
            for (int x : new int[]{-5,5}) {
                fill(x-1,-121,d-1,x+1,-114,d+1,TRIM);
                set(x,-117,d-1,LIGHT);
            }
        }
        fill(-3,-121,141,3,-120,143,BASE);
        fill(-3,-121,140,3,-121,140,WORN);
        set(0,-119,142,Blocks.CARTOGRAPHY_TABLE.defaultBlockState());
        loot(2,-119,142,"foundry");
    }

    private void wayside() {
        fill(-10,-102,41,10,-100,59,TILE);
        fill(-10,-99,41,10,-91,59,AIR);
        for (int x : new int[]{-9,9}) {
            fill(x,-129,43,x,-92,44,BASE);
            fill(x,-129,56,x,-92,57,BASE);
            fill(x,-99,45,x,-98,55,TRIM);
        }
        fill(-10,-92,43,10,-92,58,TILE);
        fill(-9,-99,57,9,-95,57,BASE);
        fill(-6,-97,57,6,-96,57,GLASS);
        fill(-7,-99,49,-4,-99,49,WOOD);
        fill(4,-99,49,7,-99,49,WOOD);
        set(0,-99,51,Blocks.CAMPFIRE.defaultBlockState());
        for (int x : new int[]{-6,6}) set(x,-93,50,LIGHT);
        loot(-7,-99,55,"waystation");
    }

    private void foundry() {
        fill(-69,-149,150,-45,-147,178,EmberMasonry.SINTER.get().defaultBlockState());
        fill(-46,-147,162,-43,-147,166,TILE);
        fill(-46,-146,162,-43,-142,166,AIR);
        for (int x : new int[]{-67,-48}) for (int d : new int[]{152,165,176}) {
            fill(x-1,-172,d-1,x+1,-136,d+1,BASE);
            set(x,-141,d,LIGHT);
        }
        fill(-69,-136,150,-46,-135,178,TRIM);
        for (int d : new int[]{150,178}) fill(-69,-146,d,-46,-146,d,RAIL);
        fill(-69,-146,150,-69,-146,178,RAIL);
        fill(-64,-147,154,-64,-147,174,Blocks.LAVA.defaultBlockState());
        fill(-63,-146,154,-63,-146,174,RAIL);
        for (int d : new int[]{155,159,169,173}) {
            set(-60,-146,d,Blocks.BLAST_FURNACE.defaultBlockState());
            set(-58,-146,d,Blocks.CAULDRON.defaultBlockState());
            fill(-54,-146,d,-52,-146,d,TRIM);
            set(-53,-145,d,Blocks.ANVIL.defaultBlockState());
        }
        loot(-57,-146,152,"foundry");
        loot(-57,-146,176,"foundry");
    }

    private void surveyShaft() {
        fill(43,-147,162,50,-147,166,TILE);
        fill(43,-146,162,50,-142,166,AIR);
        for (int y : new int[]{-180,-147}) {
            fill(49,y-1,154,67,y,174,TILE);
            for (int x : new int[]{49,67}) fill(x,y+1,154,x,y+1,174,RAIL);
            for (int d : new int[]{154,174}) fill(49,y+1,d,67,y+1,d,RAIL);
        }
        fill(49,-146,162,49,-146,166,AIR);
        fill(54,-179,164,54,-148,164,AIR);
        for (int y : new int[]{-180,-147}) {
            fill(53,y,163,55,y,165,COPPER);
            set(54,y,164,EmberMasonry.HOIST.get().defaultBlockState());
            set(53,y,164,LIGHT);
        }
        for (int x : new int[]{51,65}) for (int d : new int[]{156,172}) {
            fill(x,-186,d,x,-140,d,BEAM);
            for (int y=-177;y<-140;y+=6) set(x,y,d,LIGHT);
        }
        fill(57,-179,163,57,-146,163,BASE);
        fill(57,-179,162,57,-147,162,Blocks.LADDER.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LadderBlock.FACING,net.minecraft.core.Direction.SOUTH));
        fill(61,-179,159,61,-179,169,Blocks.AMETHYST_BLOCK.defaultBlockState());
        loot(63,-179,164,"excavation");
    }

    private void chamber(int x, int y, int d, int x2, int y2, int d2) {
        chamber(x, y, d, x2, y2, d2, y+1);
    }

    private void chamber(int x, int y, int d, int x2, int y2, int d2, int clearFrom) {
        fill(x, y, d, x2, y, d2, BASE);
        fill(x, y2, d, x2, y2, d2, BASE);
        fill(x, y, d, x, y2, d2, BASE);
        fill(x2, y, d, x2, y2, d2, BASE);
        fill(x, y, d, x2, y2, d, BASE);
        fill(x, y, d2, x2, y2, d2, BASE);
        fill(x+1, clearFrom, d+1, x2-1, y2-1, d2-1, AIR);
    }

    private void marker(int x, int y, int d, Direction heading) {
        set(x, y, d, EmberMasonry.waystone(heading, false));
    }

    private void returnMarker(int x, int y, int d, Direction heading) {
        set(x, y, d, EmberMasonry.waystone(heading, true));
    }

    private void junction(int x, int y, int d) {
        fill(x-3, y-1, d-3, x+3, y, d+3, TILE);
        fill(x-3, y+1, d-3, x+3, y+5, d+3, AIR);
        set(x, y, d, LIGHT);
    }

    static BlockState stair(Direction uphill) {
        return EmberMasonry.STAIRS.get().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, uphill);
    }

    private void route(int x, int y, int d, int tx, int ty, int td, boolean sealed) {
        int dx = Integer.signum(tx - x), dd = Integer.signum(td - d);
        int span = Math.abs(tx - x) + Math.abs(td - d);
        if (!overlaps(Math.min(x, tx)-3, Math.min(d, td)-3, Math.max(x, tx)+3, Math.max(d, td)+3)) return;
        for (int i = 0; i <= span; i++) {
            int h = y + (ty-y) * Mth.clamp(i-3, 0, span-6) / (span-6);
            int u = x + i*dx, v = d + i*dd;
            int a = Math.abs(dd)*3, b = Math.abs(dx)*3;
            fill(u-a, h-1, v-b, u+a, h, v+b, TILE);
            fill(u-a, h+1, v-b, u+a, h+5, v+b, AIR);
            for (int sign : new int[]{-1,1}) {
                int edge = u+sign*a, side = v+sign*b;
                if (sealed) fill(edge, h+1, side, edge, h+5, side, i % 7 == 0 ? TRIM : GLASS);
                else set(edge, h+1, side, RAIL);
            }
            if (sealed) fill(u-a, h+6, v-b, u+a, h+6, v+b, BASE);
            // Replace the high edge of each drop. Keep both shoulders and the flat junctions.
            int next = y + (ty-y) * Mth.clamp(i-2, 0, span-6) / (span-6);
            if (next < h) {
                Direction uphill = dx == 0 ? (dd > 0 ? Direction.SOUTH : Direction.NORTH)
                        : (dx > 0 ? Direction.WEST : Direction.EAST);
                fill(u-a/3, h, v-b/3, u+a/3, h, v+b/3, stair(uphill));
                if (i % 7 == 0) set(u+2*a/3, h, v+2*b/3, LIGHT);
            } else if (i % 7 == 0) set(u, h, v, LIGHT);
        }
    }

    private void tomb() {
        chamber(-36, -185, 9, 35, -172, 62);
        fill(-36, -184, 33, 35, -184, 39, TILE);
        fill(-36, -183, 34, 35, -179, 38, AIR);
        for (int s : new int[]{-1, 1}) {
            for (int x : new int[]{12, 20, 28}) {
                int c = x * s;
                chamber(c-4, -184, 19, c+4, -177, 29);
                fill(c-1, -183, 29, c+1, -181, 29, AIR);
                fill(c, -183, 21, c, -182, 24, TRIM);
                set(c, -178, 25, LIGHT);
                if (x == 20) loot(c+2, -183, 22, "tomb");
            }
            for (int d = 30; d < 51; d += 5) {
                if (d == 35) continue;
                fill(s*8, -184, d, s*8, -173, d, TRIM);
                set(s*8, -180, d, LIGHT);
            }
            fill(s*6, -183, 45, s*6, -176, 49, Blocks.CHISELED_DEEPSLATE.defaultBlockState());
        }
        fill(-35, -184, 30, 34, -184, 60, TILE);
        for (int i = -30; i <= 30; i += 6) set(i, -184, 36, LIGHT);
        route(0, -184, 36, 0, -198, 60, true);
        route(0, -198, 60, 0, -214, 86, true);
        junction(0, -184, 36);
        junction(0, -198, 60);
        junction(0, -214, 86);
        marker(0, -184, 38, Direction.NORTH);
        marker(0, -214, 88, Direction.NORTH);
        returnMarker(-2, -184, 36, Direction.WEST);
        returnMarker(2, -184, 36, Direction.EAST);
        returnMarker(0, -214, 84, Direction.SOUTH);
        drain();
    }

    private void drain() {
        // A stepped channel follows the east wall of the covered approach. Cap each
        // step so flowing sinking water cannot enter the stairs or the city gate.
        for (int d = 63; d <= 85; d++) {
            int y = -198 - 16 * Mth.clamp(d - 63, 0, 20) / 20;
            fill(3, y-4, d, 7, y+3, d, WORN);
            if (d == 63 || d == 85) continue;
            fill(4, y-2, d, 6, y, d, water);
            fill(4, y+1, d, 6, y+2, d, AIR);
            fill(3, y, d, 3, y+3, d, d % 5 == 0 ? TRIM : GLASS);
            set(5, y+3, d, d % 5 == 0 ? LIGHT : COPPER);
        }
    }

    private void city() {
        // The terrace and water below -221 replace every interior block in their first pass.
        chamber(-96, -244, 86, 95, -197, 245, -221);
        // Flood the southern docks only. Keep the city approach and archive above a solid terrace.
        fill(-95, -243, 87, 94, -222, 156, BASE);
        fill(-95, -243, 157, 94, -222, 244, water);
        fill(-95, -224, 156, 94, -222, 156, WORN);
        for (int x : new int[]{-96,95}) fill(x, -224, 157, x, -222, 244, WORN);
        fill(-95, -222, 87, 94, -222, 156, TILE);
        fill(-4, -222, 86, 4, -214, 153, BASE);
        fill(-72, -215, 146, 72, -214, 154, BASE);
        for (int d = 93; d <= 146; d += 9) {
            set(0, -214, d, LIGHT);
            for (int s : new int[]{-1,1}) {
                fill(s*4, -213, d, s*4, -208, d, TRIM);
                set(s*4, -207, d, LIGHT);
            }
        }
        for (int x = -72; x <= 72; x += 8) {
            fill(x, -221, 146, x, -215, 146, TRIM);
            fill(x, -221, 154, x, -215, 154, TRIM);
            set(x, -214, 150, LIGHT);
        }
        // Arcaded city gate.
        for (int x : new int[]{-6, 6}) fill(x-1, -221, 90, x+1, -201, 95, TRIM);
        fill(-8, -203, 89, 8, -201, 96, COPPER);
        fill(-8, -200, 89, 8, -200, 96, EmberMasonry.SLAB.get().defaultBlockState());
        for (int x : new int[]{-4,4}) {
            fill(x, -204, 90, x, -204, 95, EmberMasonry.STAIRS.get().defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, x < 0 ? Direction.WEST : Direction.EAST)
                    .setValue(BlockStateProperties.HALF, net.minecraft.world.level.block.state.properties.Half.TOP));
        }
        for (int x : new int[]{-72,-46,-22,22,46,72}) {
            for (int d : new int[]{104,128}) {
                int h = 5 + Math.floorMod(x*3 + d/2, 8);
                chamber(x-7, -222, d-7, x+7, -222+h, d+7);
                fill(x-1, -221, d+7, x+1, -219, d+7, AIR);
                fill(x-4, -220, d-7, x+4, -219, d-7, GLASS);
                if (h > 8) fill(x-8, -222+h, d-8, x+8, -222+h, d+8, COPPER);
                else fill(x-3, -222+h, d-3, x+2, -222+h, d+2, AIR);
                set(x, -223+h, d, LIGHT);
                furnish(x, d, h);
            }
        }
        lowerStreets();
        // Terrace ramps from both ends of the upper street.
        for (int s : new int[]{-1,1}) {
            for (int i = 0; i < 16; i++) {
                int x = 60*s, y = -214-(i+1)/2;
                fill(x-2, -222, 145-i, x+2, y, 145-i, BASE);
                set(x, y, 145-i, i%5 == 0 ? LIGHT : TILE);
            }
            // Keep the lower warehouse street open under the elevated ramp.
            fill(60*s-2, -221, 137, 60*s+2, -219, 139, AIR);
        }
        archive();
        tower();
        market();
        dock();
        if (overlaps(-80,163,-20,223)) waterworks();
        BlockPos origin = at(0, 0, 0);
        for (LostTowner.Route route : LostTowner.Route.values()) {
            BlockPos home = route.start(origin);
            if (!new ChunkPos(home).equals(new ChunkPos(at(x0, 0, d0)))) continue;
            var resident = AkaishiForbiddenEntities.LOST_TOWNER.get().create(level.getLevel());
            if (resident == null) continue;
            resident.setPos(Vec3.atBottomCenterOf(home));
            resident.setUUID(UUID.nameUUIDFromBytes(("forbidden_hex:lost:" + level.getSeed() + ":" + home.asLong())
                    .getBytes(StandardCharsets.UTF_8)));
            resident.bind(route, origin);
            resident.finalizeSpawn(level, level.getCurrentDifficultyAt(home), MobSpawnType.STRUCTURE, null, null);
            level.addFreshEntity(resident);
        }
    }

    private void waterworks() {
        // Side channel west of the market. Its submerged intakes face the open harbour.
        fill(-40,-223,184,-20,-222,188,TILE);
        for (int x : new int[]{-76,-58,-40}) {
            fill(x-2,-224,165,x+2,-222,221,WORN);
            for (int d = 166; d <= 220; d += 9) {
                fill(x,-243,d,x,-223,d,BASE);
                set(x,-222,d,LIGHT);
            }
            for (int s : new int[]{-3,3}) {
                fill(x+s,-235,166,x+s,-222,221,BASE);
                fill(x+s,-231,175,x+s,-227,179,GLASS);
            }
        }
        for (int x : new int[]{-67,-49}) {
            fill(x-5,-235,166,x+5,-235,221,WORN);
            for (int d : new int[]{169,205,218}) {
                fill(x-5,-234,d,x+5,-222,d,COPPER);
                // Stagger the two sluice openings; the walkways above remain continuous.
                int low = d == 205 ? -230 : -234;
                fill(x-2,low,d,x+2,low+3,d,water);
                fill(x-5,-221,d,x-5,-216,d,BEAM);
                fill(x+5,-221,d,x+5,-216,d,BEAM);
                fill(x-5,-216,d,x+5,-216,d,COPPER);
                for (int a : new int[]{-3,3})
                    fill(x+a,-221,d,x+a,-217,d,Blocks.CHAIN.defaultBlockState());
                set(x,-217,d,LIGHT);
            }
        }
        for (int d : new int[]{169,205,218}) {
            fill(-78,-222,d-1,-38,-222,d+1,WORN);
            for (int x : new int[]{-76,-58,-40}) set(x,-222,d,LIGHT);
        }
        // Dry service room with submerged viewing windows and a ladder beside the access hatch.
        chamber(-61,-233,182,-55,-216,194);
        for (int x : new int[]{-61,-55}) {
            fill(x,-231,184,x,-227,192,GLASS);
            fill(x,-221,185,x,-218,187,AIR);
        }
        fill(-60,-222,183,-56,-222,193,TILE);
        for (int d : new int[]{182,194}) fill(-59,-221,d,-57,-218,d,AIR);
        fill(-76,-222,185,-40,-222,187,TILE);
        fill(-60,-232,193,-60,-221,193,Blocks.LADDER.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
        set(-58,-217,188,LIGHT);
        set(-58,-223,188,LIGHT);
        loot(-57,-232,185,"waterworks");
    }

    // The gate causeway divides the lower terrace. Each half has its own route up to the high street.
    private void lowerStreets() {
        for (int sign : new int[]{-1, 1}) {
            int spine = 60 * sign;
            for (int d : new int[]{115, 138}) {
                for (int n = 8; n <= 83; n++) {
                    int x = n * sign;
                    fill(x, -222, d-1, x, -222, d+1, WORN);
                    if (n % 10 == 0) set(x, -222, d, LIGHT);
                }
            }
            for (int d = 114; d <= 139; d++) {
                fill(spine-2, -222, d, spine+2, -222, d, WORN);
                if (d % 6 == 0) set(spine, -222, d, LIGHT);
            }
            for (int n : new int[]{22, 46, 72}) {
                int x = n * sign;
                for (int d : new int[]{104, 128}) {
                    fill(x-1, -222, d+7, x+1, -222, d+10, WORN);
                    set(x, -222, d+8, LIGHT);
                    for (int side : new int[]{-2, 2}) fill(x+side, -221, d+7, x+side, -218, d+7, BEAM);
                    fill(x-2, -218, d+7, x+2, -218, d+7, COPPER);
                }
            }
        }
    }

    private void furnish(int x, int d, int h) {
        if (!overlaps(x-7, d-7, x+7, d+7)) return;
        int y = -221;
        for (int a : new int[]{-5,5}) for (int b : new int[]{-5,5}) {
            fill(x+a, y, d+b, x+a, y+h-2, d+b, BEAM);
            set(x+a, y+2, d+b, LIGHT);
        }
        if (d == 104 && x == -22) {
            // School: central aisle, writing desks, slate board and a wall of books.
            fill(x-4, y+1, d-6, x+4, y+3, d-6, Blocks.POLISHED_DEEPSLATE.defaultBlockState());
            fill(x-6, y, d-4, x-6, y+2, d+3, Blocks.BOOKSHELF.defaultBlockState());
            set(x, y, d-4, Blocks.LECTERN.defaultBlockState());
            for (int a : new int[]{-3,3}) for (int b : new int[]{-2,1,4}) {
                fill(x+a-1, y, d+b, x+a+1, y, d+b, WOOD);
                fill(x+a-1, y, d+b+1, x+a+1, y, d+b+1, Blocks.DARK_OAK_SLAB.defaultBlockState());
            }
        } else if (d == 104 && x == 22) {
            // The bath is recessed into solid terrace fill. The rim remains level with the door.
            fill(x-5, y-2, d-5, x+5, y-1, d+3, WORN);
            for (int a : new int[]{-3,3}) {
                fill(x+a-1, y-1, d-4, x+a+1, y-1, d+2, water);
                fill(x+a-1, y, d+5, x+a+1, y, d+5, EmberMasonry.SLAB.get().defaultBlockState());
                set(x+a, y, d-5, Blocks.CAULDRON.defaultBlockState());
                set(x+a, y-2, d-1, LIGHT);
            }
        } else if (d == 128 && Math.abs(x) == 72) {
            for (int a : new int[]{-4,4}) for (int b : new int[]{-2,2}) {
                fill(x+a-1, y, d+b, x+a+1, y, d+b, WOOD);
                set(x+a, y+1, d+b, Blocks.BARREL.defaultBlockState());
                set(x+a+1, y+1, d+b, Blocks.BARREL.defaultBlockState());
                fill(x+a-1, y+2, d+b, x+a+1, y+2, d+b, Blocks.DARK_OAK_SLAB.defaultBlockState());
            }
            set(x-4, y, d-4, Blocks.CARTOGRAPHY_TABLE.defaultBlockState());
        } else {
            int side = x < 0 ? -1 : 1;
            int kitchen = x + side*4, bunk = x - side*4;
            fill(kitchen, y, d-3, kitchen, y, d+2, WOOD);
            set(kitchen, y, d, Blocks.SMOKER.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, side == 1 ? Direction.WEST : Direction.EAST));
            set(kitchen, y+1, d+2, Blocks.FLOWER_POT.defaultBlockState());
            fill(bunk-1, y, d-3, bunk+1, y, d, Blocks.DARK_OAK_SLAB.defaultBlockState());
            fill(bunk-1, y, d-4, bunk+1, y, d-4, WOOD);
            fill(x-1, y, d+1, x+1, y, d+1, WOOD);
            for (int a : new int[]{-1,1}) set(x+a, y, d+2, Blocks.DARK_OAK_SLAB.defaultBlockState());
            set(x, y+1, d+1, Blocks.FLOWER_POT.defaultBlockState());
        }
        if (d == 128) loot(x+4, y, d-4, "city");
    }

    private void archive() {
        chamber(-56, -214, 141, -32, -199, 159);
        fill(-32, -213, 148, -32, -208, 152, AIR);
        fill(-56, -213, 148, -56, -208, 152, AIR);
        for (int d : new int[]{143,144,156,157}) {
            fill(-54, -213, d, -34, -210, d, Blocks.BOOKSHELF.defaultBlockState());
            fill(-54, -207, d, -34, -206, d, GLASS);
        }
        for (int x : new int[]{-50,-44,-38}) {
            set(x, -214, 150, LIGHT);
            set(x, -213, 153, Blocks.LECTERN.defaultBlockState());
        }
        if (overlaps(-44, 153, -44, 153)) {
            BlockPos lastPage = at(-44, -213, 153);
            level.setBlock(lastPage, Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.HAS_BOOK, true), 2);
            if (level.getBlockEntity(lastPage) instanceof LecternBlockEntity lectern) {
                var book = new ItemStack(Items.WRITTEN_BOOK);
                var tag = book.getOrCreateTag();
                tag.putString("title", "最后一次报时");
                tag.putString("author", "旧港守钟人");
                var pages = new ListTag();
                pages.add(StringTag.valueOf(Component.Serializer.toJson(Component.literal(
                        "钟响三次，先送孩子上井。\n\n记住，井绳不要收。"))));
                tag.put("pages", pages);
                lectern.setBook(book);
            }
        }
        loot(-53, -213, 146, "city");
    }

    private void tower() {
        chamber(37, -231, 143, 51, -198, 157);
        fill(37, -223, 157, 51, -222, 157, WORN);
        fill(37, -203, 157, 51, -203, 157, EmberMasonry.CARVED.get().defaultBlockState());
        fill(37, -214, 143, 51, -214, 157, TILE);
        fill(37, -213, 148, 51, -209, 152, AIR);
        fill(38, -202, 144, 50, -202, 156, TILE);
        // Switchback stairs rise six blocks on each flight, with a connecting platform.
        for (int i = 0; i <= 6; i++) {
            fill(40+i, -214+i, 144, 40+i, -214+i, 146, i == 0 ? WOOD : stair(Direction.EAST));
            fill(46-i, -208+i, 154, 46-i, -208+i, 156, i == 0 ? WOOD : stair(Direction.WEST));
        }
        fill(47, -208, 144, 49, -208, 156, WOOD);
        fill(41, -202, 154, 49, -202, 156, AIR);
        fill(39, -202, 154, 39, -202, 156, WOOD);
        for (int x : new int[]{37,51}) fill(x, -201, 145, x, -199, 155, GLASS);
        fill(39, -201, 143, 49, -199, 143, GLASS);
        fill(39, -201, 157, 49, -199, 157, GLASS);
        set(44, -202, 150, LIGHT);
        set(44, -201, 150, Blocks.BELL.defaultBlockState());
        loot(42, -213, 148, "city");
    }

    private void market() {
        for (int i = 0; i < 16; i++) {
            int y = -214 - (i+1)/2;
            fill(-3, y-1, 155+i, 3, y, 155+i, TILE);
        }
        fill(-21, -224, 171, 20, -222, 202, TILE);
        for (int x : new int[]{-16,-7,7,16}) {
            for (int d : new int[]{176,188,198}) {
                for (int a : new int[]{-2,2}) fill(x+a, -221, d, x+a, -218, d, WOOD);
                fill(x-1, -221, d, x+1, -221, d, WOOD);
                fill(x-3, -217, d-2, x+3, -217, d+2, d == 188 ? COPPER : TRIM);
                set(x, -218, d, LIGHT);
            }
        }
        fill(20, -223, 184, 42, -222, 188, TILE);
        loot(-11, -221, 180, "city");
        loot(12, -221, 192, "city");
    }

    private void dock() {
        fill(24, -223, 189, 59, -222, 212, WOOD);
        for (int x : new int[]{25,58}) for (int d : new int[]{190,210}) {
            fill(x, -243, d, x, -209, d, BEAM);
            set(x, -208, d, LIGHT);
        }
        fill(25, -209, 190, 58, -209, 192, COPPER);
        fill(25, -209, 208, 58, -209, 210, COPPER);
        fill(30, -223, 208, 34, -222, 212, water);
        // A continuous flooded hold. Each inverted cup is sealed on all faces except the bottom.
        fill(25, -241, 204, 60, -240, 232, TILE);
        for (int x : new int[]{32,42,52}) {
            for (int d : new int[]{217,227}) {
                fill(x-3, -236, d-3, x+3, -231, d+3, COPPER);
                fill(x-2, -236, d-2, x+2, -232, d+2, AIR);
                set(x, -231, d, LIGHT);
                set(x, -240, d, LIGHT);
            }
        }
        for (int x : new int[]{28,56}) {
            fill(x-1, -239, 209, x+1, -238, 211, WOOD);
            loot(x, -237, 210, x == 56 ? "cargo_pattern" : "cargo");
        }
    }
}
