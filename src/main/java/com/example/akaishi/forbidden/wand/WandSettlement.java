package com.example.akaishi.forbidden.wand;

import com.example.akaishi.forbidden.engine.LevelTasks;
import com.example.akaishi.forbidden.magic.MagicState;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.ancient.AncientStanceBlade;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import java.util.List;

/** 玩家每源单份额外恢复；50tick潮汐不再经过20tick轮询量化。 */
public final class WandSettlement {
    private WandSettlement() {}
    public static void register() { LevelTasks.register("wand.settlement", WandSettlement::serverTick); }

    private static void serverTick(ServerLevel level) {
        long now = level.getServer().overworld().getGameTime();
        for (ServerPlayer player : level.players()) {
            try { settleOne(player, now); }
            catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(WandSettlement.class)
                        .error("[AkaishiMagic] 法杖恢复结算失败，玩家={}", player.getUUID(), e);
            }
        }
        if (level == level.getServer().overworld() && now % 20 == 0) {
            WandSessionLinks.cleanup(level.getServer());
            WandComboTracker.cleanupOffline(level.getServer());
        }
    }

    /** 同服务器tick重复调用不重复恢复，供世界测试调用。 */
    public static void settleOne(ServerPlayer player, long serverTick) {
        MagicState state = MagicStates.state(player);
        if (state == null || !state.beginExtraRecoveryTick(serverTick)) return;
        List<ItemStack> held = List.of(player.getMainHandItem(), player.getOffhandItem());
        float threshold = 1f;
        boolean found = false;
        for (ItemStack wand : held) {
            if (!WandModifiers.validWand(wand)) continue;
            float candidate = WandModifiers.resolve(wand, MagicSource.DEFAULT, List.of(), 0f, 1).heatThresholdMul();
            threshold = found ? Math.max(threshold, candidate) : candidate;
            found = true;
        }
        state.setHeatThresholdMul(threshold);
        ItemStack sheathed = AncientStanceBlade.recoveryWand(player);
        List<ItemStack> stanceReceivers = sheathed.isEmpty() ? held : List.of(sheathed, held.get(0), held.get(1));
        var stanceBalance = WandItem.extraExact(sheathed, AncientStanceBlade.SOURCE);
        for (MagicSource source : MagicSource.values()) {
            List<ItemStack> candidates = source == AncientStanceBlade.SOURCE ? stanceReceivers : held;
            ItemStack receiver = ItemStack.EMPTY;
            WandModifiers selected = null;
            // 两手均校正已有余额；每源只给第一根未满合法手持杖。
            for (ItemStack wand : candidates) {
                if (!WandModifiers.validWand(wand)) continue;
                WandModifiers mods = WandModifiers.resolve(wand, source, List.of(), 0f, 1);
                float cap = WandModifiers.extraPoolCapacity(mods.parts(), state.poolCapacity(source), source);
                var exactCap = com.example.akaishi.forbidden.magic.rework.LegacyResourceProjection.importFiniteFloat(cap);
                WandItem.clampExtraExact(wand, source, exactCap);
                if (receiver.isEmpty() && WandItem.extraExact(wand, source).compareTo(exactCap) < 0) { receiver = wand; selected = mods; }
            }
            int interval = selected == null ? 100 : Math.round(selected.extraRegenInterval() * 20);
            if (state.extraRecoveryClock(source).advance(interval, selected != null)) {
                float cap = WandModifiers.extraPoolCapacity(selected.parts(), state.poolCapacity(source), source);
                float amount = WandModifiers.extraRegenAmount(selected.parts(), source);
                if (receiver == sheathed) amount *= AncientStanceBlade.RECOVERY_MULTIPLIER;
                WandItem.addExtraExact(receiver, source, com.example.akaishi.forbidden.magic.rework.LegacyResourceProjection.importFiniteFloat(amount));
                WandItem.clampExtraExact(receiver, source, com.example.akaishi.forbidden.magic.rework.LegacyResourceProjection.importFiniteFloat(cap));
            }
        }
        if (!sheathed.isEmpty()) AncientStanceBlade.saveRecovery(player, sheathed,
                !stanceBalance.equals(WandItem.extraExact(sheathed, AncientStanceBlade.SOURCE)));
    }
}
