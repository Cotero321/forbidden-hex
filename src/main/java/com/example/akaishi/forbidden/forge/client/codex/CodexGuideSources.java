package com.example.akaishi.forbidden.forge.client.codex;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;

import java.util.Arrays;
import java.util.List;

import static com.example.akaishi.forbidden.forge.client.codex.CodexGuideReferences.*;

final class CodexGuideSources {
    private CodexGuideSources() {}

    static void add(List<Reference> pages, String chapter) {
        switch (chapter) {
            case "forbidden_codex", "words" -> fragments(pages, chapter.equals("words") ? 1 : 2);
            case "sanity" -> mob(pages, "glow_squid", EntityType.GLOW_SQUID, 2,
                    loot("minecraft:glow_ink_sac", "1–3", looting(0, 1)));
            case "shadows" -> mob(pages, "shadow", "shadow", 1);
            case "withered_beasts" -> withered(pages);
            case "ash_fauna" -> ashFauna(pages);
            case "ember_wildlife" -> emberWildlife(pages);
            case "ember_harbor" -> mob(pages, "lost_towner", "lost_towner", 1);
            case "withered_remnant" -> {
                trades(pages);
                mob(pages, "withered_remnant", "withered_remnant", 2);
                mob(pages, "remnant_walker", "remnant_walker", 2,
                        loot("minecraft:rotten_flesh", "0–2", null),
                        loot("forbidden_hex:forbidden_hex_remnant_old_token", "1",
                                label("kill_chance", "Player kill · %s", "玩家击杀 · %s", "25%")));
                mob(pages, "remnant_skeleton", "remnant_skeleton", 2,
                        loot("minecraft:bone", "0–2", null),
                        loot("minecraft:arrow", "0–2", null),
                        loot("forbidden_hex:forbidden_hex_remnant_old_token", "1",
                                label("kill_chance", "Player kill · %s", "玩家击杀 · %s", "25%")));
                spirit(pages);
            }
            case "incineration" -> {
                spirit(pages);
                mob(pages, "incineration_thrall", "incineration_thrall", 2,
                        loot("minecraft:blaze_powder", "0–1", null));
            }
            case "agaitolos", "ember_court" -> mob(pages, "throne_hall_victory", "agaitolos", 3,
                    loot("forbidden_hex:agaitolos_crown_fragment", "1",
                            label("throne_reward", "After victory, collect at the original throne",
                                    "正式长厅胜利且退场后，在原王座领取")));
            case "altar_implements" -> {
                mob(pages, "creeper", EntityType.CREEPER, 2,
                        loot("forbidden_hex:forbidden_hex_creeper_heart", "1",
                                label("kill_odds", "Player kill · %s + %s per Looting level",
                                        "玩家击杀 · %s，每级抢夺加 %s", "8%", "3%")),
                        loot("forbidden_hex:forbidden_hex_charged_creeper_heart", "1",
                                label("charged_kill", "Guaranteed on player kill of a charged creeper", "玩家击杀高压苦力怕固定掉落")));
                mob(pages, "witch", EntityType.WITCH, 2,
                        loot("forbidden_hex:forbidden_hex_witch_core", "1",
                                label("kill_odds", "Player kill · %s + %s per Looting level",
                                        "玩家击杀 · %s，每级抢夺加 %s", "5%", "2%")));
                wither(pages, 2);
            }
            case "black_goat_mother" -> source(pages, "goat_horn", 1,
                    EntityType.GOAT.getDescription(), dropsTitle("collection", "Collection", "采集"),
                    label("goat_ram", "Adult goat rams an eligible hard block", "成年山羊撞击符合条件的硬质方块"),
                    loot("minecraft:goat_horn", "1", null));
            case "summon_chimera" -> {
                wither(pages, 1);
                chimera(pages, false);
            }
            case "chimera" -> {
                chimera(pages, false);
                chimera(pages, true);
            }
            case "familiar" -> {
                familiarChests(pages);
                chimera(pages, true);
            }
            case "ancient_spells" -> ancientChests(pages);
            default -> { }
        }
    }

    private static void fragments(List<Reference> pages, int stage) {
        // KnowledgeFragmentLoot adds the same independent pool to these six tables.
        for (String chest : List.of("simple_dungeon", "abandoned_mineshaft", "desert_pyramid",
                "jungle_temple", "stronghold_library", "ancient_city")) {
            chest(pages, "knowledge_fragment/" + chest, chest, stage, .20, "forbidden_hex:knowledge_fragment");
        }
        mob(pages, "knowledge_fragment", EntityType.ZOMBIE, stage,
                loot("forbidden_hex:knowledge_fragment", "1",
                        label("knowledge_kill", "1% from personal kills of mobs, with mob loot on",
                                "启用生物掉落时，亲手击杀任意合规生物有 1% 掉落率")));
    }

    private static void withered(List<Reference> pages) {
        mob(pages, "withered_cow", "withered_cow", 1,
                loot("minecraft:leather", "0–2", looting(0, 1)),
                loot("minecraft:beef", "1–3", looting(0, 1)),
                loot("minecraft:cooked_beef", "1–3", burning()));
        mob(pages, "withered_pig", "withered_pig", 1,
                loot("minecraft:porkchop", "1–3", looting(0, 1)),
                loot("minecraft:cooked_porkchop", "1–3", burning()));
        mob(pages, "withered_sheep", "withered_sheep", 1,
                loot("forbidden_hex:withered_mutton", "1–2", looting(0, 1)),
                loot("forbidden_hex:ember_wool", "1", label("unsheared", "When unsheared", "未剪毛时掉落")));
        mob(pages, "withered_hoglin", "withered_hoglin", 2,
                loot("forbidden_hex:withered_hoglin_rib", "2–4", looting(0, 1)),
                loot("minecraft:leather", "0–1", looting(0, 1)));
        mob(pages, "withered_zoglin", "withered_zoglin", 2);
        mob(pages, "withered_zombified_piglin", "withered_zombified_piglin", 2,
                loot("minecraft:rotten_flesh", "0–2", looting(0, 1)));
        mob(pages, "withered_mountain_horse", "withered_mountain_horse", 3,
                loot("minecraft:leather", "0–2", looting(0, 1)));
        source(pages, "withered_cow_milk", 1, Component.translatable("entity.forbidden_hex.withered_cow"),
                dropsTitle("collection", "Collection", "采集"), label("milk", "Use an empty bucket on an adult", "对成年个体使用空桶"),
                loot("minecraft:milk_bucket", "1", null));
        source(pages, "withered_sheep_shearing", 1, Component.translatable("entity.forbidden_hex.withered_sheep"),
                dropsTitle("collection", "Collection", "采集"), label("shearing", "Use shears on an unsheared adult", "用剪刀剪取成年个体的羊毛"),
                loot("minecraft:white_wool", "1–3", label("coat_color", "Matches coat color", "颜色随毛色")));
    }

    private static void ashFauna(List<Reference> pages) {
        mob(pages, "graytail_rock_rat", "graytail_rock_rat", 1);
        mob(pages, "cinder_feather_crow", "cinder_feather_crow", 1);
        mob(pages, "gray_crow", "gray_crow", 1);
        mob(pages, "ember_moth", "ember_moth", 2);
        mob(pages, "ash_beetle", "ash_beetle", 2);
        mob(pages, "gray_mane_hunter", "gray_mane_hunter", 3);
        mob(pages, "obsidian_ambush_lizard", "obsidian_ambush_lizard", 3);
    }

    private static void emberWildlife(List<Reference> pages) {
        mob(pages, "ash_deer", "ash_deer", 1);
        mob(pages, "sinking_ray", "sinking_ray", 1);
        mob(pages, "crystal_crab", "crystal_crab", 1,
                loot("forbidden_hex:magic_stone_cluster", "1",
                        label("crab_shears", "Use shears when mature", "晶簇长成后用剪刀采收")));
        mob(pages, "lava_whale", "lava_whale", 1);
        mob(pages, "scorch_lizard", "scorch_lizard", 2);
        mob(pages, "moltspine", "moltspine", 2);
        mob(pages, "ember_hound", "ember_hound", 2,
                loot("forbidden_hex:forbidden_hex_magic_stone", "1",
                        label("red_moon_hound", "Player kill of a Red Moon Hound", "赤月当空时玩家击杀赤月烬魇猎犬")));
        mob(pages, "lightless", "lightless", 2);
        mob(pages, "obsidian_colossus", "obsidian_colossus", 2,
                loot("minecraft:obsidian", "1–2", null),
                loot("forbidden_hex:raw_ember_iron", "1",
                        label("kill_chance", "Player kill · %s", "玩家击杀 · %s", "25%")));
        mob(pages, "warped_fiend", "warped_fiend", 2,
                loot("minecraft:warped_roots", "0–2", null),
                loot("forbidden_hex:forbidden_hex_duskroot_spore_sac", "1",
                        label("kill_chance", "Player kill · %s", "玩家击杀 · %s", "35%")));
    }

    private static void wither(List<Reference> pages, int stage) {
        mob(pages, "wither", EntityType.WITHER, stage,
                loot("minecraft:nether_star", "1", label("defeat", "On defeat", "击败时掉落")));
    }

    private static void spirit(List<Reference> pages) {
        mob(pages, "incineration_spirit", "incineration_spirit", 2,
                loot("forbidden_hex:forbidden_hex_ember_gem", "2–4", killed()),
                loot("forbidden_hex:incineration_cinder", "1", killed()));
    }

    private static void chimera(List<Reference> pages, boolean book) {
        if (book) {
            mob(pages, "chimera_skill_book", "chimera", 3,
                    loot("forbidden_hex:familiar_skill_book_twin_soul_aegis", "1",
                            label("familiar_kill", "Killed by a player or an owned familiar", "玩家或有主使魔击杀")));
        } else {
            mob(pages, "chimera", "chimera", 3,
                    loot("forbidden_hex:chimera_core", "1", null),
                    loot("forbidden_hex:chimera_hide", "16", null),
                    loot("forbidden_hex:chimera_heart", "1", null));
        }
    }

    private static void trades(List<Reference> pages) {
        String gem = "forbidden_hex:forbidden_hex_ember_gem";
        trade(pages, "grocer", "forbidden_hex:forbidden_hex_duskroot_planks", 24, gem, 1);
        trade(pages, "grocer", "minecraft:coal", 16, gem, 1);
        trade(pages, "grocer", gem, 2, "minecraft:bread", 6);
        trade(pages, "grocer", gem, 1, "minecraft:torch", 12);
        trade(pages, "herder", "minecraft:wheat", 24, gem, 1);
        trade(pages, "herder", "minecraft:leather", 12, gem, 1);
        trade(pages, "herder", gem, 3, "minecraft:cooked_porkchop", 6);
        trade(pages, "herder", gem, 2, "minecraft:leather", 4);
        trade(pages, "artisan", "minecraft:quartz", 12, gem, 1);
        trade(pages, "artisan", "minecraft:coal", 16, gem, 1);
        trade(pages, "artisan", gem, 6, "minecraft:iron_axe", 1);
        trade(pages, "artisan", gem, 7, "minecraft:iron_sword", 1);
        trade(pages, "artisan", gem, 5, "minecraft:shield", 1);
    }

    private static void trade(List<Reference> pages, String profession, String input, int cost, String output, int amount) {
        var charge = stack(new ResourceLocation(input), cost);
        var result = stack(new ResourceLocation(output), amount);
        if (charge.isEmpty() || result.isEmpty()) return;
        String path = "trade/" + profession + "/" + new ResourceLocation(input).getPath() + "/" + new ResourceLocation(output).getPath();
        pages.add(new Reference(new Key(Kind.SOURCE, id(path)), 2, (page, world) -> {
            title(page, dropsTitle("trade", "Trade", "交易"),
                    Component.translatable("entity.forbidden_hex.withered_remnant.profession." + profession));
            drawSlot(page, world, List.of(charge), 18, 55, 16);
            arrow(page, 36, 55);
            drawSlot(page, world, List.of(result), 58, 55, 16);
            note(page, label("trade_stock", "8 trades initially available", "初始可交易 8 次"), 85);
        }, null));
    }

    private record ChestBook(String chest, String book, double chance) {}

    private static void familiarChests(List<Reference> pages) {
        for (var find : List.of(new ChestBook("bastion_treasure", "shieldbreaker_claw", .08),
                new ChestBook("woodland_mansion", "shadow_feint", .09), new ChestBook("underwater_ruin_big", "tidal_echo", .10),
                new ChestBook("ancient_city", "twin_soul_reprise", .06), new ChestBook("stronghold_library", "stitched_guard", .08),
                new ChestBook("shipwreck_supply", "undertow_escape", .10), new ChestBook("pillager_outpost", "arrow_turn", .12),
                new ChestBook("nether_bridge", "ember_scent", .09), new ChestBook("ancient_city_ice_box", "tremor_watch", .12),
                new ChestBook("village/village_plains_house", "harvest_row", .08),
                new ChestBook("village/village_shepherd", "flock_bell", .12), new ChestBook("shipwreck_map", "ration_delivery", .10),
                new ChestBook("village/village_toolsmith", "craft_supplies", .10), new ChestBook("desert_pyramid", "sand_rescue", .10),
                new ChestBook("end_city_treasure", "rescue_line", .08))) {
            chest(pages, "familiar_book/" + find.book, find.chest, 3, find.chance, "forbidden_hex:familiar_skill_book_" + find.book);
        }
    }

    private static void ancientChests(List<Reference> pages) {
        ancientChests(pages, .09, "18 / 2 / 0 / 0", "simple_dungeon", "abandoned_mineshaft", "shipwreck_supply");
        ancientChests(pages, .14, "11 / 7 / 2 / 0", "desert_pyramid", "jungle_temple", "igloo_chest", "ruined_portal",
                "pillager_outpost", "nether_bridge");
        ancientChests(pages, .22, "5 / 7 / 6 / 2", "stronghold_library", "woodland_mansion", "bastion_treasure",
                "ancient_city", "end_city_treasure");
    }

    private static void ancientChests(List<Reference> pages, double chance, String weights, String... names) {
        for (String name : names) {
            source(pages, "ancient_core/" + name, 1, chestName(name), dropsTitle("chest", "Chest loot", "宝箱战利品"),
                    label("tier_weights", "Per-spell weights by tier · %s", "各阶单项法术权重 · %s", weights),
                    loot("forbidden_hex:ancient_spell_core", "1",
                            label("chest_chance", "%s per chest", "每个宝箱 %s", CodexGuideProcesses.percent(chance))));
        }
    }

    private static void chest(List<Reference> pages, String id, String chest, int stage, double chance, String item) {
        source(pages, id, stage, chestName(chest), dropsTitle("chest", "Chest loot", "宝箱战利品"), null,
                loot(item, "1", label("chest_chance", "%s per chest", "每个宝箱 %s", CodexGuideProcesses.percent(chance))));
    }

    private static Component chestName(String chest) {
        String english = chest.replace('/', ' ').replace('_', ' ');
        return label("chest." + chest.replace('/', '.'), english, switch (chest) {
            case "simple_dungeon" -> "地牢";
            case "abandoned_mineshaft" -> "废弃矿井";
            case "desert_pyramid" -> "沙漠神殿";
            case "jungle_temple" -> "丛林神庙";
            case "stronghold_library" -> "要塞图书馆";
            case "ancient_city" -> "远古城市";
            case "ancient_city_ice_box" -> "远古城市冰库";
            case "shipwreck_supply" -> "沉船补给箱";
            case "shipwreck_map" -> "沉船地图箱";
            case "igloo_chest" -> "雪屋";
            case "ruined_portal" -> "废弃传送门";
            case "pillager_outpost" -> "掠夺者前哨站";
            case "nether_bridge" -> "下界要塞";
            case "woodland_mansion" -> "林地府邸";
            case "bastion_treasure" -> "堡垒遗迹藏宝室";
            case "underwater_ruin_big" -> "大型海底废墟";
            case "end_city_treasure" -> "末地城藏宝箱";
            case "village/village_plains_house" -> "平原村民房";
            case "village/village_shepherd" -> "村庄牧羊人";
            case "village/village_toolsmith" -> "村庄工具匠";
            default -> english;
        });
    }

    private static void mob(List<Reference> pages, String source, String type, int stage, Drop... drops) {
        mob(pages, source, entity(type), stage, drops);
    }

    private static void mob(List<Reference> pages, String source, EntityType<?> type, int stage, Drop... drops) {
        if (type == null) return;
        var data = new MobDrop(id(source), type, valid(drops));
        pages.add(new Reference(new Key(Kind.DROP, id(source)), stage, (page, world) -> {
            Component heading = source.equals("throne_hall_victory") ? dropsTitle("encounter", "Encounter reward", "遭遇奖励")
                    : data.drops().isEmpty() ? dropsTitle("mob_specimen", "Creature specimen", "生物图鉴")
                    : dropsTitle("mob_drop", "Mob drops", "生物掉落");
            title(page, heading, type.getDescription());
            var visible = data.visibleDrops();
            drawDrops(page, visible);
            if (visible.isEmpty() && data.drops().isEmpty()) {
                note(page, label("empty_table", "No species-specific drops", "无物种专属掉落"), 68);
            }
            note(page, label("drop_projection", "Press %s to project", "按 %s 观看投影",
                    CodexBookKeys.PROJECTION.getTranslatedKeyMessage()), 120);
        }, data));
    }

    private static void source(List<Reference> pages, String id, int stage, Component name,
                               Component heading, Component condition, Drop... drops) {
        pages.add(new Reference(new Key(Kind.SOURCE, id(id)), stage, (page, world) -> {
            title(page, heading, name);
            drawDrops(page, valid(drops).stream().filter(drop -> visible(drop.stack())).toList());
            if (condition != null) note(page, condition, 109);
        }, null));
    }

    private static void drawDrops(CodexHeldPages.Page page, List<Drop> drops) {
        for (int row = 0; row < drops.size(); row++) {
            Drop drop = drops.get(row);
            float y = 43 + row * 24;
            page.recipeSlot(drop.stack(), 12, y + 5, 14, 13);
            page.line(drop.amount().getVisualOrderText(), 22, y, 0.65f, CodexHeldPages.INK);
            if (drop.condition() != null) {
                page.wrap(drop.condition(), 22, y + 7, 53, y + 20, 0.53f, 6, CodexHeldPages.INK, false);
            }
        }
    }

    private static List<Drop> valid(Drop... drops) {
        return Arrays.stream(drops).filter(drop -> !drop.stack().isEmpty()).toList();
    }

    private static EntityType<?> entity(String name) {
        return BuiltInRegistries.ENTITY_TYPE.getOptional(id(name)).orElse(null);
    }

    private static Drop loot(String id, String amount, Component condition) {
        return new Drop(stack(id), Component.literal("×" + amount), condition);
    }

    private static Component dropsTitle(String key, String en, String zh) {
        return label(key, en, zh);
    }

    private static Component killed() {
        return label("player_kill", "Player kill", "玩家击杀");
    }

    private static Component looting(int min, int max) {
        return label("looting", "Looting adds %s–%s per level", "每级抢夺额外 %s–%s", min, max);
    }

    private static Component burning() {
        return label("burning_looting", "While burning · same Looting bonus", "燃烧时掉落，抢夺加成相同");
    }
}
