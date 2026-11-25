package com.example.akaishi.forbidden.familiar;

import com.example.akaishi.forbidden.familiar.core.FamiliarData;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Server-owned relationship progress. The UI reads only points and the last credited source. */
public final class FamiliarBond {
    public static final String LANG = "familiar.forbidden_hex.bond.";
    private static final int FEED_INTERVAL = 3 * 60 * 20;
    private static final int TEAM_INTERVAL = 5 * 60 * 20;
    private static final int TEAM_WINDOW = 15 * 20;
    private static final int WALK_SECONDS = 300, WALK_CM = 12800, WALK_CELLS = 16;
    private static final double RANGE_SQUARED = 12 * 12;
    private static final String DEATH_CREDIT = "forbidden_hex_familiar_bond_credit";

    public enum Source {
        NONE, FEED, TRAVEL, TEAM;
        public static Source byCode(int value) { return value >= 0 && value < values().length ? values()[value] : NONE; }
        public String key() { return LANG + "source." + name().toLowerCase(java.util.Locale.ROOT); }
    }

    public enum Tier {
        NEW(0), FAMILIAR(25), TRUSTED(55), BONDED(85);
        private final int minimum;
        Tier(int minimum) { this.minimum = minimum; }
        public int minimum() { return minimum; }
        public String key() { return LANG + "tier." + name().toLowerCase(java.util.Locale.ROOT); }
        public Tier next() { return this == BONDED ? null : values()[ordinal() + 1]; }
        public static Tier at(int value) { return value >= 85 ? BONDED : value >= 55 ? TRUSTED : value >= 25 ? FAMILIAR : NEW; }
    }

    private long lastFeed = -1, lastTeam = -1, lastCombat = -1;
    private int travelSeconds, travelCm;
    private final Set<String> cells = new LinkedHashSet<>();
    private final Map<UUID, Long> contributions = new HashMap<>();
    private long sampledAt = -1, sampledWalk;
    private Vec3 sampledPosition;

    public long lastFeed() { return lastFeed; }

    public CompoundTag save(Source source) {
        CompoundTag tag = new CompoundTag();
        if (lastTeam >= 0) tag.putLong("LastTeam", lastTeam);
        if (lastCombat >= 0) tag.putLong("LastCombat", lastCombat);
        if (source != Source.NONE) tag.putInt("LastSource", source.ordinal());
        if (travelSeconds > 0) tag.putInt("TravelSeconds", travelSeconds);
        if (travelCm > 0) tag.putInt("TravelCm", travelCm);
        if (!cells.isEmpty()) {
            ListTag visited = new ListTag();
            cells.forEach(cell -> visited.add(StringTag.valueOf(cell)));
            tag.put("Visited", visited);
        }
        return tag;
    }

    public Source load(CompoundTag tag, long lastFeed) {
        this.lastFeed = lastFeed;
        lastTeam = time(tag, "LastTeam");
        lastCombat = time(tag, "LastCombat");
        travelSeconds = Math.max(0, Math.min(WALK_SECONDS, tag.getInt("TravelSeconds")));
        travelCm = Math.max(0, Math.min(WALK_CM, tag.getInt("TravelCm")));
        cells.clear();
        var saved = tag.getList("Visited", Tag.TAG_STRING);
        for (int i = 0; i < Math.min(WALK_CELLS, saved.size()); i++) {
            String cell = saved.getString(i);
            if (!cell.isEmpty() && cell.length() <= 256) cells.add(cell);
        }
        clearSample();
        contributions.clear();
        return Source.byCode(tag.getInt("LastSource"));
    }

    private static long time(CompoundTag tag, String key) { return tag.contains(key, Tag.TAG_ANY_NUMERIC) ? tag.getLong(key) : -1; }
    private static boolean elapsed(long now, long previous, int ticks) { return previous < 0 || previous > now || now - previous >= ticks; }

    public void feed(FamiliarEntity familiar, ServerPlayer owner) {
        if (!owner.isAlive() || owner.isSpectator() || owner instanceof FakePlayer || !familiar.isOwnedBy(owner)
                || !familiar.isAlive() || familiar.deathPending() || owner.getAbilities().instabuild) return;
        long now = FamiliarSoulBudget.now(familiar);
        if (!elapsed(now, lastFeed, FEED_INTERVAL)) return;
        lastFeed = now;
        familiar.awardBond(owner, Source.FEED, 2);
        if (Tier.at(familiar.affection()).minimum() >= Tier.FAMILIAR.minimum()) familiar.setMood(familiar.mood() + 5);
    }

    public void clearSample() { sampledAt = -1; sampledPosition = null; }

    public void travel(FamiliarEntity familiar, ServerPlayer owner) {
        if (familiar.affection() >= FamiliarData.MAX_AFFECTION || owner instanceof FakePlayer || owner.isSpectator()
                || owner.isPassenger() || owner.getAbilities().flying || owner.isFallFlying() || owner.isSwimming()
                || !FamiliarTemplateSkillService.canUseNeeds(familiar) || !familiar.isOwnedBy(owner)
                || familiar.distanceToSqr(owner) > RANGE_SQUARED) {
            clearSample();
            return;
        }
        long now = FamiliarSoulBudget.now(familiar);
        if (sampledAt >= 0 && now >= sampledAt && now - sampledAt < 20) return;
        long walked = (long) owner.getStats().getValue(Stats.CUSTOM.get(Stats.WALK_ONE_CM))
                + owner.getStats().getValue(Stats.CUSTOM.get(Stats.SPRINT_ONE_CM))
                + owner.getStats().getValue(Stats.CUSTOM.get(Stats.CROUCH_ONE_CM));
        Vec3 position = owner.position();
        if (sampledPosition != null && now - sampledAt == 20) {
            int cm = (int) Math.round(position.subtract(sampledPosition).horizontalDistance() * 100);
            long movedByWalking = walked - sampledWalk;
            if (cm >= 25 && cm <= 1200 && movedByWalking >= 25 && cm <= movedByWalking + 50) {
                travelSeconds = Math.min(WALK_SECONDS, travelSeconds + 1);
                travelCm = Math.min(WALK_CM, travelCm + cm);
                if (cells.size() < WALK_CELLS) cells.add(owner.level().dimension().location() + ":"
                        + Math.floorDiv(owner.getBlockX(), 8) + ":" + Math.floorDiv(owner.getBlockZ(), 8));
                if (travelSeconds == WALK_SECONDS && travelCm == WALK_CM && cells.size() == WALK_CELLS) {
                    travelSeconds = travelCm = 0;
                    cells.clear();
                    familiar.awardBond(owner, Source.TRAVEL, 2);
                }
            }
        }
        sampledPosition = position;
        sampledWalk = walked;
        sampledAt = now;
    }

    public boolean rested(FamiliarEntity familiar, ServerPlayer owner) {
        var target = familiar.getTarget();
        return Tier.at(familiar.affection()).minimum() >= Tier.TRUSTED.minimum() && !owner.isSpectator()
                && familiar.distanceToSqr(owner) <= 64 && elapsed(FamiliarSoulBudget.now(familiar), lastCombat, 160)
                && (target == null || !FamiliarSoulAbilityService.isEnemy(familiar, target));
    }

    private static boolean hostile(LivingEntity enemy, ServerPlayer owner) {
        return enemy instanceof Enemy && !enemy.isAlliedTo(owner)
                && !(enemy instanceof TamableAnimal pet && pet.isTame());
    }

    private static List<FamiliarEntity> nearby(ServerPlayer owner) {
        return owner.level().getEntitiesOfClass(FamiliarEntity.class, owner.getBoundingBox().inflate(12),
                familiar -> familiar.isOwnedBy(owner) && familiar.isAlive() && !familiar.deathPending()
                        && familiar.template().isConfigured() && familiar.distanceToSqr(owner) <= RANGE_SQUARED);
    }

    public static void hostileExchange(LivingEntity victim, LivingEntity attacker, float landed) {
        if (victim.level().isClientSide || !Float.isFinite(landed) || landed <= 0 || attacker == null) return;
        if (attacker instanceof FamiliarEntity familiar) record(familiar, victim, false);
        if (victim instanceof FamiliarEntity familiar) record(familiar, attacker, false);
        if (attacker instanceof ServerPlayer owner && hostile(victim, owner)) markOwnerCombat(owner);
        if (victim instanceof ServerPlayer owner && hostile(attacker, owner)) markOwnerCombat(owner);
    }

    public static void familiarHit(FamiliarEntity familiar, LivingEntity victim) {
        record(familiar, victim, true);
    }

    private static void markOwnerCombat(ServerPlayer owner) {
        long now = FamiliarSoulBudget.now(owner);
        nearby(owner).forEach(familiar -> familiar.bond().lastCombat = now);
    }

    private static void record(FamiliarEntity familiar, LivingEntity target, boolean contribution) {
        if (familiar.getServer() == null || familiar.ownerId() == null || !familiar.isAlive()
                || familiar.deathPending() || familiar.level() != target.level()) return;
        if (!(familiar.level().getPlayerByUUID(familiar.ownerId()) instanceof ServerPlayer owner) || owner.level() != target.level() || !hostile(target, owner) || target.isAlliedTo(familiar)) return;
        long now = FamiliarSoulBudget.now(familiar);
        var bond = familiar.bond();
        bond.lastCombat = now;
        if (!contribution || familiar.affection() >= FamiliarData.MAX_AFFECTION || !owner.isAlive()
                || owner.isSpectator() || owner instanceof FakePlayer || familiar.distanceToSqr(owner) > RANGE_SQUARED) return;
        bond.contributions.entrySet().removeIf(entry -> elapsed(now, entry.getValue(), TEAM_WINDOW + 1));
        if (bond.contributions.size() >= 32 && !bond.contributions.containsKey(target.getUUID())) {
            bond.contributions.entrySet().stream().min(Map.Entry.<UUID, Long>comparingByValue()
                    .thenComparing(Map.Entry.comparingByKey())).ifPresent(entry -> bond.contributions.remove(entry.getKey()));
        }
        bond.contributions.put(target.getUUID(), now);
    }

    public static void wardAbsorbed(LivingEntity protectedEntity, LivingEntity attacker, UUID source) {
        if (protectedEntity instanceof ServerPlayer owner && owner.serverLevel().getEntity(source) instanceof FamiliarEntity familiar
                && familiar.isOwnedBy(owner) && attacker != null) record(familiar, attacker, true);
    }

    public static void defeated(LivingEntity enemy, Entity killer) {
        if (enemy.level().isClientSide || enemy.isAlive() || enemy.getPersistentData().getBoolean(DEATH_CREDIT)) return;
        ServerPlayer owner = killer instanceof ServerPlayer player ? player
                : killer instanceof FamiliarEntity familiar && familiar.ownerId() != null
                && enemy.level().getPlayerByUUID(familiar.ownerId()) instanceof ServerPlayer player ? player : null;
        if (owner == null || owner instanceof FakePlayer || !owner.isAlive() || owner.isSpectator()
                || owner.level() != enemy.level() || !hostile(enemy, owner)) return;
        long now = FamiliarSoulBudget.now(owner);
        var familiar = nearby(owner).stream().filter(candidate -> candidate.affection() < FamiliarData.MAX_AFFECTION
                        && candidate.distanceToSqr(enemy) <= RANGE_SQUARED && !enemy.isAlliedTo(candidate)
                        && elapsed(now, candidate.bond().lastTeam, TEAM_INTERVAL)
                        && !elapsed(now, candidate.bond().contributions.getOrDefault(enemy.getUUID(), -1L), TEAM_WINDOW + 1))
                .min(Comparator.comparing((FamiliarEntity candidate) -> candidate != killer)
                        .thenComparingDouble(candidate -> candidate.distanceToSqr(owner))
                        .thenComparing(FamiliarEntity::familiarId)).orElse(null);
        if (familiar == null) return;
        enemy.getPersistentData().putBoolean(DEATH_CREDIT, true);
        familiar.bond().lastTeam = now;
        familiar.awardBond(owner, Source.TEAM, 3);
    }
}
