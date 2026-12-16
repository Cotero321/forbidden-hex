package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.brewing.BrewingWorldEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;

import java.util.ArrayList;
import java.util.List;

final class AncientActions {
    @FunctionalInterface interface Action { void apply(); }
    private AncientActions() { }

    static Action prepare(ServerPlayer caster, AncientSpell spell, float power, InteractionHand hand) {
        double p = Math.max(0, power - 1);
        double controlRange = Math.min(24, 12 * (1 + .5 * p));
        return switch (spell) {
            case HOMING_MISSILES, ICE_ARROW -> AncientFields.room(caster, spell == AncientSpell.HOMING_MISSILES ? 3 : 1)
                    ? () -> AncientFields.launch(caster, spell, power, null, hand) : null;
            case DRAGON_BOMB, WITHER_BOMB, SOUL_PRISON -> {
                Vec3 where = AncientFields.ground(caster, 16);
                yield where == null || !AncientFields.room(caster, 1) ? null : () -> AncientFields.launch(caster, spell, power, where, hand);
            }
            case METEOR -> {
                var hit = AncientFields.groundHit(caster, spell.aimedFieldRange());
                yield hit == null || !AncientFields.room(caster, 1) ? null
                        : () -> AncientFields.placeMeteor(caster, hit, power, hand);
            }
            case FROST_TRAP, CORE_ERUPTION, THUNDERCLOUD, MAGMA_RIFT, HEALING_FIELD, GRAVITY_WELL,
                    SANCTUARY, TORMENT, ARCANE_STORM -> {
                var aim = spell == AncientSpell.ARCANE_STORM ? AncientTargeting.aimed(caster, spell.aimedTargetRange()) : null;
                Vec3 where = switch (spell) {
                    case SANCTUARY, MAGMA_RIFT -> caster.position().add(0, .12, 0);
                    case ARCANE_STORM -> aim == null ? null : aim.position().add(0, .12, 0);
                    default -> AncientFields.ground(caster, spell.aimedFieldRange());
                };
                yield where == null || !AncientFields.room(caster, 1) ? null : () -> AncientFields.place(caster, spell, where, aim, power);
            }
            case ORBITING_WARD, ECHO_SCOUT, WALL_CRAWL, GOLDEN_STASIS, UNDEAD_BANE, ARTHROPOD_BANE,
                    TEMPORARY_ENCHANT, COUNTER_SIGIL -> () -> {
                AncientStatuses.apply(caster, spell, caster, power);
                if (spell != AncientSpell.ORBITING_WARD && spell != AncientSpell.GOLDEN_STASIS)
                    burst(caster, spell, caster.position(), caster.position(), 1.15f, AncientCastFx.Kind.WARD);
            };
            case STUPEFY, SILENCE, DISARM, SOUL_ANCHOR, TRACKING_MARK, DEATH_MARK, KILLING_CURSE -> {
                double range = switch (spell) {
                    case KILLING_CURSE -> 20;
                    case TRACKING_MARK, DEATH_MARK -> spell.aimedTargetRange();
                    case SOUL_ANCHOR -> 16;
                    default -> controlRange;
                };
                var target = AncientTargeting.aimed(caster, range);
                if (target == null || ((spell == AncientSpell.STUPEFY || spell == AncientSpell.SILENCE || spell == AncientSpell.DISARM || spell == AncientSpell.SOUL_ANCHOR)
                        && AncientFields.boss(target)) || spell == AncientSpell.STUPEFY && !(target instanceof Mob)
                        || spell == AncientSpell.KILLING_CURSE && target instanceof Player) yield null;
                yield () -> {
                    if (!AncientTargeting.hostile(caster, target)) return;
                    if (spell == AncientSpell.KILLING_CURSE) {
                        boolean hurt = AncientFields.hit(caster, target, spell, (AncientFields.boss(target) ? 60 : 1000) * power);
                        Vec3 chest = target.getBoundingBox().getCenter();
                        action(caster, spell, hand, caster.getEyePosition(), chest, .12f, hurt ? 1 : 0);
                        if (hurt && !target.isAlive()) AncientFields.action(caster, spell, hand, AncientFields.Cue.SOUL_RISE,
                                chest, chest, target.getId(), .2f, 0);
                        return;
                    }
                    AncientStatuses.apply(caster, spell, target, power);
                    if (spell == AncientSpell.STUPEFY)
                        action(caster, spell, hand, caster.getEyePosition(), target.getBoundingBox().getCenter(), .05f, 0);
                };
            }
            case SONIC_BOOM -> {
                var beam = AncientTargeting.beam(caster, 16, .5);
                yield () -> {
                    if (beam.target() != null) AncientFields.hit(caster, beam.target(), spell, 10 * power);
                    action(caster, spell, hand, beam.from(), beam.to(), 1, 0);
                    if (beam.wallPoint() != null && beam.wallFace() != null) {
                        Vec3 normal = Vec3.atLowerCornerOf(beam.wallFace().getNormal());
                        AncientFields.action(caster, spell, hand, AncientFields.Cue.WALL_HIT, beam.wallPoint(),
                                beam.wallPoint().add(normal), -1, .6f, 0);
                    }
                };
            }
            case SHIELD_SPLINTER -> {
                LivingEntity first = AncientTargeting.aimed(caster, spell.aimedTargetRange());
                yield first == null || !AncientFields.room(caster, 1) ? null : () -> AncientFields.startSplinter(caster, first, power, hand);
            }
            case CHAIN_LIGHTNING -> {
                LivingEntity first = AncientTargeting.aimed(caster, spell.aimedTargetRange());
                yield first == null ? null : () -> chainLightning(caster, first, power, hand);
            }
            case SELF_BURST -> {
                float life = .30f * caster.getMaxHealth();
                yield caster.getHealth() <= life ? null : () -> {
                    if (caster.getHealth() <= life) return;
                    caster.setHealth(caster.getHealth() - life);
                    Vec3 center = caster.position().add(0, .65, 0);
                    AncientFields.enemies(caster, center, 5, 32).forEach(enemy -> AncientFields.hit(caster, enemy, spell, 24 * power));
                    action(caster, spell, hand, caster.position(), caster.position(), 5, 0);
                };
            }
            case HEALING_BANE, SOUL_CHAIN, PURGE_FIELD -> {
                var point = AncientFields.ground(caster, spell == AncientSpell.PURGE_FIELD ? 12 : 16);
                if (point == null) yield null;
                double radius = spell == AncientSpell.PURGE_FIELD ? Math.min(5, 3 * (1 + .5 * p)) : spell == AncientSpell.SOUL_CHAIN ? 6 : 4;
                if (spell == AncientSpell.PURGE_FIELD) {
                    yield AncientFields.purge(caster, point, radius, false) == 0 ? null : () -> {
                        AncientFields.purge(caster, point, radius, true);
                        action(caster, spell, hand, point, point, (float) radius, 0);
                    };
                }
                var enemies = AncientFields.enemies(caster, point, radius,
                        spell == AncientSpell.SOUL_CHAIN ? Math.min(5, 3 + (int)Math.floor(p / .5)) : 24);
                if (spell == AncientSpell.SOUL_CHAIN && enemies.size() < 2 || enemies.isEmpty()) yield null;
                yield () -> {
                    if (spell == AncientSpell.SOUL_CHAIN) AncientStatuses.link(caster, enemies, power);
                    else for (var enemy : enemies) if (AncientFields.hit(caster, enemy, spell, 8 * power))
                        AncientStatuses.apply(caster, spell, enemy, power);
                    if (spell == AncientSpell.HEALING_BANE) action(caster, spell, hand, point, point, (float) radius, 0);
                };
            }
            case FLOATING_LIGHT -> () -> AncientTerrain.floatingLight(caster, power);
            case TREASURE_SIGHT -> AncientTreasure.room(caster) ? () -> AncientTreasure.start(caster, power) : null;
            case WIND_SCREEN, MIRROR_WARD -> () -> AncientScreens.start(caster, spell, power);
            case VEX_SUMMON -> AncientMinions.canSummon(caster) ? () -> AncientMinions.summon(caster, power) : null;
            case IMPERIUS -> {
                var victim = AncientTargeting.aimed(caster, 16);
                yield victim instanceof Mob mob && AncientMinions.controllable(mob) && mob.getMaxHealth() <= 40 * power
                        ? () -> AncientMinions.control(caster, spell, mob, power, 160, hand) : null;
            }
            case FRENZY_WAVE -> {
                double length = Math.min(30, 18 * (1 + .5 * p));
                Vec3 start = caster.getEyePosition(), axis = caster.getLookAngle().normalize();
                Vec3 end = AncientFields.clip(caster.serverLevel(), caster, start, start.add(axis.scale(length))).getLocation();
                Vec3 side = axis.cross(Math.abs(axis.y) > .97 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
                Vec3 up = axis.cross(side);
                var targets = caster.serverLevel().getEntitiesOfClass(Mob.class, new AABB(start, end).inflate(3), mob -> {
                    Vec3 offset = mob.getBoundingBox().getCenter().subtract(start);
                    double along = offset.dot(axis);
                    return AncientMinions.controllable(mob) && AncientTargeting.hostile(caster, mob)
                            && along >= 0 && along <= end.distanceTo(start) && Math.abs(offset.dot(side)) <= 2
                            && Math.abs(offset.dot(up)) <= 2 && AncientFields.visible(caster, start, mob.getEyePosition());
                }).stream().limit(24).toList();
                yield () -> {
                    targets.forEach(mob -> AncientMinions.control(caster, spell, mob, power, 80));
                    action(caster, spell, hand, start, end, 4, 0);
                };
            }
            case SAVING_SIGIL -> () -> {
                AncientCastRuntime.savingSigil(caster, power);
                AncientFields.showSigil(caster, hand);
            };
            case RESCUE_HAND -> rescue(caster, controlRange, power, hand);
            case BLINK -> blink(caster, Math.min(16, 8 * (1 + .5 * p)));
            case SWAP -> swap(caster, Math.min(20, 10 * (1 + .5 * p)));
            case KINDLE -> kindle(caster, power, hand);
            default -> null;
        };
    }

    private static void chainLightning(ServerPlayer caster, LivingEntity first, float power, InteractionHand hand) {
        var used = new ArrayList<LivingEntity>();
        LivingEntity enemy = first;
        Vec3 previous = caster.getEyePosition();
        for (int i = 0; i < 4 && enemy != null; i++) {
            used.add(enemy);
            Vec3 at = enemy.getBoundingBox().getCenter();
            AncientFields.hit(caster, enemy, AncientSpell.CHAIN_LIGHTNING, (8 - i * 2) * power);
            action(caster, AncientSpell.CHAIN_LIGHTNING, hand, previous, at, .12f, i);
            previous = at;
            enemy = AncientFields.targets(caster, at, 5, 1, other -> !used.contains(other)
                    && AncientTargeting.hostile(caster, other) && AncientFields.visible(caster, at, other.getEyePosition())).stream().findFirst().orElse(null);
        }
    }

    private static Action kindle(ServerPlayer caster, float power, InteractionHand hand) {
        LivingEntity enemy = AncientTargeting.aimed(caster, 12);
        if (enemy != null) return () -> {
            AncientFields.hit(caster, enemy, AncientSpell.KINDLE, 4 * power);
            action(caster, AncientSpell.KINDLE, hand, caster.getEyePosition(), enemy.getBoundingBox().getCenter(), .04f, 0);
        };
        var level = caster.serverLevel();
        var at = AncientFields.clip(level, caster, caster.getEyePosition(), caster.getEyePosition().add(caster.getLookAngle().scale(12)));
        if (at.getType() != HitResult.Type.BLOCK) return null;
        BlockPos pos = at.getBlockPos();
        BlockState current = level.getBlockState(pos);
        if (!allowed(caster, pos, at.getDirection()) || !(CampfireBlock.canLight(current) || CandleBlock.canLight(current) || CandleCakeBlock.canLight(current))) return null;
        return () -> {
            if (level.getBlockState(pos) != current || !allowed(caster, pos, at.getDirection())) return;
            BlockSnapshot snapshot = BlockSnapshot.create(level.dimension(), level, pos);
            if (level.setBlockAndUpdate(pos, current.setValue(BlockStateProperties.LIT, true))) {
                if (ForgeEventFactory.onBlockPlace(caster, snapshot, at.getDirection())) snapshot.restore(true, false);
                // ACTION variant 1 is a confirmed block ignition. Variant 0 is just creature contact.
                else action(caster, AncientSpell.KINDLE, hand, caster.getEyePosition(), at.getLocation(), .04f, 1);
            }
        };
    }

    private static boolean allowed(ServerPlayer caster, BlockPos pos, Direction side) {
        return BrewingWorldEffects.available(caster.serverLevel(), pos) && caster.mayBuild() && caster.serverLevel().mayInteract(caster, pos)
                && caster.mayUseItemAt(pos, side, caster.getMainHandItem());
    }

    private static Action rescue(ServerPlayer caster, double range, float power, InteractionHand hand) {
        Vec3 from = caster.getEyePosition();
        Vec3 toward = AncientFields.clip(caster.serverLevel(), caster, from, from.add(caster.getLookAngle().scale(range))).getLocation();
        var ally = caster.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(from, toward).inflate(1),
                        target -> target != caster && target.isAlive() && AncientFields.friendly(caster, target)
                                && (!(target instanceof Player) || target.isShiftKeyDown()))
                .stream().filter(target -> target.getBoundingBox().inflate(.18).clip(from, toward).isPresent())
                .min(java.util.Comparator.comparingDouble(caster::distanceToSqr)).orElse(null);
        if (ally == null || !AncientFields.room(caster, 1)) return null;
        Vec3 horizontal = ally.position().subtract(caster.position()).multiply(1, 0, 1).normalize();
        for (double step : new double[]{1.4, 2, 2.5, -1.4}) {
            Vec3 landing = caster.position().add(horizontal.scale(step));
            if (fits(ally, landing, null) && !caster.serverLevel().getBlockState(BlockPos.containing(landing).below()).getCollisionShape(
                    caster.serverLevel(), BlockPos.containing(landing).below()).isEmpty())
                return () -> AncientFields.rescue(caster, ally, landing, power, hand);
        }
        return null;
    }

    private static Action blink(ServerPlayer player, double length) {
        if (AncientStatuses.anchored(player)) return null;
        Vec3 start = player.position(), direction = player.getLookAngle();
        Vec3 end = start;
        for (double s = .25; s <= length; s += .25) {
            Vec3 proposed = start.add(direction.scale(s));
            if (!fits(player, proposed, null)) break;
            end = proposed;
        }
        if (end.distanceToSqr(start) < .25) return null;
        Vec3 destination = end;
        return () -> {
            if (!fits(player, destination, null) || AncientStatuses.anchored(player)) return;
            player.connection.teleport(destination.x, destination.y, destination.z, player.getYRot(), player.getXRot());
            player.fallDistance = 0;
            action(player, AncientSpell.BLINK, InteractionHand.MAIN_HAND, start, destination, 1, 0);
        };
    }

    private static Action swap(ServerPlayer caster, double length) {
        LivingEntity enemy = AncientTargeting.aimed(caster, length);
        if (!(enemy instanceof Mob) || AncientFields.boss(enemy) || AncientStatuses.anchored(caster) || AncientStatuses.anchored(enemy)) return null;
        Vec3 here = caster.position(), there = enemy.position();
        if (!fits(caster, there, enemy) || !fits(enemy, here, caster)) return null;
        return () -> {
            if (!AncientTargeting.hostile(caster, enemy) || AncientStatuses.anchored(enemy) || !fits(caster, there, enemy) || !fits(enemy, here, caster)) return;
            enemy.teleportTo(here.x, here.y, here.z);
            caster.connection.teleport(there.x, there.y, there.z, caster.getYRot(), caster.getXRot());
            action(caster, AncientSpell.SWAP, InteractionHand.MAIN_HAND, here, there, 1, 0);
        };
    }

    private static boolean fits(LivingEntity mover, Vec3 destination, LivingEntity ignored) {
        AABB box = mover.getBoundingBox().move(destination.subtract(mover.position()));
        var level = (net.minecraft.server.level.ServerLevel)mover.level();
        if (!level.hasChunkAt(BlockPos.containing(destination)) || !level.getWorldBorder().isWithinBounds(box)
                || destination.y < level.getMinBuildHeight() || box.maxY >= level.getMaxBuildHeight()) return false;
        if (level.getBlockCollisions(mover, box).iterator().hasNext() || level.containsAnyLiquid(box)) return false;
        return level.getEntities(mover, box, entity -> entity != ignored && entity.isAlive() && (entity.canBeCollidedWith() || entity instanceof LivingEntity)).isEmpty();
    }

    private static void burst(ServerPlayer caster, AncientSpell spell, Vec3 from, Vec3 to, float size, AncientCastFx.Kind kind) {
        AncientFields.burst(caster, spell, from, to, size, 12, kind);
    }

    private static void action(ServerPlayer caster, AncientSpell spell, InteractionHand hand, Vec3 from, Vec3 to, float size, int variant) {
        AncientFields.action(caster, spell, hand, AncientFields.Cue.ACTION, from, to, -1, size, variant);
    }
}
