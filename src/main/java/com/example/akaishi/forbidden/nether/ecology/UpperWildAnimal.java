package com.example.akaishi.forbidden.nether.ecology;

import com.example.akaishi.forbidden.nether.survival.UpperFarmContent.CropKind;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import java.util.Comparator;
import java.util.EnumSet;

/** Keeps each species' hunting or flight behavior, while using vanilla age, love, and birth persistence. */
abstract class UpperWildAnimal extends Animal {
    private final CropKind diet;
    private boolean foragingPepper;

    protected UpperWildAnimal(EntityType<? extends UpperWildAnimal> type, Level level, CropKind diet) {
        super(type, level);
        this.diet = diet;
        goalSelector.addGoal(1, new BreedGoal(this, 1.0));
        if (diet == CropKind.PEPPER) goalSelector.addGoal(2, new SeekPepper());
    }

    protected boolean occupiedWithBreeding() { return isInLove() || foragingPepper; }
    protected boolean safeToFeed() { return getTarget() == null; }

    @Override public boolean isFood(ItemStack stack) { return stack.is(diet.harvest()) && safeToFeed(); }

    @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob mate) {
        return getType().create(level) instanceof AgeableMob baby ? baby : null;
    }

    // Preserve the neutral walk preference these inhabitants used before becoming breedable.
    @Override public float getWalkTargetValue(BlockPos pos, LevelReader level) { return 0.0F; }

    private final class SeekPepper extends Goal {
        private ItemEntity meal;
        private int nextSearch, nextPath, timeout;
        SeekPepper() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() {
            if (tickCount < nextSearch || getAge() != 0 || isInLove() || !safeToFeed()) return false;
            nextSearch = tickCount + 24 + random.nextInt(16);
            meal = level().getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(6, 2, 6),
                    e -> e.isAlive() && isFood(e.getItem()) && hasLineOfSight(e)).stream()
                    .min(Comparator.comparingDouble(UpperWildAnimal.this::distanceToSqr)).orElse(null);
            return meal != null;
        }

        @Override public void start() { foragingPepper = true; nextPath = 0; timeout = tickCount + 100; }
        @Override public boolean canContinueToUse() {
            return meal != null && meal.isAlive() && !isInLove() && getAge() == 0 && isFood(meal.getItem())
                    && distanceToSqr(meal) <= 64 && tickCount < timeout;
        }
        @Override public void tick() {
            getLookControl().setLookAt(meal);
            if (distanceToSqr(meal) <= 2.25 && hasLineOfSight(meal)) {
                var remaining = meal.getItem().copy();
                remaining.shrink(1);
                if (remaining.isEmpty()) meal.discard();
                else meal.setItem(remaining);
                setInLove(null);
            } else if (tickCount >= nextPath) {
                nextPath = tickCount + 12;
                getNavigation().moveTo(meal, 1.0);
            }
        }
        @Override public void stop() { getNavigation().stop(); meal = null; foragingPepper = false; }
    }
}
