package com.example.akaishi.forbidden.forge.magic;

import com.example.akaishi.forbidden.item.AkaishiCodexItems;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** 知识碎片学新词（2026-12-07）：每次一个未学新词，指向词不入池，学满后拒绝且不消耗。 */
@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class KnowledgeFragmentReworkGameTests {
    private KnowledgeFragmentReworkGameTests() { }

    @GameTest(template = "brewing_empty")
    public static void fragment_teaches_one_new_word_and_stops_when_all_known(GameTestHelper h) {
        var p = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "fragment-rework"));
        p.getInventory().clearContent();
        var state = MagicStates.state(p);
        state.load(new CompoundTag());
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AkaishiCodexItems.knowledgeFragment.get(), 2));
        int before = state.words().size();
        p.getMainHandItem().use(h.getLevel(), p, InteractionHand.MAIN_HAND);
        var learned = state.words().stream().filter(id -> ReworkWordCatalog.byId(id) != null).toList();
        h.assertTrue(state.words().size() == before + 1 && learned.size() == 1, "Fragment did not teach exactly one new word");
        h.assertTrue(ReworkWordCatalog.byId(learned.get(0)).category() != ReworkWordCatalog.Category.TARGET,
                "Fragment taught a target word");
        h.assertTrue(p.getMainHandItem().getCount() == 1, "Fragment was not consumed");
        for (var word : ReworkWordCatalog.all())
            if (word.category() != ReworkWordCatalog.Category.TARGET) state.unlockWord(word.id());
        p.getMainHandItem().use(h.getLevel(), p, InteractionHand.MAIN_HAND);
        h.assertTrue(p.getMainHandItem().getCount() == 1, "Exhausted fragment was consumed");
        p.discard();
        h.succeed();
    }
}
