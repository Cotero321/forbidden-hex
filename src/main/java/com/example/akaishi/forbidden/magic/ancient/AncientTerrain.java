package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.block.AkaishiForbiddenBlocks;
import com.example.akaishi.forbidden.brewing.BrewingWorldEffects;
import com.example.akaishi.forbidden.brewing.BrewingWorldRestoration;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Permission-checked temporary blocks; restoration uses the project's persisted block journal. */
@Mod.EventBusSubscriber(modid = "forbidden_hex")
final class AncientTerrain {
    private static final Map<ServerPlayer, Lantern> LIGHTS = new IdentityHashMap<>();
    private static final Map<ServerLevel, Map<BlockPos, Barrier>> WALLS = new IdentityHashMap<>();

    static void clearServerState() {
        LIGHTS.clear();
        WALLS.clear();
    }

    private AncientTerrain() { }

    private record Change(BlockPos pos, BlockState before, BlockState after) { }
    private record Lantern(ServerLevel level, long expires, int visual) { }
    private static final class Barrier {
        final Map<BlockPos, Change> blocks;
        final long expiry;
        final AncientSpellFx visual;
        final float maximumIntegrity;
        long lastVisualHit = Long.MIN_VALUE;
        float integrity;
        Barrier(List<Change> changes, long expiry, float integrity, AncientSpellFx visual) {
            blocks = new LinkedHashMap<>();
            changes.forEach(change -> blocks.put(change.pos(), change));
            this.expiry = expiry;
            this.visual = visual;
            this.integrity = integrity;
            this.maximumIntegrity = integrity;
        }
    }

    static void floatingLight(ServerPlayer player, float power) {
        var level = player.serverLevel();
        var lantern = new Lantern(level, level.getGameTime() + Math.round(20 * Math.min(180, 60 * power)), AncientSpellFx.nextInstance());
        var previous = LIGHTS.put(player, lantern);
        if (previous != null) signalLight(player, previous, AncientSpellFx.Phase.STOP);
        light(player, lantern);
        signalLight(player, lantern, AncientSpellFx.Phase.BEGIN);
    }

    static Placement preparePlacement(ServerPlayer player, AncientSpell spell, float power) {
        var level = player.serverLevel();
        double p = Math.max(0, power - 1);
        Direction heading = player.getDirection(), side = heading.getClockWise();
        var changes = new ArrayList<Change>();
        if (spell == AncientSpell.FROST_BRIDGE) {
            var eye = player.getEyePosition();
            var fluid = level.clip(new net.minecraft.world.level.ClipContext(eye, eye.add(player.getLookAngle().scale(8)),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.SOURCE_ONLY, player));
            BlockPos start = fluid.getBlockPos();
            if (!level.hasChunkAt(start) || !level.getBlockState(start).is(Blocks.WATER)) start = player.blockPosition().below().relative(heading);
            Vec3 origin = Vec3.atCenterOf(start);
            int[] lanes = new int[2];
            for (int i = 0; i < 6; i++) for (int width = 0; width < 2; width++) {
                BlockPos at = start.relative(heading, i).relative(side, width);
                if (!BrewingWorldEffects.available(level, at)) continue;
                var state = level.getBlockState(at);
                if (state.is(Blocks.WATER) && state.getFluidState().isSource() && level.getBlockState(at.above()).isAir()
                        && allowed(player, at) && !containsLiving(level, at)) {
                    changes.add(new Change(at, state, AkaishiForbiddenBlocks.ANCIENT_FROST.get().defaultBlockState()));
                    lanes[width] |= 1 << i;
                }
            }
            long expiry = level.getGameTime() + Math.round(20 * Math.min(15, 8 * (1 + .5 * p)));
            if (changes.isEmpty()) return null;
            return new Placement(level, changes, expiry, () ->
                    formation(player, spell, origin, heading, expiry, lanes[0], lanes[1]).send(level));
        }
        Vec3 aim = AncientFields.ground(player, 12);
        if (aim == null) return null;
        BlockPos center = BlockPos.containing(aim);
        for (int x = -2; x <= 2; x++) for (int height = 0; height < 3; height++) {
            BlockPos at = center.relative(side, x).above(height);
            if (!allowed(player, at) || !level.getBlockState(at).isAir() || containsLiving(level, at)) return null;
            changes.add(new Change(at, level.getBlockState(at), AkaishiForbiddenBlocks.ANCIENT_BARRIER.get().defaultBlockState()));
        }
        var existing = WALLS.get(level);
        if (existing != null && existing.size() > 960) return null;
        long expiry = level.getGameTime() + 120;
        return new Placement(level, changes, expiry, () -> {
            var visual = formation(player, spell, Vec3.atCenterOf(center), heading, expiry, 0, 0);
            var wall = new Barrier(changes, expiry, 30 * power, visual);
            var marks = WALLS.computeIfAbsent(level, unused -> new HashMap<>());
            changes.forEach(change -> marks.put(change.pos(), wall));
            visual.send(level);
        });
    }

    private static AncientSpellFx formation(ServerPlayer player, AncientSpell spell, Vec3 origin, Direction heading,
                                           long expiry, int firstLane, int secondLane) {
        long now = player.serverLevel().getGameTime();
        return new AncientSpellFx(spell, AncientSpellFx.Phase.BEGIN, AncientSpellFx.nextInstance(), now, player.getId(),
                player.getUsedItemHand(), origin, origin.add(Vec3.atLowerCornerOf(heading.getNormal())), -1,
                firstLane, secondLane, (int) Math.max(0, expiry - now));
    }

    private static void signalLight(ServerPlayer player, Lantern lantern, AncientSpellFx.Phase phase) {
        long now = lantern.level().getGameTime();
        Vec3 anchor = player.getEyePosition();
        new AncientSpellFx(AncientSpell.FLOATING_LIGHT, phase, lantern.visual(), now, player.getId(),
                InteractionHand.MAIN_HAND, anchor, anchor, player.getId(), 0, 0,
                (int) Math.max(0, lantern.expires() - now)).send(lantern.level());
    }

    private static boolean containsLiving(ServerLevel level, BlockPos pos) {
        return !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos), LivingEntity::isAlive).isEmpty();
    }

    private static boolean allowed(ServerPlayer player, BlockPos at) {
        return BrewingWorldEffects.mayChange(player.serverLevel(), at, player)
                && player.mayUseItemAt(at, Direction.UP, player.getMainHandItem());
    }

    record Placement(ServerLevel level, List<Change> changes, long expiry, Runnable publishFormation) {
        boolean install(ServerPlayer player, BooleanSupplier authorize) {
            var restore = BrewingWorldRestoration.get(level);
            if (!restore.hasRoom(changes.size())) return false;
            var snapshots = new ArrayList<BlockSnapshot>(changes.size());
            boolean committed = false;
            try {
                for (Change change : changes) {
                    BlockPos pos = change.pos();
                    if (player.serverLevel() != level || !allowed(player, pos) || restore.isTracked(pos)
                            || level.getBlockState(pos) != change.before() || containsLiving(level, pos)) return false;
                    var snapshot = BlockSnapshot.create(level.dimension(), level, pos);
                    snapshots.add(snapshot);
                    if (!level.setBlock(pos, change.after(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)
                            || ForgeEventFactory.onBlockPlace(player, snapshot, Direction.UP)) return false;
                }
                if (!restore.hasRoom(changes.size()) || player.serverLevel() != level) return false;
                for (Change change : changes) {
                    BlockPos pos = change.pos();
                    if (!allowed(player, pos) || restore.isTracked(pos) || level.getBlockState(pos) != change.after()
                            || containsLiving(level, pos)) return false;
                }
                if (!authorize.getAsBoolean()) return false;
                committed = true;
                for (Change change : changes) {
                    restore.remember(change.pos(), change.before(), change.after(), expiry, null);
                }
                return true;
            } finally {
                if (!committed) {
                    // Preserve any independent edits made by a placement event handler.
                    for (int i = snapshots.size() - 1; i >= 0; i--) {
                        Change change = changes.get(i);
                        if (level.getBlockState(change.pos()) == change.after()) snapshots.get(i).restore(true, false);
                    }
                }
            }
        }

        void finish() {
            publishFormation.run();
            for (Change change : changes) level.updateNeighborsAt(change.pos(), change.after().getBlock());
        }
    }

    private static void light(ServerPlayer player, Lantern lantern) {
        Vec3 at = player.position().add(-.4, 1.65, .45);
        BlockPos cell = BlockPos.containing(at);
        var level = lantern.level();
        if (!allowed(player, cell)) return;
        var state = level.getBlockState(cell);
        var restored = BrewingWorldRestoration.get(level);
        var shining = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 14);
        if (state.isAir() && restored.hasRoom() && !restored.isTracked(cell)) {
            var snapshot = BlockSnapshot.create(level.dimension(), level, cell);
            if (!level.setBlockAndUpdate(cell, shining)) return;
            if (ForgeEventFactory.onBlockPlace(player, snapshot, Direction.UP)) snapshot.restore(true, false);
            else restored.remember(cell, state, shining, level.getGameTime() + 10, null);
        } else if (state == shining && restored.isTracked(cell)) restored.refresh(cell, shining, level.getGameTime() + 10, null);
    }

    static void hitWall(ServerLevel level, BlockPos at, Vec3 contact, Direction face, float amount) {
        var walls = WALLS.get(level);
        if (walls == null || amount <= 0) return;
        var wall = walls.get(at);
        if (wall == null) return;
        wall.integrity -= amount;
        long now = level.getGameTime();
        boolean broken = wall.integrity <= 0;
        var visual = wall.visual;
        if (broken || wall.lastVisualHit != now) {
            wall.lastVisualHit = now;
            Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());
            new AncientSpellFx(visual.spell(), AncientSpellFx.Phase.HIT, visual.instance(), now,
                    visual.casterId(), visual.hand(), contact, contact.add(normal), -1,
                    Math.max(0, wall.integrity / wall.maximumIntegrity), 0, broken ? 1 : 0).send(level);
        }
        if (!broken) return;
        for (Change change : wall.blocks.values()) {
            walls.remove(change.pos());
            if (level.hasChunkAt(change.pos()) && level.getBlockState(change.pos()) == change.after())
                level.setBlockAndUpdate(change.pos(), change.before());
        }
        new AncientSpellFx(visual.spell(), AncientSpellFx.Phase.STOP, visual.instance(), level.getGameTime(),
                visual.casterId(), visual.hand(), visual.a(), visual.b(), -1, 0, 0, 0).send(level);
    }

    @SubscribeEvent
    public static void melee(PlayerInteractEvent.LeftClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START
                || !player.serverLevel().getBlockState(event.getPos()).is(AkaishiForbiddenBlocks.ANCIENT_BARRIER.get())) return;
        if (AncientStatuses.castBlocked(player) || !player.serverLevel().mayInteract(player, event.getPos())) return;
        Direction face = event.getFace() == null ? player.getDirection().getOpposite() : event.getFace();
        Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());
        Vec3 contact = Vec3.atCenterOf(event.getPos()).add(normal.scale(.5));
        hitWall(player.serverLevel(), event.getPos(), contact, face,
                (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE) * player.getAttackStrengthScale(.5f));
        player.resetAttackStrengthTicker();
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void arrow(ProjectileImpactEvent event) {
        if (event.getProjectile().level() instanceof ServerLevel level && event.getProjectile() instanceof AbstractArrow arrow
                && event.getRayTraceResult() instanceof BlockHitResult result)
            hitWall(level, result.getBlockPos(), result.getLocation(), result.getDirection(),
                    (float) (arrow.getBaseDamage() * arrow.getDeltaMovement().length()));
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        LIGHTS.entrySet().removeIf(entry -> {
            var lantern = entry.getValue();
            if (lantern.level() != level) return false;
            var player = entry.getKey();
            if (lantern.expires() <= now || !player.isAlive() || player.level() != level || player.hasDisconnected()) {
                signalLight(player, lantern, AncientSpellFx.Phase.STOP);
                return true;
            }
            if (now % 4 == 0) light(player, lantern);
            if (now % 20 == 0) signalLight(player, lantern, AncientSpellFx.Phase.UPDATE);
            return false;
        });
        var walls = WALLS.get(level);
        if (walls != null) {
            walls.values().removeIf(wall -> wall.expiry <= now);
            if (walls.isEmpty()) WALLS.remove(level);
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        WALLS.remove(level);
        LIGHTS.values().removeIf(lantern -> lantern.level() == level);
    }
}
