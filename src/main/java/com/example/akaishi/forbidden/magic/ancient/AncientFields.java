package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.magic.rework.ReworkDamageTypes;
import com.example.akaishi.forbidden.magic.rework.ReworkServerSessions;
import com.example.akaishi.forbidden.magic.rework.ReworkServerSessions;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** Bounded spell-owned projectiles and fields. Only the server chooses impacts and pulses. */
@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class AncientFields {
    public enum Cue {
        BOLT, FIELD, FIELD_PULSE, FINISH, LIGHTNING, HEAL, THORNS, SPLINTER, RESCUE,
        ACTION, SOUL_RISE, SIGIL, SIGIL_SPENT, WALL_HIT;

        public static Cue from(int flags) {
            int index = flags >>> 16;
            return index < values().length ? values()[index] : null;
        }
    }

    private static boolean paintedBolt(AncientSpell spell, Vec3 destination, Field prison) {
        return switch (spell) {
            case HOMING_MISSILES, ICE_ARROW, DRAGON_BOMB, WITHER_BOMB -> true;
            // Only the delivery starts in the hand. Subsequent darts originate inside the prison.
            case SOUL_PRISON -> destination != null && prison == null;
            default -> false;
        };
    }
    private static final int WORLD_LIMIT = 256;
    private static final int OWNER_LIMIT = 32;
    private static final Map<ServerLevel, List<Instance>> ACTIVE = new IdentityHashMap<>();
    private record SigilView(ServerLevel world, InteractionHand hand, int id, long expiry) { }
    private static final Map<ServerPlayer, SigilView> SIGILS = new IdentityHashMap<>();
    private static int sequence;
    private static boolean fieldDamage;

    static void clearServerState() {
        ACTIVE.clear();
        SIGILS.clear();
        fieldDamage = false;
    }

    static boolean isFieldDamage() { return fieldDamage; }

    static boolean sequencedHit(ServerPlayer caster, LivingEntity target, AncientSpell spell, float amount) {
        int original = target.invulnerableTime;
        var access = (com.example.akaishi.forbidden.mixin.AncientLivingDamageAccess) target;
        float last = access.forbiddenHex$lastHurt();
        target.invulnerableTime = Math.min(original, 10);
        try { return hit(caster, target, spell, amount); }
        finally {
            // Secondary packets cannot shorten, renew, or change comparison damage for external hits.
            access.forbiddenHex$lastHurt(last);
            target.invulnerableTime = original;
        }
    }

    private AncientFields() { }

    static int visualId() { return sequence = sequence == Integer.MAX_VALUE ? 1 : sequence + 1; }

    static boolean room(ServerPlayer owner, int count) {
        var list = ACTIVE.get(owner.serverLevel());
        return list == null || list.size() + count <= WORLD_LIMIT
                && list.stream().filter(entry -> entry.owner == owner).count() + count <= OWNER_LIMIT;
    }

    record GroundHit(Vec3 point, Direction face) { }

    static GroundHit groundHit(ServerPlayer caster, double range) {
        Vec3 eye = caster.getEyePosition();
        BlockHitResult hit = clip(caster.serverLevel(), caster, eye, eye.add(caster.getLookAngle().scale(range)));
        if (hit.getType() != HitResult.Type.BLOCK || !caster.serverLevel().hasChunkAt(hit.getBlockPos())) return null;
        return new GroundHit(hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getNormal()).scale(.08)),
                hit.getDirection());
    }

    static Vec3 ground(ServerPlayer caster, double range) {
        GroundHit hit = groundHit(caster, range);
        return hit == null ? null : hit.point();
    }

    static BlockHitResult clip(ServerLevel level, ServerPlayer caster, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
    }

    static boolean visible(ServerPlayer caster, Vec3 from, Vec3 to) {
        return caster.serverLevel().hasChunkAt(BlockPos.containing(to))
                && clip(caster.serverLevel(), caster, from, to).getType() == HitResult.Type.MISS;
    }

    static List<LivingEntity> targets(ServerPlayer caster, Vec3 from, double radius, int count,
                                      Predicate<LivingEntity> filter) {
        return caster.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(from, from).inflate(radius),
                        target -> target.isAlive() && target.getBoundingBox().getCenter().distanceToSqr(from) <= radius * radius
                                && filter.test(target))
                .stream().sorted(Comparator.<LivingEntity>comparingDouble(entity -> entity.distanceToSqr(from))
                        .thenComparingInt(LivingEntity::getId)).limit(count).toList();
    }

    static List<LivingEntity> enemies(ServerPlayer caster, Vec3 from, double radius, int count) {
        return targets(caster, from, radius, count, target -> AncientTargeting.hostile(caster, target)
                && visible(caster, from, target.getBoundingBox().getCenter()));
    }

    static boolean friendly(ServerPlayer caster, LivingEntity ally) {
        return ally == caster || ally.isAlliedTo(caster) || caster.isAlliedTo(ally)
                || ally instanceof net.minecraft.world.entity.OwnableEntity owned && caster.getUUID().equals(owned.getOwnerUUID());
    }

    static boolean boss(LivingEntity target) {
        return target instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon
                || target instanceof net.minecraft.world.entity.boss.wither.WitherBoss
                || target instanceof com.example.akaishi.forbidden.boss.agaitolos.AgaitolosEntity
                || target instanceof com.example.akaishi.forbidden.boss.chimera.ChimeraEntity
                || target.getType().is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE,
                        new net.minecraft.resources.ResourceLocation("forge", "bosses")));
    }

    static boolean hit(ServerPlayer caster, LivingEntity target, AncientSpell spell, float damage) {
        return AncientTargeting.hostile(caster, target) && caster.level() == target.level()
                && target.hurt(ReworkDamageTypes.source(caster.serverLevel(), caster, spell.ink()), damage);
    }

    static void slow(LivingEntity entity, int ticks, int strength) {
        entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, strength, false, false));
    }

    static void burst(ServerPlayer caster, AncientSpell spell, Vec3 from, Vec3 to, float size, int ticks,
                      AncientCastFx.Kind kind) {
        new AncientCastFx(kind, from, to, size, MagicInkTable.get(spell.ink()).rgb(), ticks).send(caster.serverLevel());
    }

    static void track(ServerLevel level, AncientSpell spell, int id, Vec3 from, Vec3 to, float size, int ticks,
                      AncientCastFx.Kind kind) {
        new AncientCastFx(kind, from, to, size, MagicInkTable.get(spell.ink()).rgb(), ticks, id).send(level);
    }

    static void action(ServerPlayer caster, AncientSpell spell, InteractionHand hand, Cue cue,
                       Vec3 from, Vec3 to, int target, float size, int variant) {
        var level = caster.serverLevel();
        if (from.distanceToSqr(to) <= 128d * 128)
            new AncientSpellFx(spell, AncientSpellFx.Phase.PULSE, AncientSpellFx.nextInstance(), level.getGameTime(),
                    caster.getId(), hand, from, to, target, size, 0, cue.ordinal() << 16 | variant).send(level);
    }

    static void showSigil(ServerPlayer caster, InteractionHand hand) {
        var active = AncientCastRuntime.activeSigil(caster);
        if (active == null) return;
        var view = new SigilView(caster.serverLevel(), hand, AncientSpellFx.nextInstance(), active.expiry());
        var old = SIGILS.put(caster, view);
        if (old != null && old.world() == caster.level()) sigilPacket(caster, old, old.hand(), Cue.SIGIL, AncientSpellFx.Phase.STOP);
        sigilPacket(caster, view, hand, Cue.SIGIL, AncientSpellFx.Phase.BEGIN);
    }

    static void spendSigil(ServerPlayer caster, InteractionHand hand) {
        var view = SIGILS.remove(caster);
        if (view == null || view.world() != caster.level()) {
            view = new SigilView(caster.serverLevel(), hand, AncientSpellFx.nextInstance(), 0);
        }
        sigilPacket(caster, view, hand, Cue.SIGIL_SPENT, AncientSpellFx.Phase.PULSE);
    }

    private static void sigilPacket(ServerPlayer caster, SigilView view, InteractionHand hand,
                                    Cue cue, AncientSpellFx.Phase phase) {
        if (caster.level() != view.world()) return;
        Vec3 at = caster.getEyePosition();
        float seconds = Math.max(0, Math.min(8, (view.expiry() - ReworkServerSessions.clock(caster)) / 20f));
        new AncientSpellFx(AncientSpell.SAVING_SIGIL, phase, view.id(), view.world().getGameTime(), caster.getId(),
                hand, at, at, caster.getId(), .14f, seconds, cue.ordinal() << 16).send(view.world());
    }

    private static void tickSigils(ServerLevel level) {
        SIGILS.entrySet().removeIf(entry -> {
            var caster = entry.getKey();
            var view = entry.getValue();
            if (view.world() != level) return false;
            boolean present = caster.level() == level && caster.isAlive() && !caster.hasDisconnected();
            if (present && AncientCastRuntime.activeSigil(caster) != null) {
                if (level.getGameTime() % 10 == 0) sigilPacket(caster, view, view.hand(), Cue.SIGIL, AncientSpellFx.Phase.UPDATE);
                return false;
            }
            sigilPacket(caster, view, view.hand(), Cue.SIGIL,
                    present && ReworkServerSessions.clock(caster) >= view.expiry() ? AncientSpellFx.Phase.END : AncientSpellFx.Phase.STOP);
            return true;
        });
    }

    static void stop(ServerLevel level, int id, Vec3 at) {
        new AncientCastFx(AncientCastFx.Kind.STOP, at, at, 1, 0, 1, id).send(level);
    }

    private static void add(ServerPlayer caster, Instance entry) {
        ACTIVE.computeIfAbsent(caster.serverLevel(), key -> new ArrayList<>()).add(entry);
    }

    static void place(ServerPlayer caster, AncientSpell spell, Vec3 point, LivingEntity target, float power) {
        var existing = ACTIVE.get(caster.serverLevel());
        if (spell == AncientSpell.FROST_TRAP && existing != null) existing.removeIf(entry -> {
            if (!(entry instanceof Field) || entry.spell != spell || entry.owner != caster) return false;
            entry.finish(caster.serverLevel());
            return true;
        });
        var field = new Field(caster, spell, point, target, power);
        add(caster, field);
        field.show(caster);
    }

    static void placeMeteor(ServerPlayer caster, GroundHit hit, float power, InteractionHand hand) {
        var meteor = new Field(caster, AncientSpell.METEOR, hit.point(), null, power, hand, hit.face());
        add(caster, meteor);
        meteor.show(caster);
    }

    static void launch(ServerPlayer caster, AncientSpell spell, float power, Vec3 ground) {
        launch(caster, spell, power, ground, InteractionHand.MAIN_HAND);
    }

    static void launch(ServerPlayer caster, AncientSpell spell, float power, Vec3 ground, InteractionHand hand) {
        Vec3 eye = caster.getEyePosition(), look = caster.getLookAngle();
        if (ground != null) {
            var bolt = new Bolt(caster, spell, eye, ground.subtract(eye).normalize(), null, ground, power);
            bolt.hand = hand;
            add(caster, bolt);
            if (bolt.missileId != 0) bolt.signal(caster.serverLevel(), AncientSpellFx.Phase.BEGIN, eye, eye.add(bolt.direction), -1);
        } else if (spell == AncientSpell.HOMING_MISSILES) {
            Vec3 side = look.cross(new Vec3(0, 1, 0)).normalize();
            var aim = AncientTargeting.aimed(caster, 16);
            for (int lane = -1; lane <= 1; lane++) {
                Vec3 dir = look.add(side.scale(lane * .23)).normalize();
                var bolt = new Bolt(caster, spell, eye.add(side.scale(lane * .33)), dir, aim, null, power);
                bolt.hand = hand;
                add(caster, bolt);
                bolt.signal(caster.serverLevel(), AncientSpellFx.Phase.BEGIN, bolt.position, bolt.position.add(dir), -1);
            }
        } else {
            var bolt = new Bolt(caster, spell, eye, look, null, null, power);
            bolt.hand = hand;
            add(caster, bolt);
            if (bolt.missileId != 0) bolt.signal(caster.serverLevel(), AncientSpellFx.Phase.BEGIN, eye, eye.add(look), -1);
        }
    }

    static void reflect(ServerPlayer caster, AncientSpell spell, Vec3 at, Vec3 direction, float amount) {
        var bolt = new Bolt(caster, spell, at.add(direction.scale(.1)), direction, null, null, 1);
        bolt.reflected = true;
        bolt.damage = amount;
        add(caster, bolt);
        if (bolt.missileId != 0)
            bolt.signal(caster.serverLevel(), AncientSpellFx.Phase.BEGIN, bolt.position, bolt.position.add(direction), -1);
    }

    static void rescue(ServerPlayer caster, LivingEntity ally, Vec3 destination, float power, InteractionHand hand) {
        add(caster, new Instance(caster, AncientSpell.RESCUE_HAND, destination, power, hand) {
            boolean lifted;
            @Override boolean step(ServerPlayer owner) {
                if (++age > 20 || !ally.isAlive() || !friendly(owner, ally) || ally.level() != owner.level()
                        || !visible(owner, ally.getEyePosition(), destination.add(0, .6, 0))) return false;
                Vec3 delta = destination.subtract(ally.position());
                if (delta.lengthSqr() < .16) {
                    AncientSpellAudio.at(owner.serverLevel(), ally.position(), "rescue_hand_arrive");
                    return false;
                }
                emit(owner.serverLevel(), Cue.RESCUE, false, AncientSpellFx.Phase.UPDATE, owner.getEyePosition(), ally.getEyePosition(), ally.getId(), .06f, 0);
                Vec3 step = delta.normalize().scale(Math.min(1.2, delta.length()));
                Vec3 before = ally.position();
                ally.move(net.minecraft.world.entity.MoverType.SELF, step);
                if (!lifted && ally.position().distanceToSqr(before) > 1e-6) {
                    lifted = true;
                    AncientSpellAudio.at(owner.serverLevel(), before, "rescue_hand_lift");
                }
                ally.fallDistance = 0;
                ally.setDeltaMovement(Vec3.ZERO);
                ally.hurtMarked = true;
                if (ally instanceof ServerPlayer player) player.connection.teleport(ally.getX(), ally.getY(), ally.getZ(), ally.getYRot(), ally.getXRot());
                if (ally.position().distanceToSqr(destination) < .16) {
                    AncientSpellAudio.at(owner.serverLevel(), ally.position(), "rescue_hand_arrive");
                    return false;
                }
                return true;
            }
        });
    }

    static void startSplinter(ServerPlayer caster, LivingEntity target, float power, InteractionHand hand) {
        add(caster, new Instance(caster, AncientSpell.SHIELD_SPLINTER, target.position(), power, hand) {
            @Override boolean step(ServerPlayer owner) {
                if (!AncientTargeting.hostile(owner, target) || owner.distanceToSqr(target) > 64
                        || !visible(owner, owner.getEyePosition(), target.getEyePosition())) {
                    AncientCastRuntime.endCooldown(owner, spell);
                    return false;
                }
                if (age++ % 4 == 0) {
                    boolean shield = target.isBlocking();
                    if (age == 1) hit(owner, target, spell, 6 * power);
                    else sequencedHit(owner, target, spell, 6 * power);
                    emit(owner.serverLevel(), Cue.SPLINTER, true, AncientSpellFx.Phase.PULSE, owner.getEyePosition(),
                            target.getBoundingBox().getCenter(), target.getId(), (age - 1) / 4, shield ? 1 : 0);
                }
                if (age >= 9) AncientCastRuntime.endCooldown(owner, spell);
                return age < 9;
            }
        });
    }

    static int purge(ServerPlayer caster, Vec3 at, double radius, boolean execute) {
        int count = 0;
        var entries = ACTIVE.get(caster.serverLevel());
        if (entries != null) for (var entry : List.copyOf(entries)) {
            if (!(entry instanceof Field) || entry.spell != AncientSpell.DRAGON_BOMB
                    || entry.position.distanceToSqr(at) > radius * radius) continue;
            count++;
            if (execute) {
                entries.remove(entry);
                entry.finish(caster.serverLevel());
            }
        }
        for (var cloud : caster.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.AreaEffectCloud.class,
                new AABB(at, at).inflate(radius), candidate -> candidate.distanceToSqr(at) <= radius * radius
                        && candidate.getParticle() == net.minecraft.core.particles.ParticleTypes.DRAGON_BREATH)) {
            count++;
            if (execute) cloud.discard();
        }
        return count;
    }

    static float sanctuaryReduction(LivingEntity ally) {
        if (!(ally.level() instanceof ServerLevel level)) return 0;
        var entries = ACTIVE.get(level);
        if (entries == null) return 0;
        float reduction = 0;
        for (Instance entry : entries) if (entry.spell == AncientSpell.SANCTUARY && ally.distanceToSqr(entry.position) <= 16) {
            var caster = entry.owner;
            if (caster != null && caster.level() == level && friendly(caster, ally) && visible(caster, entry.position, ally.getEyePosition()))
                reduction = Math.max(reduction, Math.min(.60f, .30f + .20f * Math.max(0, entry.power - 1)));
        }
        return reduction;
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        tickSigils(level);
        var list = ACTIVE.get(level);
        if (list == null) return;
        for (var entry : List.copyOf(list)) {
            if (!list.contains(entry)) continue;
            var caster = entry.owner;
            if (caster.level() != level || !caster.isAlive() || caster.hasDisconnected() || !entry.step(caster)) {
                if (entry instanceof Bolt bolt && bolt.missileId != 0) {
                    if (!bolt.terminal) bolt.signal(level, bolt.age > 40 ? AncientSpellFx.Phase.FAIL : AncientSpellFx.Phase.STOP,
                            bolt.position, bolt.position, -1);
                } else entry.finish(level);
                if (entry instanceof Field field) field.stopMarks(level);
                list.remove(entry);
            }
        }
        if (list.isEmpty()) ACTIVE.remove(level);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            ACTIVE.remove(level);
            SIGILS.values().removeIf(view -> view.world() == level);
        }
    }

    private abstract static class Instance {
        final ServerPlayer owner;
        final AncientSpell spell;
        final float power;
        final int id = visualId();
        Vec3 position;
        int age;
        int fxId;
        final InteractionHand castHand;

        void emit(ServerLevel level, Cue cue, boolean separate, AncientSpellFx.Phase phase, Vec3 from, Vec3 to,
                  int target, float size, float parameter) {
            if (from.distanceToSqr(to) > 128d * 128) return;
            if (!separate && fxId == 0) fxId = AncientSpellFx.nextInstance();
            new AncientSpellFx(spell, phase, separate ? AncientSpellFx.nextInstance() : fxId, level.getGameTime(),
                    owner.getId(), castHand, from, to, target, size, parameter, cue.ordinal() << 16 | age).send(level);
        }

        void finish(ServerLevel level) {
            if (fxId != 0) emit(level, Cue.FIELD, false, AncientSpellFx.Phase.STOP, position, position, -1, 0, 0);
            else if (spell != AncientSpell.SHIELD_SPLINTER) stop(level, id, position);
        }

        Instance(ServerPlayer caster, AncientSpell spell, Vec3 at, float power) {
            this(caster, spell, at, power, InteractionHand.MAIN_HAND);
        }

        Instance(ServerPlayer caster, AncientSpell spell, Vec3 at, float power, InteractionHand hand) {
            owner = caster;
            castHand = hand;
            this.spell = spell;
            this.power = power;
            this.position = at;
        }
        abstract boolean step(ServerPlayer caster);
    }

    private record Impact(LivingEntity target, Vec3 position, double travel) { }

    private static final class Bolt extends Instance {
        InteractionHand hand = InteractionHand.MAIN_HAND;
        boolean terminal;

        void signal(ServerLevel level, AncientSpellFx.Phase phase, Vec3 from, Vec3 to, int targetId) {
            new AncientSpellFx(spell, phase, missileId, level.getGameTime(), owner.getId(), hand,
                    from, to, targetId, age, 0, reflected ? 1 : 0).send(level);
        }

        void impact(ServerLevel level, AncientSpellFx.Phase phase, Vec3 point, Vec3 normal, int targetId) {
            terminal = true;
            signal(level, phase, point, point.add(normal), targetId);
        }

        private Vec3 entryNormal(AABB box, Vec3 point) {
            for (Direction face : Direction.values()) {
                Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());
                if (normal.dot(direction) >= 0) continue;
                Direction.Axis axis = face.getAxis();
                double plane = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? box.max(axis) : box.min(axis);
                if (Math.abs(point.get(axis) - plane) < 1e-6) return normal;
            }
            return direction.scale(-1);
        }
        Vec3 direction;
        final int missileId;
        final UUID target;
        final Vec3 destination;
        final Field prison;
        float damage;
        boolean reflected;

        Bolt(ServerPlayer caster, AncientSpell spell, Vec3 at, Vec3 direction, LivingEntity target, Vec3 destination, float power) {
            this(caster, spell, at, direction, target, destination, power, null);
        }

        Bolt(ServerPlayer caster, AncientSpell spell, Vec3 at, Vec3 direction, LivingEntity target, Vec3 destination,
             float power, Field prison) {
            super(caster, spell, at, power);
            this.direction = direction;
            this.missileId = paintedBolt(spell, destination, prison) ? AncientSpellFx.nextInstance() : 0;
            this.target = target == null ? null : target.getUUID();
            this.destination = destination;
            this.prison = prison;
            this.damage = (spell == AncientSpell.HOMING_MISSILES ? 2 : spell == AncientSpell.ICE_ARROW ? 6 : 4) * power;
        }

        @Override boolean step(ServerPlayer caster) {
            if (++age > 40 || prison != null && prison.age >= prison.duration) return false;
            var level = caster.serverLevel();
            if (!reflected && target != null && level.getEntity(target) instanceof LivingEntity enemy && AncientTargeting.hostile(caster, enemy)) {
                Vec3 desired = enemy.getBoundingBox().getCenter().subtract(position).normalize();
                direction = direction.scale(.48).add(desired.scale(.52)).normalize();
            }
            double speed = spell == AncientSpell.ICE_ARROW ? 1.2 : .85;
            Vec3 next = position.add(direction.scale(speed));
            if (destination != null && position.distanceToSqr(destination) <= speed * speed) next = destination;
            if (!level.hasChunkAt(BlockPos.containing(next))) return false;
            var collision = clip(level, caster, position, next);
            Vec3 end = collision.getLocation();
            Vec3 start = position;
            if (destination == null) {
                // Limit shield crossings to the first entity impact. A shield behind that entity cannot intercept this bolt.
                Impact first = null;
                for (var entity : level.getEntitiesOfClass(LivingEntity.class, new AABB(start, end).inflate(.27),
                        candidate -> AncientTargeting.hostile(caster, candidate)
                                && (prison == null || candidate.getBoundingBox().getCenter().distanceToSqr(prison.position) <= 16))) {
                    var box = entity.getBoundingBox().inflate(.14);
                    Vec3 at = box.contains(start) ? start : box.clip(start, end).orElse(null);
                    if (at == null) continue;
                    double travel = start.distanceToSqr(at);
                    if (first == null || travel < first.travel()
                            || travel == first.travel() && entity.getId() < first.target().getId()) first = new Impact(entity, at, travel);
                }
                Vec3 impact = first == null ? end : first.position();
                damage = AncientScreens.intercept(caster, spell, start, impact, damage, reflected, prison == null);
                if (damage <= 0) return false;
                if (first != null) {
                    LivingEntity struck = first.target();
                    Vec3 normal = missileId != 0 ? entryNormal(struck.getBoundingBox().inflate(.14), first.position()) : null;
                    boolean hurt = spell == AncientSpell.HOMING_MISSILES ? sequencedHit(caster, struck, spell, damage) : hit(caster, struck, spell, damage);
                    if (hurt && !reflected && spell == AncientSpell.ICE_ARROW) AncientStatuses.slow(struck, .20, 60);
                    if (prison != null && hurt) {
                        AncientStatuses.slow(struck, .40, 30);
                        if (!boss(struck) && struck instanceof net.minecraft.world.entity.monster.Enemy) prison.marked.computeIfAbsent(struck.getUUID(), unused -> visualId());
                    }
                    if (missileId != 0) {
                        impact(level, hurt ? AncientSpellFx.Phase.HIT : AncientSpellFx.Phase.RESIST,
                                first.position(), normal, struck.getId());
                    } else burst(caster, spell, start, struck.getBoundingBox().getCenter(), .4f, 8, AncientCastFx.Kind.TRACE);
                    return false;
                }
            }
            position = end;
            if (destination != null && (collision.getType() == HitResult.Type.BLOCK || position.distanceToSqr(destination) < .0001)) {
                if (missileId != 0) impact(level, AncientSpellFx.Phase.HIT, position,
                        collision.getType() == HitResult.Type.BLOCK ? Vec3.atLowerCornerOf(collision.getDirection().getNormal()) : direction.scale(-1), -1);
                if (collision.getType() == HitResult.Type.BLOCK) position = position.subtract(direction.scale(.08));
                place(caster, spell, position, null, power);
                return false;
            }
            if (collision.getType() == HitResult.Type.BLOCK) {
                AncientTerrain.hitWall(level, collision.getBlockPos(), collision.getLocation(), collision.getDirection(), damage);
                if (missileId != 0)
                    impact(level, AncientSpellFx.Phase.HIT, position, Vec3.atLowerCornerOf(collision.getDirection().getNormal()), -1);
                return false;
            }
            if (missileId != 0) signal(level, AncientSpellFx.Phase.UPDATE, start, end, -1);
            else if ((age & 1) == 1) track(level, spell, id, start, end.add(direction.scale(.7)), .25f, 5, AncientCastFx.Kind.PROJECTILE);
            return true;
        }
    }

    private static final class Field extends Instance {
        final UUID target;
        final Vec3 heading;
        final Vec3 meteorStart;
        final Direction meteorFace;
        final double radius;
        final int warning;
        final int duration;
        final Map<UUID, Integer> marked = new LinkedHashMap<>();
        Field(ServerPlayer caster, AncientSpell spell, Vec3 at, LivingEntity target, float power) {
            this(caster, spell, at, target, power, InteractionHand.MAIN_HAND, Direction.UP);
        }

        Field(ServerPlayer caster, AncientSpell spell, Vec3 at, LivingEntity target, float power,
              InteractionHand hand, Direction meteorFace) {
            super(caster, spell, at, power, hand);
            this.target = target == null ? null : target.getUUID();
            this.meteorFace = meteorFace;
            Vec3 look = caster.getLookAngle();
            heading = new Vec3(look.x, 0, look.z).normalize();
            Vec3 away = at.subtract(caster.position()).multiply(1, 0, 1).normalize();
            Vec3 run = (away.lengthSqr() > 0 ? away : heading).scale(6);
            // Keep the approach on the open side of the confirmed plane.
            meteorStart = switch (meteorFace) {
                case UP -> at.add(run).add(0, 24, 0);
                case DOWN -> at.add(run).add(0, -7, 0);
                default -> at.add(Vec3.atLowerCornerOf(meteorFace.getNormal()).scale(6)).add(0, 20, 0);
            };
            radius = switch (spell) {
                case FROST_TRAP -> 1.5;
                case DRAGON_BOMB, WITHER_BOMB, HEALING_FIELD -> 3;
                case METEOR, GRAVITY_WELL, THUNDERCLOUD -> 5;
                default -> 4;
            };
            warning = switch (spell) { case CORE_ERUPTION -> 20; case METEOR -> 40; default -> 0; };
            duration = warning + switch (spell) {
                case CORE_ERUPTION -> 0;
                case HEALING_FIELD -> 80;
                case METEOR -> 81;
                case FROST_TRAP -> 400;
                case THUNDERCLOUD, SOUL_PRISON -> 160;
                case MAGMA_RIFT -> 100;
                case DRAGON_BOMB -> 102;
                case WITHER_BOMB -> 122;
                default -> 120;
            };
        }

        void show(ServerPlayer caster) {
            if (spell == AncientSpell.SOUL_PRISON) {
                track(caster.serverLevel(), spell, id, position, position, (float) radius, 23, AncientCastFx.Kind.PRISON);
                if (age == 0) AncientSpellAudio.at(caster.serverLevel(), position, "soul_prison_lock");
                return;
            }
            Vec3 end = switch (spell) {
                case METEOR -> meteorStart;
                case MAGMA_RIFT -> position.add(heading.scale(12));
                default -> position;
            };
            emit(caster.serverLevel(), Cue.FIELD, false, age == 0 ? AncientSpellFx.Phase.BEGIN : AncientSpellFx.Phase.UPDATE,
                    position, end, visualSurface(), (float) radius, warning);
        }

        void pulseFx(ServerPlayer caster) {
            // A returning meteor shock or advancing wither seam changes the existing field in place.
            boolean separate = spell != AncientSpell.METEOR && spell != AncientSpell.WITHER_BOMB;
            emit(caster.serverLevel(), Cue.FIELD_PULSE, separate, AncientSpellFx.Phase.PULSE, position,
                    spell == AncientSpell.MAGMA_RIFT ? position.add(heading.scale(12)) : position,
                    visualSurface(), (float) radius, warning);
        }

        private int visualSurface() {
            return spell == AncientSpell.METEOR ? AncientSpellFx.meteorSurface(meteorFace) : -1;
        }

        @Override void finish(ServerLevel level) {
            if (spell == AncientSpell.METEOR && age >= duration)
                emit(level, Cue.FIELD, false, AncientSpellFx.Phase.END, position, position, -1, 0, 0);
            else super.finish(level);
            if (spell == AncientSpell.SANCTUARY || spell == AncientSpell.FROST_TRAP && !triggered)
                emit(level, Cue.FINISH, true, AncientSpellFx.Phase.PULSE, position, position, -1, (float) radius, 0);
        }

        boolean triggered;

        @Override boolean step(ServerPlayer caster) {
            age++;
            if (spell == AncientSpell.SANCTUARY && (caster.distanceToSqr(position) > 1 || !visible(caster, position, caster.getEyePosition()))) {
                AncientCastRuntime.endCooldown(caster, spell);
                return false;
            }
            if (spell == AncientSpell.ARCANE_STORM && target != null
                    && caster.serverLevel().getEntity(target) instanceof LivingEntity focus && focus.isAlive()) {
                Vec3 vector = focus.position().add(0, .15, 0).subtract(position);
                Vec3 next = position.add(vector.normalize().scale(Math.min(.15, vector.length())));
                if (visible(caster, position, next)) position = next;
            }
            if (age % (spell == AncientSpell.ARCANE_STORM ? 3 : 20) == 0
                    && age < (spell == AncientSpell.METEOR ? warning : duration)) show(caster);
            if (spell == AncientSpell.SOUL_PRISON) {
                var world = caster.serverLevel();
                var entries = marked.entrySet().iterator();
                while (entries.hasNext()) {
                    var entry = entries.next();
                    if (!(world.getEntity(entry.getKey()) instanceof LivingEntity victim) || !victim.isAlive()
                            || !AncientTargeting.hostile(caster, victim) || boss(victim)) {
                        stop(world, entry.getValue(), position);
                        entries.remove();
                        continue;
                    }
                    float remaining = victim.getHealth() / victim.getMaxHealth();
                    if (remaining > .15f) {
                        if (age % 3 == 0) {
                            Vec3 above = victim.position().add(0, victim.getBbHeight() + .38, 0);
                            track(world, spell, entry.getValue(), above, above, Math.min(1, remaining), 6, AncientCastFx.Kind.EXECUTION_MARK);
                        }
                        continue;
                    }
                    // Death transition is separate from damage and intentionally skips absorption, shields and totems.
                    victim.setHealth(0);
                    victim.die(ReworkDamageTypes.source(world, caster, spell.ink()));
                    if (!((com.example.akaishi.forbidden.mixin.AncientLivingDamageAccess) victim).forbiddenHex$dead()) victim.discard();
                    stop(world, entry.getValue(), victim.position());
                    Vec3 soul = victim.getEyePosition();
                    AncientSpellAudio.at(world, soul, "soul_prison_execution");
                    if (soul.distanceToSqr(position) <= 128d * 128)
                        burst(caster, spell, soul, position, .28f, 13, AncientCastFx.Kind.LINK);
                    else burst(caster, spell, victim.position(), victim.position(), .9f, 13, AncientCastFx.Kind.WARD);
                    entries.remove();
                }
            }
            if (spell == AncientSpell.FROST_TRAP) {
                var caught = enemies(caster, position, radius, 12);
                if (caught.isEmpty()) return age < duration;
                for (var victim : caught) {
                    hit(caster, victim, spell, 8 * power);
                    if (victim.isAlive() && !boss(victim)) AncientStatuses.slow(victim, 1, 40);
                }
                triggered = true;
                pulseFx(caster);
                return false;
            }
            if (spell == AncientSpell.GRAVITY_WELL && age < duration && age % 3 == 0) {
                for (var victim : enemies(caster, position, radius, 24)) if (!boss(victim)) {
                    Vec3 toward = position.subtract(victim.position());
                    Vec3 shift = new Vec3(toward.x, 0, toward.z).normalize().scale(Math.min(.28, toward.horizontalDistance()));
                    victim.push(shift.x, 0, shift.z);
                    victim.hurtMarked = true;
                }
            }
            if (age >= Math.max(1, warning) && (age == warning || (warning == 0 ? (age - 1) % 20 == 0 : (age - warning) % 20 == 0) || age == duration)) pulse(caster);
            if (age >= duration && spell == AncientSpell.SANCTUARY) AncientCastRuntime.endCooldown(caster, spell);
            return age < duration;
        }

        void stopMarks(ServerLevel level) {
            for (int mark : marked.values()) stop(level, mark, position);
            marked.clear();
        }

        void pulse(ServerPlayer caster) {
            var spell = this.spell;
            if (spell == AncientSpell.SANCTUARY || spell == AncientSpell.GRAVITY_WELL && age != duration) return;
            if (age == duration && spell != AncientSpell.GRAVITY_WELL && spell != AncientSpell.CORE_ERUPTION) return;
            if (spell == AncientSpell.HEALING_FIELD) {
                emit(caster.serverLevel(), Cue.FIELD_PULSE, false, AncientSpellFx.Phase.PULSE,
                        position, position, -1, (float) radius, 0);
                for (var ally : targets(caster, position, radius, 24, entity -> friendly(caster, entity))) {
                    if (visible(caster, position, ally.getEyePosition()) && AncientStatuses.claimHealPulse(ally)) {
                        float before = ally.getHealth();
                        ally.heal(2 * power);
                        float gained = ally.getHealth() - before;
                        if (gained > 0) emit(caster.serverLevel(), Cue.HEAL, true, AncientSpellFx.Phase.PULSE,
                                ally.position(), ally.getBoundingBox().getCenter(), ally.getId(), Math.min(64, gained), 0);
                    }
                }
                return;
            }
            if (spell == AncientSpell.MAGMA_RIFT) {
                pulseFx(caster);
                Vec3 mid = position.add(heading.scale(6));
                for (var victim : targets(caster, mid, 6.3, 32, entity -> AncientTargeting.hostile(caster, entity))) {
                    Vec3 off = victim.getBoundingBox().getCenter().subtract(position);
                    double forward = off.dot(heading);
                    if (forward >= 0 && forward <= 12 && Math.abs(-heading.z * off.x + heading.x * off.z) <= 1
                            && Math.abs(off.y) <= 2 && visible(caster, position, victim.getEyePosition())) hit(caster, victim, spell, 5 * power);
                }
                return;
            }
            var victims = enemies(caster, position, radius, spell == AncientSpell.THUNDERCLOUD ? 1 : spell == AncientSpell.SOUL_PRISON ? 3 : 24);
            if (spell == AncientSpell.SOUL_PRISON) {
                boolean launched = false;
                for (var enemy : victims) if (room(caster, 1)) {
                    Vec3 start = position.add(0, .45, 0);
                    Vec3 aim = enemy.getBoundingBox().getCenter().subtract(start).normalize();
                    add(caster, new Bolt(caster, spell, start, aim, enemy, null, power, this));
                    launched = true;
                }
                if (launched) AncientSpellAudio.at(caster.serverLevel(), position, "soul_prison_dart");
                return;
            }
            float damage = switch (spell) {
                case DRAGON_BOMB -> age == 1 ? 12 : 2;
                case WITHER_BOMB -> age == 1 ? 14 : 2;
                case CORE_ERUPTION -> 22;
                case METEOR -> age == warning ? 40 : 4;
                case THUNDERCLOUD, ARCANE_STORM -> 6;
                case GRAVITY_WELL -> 28;
                case TORMENT -> 4;
                default -> 0;
            };
            boolean previous = fieldDamage;
            fieldDamage = true;
            try {
                for (var enemy : victims) {
                    if (hit(caster, enemy, spell, damage * power) && spell == AncientSpell.TORMENT) {
                        AncientStatuses.slow(enemy, .30, 24);
                        Vec3 chest = enemy.getBoundingBox().getCenter();
                        emit(caster.serverLevel(), Cue.THORNS, true, AncientSpellFx.Phase.PULSE, chest, chest, enemy.getId(), .4f, 0);
                    }
                    if (spell == AncientSpell.THUNDERCLOUD) emit(caster.serverLevel(), Cue.LIGHTNING, true,
                            AncientSpellFx.Phase.PULSE, position.add(0, 5, 0), enemy.getEyePosition(), enemy.getId(), .45f, 0);
                }
            } finally { fieldDamage = previous; }
            if (spell != AncientSpell.THUNDERCLOUD && spell != AncientSpell.TORMENT) pulseFx(caster);
        }
    }
}
