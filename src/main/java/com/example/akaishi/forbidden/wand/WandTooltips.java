package com.example.akaishi.forbidden.wand;

import com.example.akaishi.forbidden.item.MagicCoreItem;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellCoreItem;
import com.example.akaishi.forbidden.magic.table.MagicInkDef;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.table.MagicIds;
import com.example.akaishi.forbidden.visual.ItemTooltipMode;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 法杖模块的<b>悬浮文本组装</b>：把 {@link WandPartDef} 的词条翻译成人话。
 *
 * <p><b>为什么代码组装而不是逐模块写 lang 长句</b>：68 行模块的效果句是
 * 「词条 × 模板」的组合（"魔法消耗 -15%"），逐模块手写会出现
 * 68 份与表平行的第二真源 —— 表改了文案忘改，就"说的和做的不一样"。
 * 故 lang 里只放<b>模板键</b>（约 25 条通用句式），数值由代码按表填。
 */
public final class WandTooltips {

    private WandTooltips() {
    }

    /**
     * 法杖本体的<b>聚合</b>说明：把三段（端/柄/核）的同词条合并成一行 ——
     * 显示的不再是各段自己的值，而是<b>合成后的总效果</b>（乘算词条相乘、绝对词条相加）。
     *
     * <p>分组键 = 词条 + 作用域三元组（墨 / 源 / 威力域）——
     * 不同作用域的同一词条不合并（"该墨能耗 85%" 不能与全局消耗混为一谈）。
     * 行序 = {@link WandMod} 枚举序（稳定可 diff）。
     */
    public static void appendAggregated(List<Component> tooltip, List<WandPartDef> parts) {
        parts = parts.stream().map(WandTooltips::currentDefinition).toList();
        // ① 分组乘积
        Map<String, Float> values = new LinkedHashMap<>();
        Map<String, WandPartDef> representatives = new LinkedHashMap<>();
        for (WandMod mod : WandMod.values()) {
            for (WandPartDef part : parts) {
                float value = part.mod(mod);
                if (value == mod.defaultValue()) continue;
                String key = mod.name() + '|' + switch (mod) {
                    case INK_COST -> part.inkId();
                    case SOURCE_COST, SOURCE_COOLDOWN, EXTRA_POOL, REGEN_EFF -> part.sourceId();
                    case POWER -> part.sourceId() + '|' + part.powerScope();
                    default -> "";
                };
                float existing = values.getOrDefault(key, mod.defaultValue());
                float merged;
                if (mod == WandMod.EXTRA_REGEN_INTERVAL) {
                    merged = (existing == mod.defaultValue()) ? value : Math.min(existing, value);
                } else if (mod == WandMod.EFFICACY || mod == WandMod.POWER) {
                    merged = existing + value - 1f;
                } else if (mod.multiplicative()) {
                    merged = existing * value;
                } else {
                    merged = existing + value;
                }
                values.put(key, merged);
                representatives.put(key, part);
            }
        }
        // ② 逐词条渲染（枚举序 = 渲染序）
        for (WandMod mod : WandMod.values()) {
            for (Map.Entry<String, Float> entry : values.entrySet()) {
                String key = entry.getKey();
                if (!key.startsWith(mod.name() + '|')) continue;
                WandPartDef scope = representatives.get(key);
                appendMod(tooltip, scope, mod, entry.getValue());
            }
        }
        // ③ 行为旗标：有则各一行
        for (WandFlag flag : WandFlag.values()) {
            boolean any = false;
            for (WandPartDef part : parts) any |= part.has(flag);
            if (any) tooltip.add(line("flag." + flagName(flag)));
        }
    }

    /** 一段模块的完整说明（灰字，逐行追加） */
    public static void appendPart(List<Component> tooltip, WandPartDef def) {
        def = currentDefinition(def);
        for (WandMod mod : WandMod.values()) {
            float value = def.mod(mod);
            if (value == mod.defaultValue()) continue;
            appendMod(tooltip, def, mod, value);
        }
        if (def.kind() == WandPartDef.Kind.CORE && !def.powerScope().isEmpty()) {
            tooltip.add(key("source_core_scope", sourceLabel(def.sourceId())));
        }
        if (def.powerScope().isEmpty() && !def.sourceId().isEmpty()) {
            tooltip.add(key("source_bound", sourceLabel(def.sourceId())));
        }
        for (WandFlag flag : WandFlag.values()) {
            if (def.has(flag)) tooltip.add(line("flag." + flagName(flag)));
        }
    }

    private static void appendMod(List<Component> tooltip, WandPartDef def, WandMod mod, float value) {
        switch (mod) {
            case COST -> tooltip.add(pct("mod.cost", value));
            case COOLDOWN -> tooltip.add(pct("mod.cooldown", value));
            case CAST_TIME -> tooltip.add(pct("mod.cast_time", value));
            case RANGE -> tooltip.add(pct("mod.range", value));
            case RADIUS -> tooltip.add(pct("mod.radius", value));
            case EXTRA_POOL_FLAT -> tooltip.add(num("mod.extra_pool_flat", value));
            case HEAT_DISSIPATION -> tooltip.add(pct("mod.heat_dissipation", value));
            case HEAT_THRESHOLD -> tooltip.add(pct("mod.heat_threshold", value));
            case INK_COST -> tooltip.add(key("mod.ink_cost", inkLabel(def.inkId()), signed(value)));
            case SOURCE_COST -> tooltip.add(pct("mod.source_cost", value));
            case SOURCE_COOLDOWN -> tooltip.add(pct("mod.source_cooldown", value));
            case EFFICACY -> tooltip.add(pct("mod.efficacy", value));
            case POWER -> tooltip.add(key("mod.power", scopeLabel(def.powerScope()), signed(value)));
            case EXTRA_POOL -> tooltip.add(pct("mod.extra_pool", value));
            case REGEN_EFF -> tooltip.add(pct("mod.regen_eff", value));
            case MAIN_REGEN -> tooltip.add(pct("mod.main_regen", value));
            case EXTRA_REGEN_INTERVAL -> tooltip.add(key("mod.extra_regen_interval", num0(value)));
            case POST_CAST_REFUND -> tooltip.add(key("mod.post_cast_refund", num0(value * 100f)));
            case ATTACK_COST -> tooltip.add(pct("mod.attack_cost", value));
            case DEFENSE_COST -> tooltip.add(pct("mod.defense_cost", value));
            case ATTACK_COOLDOWN -> tooltip.add(pct("mod.attack_cooldown", value));
            case DEFENSE_COOLDOWN -> tooltip.add(pct("mod.defense_cooldown", value));
            case THIRD_COOLDOWN -> tooltip.add(pct("mod.third_cooldown", value));
            case THIRD_POWER -> tooltip.add(pct("mod.third_power", value));
            case SPELL_POWER -> tooltip.add(key("mod.spell_power", String.format(java.util.Locale.ROOT, "%.1f", value * 100f)));
        }
    }

    public static void appendPreview(List<Component> tooltip, net.minecraft.world.item.ItemStack wand,
            net.minecraft.world.item.ItemStack spell) {
        appendPreview(tooltip, wand, spell, com.example.akaishi.forbidden.visual.ItemTooltipMode.SUMMARY);
    }

    public static void appendPreview(List<Component> tooltip, net.minecraft.world.item.ItemStack wand,
            net.minecraft.world.item.ItemStack spell, com.example.akaishi.forbidden.visual.ItemTooltipMode mode) {
        var ancient = AncientSpellCoreItem.spell(spell);
        if (ancient != null) {
            if (mode == ItemTooltipMode.USAGE) {
                tooltip.add(Component.translatable(ancient.translationKey() + ".effect").withStyle(ChatFormatting.DARK_AQUA));
                if (WandItem.parts(wand).size() == 3) {
                    if (ancient.aimedFieldRange() > 0) tooltip.add(line("aim.ancient_placement"));
                    else if (ancient.aimedTargetRange() > 0) tooltip.add(line("aim.ancient_target"));
                }
            }
            return;
        }
        var preview = com.example.akaishi.forbidden.magic.rework.ReworkCorePlans.preview(wand, spell);
        if (preview.issue() != null) {
            tooltip.add(preview.issue().copy().withStyle(ChatFormatting.RED));
            return;
        }
        var plan = preview.plan();
        if (mode == ItemTooltipMode.USAGE) {
            switch (plan.syntax().mainDelivery()) {
                case PROJECT, SWEEP, ORBIT -> {
                    tooltip.add(line("aim.projectile"));
                    tooltip.add(line("aim.projectile_obstruction"));
                }
                case PLACE -> tooltip.add(line("aim.placement"));
                case ATTACH, CHANNEL -> tooltip.add(line("aim.targets"));
                default -> { }
            }
        } else {
            if (mode == ItemTooltipMode.TECHNICAL) tooltip.add(key("preview.combo"));
            var price = plan.price();
            var first = price.packages().get(0).priceU();
            var total = com.example.akaishi.forbidden.magic.rework.ExactValue.of(price.totalPriceU(), java.math.BigInteger.ONE);
            var reserve = WandItem.extraExact(wand, MagicCoreItem.source(spell)).min(total);
            tooltip.add(key("preview.cost", price.totalPriceU(), first, format(number(reserve)),
                    format(number(total.subtract(reserve)))));
            double range = plan.effects().stream().mapToDouble(e -> number(e.spatial().range())).max().orElse(0);
            tooltip.add(key("preview.time", format(plan.windupTicks() / 20d),
                    format(plan.cooldownTicks() / 20d), format(range)));
        }
    }

    private static double number(com.example.akaishi.forbidden.magic.rework.ExactValue value) {
        return value.numerator().doubleValue() / value.denominator().doubleValue();
    }

    private static String format(double value) {
        return java.math.BigDecimal.valueOf(value).setScale(2, java.math.RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString();
    }

    /** Display projection only: the v3 catalog remains the authority for exact casting values. */
    private static WandPartDef currentDefinition(WandPartDef previous) {
        var part = com.example.akaishi.forbidden.magic.rework.ReworkPartCatalog.requirePart(previous.id());
        Map<WandMod, Float> values = new java.util.EnumMap<>(WandMod.class);
        part.values().forEach((stat, value) -> values.put(WandMod.valueOf(stat.name()), (float) number(value)));
        var flags = java.util.EnumSet.noneOf(WandFlag.class);
        for (var flag : part.flags()) flags.add(WandFlag.valueOf(flag.name()));
        return new WandPartDef(previous.id(), previous.kind(), values, flags,
                part.inkId(), part.sourceId(), part.powerScope());
    }

    // ==================== 格式化 ====================

    /** 系数 → 百分比串：0.90 → "-10%"、1.03 → "+3%"、1.00 → "" */
    public static String signed(float mul) {
        int percent = Math.round((mul - 1f) * 100f);
        if (percent == 0) return "";
        return (percent > 0 ? "+" : "") + percent + "%";
    }

    private static Component pct(String suffix, float mul) {
        return key(suffix, signed(mul));
    }

    private static Component num(String suffix, float value) {
        return key(suffix, num0(value));
    }

    private static String num0(float value) {
        return value == Math.floor(value) ? String.valueOf((int) value) : String.valueOf(value);
    }

    private static Component key(String suffix, Object... args) {
        return Component.translatable("gui.forbidden_hex.wand." + suffix, args).withStyle(ChatFormatting.GRAY);
    }

    private static Component line(String suffix) {
        return key(suffix);
    }

    private static String flagName(WandFlag flag) {
        return switch (flag) {
            case OVERFLOW_TO_EXTRA -> "overflow";
            case MAIN_REGEN_DOUBLE_WHEN_EXTRA_EMPTY -> "main_regen_double";
        };
    }

    private static String inkLabel(String inkId) {
        MagicInkDef ink = MagicInkTable.get(inkId);
        return ink == null ? inkId : ink.label();
    }

    private static String sourceLabel(String sourceId) {
        return com.example.akaishi.forbidden.magic.table.MagicSource.byIdOrDefault(sourceId).label();
    }

    private static String scopeLabel(String scope) {
        return Component.translatable("gui.forbidden_hex.wand.scope." + scope).getString();
    }
}
