package com.example.akaishi.forbidden.boss.agaitolos;

import com.example.akaishi.forbidden.sound.AkaishiForbiddenSounds;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public final class AgaitolosRoyalDuel {
    enum Art {
        SWEEP("q_sweep", true, 18, 40, 7), CHOP("q_chop", true, 22, 50, 11),
        THRUST("q_thrust", true, 14, 34, 6), HOOK("q_hook", false, 16, 36, 6),
        CHAIN("q_chain", false, 20, 40, 0), ORB("q_orb", false, 18, 40, 0),
        SHIFT("q_shift", false, 16, 32, 0);
        final String clip;
        final boolean ground;
        final int impact;
        final int duration;
        final float damage;
        Art(String clip, boolean ground, int impact, int duration, float damage) {
            this.clip = clip; this.ground = ground; this.impact = impact; this.duration = duration; this.damage = damage;
        }
    }

    /** Shared with the renderer: the mark clears when the server resolves this strike. */
    public static int strikeTick(String clip) {
        return switch (clip) {
            case "q_sweep" -> Art.SWEEP.impact;
            case "q_chop" -> Art.CHOP.impact;
            case "q_thrust" -> Art.THRUST.impact;
            case "q_hook" -> Art.HOOK.impact;
            default -> -1;
        };
    }

    private Art active, pending, following, previous;
    private UUID victim;
    private Vec3 origin = Vec3.ZERO, direction = Vec3.ZERO, landing;
    private boolean resolved, finale, openingFinale, showedSweep, showedHook, showedChain, showedDouble, recovering;
    private int farTicks, attacksInPhase, lastPhase, attackLength, waitingTicks;
    private long began, nextAction, nextShift, nextFinale, nextDouble, staggerUntil, retryChainAfter;

    public boolean busy() { return active != null || recovering; }

    public void reset(AgaitolosEntity boss) {
        if (active != null) boss.cancelVisualAction(active.clip);
        if (recovering) boss.cancelVisualAction("q_stagger");
        active = pending = following = previous = null;
        victim = null;
        landing = null;
        resolved = finale = openingFinale = recovering = false;
        farTicks = waitingTicks = 0;
        staggerUntil = 0;
        AgaitolosRoyalSigns.clear(boss);
        stop(boss);
    }

    public void stagger(AgaitolosEntity boss, int ticks) {
        if (!(boss.level() instanceof ServerLevel) || !boss.isAlive() || boss.isIntroPlaying()
                || boss.isRespawning() || boss.getVisualAction().startsWith("q_phase")) return;
        reset(boss);
        int length = Math.max(1, ticks);
        staggerUntil = boss.level().getGameTime() + length;
        recovering = true;
        nextAction = staggerUntil + 2;
        boss.startVisualAction("q_stagger", length);
    }

    public static double horizontalSquared(Vec3 first, Vec3 second) {
        double dx = first.x - second.x, dz = first.z - second.z;
        return dx * dx + dz * dz;
    }

    public static boolean canReach(AgaitolosEntity boss, LivingEntity target) {
        return target != null && target.isAlive() && target.level() == boss.level() && boss.canAttack(target)
                && horizontalSquared(boss.position(), target.position()) <= AgaitolosRoyalDuelShape.MAX_REACH * AgaitolosRoyalDuelShape.MAX_REACH
                && Math.abs(target.getY() - boss.getY()) <= 1.75 && boss.hasLineOfSight(target);
    }

    public void tick(AgaitolosEntity boss) {
        if (!(boss.level() instanceof ServerLevel)) return;
        long now = boss.level().getGameTime();
        int phase = boss.getPhase().combatOrdinal();
        if (lastPhase != phase) {
            reset(boss);
            lastPhase = phase;
            attacksInPhase = 0;
            nextAction = now + 2;
        }
        if (boss.isIntroPlaying() || boss.isRespawning() || !boss.isAlive() || boss.getVisualAction().startsWith("q_phase")) {
            if (busy() || pending != null || victim != null) reset(boss);
            return;
        }
        if (recovering) {
            if (now < staggerUntil) { stop(boss); return; }
            recovering = false;
        }
        LivingEntity target = boss.getTarget();
        if (target == null || !target.isAlive() || target.level() != boss.level() || !boss.canAttack(target)) {
            if (victim != null || active != null || pending != null) reset(boss);
            return;
        }
        if (victim != null && !victim.equals(target.getUUID())) {
            reset(boss);
            nextAction = now + 4;
            return;
        }
        victim = target.getUUID();
        if (active != null) { advance(boss, target, now); return; }
        if (now < nextAction || boss.isPerformingAction()) return;
        double range = horizontalSquared(boss.position(), target.position());
        if (range > 36 && boss.hasLineOfSight(target)) farTicks = Math.min(40, farTicks + 1);
        else farTicks = 0;
        if (!canReach(boss, target)) {
            pending = following = null;
            waitingTicks = 0;
            finale = openingFinale = false;
            if (farTicks == 40 && now >= nextShift) {
                AgaitolosPerchMachine.request(boss, false);
                if (AgaitolosPerchMachine.ready(boss, false)) {
                    Vec3 candidate = selectArrival(boss, target);
                    if (candidate != null) { landing = candidate; begin(boss, target, Art.SHIFT, now); }
                    else nextShift = now + 12;
                }
            }
            return;
        }
        if (pending == null) plan(boss, target, phase, now);
        if (pending == null) return;
        if (AgaitolosRoyalSigns.active(boss)) return;
        AgaitolosPerchMachine.request(boss, pending.ground);
        if (!AgaitolosPerchMachine.ready(boss, pending.ground)) {
            if (++waitingTicks >= 55) fallback(boss, now);
            return;
        }
        if (pending == Art.HOOK && range > AgaitolosRoyalDuelShape.HOOK_OUTER * AgaitolosRoyalDuelShape.HOOK_OUTER) {
            // Close the last fraction of a block before showing the hook; once shown, its origin is fixed.
            displace(boss, planar(target.position().subtract(boss.position())).scale(.105));
            if (++waitingTicks >= 55) fallback(boss, now);
            return;
        }
        begin(boss, target, pending, now);
    }

    private void fallback(AgaitolosEntity boss, long now) {
        following = null;
        finale = openingFinale = false;
        pending = AgaitolosPerchMachine.ready(boss, true) ? Art.CHOP
                : AgaitolosPerchMachine.ready(boss, false) && boss.getPhase().combatOrdinal() >= 2 ? Art.ORB : null;
        waitingTicks = 0;
        nextAction = now + 4;
    }

    private void plan(AgaitolosEntity boss, LivingEntity target, int phase, long now) {
        if (!showedSweep && phase == 1) { pending = Art.SWEEP; return; }
        if (!showedHook && phase == 1) { pending = Art.HOOK; return; }
        if (!showedChain && phase == 2 && now >= retryChainAfter) { pending = Art.CHAIN; return; }
        if (phase >= 3 && (!showedDouble || now >= nextDouble && attacksInPhase % 3 == 0)) {
            boolean reverse = showedDouble && boss.isTrialMode() && boss.getRandom().nextBoolean();
            pending = reverse ? Art.HOOK : Art.SWEEP;
            following = reverse ? Art.SWEEP : Art.HOOK;
            return;
        }
        if (phase >= 3 && now >= nextFinale && attacksInPhase >= 2) {
            pending = Art.CHAIN;
            following = boss.isTrialMode() && boss.getRandom().nextBoolean() ? Art.THRUST : Art.CHOP;
            finale = openingFinale = true;
            return;
        }
        double distance = Math.sqrt(horizontalSquared(boss.position(), target.position()));
        Vec3 toward = planar(target.position().subtract(boss.position()));
        boolean retreating = target.getDeltaMovement().dot(toward) > 0.025;
        Art[] pool = phase >= 2 ? new Art[]{Art.SWEEP, Art.CHOP, Art.THRUST, Art.HOOK, Art.CHAIN, Art.ORB}
                : new Art[]{Art.SWEEP, Art.CHOP, Art.HOOK};
        int best = -1;
        for (Art option : pool) {
            if (previous == option || option == Art.CHAIN && now < retryChainAfter) continue;
            int score = boss.getRandom().nextInt(10);
            if (option == Art.HOOK && distance <= 1.8) score += 5;
            if (option == Art.THRUST && retreating) score += 5;
            if (option == Art.CHOP && target.isBlocking()) score += 3;
            if (option == Art.SWEEP && distance >= 2.4) score += 2;
            if (score > best) { best = score; pending = option; }
        }
    }

    private void begin(AgaitolosEntity boss, LivingEntity target, Art art, long now) {
        waitingTicks = 0;
        Vec3 forward = planar(target.position().subtract(boss.position()));
        if (forward.lengthSqr() < .9) forward = planar(Vec3.directionFromRotation(0, boss.getYRot()));
        if (art == Art.SHIFT && !AgaitolosRoyalSigns.arrival(boss, landing, art.impact)) {
            landing = null;
            nextShift = now + 12;
            return;
        }
        if (art == Art.CHAIN && !AgaitolosRoyalSigns.chain(boss, forward, art.impact, boss.isTrialMode() && showedChain && !finale)) {
            // No safe escape lane: omit the chain and keep the full grounded finisher tell.
            retryChainAfter = now + 80;
            pending = finale ? following : null;
            following = null;
            nextAction = now + 4;
            return;
        }
        active = art;
        if (openingFinale) {
            nextFinale = now + 480;
            openingFinale = false;
        } else if (!finale && following != null) {
            showedDouble = true;
            nextDouble = now + 140;
        }
        pending = null;
        began = now;
        resolved = false;
        origin = boss.position();
        direction = forward;
        attackLength = Math.max(art.duration, finale && following == null ? art.impact + 36 : 0);
        stop(boss);
        face(boss);
        boss.startVisualAction(art.clip, attackLength);
        if (art.damage > 0) boss.setRoyalTelegraph(origin, direction);
        if (art == Art.SWEEP) {
            AgaitolosBattleSounds.play(boss, AkaishiForbiddenSounds.AGAITOLOS_SFX_SWEEP_WARN);
        } else if (art == Art.HOOK) {
            AgaitolosBattleSounds.play(boss, AkaishiForbiddenSounds.AGAITOLOS_SFX_HOOK_WARN);
        }
        showedChain |= art == Art.CHAIN;
        if (art == Art.SHIFT) {
            nextShift = now + 200;
            farTicks = 0;
        } else {
            showedSweep |= art == Art.SWEEP;
            showedHook |= art == Art.HOOK;
            attacksInPhase++;
        }
    }

    private void advance(AgaitolosEntity boss, LivingEntity target, long now) {
        long age = now - began;
        if (age < 0 || !AgaitolosPerchMachine.ready(boss, active.ground)) {
            reset(boss); nextAction = now + 6; return;
        }
        stop(boss);
        face(boss);
        if (active == Art.HOOK && age >= 2 && age <= 6) displace(boss, new Vec3(direction.z, 0, -direction.x).scale(.065));
        if (active == Art.THRUST && age >= 8 && age <= 12) displace(boss, direction.scale(.10));
        Art resolving = active;
        if (!resolved && age >= active.impact) {
            resolved = true;
            if (active == Art.SHIFT) {
                if (landing != null && safeArrival(boss, target, landing)) {
                    boss.teleportTo(landing.x, landing.y, landing.z);
                    if (boss.position().distanceToSqr(landing) < 1.0E-6D) {
                        AgaitolosBattleSounds.play(boss, AkaishiForbiddenSounds.AGAITOLOS_SFX_SHIFT_ARRIVE);
                    }
                }
            } else if (active == Art.ORB) {
                if (canReach(boss, target)) AgaitolosRoyalSigns.orb(boss, direction);
            } else if (active.damage > 0) {
                var sound = switch (active) {
                    case SWEEP -> AkaishiForbiddenSounds.AGAITOLOS_SFX_SWEEP_RELEASE;
                    case CHOP -> AkaishiForbiddenSounds.AGAITOLOS_SFX_CHOP_IMPACT;
                    case HOOK -> AkaishiForbiddenSounds.AGAITOLOS_SFX_HOOK_RELEASE;
                    case THRUST -> AkaishiForbiddenSounds.AGAITOLOS_SFX_HOOK_RELEASE;
                    default -> null;
                };
                if (sound != null) AgaitolosBattleSounds.play(boss, sound);
                strike(boss, target);
            }
        }
        if (active != resolving || age < attackLength) return;
        previous = active;
        active = null;
        landing = null;
        if (following != null && canReach(boss, target)) {
            pending = following;
            nextAction = now + 1;
        } else {
            pending = null;
            finale = false;
            nextAction = now + (boss.isTrialMode() ? 4 : 8);
        }
        following = null;
    }

    private void strike(AgaitolosEntity boss, LivingEntity target) {
        Art swing = active;
        AABB zone = new AABB(origin, origin).inflate(3, 2, 3);
        for (LivingEntity candidate : boss.level().getEntitiesOfClass(LivingEntity.class, zone,
                entity -> entity == target || entity instanceof net.minecraft.world.entity.player.Player)) {
            // Reflected damage (e.g. Thorns) can synchronously kill or phase the queen on the first hit.
            if (active != swing || !boss.isAlive()) break;
            if (!canReach(boss, candidate)) continue;
            Vec3 offset = candidate.position().subtract(origin);
            double along = offset.x * direction.x + offset.z * direction.z;
            double side = offset.x * direction.z - offset.z * direction.x;
            if (Math.abs(offset.y) <= 1.75 && AgaitolosRoyalDuelShape.contains(swing.clip, along, side))
                candidate.hurt(boss.damageSources().mobAttack(boss), swing.damage);
        }
    }

    private static void displace(AgaitolosEntity boss, Vec3 step) {
        Vec3 at = boss.position().add(step);
        double support = groundAt(boss, at, 1);
        double floor = groundAt(boss, boss.position(), 1);
        if (Double.isFinite(support) && Math.abs(floor - support) <= .15 && boss.level().noCollision(boss, boss.getBoundingBox().move(step)))
            boss.move(MoverType.SELF, step);
    }

    private void face(AgaitolosEntity boss) {
        float yaw = (float)Math.toDegrees(Math.atan2(-direction.x, direction.z));
        boss.setYRot(yaw); boss.setYHeadRot(yaw); boss.setYBodyRot(yaw);
    }

    private static void stop(AgaitolosEntity boss) {
        boss.getNavigation().stop();
        boss.getMoveControl().setWantedPosition(boss.getX(), boss.getY(), boss.getZ(), 0);
        boss.setDeltaMovement(0, boss.getDeltaMovement().y, 0);
    }

    private static Vec3 planar(Vec3 vec) { return new Vec3(vec.x, 0, vec.z).normalize(); }

    private static Vec3 selectArrival(AgaitolosEntity boss, LivingEntity target) {
        Vec3 front = planar(Vec3.directionFromRotation(0, target.getYRot()));
        double sign = boss.getRandom().nextBoolean() ? 1 : -1;
        for (double angle : new double[]{48 * sign, -48 * sign, 24 * sign, -24 * sign, 0}) {
            Vec3 horizontal = target.position().add(front.yRot((float)Math.toRadians(angle)).scale(3.75));
            double floor = groundAt(boss, horizontal, 2);
            if (!Double.isFinite(floor) || Math.abs(floor - target.getY()) > 1.0) continue;
            Vec3 candidate = new Vec3(horizontal.x, floor + .9, horizontal.z);
            if (safeArrival(boss, target, candidate)) return candidate;
        }
        return null;
    }

    private static boolean safeArrival(AgaitolosEntity boss, LivingEntity viewer, Vec3 at) {
        double range = horizontalSquared(at, viewer.position());
        if (range < 3.5 * 3.5 || range > 24 * 24) return false;
        AABB box = boss.getBoundingBox().move(at.subtract(boss.position()));
        AABB rayArea = box.minmax(viewer.getBoundingBox()).inflate(1);
        if (!boss.level().hasChunksAt(BlockPos.containing(rayArea.minX, rayArea.minY, rayArea.minZ),
                BlockPos.containing(rayArea.maxX, rayArea.maxY, rayArea.maxZ))) return false;
        if (!boss.level().getWorldBorder().isWithinBounds(box) || !boss.level().noCollision(boss, box)
                || boss.level().containsAnyLiquid(box) || !boss.isWithinRestriction(BlockPos.containing(at))) return false;
        double support = groundAt(boss, at, 1);
        if (!Double.isFinite(support) || Math.abs(support + .9 - at.y) > .15
                || !boss.level().getEntitiesOfClass(LivingEntity.class, box, entity -> entity != boss && entity.isAlive()).isEmpty()) return false;
        // An advertised slot can become unsafe if another player steps into it.
        boolean nearPlayer = !boss.level().getEntitiesOfClass(net.minecraft.world.entity.player.Player.class,
                box.inflate(2.5, 0.8, 2.5), player -> player != viewer && player.isAlive() && !player.isSpectator()
                        && horizontalSquared(at, player.position()) < 2.5 * 2.5).isEmpty();
        if (nearPlayer) return false;
        return boss.level().clip(new ClipContext(viewer.getEyePosition(), at.add(0,.65,0), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, viewer)).getType() == HitResult.Type.MISS;
    }

    private static double groundAt(AgaitolosEntity boss, Vec3 point, int height) {
        BlockPos center = BlockPos.containing(point);
        if (!boss.level().hasChunkAt(center)) return Double.NaN;
        for (int dy = height; dy >= -3; dy--) {
            BlockPos pos = center.offset(0, dy, 0);
            var state = boss.level().getBlockState(pos);
            if (!state.getFluidState().isEmpty()) return Double.NaN;
            var shape = state.getCollisionShape(boss.level(), pos);
            double x = point.x - pos.getX(), z = point.z - pos.getZ();
            double top = Double.NEGATIVE_INFINITY;
            for (AABB part : shape.toAabbs()) {
                if (x >= part.minX && x < part.maxX && z >= part.minZ && z < part.maxZ)
                    top = Math.max(top, part.maxY);
            }
            if (Double.isFinite(top)) return pos.getY() + top;
        }
        return Double.NaN;
    }
}
