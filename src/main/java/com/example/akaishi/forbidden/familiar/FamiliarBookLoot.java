package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.boss.chimera.ChimeraEntity;
import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraftforge.event.LootTableLoadEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.Map;
import static com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill.*;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class FamiliarBookLoot {
    private record Find(FamiliarBookSkill book, float chance) {}
    private static final Map<String, Find> CHESTS = Map.ofEntries(
            Map.entry("chests/bastion_treasure", new Find(SHIELDBREAKER_CLAW, 0.08f)),
            Map.entry("chests/woodland_mansion", new Find(SHADOW_FEINT, 0.09f)),
            Map.entry("chests/underwater_ruin_big", new Find(TIDAL_ECHO, 0.1f)),
            Map.entry("chests/ancient_city", new Find(TWIN_SOUL_REPRISE, 0.06f)),
            Map.entry("chests/stronghold_library", new Find(STITCHED_GUARD, 0.08f)),
            Map.entry("chests/shipwreck_supply", new Find(UNDERTOW_ESCAPE, 0.1f)),
            Map.entry("chests/pillager_outpost", new Find(ARROW_TURN, 0.12f)),
            Map.entry("chests/nether_bridge", new Find(EMBER_SCENT, 0.09f)),
            Map.entry("chests/ancient_city_ice_box", new Find(TREMOR_WATCH, 0.12f)),
            Map.entry("chests/village/village_plains_house", new Find(HARVEST_ROW, 0.08f)),
            Map.entry("chests/village/village_shepherd", new Find(FLOCK_BELL, 0.12f)),
            Map.entry("chests/shipwreck_map", new Find(RATION_DELIVERY, 0.1f)),
            Map.entry("chests/village/village_toolsmith", new Find(CRAFT_SUPPLIES, 0.1f)),
            Map.entry("chests/desert_pyramid", new Find(SAND_RESCUE, 0.1f)),
            Map.entry("chests/end_city_treasure", new Find(RESCUE_LINE, 0.08f)));
    private FamiliarBookLoot() {}

    @SubscribeEvent
    public static void chest(LootTableLoadEvent event) {
        if (!event.getName().getNamespace().equals("minecraft")) return;
        Find find = CHESTS.get(event.getName().getPath());
        String poolId = "forbidden_hex:familiar_skill_book";
        if (find == null || event.getTable().getPool(poolId) != null) return;
        event.getTable().addPool(LootPool.lootPool().name(poolId).setRolls(ConstantValue.exactly(1))
                .when(LootItemRandomChanceCondition.randomChance(find.chance))
                .add(LootItem.lootTableItem(find.book.item())).build());
    }

    @SubscribeEvent
    public static void chimera(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ChimeraEntity boss) || boss.level().isClientSide()) return;
        var attacker = event.getSource().getEntity();
        if (attacker instanceof ServerPlayer || (attacker instanceof FamiliarEntity f && f.ownerId() != null)) {
            event.getDrops().add(new ItemEntity(boss.level(), boss.getX(), boss.getY(), boss.getZ(),
                    new ItemStack(TWIN_SOUL_AEGIS.item())));
        }
    }
}
