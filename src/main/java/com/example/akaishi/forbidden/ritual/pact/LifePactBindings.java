package com.example.akaishi.forbidden.ritual.pact;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.boss.guard.GuardedBossPart;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static com.example.akaishi.forbidden.ritual.pact.LifePact.Status;

@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID)
public final class LifePactBindings {
    private static final int CONSENT_TICKS = 200;
    private static final double RANGE_SQUARED = 4.0 * 4.0;
    private static final Map<UUID, Request> REQUESTS = new HashMap<>();

    private LifePactBindings() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        ItemStack stack = event.getItemStack();
        if (LifePact.isPact(stack)) {
            consume(event);
            if (event.getEntity() instanceof ServerPlayer binder) {
                begin(binder, event.getTarget(), event.getHand(), stack);
            }
            return;
        }

        if (event.getHand() != InteractionHand.MAIN_HAND || !stack.isEmpty()
                || !(event.getEntity() instanceof ServerPlayer target)
                || !(event.getTarget() instanceof ServerPlayer binder)) return;
        Request request = REQUESTS.get(binder.getUUID());
        if (request == null || request.target() != target) return;
        REQUESTS.remove(binder.getUUID());
        consume(event);
        finish(binder, target, request);
    }

    private static void consume(PlayerInteractEvent.EntityInteract event) {
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));
        event.setCanceled(true);
    }

    static void bindSelf(ServerPlayer binder, ItemStack stack) {
        if (!binder.isShiftKeyDown() || binder.isSpectator() || !binder.isAlive() || !LifePact.isPact(stack)) return;
        REQUESTS.remove(binder.getUUID());
        Status writable = canBind(binder, stack);
        Status allowed = LifePact.checkTarget(binder, binder.getUUID(), true);
        if (writable != Status.OK || allowed != Status.OK) {
            binder.displayClientMessage((writable != Status.OK ? writable : allowed).message(), true);
            return;
        }
        bind(binder, stack, binder);
    }

    private static void begin(ServerPlayer binder, Entity entity, InteractionHand hand, ItemStack stack) {
        REQUESTS.remove(binder.getUUID());
        if (binder.isSpectator() || !binder.isAlive()) return;
        if (!inRange(binder, entity)) {
            tell(binder, "out_of_range");
            return;
        }
        Status writable = canBind(binder, stack);
        if (writable != Status.OK) {
            binder.displayClientMessage(writable.message(), true);
            return;
        }
        if (!(entity instanceof LivingEntity target)) {
            Status reason = entity instanceof GuardedBossPart ? Status.BOSS : Status.UNSUPPORTED_TARGET;
            binder.displayClientMessage(reason.message(), true);
            return;
        }
        Status allowed = LifePact.checkTarget(target, binder.getUUID(), true);
        if (allowed != Status.OK) {
            binder.displayClientMessage(allowed.message(), true);
            return;
        }
        if (target instanceof ServerPlayer other) {
            if (other.isShiftKeyDown()) {
                binder.displayClientMessage(Status.PLAYER_SNEAKING.message(), true);
                return;
            }
            REQUESTS.put(binder.getUUID(), new Request(other, binder.serverLevel(), hand, stack,
                    binder.serverLevel().getServer().getTickCount()));
            tell(binder, "requested", other.getDisplayName());
            tell(other, "request", binder.getDisplayName());
        } else {
            bind(binder, stack, target);
        }
    }

    private static void finish(ServerPlayer binder, ServerPlayer target, Request request) {
        ItemStack stack = binder.getItemInHand(request.hand());
        if (request.expired(binder.serverLevel().getServer().getTickCount())
                || request.level() != binder.serverLevel() || !inRange(binder, target)
                || !binder.isAlive() || binder.isSpectator() || target.isSpectator()
                || stack != request.stack() || !LifePact.isPact(stack)) {
            tell(target, "request_invalid");
            return;
        }
        if (target.isShiftKeyDown()) {
            binder.displayClientMessage(Status.PLAYER_SNEAKING.message(), true);
            target.displayClientMessage(Status.PLAYER_SNEAKING.message(), true);
            return;
        }
        Status allowed = LifePact.checkTarget(target, binder.getUUID(), true);
        Status writable = canBind(binder, stack);
        if (allowed != Status.OK || writable != Status.OK) {
            binder.displayClientMessage((allowed != Status.OK ? allowed : writable).message(), true);
            tell(target, "request_invalid");
            return;
        }
        bind(binder, stack, target);
        tell(target, "accepted", binder.getDisplayName());
    }

    private static boolean inRange(ServerPlayer binder, Entity target) {
        return target.level() == binder.level() && binder.distanceToSqr(target) <= RANGE_SQUARED;
    }

    private static Status canBind(ServerPlayer binder, ItemStack stack) {
        LifePact.ReadResult read = LifePact.read(stack);
        if (read.status() == Status.UNBOUND) return Status.OK;
        if (read.status() != Status.OK) return read.status();
        LifePact.Identity identity = read.identity();
        if (!identity.ownerId().equals(binder.getUUID())) return Status.OWNER_MISMATCH;
        return LifePactDeaths.contains(binder.serverLevel(), identity.targetId()) ? Status.OK : Status.ALREADY_BOUND;
    }

    private static void bind(ServerPlayer binder, ItemStack stack, LivingEntity target) {
        LifePact.Identity identity = new LifePact.Identity(UUID.randomUUID(), binder.getUUID(), target.getUUID(),
                BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()), binder.serverLevel().dimension().location());
        var tag = identity.save();
        if (target.hasCustomName() || target instanceof ServerPlayer) {
            String name = target.getName().getString();
            tag.putString(LifePact.NAME, name.substring(0, Math.min(128, name.length())));
        }
        tag.putLong(LifePact.BOUND_AT, binder.serverLevel().getGameTime());
        stack.addTagElement(LifePact.ROOT, tag);
        LifePactDeaths.watch(target);
        binder.getInventory().setChanged();
        tell(binder, "bound", target.getDisplayName());
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof LivingEntity target
                && target.getRemovalReason() == Entity.RemovalReason.KILLED && target.isDeadOrDying()) {
            LifePactDeaths.record(level, target);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        cancelRequests(event);
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        cancelRequests(event);
    }

    private static void cancelRequests(PlayerEvent event) {
        UUID id = event.getEntity().getUUID();
        REQUESTS.remove(id);
        REQUESTS.values().removeIf(request -> request.target().getUUID().equals(id));
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var server = event.getServer();
        int tick = server.getTickCount();
        REQUESTS.entrySet().removeIf(entry -> {
            Request request = entry.getValue();
            if (request.expired(tick)) return true;
            if (!request.target().isShiftKeyDown()) return false;
            var binder = server.getPlayerList().getPlayer(entry.getKey());
            if (binder != null) binder.displayClientMessage(Status.PLAYER_SNEAKING.message(), true);
            return true;
        });
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        REQUESTS.clear();
    }

    private static void tell(ServerPlayer receiver, String key, Object... args) {
        receiver.displayClientMessage(Component.translatable(LifePact.MESSAGE + key, args), true);
    }

    private record Request(ServerPlayer target, ServerLevel level, InteractionHand hand, ItemStack stack, int tick) {
        boolean expired(int currentTick) {
            return currentTick - tick >= CONSENT_TICKS;
        }
    }
}
