package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.ritual.data.RitualDefinition;
import com.example.akaishi.forbidden.ritual.data.RitualDefinition.Outcome;
import com.example.akaishi.forbidden.ritual.pact.LifePact;
import com.example.akaishi.forbidden.ritual.pact.RitualFollowBond;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Service-side resolution shared by preview, opening, paid seconds and settlement. */
public final class RitualTravel {
    public static final int PRICE_THRESHOLD = 128;
    public static final int FAR_MULTIPLIER = 2;
    public static final ResourceLocation PACT_ID = new ResourceLocation("forbidden_hex", "forbidden_hex_life_pact");
    private static final ResourceLocation RETURN_ID = new ResourceLocation("forbidden_hex", "ender_return_to_respawn");
    private static final ResourceLocation RECALL_ID = new ResourceLocation("forbidden_hex", "ender_recall_bound");
    private static final ResourceLocation FOLLOW_ID = new ResourceLocation("forbidden_hex", "ender_follow_bond");
    private static final ResourceLocation SWAP_ID = new ResourceLocation("forbidden_hex", "ender_swap");

    private RitualTravel() {}

    public static int multiplier(Vec3 origin, Vec3 target, int threshold) {
        double dx = origin.x - target.x;
        double dz = origin.z - target.z;
        return dx * dx + dz * dz <= (double) threshold * threshold ? 1 : FAR_MULTIPLIER;
    }

    public static boolean applies(RitualDefinition def) {
        Outcome outcome = def.outcomes().get(0);
        return RETURN_ID.equals(def.id()) || RECALL_ID.equals(def.id()) || FOLLOW_ID.equals(def.id())
                || SWAP_ID.equals(def.id()) || outcome instanceof Outcome.Recall
                || outcome instanceof Outcome.FollowBond || outcome instanceof Outcome.Swap;
    }

    public record Quote(UUID target, ResourceLocation dimension, Vec3 pricePoint, Vec3 landing, int threshold,
                        int multiplier, @Nullable LifePact.Identity pact, String targetName) {
        boolean matches(Quote other) {
            return target.equals(other.target) && dimension.equals(other.dimension)
                    && threshold == other.threshold && multiplier == other.multiplier
                    && java.util.Objects.equals(pact, other.pact)
                    && (pact != null || landing.equals(other.landing));
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Target", target);
            tag.putString("Dimension", dimension.toString());
            tag.putDouble("PriceX", pricePoint.x);
            tag.putDouble("PriceY", pricePoint.y);
            tag.putDouble("PriceZ", pricePoint.z);
            tag.putDouble("X", landing.x);
            tag.putDouble("Y", landing.y);
            tag.putDouble("Z", landing.z);
            tag.putInt("Threshold", threshold);
            tag.putInt("Multiplier", multiplier);
            tag.putString("Name", targetName);
            if (pact != null) tag.put("Pact", pact.save());
            return tag;
        }

        @Nullable
        static Quote load(CompoundTag tag) {
            ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("Dimension"));
            if (!tag.hasUUID("Target") || dimension == null
                    || !tag.contains("X", Tag.TAG_DOUBLE) || !tag.contains("Y", Tag.TAG_DOUBLE)
                    || !tag.contains("Z", Tag.TAG_DOUBLE)) return null;
            Vec3 pos = new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
            if (!tag.contains("PriceX", Tag.TAG_DOUBLE) || !tag.contains("PriceY", Tag.TAG_DOUBLE)
                    || !tag.contains("PriceZ", Tag.TAG_DOUBLE)) return null;
            Vec3 price = new Vec3(tag.getDouble("PriceX"), tag.getDouble("PriceY"), tag.getDouble("PriceZ"));
            if (!Double.isFinite(price.x) || !Double.isFinite(price.y) || !Double.isFinite(price.z)) return null;
            int threshold = tag.getInt("Threshold");
            int multiplier = tag.getInt("Multiplier");
            if (!Double.isFinite(pos.x) || !Double.isFinite(pos.y) || !Double.isFinite(pos.z)
                    || threshold != PRICE_THRESHOLD || (multiplier != 1 && multiplier != FAR_MULTIPLIER)) return null;
            LifePact.Identity pact = tag.contains("Pact") ? LifePact.Identity.load(tag.getCompound("Pact")) : null;
            if (tag.contains("Pact") && pact == null) return null;
            return new Quote(tag.getUUID("Target"), dimension, price, pos, threshold, multiplier, pact, tag.getString("Name"));
        }
    }

    record Check(@Nullable Quote quote, @Nullable LivingEntity target, @Nullable Component refusal) {
        static Check refused(Component reason) {
            return new Check(null, null, reason);
        }
    }

    static Check check(ServerLevel level, BlockPos core, @Nullable Player actor, RitualDefinition def,
                       @Nullable Quote locked) {
        if (!RitualRuntime.canAct(level, core, actor)) return Check.refused(RitualRuntime.msg("travel_actor"));
        if (def.outcomes().size() != 1) return Check.refused(RitualRuntime.msg("travel_changed"));
        Outcome outcome = def.outcomes().get(0);
        if ((RECALL_ID.equals(def.id()) && !(outcome instanceof Outcome.Recall))
                || (FOLLOW_ID.equals(def.id()) && !(outcome instanceof Outcome.FollowBond))
                || (SWAP_ID.equals(def.id()) && !(outcome instanceof Outcome.Swap))
                || (RETURN_ID.equals(def.id()) && !(outcome instanceof Outcome.Teleport))) {
            return Check.refused(RitualRuntime.msg("travel_changed"));
        }
        LifePact.Identity lockedPact = locked == null ? null : locked.pact();
        if (outcome instanceof Outcome.FollowBond) {
            var credential = RitualPactTarget.read(level, core, lockedPact);
            if (credential.refusal() != null) return Check.refused(credential.refusal());
            var follow = RitualFollowBond.check(level, core, actor, credential.identity(), locked, RitualTravel::safe);
            return new Check(follow.quote(), follow.target(), follow.refusal());
        }
        if (outcome instanceof Outcome.Recall || outcome instanceof Outcome.Swap) {
            boolean swap = outcome instanceof Outcome.Swap;
            var resolved = RitualPactTarget.check(level, core, actor, lockedPact, swap, swap);
            if (resolved.refusal() != null) return Check.refused(resolved.refusal());
            LivingEntity target = resolved.target();
            if (swap) return checkSwap(level, actor, target, resolved.identity());
            Vec3 landing = recallLanding(level, core, actor, target);
            if (landing == null) return Check.refused(RitualRuntime.msg("travel_no_landing"));
            return quoted(level, Vec3.atCenterOf(core), target, target.position(), landing, resolved.identity());
        }
        if (!(outcome instanceof Outcome.Teleport) || !(actor instanceof ServerPlayer player)) {
            return Check.refused(RitualRuntime.msg("travel_actor"));
        }
        if (RitualRuntime.pedestals(level, core).stream().anyMatch(pedestal -> LifePact.isPact(pedestal.offering()))) {
            return Check.refused(RitualRuntime.msg("travel_pact_conflict"));
        }
        if (player.isPassenger() || player.isVehicle()) return Check.refused(RitualRuntime.msg("travel_actor"));
        if (player.getRespawnDimension() != level.dimension()) {
            return Check.refused(RitualRuntime.msg("respawn_elsewhere"));
        }
        Vec3 landing = returnLanding(level, player);
        if (landing == null) return Check.refused(RitualRuntime.msg("travel_no_landing"));
        return quoted(level, Vec3.atCenterOf(core), player, landing, landing, null);
    }

    private static Check checkSwap(ServerLevel level, Player actor, LivingEntity target, LifePact.Identity pact) {
        if (actor == target) return Check.refused(RitualRuntime.msg("swap_self"));
        if (actor.isPassenger() || actor.isVehicle()) return Check.refused(RitualRuntime.msg("travel_actor"));
        Vec3 actorFeet = actor.position();
        Vec3 targetFeet = target.position();
        Player targetAuthority = target instanceof Player player ? player : actor;
        if (!safe(level, actor, actor, targetFeet, target)
                || !safe(level, actor, target, actorFeet, actor)
                || (targetAuthority != actor && (!safe(level, targetAuthority, actor, targetFeet, target)
                        || !safe(level, targetAuthority, target, actorFeet, actor)))
                || landingBounds(actor, targetFeet).intersects(landingBounds(target, actorFeet))) {
            return Check.refused(RitualRuntime.msg("swap_no_landing"));
        }
        return quoted(level, actorFeet, target, targetFeet, actorFeet, pact);
    }

    private static Check quoted(ServerLevel level, Vec3 origin, LivingEntity target, Vec3 pricePoint, Vec3 landing,
                                @Nullable LifePact.Identity pact) {
        Quote quote = new Quote(target.getUUID(), level.dimension().location(), pricePoint, landing, PRICE_THRESHOLD,
                multiplier(origin, pricePoint, PRICE_THRESHOLD), pact, target.getDisplayName().getString());
        return new Check(quote, target, null);
    }

    static MutableComponent describe(RitualDefinition def, Quote quote, Component targetName) {
        MutableComponent rates = Component.empty();
        int total = 0;
        for (RitualDefinition.Stage stage : def.stages()) {
            int rate = stage.energyPerSecond() * quote.multiplier;
            if (total != 0) rates.append(" / ");
            rates.append(RitualRuntime.msg("travel_stage", stage.durationSeconds(), rate));
            total += stage.durationSeconds() * rate;
        }
        if (def.outcomes().get(0) instanceof Outcome.Swap) {
            return RitualRuntime.msg("swap_preview", RitualRuntime.name(def), targetName, coordinates(quote.pricePoint),
                    coordinates(quote.landing), quote.multiplier, rates, total).copy();
        }
        return RitualRuntime.msg("travel_preview", RitualRuntime.name(def), targetName, coordinates(quote.landing),
                quote.multiplier, rates, total).copy();
    }

    private static String coordinates(Vec3 position) {
        return String.format(java.util.Locale.ROOT, "%.2f, %.2f, %.2f", position.x, position.y, position.z);
    }

    @Nullable
    private static Vec3 returnLanding(ServerLevel level, ServerPlayer player) {
        BlockPos respawn = player.getRespawnPosition();
        if (respawn != null) {
            if (!level.hasChunkAt(respawn.offset(-2, 0, -2)) || !level.hasChunkAt(respawn.offset(2, 0, 2))
                    || !level.hasChunkAt(respawn.offset(-2, 0, 2)) || !level.hasChunkAt(respawn.offset(2, 0, -2))) return null;
            var original = Player.findRespawnPositionAndUseSpawnBlock(level, respawn,
                    player.getRespawnAngle(), player.isRespawnForced(), true);
            if (original.isPresent() && safe(level, player, player, original.get())) return original.get();
        }
        if (level.dimension() != Level.OVERWORLD) return null;
        BlockPos origin = level.getSharedSpawnPos();
        for (int radius = 0; radius <= 4; radius++) {
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) != radius) continue;
                    BlockPos column = origin.offset(x, 0, z);
                    if (!level.hasChunkAt(column)) continue;
                    Vec3 landing = Vec3.atBottomCenterOf(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column));
                    if (safe(level, player, player, landing)) return landing;
                }
            }
        }
        return null;
    }

    @Nullable
    private static Vec3 recallLanding(ServerLevel level, BlockPos core, Player actor, LivingEntity target) {
        return BlockPos.betweenClosedStream(core.offset(-3, 0, -3), core.offset(3, 0, 3))
                .map(BlockPos::immutable)
                .filter(pos -> !pos.equals(core))
                .sorted(Comparator.comparingDouble(pos -> pos.distSqr(core)))
                .map(Vec3::atBottomCenterOf)
                .filter(pos -> safe(level, actor, target, pos))
                .findFirst().orElse(null);
    }

    static boolean safe(ServerLevel level, Player actor, LivingEntity target, Vec3 pos) {
        return safe(level, actor, target, pos, null);
    }

    private static AABB landingBounds(LivingEntity target, Vec3 pos) {
        return target.getDimensions(Pose.STANDING).makeBoundingBox(pos)
                .minmax(target.getBoundingBox().move(pos.subtract(target.position())));
    }

    private static boolean safe(ServerLevel level, Player actor, LivingEntity target, Vec3 pos,
                                @Nullable LivingEntity leaving) {
        AABB bounds = landingBounds(target, pos);
        if (!level.getWorldBorder().isWithinBounds(bounds)
                || bounds.minY < level.getMinBuildHeight() || bounds.maxY >= level.getMaxBuildHeight()) return false;
        if (!loadedBounds(level, bounds.inflate(1))) return false;
        BlockPos min = BlockPos.containing(bounds.minX + 1e-6, Mth.floor(bounds.minY) - 1, bounds.minZ + 1e-6);
        BlockPos max = BlockPos.containing(bounds.maxX - 1e-6, bounds.maxY - 1e-6, bounds.maxZ - 1e-6);
        for (BlockPos block : BlockPos.betweenClosed(min, max)) {
            if (!level.hasChunkAt(block) || !level.mayInteract(actor, block)) return false;
            BlockState state = level.getBlockState(block);
            if (!state.getFluidState().isEmpty() || dangerous(state)) return false;
            if (block.getY() == min.getY() && !state.isFaceSturdy(level, block, Direction.UP)) return false;
        }
        AABB below = bounds.move(0, -0.25, 0);
        boolean supported = leaving == null ? !level.noCollision(target, below)
                : level.getBlockCollisions(target, below).iterator().hasNext();
        boolean clear = leaving == null ? level.noCollision(target, bounds)
                : !level.getBlockCollisions(target, bounds).iterator().hasNext();
        return supported && clear
                && level.getEntities(target, bounds, e -> e != leaving && e.isAlive() && !e.isSpectator()).isEmpty();
    }

    private static boolean loadedBounds(ServerLevel level, AABB bounds) {
        int minX = Mth.floor(bounds.minX) >> 4;
        int maxX = Mth.floor(bounds.maxX) >> 4;
        int minZ = Mth.floor(bounds.minZ) >> 4;
        int maxZ = Mth.floor(bounds.maxZ) >> 4;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (!level.hasChunkAt(new BlockPos(x << 4, level.getMinBuildHeight(), z << 4))) return false;
            }
        }
        return true;
    }

    private static boolean dangerous(BlockState state) {
        return state.is(Blocks.CACTUS) || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.FIRE)
                || state.is(Blocks.SOUL_FIRE) || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)
                || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.SWEET_BERRY_BUSH)
                || state.is(Blocks.WITHER_ROSE) || state.is(Blocks.POINTED_DRIPSTONE)
                || state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_PORTAL) || state.is(Blocks.END_GATEWAY);
    }

    @Nullable
    static Component finish(ServerLevel level, BlockPos core, @Nullable Player actor, RitualDefinition def, RitualRun run) {
        Quote locked = run.travel;
        Check check = check(level, core, actor, def, locked);
        if (check.refusal != null) return check.refusal;
        if (!locked.matches(check.quote)) return RitualRuntime.msg("travel_changed");
        LivingEntity target = check.target;
        Vec3 landing = check.quote.landing;
        boolean swap = def.outcomes().get(0) instanceof Outcome.Swap;
        if (!allowsTeleport(target, landing)
                || (swap && !allowsTeleport(actor, check.quote.pricePoint))) {
            return RitualRuntime.msg("travel_cancelled");
        }
        // Synchronous protection hooks can alter the core, participants or intended landings.
        if (!coreReady(level, core, def, run)) return RitualRuntime.msg("travel_changed");
        Check verified = check(level, core, actor, def, locked);
        if (verified.refusal != null) return verified.refusal;
        if (!locked.matches(verified.quote) || verified.target != target || !landing.equals(verified.quote.landing)
                || (swap && !check.quote.pricePoint.equals(verified.quote.pricePoint))) {
            return RitualRuntime.msg("travel_changed");
        }
        if (swap) return finishSwap(level, core, actor, def, run, verified);
        return move(level, target, landing) ? null : RitualRuntime.msg("travel_cancelled");
    }

    private static boolean coreReady(ServerLevel level, BlockPos core, RitualDefinition def, RitualRun run) {
        return level.getBlockEntity(core) instanceof RitualCoreBlockEntity entity && entity.run() == run
                && level.getBlockState(core).getValue(RitualProperties.FORMED)
                && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(entity.center().getItem()).equals(def.centerItem());
    }

    private static boolean allowsTeleport(LivingEntity entity, Vec3 landing) {
        EntityTeleportEvent.EnderEntity event = new EntityTeleportEvent.EnderEntity(entity, landing.x, landing.y, landing.z);
        return !MinecraftForge.EVENT_BUS.post(event) && event.getTargetX() == landing.x
                && event.getTargetY() == landing.y && event.getTargetZ() == landing.z;
    }

    @Nullable
    private static Component finishSwap(ServerLevel level, BlockPos core, Player actor, RitualDefinition def,
                                        RitualRun run, Check check) {
        LivingEntity target = check.target;
        Vec3 actorOrigin = actor.position();
        Vec3 targetOrigin = target.position();
        boolean targetArrived = move(level, target, check.quote.landing);
        boolean actorArrived = false;
        if (targetArrived && coreReady(level, core, def, run) && actor.position().equals(actorOrigin)
                && !actor.isPassenger() && !actor.isVehicle()) {
            var current = RitualPactTarget.check(level, core, actor, run.travel.pact(), true, true);
            if (current.refusal() == null && current.target() == target
                    && safe(level, actor, actor, check.quote.pricePoint)
                    && (!(target instanceof Player player) || safe(level, player, actor, check.quote.pricePoint))) {
                actorArrived = move(level, actor, check.quote.pricePoint);
            }
        }
        boolean targetMoved = target.level() != level || !target.position().equals(targetOrigin);
        boolean actorMoved = actor.level() != level || !actor.position().equals(actorOrigin);
        LogUtils.getLogger().info("Ritual swap at {}: {} moved={} arrived={}; {} moved={} arrived={}",
                core, target.getUUID(), targetMoved, targetArrived, actor.getUUID(), actorMoved, actorArrived);
        if (targetArrived && actorArrived) return null;
        return actorMoved || targetMoved ? RitualRuntime.msg("swap_partial") : RitualRuntime.msg("travel_cancelled");
    }

    private static boolean move(ServerLevel level, LivingEntity target, Vec3 landing) {
        if (target instanceof ServerPlayer player) {
            player.teleportTo(level, landing.x, landing.y, landing.z, player.getYRot(), player.getXRot());
        } else {
            target.teleportTo(landing.x, landing.y, landing.z);
        }
        if (target.level() != level || target.position().distanceToSqr(landing) > 1e-6) return false;
        target.setDeltaMovement(Vec3.ZERO);
        target.fallDistance = 0;
        return true;
    }
}
