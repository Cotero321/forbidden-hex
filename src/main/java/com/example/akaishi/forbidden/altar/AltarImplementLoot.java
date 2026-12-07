package com.example.akaishi.forbidden.altar;

import net.minecraft.advancements.critereon.EntityPredicate;
import net.minecraft.advancements.critereon.NbtPredicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemEntityPropertyCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemKilledByPlayerCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceWithLootingCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraftforge.event.LootTableLoadEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 源能祭坛器具的生物掉落（2026-12-06 补齐生存来源）。
 *
 * <p>苦力怕之心：玩家击杀苦力怕 8%，抢夺每级 +3%；高压苦力怕之心：玩家击杀闪电苦力怕必掉；
 * 魔女核心：玩家击杀女巫 5%，抢夺每级 +2%。只追加到原版战利品表，池名带命名空间防重复注入。
 */
@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class AltarImplementLoot {
    private static final String CREEPER = "entities/creeper";
    private static final String WITCH = "entities/witch";

    private AltarImplementLoot() { }

    @SubscribeEvent
    public static void onLootLoad(LootTableLoadEvent event) {
        if (!event.getName().getNamespace().equals("minecraft")) return;
        String path = event.getName().getPath();
        if (path.equals(CREEPER)) {
            add(event, "forbidden_hex:creeper_heart", LootPool.lootPool()
                    .when(LootItemKilledByPlayerCondition.killedByPlayer())
                    .when(LootItemRandomChanceWithLootingCondition.randomChanceAndLootingBoost(0.08F, 0.03F))
                    .add(LootItem.lootTableItem(SourceAltarContent.item("creeper_heart"))));
            CompoundTag powered = new CompoundTag();
            powered.putBoolean("powered", true);
            add(event, "forbidden_hex:charged_creeper_heart", LootPool.lootPool()
                    .when(LootItemKilledByPlayerCondition.killedByPlayer())
                    .when(LootItemEntityPropertyCondition.hasProperties(LootContext.EntityTarget.THIS,
                            EntityPredicate.Builder.entity().nbt(new NbtPredicate(powered))))
                    .add(LootItem.lootTableItem(SourceAltarContent.item("charged_creeper_heart"))));
        } else if (path.equals(WITCH)) {
            add(event, "forbidden_hex:witch_core", LootPool.lootPool()
                    .when(LootItemKilledByPlayerCondition.killedByPlayer())
                    .when(LootItemRandomChanceWithLootingCondition.randomChanceAndLootingBoost(0.05F, 0.02F))
                    .add(LootItem.lootTableItem(SourceAltarContent.item("witch_core"))));
        }
    }

    private static void add(LootTableLoadEvent event, String poolName, LootPool.Builder pool) {
        if (event.getTable().getPool(poolName) != null) return;
        event.getTable().addPool(pool.name(poolName).setRolls(ConstantValue.exactly(1)).build());
    }
}
