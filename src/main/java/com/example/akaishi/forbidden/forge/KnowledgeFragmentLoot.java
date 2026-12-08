package com.example.akaishi.forbidden.forge;

import com.example.akaishi.forbidden.item.AkaishiCodexItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraftforge.event.LootTableLoadEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Set;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class KnowledgeFragmentLoot {
    private static final String POOL = "forbidden_hex:knowledge_fragment";
    private static final Set<String> CHESTS = Set.of("chests/simple_dungeon", "chests/abandoned_mineshaft",
            "chests/desert_pyramid", "chests/jungle_temple", "chests/stronghold_library", "chests/ancient_city");

    private KnowledgeFragmentLoot() { }

    @SubscribeEvent
    public static void onLootLoad(LootTableLoadEvent event) {
        var id = event.getName();
        if (!id.getNamespace().equals("minecraft") || !CHESTS.contains(id.getPath())
                || event.getTable().getPool(POOL) != null) return;
        event.getTable().addPool(LootPool.lootPool().name(POOL).setRolls(ConstantValue.exactly(1))
                .when(LootItemRandomChanceCondition.randomChance(0.20f))
                .add(LootItem.lootTableItem(AkaishiCodexItems.knowledgeFragment.get())).build());
    }

    @SubscribeEvent
    public static void onMobDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide()
                || !mob.level().getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) return;
        var source = event.getSource();
        if (source.getEntity() instanceof ServerPlayer player && CodexReadingProgress.personalKill(source, player)
                && mob.getRandom().nextFloat() < 0.01f) {
            event.getDrops().add(new ItemEntity(mob.level(), mob.getX(), mob.getY(), mob.getZ(),
                    new ItemStack(AkaishiCodexItems.knowledgeFragment.get())));
        }
    }
}
