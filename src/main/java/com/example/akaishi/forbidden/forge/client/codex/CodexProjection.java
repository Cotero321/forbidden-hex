package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.codex.RitualDiagramBindings;
import com.example.akaishi.forbidden.forge.client.projection.ProjectionClient;
import com.example.akaishi.forbidden.forge.client.projection.ProjectionHud;
import com.example.akaishi.forbidden.projection.CodexProjectionBinding;
import com.example.akaishi.forbidden.projection.ProjectionApi;
import com.example.akaishi.forbidden.projection.builtin.BuiltinProjections;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The codex side of the projection key. Prose pages open the blueprint bound to their chapter, drop pages show their
 * creature in front of the reader, and the key also cycles variants (with sneak) or puts the projection away.
 */
final class CodexProjection {
    private static final String MESSAGES = "projection.forbidden_hex.";
    private static final CodexProjectionBinding SOURCE_ALTAR = CodexProjectionBinding.fixed(
            new ResourceLocation(AkaishiMod.MOD_ID, "source_energy"), BuiltinProjections.SOURCE_ALTAR,
            BuiltinProjections.SOURCE_ALTAR_STAGE, 0);

    private CodexProjection() {
    }

    static void register(IEventBus forgeBus) {
        forgeBus.addListener(CodexProjection::tick);
        ProjectionClient.setCodexHooks(player -> CodexHeldBook.bookHand(player) != null, CodexHeldBook::shown);
        ProjectionHud.setProjectionKey(CodexBookKeys.PROJECTION::getTranslatedKeyMessage);
    }

    private static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft minecraft = Minecraft.getInstance();
        boolean pressed = CodexBookKeys.drain(CodexBookKeys.PROJECTION) > 0;
        LocalPlayer player = minecraft.player;
        if (pressed && player != null && minecraft.level != null && minecraft.screen == null
                && player.isAlive() && !player.isSpectator()) {
            press(player);
        }
    }

    private static void press(LocalPlayer player) {
        InteractionHand hand = CodexHeldBook.bookHand(player);
        boolean sneak = player.isShiftKeyDown();
        if (ProjectionClient.pageSpecimen() != null) {
            ProjectionClient.setPageSpecimen(null);
            message(player, "cancelled");
            return;
        }
        var view = CodexHeldBook.view();
        boolean reading = hand != null && CodexHeldBook.isReading(player) && view.level() == CodexHeldNav.Level.BODY;
        if (reading && CodexHeldBook.INSTANCE.turning(0)) return;
        if (reading) {
            var drops = CodexHeldReferencePages.currentMobDrops();
            if (!drops.isEmpty()) {
                var entry = CodexHeldIndex.entry(view.volume(), view.entry());
                if (!sneak || bindingOn(view, entry) == null) {
                    // An unlocked structure preview must not swallow this page's key.
                    if (!ProjectionClient.locked()) ProjectionClient.clearAll();
                    var specimen = new CodexMobDropSpecimen(player, hand);
                    if (specimen.refresh(player.clientLevel, drops)) ProjectionClient.setPageSpecimen(specimen);
                    return;
                }
            }
        }
        switch (ProjectionClient.mode()) {
            case SELECTING -> {
                if (!sneak || !ProjectionClient.cycleVariant(player)) ProjectionClient.cancel(player, true);
                return;
            }
            case ACTIVE -> {
                if (!sneak || !ProjectionClient.cycleVariant(player)) ProjectionClient.cancel(player, false);
                return;
            }
            default -> {
            }
        }
        if (!reading) {
            if (ProjectionClient.hasPinned()) {
                ProjectionClient.clearPinned();
                message(player, "pinned_cleared");
            }
            return;
        }
        var entry = CodexHeldIndex.entry(view.volume(), view.entry());
        CodexProjectionBinding binding = bindingOn(view, entry);
        if (binding == null) return;
        int stage = entry.progress().visibleStages();
        ProjectionClient.select(binding.blueprint(), binding.variant(), variant -> binding.allows(variant, stage), true);
        // Close the book so the next use-item click places the projection instead of turning a page.
        if (ProjectionClient.mode() == ProjectionClient.Mode.SELECTING) CodexHeldBook.toggle(hand);
    }

    /** The binding the reader can open from this spread, or null. */
    @Nullable
    static CodexProjectionBinding bindingOn(CodexHeldNav.View view, CodexHeldIndex.Entry entry) {
        if (!entry.state().readable()) return null;
        int stage = entry.progress().visibleStages();
        if (stage < 1) return null;
        if (CodexSourceAltarPage.isOpen(view)) return stage >= SOURCE_ALTAR.minStage() ? SOURCE_ALTAR : null;
        // The chapter's structure guide precedes the recipe and loot appendices.
        if (view.page() >= CodexHeldPages.proseSpreads(entry)) return null;
        return binding(entry);
    }

    /** First chapter binding available at the reader's knowledge stage, ignoring the spread. */
    @Nullable
    static CodexProjectionBinding binding(CodexHeldIndex.Entry entry) {
        if (!entry.state().readable()) return null;
        int stage = entry.progress().visibleStages();
        List<CodexProjectionBinding> bindings = ProjectionApi.codexBindings(entry.node().id(), true);
        for (CodexProjectionBinding binding : bindings) {
            if (!binding.allows(binding.variant(), stage)) continue;
            if (binding.blueprint().equals(BuiltinProjections.RITUAL_CIRCLE) && !binding.cycleVariants()
                    && binding.variantStages().isEmpty()) {
                var diagram = RitualDiagramBindings.forChapter(binding.entry());
                if (diagram != null && diagram.circle() != null) {
                    var ritual = CodexGuideRituals.definition(entry);
                    if (ritual == null) continue;
                    return CodexProjectionBinding.fixed(binding.entry(), binding.blueprint(), binding.minStage(),
                            BuiltinProjections.chalk(ritual.category()));
                }
            }
            return binding;
        }
        return null;
    }

    private static void message(LocalPlayer player, String key) {
        player.displayClientMessage(Component.translatable(MESSAGES + key), true);
    }
}
