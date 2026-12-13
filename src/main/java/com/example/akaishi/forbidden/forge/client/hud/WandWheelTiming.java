package com.example.akaishi.forbidden.forge.client.hud;

import com.example.akaishi.forbidden.item.MagicCoreItem;
import com.example.akaishi.forbidden.magic.rework.ReworkCooldownLedger;
import com.example.akaishi.forbidden.magic.rework.ReworkCorePlans;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import com.example.akaishi.forbidden.wand.WandSelectionNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Display-only projection of the open wheel. Its lifetime and identities match the option snapshot. */
final class WandWheelTiming {
    private static final String PREFIX = "gui.forbidden_hex.wand.selection.";
    private record Core(List<ReworkCooldownLedger.Key> keys, Component family, Component quote) {}
    private final WandSelectionNetwork.Snapshot options;
    private final ItemStack wand;
    private final Map<Integer,Core> cores = new HashMap<>();
    private final Map<ReworkCooldownLedger.Key,Long> deadlines = new HashMap<>();
    private WandSelectionNetwork.Timing timing;
    private long receivedAt;

    WandWheelTiming(WandSelectionNetwork.Snapshot options, ItemStack wand) {
        this.options = options;
        this.wand = wand;
    }

    void receive(WandSelectionNetwork.Timing update, long playerTick) {
        if (options.requestId()!=update.requestId() || options.token()!=update.token()
                || timing!=null && update.tick()<timing.tick()) return;
        timing = update;
        receivedAt = playerTick;
        deadlines.clear();
        for (var entry : update.entries()) deadlines.put(entry.key(),entry.deadlineTick());
    }

    private static Component word(String id) {
        return Component.translatable("gui.forbidden_hex.inscription.ui.word." + id.substring(id.indexOf(':')+1));
    }

    private Core describe(int index) {
        ItemStack stack = index == -2 ? options.equipped() : options.candidates().get(index).stack();
        if (!(stack.getItem() instanceof MagicCoreItem) || MagicCoreItem.semanticVersion(stack)!=MagicCoreItem.REWORK_VERSION)
            return new Core(List.of(),null,null);
        var preview = ReworkCorePlans.preview(wand,stack);
        if (preview.plan()==null) return new Core(List.of(),null,preview.issue());
        var plan = preview.plan();
        ReworkWordCatalog.MainDelivery delivery = plan.syntax().mainDelivery();
        Component carrier = delivery.word()!=null ? word(delivery.word().word().id())
                : Component.translatable(PREFIX+"delivery."+delivery.name().toLowerCase(java.util.Locale.ROOT));
        var family = Component.empty().append(carrier);
        for (var effect : plan.effects()) family.append(" · ").append(word(effect.word().id()));
        var price = plan.price();
        var quote = Component.translatable(PREFIX+"estimate",price.totalPriceU(),price.packages().get(0).priceU());
        return new Core(plan.cooldownKeys(),family,quote);
    }

    private long ticksLeft(long deadline, long playerTick) {
        // The server uses overworld time, which need not match the client's dimension time.
        return Math.max(0, deadline - timing.tick() - Math.max(0, playerTick - receivedAt));
    }

    private long remaining(Core core, long now) {
        long end = 0;
        for (var key : core.keys()) end = Math.max(end,deadlines.getOrDefault(key,0L));
        return ticksLeft(end, now);
    }

    private static String seconds(long ticks) {
        return (ticks/20) + "." + ((ticks%20)*5 < 10 ? "0" : "") + (ticks%20)*5;
    }

    void badge(GuiGraphics g, Font font, int index, int x, int y, int radius, long now) {
        if (timing==null || deadlines.isEmpty()) return;
        long ticks = remaining(cores.computeIfAbsent(index,this::describe),now);
        if (ticks<=0) return;
        String time = ticks>1980 ? "99+" : ticks>=200 ? Long.toString((ticks+19)/20)
                : (ticks+1)/20+"."+((ticks+1)%20)/2;
        int half = font.width(time)/2+3;
        int top = y+radius-6;
        g.fill(x-half,top,x+half+1,top+font.lineHeight+2,0xEF211B2C);
        g.fill(x-half,top,x-half+1,top+font.lineHeight+2,0xFFE4A45A);
        g.drawCenteredString(font,time,x,top+1,0xFFFFD795);
    }

    void center(GuiGraphics g, int x, int y, int radius, long now) {
        if (timing==null) return;
        long shared = ticksLeft(timing.sharedUntil(), now);
        if (shared>0) {
            int top = y-radius-5;
            for (int i=0;i<6;i++) {
                int start = x-15+i*5;
                g.fill(start,top,start+4,top+3,i<shared ? 0xFFFFCF79 : 0xFF625746);
            }
        }
    }

    Component channelStatus() {
        if (timing == null || !timing.channeling()) return null;
        return timing.nextQuote() > 0 ? Component.translatable(PREFIX+"channel_next",timing.nextQuote())
                : Component.translatable(PREFIX+"channel_last");
    }

    List<Component> tooltip(List<Component> base, int hovered, long now) {
        if (base.isEmpty() || hovered<0 && hovered!=-2) return base;
        var core = cores.computeIfAbsent(hovered,this::describe);
        if (core.quote()==null) return base;
        var lines = new ArrayList<>(base);
        if (core.keys().isEmpty()) {
            lines.add(1,core.quote().copy().withStyle(ChatFormatting.RED));
            return lines;
        }
        lines.add(1,Component.translatable(PREFIX+"family",core.family()).withStyle(ChatFormatting.AQUA));
        lines.add(2,core.quote().copy().withStyle(ChatFormatting.GRAY));
        if (timing!=null) {
            long ticks = remaining(core,now);
            long shared = ticksLeft(timing.sharedUntil(), now);
            if (ticks>0 || shared>0)
                lines.add(2,Component.translatable(PREFIX+"remaining",seconds(ticks),seconds(shared))
                        .withStyle(ChatFormatting.GOLD));
        }
        return lines;
    }
}
