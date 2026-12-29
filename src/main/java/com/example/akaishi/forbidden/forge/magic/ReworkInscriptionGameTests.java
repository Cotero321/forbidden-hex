package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.block.AkaishiForbiddenBlocks;
import com.example.akaishi.forbidden.block.entity.AkaishiInscriptionTableBlockEntity;
import com.example.akaishi.forbidden.item.AkaishiMagicItems;
import com.example.akaishi.forbidden.item.MagicCoreItem;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.ReworkInscription;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import com.example.akaishi.forbidden.magic.table.MagicGlyphs;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.magic.table.ReworkGlyphs;
import com.example.akaishi.forbidden.menu.AkaishiInscriptionTableMenu;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 铭刻台改刻新核与 rune_v3 字形（2026-11-28）。 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class ReworkInscriptionGameTests {
    private ReworkInscriptionGameTests() {}
    private static final String INK="chi";
    private static String id(String label){return ReworkWordCatalog.byLabel(label).id();}

    @GameTest(template="brewing_empty")
    public static void rune_v3_glyph_table_covers_the_catalog_in_order(GameTestHelper h){
        List<String> ids=ReworkInscription.wordIds();
        h.assertTrue(ids.size()==66&&ReworkGlyphs.size()==66,"Glyph table size "+ReworkGlyphs.size()+" vs catalog "+ids.size());
        for(int i=0;i<ids.size();i++){
            int cp=ReworkGlyphs.codePoint(ids.get(i));
            h.assertTrue(cp==ReworkGlyphs.BASE+i,"Codepoint out of atlas order for "+ids.get(i)+": "+Integer.toHexString(cp));
            String glyph=MagicGlyphs.of(ids.get(i));
            h.assertTrue(glyph.codePointAt(0)==cp&&glyph.length()==1,"MagicGlyphs did not return the rune_v3 glyph for "+ids.get(i));
            h.assertTrue(MagicGlyphs.fontFor(ids.get(i)).equals(ReworkGlyphs.FONT),"New word not on the rune_v3 font: "+ids.get(i));
        }
        h.assertTrue(MagicGlyphs.fontFor("beng").equals(MagicGlyphs.FONT),"Legacy word moved off the legacy rune font");
        h.assertTrue(!MagicGlyphs.of("beng").isEmpty()&&ReworkGlyphs.codePoint("beng")==0,"Legacy glyph lookup changed");
        h.assertTrue(MagicGlyphs.of("forbidden_hex:word_nope").isEmpty(),"Unknown word got a glyph");
        h.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void table_engraves_a_blank_core_as_semantic_version_3(GameTestHelper h){
        ServerPlayer p=player(h);
        try{
            var t=table(h,MagicCoreItem.blank(MagicSource.LIFE));
            // Old stock entries still contribute to the per-ink total even if stored in a different slot.
            int inkSlot=AkaishiInscriptionTableBlockEntity.typeIndexOf(INK);
            int legacySlot=AkaishiInscriptionTableBlockEntity.typeIndexOf("rang");
            t.set(inkSlot,-1);
            t.set(AkaishiInscriptionTableBlockEntity.INK_SLOTS+inkSlot,0);
            t.set(legacySlot,inkSlot);
            t.set(AkaishiInscriptionTableBlockEntity.INK_SLOTS+legacySlot,5);
            int before=t.inkChargeOf(INK);
            h.assertTrue(t.setDraft(id("击"),p),"击 draft refused: "+t.draftIssue(id("击"),p));
            var fail=t.tryEngrave(p);
            h.assertTrue(fail==null,"Engrave failed: "+(fail==null?"":fail.getString()));
            ItemStack out=t.getItem(AkaishiInscriptionTableBlockEntity.PRODUCT_SLOT);
            h.assertTrue(MagicCoreItem.semanticVersion(out)==MagicCoreItem.REWORK_VERSION,"Product is not a version-3 core");
            h.assertTrue(MagicCoreItem.rawWord(out,0).equals(id("击"))&&MagicCoreItem.rawInk(out,0).equals(INK),"Product slot 0 wrong");
            h.assertTrue(t.getItem(AkaishiInscriptionTableBlockEntity.CORE_SLOT).isEmpty(),"Input core not consumed");
            h.assertTrue(t.inkChargeOf(INK)==before-1,"Ink not charged exactly once");
            h.assertTrue(MagicCoreItem.displayWord(out,0).equals(id("击"))&&"击".equals(MagicCoreItem.wordLabel(id("击"))),"Display lookup lost the new word");
            h.assertTrue(MagicCoreItem.word(out,0).isEmpty(),"Legacy word() started accepting rework ids");
            h.succeed();
        }finally{p.discard();}
    }

    @GameTest(template="brewing_empty")
    public static void active_ink_stock_and_source_are_checked_before_engraving(GameTestHelper h) {
        ServerPlayer p=player(h);
        try {
            MagicStates.state(p).setLevel(6);
            ItemStack blank=MagicCoreItem.blank(MagicSource.LIFE);
            var t=table(h,blank);
            h.assertTrue(t.setDraft(id("击"),p),"Strike draft refused");
            t.selectSlot(1);
            t.selectInk("rang",p);
            h.assertTrue(t.setDraft(id("引"),p),"Guide draft refused");
            int stock=t.inkChargeOf(INK);
            ItemStack brush=t.getItem(AkaishiInscriptionTableBlockEntity.BRUSH_SLOT).copy();
            var missing=Objects.requireNonNull(t.tryEngrave(p));
            h.assertTrue(missing.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents reason
                    && reason.getKey().endsWith(".fail.ink_empty"),"Missing ink was refused for the wrong reason");

            int starSlot=AkaishiInscriptionTableBlockEntity.typeIndexOf("xing");
            t.set(starSlot,starSlot);
            t.set(AkaishiInscriptionTableBlockEntity.INK_SLOTS+starSlot,5);
            t.selectInk("xing",p);
            h.assertTrue(t.setDraft(id("引"),p),"Could not select astral ink for the source check");
            var wrongSource=Objects.requireNonNull(t.tryEngrave(p));
            h.assertTrue(wrongSource.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents reason
                    && reason.getKey().endsWith(".star_requires_san"),"Wrong source was refused for the wrong reason");
            h.assertTrue(t.inkChargeOf(INK)==stock&&t.inkChargeOf("xing")==5&&t.inkChargeOf("rang")==0
                    && ItemStack.matches(brush,t.getItem(AkaishiInscriptionTableBlockEntity.BRUSH_SLOT))
                    && ItemStack.matches(blank,t.getItem(AkaishiInscriptionTableBlockEntity.CORE_SLOT))
                    && t.getItem(AkaishiInscriptionTableBlockEntity.PRODUCT_SLOT).isEmpty(),
                    "Refused engraving changed stock, brush, or core slots");
            h.succeed();
        } finally { p.discard(); }
    }

    @GameTest(template="brewing_empty")
    public static void guide_can_be_engraved_on_a_projectile_core(GameTestHelper h){
        ServerPlayer p=player(h);
        try{
            MagicStates.state(p).setLevel(2);
            var t=table(h,MagicCoreItem.blank(MagicSource.LIFE));
            int before=t.inkChargeOf(INK);
            h.assertTrue(t.setDraft(id("击"),p),"Strike draft refused");
            String guideInk="rang";
            int guideInkSlot=AkaishiInscriptionTableBlockEntity.typeIndexOf(guideInk);
            t.set(guideInkSlot,guideInkSlot);
            t.set(AkaishiInscriptionTableBlockEntity.INK_SLOTS+guideInkSlot,5);
            t.selectInk(guideInk,p);
            t.selectSlot(1);
            h.assertTrue(t.setDraft(id("引"),p),"Guided projectile draft refused");
            h.assertTrue(t.tryEngrave(p)==null,"Guided projectile engraving refused");
            ItemStack out=t.getItem(AkaishiInscriptionTableBlockEntity.PRODUCT_SLOT);
            h.assertTrue(MagicCoreItem.rawInk(out,0).equals(INK)&&MagicCoreItem.rawWord(out,1).equals(id("引"))
                    &&MagicCoreItem.rawInk(out,1).equals(guideInk),"The core lost a word's ink");
            h.assertTrue(t.inkChargeOf(INK)==before-1&&t.inkChargeOf(guideInk)==4,"Engraving did not charge each ink type once");
            h.succeed();
        }finally{p.discard();}
    }

    @GameTest(template="brewing_empty")
    public static void executed_word_examples_can_be_engraved(GameTestHelper h){
        for(String text:List.of("投愈链","爆回","置爆回","击破","击敛","击蓄","击蓄稳","置击域触","投击连","投击连渐")){
            List<String> words=text.codePoints().mapToObj(cp->id(Character.toString(cp))).toList();
            var issue=ReworkInscription.engraveIssue(words,Collections.nCopies(words.size(),INK));
            h.assertTrue(issue==null,"Supported example was refused: "+text+(issue==null?"":" "+issue.getString()));
        }
        h.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void incompatible_combinations_refuse_engraving_without_spending_anything(GameTestHelper h){
        ServerPlayer p=player(h);
        try{
            ItemStack blank=MagicCoreItem.blank(MagicSource.LIFE);
            var t=table(h,blank);
            MagicStates.state(p).setLevel(2);
            h.assertTrue(t.setDraft(id("击"),p),"Strike draft refused");
            t.selectSlot(1);
            h.assertTrue(!t.setDraft(id("回"),p)&&t.selectedWord(1).isEmpty(),"The table accepted echo without blast");
            // An obsolete draft bypassing the button must be refused before any item or ink changes.
            CompoundTag saved=new CompoundTag();saved.putString("Word0",id("击"));saved.putString("Word1",id("回"));
            saved.putString("WordInk0",INK);saved.putString("WordInk1",INK);saved.putString("SelectedInk",INK);
            for(int i=0;i<AkaishiInscriptionTableBlockEntity.INK_SLOTS;i++){saved.putInt("InkType"+i,t.get(i));saved.putInt("InkCharge"+i,t.get(AkaishiInscriptionTableBlockEntity.INK_SLOTS+i));}
            t.load(saved);
            int ink=t.inkChargeOf(INK);ItemStack brush=t.getItem(AkaishiInscriptionTableBlockEntity.BRUSH_SLOT).copy();
            h.assertTrue(t.tryEngrave(p)!=null,"Engraving an incompatible echo succeeded");
            h.assertTrue(t.inkChargeOf(INK)==ink,"Refused engrave spent ink");
            h.assertTrue(ItemStack.matches(brush,t.getItem(AkaishiInscriptionTableBlockEntity.BRUSH_SLOT)),"Refused engrave wore the brush");
            h.assertTrue(t.getItem(AkaishiInscriptionTableBlockEntity.PRODUCT_SLOT).isEmpty()&&!t.getItem(AkaishiInscriptionTableBlockEntity.CORE_SLOT).isEmpty(),"Refused engrave moved the core");
            h.succeed();
        }finally{p.discard();}
    }

    @GameTest(template="brewing_empty")
    public static void engraved_legacy_core_is_refused_and_kept_intact(GameTestHelper h){
        ServerPlayer p=player(h);
        try{
            ItemStack legacy=MagicCoreItem.blank(MagicSource.LIFE);
            ListTag words=new ListTag(),inks=new ListTag();words.add(StringTag.valueOf("beng"));inks.add(StringTag.valueOf(INK));
            legacy.getOrCreateTag().put(MagicCoreItem.WORDS_TAG,words);legacy.getOrCreateTag().put(MagicCoreItem.WORD_INKS_TAG,inks);
            var t=table(h,legacy);ItemStack before=legacy.copy();int ink=t.inkChargeOf(INK);
            h.assertTrue(t.selectedWord(0).isEmpty(),"Legacy core prefilled");
            h.assertTrue(t.draftIssue(id("击"),p)!=null&&!t.setDraft(id("击"),p),"Draft accepted onto a legacy core");
            h.assertTrue(t.tryEngrave(p)!=null,"Legacy core re-engraved");
            h.assertTrue(ItemStack.matches(before,t.getItem(AkaishiInscriptionTableBlockEntity.CORE_SLOT)),"Legacy core contents changed");
            h.assertTrue(t.inkChargeOf(INK)==ink&&t.getItem(AkaishiInscriptionTableBlockEntity.PRODUCT_SLOT).isEmpty(),"Legacy refusal spent materials");
            h.succeed();
        }finally{p.discard();}
    }

    @GameTest(template="brewing_empty")
    public static void new_core_prefills_and_incomplete_drafts_wait_for_an_effect(GameTestHelper h){
        ItemStack fresh=MagicCoreItem.blank(MagicSource.LIFE);
        ListTag words=new ListTag(),inks=new ListTag();words.add(StringTag.valueOf(id("愈")));inks.add(StringTag.valueOf(INK));
        words.add(StringTag.valueOf(id("我")));inks.add(StringTag.valueOf(INK));
        fresh.getOrCreateTag().put(MagicCoreItem.WORDS_TAG,words);fresh.getOrCreateTag().put(MagicCoreItem.WORD_INKS_TAG,inks);
        fresh.getOrCreateTag().putInt(MagicCoreItem.SEMANTIC_VERSION_TAG,MagicCoreItem.REWORK_VERSION);
        var t=table(h,fresh);
        h.assertTrue(t.selectedWord(0).equals(id("愈"))&&t.selectedWordInk(0).equals(INK),"Version-3 core was not prefilled");
        h.assertTrue(t.targetWord().equals(id("我"))&&t.selectedWord(1).isEmpty()&&t.selectedWordInk(1).isEmpty()
                &&MagicCoreItem.rawWord(fresh,1).equals(id("我")),"Old inline target did not move into the editable target field");
        h.assertTrue(AkaishiInscriptionTableBlockEntity.coreIssue(fresh)==null,"Version-3 core refused");
        // A delivery word alone is a legal draft step but cannot be engraved until an effect is added.
        h.assertTrue(ReworkInscription.draftIssue(List.of(id("投")))==null,"Delivery-only draft blocked");
        h.assertTrue(ReworkInscription.engraveIssue(List.of(id("投")),List.of(INK))!=null,"Delivery-only core engraved");
        h.assertTrue(ReworkInscription.engraveIssue(List.of(id("击")),List.of(""))!=null,"Inkless word engraved");
        h.assertTrue(ReworkInscription.draftIssue(List.of(id("击"),id("击")))!=null,"Duplicate word accepted");
        h.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void target_buttons_keep_all_eight_word_slots_and_persist_the_choice(GameTestHelper h) {
        ServerPlayer p=player(h);
        try {
            MagicStates.state(p).setLevel(6);
            var blank=MagicCoreItem.blank(MagicSource.SAN);
            var t=table(h,blank);
            p.moveTo(t.getBlockPos().getX()+.5,t.getBlockPos().getY()+1,t.getBlockPos().getZ()+.5,0,0);
            var menu=new AkaishiInscriptionTableMenu(1,p.getInventory(),t);
            int targetBase=AkaishiInscriptionTableMenu.BUTTON_TARGET_BASE;
            h.assertTrue(menu.clickMenuButton(p,targetBase+2)&&t.targetWord().equals(id("你")),"Could not select target");
            h.assertTrue(menu.clickMenuButton(p,targetBase)&&t.targetWord().isEmpty(),"Auto did not clear explicit target");
            h.assertTrue(menu.clickMenuButton(p,targetBase+3)&&t.targetWord().equals(id("他")),"Could not choose another target");
            h.assertTrue(!t.setDraft(id("你"),p)&&t.selectedWord(0).isEmpty(),"Target occupied a regular word slot");
            var labels=List.of("击","破","远","疾","重","敛","连","渐");
            for (int i=0;i<labels.size();i++) {
                t.selectSlot(i);
                h.assertTrue(t.setDraft(id(labels.get(i)),p),"Full core refused "+labels.get(i));
            }
            h.assertTrue(!menu.clickMenuButton(p,targetBase+1)&&t.targetWord().equals(id("他")),
                    "Incompatible self target replaced the current choice");
            var restored=new AkaishiInscriptionTableBlockEntity(BlockPos.ZERO,AkaishiForbiddenBlocks.INSCRIPTION_TABLE.get().defaultBlockState());
            restored.setLevel(h.getLevel());
            restored.load(t.saveWithoutMetadata());
            var reopened=new AkaishiInscriptionTableMenu(2,p.getInventory(),restored);
            reopened.broadcastChanges();
            h.assertTrue(reopened.targetWord().equals(id("他"))&&restored.selectedWord(7).equals(id("渐")),
                    "Opening the saved draft discarded its target or eighth word");
            var mirror=new AkaishiInscriptionTableBlockEntity(BlockPos.ZERO,AkaishiForbiddenBlocks.INSCRIPTION_TABLE.get().defaultBlockState());
            for (int i=0;i<restored.getCount();i++) mirror.set(i,restored.get(i));
            h.assertTrue(mirror.targetWord().equals(id("他"))&&mirror.selectedWord(7).equals(id("渐")),"Data slot did not carry the target");
            int stock=restored.inkChargeOf(INK);
            h.assertTrue(restored.tryEngrave(p)==null,"Full core plus target was refused");
            var product=restored.getItem(AkaishiInscriptionTableBlockEntity.PRODUCT_SLOT);
            h.assertTrue(MagicCoreItem.level(product)==6&&MagicCoreItem.rawTargetWord(product).equals(id("他"))
                    &&restored.inkChargeOf(INK)==stock-1,"Target changed the tier or ink cost");
            for (int i=0;i<labels.size();i++)
                h.assertTrue(MagicCoreItem.rawWord(product,i).equals(id(labels.get(i))),"Target displaced rune slot "+i);
            var wand=com.example.akaishi.forbidden.wand.AkaishiWandItems.createWand("forbidden_hex_wand_tip_copper",
                    "forbidden_hex_wand_handle_wood","forbidden_hex_wand_core_string");
            com.example.akaishi.forbidden.wand.WandItem.setSpell(wand,product);
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,wand);
            h.assertTrue(wand.getItem().use(h.getLevel(),p,net.minecraft.world.InteractionHand.MAIN_HAND).getResult().consumesAction(),
                    "Wand refused a full core with a separate target");
            h.succeed();
        } finally {
            com.example.akaishi.forbidden.magic.rework.ReworkServerSessions.cancel(
                    p,com.example.akaishi.forbidden.magic.rework.ReworkCastSessions.Stop.BINDING_INVALID);
            p.discard();
        }
    }

    @GameTest(template="brewing_empty")
    public static void menu_syncs_all_66_words_and_refuses_incompatible_clicks(GameTestHelper h){
        ServerPlayer p=player(h);
        try{
            var t=table(h,MagicCoreItem.blank(MagicSource.LIFE));
            p.moveTo(t.getBlockPos().getX()+0.5,t.getBlockPos().getY()+1,t.getBlockPos().getZ()+0.5,0,0);
            var menu=new AkaishiInscriptionTableMenu(1,p.getInventory(),t);
            menu.broadcastChanges();
            Set<String> synced=menu.unlockedWords();
            h.assertTrue(synced.size()==66&&synced.containsAll(ReworkInscription.wordIds()),"Menu mask synced "+synced.size()+" words");
            h.assertTrue(AkaishiInscriptionTableMenu.BUTTON_WORD_BASE+AkaishiInscriptionTableBlockEntity.WORD_IDS.length<=AkaishiInscriptionTableMenu.BUTTON_INK_BASE,"Word buttons overlap ink buttons");
            List<String> order=new ArrayList<>(synced);
            MagicStates.state(p).setLevel(2);
            int chain=order.indexOf(id("链")),strike=order.indexOf(id("击")),echo=order.indexOf(id("回"));
            h.assertTrue(menu.clickMenuButton(p,AkaishiInscriptionTableMenu.BUTTON_WORD_BASE+strike)&&t.selectedWord(0).equals(id("击")),"Clicking 击 did not write the draft");
            t.selectSlot(1);
            h.assertTrue(!menu.clickMenuButton(p,AkaishiInscriptionTableMenu.BUTTON_WORD_BASE+echo)&&t.selectedWord(1).isEmpty(),"Clicking incompatible echo wrote a draft");
            h.assertTrue(menu.clickMenuButton(p,AkaishiInscriptionTableMenu.BUTTON_WORD_BASE+chain)&&t.selectedWord(1).equals(id("链")),"Clicking compatible chain did not write the draft");
            h.succeed();
        }finally{p.discard();}
    }

    /** Placed table with a brush, 5 charges of 赤墨 selected, and {@code core} in the input slot. */
    private static AkaishiInscriptionTableBlockEntity table(GameTestHelper h,ItemStack core){
        BlockPos local=new BlockPos(1,2,1);
        h.setBlock(local,AkaishiForbiddenBlocks.INSCRIPTION_TABLE.get());
        var t=(AkaishiInscriptionTableBlockEntity)h.getBlockEntity(local);
        h.assertTrue(t!=null,"Inscription table block entity missing");
        t.inventory().setItem(AkaishiInscriptionTableBlockEntity.BRUSH_SLOT,new ItemStack(AkaishiMagicItems.magicBrush.get()));
        int ti=AkaishiInscriptionTableBlockEntity.typeIndexOf(INK);
        t.set(ti,ti);t.set(AkaishiInscriptionTableBlockEntity.INK_SLOTS+ti,5);
        t.selectInk(INK,null);
        t.inventory().setItem(AkaishiInscriptionTableBlockEntity.CORE_SLOT,core);
        t.prefillDraftsFromCore();
        t.selectSlot(0);
        return t;
    }
    private static ServerPlayer player(GameTestHelper h){
        var p=FakePlayerFactory.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"rework-table"));
        p.getInventory().clearContent();MagicStates.state(p).load(new CompoundTag());com.example.akaishi.forbidden.sanity.SanityServiceImpl.state(p).markCodexUnlock("forbidden_hex:codex/inscription");
        for (var word : ReworkWordCatalog.all()) {
            if (word.category() != ReworkWordCatalog.Category.TARGET) MagicStates.state(p).unlockWord(word.id());
        }
        return p;
    }
}
