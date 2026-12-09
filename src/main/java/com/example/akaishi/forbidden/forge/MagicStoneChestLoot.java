package com.example.akaishi.forbidden.forge;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.ore.ForbiddenOres;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;

final class MagicStoneChestLoot extends LootModifier {
    private static final Codec<MagicStoneChestLoot> CODEC = RecordCodecBuilder.create(
            instance -> codecStart(instance).apply(instance, MagicStoneChestLoot::new));
    private static final float CHANCE = 0.05F;

    private MagicStoneChestLoot(LootItemCondition[] conditions) {
        super(conditions);
    }

    static void register(IEventBus bus) {
        DeferredRegister<Codec<? extends IGlobalLootModifier>> serializers =
                DeferredRegister.create(ForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, AkaishiMod.MOD_ID);
        serializers.register("magic_stone_chest", () -> CODEC);
        serializers.register(bus);
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
        // Forge modifies the outer table once, after any nested tables have supplied their loot.
        var id = context.getQueriedLootTableId();
        var table = context.getLevel().getServer().getLootData().getLootTable(id);
        if (table.getParamSet() == LootContextParamSets.CHEST && context.getRandom().nextFloat() < CHANCE) {
            loot.add(new ItemStack(ForbiddenOres.MAGIC_STONE.get()));
        }
        return loot;
    }

    @Override
    public Codec<MagicStoneChestLoot> codec() {
        return CODEC;
    }
}
