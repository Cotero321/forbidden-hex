package com.example.akaishi.forbidden.menu;

import com.example.akaishi.forbidden.block.entity.AkaishiInscriptionTableBlockEntity;
import com.example.akaishi.forbidden.item.AkaishiMagicItems;
import com.example.akaishi.forbidden.item.MagicCoreItem;
import com.example.akaishi.forbidden.magic.ClientMagicData;
import com.example.akaishi.forbidden.magic.MagicState;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.rework.ReworkInscription;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

public final class AkaishiInscriptionTableMenu extends AbstractContainerMenu {
    public static final int IMAGE_WIDTH = InscriptionTableLayout.WIDTH, IMAGE_HEIGHT = InscriptionTableLayout.HEIGHT;
    /** Approved inscription-table coordinates; CoreLayout remains the shared capacity policy. */
    public static final int CORE_X = InscriptionTableLayout.CORE_X, CORE_Y = InscriptionTableLayout.CORE_Y;
    /** 输入槽：毛笔 / 4 个投墨口（投入即按种类吸收）。 */
    public static final int BRUSH_X = InscriptionTableLayout.BRUSH_X, BRUSH_Y = InscriptionTableLayout.BRUSH_Y;
    public static final int INK_X = InscriptionTableLayout.INK_X, INK_Y = InscriptionTableLayout.INK_Y;
    /** 右下产物槽：雕刻完成后刻好的核心出现在这里（只能取出）。 */
    public static final int PRODUCT_X = InscriptionTableLayout.PRODUCT_X, PRODUCT_Y = InscriptionTableLayout.PRODUCT_Y;
    public static final int PLAYER_X = InscriptionTableLayout.PLAYER_X, PLAYER_INV_Y = InscriptionTableLayout.PLAYER_Y,
            HOTBAR_Y = InscriptionTableLayout.HOTBAR_Y;
    public static final int BUTTON_ENGRAVE = 100;
    public static final int BUTTON_REMOVE_BASE = 90;
    public static final int BUTTON_CLEAR = 101;
    public static final int BUTTON_CONTINUE = 102;
    public static final int BUTTON_SLOT_BASE = 110;
    public static final int BUTTON_TARGET_BASE = 120;
    public static final List<String> TARGET_WORDS = List.of("", WordKey.SELF.word().id(),
            WordKey.YOU.word().id(), WordKey.OTHER.word().id());
    /** 原版按钮包以有符号 byte 传输。词占 0..65，墨占 70..85，删除占 90..97。 */
    public static final int BUTTON_WORD_BASE = 0;
    public static final int BUTTON_INK_BASE = 70;
    public static final int PAGE_SIZE = 4;
    private final Container container;
    private final AkaishiInscriptionTableBlockEntity table;
    private final Player player;
    /** 原版数据槽每次只传输一个 short。 */
    private static final int WORD_MASKS = (AkaishiInscriptionTableBlockEntity.WORD_IDS.length + 15) / 16;
    private static final int INK_MASK = WORD_MASKS, SYNC_MASKS = WORD_MASKS + 1;
    private final int[] syncMasks = new int[SYNC_MASKS];

    enum Feedback { WRITE, ERASE, CLEAR, ENGRAVE, REOPEN, REJECT }

    private static final Feedback[] FEEDBACK_TYPES = Feedback.values();
    private int feedback;
    private BiConsumer<Feedback, Integer> feedbackListener;

    void onFeedback(BiConsumer<Feedback, Integer> listener) {
        feedbackListener = listener;
    }

    private void recordFeedback(Feedback action, int wordMask) {
        // One vanilla short: eight affected word slots, three action bits, five sequence bits.
        // The sequence distinguishes repeated operations before the previous animation ends.
        int sequence = ((feedback >>> 11) + 1) & 31;
        feedback = (sequence << 11) | ((action.ordinal() + 1) << 8) | wordMask;
    }

    private final DataSlot feedbackData = new DataSlot() {
        @Override public int get() { return feedback; }

        @Override public void set(int value) {
            int unsigned = value & 0xffff;
            if (unsigned == feedback) return;
            feedback = unsigned;
            int action = (feedback >>> 8 & 7) - 1;
            if (feedbackListener != null && action >= 0 && action < FEEDBACK_TYPES.length) {
                feedbackListener.accept(FEEDBACK_TYPES[action], feedback & 255);
            }
        }
    };

    private static final int INK_COUNT = AkaishiInscriptionTableBlockEntity.INK_SLOTS;
    private static final int HIGH_CHARGES = AkaishiInscriptionTableBlockEntity.INSCRIPTION_DATA_COUNT + SYNC_MASKS;
    /** Keep the original slot and mask indexes. Each balance needs a second short above 32767. */
    private final ContainerData data = new ContainerData() {
        @Override public int getCount() {
            return HIGH_CHARGES + INK_COUNT;
        }
        @Override public int get(int i) {
            int base = AkaishiInscriptionTableBlockEntity.INSCRIPTION_DATA_COUNT;
            if (i >= HIGH_CHARGES) return table == null ? 0 : table.get(INK_COUNT + i - HIGH_CHARGES) >>> 16;
            if (i >= INK_COUNT && i < 2 * INK_COUNT) return table == null ? 0 : table.get(i) & 0xffff;
            if (i < base) return table == null ? 0 : table.get(i);
            return syncMasks[i - base];
        }
        @Override public void set(int i, int value) {
            int base = AkaishiInscriptionTableBlockEntity.INSCRIPTION_DATA_COUNT;
            if (i >= HIGH_CHARGES) {
                int index = INK_COUNT + i - HIGH_CHARGES;
                if (table != null) table.set(index, (table.get(index) & 0xffff) | ((value & 0x7fff) << 16));
            } else if (i >= INK_COUNT && i < 2 * INK_COUNT) {
                if (table != null) table.set(i, (table.get(i) & 0xffff0000) | (value & 0xffff));
            } else if (i < base) {
                if (table != null) table.set(i, value);
            } else {
                syncMasks[i - base] = value;
            }
        }
    };

    /** 服务端重算解锁掩码（供数据槽同步）。 */
    private void refreshSyncMasks() {
        int[] masks = new int[SYNC_MASKS];
        if (table != null && player != null) {
            for (String id : table.unlockedWords(player)) {
                int idx = AkaishiInscriptionTableBlockEntity.wordIndexOf(id);
                if (idx < 0) continue;
                masks[idx / 16] |= 1 << (idx % 16);
            }
            for (String id : table.unlockedInks(player)) {
                int idx = AkaishiInscriptionTableBlockEntity.typeIndexOf(id);
                if (idx >= 0) masks[INK_MASK] |= 1 << idx;
            }
        }
        System.arraycopy(masks, 0, syncMasks, 0, SYNC_MASKS);
    }

    public int tableSlot() { return table == null ? 0 : table.selectedSlot(); }
    public String selectedWord(int slot) { return table == null ? "" : table.selectedWord(slot); }
    /** 某词位冻结的墨；空 = 该位没词或未记录（渲染时回落到当前选中的墨）。 */
    public String selectedWordInk(int slot) { return table == null ? "" : table.selectedWordInk(slot); }
    public String selectedInk() { return table == null ? "" : table.selectedInk(); }
    public String targetWord() { return table == null ? "" : table.targetWord(); }
    /** 核内该槽的词 id（旧词或新词表 id 均原样返回，供显示；未知 id 由 MagicGlyphs 决定不画）。 */
    public String coreWord(int slot) { return coreStack().getItem() instanceof MagicCoreItem ? MagicCoreItem.displayWord(coreStack(), slot) : ""; }
    public String coreInk(int slot) { return coreStack().getItem() instanceof MagicCoreItem ? MagicCoreItem.ink(coreStack(), slot) : ""; }
    public int coreLevel() { return coreStack().getItem() instanceof MagicCoreItem ? MagicCoreItem.level(coreStack()) : 0; }
    /**
     * 玩家魔法师等级。写入容量看它，不看<b>待刻核</b>的等级 ——
     * 空白核是 0 级（还没有词），若拿它算容量，八位会全封，永远写不进去。
     */
    public int playerLevel() {
        if (player != null && !player.level().isClientSide) {
            MagicState state = MagicStates.state(player);
            return state == null ? MagicState.DEFAULT_LEVEL : state.level();
        }
        return ClientMagicData.snapshot().level();
    }
    public int openSlotCount() { return CoreLayout.openSlotCount(playerLevel()); }
    /** 已解锁墨（由同步掩码得出，客户端同样可用）。 */
    public Set<String> unlockedInks() {
        Set<String> out = new java.util.LinkedHashSet<>();
        for (int i = 0; i < AkaishiInscriptionTableBlockEntity.INK_IDS.length; i++) {
            if ((syncMasks[INK_MASK] >>> i & 1) != 0) out.add(AkaishiInscriptionTableBlockEntity.INK_IDS[i]);
        }
        return out;
    }

    /** 已解锁词（由同步掩码得出，客户端同样可用）。 */
    public Set<String> unlockedWords() {
        Set<String> out = new java.util.LinkedHashSet<>();
        for (int i = 0; i < AkaishiInscriptionTableBlockEntity.WORD_IDS.length; i++) {
            int bit = syncMasks[i / 16] >>> (i % 16);
            if ((bit & 1) != 0) out.add(AkaishiInscriptionTableBlockEntity.WORD_IDS[i]);
        }
        return out;
    }
    /** 输入槽里的核心（待刻）。 */
    public ItemStack inputCore() { return slotStack(AkaishiInscriptionTableBlockEntity.CORE_SLOT); }
    /** 产物槽里的核心（已刻完的产物）。 */
    public ItemStack productCore() { return slotStack(AkaishiInscriptionTableBlockEntity.PRODUCT_SLOT); }
    private ItemStack slotStack(int index) { return index < slots.size() ? slots.get(index).getItem() : ItemStack.EMPTY; }
    /** 兼容旧调用：默认指输入槽的核心。 */
    public ItemStack coreStack() { return inputCore(); }

    public ItemStack draftCore() {
        ItemStack core = inputCore().copy();
        if (!(core.getItem() instanceof MagicCoreItem)) return ItemStack.EMPTY;
        if (AkaishiInscriptionTableBlockEntity.coreIssue(core) != null) return core;   // 旧核原样展示，不套草稿
        var words = new net.minecraft.nbt.ListTag();
        var inks = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < 8; i++) {
            String word = selectedWord(i);
            String ink = selectedWordInk(i);
            words.add(net.minecraft.nbt.StringTag.valueOf(word));
            inks.add(net.minecraft.nbt.StringTag.valueOf(word.isEmpty() ? "" : ink.isEmpty() ? selectedInk() : ink));
        }
        core.getOrCreateTag().put(MagicCoreItem.WORDS_TAG, words);
        core.getOrCreateTag().put(MagicCoreItem.WORD_INKS_TAG, inks);
        core.getOrCreateTag().putInt(MagicCoreItem.SEMANTIC_VERSION_TAG, MagicCoreItem.REWORK_VERSION);
        MagicCoreItem.setTargetWord(core.getOrCreateTag(), targetWord());
        return core;
    }

    /** 该种墨的累计耐久（列表显示用，不含背包）。 */
    public int inkStock(String inkId) { return table == null ? 0 : table.inkChargeOf(inkId); }

    /** 机器自身槽位数量；玩家槽从该下标开始。 */
    public int machineSlotCount() { return AkaishiInscriptionTableBlockEntity.SLOT_COUNT; }

    public AkaishiInscriptionTableMenu(int id, Inventory inv, AkaishiInscriptionTableBlockEntity table) {
        super(AkaishiForbiddenMenuRegs.INSCRIPTION_TABLE.get(), id);
        player = inv.player; this.table = table;
        // 容器直接用方块实体：所有写入都会经过其 setItem（墨槽在此吸收消耗）
        container = table == null ? new SimpleContainer(AkaishiInscriptionTableBlockEntity.SLOT_COUNT) : table;
        addDataSlots(data);   // 同步墨数据 + 当前选择 + 解锁掩码
        if (player.level().isClientSide || player instanceof ServerPlayer server
                && AkaishiForbiddenMenuRegs.supportsInscriptionFeedback(server)) {
            addDataSlot(feedbackData);
        }
        refreshSyncMasks();
        addSlot(new Slot(container, AkaishiInscriptionTableBlockEntity.CORE_SLOT, CORE_X, CORE_Y) {
            @Override public boolean mayPlace(ItemStack stack) { return stack.getItem() instanceof MagicCoreItem; }
        });
        addSlot(new Slot(container, AkaishiInscriptionTableBlockEntity.BRUSH_SLOT, BRUSH_X, BRUSH_Y) {
            @Override public boolean mayPlace(ItemStack stack) { return stack.is(AkaishiMagicItems.magicBrush.get()); }
        });
        for (int i = AkaishiInscriptionTableBlockEntity.MAIN_INK_SLOT; i < AkaishiInscriptionTableBlockEntity.INK_INPUT_END; i++) {
            final int slot = i;
            addSlot(new Slot(container, slot,
                    INK_X + (i - AkaishiInscriptionTableBlockEntity.MAIN_INK_SLOT) * InscriptionTableLayout.INK_PITCH, INK_Y) {
                @Override public boolean mayPlace(ItemStack stack) {
                    // 输入槽：任何墨都可投入（会按种类自动合并），但要有可容纳的槽
                    return isInk(stack) && table != null
                            && table.canAccept(AkaishiInscriptionTableBlockEntity.inkTypeId(stack));
                }
                @Override public boolean mayPickup(Player p) { return false; }   // 只进不出
            });
        }
        // 产物槽：只能取出，不能放入
        addSlot(new Slot(container, AkaishiInscriptionTableBlockEntity.PRODUCT_SLOT, PRODUCT_X, PRODUCT_Y) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
        });
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            addSlot(new Slot(inv, col + row * 9 + 9, PLAYER_X + col * 18, PLAYER_INV_Y + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col, PLAYER_X + col * 18, HOTBAR_Y));
    }

    private static boolean isInk(ItemStack stack) {
        for (var ink : AkaishiMagicItems.inks().values()) if (stack.is(ink.get())) return true;
        return false;
    }
    private List<String> words() { return new ArrayList<>(unlockedWords()); }

    @Override public boolean clickMenuButton(Player player, int id) {
        if (table == null || player.level().isClientSide || !stillValid(player)) return false;
        table.prefillDraftsFromCore();
        if (id >= BUTTON_REMOVE_BASE && id < BUTTON_REMOVE_BASE + 8) {
            int slot = id - BUTTON_REMOVE_BASE;
            boolean hadWord = !table.selectedWord(slot).isEmpty();
            table.removeDraft(slot);
            if (hadWord) recordFeedback(Feedback.ERASE, 1 << slot);
            return true;
        }
        if (id == BUTTON_CLEAR) {
            int mask = wordMask();
            boolean hadTarget = !table.targetWord().isEmpty();
            table.clearDrafts();
            if (mask != 0 || hadTarget) recordFeedback(Feedback.CLEAR, mask);
            return true;
        }
        if (id == BUTTON_CONTINUE) {
            Component fail = table.continueEditing();
            finishEdit(player, fail, Feedback.REOPEN, wordMask());
            return true;
        }
        if (id == BUTTON_ENGRAVE) {
            int mask = wordMask();
            Component fail = table.tryEngrave(player);
            finishEdit(player, fail, Feedback.ENGRAVE, mask);
            return true;
        }
        if (id >= BUTTON_SLOT_BASE && id < BUTTON_SLOT_BASE + 8) { table.selectSlot(id - BUTTON_SLOT_BASE); return true; }
        if (id >= BUTTON_TARGET_BASE && id < BUTTON_TARGET_BASE + TARGET_WORDS.size()) {
            String target = TARGET_WORDS.get(id - BUTTON_TARGET_BASE);
            if (!target.isEmpty() && !unlockedWords().contains(target)) return false;
            Component fail = table.selectTargetWord(target);
            if (fail != null) {
                player.displayClientMessage(fail.copy().withStyle(ChatFormatting.RED), true);
                return false;
            }
            return true;
        }
        if (id >= BUTTON_WORD_BASE && id < BUTTON_INK_BASE) {
            List<String> words = words(); int index = id - BUTTON_WORD_BASE;
            if (index >= 0 && index < words.size() && ReworkInscription.known(words.get(index))) {
                int slot = table.selectedSlot();
                String word = words.get(index);
                Component fail = table.draftIssue(word, player);
                if (fail != null) {
                    reportRejection(player, fail, 1 << slot);
                    return false;
                }
                boolean changed = !word.equals(table.selectedWord(slot))
                        || !table.selectedInk().equals(table.selectedWordInk(slot));
                boolean written = table.setDraft(word, player);
                if (written && changed) recordFeedback(Feedback.WRITE, 1 << slot);
                return written;
            }
        }
        if (id >= BUTTON_INK_BASE && id < BUTTON_INK_BASE + 16) {
            // 与客户端同序：都取掩码得出的 unlockedInks（INK_IDS 序），避免服务端另取一份列表而错位
            List<String> inks = new ArrayList<>(unlockedInks()); int index = id - BUTTON_INK_BASE;
            if (index >= 0 && index < inks.size()) { table.selectInk(inks.get(index), player); return true; }
        }
        return false;
    }

    private int wordMask() {
        int mask = 0;
        for (int slot = 0; slot < 8; slot++) {
            if (!table.selectedWord(slot).isEmpty()) mask |= 1 << slot;
        }
        return mask;
    }

    private void finishEdit(Player player, Component fail, Feedback success, int mask) {
        if (fail == null) {
            recordFeedback(success, mask);
        } else {
            reportRejection(player, fail, 0);
        }
    }

    private void reportRejection(Player player, Component fail, int mask) {
        player.displayClientMessage(fail.copy().withStyle(ChatFormatting.RED), true);
        recordFeedback(Feedback.REJECT, mask);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        ItemStack result = ItemStack.EMPTY; Slot slot = slots.get(index);
        if (!slot.hasItem()) return result;
        ItemStack current = slot.getItem(); result = current.copy();
        if (index < AkaishiInscriptionTableBlockEntity.SLOT_COUNT) {
            if (!moveItemStackTo(current, AkaishiInscriptionTableBlockEntity.SLOT_COUNT, slots.size(), true)) return ItemStack.EMPTY;
        } else if (current.getItem() instanceof MagicCoreItem) {
            if (!moveItemStackTo(current, 0, 1, false)) return ItemStack.EMPTY;
        } else if (current.is(AkaishiMagicItems.magicBrush.get())) {
            if (!moveItemStackTo(current, 1, 2, false)) return ItemStack.EMPTY;
        } else if (isInk(current)) {
            if (!moveItemStackTo(current, AkaishiInscriptionTableBlockEntity.MAIN_INK_SLOT,
                    AkaishiInscriptionTableBlockEntity.INK_INPUT_END, false)) return ItemStack.EMPTY;
        } else return ItemStack.EMPTY;
        if (current.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        return result;
    }
    @Override public boolean stillValid(Player player) { return container.stillValid(player); }

    /** 服务端每 tick 吸收输入槽里的墨瓶，并重算解锁掩码（走原版槽位同步，不会留下预测残影）。 */
    @Override public void broadcastChanges() {
        if (table != null && player != null && !player.level().isClientSide) {
            table.tickAbsorbInk();
            table.prefillDraftsFromCore();
            refreshSyncMasks();
        }
        super.broadcastChanges();
    }

    /** 关界面时再吸收一次，避免“放进去还没到 tick 就关闭”而残留。 */
    @Override public void removed(Player player) {
        if (table != null && !player.level().isClientSide) {
            table.tickAbsorbInk();
        }
        super.removed(player);
    }
}
