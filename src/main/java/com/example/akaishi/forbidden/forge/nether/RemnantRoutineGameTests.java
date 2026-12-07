package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.nether.ecology.*;
import com.example.akaishi.forbidden.nether.worldgen.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.UUID;

@GameTestHolder("forbidden_hex") @PrefixGameTestTemplate(false)
public final class RemnantRoutineGameTests {
    private RemnantRoutineGameTests() { }

    @GameTest(template="source_altar_empty")
    public static void habitatTagCoversActualG14BiomesAndRejectsLowerBiomes(GameTestHelper h) {
        var tag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BIOME,
                new net.minecraft.resources.ResourceLocation("forbidden_hex", "remnant_settlement_habitat"));
        var registry = h.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        for (String prefix : new String[]{"nether/", "nether/g11f_v1/"}) {
            for (String name : new String[]{"ashen_meadow", "duskroot_woodland", "cinder_hills", "soullight_hollows", "obsidian_tables"}) {
                var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BIOME,
                        new net.minecraft.resources.ResourceLocation("forbidden_hex", prefix + name));
                h.assertTrue(registry.getHolderOrThrow(key).is(tag), "Actual upper biome missing from resident habitat: " + key);
            }
            for (String name : new String[]{"ash_caverns", "rootbound_caves", "sulfur_rifts"}) {
                var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BIOME,
                        new net.minecraft.resources.ResourceLocation("forbidden_hex", prefix + name));
                h.assertTrue(!registry.getHolderOrThrow(key).is(tag), "Lower biome was admitted to resident habitat: " + key);
            }
        }
        h.succeed();
    }

    private static WitheredRemnantEntity resident(GameTestHelper h) {
        var entity = AkaishiForbiddenEntities.WITHERED_REMNANT.get().create(h.getLevel());
        h.assertTrue(entity != null, "Resident factory failed");
        BlockPos feet = h.absolutePos(new BlockPos(5, 3, 5));
        entity.setPos(Vec3.atBottomCenterOf(feet));
        entity.setNoGravity(true);
        entity.bindSettlement(feet, feet, feet, feet, RemnantRoutine.Profession.ARTISAN);
        return entity;
    }

    private static MerchantOffers fixtureOffers() {
        var offers = new MerchantOffers();
        // Test fixtures only, not a substitute for the asset-backed production currency.
        offers.add(new MerchantOffer(new ItemStack(Items.STICK, 2), new ItemStack(Items.FLINT), 8, 0, 0));
        return offers;
    }

    private static void installFixture(WitheredRemnantEntity entity, MerchantOffers offers) {
        // AbstractVillager.overrideOffers is a no-op in MC1.20.1, not a server fixture setter.
        entity.getOffers().clear();
        entity.getOffers().addAll(offers);
    }

    @GameTest(template="source_altar_empty")
    public static void loadedRoutineRetainsQuotaAndCooldownAcrossReload(GameTestHelper h) {
        var routine = new RemnantRoutine();
        h.assertTrue(routine.scheduled(0) == RemnantRoutine.Activity.WATCH, "Wrong cycle start");
        for (int i=0; i<2400; i++) routine.tick(false);
        h.assertTrue(routine.scheduled(0) == RemnantRoutine.Activity.WORK && !routine.readyToRestock(),
                "Time alone granted work or stock");
        for (int i=0; i<RemnantRoutine.WORK_REQUIRED; i++) routine.tick(true);
        h.assertTrue(routine.readyToRestock(), "Safe work failed to enable stock");
        routine.didRestock();
        var restored = new RemnantRoutine();
        restored.load(routine.save());
        h.assertTrue(restored.save().equals(routine.save()) && !restored.readyToRestock(),
                "Reload reset work/quota/cooldown");
        for (int i=0; i<RemnantRoutine.RESTOCK_INTERVAL; i++) restored.tick(true);
        h.assertTrue(restored.readyToRestock(), "Loaded work and interval failed to allow second stock");
        restored.didRestock();
        for (int i=0; i<RemnantRoutine.RESTOCK_INTERVAL; i++) restored.tick(true);
        h.assertTrue(!restored.readyToRestock(), "Third refill bypassed the two-per-cycle bound");
        h.succeed();
    }

    @GameTest(template="source_altar_empty")
    public static void malformedRoutineAndForeignDimensionCannotCreateStockOrAnchors(GameTestHelper h) {
        var entity = resident(h);
        CompoundTag save = entity.saveWithoutId(new CompoundTag());
        save.putString("RemnantHomeDimension", "minecraft:the_end");
        save.putString("RemnantProfession", "invalid");
        var bad = new CompoundTag();
        bad.putInt("CycleTick", Integer.MAX_VALUE); bad.putInt("WorkTicks", -1);
        bad.putInt("Restocks", Integer.MAX_VALUE); bad.putInt("RestockCooldown", Integer.MAX_VALUE);
        save.put("RemnantRoutine", bad);
        entity.load(save);
        CompoundTag actual = entity.saveWithoutId(new CompoundTag());
        var routine = actual.getCompound("RemnantRoutine");
        h.assertTrue(entity.home() == null && !actual.contains("RemnantWork") && !actual.contains("RemnantRefuge"),
                "Foreign-dimension home/work/refuge survived");
        h.assertTrue(entity.profession() == RemnantRoutine.Profession.GROCER
                && routine.getInt("CycleTick") == 23999 && routine.getInt("WorkTicks") == 0
                && routine.getInt("Restocks") == 2 && routine.getInt("RestockCooldown") == 6000,
                "Malformed routine escaped bounds");
        h.succeed();
    }

    @GameTest(template="source_altar_empty",timeoutTicks=100)
    public static void workstationDwellRefillsOnceAndReloadCannotRefillAgain(GameTestHelper h) {
        h.setBlock(new BlockPos(5,2,5), Blocks.STONE);
        h.setBlock(new BlockPos(6,3,5), Blocks.CRAFTING_TABLE);
        var entity = resident(h);
        var save = entity.saveWithoutId(new CompoundTag());
        var progress = new CompoundTag();
        progress.putInt("CycleTick", 3000); progress.putInt("WorkTicks", 599);
        save.put("RemnantRoutine", progress);
        entity.load(save);
        var offers = fixtureOffers(); offers.get(0).setToOutOfStock(); installFixture(entity, offers);
        h.getLevel().addFreshEntity(entity);
        h.runAtTickTime(15, () -> {
            h.assertTrue(offers.get(0).getUses() == 0, "Legal safe workstation did not restock");
            var state = entity.saveWithoutId(new CompoundTag()).getCompound("RemnantRoutine");
            h.assertTrue(state.getInt("Restocks") == 1 && state.getInt("RestockCooldown") > 5900,
                    "Restock quota or interval was not consumed");
            offers.get(0).setToOutOfStock();
            var reloaded = resident(h); reloaded.load(entity.saveWithoutId(new CompoundTag()));
            h.assertTrue(reloaded.getOffers().get(0).getUses() == 8,
                    "Reload silently reset exhausted offers");
        });
        h.runAtTickTime(35, () -> {
            try { h.assertTrue(offers.get(0).getUses() == 8, "Restock interval was bypassed"); }
            finally { entity.discard(); }
            h.succeed();
        });
    }

    @GameTest(template="source_altar_empty",timeoutTicks=100)
    public static void destroyedWorkstationDoesNotGrantRestock(GameTestHelper h) {
        h.setBlock(new BlockPos(5,2,5), Blocks.STONE);
        var entity = resident(h);
        var save = entity.saveWithoutId(new CompoundTag());
        var progress = new CompoundTag();
        progress.putInt("CycleTick", 3000); progress.putInt("WorkTicks", 600);
        save.put("RemnantRoutine", progress); entity.load(save);
        var offers = fixtureOffers(); offers.get(0).setToOutOfStock(); installFixture(entity, offers);
        h.getLevel().addFreshEntity(entity);
        h.runAtTickTime(45, () -> {
            try { h.assertTrue(offers.get(0).getUses() == 8, "Missing workstation replenished stock"); }
            finally { entity.discard(); }
            h.succeed();
        });
    }

    @GameTest(template="source_altar_empty")
    public static void staleTraderCannotCloseAnotherMerchantsMenu(GameTestHelper h) {
        var former = resident(h); installFixture(former, fixtureOffers());
        var current = resident(h); installFixture(current, fixtureOffers());
        ServerPlayer player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "remnant-owner"));
        player.getInventory().clearContent();
        try {
            player.containerMenu = new MerchantMenu(1, player.getInventory(), former);
            former.setTradingPlayer(player);
            var actual = new MerchantMenu(2, player.getInventory(), current);
            player.containerMenu = actual; current.setTradingPlayer(player);
            former.interruptTrading();
            h.assertTrue(player.containerMenu == actual && current.getTradingPlayer() == player && !former.isTrading(),
                    "Stale merchant closed another merchant's live session");
        } finally {
            player.containerMenu.removed(player); player.containerMenu = player.inventoryMenu;
            current.setTradingPlayer(null); player.getInventory().clearContent();
        }
        h.succeed();
    }

    @GameTest(template="source_altar_empty")
    public static void completedTradeConsumesOnceAndCloseReturnsOnlyRemainder(GameTestHelper h) {
        var entity = resident(h); var offers = fixtureOffers(); installFixture(entity, offers);
        ServerPlayer player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "remnant-buyer"));
        player.getInventory().clearContent(); player.setPos(entity.position()); h.getLevel().players().add(player);
        try {
            var menu = new MerchantMenu(1, player.getInventory(), entity);
            player.containerMenu = menu; entity.setTradingPlayer(player); menu.setSelectionHint(0);
            menu.getSlot(0).set(new ItemStack(Items.STICK, 5));
            h.assertTrue(menu.getSlot(2).getItem().is(Items.FLINT), "Trade did not expose the actual result");
            ItemStack result = menu.getSlot(2).remove(1); menu.getSlot(2).onTake(player, result);
            player.getInventory().add(result);
            h.assertTrue(offers.get(0).getUses() == 1 && menu.getSlot(0).getItem().getCount() == 3,
                    "Trade did not consume exactly one price/use");
            entity.interruptTrading();
            h.assertTrue(player.getInventory().countItem(Items.FLINT) == 1 && player.getInventory().countItem(Items.STICK) == 3,
                    "Closing after purchase lost or duplicated input/result");
        } finally {
            player.containerMenu.removed(player); player.containerMenu = player.inventoryMenu;
            player.getInventory().clearContent(); h.getLevel().players().remove(player);
        }
        h.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void settlementSlotsUseAuthoredUpperFloorsAndNoLowerSlots(GameTestHelper h) {
        for (int sign : new int[]{-1,1}) {
            var passage = new T1PassageLayout.Plan(-24, 40, 95, 150, sign, 0);
            var program = new HashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
            for (var kind : NetherSettlementLayout.Kind.V1_MODULES)
                program.putAll(new NetherSettlementLayout(new NetherSettlementLayout.Plan(passage, kind)).blocks());
            int slots = 0;
            for (var kind : NetherSettlementLayout.Kind.V1_MODULES) {
                var plan = new NetherSettlementLayout.Plan(passage, kind);
                var slot = RemnantSettlementPopulation.slot(plan);
                if (slot == null) continue;
                slots++;
                if (slot.profession() != RemnantRoutine.Profession.ARTISAN) {
                    var work = RemnantSettlementPopulation.slot(plan, false).work();
                    var house = new NetherSettlementLayout(plan).blocks();
                    boolean nextToBarrel = false;
                    for (var direction : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                        var side = house.get(work.relative(direction));
                        nextToBarrel |= side != null && side.is(Blocks.BARREL);
                    }
                    h.assertTrue(nextToBarrel && !house.get(work.below()).isAir()
                            && house.get(work).isAir() && house.get(work.above()).isAir(),
                            "House without a stall lacks a usable workstation: " + kind);
                }
                h.assertTrue(plan.upper() && slot.home().getY() == passage.upper(), "Lower module received a resident");
                for (var point : new BlockPos[]{slot.home(), slot.work(), slot.meeting(), slot.refuge()}) {
                    h.assertTrue(slot.home().distSqr(point) <= 1024 && program.containsKey(point.below())
                            && !program.get(point.below()).isAir() && program.get(point).isAir()
                            && program.get(point.above()).isAir(), "Unsafe authored anchor: " + kind + '/' + point);
                }
            }
            h.assertTrue(slots == 3, "A settlement must have three bounded resident slots");
            var west = RemnantSettlementPopulation.slot(new NetherSettlementLayout.Plan(passage, NetherSettlementLayout.Kind.WEST_HOME));
            var east = RemnantSettlementPopulation.slot(new NetherSettlementLayout.Plan(passage, NetherSettlementLayout.Kind.EAST_HOME));
            var artisan = RemnantSettlementPopulation.slot(new NetherSettlementLayout.Plan(passage, NetherSettlementLayout.Kind.STORE));
            h.assertTrue(west.meeting().distSqr(east.meeting()) <= 4
                            && west.meeting().distSqr(artisan.meeting()) <= 4
                            && east.meeting().distSqr(artisan.meeting()) <= 4,
                    "Authored social anchors cannot share the interaction area");
        }
        h.succeed();
    }

    @GameTest(template="brewing_empty", timeoutTicks=320)
    public static void twoResidentsWalkFromOppositeSidesIntoSocialRange(GameTestHelper h) {
        // The shared GameTest world contains fluid tests. A nominally empty template
        // does not isolate this route from outside flow; seal the actual dry fixture.
        for (int x=0; x<12; x++) for (int z=0; z<12; z++) {
            h.setBlock(new BlockPos(x,2,z), Blocks.STONE);
            for(int y=3;y<=8;y++)h.setBlock(new BlockPos(x,y,z),
                    x==0||x==11||z==0||z==11||y==8?Blocks.STONE:Blocks.AIR);
        }
        var left = resident(h); var right = resident(h);
        var pair = new WitheredRemnantEntity[]{left,right};
        for (int i=0; i<2; i++) {
            var entity = pair[i];
            BlockPos home = h.absolutePos(new BlockPos(i == 0 ? 1 : 9,3,5));
            BlockPos meeting = h.absolutePos(new BlockPos(i == 0 ? 4 : 6,3,5));
            entity.setNoGravity(false); entity.setPos(Vec3.atBottomCenterOf(home));
            entity.bindSettlement(home,home,meeting,home,RemnantRoutine.Profession.GROCER);
            var save = entity.saveWithoutId(new CompoundTag());
            save.getCompound("RemnantRoutine").putInt("CycleTick",12500);
            entity.load(save); h.getLevel().addFreshEntity(entity);
        }
        h.runAtTickTime(10,()->{
            for(int x=1;x<=9;x++)for(int y=3;y<=4;y++)
                h.assertTrue(h.getLevel().getFluidState(h.absolutePos(new BlockPos(x,y,5))).isEmpty(),"Social walking fixture contains fluid");
        });
        h.runAtTickTime(240, () -> {
            try {
                h.assertTrue(left.activity() == RemnantRoutine.Activity.SOCIAL
                                && right.activity() == RemnantRoutine.Activity.SOCIAL,
                        "Pair did not reach social anchors: left=" + left.activity() + '/' + left.position()
                                + ", right=" + right.activity() + '/' + right.position()
                                + ", home=" + left.home() + '/' + right.home());
                h.assertTrue(left.distanceToSqr(right) <= 16
                                && left.getBoundingBox().inflate(4).intersects(right.getBoundingBox()),
                        "Stopping early left the two social partners outside interaction range");
            } finally { left.discard(); right.discard(); }
            h.succeed();
        });
    }

    @GameTest(template="source_altar_empty", timeoutTicks=780)
    public static void residentReturnsFromMeetingThroughAuthoredHouseToRefuge(GameTestHelper h) {
        checkAuthoredHouseReturn(h,false);
    }

    @GameTest(template="source_altar_empty", timeoutTicks=780)
    public static void residentOutsideRearWallReturnsAcrossOpenGround(GameTestHelper h) {
        checkAuthoredHouseReturn(h,true);
    }

    /** First fluid inside the template box (local coords), or null. The shared GameTest world contains fluid tests. */
    private static String firstFluidInFixture(GameTestHelper h) {
        for (int y=3; y<=13; y++) for (int x=0; x<24; x++) for (int z=0; z<24; z++) {
            var local = new BlockPos(x,y,z);
            var abs = h.absolutePos(local);
            if (!h.getLevel().getFluidState(abs).isEmpty())
                return local.toShortString()+"/"+h.getLevel().getBlockState(abs);
        }
        return null;
    }

    private static void checkAuthoredHouseReturn(GameTestHelper h,boolean behindWall) {
        var passage = new T1PassageLayout.Plan(20,-8,95,150,-1,0);
        var plan = new NetherSettlementLayout.Plan(passage,NetherSettlementLayout.Kind.WEST_HOME);
        var slot = RemnantSettlementPopulation.slot(plan);
        int yShift = 3 - passage.upper();
        // Empty structure templates do not clear terrain left by the generator or earlier batches.
        for (int x=0; x<24; x++) for (int z=0; z<28; z++) {
            h.setBlock(new BlockPos(x,2,z),Blocks.STONE);
            for (int y=3; y<=13; y++) h.setBlock(new BlockPos(x,y,z),Blocks.AIR);
        }
        new NetherSettlementLayout(plan).blocks().forEach((pos,state) -> h.setBlock(pos.offset(0,yShift,0),state));
        // The shared GameTest world contains fluid tests; falling water from neighbouring fixtures reached this
        // route (water[level=8] at local 0,3,0). Seal the scanned box with a stone shell on the four sides and the top.
        for (int y=3; y<=14; y++) for (int x=-1; x<=24; x++) for (int z=-1; z<=28; z++) {
            boolean wall = x==-1||x==24||z==-1||z==28;
            if (wall || y==14) h.setBlock(new BlockPos(x,y,z),Blocks.STONE);
        }
        var entity = resident(h);
        BlockPos home=h.absolutePos(slot.home().offset(0,yShift,0)), refuge=h.absolutePos(slot.refuge().offset(0,yShift,0));
        entity.setNoGravity(false);
        entity.setPos(Vec3.atBottomCenterOf(h.absolutePos(behindWall
                ? slot.home().offset(1,yShift,6) : slot.meeting().offset(0,yShift,0))));
        entity.bindSettlement(home,home,h.absolutePos(slot.meeting().offset(0,yShift,0)),refuge,RemnantRoutine.Profession.GROCER);
        var save=entity.saveWithoutId(new CompoundTag());
        save.getCompound("RemnantRoutine").putInt("CycleTick",17000);
        entity.load(save); h.getLevel().addFreshEntity(entity);
        // Fail at the first tick fluid enters the fixture, so a swimming resident is reported as a fluid leak
        // (with its position) instead of a misleading pathing failure 400 ticks later.
        for (int t : new int[]{1,100,200,290}) {
            int checkTick=t;
            h.runAtTickTime(t, () -> {
                var fluid=firstFluidInFixture(h);
                h.assertTrue(fluid==null,"Fluid entered the resident route fixture at tick "+checkTick+": "+fluid
                        +", resident="+entity.position());
            });
        }
        var trace = new java.util.ArrayList<String>();
        for (int t=300; t<400; t+=5) {
            int sampleTick=t;
            h.runAtTickTime(t, () -> {
                var path=entity.getNavigation().getPath();
                String node="none";
                if(path!=null && !path.isDone()) {
                    var n=path.getNextNode();
                    node=n.x+","+n.y+","+n.z+"#"+path.getNextNodeIndex();
                }
                trace.add(sampleTick+":"+entity.position()+" yaw="+entity.getYRot()+" node="+node+" delta="+entity.getDeltaMovement());
            });
        }
        // Recorded steady progress is ~0.048 blocks/tick at the intended walking pace.
        // This authored route needs more than 400 ticks, including turns and the doorway.
        h.runAtTickTime(700, () -> {
            try {
                h.assertTrue(entity.activity()==RemnantRoutine.Activity.REST
                                && refuge.distToCenterSqr(entity.position())<=4.0,
                        "Resident failed to enter authored house/refuge: "+entity.activity()+'/'+entity.position()
                                +", home="+home+", refuge="+refuge
                                +", path="+(entity.getNavigation().getPath()==null ? "null"
                                : entity.getNavigation().getPath().getTarget()+"/reachable="+entity.getNavigation().getPath().canReach()
                                +"/next="+(entity.getNavigation().getPath().isDone()?"done":entity.getNavigation().getPath().getNextEntityPos(entity))
                                +"/index="+entity.getNavigation().getPath().getNextNodeIndex()
                                +"/nodes="+entity.getNavigation().getPath().getNodeCount())
                                +", onGround="+entity.onGround()+", collision="+entity.horizontalCollision
                                +", wanted="+entity.getMoveControl().hasWanted()+'/'+entity.getMoveControl().getWantedX()
                                +'/'+entity.getMoveControl().getWantedY()+'/'+entity.getMoveControl().getWantedZ()
                                +", speed="+entity.getSpeed()+", input="+entity.xxa+'/'+entity.zza
                                +", delta="+entity.getDeltaMovement()+", yaw="+entity.getYRot()
                                +", forwardClear="+h.getLevel().noCollision(entity,entity.getBoundingBox().move(0,0,0.7))
                                +", feet="+h.getLevel().getBlockState(entity.blockPosition().south())
                                +", head="+h.getLevel().getBlockState(entity.blockPosition().south().above())
                                +", trace="+trace);
            } finally { entity.discard(); }
            h.succeed();
        });
    }
}
