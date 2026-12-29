package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.block.entity.AkaishiForbiddenBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 仪式核心的方块实体。保存结构判定出的稳固物摘要（16 个槽位的种类序号，空为 -1），
 * 成功率计算只读这份摘要，不临时扫描世界。加载时把自己登记到结构跟踪器。
 *
 * <p>正在进行的仪式保存在 {@link RitualRun} 里。无法恢复的原始记录单独保留，不参与推进，也不允许覆盖。
 *
 * <p>核心兼作中心基座（docs/ritual-runtime-flow.md v3）：放 1 件中心物品，用来识别仪式。
 */
public final class RitualCoreBlockEntity extends BlockEntity {
    private int[] summary = empty();
    @Nullable
    private RitualRun run;
    @Nullable
    private Tag retainedRun;
    private String suspensionReason;
    /** 中心物品（最多 1 件）。 */
    private ItemStack center = ItemStack.EMPTY;

    public RitualCoreBlockEntity(BlockPos pos, BlockState state) {
        super(AkaishiForbiddenBlockEntities.RITUAL_CORE.get(), pos, state);
    }

    private static int[] empty() {
        int[] slots = new int[RitualLayout.STABILIZER_SLOT_COUNT];
        Arrays.fill(slots, -1);
        return slots;
    }

    public int[] summary() {
        return summary.clone();
    }

    public int stabilizerCount() {
        return (int) Arrays.stream(summary).filter(value -> value >= 0).count();
    }

    /** 只在摘要实际变化时写入并标脏。 */
    public void setSummary(int[] value) {
        if (value.length != RitualLayout.STABILIZER_SLOT_COUNT || Arrays.equals(summary, value)) return;
        summary = value.clone();
        setChanged();
    }

    @Nullable
    public RitualRun run() {
        return run;
    }

    public boolean suspended() {
        return retainedRun != null && run == null;
    }

    @Nullable
    public String suspensionReason() {
        return suspensionReason;
    }

    Component suspensionMessage() {
        return Component.translatableWithFallback("ritual.forbidden_hex.run.suspended",
                "Ritual paused. Original record kept (%s).", suspensionReason);
    }

    private void retain(Tag original, String reason) {
        retainedRun = original.copy();
        suspensionReason = reason;
        run = null;
        woundConfirmation = null;
        com.mojang.logging.LogUtils.getLogger().warn("Suspended ritual at {} ({}); retaining original Run",
                worldPosition, reason);
    }

    void suspendRun(String reason) {
        if (run == null) return;
        retain(run.save(), reason);
        setChanged();
        syncFx(false, false, 0, null, 0);
    }

    RitualNetherTargets.Confirmation woundConfirmation;

    void setRun(@Nullable RitualRun value) {
        woundConfirmation = null;
        if (suspended()) return;
        run = value;
        setChanged();
        if (value == null) syncFx(false, false, 0, null, 0); // 成功 / 失败 / 中止都经过这里
    }

    void markRunChanged() {
        setChanged();
    }

    // ------------------------------------------------ 演出同步（visual/仪式演出_01/视觉规格.md 第 7、8、10 条；不存档）
    private boolean fxRunning;
    private boolean fxEnergized;
    private int fxEnergyPerSecond;
    @Nullable
    private RitualRun.Hold fxHold;
    private int fxMatched;
    private int[] fxSummary = empty();

    /** 客户端：仪式是否在 RUNNING / HOLDING。 */
    public boolean fxRunning() {
        return fxRunning;
    }

    /** 客户端：上一秒是否真正拿到源能（第 7 条供能粒子据此出生）。 */
    public boolean fxEnergized() {
        return fxEnergized;
    }

    /** 客户端：当前阶段每秒源能（点），决定供能粒子的数量和亮度。 */
    public int fxEnergyPerSecond() {
        return fxEnergyPerSecond;
    }

    /** 客户端：卡住原因（与状态提示同取第一个），null 表示没卡住（第 8 条）。 */
    @Nullable
    public RitualRun.Hold fxHold() {
        return fxHold;
    }

    /** 客户端：第 i 位为 1 表示第 i 个稳固物槽对口（§6.3，第 10 条连线亮度）。 */
    public int fxMatched() {
        return fxMatched;
    }

    /** 客户端：运行中同步的稳固物摘要副本（第 10 条连线起点）。 */
    public int[] fxSummary() {
        return fxSummary.clone();
    }

    /** 服务端：演出状态与上次下发的不同才发一次现有方块更新；没变化不发包，不新增网络包。 */
    void syncFx(boolean running, boolean energized, int energyPerSecond, @Nullable RitualRun.Hold hold, int matched) {
        if (level == null || level.isClientSide) return;
        if (running == fxRunning && energized == fxEnergized && energyPerSecond == fxEnergyPerSecond
                && hold == fxHold && matched == fxMatched && Arrays.equals(summary, fxSummary)) return;
        fxRunning = running;
        fxEnergized = energized;
        fxEnergyPerSecond = energyPerSecond;
        fxHold = hold;
        fxMatched = matched;
        fxSummary = summary.clone();
        changed();
    }

    // ------------------------------------------------ 一次性演出（第 6、9 条与第 10 条释放）：不新增网络包
    /**
     * 方块事件 id：仪式结算，参数为 {@link RitualFxHooks#END_SUCCESS} / END_FAILED / END_ABORTED。
     * 原版方块事件包的两个参数各只有 1 字节（0–255），装不下物品 id，所以吞噬改走下面的方块实体同步。
     */
    static final int EVENT_END = 1;

    private record Absorbed(int pedestal, ItemStack item) { }

    /** 服务端：吞噬批次序号（同一 tick 的吞噬算一批），不存档。 */
    private int fxAbsorbSerial;
    private long fxAbsorbTick = Long.MIN_VALUE;
    private final List<Absorbed> fxAbsorbed = new ArrayList<>();
    /** 客户端：已播放的批次序号；-1 = 还没收到过同步（进入区块的首包只记序号，不重播旧批次）。 */
    private int fxAbsorbSeen = -1;

    /** 服务端：阶段点吞噬了 {@link RitualLayout#PEDESTALS} 第 pedestal 个基座上的 item（物品此刻已扣除，飞行只是演出）。 */
    void fxAbsorb(int pedestal, ItemStack item) {
        if (level == null || level.isClientSide || item.isEmpty()
                || pedestal < 0 || pedestal >= RitualLayout.PEDESTALS.size()) return;
        long now = level.getGameTime();
        if (now != fxAbsorbTick) {
            fxAbsorbTick = now;
            fxAbsorbSerial++;
            fxAbsorbed.clear();
        }
        fxAbsorbed.add(new Absorbed(pedestal, item.copyWithCount(1)));
        changed();
    }

    /** 服务端：仪式结算。核心正被拆除时方块已换掉，原版会丢弃这条事件（不播反冲）。 */
    void fxEnd(int outcome) {
        if (level == null || level.isClientSide) return;
        level.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_END, outcome);
    }

    /** 服务端返回 true 让原版把事件广播给附近客户端；客户端交给演出挂钩。 */
    @Override
    public boolean triggerEvent(int id, int param) {
        if (id != EVENT_END) return super.triggerEvent(id, param);
        if (level != null && level.isClientSide) RitualFxHooks.client().ended(this, param);
        return true;
    }

    /** 核心方块的大类（演出身份色）；方块状态没有该属性时为 null。 */
    @Nullable
    public RitualCategory fxCategory() {
        BlockState state = getBlockState();
        return state.hasProperty(RitualProperties.CATEGORY) ? state.getValue(RitualProperties.CATEGORY) : null;
    }

    @Nullable
    private static RitualRun.Hold holdById(String id) {
        for (RitualRun.Hold hold : RitualRun.Hold.values()) if (hold.id().equals(id)) return hold;
        return null;
    }

    /** 中心物品的副本；空表示没有放。 */
    public ItemStack center() {
        return center.copy();
    }

    public boolean hasCenter() {
        return !center.isEmpty();
    }

    /** 放上 1 件中心物品；已有物品或在客户端时拒绝。 */
    public boolean putCenter(ItemStack stack) {
        if (level == null || level.isClientSide || suspended() || run != null || !center.isEmpty() || stack.isEmpty()) return false;
        center = stack.copyWithCount(1);
        changed();
        return true;
    }

    /** 取下中心物品（成功时由运行时消耗，取回或掉落由调用方处理）。 */
    public ItemStack takeCenter() {
        return suspended() ? ItemStack.EMPTY : removeCenter();
    }

    /** 拆除核心时仍按原规则掉落中心物品，不结算已暂停的账本。 */
    ItemStack removeCenter() {
        if (center.isEmpty()) return ItemStack.EMPTY;
        ItemStack taken = center;
        center = ItemStack.EMPTY;
        changed();
        return taken;
    }

    private void changed() {
        setChanged();
        if (level instanceof ServerLevel server) server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    public static void tick(net.minecraft.world.level.Level level, BlockPos pos, BlockState state, RitualCoreBlockEntity entity) {
        RitualRuntime.tick(level, pos, state, entity);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            RitualStructureTracker.add(server, worldPosition);
        }
    }

    @Override
    public void setRemoved() {
        if (level instanceof ServerLevel server) RitualStructureTracker.remove(server, worldPosition);
        super.setRemoved();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putIntArray("Stabilizers", summary);
        if (retainedRun != null) tag.put("Run", retainedRun.copy());
        else if (run != null) tag.put("Run", run.save());
        if (!center.isEmpty()) tag.put("Center", center.save(new CompoundTag()));
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        int[] saved = tag.getIntArray("Stabilizers");
        int[] loaded = empty();
        int kinds = RitualStabilizerKind.values().length;
        if (saved.length == RitualLayout.STABILIZER_SLOT_COUNT) {
            for (int i = 0; i < saved.length; i++) loaded[i] = saved[i] >= 0 && saved[i] < kinds ? saved[i] : -1;
        }
        summary = loaded;
        woundConfirmation = null;
        center = tag.contains("Center") ? ItemStack.of(tag.getCompound("Center")) : ItemStack.EMPTY;
        if (!center.isEmpty()) center.setCount(1);
        run = null;
        retainedRun = null;
        suspensionReason = null;
        Tag savedRun = tag.get("Run");
        if (savedRun == null) return;
        if (!(savedRun instanceof CompoundTag ledger)) {
            retain(savedRun, "invalid_ledger");
            return;
        }
        try {
            RitualRun restored = RitualRun.load(ledger);
            // Sustained fields already consumed the centre on success. Never demand or consume it twice.
            if (restored.sustain == null ? !RitualRuntime.centerMatches(this, restored.definition) : hasCenter()) {
                retain(savedRun, "center_mismatch");
                return;
            }
            if (restored.travel != null && !restored.travel.validPrice(restored.definition.outcomes().get(0), worldPosition)) {
                retain(savedRun, "invalid_quote");
                return;
            }
            run = restored;
        } catch (RitualSnapshot.Invalid invalid) {
            retain(savedRun, invalid.reason);
        } catch (RuntimeException malformed) {
            retain(savedRun, "invalid_ledger");
            com.mojang.logging.LogUtils.getLogger().warn("Could not decode ritual at {}", worldPosition, malformed);
        }
    }

    /**
     * 只同步展示需要的数据：中心物品，以及运行中的演出状态（Fx）。掷骰结果、计时、发起者不发给客户端。
     * Fx 不存档：读档或重启后第一秒的同步会补上。
     */
    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        if (!center.isEmpty()) tag.put("Center", center.save(new CompoundTag()));
        if (fxRunning) {
            CompoundTag fx = new CompoundTag();
            fx.putBoolean("Energized", fxEnergized);
            fx.putInt("EnergyPerSecond", fxEnergyPerSecond);
            if (fxHold != null) fx.putString("Hold", fxHold.id());
            fx.putInt("Matched", fxMatched);
            fx.putIntArray("Stabilizers", fxSummary);
            tag.put("Fx", fx);
        }
        if (fxAbsorbSerial != 0) {
            tag.putInt("AbsorbSerial", fxAbsorbSerial);
            ListTag absorbed = new ListTag();
            for (Absorbed entry : fxAbsorbed) {
                CompoundTag one = new CompoundTag();
                one.putInt("Pedestal", entry.pedestal());
                one.put("Item", entry.item().save(new CompoundTag()));
                absorbed.add(one);
            }
            if (!absorbed.isEmpty()) tag.put("Absorbed", absorbed);
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag) {
        center = tag.contains("Center") ? ItemStack.of(tag.getCompound("Center")) : ItemStack.EMPTY;
        CompoundTag fx = tag.getCompound("Fx");
        fxRunning = tag.contains("Fx");
        fxEnergized = fx.getBoolean("Energized");
        fxEnergyPerSecond = Math.max(0, fx.getInt("EnergyPerSecond"));
        fxHold = holdById(fx.getString("Hold"));
        fxMatched = fx.getInt("Matched");
        int[] stabilizers = fx.getIntArray("Stabilizers");
        fxSummary = stabilizers.length == RitualLayout.STABILIZER_SLOT_COUNT ? stabilizers : empty();
        if (level != null && !level.isClientSide) return; // 只有客户端播放演出
        int serial = tag.getInt("AbsorbSerial");
        boolean replay = fxAbsorbSeen >= 0 && serial != fxAbsorbSeen;
        fxAbsorbSeen = serial;
        RitualFxHooks.Client hooks = RitualFxHooks.client();
        hooks.coreSynced(this);
        if (!replay) return;
        ListTag absorbed = tag.getList("Absorbed", Tag.TAG_COMPOUND);
        for (int i = 0; i < absorbed.size(); i++) {
            CompoundTag one = absorbed.getCompound(i);
            ItemStack item = ItemStack.of(one.getCompound("Item"));
            if (!item.isEmpty()) hooks.absorb(this, one.getInt("Pedestal"), item, i);
        }
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(net.minecraft.network.Connection connection, ClientboundBlockEntityDataPacket packet) {
        CompoundTag tag = packet.getTag();
        handleUpdateTag(tag == null ? new CompoundTag() : tag);
    }
}
