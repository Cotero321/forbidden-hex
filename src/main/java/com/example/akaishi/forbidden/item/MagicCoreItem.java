package com.example.akaishi.forbidden.item;

import com.example.akaishi.forbidden.api.magic.*;
import com.example.akaishi.forbidden.magic.table.*;
import com.example.akaishi.forbidden.menu.CoreLayout;
import com.example.akaishi.forbidden.magic.formula.SpellPlanTooltips;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog;
import com.example.akaishi.forbidden.magic.rework.ReworkSpellNormalizer;
import com.example.akaishi.forbidden.magic.rework.ReworkInscription;
import com.example.akaishi.forbidden.visual.ItemTooltipMode;
import dev.architectury.platform.Platform;
import dev.architectury.utils.Env;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import java.util.List;

/** 四源咒核，词和墨始终保留八槽对应关系。 */
public final class MagicCoreItem extends Item {
    public static final int SLOTS = 8;
    public static final String SOURCE_TAG = "Source", LEVEL_TAG = "Level", WORDS_TAG = "Words", WORD_INKS_TAG = "WordInks";
    public static final String SEMANTIC_VERSION_TAG = "SemanticVersion";
    public static final String TARGET_WORD_TAG = "TargetWord";
    public static final int LEGACY_VERSION = 1, REWORK_VERSION = 3;
    private final MagicSource source;
    public MagicCoreItem(MagicSource source) { super(new Properties().stacksTo(1)); this.source = source; }
    public MagicSource source() { return source; }

    @Override public Component getName(ItemStack stack) {
        String first = null, last = null;
        int firstSlot = -1, lastSlot = -1;
        for (int i = 0; i < SLOTS; i++) {
            String label = wordLabel(displayWord(stack, i));
            if (label == null) continue;
            if (first == null) { first = label; firstSlot = i; }
            last = label; lastSlot = i;
        }
        if (first == null) return super.getName(stack);
        return firstSlot == lastSlot ? Component.translatable("item.forbidden_hex.magic_core.engraved", first, source(stack).label())
                : Component.translatable("item.forbidden_hex.magic_core.engraved_pair", first, last, source(stack).label());
    }

    public record Summary(SpellPlan result, Component reason) {}

    private static ReworkSpellNormalizer.Result syntax(ItemStack stack) {
        var tokens = new java.util.ArrayList<String>();
        for (int slot = 0; slot < SLOTS; slot++) {
            String word = rawWord(stack,slot);
            if (!word.isEmpty()) tokens.add(word);
        }
        return ReworkSpellNormalizer.normalize(new ReworkSpellNormalizer.Request(
                ReworkInscription.withTarget(tokens,rawTargetWord(stack))));
    }

    public static String mainInkId(ItemStack stack) {
        if (semanticVersion(stack) == REWORK_VERSION) {
            var effects = syntax(stack).effects();
            if (effects.isEmpty()) return "";
            String primary = effects.get(0).id();
            for (int slot = 0; slot < SLOTS; slot++)
                if (primary.equals(rawWord(stack,slot))) return ink(stack,slot);
            return "";
        }
        for (int slot = 0; slot < SLOTS; slot++) {
            if (word(stack, slot).isEmpty()) continue;
            String inkId = ink(stack, slot);
            if (!inkId.isEmpty()) return inkId;
        }
        return "";
    }

    public static Summary summarize(ItemStack stack) {
        var compiled = SpellPlans.fromCore(stack, mainInkId(stack), 0f, 0);
        if (compiled.ok()) return new Summary(compiled.plan(), null);
        var error = compiled.diagnostics().stream().filter(d -> d.severity() == CompileDiagnostic.Severity.ERROR)
                .findFirst();
        return new Summary(null, error.map(d -> Component.translatable("item.forbidden_hex.magic_core.plan_error." + d.code()))
                .orElse(Component.translatable("item.forbidden_hex.magic_core.sum_reason.none")));
    }

    @Override public void appendHoverText(ItemStack stack, Level world, List<Component> tooltip, TooltipFlag flag) {
        ItemTooltipMode mode = Platform.getEnvironment() == Env.CLIENT
                ? ItemTooltipMode.select(Screen.hasShiftDown(), Screen.hasControlDown()) : ItemTooltipMode.SUMMARY;
        appendDetails(stack, tooltip, mode);
    }

    public static void appendDetails(ItemStack stack, List<Component> tooltip, ItemTooltipMode mode) {
        tooltip.add(Component.translatable("item.forbidden_hex.magic_core.tip.source_label", source(stack).label())
                .withStyle(ChatFormatting.AQUA));
        boolean rework = semanticVersion(stack) == REWORK_VERSION;
        int count = 0;
        String target = rework ? rawTargetWord(stack) : "";
        for (int i = 0; i < SLOTS; i++) {
            String word = rawWord(stack, i);
            if (word.isEmpty()) continue;
            if (rework && ReworkWordCatalog.isTargetWord(word)) {
                if (target.isEmpty()) target = word;
            } else count++;
        }
        tooltip.add(Component.translatable("item.forbidden_hex.magic_core.tip.inlaid", count, SLOTS)
                .withStyle(ChatFormatting.GRAY));
        if (ReworkWordCatalog.isTargetWord(target)) {
            tooltip.add(Component.translatable("item.forbidden_hex.magic_core.tip.target",
                    MagicGlyphs.leading(target, Component.literal(wordLabel(target)))).withStyle(ChatFormatting.AQUA));
        }
        if (mode != ItemTooltipMode.SUMMARY) {
            tooltip.add(Component.translatable("item.forbidden_hex.magic_core.tip.level", level(stack),
                    CoreLayout.openSlotCount(level(stack))).withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("item.forbidden_hex.magic_core.tip.section." +
                    (mode == ItemTooltipMode.USAGE ? "usage" : "technical")).withStyle(ChatFormatting.GOLD));
        }
        String compatibilityIssue = rework ? null : legacyEditIssue(stack);
        if (rework) {
            // 新核不走旧编译预览：施放数值由法杖部件决定（2026-11-28）。
            tooltip.add(Component.translatable(count == 0 ? "item.forbidden_hex.magic_core.tip.hint"
                    : "item.forbidden_hex.magic_core.tip.rework").withStyle(ChatFormatting.DARK_GRAY));
        } else if (compatibilityIssue != null) {
            tooltip.add(Component.translatable("item.forbidden_hex.magic_core.plan_error." + compatibilityIssue)
                    .withStyle(ChatFormatting.RED));
        } else if (count == 0) {
            tooltip.add(Component.translatable("item.forbidden_hex.magic_core.tip.hint").withStyle(ChatFormatting.DARK_GRAY));
        } else {
            var summary = summarize(stack);
            if (summary.result() == null) tooltip.add(summary.reason().copy().withStyle(ChatFormatting.RED));
            else SpellPlanTooltips.append(tooltip, summary.result(), mode, 0f);
        }
        if (mode == ItemTooltipMode.USAGE) {
            tooltip.add(Component.translatable("item.forbidden_hex.magic_core.tip.socket").withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("item.forbidden_hex.magic_core.tip.edit").withStyle(ChatFormatting.GRAY));
        } else if (mode == ItemTooltipMode.TECHNICAL) {
            tooltip.add(Component.translatable("item.forbidden_hex.magic_core.tip.base_preview").withStyle(ChatFormatting.DARK_GRAY));
            tooltip.add(Component.translatable("item.forbidden_hex.magic_core.tip.source", source(stack).label(), source(stack).id())
                    .withStyle(ChatFormatting.DARK_GRAY));
            tooltip.add(Component.translatable("item.forbidden_hex.magic_core.tip.section.slots").withStyle(ChatFormatting.GOLD));
            appendSlots(stack, tooltip);
        }
        tooltip.add(Component.translatable("item.forbidden_hex.magic_core.tip.more").withStyle(ChatFormatting.DARK_GRAY));
    }

    public static void appendSlots(ItemStack stack, List<Component> tooltip) {
        var syntax = semanticVersion(stack) == REWORK_VERSION ? syntax(stack) : null;
        MagicInkDef mainInk = syntax == null ? MagicInkTable.get(mainInkId(stack)) : null;
        for (int slot = 0; slot < SLOTS; slot++) {
            String wordId = entry(stack, WORDS_TAG, slot);
            if (wordId.isEmpty() || syntax != null && ReworkWordCatalog.isTargetWord(wordId)) continue;
            String label = wordLabel(wordId);
            String inkId = entry(stack, WORD_INKS_TAG, slot);
            MagicInkDef ink = MagicInkTable.get(inkId);
            Component wordLabel = label == null ? Component.literal(wordId).withStyle(ChatFormatting.RED)
                    : MagicGlyphs.leading(wordId, Component.literal(label));
            Component inkLabel;
            if (syntax != null && syntax.semanticStatus()==ReworkSpellNormalizer.SemanticStatus.NORMALIZED
                    && syntax.normalizedWords().stream().noneMatch(word -> word.id().equals(wordId))) {
                inkLabel = Component.translatable("item.forbidden_hex.magic_core.tip.merged").withStyle(ChatFormatting.DARK_GRAY);
            } else if (inkId.isEmpty() && syntax != null) {
                inkLabel = Component.translatable("item.forbidden_hex.magic_core.tip.missing_slot_ink").withStyle(ChatFormatting.RED);
            } else if (inkId.isEmpty()) {
                inkLabel = mainInk == null
                        ? Component.translatable("item.forbidden_hex.magic_core.tip.missing_ink").withStyle(ChatFormatting.RED)
                        : Component.translatable("item.forbidden_hex.magic_core.tip.inherit_ink", mainInk.label());
            } else {
                inkLabel = ink == null
                        ? Component.translatable("item.forbidden_hex.magic_core.tip.unknown_ink", inkId).withStyle(ChatFormatting.RED)
                        : Component.literal(ink.label());
            }
            tooltip.add(Component.translatable("item.forbidden_hex.magic_core.tip.slot", slot + 1, wordLabel, inkLabel)
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    public static MagicSource source(ItemStack stack) {
        if (stack.getItem() instanceof MagicCoreItem core) return core.source;
        CompoundTag tag = stack.getTag();
        return tag == null ? MagicSource.DEFAULT : MagicSource.byIdOrDefault(tag.getString(SOURCE_TAG));
    }
    public static int level(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : Math.max(0, tag.getInt(LEVEL_TAG));
    }
    public static String word(ItemStack stack, int slot) {
        String id = entry(stack, WORDS_TAG, slot);
        return MagicWord.exists(id) ? id : "";
    }
    /** 供显示的词 id：旧词或新词表词原样返回，其余（未知/损坏）返回空串。不用于编译。 */
    public static String displayWord(ItemStack stack, int slot) {
        String id = entry(stack, WORDS_TAG, slot);
        return MagicWord.exists(id) || com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.byId(id) != null ? id : "";
    }
    /** 词的显示名：新词表取其汉字，旧词取词表名；未知返回 null。 */
    public static String wordLabel(String id) {
        var rework = com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.byId(id);
        if (rework != null) return rework.label();
        MagicWord word = MagicWord.byId(id);
        return word == null ? null : word.label();
    }
    /** 原始槽数据供分版编译与迁移读取；读取本身不迁移、不丢弃未知ID。 */
    public static String rawWord(ItemStack stack, int slot) { return entry(stack, WORDS_TAG, slot); }
    public static String rawInk(ItemStack stack, int slot) { return entry(stack, WORD_INKS_TAG, slot); }

    public static String rawTargetWord(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? "" : tag.getString(TARGET_WORD_TAG);
    }

    public static boolean validStoredTarget(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(TARGET_WORD_TAG)
                || tag.contains(TARGET_WORD_TAG, Tag.TAG_STRING) && ReworkWordCatalog.isTargetWord(rawTargetWord(stack));
    }

    public static void setTargetWord(CompoundTag tag, String word) {
        if (word.isEmpty()) tag.remove(TARGET_WORD_TAG);
        else tag.putString(TARGET_WORD_TAG, word);
    }

    /** 缺字段的旧核仍是旧语义；Level始终只表示阶位。非法字段不降级。 */
    public static int semanticVersion(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(SEMANTIC_VERSION_TAG)) return LEGACY_VERSION;
        return tag.contains(SEMANTIC_VERSION_TAG, Tag.TAG_INT) ? tag.getInt(SEMANTIC_VERSION_TAG) : -1;
    }

    /** 当前正式执行入口的分版门禁。null表示可以继续旧编译，绝不意味着已通过编译。 */
    public static String legacyExecutionIssue(ItemStack stack) {
        int version = semanticVersion(stack);
        if (version == REWORK_VERSION) return "core_version_pending";
        if (version != LEGACY_VERSION) return "core_version_unsupported";
        CompoundTag tag = stack.getTag();
        if (tag != null) {
            ListTag words = tag.getList(WORDS_TAG, Tag.TAG_STRING);
            for (int i = 0; i < words.size(); i++) {
                if (words.getString(i).startsWith("forbidden_hex:word_"))
                    return tag.contains(SEMANTIC_VERSION_TAG) ? "core_version_mismatch" : "core_version_missing";
            }
        }
        return null;
    }

    /** 铭刻前拒绝旧界面无法无损回填的数据；不能通过重刻清掉未识别词。 */
    public static String legacyEditIssue(ItemStack stack) {
        String issue = legacyExecutionIssue(stack);
        if (issue != null) return issue;
        CompoundTag tag = stack.getTag();
        if (tag == null) return null;
        for (String key : List.of(WORDS_TAG, WORD_INKS_TAG)) {
            if (!tag.contains(key)) continue;
            if (!(tag.get(key) instanceof ListTag list) || list.size() > SLOTS
                    || (!list.isEmpty() && list.getElementType() != Tag.TAG_STRING)) return "slot_layout";
        }
        for (int slot = 0; slot < SLOTS; slot++) {
            String word = rawWord(stack, slot), ink = rawInk(stack, slot);
            if (!word.isEmpty() && !MagicWord.exists(word)) return "unknown_word";
            if (!ink.isEmpty() && MagicInkTable.get(ink) == null) return "unknown_ink";
        }
        return null;
    }
    public static String ink(ItemStack stack, int slot) {
        String id = entry(stack, WORD_INKS_TAG, slot);
        return MagicInkTable.get(id) == null ? "" : id;
    }
    private static String entry(ItemStack stack, String key, int slot) {
        CompoundTag tag = stack.getTag();
        if (slot < 0 || slot >= SLOTS || tag == null || !tag.contains(key, Tag.TAG_LIST)) return "";
        ListTag entries = tag.getList(key, Tag.TAG_STRING);
        return slot < entries.size() ? entries.getString(slot) : "";
    }
    public static ItemStack blank(MagicSource source) {
        ItemStack stack = new ItemStack(AkaishiMagicItems.core(source).get());
        CompoundTag tag = stack.getOrCreateTag();
        tag.putString(SOURCE_TAG, source.id());
        tag.putInt(LEVEL_TAG, 0);
        ListTag words = new ListTag(), inks = new ListTag();
        for (int i = 0; i < SLOTS; i++) { words.add(StringTag.valueOf("")); inks.add(StringTag.valueOf("")); }
        tag.put(WORDS_TAG, words);
        tag.put(WORD_INKS_TAG, inks);
        return stack;
    }
}
