package com.example.akaishi.forbidden.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class WhiteRitualWorld extends SavedData {
    private static final Set<EntityType<?>> BLOOD_MOBS = Set.of(EntityType.ZOMBIE, EntityType.HUSK,
            EntityType.DROWNED, EntityType.SKELETON, EntityType.STRAY, EntityType.SPIDER, EntityType.CAVE_SPIDER);
    private record Field(BlockPos core, UUID owner, int rate, long until) {}
    private final List<Field> fields = new ArrayList<>();
    private long revision;
    private long bloodUntil;
    private long rateUntil;
    private int rate;
    private long previousDay = Long.MIN_VALUE;
    private ServerBossEvent bar;

    static WhiteRitualWorld get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(WhiteRitualWorld::load,
                WhiteRitualWorld::new, "forbidden_hex_ritual_seasons");
    }

    private static WhiteRitualWorld load(CompoundTag tag) {
        var data = new WhiteRitualWorld();
        data.revision = tag.getLong("Revision");
        data.rate = Integer.signum(tag.getInt("Rate"));
        data.rateUntil = tag.getLong("RateUntil");
        data.bloodUntil = tag.getLong("BloodUntil");
        for (Tag raw : tag.getList("Fields", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) raw;
            if (entry.hasUUID("Owner")) data.fields.add(new Field(BlockPos.of(entry.getLong("Core")),
                    entry.getUUID("Owner"), Integer.signum(entry.getInt("Rate")), entry.getLong("Until")));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putLong("Revision", revision);
        tag.putInt("Rate", rate);
        tag.putLong("RateUntil", rateUntil);
        tag.putLong("BloodUntil", bloodUntil);
        var list = new ListTag();
        for (var field : fields) {
            var entry = new CompoundTag();
            entry.putLong("Core", field.core().asLong());
            entry.putUUID("Owner", field.owner());
            entry.putInt("Rate", field.rate());
            entry.putLong("Until", field.until());
            list.add(entry);
        }
        tag.put("Fields", list);
        return tag;
    }

    static long revision(ServerLevel level) { return get(level).revision; }

    static void advanceRevision(ServerLevel level) {
        var data = get(level);
        data.revision++;
        data.setDirty();
    }

    static boolean night(ServerLevel level) {
        long hour = Math.floorMod(level.getDayTime(), 24000L);
        return hour >= 13000 && hour < 23000;
    }

    static boolean bloodActive(ServerLevel level) { return get(level).bloodUntil > level.getGameTime() && night(level); }
    static boolean clockBusy(ServerLevel level) {
        return bloodActive(level) || get(level).rateUntil > level.getGameTime();
    }

    void startClock(ServerLevel level, int rate) {
        if (rate == 0) bloodUntil = level.getGameTime() + 3600;
        else {
            this.rate = rate;
            rateUntil = level.getGameTime() + 1200;
        }
        advanceRevision(level);
    }

    boolean fieldAvailable(ServerLevel level, BlockPos core) {
        int active = 0;
        for (var field : fields) {
            if (field.until() <= level.getGameTime()) continue;
            if (field.core().distSqr(core) <= 144) return false;
            active++;
        }
        return active < 16;
    }

    void addField(ServerLevel level, BlockPos core, Player actor, int rate) {
        fields.add(new Field(core.immutable(), actor.getUUID(), rate, level.getGameTime() + 1200));
        setDirty();
    }

    private int fieldRate(ServerLevel level, BlockPos pos, Animal animal) {
        for (var field : fields) {
            if (field.until() <= level.getGameTime() || field.core().distSqr(pos) > 36) continue;
            Player owner = level.getPlayerByUUID(field.owner());
            if (level.hasChunkAt(field.core()) && RitualRuntime.canAct(level, field.core(), owner)
                    && level.mayInteract(owner, pos) && (animal == null || WhiteRitualHarvest.mayTend(owner, animal))) return field.rate();
        }
        return 0;
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (!(event.level instanceof ServerLevel level)) return;
        var data = get(level);
        if (event.phase == TickEvent.Phase.START) {
            data.previousDay = level.getDayTime();
            return;
        }
        long now = level.getGameTime();
        if (data.rate != 0) {
            if (now > data.rateUntil || !level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)) {
                data.rate = 0;
                data.rateUntil = 0;
                data.setDirty();
            } else if (level.getDayTime() == data.previousDay + 1) {
                // Respect sleep and /time: only adjust a single ordinary daylight tick.
                if (data.rate > 0) level.setDayTime(level.getDayTime() + 1);
                else if ((now & 1) == 0) level.setDayTime(data.previousDay);
            }
        }
        if (data.bloodUntil > 0) data.blood(level);
        if (now % 20 == 0) {
            if (data.fields.removeIf(field -> field.until() <= now)) data.setDirty();
            WhiteRitualBiomes.get(level).restore(level);
        }
    }

    private void blood(ServerLevel level) {
        long remaining = bloodUntil - level.getGameTime();
        if (remaining <= 0 || !night(level)) {
            if (bar != null) bar.removeAllPlayers();
            bar = null;
            bloodUntil = 0;
            setDirty();
            return;
        }
        if (bar == null) {
            bar = new ServerBossEvent(RitualRuntime.msg("white_blood_bar"),
                    BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
            bar.setDarkenScreen(true);
        }
        if (level.getGameTime() % 20 != 0 && remaining != 3599) return;
        bar.setProgress(Math.min(1F, remaining / 3600F));
        for (var player : List.copyOf(bar.getPlayers())) {
            if (player.level() != level || player.hasDisconnected()) bar.removePlayer(player);
        }
        level.players().forEach(bar::addPlayer);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void cropPre(BlockEvent.CropGrowEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getState().getBlock() instanceof CropBlock)
                || event.getResult() != Event.Result.DEFAULT) return;
        if (get(level).fieldRate(level, event.getPos(), null) < 0 && level.random.nextBoolean())
            event.setResult(Event.Result.DENY);
    }

    @SubscribeEvent
    public static void cropPost(BlockEvent.CropGrowEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getOriginalState().getBlock() instanceof CropBlock crop)
                || get(level).fieldRate(level, event.getPos(), null) <= 0) return;
        var current = level.getBlockState(event.getPos());
        if (current.is(crop) && crop.getAge(current) > crop.getAge(event.getOriginalState()) && !crop.isMaxAge(current))
            level.setBlockAndUpdate(event.getPos(), crop.getStateForAge(crop.getAge(current) + 1));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void livingTick(LivingEvent.LivingTickEvent event) {
        var living = event.getEntity();
        if (!(living.level() instanceof ServerLevel level)) return;
        if (living instanceof Animal animal && animal.getAge() > 0 && !animal.isNoAi()) {
            int rate = get(level).fieldRate(level, animal.blockPosition(), animal);
            if (rate > 0) animal.setAge(animal.getAge() - 1);
            else if (rate < 0 && (level.getGameTime() & 1) == 0) animal.setAge(animal.getAge() + 1);
        } else if (living.tickCount % 20 == 0 && BLOOD_MOBS.contains(living.getType()) && bloodActive(level)
                && level.getNearestPlayer(living, 32) != null) {
            int duration = (int) Math.min(21, get(level).bloodUntil - level.getGameTime());
            living.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, duration, 0, true, false));
        }
    }
}
