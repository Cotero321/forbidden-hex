package com.example.akaishi.forbidden.forge;

import com.example.akaishi.forbidden.codex.CodexFamily;
import com.example.akaishi.forbidden.codex.CodexNode;
import com.example.akaishi.forbidden.codex.CodexNodeState;
import com.example.akaishi.forbidden.codex.CodexTable;
import com.example.akaishi.forbidden.codex.CodexUnlocks;
import com.example.akaishi.forbidden.item.AkaishiCodexItems;
import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;

@GameTestHolder("forbidden_hex")
@PrefixGameTestTemplate(false)
public final class CodexResearchGameTests {
    private static final ResourceLocation ENERGY = id("source_energy");
    private static final ResourceLocation DISTILLING = id("distilling");
    private static final ResourceLocation MACHINES = id("source_machines");
    private static final ResourceLocation MACHINES_UNLOCK = id("codex/source_machines");

    private CodexResearchGameTests() {}

    @GameTest(template = "source_altar_empty")
    public static void codexDirectoriesPartitionTheNodeTable(GameTestHelper helper) {
        var listed = new HashSet<ResourceLocation>();
        for (String volume : List.of(CodexFamily.WORLD, CodexFamily.SPELLCRAFT, CodexFamily.SOURCE,
                CodexFamily.ALCHEMY, CodexFamily.WITCHCRAFT)) {
            List<CodexNode> nodes = CodexTable.byFamily(volume);
            helper.assertTrue(!nodes.isEmpty(), "Volume has no entries: " + volume);
            for (CodexNode node : nodes) {
                helper.assertTrue(volume.equals(node.family()) && listed.add(node.id()), "Misfiled entry: " + node.id());
            }
        }
        helper.assertTrue(listed.size() == CodexTable.all().size(), "Some nodes are outside the five directories");
        helper.assertTrue(CodexTable.byFamily(CodexFamily.SOURCE).contains(CodexTable.get(ENERGY)), "Missing source entry");
        helper.assertTrue(CodexTable.byFamily(CodexFamily.ALCHEMY).contains(CodexTable.get(MACHINES)), "Missing alchemy entry");
        helper.succeed();
    }

    @GameTest(template = "source_altar_empty")
    public static void codexCrossVolumeResearchChecksPlayerAndBothPrerequisites(GameTestHelper helper) {
        ServerPlayer a = player(helper, "codex-a");
        ServerPlayer b = player(helper, "codex-b");
        CodexNode energy = CodexTable.get(ENERGY);
        CodexNode distilling = CodexTable.get(DISTILLING);
        CodexNode machines = CodexTable.get(MACHINES);

        a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AkaishiCodexItems.forbiddenCodex.get()));
        b.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(AkaishiCodexItems.forbiddenCodex.get()));
        CodexReadingSync.receive(a, CodexReadingSync.Action.OPEN);
        CodexReadingSync.receive(b, CodexReadingSync.Action.OPEN);
        assertLocked(helper, a, machines);
        assertLocked(helper, b, machines);

        SanityServiceImpl.instance().setCog(a, 9);
        SanityServiceImpl.instance().setCog(b, 30);
        CodexResearchSync.requestStudy(a, energy, 0);
        CodexResearchSync.requestStudy(b, CodexTable.get(id("crushing")), 0);
        CodexResearchSync.requestStudy(b, distilling, 0);
        helper.assertTrue(CodexResearchSync.progress(a, energy).state() == CodexNodeState.LEARNED, "Energy research failed");
        helper.assertTrue(CodexResearchSync.progress(b, distilling).state() == CodexNodeState.LEARNED, "Distilling research failed");
        assertLocked(helper, a, machines);
        assertLocked(helper, b, machines);

        CodexResearchSync.requestStudy(a, CodexTable.get(id("crushing")), 0);
        CodexResearchSync.requestStudy(a, distilling, 0);
        var readable = CodexResearchSync.progress(a, machines);
        helper.assertTrue(readable.state() == CodexNodeState.AVAILABLE && !readable.canStudy()
                && readable.understood() < 1, "Both prerequisites should open a partly understood entry");
        CodexResearchSync.requestStudy(a, machines, 0);
        helper.assertTrue(!CodexUnlocks.hasUnlocked(a, MACHINES_UNLOCK), "Low cognition granted the crafting key");

        SanityServiceImpl.instance().setCog(a, 30);
        helper.assertTrue(CodexResearchSync.progress(a, machines).canStudy(), "Research is unavailable at the required cognition");
        helper.assertTrue(!CodexUnlocks.hasUnlocked(a, MACHINES_UNLOCK), "The key was granted before study");
        CodexReadingSync.receive(a, CodexReadingSync.Action.CLOSE);
        CodexResearchSync.requestStudy(a, machines, 0);
        helper.assertTrue(!CodexUnlocks.hasUnlocked(a, MACHINES_UNLOCK), "A closed book granted the key");
        CodexReadingSync.receive(a, CodexReadingSync.Action.OPEN);
        CodexResearchSync.requestStudy(a, machines, 1);
        helper.assertTrue(!CodexUnlocks.hasUnlocked(a, MACHINES_UNLOCK), "A stale stage granted the key");
        CodexResearchSync.requestStudy(a, machines, 0);

        var aState = SanityServiceImpl.state(a);
        var bState = SanityServiceImpl.state(b);
        helper.assertTrue(CodexUnlocks.hasUnlocked(a, MACHINES_UNLOCK)
                && CodexResearchSync.progress(a, machines).state() == CodexNodeState.LEARNED, "Study did not settle");
        CompoundTag aSaved = aState.save();
        CodexResearchSync.requestStudy(a, machines, 0);
        helper.assertTrue(aSaved.equals(aState.save()), "A duplicate request changed saved progress");
        assertLocked(helper, b, machines);

        CompoundTag bSaved = bState.save();
        ServerPlayer aReloaded = player(helper, "codex-a-reload");
        ServerPlayer bReloaded = player(helper, "codex-b-reload");
        SanityServiceImpl.state(aReloaded).load(aSaved);
        SanityServiceImpl.state(bReloaded).load(bSaved);
        helper.assertTrue(CodexResearchSync.progress(aReloaded, machines).state() == CodexNodeState.LEARNED
                && CodexUnlocks.hasUnlocked(aReloaded, MACHINES_UNLOCK), "A lost saved progress");
        helper.assertTrue(CodexResearchSync.progress(bReloaded, machines).state() == CodexNodeState.LOCKED
                && !CodexUnlocks.hasUnlocked(bReloaded, MACHINES_UNLOCK), "B loaded A's progress");

        CompoundTag oldSave = new CompoundTag();
        CompoundTag codex = new CompoundTag();
        ListTag learned = new ListTag();
        CompoundTag legacyNode = new CompoundTag();
        legacyNode.putString("id", "forbidden_hex:quiet_thought");
        learned.add(legacyNode);
        codex.put("learned", learned);
        oldSave.put("codex", codex);
        SanityServiceImpl.state(bReloaded).load(oldSave);
        helper.assertTrue(SanityServiceImpl.state(bReloaded).hasCodexNode("forbidden_hex:quiet_thought"),
                "An unknown legacy node was dropped");
        CodexReadingSync.receive(a, CodexReadingSync.Action.CLOSED);
        CodexReadingSync.receive(b, CodexReadingSync.Action.CLOSED);
        helper.succeed();
    }

    private static void assertLocked(GameTestHelper helper, ServerPlayer player, CodexNode node) {
        helper.assertTrue(CodexResearchSync.progress(player, node).state() == CodexNodeState.LOCKED,
                "A missing prerequisite allowed reading");
        CodexResearchSync.requestStudy(player, node, 0);
        helper.assertTrue(!CodexUnlocks.hasUnlocked(player, MACHINES_UNLOCK), "A missing prerequisite granted the key");
    }

    private static ServerPlayer player(GameTestHelper helper, String name) {
        return FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation("forbidden_hex", path);
    }
}
