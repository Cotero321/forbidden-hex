package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.entity.AkaishiForbiddenEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

final class ChimeraRitualOutcome {
    private static final Set<ServerLevel> SPAWNING = new HashSet<>();

    static void clearServerState() {
        SPAWNING.clear();
    }

    private ChimeraRitualOutcome() {
    }

    @Nullable
    static Component precheck(ServerLevel level, BlockPos core, @Nullable Player initiator) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return RitualRuntime.msg("chimera_peaceful");
        if (!(initiator instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()
                || player.hasDisconnected() || player.level() != level
                || !new AABB(core).inflate(RitualRuntime.RANGE_HORIZONTAL, RitualRuntime.RANGE_VERTICAL,
                        RitualRuntime.RANGE_HORIZONTAL).contains(player.position())) {
            return RitualRuntime.msg("chimera_initiator");
        }
        var type = AkaishiForbiddenEntities.CHIMERA.get();
        if (SPAWNING.contains(level) || !level.getEntities(type, Entity::isAlive).isEmpty()) {
            return RitualRuntime.msg("chimera_present");
        }
        BlockPos min = core.offset(-2, 1, -2);
        BlockPos max = core.offset(2, 6, 2);
        AABB air = new AABB(min, max.offset(1, 1, 1));
        BlockPos foundation = core.below();
        AABB body = type.getDimensions().makeBoundingBox(Vec3.atBottomCenterOf(core.above()));
        if (level.isOutsideBuildHeight(foundation) || level.isOutsideBuildHeight(max)
                || !level.getWorldBorder().isWithinBounds(air) || !level.hasChunksAt(min, max)
                || !level.getBlockState(foundation).isFaceSturdy(level, foundation, Direction.UP)
                || level.getBlockCollisions(null, air).iterator().hasNext() || level.containsAnyLiquid(air)
                || !level.noCollision(body)) {
            return RitualRuntime.msg("chimera_space");
        }
        return null;
    }

    @Nullable
    static Component spawn(ServerLevel level, BlockPos core, @Nullable Player initiator) {
        Component refusal = precheck(level, core, initiator);
        if (refusal != null) return refusal;
        SPAWNING.add(level);
        try {
            var boss = AkaishiForbiddenEntities.CHIMERA.get().create(level);
            if (boss == null) return RitualRuntime.msg("chimera_denied");
            Vec3 spawn = Vec3.atBottomCenterOf(core.above());
            boss.moveTo(spawn.x, spawn.y, spawn.z, initiator.getYRot() + 180.0F, 0.0F);
            boss.finalizeSpawn(level, level.getCurrentDifficultyAt(core), MobSpawnType.MOB_SUMMONED, null, null);
            return level.addFreshEntity(boss) ? null : RitualRuntime.msg("chimera_denied");
        } finally {
            SPAWNING.remove(level);
        }
    }
}
