package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.magic.rework.ReworkDamageTypes;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Server flight state only; the client draws the same swept path without a networked entity. */
@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class AncientBladeWave {
    public static final int SIGNATURE = 0x20000000;
    public enum Stroke {
        THRUST, FORWARD_CUT, RISING_CUT;
        public static Stroke fromFlags(int flags) { return values()[Math.min(2, flags & 3)]; }
    }
    public static boolean left(int flags) { return (flags & 4) != 0; }
    public static final double HALF_SPAN = .72;
    private static final double RANGE = 14;
    private static final double SPEED = 1.6;
    private static final double EDGE_DEPTH = .31;
    private static final double EDGE_RISE = .16;
    private static final int CENTER_LANE = 4;
    private static final double HIT_PADDING = .105;
    private static final Map<ServerLevel, List<AncientBladeWave>> ACTIVE = new IdentityHashMap<>();

    static void clearServerState() {
        ACTIVE.clear();
    }

    private final int id = AncientSpellFx.nextInstance();
    private final ServerPlayer owner;
    private final InteractionHand hand;
    private final Vec3 direction;
    private final float damage;
    private final int flags;
    private int windup;
    private final Set<UUID> struck = new HashSet<>();
    private final Vec3[] offsets = new Vec3[2 * CENTER_LANE + 1];
    private final boolean[] blocked = new boolean[offsets.length];
    private Vec3 position;
    private double distance;

    private AncientBladeWave(ServerPlayer owner, InteractionHand hand, Vec3 origin, Vec3 direction,
                             float damage, LivingEntity alreadyStruck, Stroke stroke, boolean left, int windup) {
        this.owner = owner;
        this.hand = hand;
        this.position = origin;
        this.direction = direction;
        this.damage = damage;
        this.flags = SIGNATURE | stroke.ordinal() | (left ? 4 : 0);
        this.windup = windup;
        if (alreadyStruck != null) struck.add(alreadyStruck.getUUID());
        for (int i = 0; i < offsets.length; ++i) {
            offsets[i] = bladeOffset(direction, (i - CENTER_LANE) / (double) CENTER_LANE, stroke, left);
        }
    }

    public static void launch(ServerPlayer owner, InteractionHand hand, Vec3 origin, Vec3 aim,
                              float damage, LivingEntity alreadyStruck, Stroke stroke, boolean left, int windup) {
        Vec3 direction = aim.normalize();
        if (!Double.isFinite(direction.lengthSqr()) || direction.lengthSqr() < .99
                || !Float.isFinite(damage) || damage <= 0f) return;
        ServerLevel level = owner.serverLevel();
        AncientBladeWave wave = new AncientBladeWave(owner, hand, origin, direction, damage, alreadyStruck, stroke, left, windup);
        ACTIVE.computeIfAbsent(level, ignored -> new ArrayList<>()).add(wave);
        if (windup == 0) wave.signal(level, AncientSpellFx.Phase.BEGIN, origin, origin.add(direction));
    }

    /**
     * Roll of the crescent about its flight axis; positive raises the sword-arm end. The forward cut is now a
     * high-right to low-left diagonal (~20 degrees), so its wave leans with the blade instead of lying flat.
     */
    public static double tilt(Stroke stroke, boolean left) {
        return (stroke == Stroke.RISING_CUT ? .69 : stroke == Stroke.FORWARD_CUT ? .35 : 0) * (left ? -1 : 1);
    }

    /** The lateral curve is shared with the renderer. s is the blade span from -1 to +1. */
    public static Vec3 bladeOffset(Vec3 direction, double s, Stroke stroke, boolean left) {
        Vec3 across = direction.cross(new Vec3(0, 1, 0)).normalize();
        if (across.lengthSqr() < .5) across = new Vec3(1, 0, 0);
        Vec3 up = across.cross(direction).normalize();
        if (stroke == Stroke.THRUST) return across.scale(s * .18).subtract(direction.scale(Math.abs(s) * .29));
        double tilt = tilt(stroke, left);
        Vec3 edge = across.scale(Math.cos(tilt)).add(up.scale(Math.sin(tilt)));
        Vec3 normal = up.scale(Math.cos(tilt)).subtract(across.scale(Math.sin(tilt)));
        return edge.scale(s * HALF_SPAN).add(normal.scale(s * s * EDGE_RISE))
                .subtract(direction.scale(s * s * EDGE_DEPTH));
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        List<AncientBladeWave> waves = ACTIVE.get(level);
        if (waves == null) return;
        for (AncientBladeWave wave : List.copyOf(waves)) {
            if (wave.owner.level() != level || !wave.owner.isAlive() || wave.owner.hasDisconnected()) {
                wave.signal(level, AncientSpellFx.Phase.STOP, wave.position, wave.position);
                waves.remove(wave);
            } else if (!wave.advance(level)) waves.remove(wave);
        }
        if (waves.isEmpty()) ACTIVE.remove(level);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) ACTIVE.remove(level);
    }

    private boolean advance(ServerLevel level) {
        if (windup > 0) {
            if (--windup > 0) return true;
            signal(level, AncientSpellFx.Phase.BEGIN, position, position.add(direction));
        }
        Vec3 from = position;
        Vec3 intended = from.add(direction.scale(Math.min(SPEED, RANGE - distance)));
        Vec3 wall = obstruction(level, from, intended);
        Vec3 to = wall == null ? intended : wall;
        double moved = from.distanceTo(to);
        if (moved > 1e-5) {
            sweep(level, from, to);
            position = to;
            distance += moved;
            signal(level, AncientSpellFx.Phase.UPDATE, from, to);
        }
        if (wall != null || distance >= RANGE - 1e-5) {
            signal(level, AncientSpellFx.Phase.END, to, to);
            return false;
        }
        return true;
    }

    private void sweep(ServerLevel level, Vec3 from, Vec3 to) {
        List<Lane> lanes = new ArrayList<>(offsets.length);
        AABB searched = new AABB(from, to);
        for (int i = 0; i < offsets.length; ++i) {
            if (blocked[i]) continue;
            Vec3 start = from.add(offsets[i]);
            Vec3 end = to.add(offsets[i]);
            Vec3 hit = i == CENTER_LANE ? null : obstruction(level, start, end);
            if (hit != null) {
                blocked[i] = true;
                end = hit;
            }
            if (start.distanceToSqr(end) < 1e-10) continue;
            lanes.add(new Lane(start, end));
            searched = searched.minmax(new AABB(start, end));
        }
        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, searched.inflate(HIT_PADDING),
                target -> !struck.contains(target.getUUID()) && AncientTargeting.hostile(owner, target));
        targets.sort(Comparator.comparingDouble((LivingEntity target) -> target.position().subtract(from).dot(direction))
                .thenComparingInt(LivingEntity::getId));
        for (LivingEntity target : targets) {
            AABB body = target.getBoundingBox();
            if (!intersects(level, lanes, body)) continue;
            if (struck.add(target.getUUID())) {
                target.hurt(ReworkDamageTypes.source(level, owner, AncientSpell.COMBAT_STANCE.ink()), damage);
            }
        }
    }

    private boolean intersects(ServerLevel level, List<Lane> lanes, AABB body) {
        AABB padded = body.inflate(HIT_PADDING);
        for (Lane lane : lanes) {
            if (body.contains(lane.from) || body.clip(lane.from, lane.to).isPresent()) return true;
            Vec3 near = padded.contains(lane.from) ? lane.from : padded.clip(lane.from, lane.to).orElse(null);
            if (near == null) continue;
            Vec3 contact = new Vec3(clamp(near.x, body.minX, body.maxX), clamp(near.y, body.minY, body.maxY),
                    clamp(near.z, body.minZ, body.maxZ));
            // Sampling tolerance cannot turn a near miss beside a pane into a hit behind it.
            if (obstruction(level, near, contact) == null) return true;
        }
        return false;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(value, max));
    }

    /** Like the wand aim trace, but null denotes open travel and a missing chunk stops the flight. */
    private Vec3 obstruction(ServerLevel level, Vec3 from, Vec3 to) {
        var context = new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner);
        return BlockGetter.traverseBlocks(from, to, context, (clip, pos) -> {
            var chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                    SectionPos.blockToSectionCoord(pos.getZ()));
            if (chunk == null) return new AABB(pos).contains(from) ? from : new AABB(pos).clip(from, to).orElse(from);
            if (level.isOutsideBuildHeight(pos)) return null;
            var state = chunk.getBlockState(pos);
            var hit = level.clipWithInteractionOverride(from, to, pos, clip.getBlockShape(state, level, pos), state);
            if (hit == null) return null;
            return hit.isInside() ? from : hit.getLocation();
        }, clip -> null);
    }

    private void signal(ServerLevel level, AncientSpellFx.Phase phase, Vec3 from, Vec3 to) {
        new AncientSpellFx(AncientSpell.COMBAT_STANCE, phase, id, level.getGameTime(), owner.getId(), hand,
                from, to, -1, 0f, 0f, flags).send(level);
    }

    private record Lane(Vec3 from, Vec3 to) {}
}
