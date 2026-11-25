package com.example.akaishi.forbidden.boss.agaitolos;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

public final class AgaitolosMeleeAttackGoal extends Goal {
    private final AgaitolosEntity boss;
    private final double speed;
    private int nextPathTick;

    public AgaitolosMeleeAttackGoal(PathfinderMob mob, double speed, boolean followUnseen) {
        this.boss = (AgaitolosEntity) mob;
        this.speed = speed;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        LivingEntity target = boss.getTarget();
        return target != null && boss.canAttack(target) && !boss.isIntroPlaying() && !boss.isRespawning()
                && !boss.royalDuel().busy() && !boss.getVisualAction().startsWith("q_phase");
    }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void start() { nextPathTick = 0; }

    @Override
    public void tick() {
        LivingEntity target = boss.getTarget();
        if (target == null) return;
        boolean visible = boss.hasLineOfSight(target);
        double distance = AgaitolosRoyalDuel.horizontalSquared(boss.position(), target.position());
        if (visible && distance <= 2.65 * 2.65 && Math.abs(boss.getY() - target.getY()) <= 1.75) {
            boss.getNavigation().stop();
            boss.getMoveControl().setWantedPosition(boss.getX(), boss.getY(), boss.getZ(), 0);
            boss.setDeltaMovement(0, boss.getDeltaMovement().y, 0);
            nextPathTick = 0;
        } else if (--nextPathTick <= 0) {
            nextPathTick = 5;
            if (!boss.getNavigation().moveTo(target, speed) && visible)
                boss.getMoveControl().setWantedPosition(target.getX(), target.getY(), target.getZ(), speed);
        }
    }

    @Override
    public void stop() {
        boss.getNavigation().stop();
        boss.getMoveControl().setWantedPosition(boss.getX(), boss.getY(), boss.getZ(), 0);
    }
}
