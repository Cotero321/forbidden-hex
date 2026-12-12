package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

public final class LavaWhale extends PathfinderMob implements GeoEntity {
    private static final ResourceLocation SEA = new ResourceLocation("forbidden_hex", "ember/lava");
    private static final RawAnimation SWIM = RawAnimation.begin().thenLoop("animation.lava_whale.swim");
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private int turn, breach, bite, cooldown, anger;
    private float heading;

    public LavaWhale(EntityType<? extends LavaWhale> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 80).add(Attributes.ATTACK_DAMAGE, 9)
                .add(Attributes.MOVEMENT_SPEED, .14).add(Attributes.KNOCKBACK_RESISTANCE, .85);
    }

    public static void placements(SpawnPlacementRegisterEvent event) {
        event.register(AkaishiForbiddenEntities.LAVA_WHALE.get(), SpawnPlacements.Type.IN_LAVA,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (type, world, reason, p, random) -> {
                    if (!(world instanceof ServerLevel level) || level.dimension() != EmberGate.EMBER
                            || p.getY() < -169 || p.getY() > -159 || !level.hasChunksAt(p.offset(-2,-1,-2), p.offset(2,2,2))
                            || !level.getBiome(p).is(SEA) || !pool(level, p)) return false;
                    AABB box = type.getDimensions().makeBoundingBox(p.getX()+.5, p.getY(), p.getZ()+.5);
                    return level.getWorldBorder().isWithinBounds(box) && level.noCollision(box)
                            && level.getEntitiesOfClass(LavaWhale.class, box.inflate(40,16,40), LavaWhale::isAlive).isEmpty();
                }, SpawnPlacementRegisterEvent.Operation.REPLACE);
    }

    private static boolean pool(Level level, BlockPos p) {
        for (BlockPos cell : BlockPos.betweenClosed(p.offset(-1,-1,-1), p.offset(1,0,1)))
            if (!level.getFluidState(cell).is(FluidTags.LAVA)) return false;
        return true;
    }

    @Override public boolean checkSpawnObstruction(LevelReader level) { return level.isUnobstructed(this); }
    @Override public boolean canBreatheUnderwater() { return true; }
    @Override public boolean causeFallDamage(float distance, float scale, DamageSource source) { return false; }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (!super.hurt(source, amount)) return false;
        if (!level().isClientSide && source.getEntity() instanceof LivingEntity attacker && canAttack(attacker)) {
            setTarget(attacker);
            anger = 200;
            bite = 0;
        }
        return true;
    }

    private boolean clear(AABB box) {
        return level().hasChunksAt(BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))
                && level().getWorldBorder().isWithinBounds(box) && level().noCollision(this, box);
    }

    private boolean canBreach(Vec3 step) {
        Vec3 end = step.scale(32);
        return clear(getBoundingBox().expandTowards(end).expandTowards(0, 6, 0).inflate(.7, 0, .7))
                && pool(level(), BlockPos.containing(position().add(end)));
    }

    @Override public void travel(Vec3 input) {
        if (!isEffectiveAi()) {
            super.travel(input);
            return;
        }
        if (cooldown > 0) cooldown--;
        if (breach > 0) {
            // Discrete parabola returns to the starting height on tick 32.
            Vec3 step = Vec3.directionFromRotation(0, getYRot()).scale(.16)
                    .add(0, (2 * breach - 33) / 64.0, 0);
            if (clear(getBoundingBox().expandTowards(step))) {
                breach--;
                swimStep(step);
                return;
            }
            breach = 0;
        }
        if (!isInLava()) {
            super.travel(input);
            return;
        }

        LivingEntity foe = getTarget();
        if (foe != null && (--anger <= 0 || !foe.isAlive() || foe.level() != level()
                || !canAttack(foe) || distanceToSqr(foe) > 256)) {
            setTarget(null);
            foe = null;
            bite = 0;
        }
        if (foe != null) {
            heading = (float)Math.toDegrees(Math.atan2(getZ()-foe.getZ(), getX()-foe.getX())) + 90;
        } else if (--turn <= 0) {
            turn = 50 + random.nextInt(90);
            heading = getYRot() + random.nextFloat() * 100 - 50;
        }
        setYRot(Mth.approachDegrees(getYRot(), heading, 6));
        Vec3 forward = Vec3.directionFromRotation(0, getYRot());
        if (foe != null) {
            boolean close = distanceToSqr(foe) < 10 && hasLineOfSight(foe)
                    && forward.dot(foe.position().subtract(position()).normalize()) > .45;
            if (bite > 0) {
                if (--bite == 0 && close) doHurtTarget(foe);
            } else if (close && cooldown == 0) {
                triggerAnim("body", "snap");
                bite = 9;
                cooldown = 40;
            }
        }
        boolean submerged = level().getFluidState(blockPosition().above()).is(FluidTags.LAVA);
        Vec3 step = forward.scale(foe == null ? .09 : .16);
        if (!submerged && foe == null && cooldown == 0 && random.nextInt(1200) == 0 && canBreach(forward.scale(.16))) {
            triggerAnim("body", "breach");
            breach = 32;
            cooldown = 400;
        }
        AABB route = getBoundingBox().expandTowards(forward.scale(1.5));
        if (!clear(route) || !pool(level(), BlockPos.containing(position().add(forward.scale(1.5))))) {
            if (turn > 40 || turn <= 0) {
                heading = getYRot() + 125;
                turn = 35;
            }
            step = Vec3.ZERO;
        }
        swimStep(step.add(0, submerged ? .09 : (.12 - (getY() - getBlockY())) * .16, 0));
    }

    private void swimStep(Vec3 step) {
        setYBodyRot(getYRot());
        setYHeadRot(getYRot());
        setDeltaMovement(step);
        move(MoverType.SELF, step);
        resetFallDistance();
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "body", 2, state -> state.setAndContinue(SWIM))
                .triggerableAnim("breach", RawAnimation.begin().thenPlay("animation.lava_whale.breach"))
                .triggerableAnim("snap", RawAnimation.begin().thenPlay("animation.lava_whale.snap")));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
