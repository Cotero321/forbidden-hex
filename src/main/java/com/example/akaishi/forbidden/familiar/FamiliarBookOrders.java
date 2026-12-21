package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.core.FamiliarMode;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.familiar.item.FamiliarContractItem;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class FamiliarBookOrders {
    private record Request(UUID familiar, FamiliarBookSkill book, long until) {}
    private static final Map<ServerPlayer, Request> PENDING = new WeakHashMap<>();

    static void clearServerState() {
        PENDING.clear();
    }
    private FamiliarBookOrders() {}

    public static boolean acceptsOrder(FamiliarBookSkill skill) {
        return switch (skill) {
            case HEALING_CHORUS, STEPPING_STONE, CURRENT_GUIDE, ROPE_CROSSING,
                    SCENT_TRAIL, WALL_ECHO, ORE_SIGHT, POLLEN_TRAIL, HOMEWARD_MARKS, TREMOR_WATCH,
                    RIPE_GRAIN, SEED_ROW, HERD_HOME, HONEY_SCOUT, WOOL_SHEAR, FRUIT_PICK, HARVEST_ROW, FLOCK_BELL,
                    FETCH_ITEM, SORT_CHEST, CHEST_INDEX, FURNACE_TENDER, PACK_RUN, RATION_DELIVERY, CRAFT_SUPPLIES,
                    SNOW_PROBE, TRIPWIRE_TRACE, AIR_GUIDE -> true;
            default -> false;
        };
    }

    public static boolean arm(FamiliarEntity familiar, ServerPlayer owner, FamiliarBookSkill skill) {
        if (!acceptsOrder(skill) || !familiar.hasEquippedSkill(skill)
                || FamiliarRuntimeService.findContractForEntity(owner, familiar.getUUID()) == null) return false;
        PENDING.put(owner, new Request(familiar.getUUID(), skill, FamiliarSoulBudget.now(owner) + 300));
        owner.closeContainer();
        String hint = switch (skill) {
            case CHEST_INDEX -> "aim_index";
            case RATION_DELIVERY -> "aim_rations";
            default -> "aim";
        };
        tell(owner, hint);
        return true;
    }

    private static void tell(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("gui.forbidden_hex.familiar_info.book." + key), true);
    }

    private static boolean dispatch(ServerPlayer player, ItemStack stack, BlockPos pos, Entity target) {
        Request request = PENDING.get(player);
        if (request == null || !(stack.getItem() instanceof FamiliarContractItem)) return false;
        if (request.until < FamiliarSoulBudget.now(player)) {
            PENDING.remove(player);
            return false;
        }
        if (!request.familiar.equals(FamiliarContractItem.readData(stack).activeEntity())) return false;
        PENDING.remove(player);
        if (!(player.serverLevel().getEntity(request.familiar) instanceof FamiliarEntity f) || !f.isAlive()
                || !f.isOwnedBy(player) || !player.isAlive() || player.isSpectator() || f.deathPending()
                || f.bookCombatLocked() || f.distanceToSqr(player) > 256 || !f.hasEquippedSkill(request.book)
                || (f.mode() != FamiliarMode.FOLLOW && !(request.book == FamiliarBookSkill.FLOCK_BELL && f.mode() == FamiliarMode.STAY))) {
            tell(player, "failed");
            return true;
        }
        boolean success = switch (request.book.group()) {
            case 0, 1, 2, 3 -> FamiliarCombatCommands.execute(f, player, request.book, pos, target);
            case 6 -> FamiliarSupplyBooks.execute(f, player, request.book, pos, target);
            default -> FamiliarFieldSkills.execute(f, player, request.book, pos, target);
        };
        if (!success) tell(player, "failed");
        else if (request.book == FamiliarBookSkill.PACK_RUN && FamiliarSupplyBooks.awaitingDestination(f)) {
            PENDING.put(player, new Request(f.getUUID(), request.book, FamiliarSoulBudget.now(player) + 300));
            tell(player, "destination");
        }
        return true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void block(PlayerInteractEvent.RightClickBlock event) {
        if (!FamiliarSupplyBooks.CHECKING_ACCESS.get() && event.getUseBlock() != Event.Result.DENY && event.getEntity() instanceof ServerPlayer player
                && dispatch(player, event.getItemStack(), event.getPos(), null)) cancel(event);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void entity(PlayerInteractEvent.EntityInteract event) {
        if (event.getEntity() instanceof ServerPlayer player && dispatch(player, event.getItemStack(),
                event.getTarget().blockPosition(), event.getTarget())) cancel(event);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void air(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !PENDING.containsKey(p)
                || !(event.getItemStack().getItem() instanceof FamiliarContractItem)) return;
        Vec3 from = p.getEyePosition(), end = from.add(p.getLookAngle().scale(12));
        BlockHitResult hit = p.level().clip(new ClipContext(from, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, p));
        Vec3 limit = hit.getType() == HitResult.Type.MISS ? end : hit.getLocation();
        var entity = ProjectileUtil.getEntityHitResult(p.level(), p, from, limit, new AABB(from, limit).inflate(1),
                e -> e.isAlive() && (e.isPickable() || e instanceof ItemEntity));
        BlockPos pos = hit.getType() == HitResult.Type.MISS ? null : hit.getBlockPos();
        if (dispatch(p, event.getItemStack(), pos, entity == null ? null : entity.getEntity())) cancel(event);
    }

    private static void cancel(PlayerInteractEvent event) {
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
    }

    public static boolean working(FamiliarEntity f, ServerPlayer owner) {
        return FamiliarSupplyBooks.working(f) || FamiliarFieldSkills.working(f);
    }

    public static void tick(FamiliarEntity f, ServerPlayer owner) {
        FamiliarFieldSkills.tick(f, owner);
        FamiliarSupplyBooks.tick(f, owner);
    }
}
