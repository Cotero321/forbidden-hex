package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.wand.AkaishiWandItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.SetNbtFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraftforge.event.LootTableLoadEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;

/** Add an isolated one-roll pool to explicitly supported loot chests; preserve vanilla pools. */
@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class AncientChestLoot {
    private static final String POOL = "forbidden_hex:ancient_spell_core";
    private record Chest(float chance, int[] weights) { }
    private static final Chest COMMON = new Chest(.09f, new int[]{18, 2, 0, 0});
    private static final Chest STRUCTURE = new Chest(.14f, new int[]{11, 7, 2, 0});
    private static final Chest DEEP = new Chest(.22f, new int[]{5, 7, 6, 2});
    private static final Map<String, Chest> CHESTS = Map.ofEntries(
            Map.entry("simple_dungeon", COMMON), Map.entry("abandoned_mineshaft", COMMON), Map.entry("shipwreck_supply", COMMON),
            Map.entry("desert_pyramid", STRUCTURE), Map.entry("jungle_temple", STRUCTURE), Map.entry("igloo_chest", STRUCTURE),
            Map.entry("ruined_portal", STRUCTURE), Map.entry("pillager_outpost", STRUCTURE), Map.entry("nether_bridge", STRUCTURE),
            Map.entry("stronghold_library", DEEP), Map.entry("woodland_mansion", DEEP), Map.entry("bastion_treasure", DEEP),
            Map.entry("ancient_city", DEEP), Map.entry("end_city_treasure", DEEP));

    private AncientChestLoot() { }

    @SubscribeEvent
    public static void addPool(LootTableLoadEvent event) {
        var id = event.getName();
        if (!id.getNamespace().equals("minecraft") || !id.getPath().startsWith("chests/")) return;
        Chest chest = CHESTS.get(id.getPath().substring("chests/".length()));
        if (chest == null || event.getTable().getPool(POOL) != null) return;
        var pool = LootPool.lootPool().name(POOL).setRolls(ConstantValue.exactly(1))
                .when(LootItemRandomChanceCondition.randomChance(chest.chance()));
        for (AncientSpell spell : AncientSpell.values()) {
            int weight = chest.weights()[spell.tier() - 1];
            if (weight == 0) continue;
            var tag = new CompoundTag();
            tag.putString(AncientSpellCoreItem.SPELL_TAG, spell.id());
            pool.add(LootItem.lootTableItem(AkaishiWandItems.ancientSpellCore.get()).setWeight(weight).apply(SetNbtFunction.setTag(tag)));
        }
        event.getTable().addPool(pool.build());
    }
}
