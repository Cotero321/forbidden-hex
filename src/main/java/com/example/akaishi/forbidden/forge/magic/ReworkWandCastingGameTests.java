package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.api.sanity.SanityServices;
import com.example.akaishi.forbidden.block.AkaishiForbiddenBlocks;
import com.example.akaishi.forbidden.block.entity.AkaishiInscriptionTableBlockEntity;
import com.example.akaishi.forbidden.item.AkaishiMagicItems;
import com.example.akaishi.forbidden.item.MagicCoreItem;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.*;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.menu.AkaishiInscriptionTableMenu;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.wand.*;
import com.mojang.authlib.GameProfile;
import java.math.BigInteger;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.*;

/** 法杖接入（2026-11-27）：右键只施放 SemanticVersion=3 新核并走新执行器；旧核与未接入词在付费前拒绝、不扣费。 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkWandCastingGameTests {
    private ReworkWandCastingGameTests() {}
    private record Rig(ServerPlayer player,ItemStack wand) {}
    private static final String TIP="forbidden_hex_wand_tip_copper",HANDLE="forbidden_hex_wand_handle_wood",CORE="forbidden_hex_wand_core_string";
    // Larger than any tested price: SAN has no main pool, so a shortfall would be paid as SAN at price/100.
    private static final int EXTRA=1000;

    @GameTest(template="brewing_empty",timeoutTicks=200)
    public static void wand_casts_a_new_core_through_the_rework_executor(GameTestHelper h){
        Rig rig=rig(h,core(MagicSource.SAN,"愈"));
        rig.player().setHealth(10);
        boolean opened=use(h,rig);
        if(!opened){cleanup(rig);h.fail("Wand did not open a rework session for a version-3 core");return;}
        String[] verdict={null};
        h.onEachTick(()->{
            if(verdict[0]!=null)return;
            ReworkServerSessions.advance(rig.player());
            if(rig.player().getHealth()<=10.001f)return;
            // Judge once and clean up once: succeedWhen retries every tick and must not see a discarded player.
            try{
                var extra=WandItem.extraExact(rig.wand(),MagicSource.SAN);var san=SanityServiceImpl.state(rig.player());
                if(extra.compareTo(ExactValue.of(EXTRA))>=0)verdict[0]="Heal landed but the wand pool was not charged: "+extra;
                else if(san==null||!san.sanExact().equals(ExactValue.of(100)))verdict[0]="SAN was spent or converted: "+(san==null?"no state":san.sanExact());
                else verdict[0]="";
            }catch(RuntimeException error){verdict[0]="Judge threw "+error;}
            finally{cleanup(rig);}
        });
        h.succeedWhen(()->{h.assertTrue(verdict[0]!=null,"Heal has not landed yet");h.assertTrue(verdict[0].isEmpty(),verdict[0]);});
    }
    @GameTest(template="brewing_empty")
    public static void wand_refuses_a_legacy_core_without_charge(GameTestHelper h){
        ItemStack legacy=MagicCoreItem.blank(MagicSource.SAN);
        ListTag words=new ListTag(),inks=new ListTag();words.add(StringTag.valueOf("beng"));inks.add(StringTag.valueOf("chi"));
        legacy.getOrCreateTag().put(MagicCoreItem.WORDS_TAG,words);legacy.getOrCreateTag().put(MagicCoreItem.WORD_INKS_TAG,inks);
        refusedWithoutCharge(h,rig(h,legacy),"Legacy core");
    }
    @GameTest(template="brewing_empty")
    public static void wand_refuses_an_incompatible_word_combination_before_payment(GameTestHelper h){
        refusedWithoutCharge(h,rig(h,core(MagicSource.SAN,"投击贯返")),"Core with incompatible piercing and return");
    }
    @GameTest(template="brewing_empty")
    public static void wand_merges_an_explicit_default_delivery_out_of_the_ink_map(GameTestHelper h){
        // 投 is 击's default delivery: normalization drops it, so its slot ink must not reach the compiler.
        Rig rig=rig(h,core(MagicSource.SAN,"投击"));
        try{
            h.assertTrue(use(h,rig),"投击 core was refused: the merged 投 slot leaked into wordInks or routing failed");
            h.assertTrue(MagicStates.state(rig.player()).reworkSessions().busy(),"No rework session after a consumed right-click");
            h.succeed();
        }finally{cleanup(rig);}
    }

    @GameTest(template="brewing_empty",timeoutTicks=85)
    public static void mixed_ink_engraving_sockets_and_casts_with_the_paid_bindings(GameTestHelper h) {
        BlockPos tablePos=new BlockPos(1,1,1);
        h.setBlock(tablePos,AkaishiForbiddenBlocks.INSCRIPTION_TABLE.get());
        BlockPos base=h.absolutePos(tablePos);
        var table=(AkaishiInscriptionTableBlockEntity)h.getLevel().getBlockEntity(base);
        int z=(base.getZ() & ~15)+3;
        int terrain=h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,base.getX(),z+4);
        Vec3 origin=new Vec3(base.getX()+.5,Math.max(base.getY()+125,terrain+32),z+.5);
        Rig rig=nativeRig(h,ItemStack.EMPTY,origin);
        ServerPlayer player=rig.player();
        MagicStates.state(player).setLevel(6);
        for (String label : List.of("击", "投", "连", "渐")) {
            MagicStates.state(player).unlockWord(wordId(label));
        }
        player.moveTo(base.getX()+.5,base.getY()+1,base.getZ()+.5,0,0);
        table.setItem(AkaishiInscriptionTableBlockEntity.CORE_SLOT,MagicCoreItem.blank(MagicSource.SAN));
        table.setItem(AkaishiInscriptionTableBlockEntity.BRUSH_SLOT,new ItemStack(AkaishiMagicItems.magicBrush.get()));
        var menu=new AkaishiInscriptionTableMenu(1,player.getInventory(),table);
        var star=new ItemStack(AkaishiMagicItems.inks().get("xing").get());
        var gale=new ItemStack(AkaishiMagicItems.inks().get("ju").get());
        star.setDamageValue(star.getMaxDamage()-5);
        gale.setDamageValue(gale.getMaxDamage()-5);
        table.setItem(AkaishiInscriptionTableBlockEntity.MAIN_INK_SLOT,star);
        table.setItem(AkaishiInscriptionTableBlockEntity.MAIN_INK_SLOT+1,gale);
        menu.broadcastChanges();
        h.assertTrue(table.inkChargeOf("xing")==5&&table.inkChargeOf("ju")==5&&table.inkChargeOf("chi")==0,
                "Mixed ink stock did not come from the two bottles");
        h.assertTrue(menu.clickMenuButton(player,AkaishiInscriptionTableMenu.BUTTON_TARGET_BASE+2),
                "Could not select 你 independently of a word or ink slot");
        putDraft(h,menu,player,1,"击","xing");
        putDraft(h,menu,player,0,"投","chi");
        putDraft(h,menu,player,2,"连","ju");
        putDraft(h,menu,player,3,"渐","ju");
        h.assertTrue(menu.clickMenuButton(player,AkaishiInscriptionTableMenu.BUTTON_ENGRAVE),"Engrave button refused");
        var product=table.getItem(AkaishiInscriptionTableBlockEntity.PRODUCT_SLOT).copy();
        h.assertTrue(!product.isEmpty()&&MagicCoreItem.semanticVersion(product)==MagicCoreItem.REWORK_VERSION,
                "Mixed ink engraving did not produce a v3 core");
        h.assertTrue(MagicCoreItem.rawTargetWord(product).equals(wordId("你"))
                &&MagicCoreItem.rawWord(product,0).equals(wordId("投"))
                &&MagicCoreItem.rawInk(product,0).isEmpty()&&MagicCoreItem.rawInk(product,1).equals("xing")
                &&MagicCoreItem.rawInk(product,2).equals("ju")&&MagicCoreItem.rawInk(product,3).equals("ju"),
                "Product did not preserve the target and effective ink bindings");
        h.assertTrue(table.inkChargeOf("xing")==4&&table.inkChargeOf("ju")==4&&table.inkChargeOf("chi")==0
                &&table.getItem(AkaishiInscriptionTableBlockEntity.BRUSH_SLOT).getDamageValue()==1,
                "Engraving did not spend exactly one charge per effective ink");
        h.assertTrue(!menu.quickMoveStack(player,AkaishiInscriptionTableBlockEntity.PRODUCT_SLOT).isEmpty(),
                "Could not take the engraved core");
        var selection=Objects.requireNonNull(WandSelectionService.open(player));
        int coreSlot=selection.candidates().stream().filter(candidate->ItemStack.matches(candidate.stack(),product))
                .findFirst().orElseThrow().slot();
        h.assertTrue(WandSelectionService.confirm(player,selection.token(),coreSlot).success()
                &&ItemStack.matches(WandItem.spell(rig.wand()),product)
                &&player.getInventory().getItem(coreSlot).isEmpty(),"Wheel service did not transfer the exact core");

        player.moveTo(origin.x,origin.y,origin.z,0,0);
        List<DamageSource> hits=new ArrayList<>();
        Cow target=new Cow(EntityType.COW,h.getLevel()) {
            @Override public boolean hurt(DamageSource source,float amount) {
                boolean landed=super.hurt(source,amount);
                if (landed&&source.getEntity()==player) hits.add(source);
                return landed;
            }
        };
        target.setNoAi(true);
        target.setNoGravity(true);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        target.setHealth(100);
        target.moveTo(origin.x,player.getEyeY()-target.getBbHeight()/2,origin.z+4,0,0);
        h.assertTrue(h.getLevel().addFreshEntity(target)&&h.getLevel().getEntity(target.getUUID())==target,
                "Mixed ink target is not tracked");

        var spell=new ReworkSpellNormalizer.Request(List.of(wordId("你"),wordId("投"),wordId("击"),wordId("连"),wordId("渐")));
        var profile=ReworkWandProfile.of(TIP,HANDLE,CORE);
        var mixed=Map.of(wordId("击"),"xing",wordId("连"),"ju",wordId("渐"),"ju");
        var uniform=Map.of(wordId("击"),"xing",wordId("连"),"xing",wordId("渐"),"xing");
        var expected=ReworkPlanCompiler.compile(new ReworkPlanCompiler.Request(spell,profile,MagicSource.SAN.id(),
                mixed,Map.of(),0,0,ExactValue.ONE,false,Set.of()));
        var allStar=ReworkPlanCompiler.compile(new ReworkPlanCompiler.Request(spell,profile,MagicSource.SAN.id(),
                uniform,Map.of(),0,0,ExactValue.ONE,false,Set.of()));
        h.assertTrue(expected.cooldownTicks()!=allStar.cooldownTicks()
                &&!expected.price().totalPriceU().equals(allStar.price().totalPriceU()),
                "Mixed fixtures must distinguish actual structure ink from the effect ink");
        var state=MagicStates.state(player);
        h.assertTrue(use(h,rig),"Right-click refused the engraved core");
        var session=Objects.requireNonNull(state.reworkSessions().current());
        boolean[] checked={false};
        boolean[] checkedFamilyCooldown={false};
        h.onEachTick(()->{
            if (player.isRemoved()) return;
            ReworkServerSessions.advance(player);
            if (hits.size()==3 && checked[0] && !checkedFamilyCooldown[0] && !state.reworkSessions().busy()) {
                long now=ReworkServerSessions.clock(player);
                var readiness=state.reworkCooldowns().readiness(now,expected.cooldownKeys());
                if (readiness.sharedLockRemainingTicks()==0
                        && readiness.effectRemainingTicks().values().stream().anyMatch(ticks->ticks>0)) {
                    var original=WandItem.spell(rig.wand()).copy();
                    var replacement=original.copy();
                    var tag=replacement.getOrCreateTag();
                    for (String key:List.of(MagicCoreItem.WORDS_TAG,MagicCoreItem.WORD_INKS_TAG)) {
                        var slots=tag.getList(key,net.minecraft.nbt.Tag.TAG_STRING);
                        slots.set(2,StringTag.valueOf(""));
                        slots.set(3,StringTag.valueOf(""));
                    }
                    var alternate=ReworkCorePlans.preview(rig.wand(),replacement).plan();
                    h.assertTrue(alternate!=null&&alternate.cooldownKeys().equals(expected.cooldownKeys()),
                            "Replacement must be a valid strike core in the same delivery family");
                    WandItem.setSpell(rig.wand(),replacement);
                    var paid=WandItem.extraExact(rig.wand(),MagicSource.SAN);
                    var cooldown=state.reworkCooldowns().snapshot();
                    try {
                        h.assertTrue(!use(h,rig)&&paid.equals(WandItem.extraExact(rig.wand(),MagicSource.SAN))
                                &&cooldown.equals(state.reworkCooldowns().snapshot())&&!state.reworkSessions().busy(),
                                "Same-family replacement bypassed cooldown or spent resources after shared recovery");
                        checkedFamilyCooldown[0]=true;
                    } finally {
                        WandItem.setSpell(rig.wand(),original);
                    }
                }
            }
            if (checked[0]||session.purchasedPackages()==0) return;
            var cooldown=state.reworkCooldowns().snapshot();
            h.assertTrue(cooldown.entries().equals(List.of(new ReworkCooldownLedger.Entry(expected.cooldownKeys().get(0),
                    session.readyTick()+expected.cooldownTicks()))),"Mixed ink cooldown did not match the authoritative deadline");
            var paid=WandItem.extraExact(rig.wand(),MagicSource.SAN);
            h.assertTrue(!use(h,rig)&&paid.equals(WandItem.extraExact(rig.wand(),MagicSource.SAN))
                    &&state.reworkSessions().current()==session,"Refused cast on cooldown spent resources or replaced the session");
            checked[0]=true;
        });
        h.runAfterDelay(60,()->{
            try {
                h.assertTrue(checked[0]&&session.purchasedPackages()==1,"Mixed cast did not buy one package");
                h.assertTrue(checkedFamilyCooldown[0],"No family-only cooldown check after the final hit");
                var expectedPrice=ExactValue.of(expected.price().totalPriceU(),BigInteger.ONE);
                h.assertTrue(ExactValue.of(EXTRA).subtract(WandItem.extraExact(rig.wand(),MagicSource.SAN)).equals(expectedPrice)
                        &&SanityServiceImpl.state(player).sanExact().equals(ExactValue.of(100)),"Mixed cast paid the wrong amount");
                h.assertTrue(hits.size()==3&&hits.stream().allMatch(source->source.is(ReworkDamageTypes.INK_TYPES.get("xing"))),
                        "Expected three actual hits with the strike word's ink, got "+hits);
                h.assertTrue(table.inkChargeOf("xing")==4&&table.inkChargeOf("ju")==4,"Casting spent table ink");
                h.succeed();
            } finally {
                target.discard();
                cleanup(rig);
            }
        });
    }

    @GameTest(template="brewing_empty")
    public static void wand_refuses_malformed_out_of_slot_target_before_payment(GameTestHelper h) {
        ItemStack invalid=core(MagicSource.SAN,"击");
        invalid.getOrCreateTag().putString(MagicCoreItem.TARGET_WORD_TAG,wordId("破"));
        refusedWithoutCharge(h,rig(h,invalid),"Non-target rune in TargetWord");
        ItemStack duplicate=core(MagicSource.SAN,"你击");
        MagicCoreItem.setTargetWord(duplicate.getOrCreateTag(),wordId("他"));
        refusedWithoutCharge(h,rig(h,duplicate),"Two target storage locations");
    }

    private static String wordId(String label) {
        return ReworkWordCatalog.byLabel(label).id();
    }

    private static void putDraft(GameTestHelper h,AkaishiInscriptionTableMenu menu,ServerPlayer player,
                                 int slot,String label,String ink) {
        int inkIndex=new ArrayList<>(menu.unlockedInks()).indexOf(ink);
        int wordIndex=new ArrayList<>(menu.unlockedWords()).indexOf(wordId(label));
        h.assertTrue(inkIndex>=0&&wordIndex>=0
                &&menu.clickMenuButton(player,AkaishiInscriptionTableMenu.BUTTON_INK_BASE+inkIndex)
                &&menu.clickMenuButton(player,AkaishiInscriptionTableMenu.BUTTON_SLOT_BASE+slot)
                &&menu.clickMenuButton(player,AkaishiInscriptionTableMenu.BUTTON_WORD_BASE+wordIndex),
                "Could not draft "+label+" with "+ink);
    }

    @GameTest(template="brewing_empty",timeoutTicks=90)
    public static void charge_can_release_immediately_at_base_strength(GameTestHelper h) {
        checkCharge(h,0,0);
    }

    @GameTest(template="brewing_empty",timeoutTicks=90)
    public static void half_charge_uses_server_ticks_for_paid_budget(GameTestHelper h) {
        checkCharge(h,15,15);
    }

    @GameTest(template="brewing_empty",timeoutTicks=100)
    public static void a_held_full_charge_keeps_its_thirty_tick_cap(GameTestHelper h) {
        checkCharge(h,44,30);
    }

    @GameTest(template="brewing_empty",timeoutTicks=100)
    public static void full_charge_dissipates_after_thirty_more_ticks_without_cost(GameTestHelper h) {
        Rig rig=rig(h,core(MagicSource.SAN,"投击蓄"));
        ServerPlayer player=rig.player();
        h.assertTrue(use(h,rig)&&player.isUsingItem(),"Charge hold did not start");
        h.onEachTick(()->{ if(!player.isRemoved()) ReworkServerSessions.advance(player); });
        h.runAfterDelay(59,()->h.assertTrue(player.isUsingItem(),"Full charge dissipated early"));
        h.runAfterDelay(61,()->{
            try {
                h.assertTrue(!player.isUsingItem()&&!ReworkWandCasting.isCharging(player),"Full charge remained active");
                rig.wand().getItem().releaseUsing(rig.wand(),h.getLevel(),player,0);
                assertUnpaid(h,rig);
                h.succeed();
            } finally { cleanup(rig); }
        });
    }

    @GameTest(template="brewing_empty")
    public static void changing_the_core_cancels_hold_on_the_same_wand(GameTestHelper h) {
        Rig rig=rig(h,core(MagicSource.SAN,"投击蓄"));
        try {
            h.assertTrue(use(h,rig),"Charge hold did not start");
            WandItem.setSpell(rig.wand(),core(MagicSource.SAN,"投爆蓄"));
            rig.player().releaseUsingItem();
            h.assertTrue(!ReworkWandCasting.isCharging(rig.player()),"Changed core left the hold active");
            assertUnpaid(h,rig);
            h.succeed();
        } finally { cleanup(rig); }
    }

    @GameTest(template="brewing_empty")
    public static void replacing_the_wand_with_an_identical_copy_cancels_charge(GameTestHelper h) {
        Rig rig=rig(h,core(MagicSource.SAN,"投击蓄"));
        try {
            h.assertTrue(use(h,rig),"Charge hold did not start");
            ItemStack copy=rig.wand().copy();
            rig.player().setItemInHand(InteractionHand.MAIN_HAND,copy);
            rig.player().releaseUsingItem();
            h.assertTrue(!ReworkWandCasting.isCharging(rig.player()),"Copied wand retained the original hold");
            assertUnpaid(h,rig);
            h.assertTrue(WandItem.extraExact(copy,MagicSource.SAN).equals(ExactValue.of(EXTRA)),"Copied wand was charged");
            h.succeed();
        } finally { cleanup(rig); }
    }

    @GameTest(template="brewing_empty")
    public static void opening_core_selection_cancels_hold_without_cost(GameTestHelper h) {
        Rig rig=rig(h,core(MagicSource.SAN,"投击蓄"));
        try {
            h.assertTrue(use(h,rig),"Charge hold did not start");
            h.assertTrue(WandSelectionService.open(rig.player())!=null,"No core selection opened");
            h.assertTrue(!rig.player().isUsingItem()&&!ReworkWandCasting.isCharging(rig.player()),"Selection kept the hold active");
            rig.wand().getItem().releaseUsing(rig.wand(),h.getLevel(),rig.player(),0);
            assertUnpaid(h,rig);
            h.succeed();
        } finally {
            WandSelectionService.clear(rig.player());
            cleanup(rig);
        }
    }

    @GameTest(template="brewing_empty")
    public static void a_compiled_charge_cannot_supply_its_own_release(GameTestHelper h) {
        Rig rig=rig(h,core(MagicSource.SAN,"投击蓄"));
        try {
            var authority=new ReworkServerSessions.Checks() {
                public boolean admitted(ServerPlayer p,ReworkCompiledPlan plan){return true;}
                public boolean target(ServerPlayer p,String id,UUID target){return true;}
            };
            for(int ticks:List.of(0,30)) {
                boolean refused=false;
                try {
                    ReworkServerSessions.beginDetached(rig.player(),InteractionHand.MAIN_HAND,
                            ReworkServerSessions.clock(rig.player()),chargeRequest(ticks,rig.player()),authority);
                } catch (IllegalArgumentException expected) { refused=true; }
                h.assertTrue(refused,"Unproven charge admitted with "+ticks+" ticks");
            }
            assertUnpaid(h,rig);
            h.succeed();
        } finally { cleanup(rig); }
    }

    @GameTest(template="brewing_empty",timeoutTicks=100)
    public static void steady_charge_deflects_after_real_damage_but_ignores_absorbed_hits(GameTestHelper h) {
        checkSteadyAfterHit(h,true,0);
        checkSteadyAfterHit(h,false,12);
        h.runAfterDelay(65,h::succeed);
    }

    private static void checkSteadyAfterHit(GameTestHelper h,boolean absorbed,int lane) {
        BlockPos start=h.absolutePos(new BlockPos(1,2,1));
        int nearZ=(start.getZ() & ~15)+2;
        int targetDistance=absorbed?4:11;
        int terrain=h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,start.getX(),nearZ+targetDistance);
        Vec3 feet=new Vec3(start.getX()+.5,Math.max(start.getY()+110,terrain+32)+lane,nearZ+.5);
        Rig rig=nativeRig(h,core(MagicSource.SAN,"投击蓄稳"),feet);
        var player=rig.player();
        var target=Objects.requireNonNull((absorbed?EntityType.COW:EntityType.CHICKEN).create(h.getLevel()));
        target.setNoAi(true);
        target.setNoGravity(true);
        target.moveTo(feet.x,player.getEyeY()-target.getBbHeight()/2,feet.z+targetDistance,0,0);
        h.assertTrue(h.getLevel().addFreshEntity(target),"Charge aim target did not spawn");
        h.assertTrue(h.getLevel().getEntity(target.getUUID())==target,"Charge aim target is not tracked");
        h.assertTrue(use(h,rig),"Charge plus steady failed native use");
        if(absorbed) player.setAbsorptionAmount(8);
        player.getRandom().setSeed(0);
        player.hurt(player.damageSources().generic(),4);
        h.assertTrue(absorbed ? player.getHealth()==20&&player.getAbsorptionAmount()<8 : player.getHealth()<20,
                "Native damage fixture failed");
        var engine=MagicStates.state(player).reworkSessions();
        h.runAfterDelay(5,()->{
            h.assertTrue(ReworkWandCasting.isCharging(player),"Damage ended charge hold");
            player.releaseUsingItem();
            h.assertTrue(engine.busy(),"Damaged charge did not submit");
        });
        h.onEachTick(()->{if(!player.isRemoved())ReworkServerSessions.advance(player);});
        h.runAfterDelay(60,()->{
            try {
                h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).compareTo(ExactValue.of(EXTRA))<0,
                        "Charge disturbance canceled release");
                h.assertTrue((target.getHealth()<target.getMaxHealth())==absorbed,
                        "Unexpected charge trajectory after "+(absorbed?"absorbed":"effective")+" damage"
                        + " (target HP "+target.getHealth()+"/"+target.getMaxHealth()+", session "+engine.current().state()+")");
            } finally {
                target.discard();
                cleanup(rig);
            }
        });
    }

    /** Drive live player use/release and the authoritative owner tick at fixed offsets. */
    private static void checkCharge(GameTestHelper h,int held,int capped) {
        BlockPos start=h.absolutePos(new BlockPos(1,2,1));
        int nearZ=(start.getZ() & ~15)+3;
        int aboveTerrain=h.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING,start.getX(),nearZ+6)+12;
        Vec3 origin=new Vec3(start.getX()+.5,Math.max(start.getY()+73+held/3,aboveTerrain+20),nearZ+.5);
        Rig rig=nativeRig(h,core(MagicSource.SAN,"投击蓄"),origin);
        var player=rig.player();
        var target=Objects.requireNonNull(EntityType.COW.create(h.getLevel()));
        target.moveTo(origin.x,player.getEyeY()-target.getBbHeight()/2,origin.z+4,0,0);
        target.setNoAi(true);
        target.setNoGravity(true);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        target.setHealth(100);
        h.assertTrue(h.getLevel().addFreshEntity(target),"Charge target did not spawn");
        h.assertTrue(h.getLevel().getEntity(target.getUUID())==target,"Charge target is not tracked in the test chunk");
        var expected=ReworkPlanCompiler.compile(chargeRequest(capped,player));
        var engine=MagicStates.state(player).reworkSessions();
        long startTick=ReworkServerSessions.clock(player);
        h.assertTrue(use(h,rig)&&player.isUsingItem(),"Charge hold did not start");
        h.assertTrue(!use(h,rig),"Duplicate start replaced the charge hold");
        assertUnpaid(h,rig);
        Runnable release=()->{
            h.assertTrue(ReworkServerSessions.clock(player)-startTick==held,"Charge fixture released on the wrong server tick");
            assertUnpaid(h,rig);
            player.releaseUsingItem();
            var submitted=engine.current();
            h.assertTrue(engine.busy()&&submitted!=null,"Charge release did not open a session");
            h.assertTrue(submitted.readyTick()==ReworkServerSessions.clock(player)+expected.windupTicks(),
                    "Charged release changed the normal windup");
            rig.wand().getItem().releaseUsing(rig.wand(),h.getLevel(),player,0);
            h.assertTrue(engine.busy()&&engine.current()==submitted,"Duplicate release consumed or replaced the submitted cast");
        };
        if(held==0) release.run();
        else h.runAfterDelay(held,release);
        h.onEachTick(()->{
            if(!player.isRemoved()) ReworkServerSessions.advance(player);
        });
        h.runAfterDelay(held+36,()->{
            try {
                var spent=ExactValue.of(EXTRA).subtract(WandItem.extraExact(rig.wand(),MagicSource.SAN));
                var quoted=ExactValue.of(expected.price().packages().get(0).priceU(),BigInteger.ONE);
                h.assertTrue(spent.equals(quoted),"Charge paid "+spent+" instead of "+quoted);
                var amount=ReworkWorldAmounts.hp(expected.effects().get(0).output().ledgerBudget());
                h.assertTrue(Math.abs((100-target.getHealth())-amount)<.003f,
                        "Charged hit delivered "+(100-target.getHealth())+" HP instead of "+amount);
                h.assertTrue(engine.current().purchasedPackages()==1,"Charge did not purchase exactly one package");
                h.succeed();
            } finally {
                target.discard();
                cleanup(rig);
            }
        });
    }

    private static ReworkPlanCompiler.Request chargeRequest(int ticks,ServerPlayer player) {
        var sanity=SanityServiceImpl.state(player);
        var fraction=sanity.sanExact().divide(LegacyResourceProjection.importFiniteFloat(sanity.effectiveMax()))
                .clamp(ExactValue.ZERO,ExactValue.ONE);
        return ReworkPlanCompilerSelfCheck.request("投击蓄",ReworkWandProfile.of(TIP,HANDLE,CORE),MagicSource.SAN.id(),
                Map.of(),0,ticks,fraction,Set.of());
    }

    private static void assertUnpaid(GameTestHelper h,Rig rig) {
        var state=MagicStates.state(rig.player());
        var cooldown=state.reworkCooldowns().snapshot();
        h.assertTrue(!state.reworkSessions().busy()&&cooldown.entries().isEmpty()&&!cooldown.hasSharedLock(),
                "Holding or canceling charge started a cast or a cooldown");
        h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(EXTRA)),"Charge spent the wand early");
        h.assertTrue(SanityServiceImpl.state(rig.player()).sanExact().equals(ExactValue.of(100)),"Charge spent SAN early");
        h.assertTrue(rig.player().getHealth()==20,"Charge made the caster take damage");
    }

    private static void refusedWithoutCharge(GameTestHelper h,Rig rig,String what){
        try{
            h.assertTrue(!use(h,rig),what+" opened a cast");
            h.assertTrue(!MagicStates.state(rig.player()).reworkSessions().busy(),what+" left a rework session");
            h.assertTrue(WandItem.extraExact(rig.wand(),MagicSource.SAN).equals(ExactValue.of(EXTRA)),what+" charged the wand");
            h.assertTrue(SanityServiceImpl.state(rig.player()).sanExact().equals(ExactValue.of(100)),what+" charged SAN");
            h.succeed();
        }finally{cleanup(rig);}
    }
    private static boolean use(GameTestHelper h,Rig rig){
        return rig.wand().getItem().use(h.getLevel(),rig.player(),InteractionHand.MAIN_HAND).getResult().consumesAction();
    }
    /** A version-3 core whose slots hold the namespaced ids of the given labels, each with the same ink. */
    private static ItemStack core(MagicSource source,String text){
        ItemStack stack=MagicCoreItem.blank(source);
        var labels=text.codePoints().mapToObj(cp->new String(Character.toChars(cp))).toList();
        ListTag words=new ListTag(),inks=new ListTag();
        for(int i=0;i<MagicCoreItem.SLOTS;i++){
            String id=i<labels.size()?ReworkWordCatalog.byLabel(labels.get(i)).id():"";
            words.add(StringTag.valueOf(id));inks.add(StringTag.valueOf(id.isEmpty()?"":"hun"));
        }
        CompoundTag tag=stack.getOrCreateTag();
        tag.put(MagicCoreItem.WORDS_TAG,words);tag.put(MagicCoreItem.WORD_INKS_TAG,inks);
        tag.putInt(MagicCoreItem.SEMANTIC_VERSION_TAG,MagicCoreItem.REWORK_VERSION);
        return stack;
    }
    private static Rig rig(GameTestHelper h,ItemStack spell){
        var p=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"rework-wand"));
        var pos=h.absoluteVec(new Vec3(1.5,2,1.5));
        p.moveTo(pos.x,pos.y,pos.z,0,0);

        return rig(p,spell);
    }
    private static Rig nativeRig(GameTestHelper h, ItemStack spell, Vec3 feet) {
        var player=new ServerPlayer(h.getLevel().getServer(),h.getLevel(),new GameProfile(UUID.randomUUID(),"rework-wand-native"));
        player.connection=new ServerGamePacketListenerImpl(player.getServer(),new Connection(PacketFlow.SERVERBOUND),player){
            @Override public void send(Packet<?> packet) {}
            @Override public void send(Packet<?> packet,net.minecraft.network.PacketSendListener listener) {}
        };
        player.moveTo(feet.x,feet.y,feet.z,0,0);
        player.setNoGravity(true);
        for(int tick=0;tick<61;tick++) player.tick(); // Advance native spawn protection.
        return rig(player,spell);
    }

    private static Rig rig(ServerPlayer p,ItemStack spell){
        p.getInventory().clearContent();p.removeAllEffects();p.setHealth(20);
        MagicStates.state(p).load(new CompoundTag());SanityServiceImpl.state(p).load(new CompoundTag());SanityServices.get().setSan(p,100);SanityServiceImpl.state(p).markCodexUnlock("forbidden_hex:codex/inscription");
        ItemStack wand=AkaishiWandItems.createWand(TIP,HANDLE,CORE);WandItem.setSpell(wand,spell);
        p.setItemInHand(InteractionHand.MAIN_HAND,wand);WandItem.setExtra(wand,MagicSource.SAN,EXTRA);
        return new Rig(p,p.getItemInHand(InteractionHand.MAIN_HAND));
    }
    private static void cleanup(Rig rig){ReworkServerSessions.cancel(rig.player(),ReworkCastSessions.Stop.RELEASED);rig.player().stopUsingItem();rig.player().discard();}
}
