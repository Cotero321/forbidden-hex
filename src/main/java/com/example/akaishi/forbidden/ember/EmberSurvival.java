package com.example.akaishi.forbidden.ember;

import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import dev.architectury.registry.registries.RegistrarManager;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerSetSpawnEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class EmberSurvival {
    private static final TagKey<EntityType<?>> NATIVES = TagKey.create(Registries.ENTITY_TYPE,
            new ResourceLocation("forbidden_hex", "ember_natives"));
    private static final String EXPOSED = "forbidden_hex:ember_exposure";
    private static final String PROTECTED = "forbidden_hex:ember_ward_time";
    private static RegistrySupplier<Item> ward;

    private EmberSurvival() {}

    public static void register() {
        ward = RegistrarManager.get("forbidden_hex").get(Registries.ITEM)
                .register(new ResourceLocation("forbidden_hex", "ember_ward"),
                        () -> new Item(new Item.Properties().durability(30)));
    }

    @SubscribeEvent
    public static void fire(LivingAttackEvent event) {
        var entity = event.getEntity();
        if (entity.level().dimension() == EmberGate.EMBER && entity.getType().is(NATIVES)
                && event.getSource().is(DamageTypeTags.IS_FIRE)) {
            entity.clearFire();
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void spawn(PlayerSetSpawnEvent event) {
        // The vanilla player save already holds the original dimension, position, angle and forced flag.
        // A null spawn is also a write: Forge reports the Overworld when clearing the old location.
        var player = event.getEntity();
        if ((player.level().dimension() == EmberGate.EMBER && player.isAlive())
                || (event.getSpawnLevel() == EmberGate.EMBER && event.getNewSpawn() != null))
            event.setCanceled(true);
    }

    private static ItemStack protection(ServerPlayer player) {
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(ward.get()) && stack.getDamageValue() < stack.getMaxDamage()) return stack;
        }
        return ItemStack.EMPTY;
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player.level().dimension() != EmberGate.EMBER || player.isCreative()
                || player.isSpectator() || !player.isAlive()) return;
        CompoundTag root = player.getPersistentData();
        if (!root.contains(Player.PERSISTED_NBT_TAG, CompoundTag.TAG_COMPOUND))
            root.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        CompoundTag progress = root.getCompound(Player.PERSISTED_NBT_TAG);
        ItemStack item = protection(player);
        String key = item.isEmpty() ? EXPOSED : PROTECTED;
        int next = Math.max(0, Math.min(1199, progress.getInt(key))) + 1;
        progress.putInt(key, next % 1200);
        if (next < 1200) return;
        if (item.isEmpty()) {
            SanityServiceImpl.instance().addSan(player, -1);
        } else {
            item.setDamageValue(item.getDamageValue() + 1);
            player.getInventory().setChanged();
            int remaining = item.getMaxDamage() - item.getDamageValue();
            if (remaining == 5 || remaining == 0)
                player.displayClientMessage(Component.translatable("message.forbidden_hex.ember.ward", remaining), true);
        }
    }
}
