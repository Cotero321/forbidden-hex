package com.example.akaishi.forbidden.familiar.item;

import com.example.akaishi.forbidden.familiar.core.FamiliarData;
import com.example.akaishi.forbidden.familiar.core.FamiliarMode;
import com.example.akaishi.forbidden.familiar.core.FamiliarProgression;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.familiar.info.FamiliarInfoMenu;
import com.example.akaishi.forbidden.familiar.FamiliarRuntimeService;
import com.example.akaishi.forbidden.familiar.FamiliarRevival;
import com.example.akaishi.forbidden.soul.SoulAffinity;
import com.example.akaishi.forbidden.transmutation.life_furnace.LifeFurnaceContent;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.UUID;

/** Bound familiar contract; registration and interaction routing are wired by the root integration. */
public class FamiliarContractItem extends Item {
    public static final String DATA_KEY = "FamiliarData";

    public FamiliarContractItem(Properties properties) {
        super(properties);
    }

    public static FamiliarData readData(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return new FamiliarData();
        CompoundTag root = stack.getTag();
        return root == null || !root.contains(DATA_KEY, net.minecraft.nbt.Tag.TAG_COMPOUND)
                ? new FamiliarData()
                : FamiliarData.load(root.getCompound(DATA_KEY));
    }

    public static void writeData(ItemStack stack, FamiliarData data) {
        if (stack == null || stack.isEmpty() || data == null) return;
        stack.getOrCreateTag().put(DATA_KEY, data.save());
    }

    public static void bind(ItemStack stack, UUID owner) {
        FamiliarData data = readData(stack);
        data.setOwner(owner);
        writeData(stack, data);
    }

    public static boolean isBoundTo(ItemStack stack, UUID owner) {
        return owner != null && readData(stack).isOwnedBy(owner);
    }

    public static boolean canUse(ItemStack stack, Player player) {
        if (player == null) return false;
        FamiliarData data = readData(stack);
        return data.owner() == null || data.isOwnedBy(player.getUUID());
    }

    public static void markActive(ItemStack stack, boolean active) {
        FamiliarData data = readData(stack);
        data.setActive(active);
        writeData(stack, data);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, net.minecraft.world.entity.Entity holder, int slot, boolean selected) {
        super.inventoryTick(stack, level, holder, slot, selected);
        FamiliarRuntimeService.refreshRevival(stack, level);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        FamiliarData data = readData(stack);
        if (data.owner() == null) {
            tooltip.add(Component.translatable("item.forbidden_hex.familiar_contract.unbound").withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("item.forbidden_hex.familiar_contract.owner_bound").withStyle(ChatFormatting.DARK_GRAY));
        }
        if (data.template().isConfigured()) {
            if (!data.customName().isEmpty()) tooltip.add(Component.literal(data.customName()).withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable("gui.forbidden_hex.familiar_info.affection", data.affection(), FamiliarData.MAX_AFFECTION).withStyle(ChatFormatting.LIGHT_PURPLE));
            tooltip.add(Component.translatable(data.template().translationKey()).withStyle(ChatFormatting.GOLD));
            tooltip.add(Component.translatable("item.forbidden_hex.familiar_contract.level", data.level()).withStyle(ChatFormatting.GRAY));
            int experienceCost = FamiliarProgression.experienceToNextLevel(data.level());
            if (experienceCost > 0) {
                tooltip.add(Component.translatable("familiar.forbidden_hex.progression.experience",
                        Math.min(data.experience(), experienceCost), experienceCost).withStyle(ChatFormatting.GRAY));
                tooltip.add(Component.translatable("familiar.forbidden_hex.progression.hint").withStyle(ChatFormatting.DARK_GRAY));
            } else {
                tooltip.add(Component.translatable("familiar.forbidden_hex.progression.max_level").withStyle(ChatFormatting.GOLD));
            }
            tooltip.add(Component.translatable("item.forbidden_hex.familiar_contract.resonance", data.resonanceTier()).withStyle(ChatFormatting.AQUA));
            if (!data.affinity().isBlank()) {
                Component affinityName = SoulAffinity.byId(data.affinity())
                        .map(affinity -> Component.translatable(affinity.translationKey()))
                        .orElseGet(() -> Component.literal(data.affinity()));
                tooltip.add(Component.translatable("item.forbidden_hex.familiar_contract.affinity", affinityName).withStyle(ChatFormatting.LIGHT_PURPLE));
            }
            SoulAffinity mainSoul = SoulAffinity.byId(data.affinity()).orElse(null);
            SoulAffinity echoSoul = SoulAffinity.byId(data.secondAffinity()).orElse(null);
            if (mainSoul != null && echoSoul != null && mainSoul != echoSoul && mainSoul.isVirtue() == echoSoul.isVirtue()) {
                tooltip.add(Component.translatable("item.forbidden_hex.familiar_contract.second_affinity",
                        Component.translatable(echoSoul.translationKey())).withStyle(ChatFormatting.DARK_PURPLE));
                tooltip.add(Component.translatable("item.forbidden_hex.familiar_contract.second_resonance", data.secondResonanceTier()).withStyle(ChatFormatting.DARK_PURPLE));
            }
            if (!data.chimeraRequirement().isBlank()) ChimeraCoreItem.appendModifiers(tooltip, data.chimeraRequirement(), data.chimeraStatModifiers());
            tooltip.add(Component.translatable("item.forbidden_hex.familiar_contract.mode",
                    Component.translatable(data.mode().translationKey())).withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("item.forbidden_hex.familiar_contract.mood", data.mood()).withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("item.forbidden_hex.familiar_contract.hunger", data.hunger(), FamiliarData.MAX_HUNGER).withStyle(ChatFormatting.GRAY));
            if (data.deathPending()) {
                tooltip.add(Component.translatable("item.forbidden_hex.familiar_contract.revival_pending").withStyle(ChatFormatting.RED));
                var quote = FamiliarRevival.quote(data);
                if (quote.tier() != FamiliarRevival.Tier.MATERIAL_ONLY) {
                    long ticks = quote.remainingTicks(data, level == null ? 0L : level.getGameTime());
                    tooltip.add(ticks == 0 ? Component.translatable("familiar.forbidden_hex.revival.ready")
                            .withStyle(ChatFormatting.GREEN) : recoveryTime(ticks).withStyle(ChatFormatting.GRAY));
                }
                if (quote.tier() != FamiliarRevival.Tier.NATURAL) {
                    tooltip.add(revivalMaterials(quote).withStyle(ChatFormatting.GOLD));
                    if (quote.tier() == FamiliarRevival.Tier.FLEXIBLE) {
                        tooltip.add(Component.translatable("familiar.forbidden_hex.revival.accelerate").withStyle(ChatFormatting.GRAY));
                    }
                }
            }
            if (data.hasLegacyAuxiliaryMaterials()) {
                tooltip.add(Component.translatable("item.forbidden_hex.familiar_contract.legacy_materials").withStyle(ChatFormatting.RED));
            }
        } else {
            tooltip.add(Component.translatable("item.forbidden_hex.familiar_contract.empty").withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.translatable("item.forbidden_hex.familiar_contract.state." + data.contractState().name().toLowerCase(java.util.Locale.ROOT))
                .withStyle(data.contractState().canBeProcessed() ? ChatFormatting.GREEN : ChatFormatting.GRAY));
    }

    private static ChatFormatting alignmentColor(int alignment) {
        if (alignment <= -5) return ChatFormatting.DARK_PURPLE;
        if (alignment < 0) return ChatFormatting.RED;
        if (alignment >= 5) return ChatFormatting.GOLD;
        if (alignment > 0) return ChatFormatting.YELLOW;
        return ChatFormatting.GRAY;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.sidedSuccess(stack, true);
        FamiliarRuntimeService.refreshRevival(stack, level);
        if (!canUse(stack, player)) return InteractionResultHolder.fail(stack);
        FamiliarData data = readData(stack);
        if (!data.template().isConfigured() || data.active()) {
            return InteractionResultHolder.fail(stack);
        }
        if (data.activeEntity() != null) return InteractionResultHolder.fail(stack);
        FamiliarRevival.Quote revival = data.deathPending() ? FamiliarRevival.quote(data) : null;
        if (revival != null) {
            if (revival.tier() == FamiliarRevival.Tier.NATURAL
                    || revival.tier() == FamiliarRevival.Tier.FLEXIBLE && !player.isShiftKeyDown()) {
                player.displayClientMessage(recoveryTime(revival.remainingTicks(data,
                        level.getServer().overworld().getGameTime())), true);
                return InteractionResultHolder.fail(stack);
            }
            if (!hasRevivalMaterials(player, revival)) {
                player.displayClientMessage(revivalMaterials(revival), true);
                return InteractionResultHolder.fail(stack);
            }
            data.setDeathPending(false);
            data.setHealth(0.0F);
        }
        FamiliarEntity familiar = AkaishiForbiddenEntities.FAMILIAR.get().create(level);
        if (familiar == null) return InteractionResultHolder.fail(stack);
        familiar.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0F);
        familiar.applyFamiliarData(data);
        familiar.bindOwner(player.getUUID());
        familiar.setPersistenceRequired();
        if (!level.addFreshEntity(familiar)) return InteractionResultHolder.fail(stack);
        // Join events can cancel the spawn or change the inventory before it completes.
        if (revival != null) {
            if (player.getItemInHand(hand) != stack || !hasRevivalMaterials(player, revival)) {
                familiar.discard();
                return InteractionResultHolder.fail(stack);
            }
            consumeMaterial(player, LifeFurnaceContent.BIOMASS.get(), revival.biomass());
            consumeMaterial(player, LifeFurnaceContent.COMPRESSED_BIOMASS.get(), revival.compressedBiomass());
            player.getInventory().setChanged();
        }
        data.setOwner(player.getUUID());
        data.setActive(true);
        data.setActiveEntity(familiar.getUUID());
        writeData(stack, data);
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    /** Right-clicking a released familiar opens its panel; crouch-right-click recalls it. */
    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.SUCCESS;
        FamiliarRuntimeService.reconcileContract(stack, player.level());
        if (!canUse(stack, player)) return InteractionResult.FAIL;
        if (target instanceof FamiliarEntity familiar && familiar.isOwnedBy(player)) {
            if (player.isShiftKeyDown()) {
                if (!recall(familiar, player)) return InteractionResult.FAIL;
            } else {
                FamiliarInfoMenu.open(serverPlayer, familiar);
            }
            return InteractionResult.CONSUME;
        }
        FamiliarEntity active = findActiveFamiliar(serverPlayer, readData(stack));
        if (active != null) FamiliarInfoMenu.open(serverPlayer, active);
        return active == null ? InteractionResult.PASS : InteractionResult.CONSUME;
    }

    /** Using the contract on a block or other non-living target also opens the active familiar panel. */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.SUCCESS;
        ItemStack stack = context.getItemInHand();
        FamiliarRuntimeService.reconcileContract(stack, player.level());
        if (!canUse(stack, player)) return InteractionResult.FAIL;
        FamiliarEntity active = findActiveFamiliar(serverPlayer, readData(stack));
        if (active == null) return InteractionResult.PASS;
        FamiliarInfoMenu.open(serverPlayer, active);
        return InteractionResult.CONSUME;
    }

    private static boolean recall(FamiliarEntity familiar, Player player) {
        ItemStack contract = FamiliarRuntimeService.findContractForEntity(player, familiar.getUUID());
        if (contract == null) return false;
        FamiliarData data = familiar.toFamiliarData();
        data.setActive(false);
        data.setActiveEntity(null);
        writeData(contract, data);
        familiar.discard();
        return true;
    }

    private static FamiliarEntity findActiveFamiliar(ServerPlayer player, FamiliarData data) {
        if (data == null || data.activeEntity() == null || player.getServer() == null) return null;
        for (var level : player.getServer().getAllLevels()) {
            if (level.getEntity(data.activeEntity()) instanceof FamiliarEntity entity
                    && entity.isOwnedBy(player) && entity.isAlive()) return entity;
        }
        return null;
    }

    private static MutableComponent recoveryTime(long ticks) {
        return Component.translatable("familiar.forbidden_hex.revival.recovering", (ticks + 19L) / 20L);
    }

    private static MutableComponent revivalMaterials(FamiliarRevival.Quote quote) {
        return quote.compressedBiomass() > 0
                ? Component.translatable("familiar.forbidden_hex.revival.material_only", quote.biomass(), quote.compressedBiomass())
                : Component.translatable("familiar.forbidden_hex.revival.biomass_cost", quote.biomass());
    }

    private static boolean hasRevivalMaterials(Player player, FamiliarRevival.Quote quote) {
        return player.getInventory().countItem(LifeFurnaceContent.BIOMASS.get()) >= quote.biomass()
                && player.getInventory().countItem(LifeFurnaceContent.COMPRESSED_BIOMASS.get()) >= quote.compressedBiomass();
    }

    private static void consumeMaterial(Player player, Item material, int amount) {
        for (int slot = 0; slot < player.getInventory().getContainerSize() && amount > 0; slot++) {
            ItemStack candidate = player.getInventory().getItem(slot);
            if (!candidate.is(material)) continue;
            int taken = Math.min(amount, candidate.getCount());
            candidate.shrink(taken);
            amount -= taken;
        }
    }
}
