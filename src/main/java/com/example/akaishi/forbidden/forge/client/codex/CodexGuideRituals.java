package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.ritual.RitualLayout;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition;
import com.example.akaishi.forbidden.ritual.data.RitualDefinitionParser;
import com.example.akaishi.forbidden.ritual.data.RitualRegistry;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.example.akaishi.forbidden.forge.client.codex.CodexGuideReferences.*;

final class CodexGuideRituals {
    private static final Map<ResourceLocation, Optional<RitualDefinition>> BUNDLED = new HashMap<>();
    private static final List<String> RITUALS = List.of("white_skip_night", "red_summon_lightning",
            "ender_return_to_respawn", "summon_chimera", "ender_recall_bound", "ender_follow_bond", "ender_swap",
            "ender_mutation_feather", "red_drain_life", "red_infernal_empower", "red_bound_equal_wound",
            "red_withering_curse", "red_life_to_source");

    private CodexGuideRituals() {}

    static void add(List<Reference> pages, String chapter) {
        if (chapter.equals("ritual")) {
            add(pages, id("white_call_rain"), 2);
            add(pages, id("white_clear_rain"), 2);
        } else if (RITUALS.contains(chapter)) {
            add(pages, id(chapter), 1);
        }
    }

    private static void add(List<Reference> pages, ResourceLocation id, int minStage) {
        var loaded = Minecraft.getInstance().hasSingleplayerServer() ? RitualRegistry.get(id)
                : Optional.<RitualDefinition>empty();
        var definition = loaded.or(() -> BUNDLED.computeIfAbsent(id, CodexGuideRituals::load));
        definition.ifPresent(ritual -> {
            var key = new Key(Kind.RITUAL, id);
            for (int index = 0; index < ritual.stages().size(); index++) {
                int stage = index;
                pages.add(new Reference(key, minStage, (page, world) -> draw(page, world, ritual, stage), null));
            }
            pages.add(new Reference(key, minStage, (page, world) -> drawOutcome(page, world, ritual), null));
        });
    }

    private static Optional<RitualDefinition> load(ResourceLocation id) {
        // The dedicated server's ritual registry is not present in the client process.
        String path = "/data/" + id.getNamespace() + "/rituals/" + id.getPath() + ".json";
        try (var input = CodexGuideRituals.class.getResourceAsStream(path)) {
            if (input == null) return Optional.empty();
            var json = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8));
            return Optional.of(RitualDefinitionParser.parse(id, json, RitualDefinitionParser.BUILT_IN));
        } catch (IOException | RuntimeException error) {
            LogUtils.getLogger().warn("Could not read the codex ritual diagram for {}", id, error);
            return Optional.empty();
        }
    }

    private static void draw(CodexHeldPages.Page page, ClientLevel world, RitualDefinition ritual, int index) {
        var stage = ritual.stages().get(index);
        title(page, Component.translatable("ritual.forbidden_hex." + ritual.id().getPath()),
                label("ritual_stage", "Stage %s / %s", "阶段 %s ／ %s", index + 1, ritual.stages().size()));

        ItemStack center = stack(ritual.centerItem(), 1);
        int color = 0xFF000000 | ritual.category().rgb();
        RitualLayout.CHALK.forEach(offset -> {
            float x = 40 + offset[0] * 6;
            float y = 58 + offset[1] * 6;
            page.box(x - 2.25f, y - 2.25f, x + 2.25f, y + 2.25f, color);
        });
        RitualLayout.PEDESTALS.forEach(offset -> drawSlot(page, world, List.of(),
                40 + offset[0] * 6, 58 + offset[1] * 6, 4));
        RitualLayout.STABILIZER_SLOTS.forEach(offset -> {
            float x = 40 + offset[0] * 6;
            float y = 58 + offset[1] * 6;
            page.box(x - 1.4f, y - 1.4f, x + 1.4f, y + 1.4f, 0xFF526D69);
        });
        drawSlot(page, world, List.of(center), 40, 58, 11);

        List<Component> conditionLines = new ArrayList<>();
        List<ItemStack> offerings = new ArrayList<>();
        for (var offering : stage.offerings()) {
            if (offering instanceof RitualDefinition.Offering.Item item) {
                offerings.add(stack(item.id(), item.count()));
            } else if (offering instanceof RitualDefinition.Offering.Credential credential) {
                var pact = stack(credential.id(), 1);
                offerings.add(pact);
                conditionLines.add(label("credential", "Use a valid bound pact", "使用有效的已绑定印契"));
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
            drawSlot(page, world, List.of(offerings.get(slot)), 12 + (slot % 7) * 9.5f, 91 + slot / 7 * 10, 9);
        }
        if (!offerings.isEmpty()) {
            note(page, label("one_per_pedestal", "One item per pedestal", "每座基座各放一件"), 98);
        }
        note(page, label("ritual_cost", "%s s · %s Source/s", "%s 秒 · 每秒 %s 源能",
                stage.durationSeconds(), stage.energyPerSecond()), 106);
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
            note(page, conditionsText, 113);
        }
        var odds = ritual.success();
        note(page, label("ritual_odds", "%s base · +%s per stabilizer · %s cap",
                "基础 %s · 每件稳定器加 %s · 上限 %s",
                CodexGuideProcesses.percent(odds.base()), CodexGuideProcesses.percent(odds.perStabilizer()),
                CodexGuideProcesses.percent(odds.cap())), 121);
    }

    private static void drawOutcome(CodexHeldPages.Page page, ClientLevel world, RitualDefinition ritual) {
        title(page, Component.translatable("ritual.forbidden_hex." + ritual.id().getPath()),
                label("ritual_outcome", "Outcome and stabilizers", "效果与稳定器"));
        float y = 36;
        for (var outcome : ritual.outcomes()) {
            y = page.wrap(outcome(outcome), 6, y, 68, 93, 0.62f, 7, CodexHeldPages.INK, false) + 2;
        }
        for (var bonus : ritual.success().preferKind()) {
            ItemStack stabilizer = stack(id(bonus.key().blockName()), 1);
            if (!visible(stabilizer) || y > 106) continue;
            drawSlot(page, world, List.of(stabilizer), 12, y + 5, 10);
            page.wrap(label("ritual_stabilizer_bonus", "%s +%s", "%s ＋%s", stabilizer.getHoverName(),
                    CodexGuideProcesses.percent(bonus.value())), 20, y, 54, y + 10, 0.55f, 6, CodexHeldPages.INK, false);
            y += 13;
        }
        for (var bonus : ritual.success().preferTrait()) {
            if (y > 106) break;
            note(page, trait(bonus, "+"), y);
            y += 8;
        }
        for (var bonus : ritual.success().avoidTrait()) {
            if (y > 106) break;
            note(page, trait(bonus, "−"), y);
            y += 8;
        }
        note(page, label("ritual_total_source", "Total: %s Source", "总计 %s 源能", ritual.totalEnergy()), 119);
    }

    private static Component trait(RitualDefinition.Bonus<com.example.akaishi.forbidden.ritual.RitualTrait> bonus,
                                   String sign) {
        return label("ritual_trait_bonus", "Trait %s %s%s", "特性 %s %s%s",
                Component.translatable("ritual.forbidden_hex.trait." + bonus.key().name().toLowerCase(java.util.Locale.ROOT)),
                sign, CodexGuideProcesses.percent(bonus.value()));
    }

    private static Component outcome(RitualDefinition.Outcome outcome) {
        if (outcome instanceof RitualDefinition.Outcome.SetTime time) {
            return label("ritual_set_time", "Advance to time %s", "将时间推进至 %s", time.timeOfDay());
        }
        if (outcome instanceof RitualDefinition.Outcome.Lightning lightning) {
            return label("ritual_lightning", "%s strikes · %s–%s blocks from the core", "%s 道雷击 · 距核心 %s–%s 格",
                    lightning.count(), lightning.minRadius(), lightning.maxRadius());
        }
        if (outcome instanceof RitualDefinition.Outcome.Teleport) {
            return label("ritual_return", "Return the initiator to their respawn point", "发起者回到自己的重生点");
        }
        if (outcome instanceof RitualDefinition.Outcome.Recall) {
            return label("ritual_recall", "Bring the bound target to the initiator", "将印契目标带到发起者身边");
        }
        if (outcome instanceof RitualDefinition.Outcome.FollowBond) {
            return label("ritual_follow", "Send the initiator to the bound target", "发起者前往印契目标身边");
        }
        if (outcome instanceof RitualDefinition.Outcome.Swap) {
            return label("ritual_swap", "Swap the initiator and bound target", "互换发起者和印契目标的位置");
        }
        if (outcome instanceof RitualDefinition.Outcome.MutationFeather feather) {
            return label("ritual_feather", "Feather mutation for %s s", "轻羽异变持续 %s 秒", feather.durationSeconds());
        }
        if (outcome instanceof RitualDefinition.Outcome.LifeDrain drain) {
            return label("ritual_drain", "Draw life from an eligible donor within %s blocks",
                    "从 %s 格内符合条件的供体汲取生命", drain.donorRadius());
        }
        if (outcome instanceof RitualDefinition.Outcome.InfernalEmpower field) {
            return label("ritual_field", "Empower players within %s blocks for up to %s s · %s Source/s",
                    "强化 %s 格内的玩家，最多 %s 秒 · 每秒 %s 源能", field.radius(), field.durationSeconds(), field.energyPerSecond());
        }
        if (outcome instanceof RitualDefinition.Outcome.BoundWound wound) {
            return label("ritual_wound", "Share the wound with a valid target within %s blocks", "与 %s 格内有效目标分担伤害", wound.radius());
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
            return label("ritual_life_energy", "Draw life within %s blocks and feed an altar within %s blocks",
                    "汲取 %s 格内的生命，为 %s 格内的祭坛供能", energy.donorRadius(), energy.altarRadius());
        }
        return label("ritual_summon_chimera", "Summon the Chimera", "召唤奇美拉");
    }
}
