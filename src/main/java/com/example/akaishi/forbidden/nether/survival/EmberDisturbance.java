package com.example.akaishi.forbidden.nether.survival;

import com.example.akaishi.forbidden.ember.EmberConstruction;
import com.example.akaishi.forbidden.ember.EmberMasonry;
import com.example.akaishi.forbidden.nether.ecology.EmberPredator;
import com.example.akaishi.forbidden.nether.ecology.EmberMothSpawns;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.groundcover.NetherGroundcover;
import com.example.akaishi.forbidden.nether.scrub.NetherScrub;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Locale;

/** One regional event per clear interval, with a 20 second warning and 70 seconds of activity. */
enum EmberDisturbance {
    ASHFALL, ERUPTION, TREMOR, STILLNESS, RED_MOON, LAVA_TIDE, HARBOR_TIDE;

    private static final ResourceLocation PEAKS = new ResourceLocation("forbidden_hex", "ember/peaks");
    private final String key = "event.forbidden_hex.ember." + name().toLowerCase(Locale.ROOT);

    @javax.annotation.Nullable
    static EmberDisturbance choose(ServerLevel level) {
        var candidates = EnumSet.noneOf(EmberDisturbance.class);
        var tides = EnumSet.noneOf(EmberDisturbance.class);
        boolean checkTides = level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
                && level.random.nextBoolean();
        for (var player : level.players()) {
            if (player.isSpectator() || !player.isAlive()) continue;
            var pos = player.blockPosition();
            if (checkTides) {
                if (!tides.contains(HARBOR_TIDE) && EmberTide.canStart(level, pos, false)) tides.add(HARBOR_TIDE);
                if (!tides.contains(LAVA_TIDE) && EmberTide.canStart(level, pos, true)) tides.add(LAVA_TIDE);
            }
            if (ASHFALL.reaches(level, pos)) {
                candidates.add(ASHFALL);
                candidates.add(STILLNESS);
                if (level.getBiome(pos).is(PEAKS)) candidates.add(ERUPTION);
            } else if (pos.getY() < 0) candidates.add(TREMOR);
        }
        // Count each eligible event once, regardless of player order or group size.
        if (!tides.isEmpty()) return pick(level, tides);
        if (candidates.isEmpty()) return null;
        // Reserve both the warning and the active interval before sunrise.
        if (candidates.contains(ASHFALL) && RED_MOON.available(level)
                && (!level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)
                    || Math.floorMod(level.getDayTime(), 24000L) <= 23000 - 90 * 20)
                && level.random.nextInt(3) == 0) return RED_MOON;
        return pick(level, candidates);
    }

    private static EmberDisturbance pick(ServerLevel level, EnumSet<EmberDisturbance> choices) {
        return choices.toArray(EmberDisturbance[]::new)[level.random.nextInt(choices.size())];
    }

    private boolean reaches(ServerLevel level, BlockPos pos) {
        if (this == LAVA_TIDE || this == HARBOR_TIDE) return EmberTide.inRange(level, pos, this == LAVA_TIDE);
        boolean outside = UpperWeather.exposed(level, pos);
        if (this == TREMOR) return !outside && pos.getY() < 0;
        return outside && (this != ERUPTION || level.getBiome(pos).is(PEAKS));
    }

    boolean available(ServerLevel level) {
        if (this == LAVA_TIDE || this == HARBOR_TIDE)
            return level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING);
        if (this != RED_MOON) return true;
        long time = Math.floorMod(level.getDayTime(), 24000L);
        return time >= 13000 && time < 23000
                && level.getDifficulty() != net.minecraft.world.Difficulty.PEACEFUL
                && level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING);
    }

    void finish(ServerLevel level) {
        for (var player : level.players())
            if (!player.isSpectator() && player.isAlive() && reaches(level, player.blockPosition()))
                player.displayClientMessage(Component.translatable(key + ".end"), true);
    }

    void tick(ServerLevel level, int seconds) {
        var visited = new HashSet<Long>();
        int moonBudget = 2;
        int mothBudget = 2;
        int tideBudget = 96;
        for (var player : level.players()) {
            if (player.isSpectator() || !player.isAlive()) continue;
            var pos = player.blockPosition();
            if (!reaches(level, pos)) continue;
            if (this == LAVA_TIDE || this == HARBOR_TIDE) {
                boolean molten = this == LAVA_TIDE;
                if (seconds % 10 == 0) player.displayClientMessage(Component.translatable(key
                        + (seconds > 70 ? ".warn" : seconds <= 10 ? ".return" : ".active")), true);
                if (seconds <= 70 && seconds > 10 && seconds % 5 == 0 && tideBudget > 0
                        && visited.add(player.chunkPosition().toLong()))
                    tideBudget -= EmberTide.ebb(level, pos, molten, Math.min(tideBudget, 48));
                continue;
            }
            if (seconds == 90 || seconds == 80 || seconds <= 70 && seconds % 10 == 0)
                player.displayClientMessage(Component.translatable(key + (seconds > 70 ? ".warn" : ".active")), true);
            if (seconds > 70) continue;
            if (this == ASHFALL && !player.isCreative() && !player.isShiftKeyDown())
                player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 35, 0, false, false));
            if (seconds % (this == ASHFALL ? 2 : 10) != 0) continue;
            // Overlapping player views share a single pulse per occupied chunk.
            if (this == TREMOR && (player.isCreative() || player.isShiftKeyDown()
                    || EmberConstruction.nearby(level, pos))) continue;
            if (this == RED_MOON && player.isCreative()) continue;
            if (!visited.add(player.chunkPosition().toLong())) continue;
            if (this == RED_MOON) {
                if (moonBudget > 0 && seconds % 30 == 0
                        && EmberPredator.spawnMoonHound(level, pos)) moonBudget--;
            } else if (this == TREMOR) {
                disturb(level, player);
            } else {
                boolean grow = level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING);
                boolean visit = this == STILLNESS && mothBudget > 0
                        && level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
                        && level.random.nextInt(6) == 0;
                if ((grow || visit) && deposit(level, pos, grow, visit)) mothBudget--;
            }
        }
    }

    private static void disturb(ServerLevel level, ServerPlayer player) {
        int remaining = 3;
        for (var mob : level.getEntitiesOfClass(Monster.class, player.getBoundingBox().inflate(20, 6, 20))) {
            if (!mob.isAlive() || mob.isNoAi() || mob.getTarget() != null || !mob.getNavigation().isDone()
                    || !mob.canAttack(player) || mob.isPassenger()) continue;
            if (mob.getNavigation().moveTo(player.getX(), player.getY(), player.getZ(), 1.0) && --remaining == 0) break;
        }
    }

    // Return true only when a moth was added. Existing flowers also work with griefing disabled.
    private boolean deposit(ServerLevel level, BlockPos center, boolean grow, boolean visit) {
        for (int attempt = 0; attempt < 8; attempt++) {
            var column = center.offset(level.random.nextInt(41)-20, 0, level.random.nextInt(41)-20);
            if (!level.hasChunkAt(column)) continue;
            var air = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, column);
            if (visit && EmberMothSpawns.visitStarFlower(level, air.below())) return true;
            if (!grow) continue;
            if (air.getY() > 248 || air.getY() < 1 || !level.getWorldBorder().isWithinBounds(air)
                    || !level.isEmptyBlock(air) || !level.getEntities(null, new AABB(air)).isEmpty()) continue;
            if (EmberConstruction.nearby(level, air)) continue;
            var floor = level.getBlockState(air.below());
            boolean soil = floor.is(NetherTerrainBlocks.ASHEN_TURF.get()) || floor.is(NetherTerrainBlocks.ASH_SOIL.get());
            var block = switch (this) {
                case ASHFALL -> soil || floor.is(NetherTerrainBlocks.PACKED_ASH.get())
                        ? NetherGroundcover.THIN_ASH_LAYER.get() : null;
                case STILLNESS -> soil ? NetherScrub.ASH_STAR_FLOWER.get() : null;
                case ERUPTION -> floor.is(EmberMasonry.CRUST.get()) && level.getBiome(air).is(PEAKS)
                        && nearVent(level, air) ? EmberMasonry.SULFUR.get() : null;
                default -> null;
            };
            if (block == null || !block.defaultBlockState().canSurvive(level, air)) continue;
            if (level.setBlockAndUpdate(air, block.defaultBlockState()))
                return visit && EmberMothSpawns.visitStarFlower(level, air);
        }
        return false;
    }

    private static boolean nearVent(ServerLevel level, BlockPos air) {
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            var column = air.offset(x, 0, z);
            if (!level.hasChunkAt(column)) continue;
            var top = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, column).below();
            if (Math.abs(top.getY() - air.getY()) > 8) continue;
            var state = level.getBlockState(top);
            if (state.is(Blocks.LAVA) || state.is(Blocks.MAGMA_BLOCK)) return true;
        }
        return false;
    }
}
