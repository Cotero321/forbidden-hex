package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.config.ModConfig;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class InfernalRitualMeteor {
    private static final class Strike {
        final Player actor;
        final BlockPos stone;
        final LargeFireball meteor;
        final DamageSource source;
        boolean confirmed;

        Strike(Player actor, BlockPos stone, LargeFireball meteor, DamageSource source) {
            this.actor = actor;
            this.stone = stone;
            this.meteor = meteor;
            this.source = source;
        }
    }
    private record Descent(BlockPos core, BlockPos stone, int second, long tick) {}
    private static final java.util.Map<Display.BlockDisplay, Descent> FALLING = new java.util.WeakHashMap<>();
    private static final ThreadLocal<Strike> CURRENT = new ThreadLocal<>();

    static void clearServerState() {
        FALLING.clear();
        CURRENT.remove();
    }
    private static final BlockParticleOption ROCK = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MAGMA_BLOCK.defaultBlockState());

    private InfernalRitualMeteor() {}

    static @Nullable Component target(ServerLevel level, BlockPos core, Player actor, CompoundTag state, boolean prepare) {
        WaystoneTarget marked = WaystoneTarget.find(level, core, actor);
        if (marked == null) return InfernalRituals.message("stone_invalid");
        if (marked.dimension() != level.dimension() || !core.closerThan(marked.pos(), 256.000001))
            return InfernalRituals.message("stone_range");
        if (!level.getWorldBorder().isWithinBounds(marked.pos()) || !level.hasChunkAt(marked.pos()))
            return InfernalRituals.message("stone_unloaded");
        if (!marked.valid(level) || !(level.getBlockEntity(marked.pos()) instanceof WaystoneContent.StoneEntity stone)
                || !actor.getUUID().equals(stone.owner)) return InfernalRituals.message("stone_invalid");
        if (prepare) {
            state.put("Target", marked.save());
            state.putLong("StonePos", marked.pos().asLong());
        } else {
            WaystoneTarget frozen = WaystoneTarget.read(state.getCompound("Target"));
            if (frozen == null || !frozen.dimension().equals(marked.dimension()) || !frozen.pos().equals(marked.pos())
                    || !frozen.stoneId().equals(marked.stoneId())) return InfernalRituals.message("stone_invalid");
        }
        return null;
    }

    static void warn(ServerLevel level, BlockPos core, BlockPos stone, int second, CompoundTag state) {
        var previous = state.hasUUID("Rock") ? level.getEntity(state.getUUID("Rock")) : null;
        if (state.contains("Warned") && state.getInt("Warned") == second && previous != null) return;
        state.putInt("Warned", second);
        Vec3 center = Vec3.atBottomCenterOf(stone.above()).add(0, .08, 0);
        if (previous instanceof Display.BlockDisplay display) {
            FALLING.put(display, new Descent(core.immutable(), stone.immutable(), second, level.getGameTime()));
        } else {
            var rock = EntityType.BLOCK_DISPLAY.create(level);
            if (rock != null) {
                CompoundTag tag = rock.saveWithoutId(new CompoundTag());
                tag.put("block_state", NbtUtils.writeBlockState(Blocks.MAGMA_BLOCK.defaultBlockState()));
                rock.load(tag);
                rock.setInvulnerable(true);
                rock.getPersistentData().putBoolean("ForbiddenHexMeteorDisplay", true);
                rock.setPos(stone.getX(), center.y + 2 * (5 - second), stone.getZ());
                if (level.addFreshEntity(rock)) {
                    state.putUUID("Rock", rock.getUUID());
                    FALLING.put(rock, new Descent(core.immutable(), stone.immutable(), second, level.getGameTime()));
                }
            }
        }
        double radius = Math.max(.65, 4 - .7 * second);
        var ink = AkaishiMagicParticles.glowOptions(0, 0xff7033, .12f, 20, .94f, 0, 0);
        for (int i = 0; i < 24; i++) {
            double angle = 2 * Math.PI * i / 24;
            level.sendParticles(ink, center.x + radius * Math.cos(angle), center.y,
                    center.z + radius * Math.sin(angle), 1, 0, 0, 0, 0);
        }
        double height = 2 + 2 * (4 - Math.min(4, second));
        level.sendParticles(ROCK, center.x, center.y + height, center.z, 14, .35, .42, .35, .025);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, center.x, center.y + height + .7, center.z, 8, .18, .6, .18, .02);
        com.example.akaishi.forbidden.sound.composer.ModSoundRouter.broadcast(level,
                com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer.ritualCue(
                        SoundEvents.BASALT_BREAK, stone, 1.5f, .65f + second * .08f, true));
    }

    @SubscribeEvent public static void falling(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || FALLING.isEmpty()) return;
        var rocks = FALLING.entrySet().iterator();
        while (rocks.hasNext()) {
            var entry = rocks.next();
            var rock = entry.getKey();
            if (rock.level() != level) continue;
            Descent fall = entry.getValue();
            if (rock.isRemoved() || !level.hasChunkAt(fall.core) || !(level.getBlockEntity(fall.core) instanceof RitualCoreBlockEntity block)
                    || block.run() == null || !InfernalRituals.METEOR.equals(block.run().manuscript)) {
                rocks.remove();
                rock.discard();
                continue;
            }
            double step = block.run().isHolding() ? 0 : Math.min(1, (level.getGameTime() - fall.tick) / 20d);
            double height = fall.stone.getY() + 1 + 2 * (5 - fall.second - step);
            rock.setPos(fall.stone.getX(), height, fall.stone.getZ());
            if ((level.getGameTime() & 3) == 0) level.sendParticles(ParticleTypes.LARGE_SMOKE, rock.getX() + .5,
                    height + .9, rock.getZ() + .5, 2, .12, .1, .12, .02);
        }
    }

    static void clear(ServerLevel level, CompoundTag state) {
        if (!state.hasUUID("Rock")) return;
        if (level.getEntity(state.getUUID("Rock")) instanceof Display.BlockDisplay rock
                && rock.getPersistentData().getBoolean("ForbiddenHexMeteorDisplay")) {
            FALLING.remove(rock);
            rock.discard();
        }
        state.remove("Rock");
    }

    @SubscribeEvent public static void staleDisplay(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && event.getEntity() instanceof Display.BlockDisplay rock
                && rock.getPersistentData().getBoolean("ForbiddenHexMeteorDisplay")) event.setCanceled(true);
    }

    static @Nullable Component impact(ServerLevel level, BlockPos core, Player actor, CompoundTag state) {
        Component problem = target(level, core, actor, state, false);
        if (problem != null) return problem;
        BlockPos stone = BlockPos.of(state.getLong("StonePos"));
        Vec3 pos = Vec3.atBottomCenterOf(stone.above());
        // The explosion's direct source is the stone's meteor; its indirect source is the initiator.
        LargeFireball meteor = new LargeFireball(level, actor, 0, -1, 0, 3);
        meteor.setPos(pos);
        DamageSource damage = level.damageSources().explosion(meteor, actor);
        Strike previous = CURRENT.get();
        var strike = new Strike(actor, stone, meteor, damage);
        CURRENT.set(strike);
        boolean blocks = ModConfig.RITUAL_METEOR_BREAK_BLOCKS.get() && level.mayInteract(actor, stone);
        try {
            level.explode(meteor, damage, null, pos.x, pos.y, pos.z, 3, false,
                    blocks ? Level.ExplosionInteraction.BLOCK : Level.ExplosionInteraction.NONE);
            // A canceled Forge start event never reaches Detonate.
            if (!strike.confirmed) return InfernalRituals.message("impact_cancelled");
        } finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
        return null;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void detonate(ExplosionEvent.Detonate event) {
        Strike strike = CURRENT.get();
        if (strike == null || event.getExplosion().getDirectSourceEntity() != strike.meteor
                || !(event.getLevel() instanceof ServerLevel level)) return;
        strike.confirmed = true;
        Vec3 center = event.getExplosion().getPosition();
        event.getAffectedBlocks().removeIf(pos -> pos.equals(strike.stone) || !level.getWorldBorder().isWithinBounds(pos)
                || !level.hasChunkAt(pos) || !level.mayInteract(strike.actor, pos) || pos.distToCenterSqr(center) > 16);
        event.getAffectedEntities().removeIf(entity -> entity.distanceToSqr(center) > 16 || entity.isSpectator()
                || entity instanceof com.example.akaishi.forbidden.boss.guard.GuardedBossPart
                || entity instanceof net.minecraftforge.entity.PartEntity<?>
                || entity instanceof LivingEntity living && InfernalRitualFields.protectedCreature(living)
                || entity instanceof Player player && (player.isCreative() || !level.getServer().isPvpAllowed()
                        || !strike.actor.canHarmPlayer(player) || !player.canHarmPlayer(strike.actor)));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void capDamage(LivingHurtEvent event) {
        Strike strike = CURRENT.get();
        if (strike != null && event.getSource() == strike.source) event.setAmount(Math.min(20, event.getAmount()));
    }
}
