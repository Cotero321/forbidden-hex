package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.codex.RitualDiagramBindings;
import com.example.akaishi.forbidden.forge.ritual.RitualDiagramSync;
import com.example.akaishi.forbidden.ritual.RitualContent;
import com.example.akaishi.forbidden.ritual.RitualLayout;
import com.example.akaishi.forbidden.ritual.RitualRuntime;
import com.example.akaishi.forbidden.ritual.RitualTravel;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition;
import com.example.akaishi.forbidden.ritual.data.RitualDefinitionParser;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.example.akaishi.forbidden.forge.client.codex.CodexGuideReferences.*;

final class CodexGuideRituals {
    private static Map<ResourceLocation, RitualDefinition> definitions = Map.of();

    private CodexGuideRituals() {}

    static void registerClient() {
        RitualDiagramSync.registerClient(CodexGuideRituals::receive);
    }

    private static void receive(byte[] snapshot) {
        Map<ResourceLocation, RitualDefinition> next = new HashMap<>();
        try {
            JsonObject diagrams = JsonParser.parseString(new String(snapshot, StandardCharsets.UTF_8)).getAsJsonObject();
            // The server writes compact UTF-8. Reject duplicate keys and malformed input before publishing any page.
            if (!Arrays.equals(snapshot, diagrams.toString().getBytes(StandardCharsets.UTF_8))) {
                throw new IllegalArgumentException("Invalid ritual diagram encoding");
            }
            for (var entry : diagrams.entrySet()) {
                var id = new ResourceLocation(entry.getKey());
                if (!entry.getKey().equals(id.toString()) || RitualDiagramBindings.forRitual(id) == null) {
                    throw new IllegalArgumentException("Unknown ritual diagram " + entry.getKey());
                }
                next.put(id, RitualDefinitionParser.parse(id, entry.getValue(), RitualDefinitionParser.BUILT_IN));
            }
            var conflicts = RitualDefinitionParser.identityConflicts(next.values());
            if (!conflicts.isEmpty()) throw new IllegalArgumentException("Conflicting ritual diagrams " + conflicts.keySet());
        } catch (RuntimeException error) {
            clear();
            LogUtils.getLogger().warn("Could not read ritual diagram replacement, cleared stale pages", error);
            return;
        }
        replace(next);
    }

    static void clear() {
        replace(Map.of());
    }

    // 图页回调持有本批定义。整批替换并清除旧回调，空批次也要移除已失效的图页。
    private static void replace(Map<ResourceLocation, RitualDefinition> next) {
        definitions = Map.copyOf(next);
        CodexHeldReferencePages.reset();
    }

    @Nullable
    private static RitualDiagramBindings.Binding readable(CodexHeldIndex.Entry entry) {
        var binding = RitualDiagramBindings.forChapter(entry.node().id());
        return binding != null && entry.canReadStage(binding.minStage()) ? binding : null;
    }

    @Nullable
    static RitualDefinition definition(CodexHeldIndex.Entry entry) {
        var binding = readable(entry);
        return binding == null ? null : definitions.get(binding.ritual());
    }

    static void add(List<Reference> pages, CodexHeldIndex.Entry entry) {
        var binding = readable(entry);
        if (binding == null) return;
        var ritual = definitions.get(binding.ritual());
        if (ritual == null) return;
        var key = new Key(Kind.RITUAL, ritual.id());
        int minStage = binding.minStage();
        for (int index = 0; index < ritual.stages().size(); index++) {
            int stage = index;
            pages.add(new Reference(key, minStage, (page, world) -> draw(page, world, ritual, stage), null));
        }
        pages.add(new Reference(key, minStage, (page, world) -> drawOutcome(page, world, ritual), null));
    }

    private static void draw(CodexHeldPages.Page page, ClientLevel world, RitualDefinition ritual, int index) {
        var stage = ritual.stages().get(index);
        var subtitle = label("ritual_stage", "Stage %s / %s", "阶段 %s ／ %s", index + 1, ritual.stages().size()).copy();
        var chalk = caption(stack(id(RitualContent.chalkItemName(ritual.category())), 1));
        if (chalk != null) subtitle.append(" · ").append(chalk);
        title(page, Component.translatable("ritual.forbidden_hex." + ritual.id().getPath()), subtitle);

        ItemStack center = stack(ritual.centerItem(), 1);
        int color = 0xFF000000 | ritual.category().rgb();
        float pitch = 5.5f;
        RitualLayout.CHALK.forEach(offset -> {
            float x = 40 + offset[0] * pitch;
            float y = 54 + offset[1] * pitch;
            CodexChalkRunes.draw(page, offset[0], offset[1], x, y, 4.7f, color);
        });
        RitualLayout.PEDESTALS.forEach(offset -> drawSlot(page, world, List.of(),
                40 + offset[0] * pitch, 54 + offset[1] * pitch, 4));
        RitualLayout.STABILIZER_SLOTS.forEach(offset -> {
            float x = 40 + offset[0] * pitch;
            float y = 54 + offset[1] * pitch;
            page.box(x - 1.4f, y - 1.4f, x + 1.4f, y + 1.4f, 0xFF526D69);
        });
        drawSlot(page, world, List.of(center), 40, 54, 6);

        List<Component> conditionLines = new ArrayList<>();
        List<ItemStack> offerings = new ArrayList<>();
        for (var offering : stage.offerings()) {
            if (offering instanceof RitualDefinition.Offering.Item item) {
                offerings.add(stack(item.id(), item.count()));
            } else if (offering instanceof RitualDefinition.Offering.Credential credential) {
                var pact = stack(credential.id(), 1);
                offerings.add(pact);
                Component name = caption(pact);
                if (name != null) conditionLines.add(label("bound_credential", "Kept: %s", "已绑定的%s（保留）", name));
            } else if (offering instanceof RitualDefinition.Offering.Block block) {
                BuiltInRegistries.BLOCK.getOptional(block.id()).ifPresent(value -> {
                    offerings.add(new ItemStack(value.asItem()));
                    if (visible(new ItemStack(value.asItem()))) {
                        int[] offset = block.offset();
                        conditionLines.add(label("block_offset", "Block at %s / %s / %s", "方块偏移 %s ／ %s ／ %s",
                                offset[0], offset[1], offset[2]));
                    }
                });
            } else if (offering instanceof RitualDefinition.Offering.Entity entity) {
                BuiltInRegistries.ENTITY_TYPE.getOptional(entity.id()).ifPresent(type ->
                        conditionLines.add(label("entity_offering", "%s ×%s nearby", "附近需要 %s ×%s",
                                type.getDescription(), entity.count())));
            } else if (offering instanceof RitualDefinition.Offering.Health health) {
                conditionLines.add(label("health_offering", "%s health points", "%s 点生命值", health.amount()));
            }
        }

        for (int slot = 0; slot < offerings.size(); slot++) {
            drawSlot(page, world, List.of(offerings.get(slot)), 12 + (slot % 7) * 9.5f, 81 + slot / 7 * 10, 9);
        }
        if (!offerings.isEmpty()) {
            note(page, label("one_per_pedestal", "One item per pedestal", "每座基座各放一件"), 88);
        }
        note(page, RitualTravel.applies(ritual) || variableManuscript(ritual)
                ? label("ritual_base_rate", "%s s · base %s Source/s", "%s 秒 · 基础每秒 %s 源能",
                        stage.durationSeconds(), stage.energyPerSecond())
                : label("ritual_cost", "%s s · %s Source/s", "%s 秒 · 每秒 %s 源能",
                        stage.durationSeconds(), stage.energyPerSecond()), 96);
        var conditions = ritual.conditions();
        if (conditions.time() != null) {
            conditionLines.add(conditions.time().equals("night") ? label("night", "Night", "夜间") : label("day", "Day", "白天"));
        }
        if (conditions.weather() != null) {
            conditionLines.add(switch (conditions.weather()) {
                case "rain" -> label("rain", "Rain", "雨天");
                case "thunder" -> label("thunder", "Thunderstorm", "雷暴");
                default -> label("clear_skies", "Clear skies", "晴天");
            });
        }
        for (ResourceLocation dimension : conditions.dimensions()) {
            conditionLines.add(label("dimension." + dimension.getPath(), dimension.getPath().replace('_', ' '),
                    switch (dimension.getPath()) {
                        case "overworld" -> "主世界";
                        case "the_nether" -> "下界";
                        case "the_end" -> "末地";
                        default -> dimension.getPath();
                    }));
        }
        if (!conditions.moonPhases().isEmpty()) {
            conditionLines.add(label("moon_phases", "Moon phases %s", "月相 %s", conditions.moonPhases()));
        }
        if (!conditions.biomes().isEmpty()) {
            for (ResourceLocation biome : conditions.biomes()) {
                conditionLines.add(Component.translatable("biome." + biome.getNamespace() + "." + biome.getPath()));
            }
        }
        if (!conditionLines.isEmpty()) {
            var conditionsText = Component.empty();
            for (Component condition : conditionLines) {
                if (!conditionsText.getSiblings().isEmpty()) conditionsText.append(" · ");
                conditionsText.append(condition);
            }
            page.fit(conditionsText, 103, 112, 0.63f, 0.47f, 6, CodexHeldPages.INK);
        }
        var odds = ritual.success();
        page.fit(label("ritual_odds", "%s base · +%s per stabilizer · %s cap",
                "基础 %s · 每件稳定器加 %s · 上限 %s",
                CodexGuideProcesses.percent(odds.base()), CodexGuideProcesses.percent(odds.perStabilizer()),
                CodexGuideProcesses.percent(odds.cap())), 113, 125, 0.62f, 0.47f, 5.5f, CodexHeldPages.INK);
    }

    private static void drawOutcome(CodexHeldPages.Page page, ClientLevel world, RitualDefinition ritual) {
        boolean hasStabilizers = !ritual.success().preferKind().isEmpty()
                || !ritual.success().preferTrait().isEmpty() || !ritual.success().avoidTrait().isEmpty();
        title(page, Component.translatable("ritual.forbidden_hex." + ritual.id().getPath()),
                ritual.id().getPath().equals("white_waystone_bearings")
                        ? label("ritual_bearings_result", "Readings and costs", "读数与代价")
                        : hasStabilizers ? label("ritual_outcome", "Outcome and stabilizers", "效果与稳定器")
                        : label("ritual_result_costs", "Outcome and costs", "效果与代价"));
        var costs = new ArrayList<>(costs(ritual));
        costs.add(label("ritual_failure_sanity", "Prep failure: −%s SAN", "准备失败损失 %s 理智", ritual.sanLoss()));
        costs.add(label("ritual_abort_sanity", "Abort prep: −%s SAN", "主动中止准备损失 %s 理智",
                RitualRuntime.abortSanLoss(ritual)));
        int costTop = 119 - (costs.size() - 1) * 9;
        int bonusHeight = ritual.success().preferKind().size() * 13
                + (ritual.success().preferTrait().size() + ritual.success().avoidTrait().size()) * 8;
        float y = 36;
        for (var outcome : ritual.outcomes()) {
            y = page.wrap(outcome(ritual, outcome), 6, y, 68, Math.min(93, costTop - bonusHeight - 4),
                    0.62f, 7, CodexHeldPages.INK, false) + 2;
        }
        for (var bonus : ritual.success().preferKind()) {
            ItemStack stabilizer = stack(id(bonus.key().blockName()), 1);
            if (!visible(stabilizer) || y + 11 >= costTop) continue;
            drawSlot(page, world, List.of(stabilizer), 12, y + 5, 10);
            page.wrap(label("ritual_stabilizer_bonus", "%s +%s", "%s ＋%s", CodexIdentification.name(stabilizer),
                    CodexGuideProcesses.percent(bonus.value())), 20, y, 54, y + 10, 0.55f, 6, CodexHeldPages.INK, false);
            y += 13;
        }
        for (var bonus : ritual.success().preferTrait()) {
            if (y + 8 >= costTop) break;
            note(page, trait(bonus, "+"), y);
            y += 8;
        }
        for (var bonus : ritual.success().avoidTrait()) {
            if (y + 8 >= costTop) break;
            note(page, trait(bonus, "−"), y);
            y += 8;
        }
        for (int i = 0; i < costs.size(); i++) note(page, costs.get(i), costTop + i * 9);
    }

    private static boolean variableManuscript(RitualDefinition ritual) {
        return ritual.outcomes().get(0) instanceof RitualDefinition.Outcome.Manuscript rite && switch (rite.type()) {
            case "ender_void_excavate", "ender_waystone_migration", "ender_self_warp", "ender_dimension_gate" -> true;
            default -> false;
        };
    }

    private static List<Component> costs(RitualDefinition ritual) {
        int base = ritual.totalEnergy();
        if (variableManuscript(ritual)) {
            return List.of(label("ritual_base_source", "Base: %s Source", "基础准备耗能 %s", base),
                    label("ritual_quote", "Preview cost at core", "持书点核心查看本次报价"));
        }
        if (ritual.outcomes().get(0) instanceof RitualDefinition.Outcome.Manuscript) {
            return List.of(label("ritual_prep_source", "Preparation: %s Source", "准备消耗 %s 源能", base),
                    label("ritual_quote", "Preview cost at core", "持书点核心查看本次报价"));
        }
        if (RitualTravel.applies(ritual)) {
            int far = RitualTravel.FAR_MULTIPLIER;
            return List.of(
                    label("ritual_range", "Horizontal range: %s blocks", "水平范围 %s 格", RitualTravel.PRICE_THRESHOLD),
                    label("ritual_within", "Within range: %s Source", "范围内 %s 源能", base),
                    label("ritual_beyond", "Beyond range: %s Source (×%s)", "超过范围 %s 源能（×%s）", base * far, far));
        }
        if (ritual.outcomes().get(0) instanceof RitualDefinition.Outcome.InfernalEmpower field) {
            int sustain = field.durationSeconds() * field.energyPerSecond();
            return List.of(
                    label("ritual_start_cost", "Startup: %s Source", "启动 %s 源能", base),
                    label("ritual_sustain_cost", "Sustain %s s: %s Source", "维持 %s 秒需 %s 源能", field.durationSeconds(), sustain),
                    label("ritual_full_cost", "Full duration: %s Source", "全程总计 %s 源能", base + sustain));
        }
        return List.of(label("ritual_total_source", "Total: %s Source", "总计 %s 源能", base));
    }

    private static Component trait(RitualDefinition.Bonus<com.example.akaishi.forbidden.ritual.RitualTrait> bonus,
                                   String sign) {
        return label("ritual_trait_bonus", "Trait %s %s%s", "特性 %s %s%s",
                Component.translatable("ritual.forbidden_hex.trait." + bonus.key().name().toLowerCase(java.util.Locale.ROOT)),
                sign, CodexGuideProcesses.percent(bonus.value()));
    }

    private static Component outcome(RitualDefinition ritual, RitualDefinition.Outcome outcome) {
        if (outcome instanceof RitualDefinition.Outcome.SetTime time) {
            return label("ritual_set_time", "Advance to time %s", "将时间推进至 %s", time.timeOfDay());
        }
        if (outcome instanceof RitualDefinition.Outcome.Lightning lightning) {
            return label("ritual_lightning", "%s strikes · %s–%s blocks from the core · %s ticks apart",
                    "%s 道雷击 · 距核心 %s–%s 格 · 间隔 %s 刻",
                    lightning.count(), lightning.minRadius(), lightning.maxRadius(), lightning.intervalTicks());
        }
        if (outcome instanceof RitualDefinition.Outcome.Teleport) {
            return label("ritual_return", "Return the initiator to their respawn point", "发起者回到自己的重生点");
        }
        if (outcome instanceof RitualDefinition.Outcome.Recall) {
            return label("ritual_recall", "Bring the bound creature to the core", "将印契绑定的生物带到核心旁");
        }
        if (outcome instanceof RitualDefinition.Outcome.FollowBond) {
            return label("ritual_follow", "Send one creature in the circle to the bound target", "把阵内一只生物送到印契目标身边");
        }
        if (outcome instanceof RitualDefinition.Outcome.Swap) {
            return label("ritual_swap", "Swap the initiator and bound target", "互换发起者和印契目标的位置");
        }
        if (outcome instanceof RitualDefinition.Outcome.MutationFeather feather) {
            return label("ritual_feather", "Featherfall lasts %s s", "轻羽异变持续 %s 秒", feather.durationSeconds());
        }
        if (outcome instanceof RitualDefinition.Outcome.LifeDrain drain) {
            return label("ritual_drain", "Drain within %s blocks · up to %s HP/s · %s HP total",
                    "从 %s 格内汲取生命 · 每秒最多 %s 点 · 合计上限 %s 点",
                    drain.donorRadius(), drain.halfHpPerSecond() / 2.0, drain.maxTotalHalfHp() / 2.0);
        }
        if (outcome instanceof RitualDefinition.Outcome.InfernalEmpower field) {
            return label("ritual_field", "Empower players within %s blocks for up to %s s · %s Source/s",
                    "强化 %s 格内的玩家，最多 %s 秒 · 每秒 %s 源能", field.radius(), field.durationSeconds(), field.energyPerSecond());
        }
        if (outcome instanceof RitualDefinition.Outcome.BoundWound wound) {
            return label("ritual_wound", "Target within %s blocks · attempt %s damage · suffer the same loss",
                    "目标须在 %s 格内 · 尝试造成 %s 点伤害 · 自身承担等量实际损失", wound.radius(), wound.amountHalfHp() / 2.0);
        }
        if (outcome instanceof RitualDefinition.Outcome.WitheringCurse curse) {
            return label("ritual_curse", "Curse a valid target within %s blocks for %s s", "诅咒 %s 格内的有效目标，持续 %s 秒",
                    curse.radius(), curse.durationSeconds());
        }
        if (outcome instanceof RitualDefinition.Outcome.Weather weather) {
            return weather.rain() ? label("ritual_call_rain", "Call rain for %s s", "召雨 %s 秒", weather.durationSeconds())
                    : label("ritual_clear_rain", "Clear the weather for %s s", "放晴 %s 秒", weather.durationSeconds());
        }
        if (outcome instanceof RitualDefinition.Outcome.LifeEnergy energy) {
            var conversion = label("ritual_life_energy", "Donor within %s blocks · altar within %s · up to %s HP/s for %s Source/s",
                    "供体在 %s 格内，祭坛在 %s 格内 · 每秒最多取 %s 点生命，转为 %s 源能",
                    energy.donorRadius(), energy.altarRadius(), energy.halfHpPerSecond() / 2.0,
                    energy.halfHpPerSecond() * (long) energy.unitsPerHalfHp() / 2.0).copy();
            // Keep a long pack-defined list off the narrow page. The core checks actual donor eligibility.
            if (energy.donors().size() <= 4 && energy.donors().stream().allMatch(id -> id.getNamespace().equals("minecraft"))) {
                energy.donors().stream().sorted().forEach(id -> BuiltInRegistries.ENTITY_TYPE.getOptional(id)
                        .ifPresent(type -> conversion.append(" · ").append(type.getDescription())));
            }
            return conversion;
        }
        if (outcome instanceof RitualDefinition.Outcome.Manuscript rite) {
            // A data override must not reveal prose belonging to another research chapter.
            if (!rite.type().equals(ritual.id().getPath())) {
                return label("ritual_check_core", "Check the effect at the core", "持书检查核心以确认效果");
            }
            if (rite.type().equals("white_waystone_bearings")) {
                return label("ritual_bearings_reading",
                        "Only the caster receives the east–west and north–south offsets from the core to the waystone, "
                                + "followed by the horizontal straight-line distance. Height does not affect this reading.",
                        "阵成后，只有施术者收到读数。东西、南北的偏移都从阵心算到寻路石，最后一项是水平直线距离，高差不计。");
            }
            return Component.translatable("codex.forbidden_hex.node." + rite.type() + ".stage1");
        }
        return label("ritual_summon_chimera", "Summon the Chimera", "召唤奇美拉");
    }
}
