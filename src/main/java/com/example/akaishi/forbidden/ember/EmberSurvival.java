package com.example.akaishi.forbidden.ember;

import com.example.akaishi.forbidden.sanity.SanityServiceImpl;
import com.example.akaishi.forbidden.nether.ecology.WitheredRemnantEntity;
import com.example.akaishi.forbidden.nether.scrub.NetherScrub;
import com.example.akaishi.forbidden.nether.worldgen.EmberSettlement;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.ChatFormatting;
import java.util.List;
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
    private static final String DEPTH = "forbidden_hex:ember_depth";
    private static final String REST = "forbidden_hex:ember_rest";
    private static final String SAMPLE = "forbidden_hex:ember_sample";
    private static final String RATE = "forbidden_hex:ember_rate";
    private static final String FLOWER = "forbidden_hex:ember_flower";
    private static final ResourceLocation DARK = new ResourceLocation("forbidden_hex", "ember/dark");
    private static RegistrySupplier<Item> ward;

    private EmberSurvival() {}

    public static void register() {
        ward = RegistrarManager.get("forbidden_hex").get(Registries.ITEM)
                .register(new ResourceLocation("forbidden_hex", "ember_ward"),
                        () -> new Item(new Item.Properties().durability(30)) {
                            @Override public void appendHoverText(ItemStack stack, Level level,
                                                                   List<Component> lines, TooltipFlag flag) {
                                int remaining = Math.max(0, stack.getMaxDamage() - stack.getDamageValue());
                                lines.add(Component.translatable("tooltip.forbidden_hex.ember_ward.charge",
                                        remaining, stack.getMaxDamage()).withStyle(remaining == 0
                                        ? ChatFormatting.RED : ChatFormatting.GOLD));
                                lines.add(Component.translatable("tooltip.forbidden_hex.ember_ward.carry")
                                        .withStyle(ChatFormatting.GRAY));
                                lines.add(Component.translatable("tooltip.forbidden_hex.ember_ward.depth")
                                        .withStyle(ChatFormatting.GRAY));
                                if (stack.isDamaged()) lines.add(Component.translatable(
                                        "tooltip.forbidden_hex.ember_ward.restore",
                                        EmberMineralContent.RED_FIRE_ESSENCE.get().getDescription())
                                        .withStyle(ChatFormatting.AQUA));
                            }
                        });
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
        ItemStack offhand = player.getOffhandItem();
        if (offhand.is(ward.get()) && offhand.getDamageValue() < offhand.getMaxDamage()) return offhand;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(ward.get()) && stack.getDamageValue() < stack.getMaxDamage()) return stack;
        }
        return ItemStack.EMPTY;
    }

    private static boolean accumulate(CompoundTag progress, String key, int amount, int period) {
        int next = Math.max(0, Math.min(period - 1, progress.getInt(key))) + amount;
        progress.putInt(key, next % period);
        return next >= period;
    }

    private static boolean nearFlower(ServerPlayer player) {
        var level = player.serverLevel();
        var feet = player.blockPosition();
        for (var pos : BlockPos.betweenClosed(feet.offset(-3,-3,-3), feet.offset(3,3,3))) {
            if (pos.distSqr(feet) <= 9 && level.hasChunkAt(pos)
                    && level.getBlockState(pos).is(NetherScrub.ASH_STAR_FLOWER.get())) return true;
        }
        return false;
    }

    private static int exposureRate(ServerPlayer player) {
        var level = player.serverLevel();
        var feet = player.blockPosition();
        if (!level.getEntitiesOfClass(WitheredRemnantEntity.class, player.getBoundingBox().inflate(24, 8, 24),
                resident -> resident.isAlive() && !resident.isNoAi() && resident.home() != null
                        && resident.home().distSqr(feet) <= 32 * 32).isEmpty()) return 0;
        int extra = EmberSettlement.deepExposure(level, feet);
        if (extra == 0 && level.getBiome(feet).is(DARK)) extra = 1;
        return 1 + extra;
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
        // Sample once per second spent in Ember. Persist partial minutes across travel and relog.
        if (progress.getInt(SAMPLE) == 0) {
            progress.putInt(RATE, exposureRate(player));
            progress.putBoolean(FLOWER, nearFlower(player));
        }
        accumulate(progress, SAMPLE, 1, 20);
        var sanity = SanityServiceImpl.instance();
        if (progress.getBoolean(FLOWER) && accumulate(progress, REST, 1, 2400)) sanity.addSan(player, 1);
        int rate = Math.max(0, Math.min(3, progress.getInt(RATE)));
        if (rate == 0) return;
        if (rate > 1 && accumulate(progress, DEPTH, rate - 1, 1200)) sanity.addSan(player, -1);
        ItemStack item = protection(player);
        String key = item.isEmpty() ? EXPOSED : PROTECTED;
        if (!accumulate(progress, key, 1, 1200)) return;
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
