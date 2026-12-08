package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.api.magic.SpellPlans;
import com.example.akaishi.forbidden.block.AkaishiForbiddenBlocks;
import com.example.akaishi.forbidden.block.entity.AkaishiInscriptionTableBlockEntity;
import com.example.akaishi.forbidden.item.MagicCoreItem;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Real NBT and inscription entrypoint regressions; no migration is performed by a read. */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class CoreSemanticVersionGameTests {
    private CoreSemanticVersionGameTests() {}

    @GameTest(template="brewing_empty")
    public static void core_version_precedes_legacy_word_filtering(GameTestHelper helper) {
        ItemStack old=core("beng");
        helper.assertTrue(SpellPlans.fromCore(old,"chi",0,0).ok(),"Unversioned legacy core regressed");
        old.getOrCreateTag().putInt(MagicCoreItem.SEMANTIC_VERSION_TAG,MagicCoreItem.LEGACY_VERSION);
        helper.assertTrue(SpellPlans.fromCore(old,"chi",0,0).ok(),"Explicit legacy version regressed");
        ItemStack fresh=core("forbidden_hex:word_strike");
        requireIssue(helper,fresh,"core_version_missing");
        fresh.getOrCreateTag().putInt(MagicCoreItem.SEMANTIC_VERSION_TAG,MagicCoreItem.LEGACY_VERSION);
        requireIssue(helper,fresh,"core_version_mismatch");
        fresh.getOrCreateTag().putInt(MagicCoreItem.SEMANTIC_VERSION_TAG,MagicCoreItem.REWORK_VERSION);
        var before=fresh.copy();requireIssue(helper,fresh,"core_version_pending");
        helper.assertTrue(ItemStack.matches(fresh,before),"Read changed new core contents");
        helper.assertTrue(MagicCoreItem.rawWord(fresh,0).equals("forbidden_hex:word_strike"),"Raw word lost");
        fresh.getOrCreateTag().putInt(MagicCoreItem.SEMANTIC_VERSION_TAG,99);
        requireIssue(helper,fresh,"core_version_unsupported");
        fresh.getOrCreateTag().putString(MagicCoreItem.SEMANTIC_VERSION_TAG,"3");
        requireIssue(helper,fresh,"core_version_unsupported");
        helper.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void inscription_cannot_rewrite_unknown_core_semantics(GameTestHelper helper) {
        var table=new AkaishiInscriptionTableBlockEntity(BlockPos.ZERO,AkaishiForbiddenBlocks.INSCRIPTION_TABLE.get().defaultBlockState());
        table.setLevel(helper.getLevel());
        ItemStack fresh=core("forbidden_hex:word_strike");
        fresh.getOrCreateTag().putInt(MagicCoreItem.SEMANTIC_VERSION_TAG,3);
        table.inventory().setItem(AkaishiInscriptionTableBlockEntity.CORE_SLOT,fresh);
        var before=fresh.copy();
        table.prefillDraftsFromCore();
        // Null player is intentional: version rejection must occur before progress/material mutation.
        helper.assertTrue(table.tryEngrave(null)!=null,"Unsupported core engraving accepted");
        helper.assertTrue(ItemStack.matches(before,table.getItem(AkaishiInscriptionTableBlockEntity.CORE_SLOT)),"Unsupported core rewritten or consumed");
        helper.assertTrue(table.getItem(AkaishiInscriptionTableBlockEntity.PRODUCT_SLOT).isEmpty(),"Unsupported core produced legacy output");
        ItemStack legacy=core("beng");
        table.inventory().setItem(AkaishiInscriptionTableBlockEntity.CORE_SLOT,legacy);table.prefillDraftsFromCore();
        // 2026-11-28: the table only engraves version-3 cores; an engraved legacy core is refused and not prefilled.
        helper.assertTrue(table.selectedWord(0).isEmpty(),"Legacy core was prefilled into a rework draft");
        helper.assertTrue(AkaishiInscriptionTableBlockEntity.coreIssue(legacy)!=null,"Engraved legacy core accepted for re-engraving");
        legacy.getOrCreateTag().putInt(MagicCoreItem.SEMANTIC_VERSION_TAG,99);table.prefillDraftsFromCore();
        helper.assertTrue(table.selectedWord(0).isEmpty(),"Unsupported-version core was prefilled");
        helper.succeed();
    }

    @GameTest(template="brewing_empty")
    public static void inscription_preserves_unrecognized_legacy_slots(GameTestHelper helper) {
        ItemStack unknown=core("unknown_old_word");
        helper.assertTrue("unknown_word".equals(MagicCoreItem.legacyEditIssue(unknown)),"Unknown legacy word became editable blank");
        ItemStack valid=core("beng");
        ListTag invalidInks=new ListTag();invalidInks.add(StringTag.valueOf("future_ink"));
        valid.getOrCreateTag().put(MagicCoreItem.WORD_INKS_TAG,invalidInks);
        helper.assertTrue("unknown_ink".equals(MagicCoreItem.legacyEditIssue(valid)),"Unknown ink silently removed");
        unknown.getOrCreateTag().putString(MagicCoreItem.WORDS_TAG,"beng");
        helper.assertTrue("slot_layout".equals(MagicCoreItem.legacyEditIssue(unknown)),"Malformed slots treated as blank");
        helper.succeed();
    }

    private static ItemStack core(String word) {
        ItemStack stack=MagicCoreItem.blank(MagicSource.LIFE);
        ListTag words=new ListTag();words.add(StringTag.valueOf(word));
        ListTag inks=new ListTag();inks.add(StringTag.valueOf("chi"));
        stack.getOrCreateTag().put(MagicCoreItem.WORDS_TAG,words);stack.getOrCreateTag().put(MagicCoreItem.WORD_INKS_TAG,inks);
        return stack;
    }
    private static void requireIssue(GameTestHelper helper,ItemStack stack,String expected) {
        var result=SpellPlans.fromCore(stack,"chi",0,0);
        helper.assertTrue(!result.ok()&&result.diagnostics().stream().anyMatch(d->d.code().equals(expected)),"Expected core version rejection: "+expected);
    }
}
