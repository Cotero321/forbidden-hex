package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.magic.cast.MagicCastManager;
import com.example.akaishi.forbidden.magic.rework.ReworkDamageTypes;
import com.example.akaishi.forbidden.magic.rework.ReworkCastSessions;
import com.example.akaishi.forbidden.magic.rework.ReworkServerSessions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Server-owned temporary effects and linked damage. One-shot and periodic hooks share the same state. */
@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class AncientStatuses {
    private static final UUID SLOW_ID = UUID.fromString("b0f9be3c-ef35-4a02-9bf1-603f1620a0af");
    private static final Map<LivingEntity, State> STATES = new IdentityHashMap<>();
    private static final Map<ServerLevel, List<Runnable>> DELAYED = new IdentityHashMap<>();
    private static boolean secondary;

    private AncientStatuses() { }

    private static final class State {
        long asleep, stunned, silenced, disarmed, anchor, slow, bane, stasis, crawl, reveal, healed, enchant, undead, arthropod, counter;
        float stasisPower, enchantPower, undeadPower, arthropodPower, counterPower;
        double slowAmount, radius;
        Vec3 frozen;
        Shield shield;
        Chain chain;
        Mark mark;
        Tracking tracking;
        long baneFxReady;
        long stasisFxReady;
        ArrayList<BaneHealFeedback> baneHeals;
        final Map<AncientSpell, Aura> visuals = new java.util.EnumMap<>(AncientSpell.class);
        final Map<UUID, Long> bonusHit = new HashMap<>();

        boolean inactive(long now) {
            return Math.max(Math.max(Math.max(Math.max(asleep, stunned), silenced), Math.max(disarmed, anchor)),
                    Math.max(Math.max(slow, bane), Math.max(stasis, Math.max(crawl, reveal)))) <= now
                    && healed <= now && enchant <= now && undead <= now && arthropod <= now && counter <= now
                    && shield == null && chain == null && mark == null && tracking == null && visuals.isEmpty();
        }
    }

    private static final class Shield {
        final long expiry;
        final int visual = AncientSpellFx.nextInstance();
        final float rate;
        final ArrayList<Float> hits = new ArrayList<>();
        Shield(long expiry, int slots, int steps) {
            this.expiry = expiry;
            rate = 4.5f * (1 + .1f * steps);
            for (int i = 0; i < slots; i++) hits.add(5 + .5f * steps);
        }
    }

    private static final class Chain {
        final ServerPlayer owner;
        final List<LivingEntity> members;
        final float ratio;
        final long expires;
        final int[] links;
        final boolean[] rendered;
        long ready;
        Chain(ServerPlayer owner, List<LivingEntity> members, float ratio, long expires) {
            this.owner = owner;
            this.members = members;
            this.ratio = ratio;
            this.expires = expires;
            this.links = members.stream().skip(1).mapToInt(entity -> AncientSpellFx.nextInstance()).toArray();
            this.rendered = new boolean[links.length];
        }
        boolean valid(LivingEntity entity, long now) { return expires > now && owner.level() == entity.level() && owner.isAlive(); }
    }

    private static final class Mark {
        final ServerPlayer owner;
        final long end;
        final float ceiling;
        float damage;
        final int visual = AncientSpellFx.nextInstance();
        Mark(ServerPlayer owner, long end, float ceiling) { this.owner = owner; this.end = end; this.ceiling = ceiling; }
    }

    private record Tracking(LivingEntity target, long expires, int visual) { }
    private record Aura(int id, int caster, Vec3 origin, long expiry) { }
    private record BaneHealFeedback(LivingHealEvent event, float original, float reduced, float missing, int caster) { }

    private static void aura(LivingEntity target, AncientSpell spell, Aura aura, long now, AncientSpellFx.Phase phase) {
        AncientStatusFx.emit(target, spell, phase, aura.id(), aura.origin(), target.position(), aura.caster(),
                0, 0, (int)Math.max(0, aura.expiry() - now));
    }

    private static void endAura(LivingEntity target, State status, AncientSpell spell) {
        Aura aura = status.visuals.remove(spell);
        if (aura != null) AncientStatusFx.stop(target, spell, aura.id());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void modifierVisuals(net.minecraftforge.event.entity.living.LivingEvent.LivingTickEvent event) {
        var target = event.getEntity();
        if (!(target.level() instanceof ServerLevel level) || !target.isAlive()) return;
        var data = target.getPersistentData();
        long fracture = data.getLong("ForbiddenHexAncientFracture"), mire = data.getLong("ForbiddenHexAncientMire");
        State active = STATES.get(target);
        if (fracture == 0 && mire == 0 && active == null) return;
        long clock = level.getServer().overworld().getGameTime();
        if (fracture > clock) modifierVisual(target, AncientSpell.ARMOR_SPLINTER, fracture - clock);
        else if (active != null) endAura(target, active, AncientSpell.ARMOR_SPLINTER);
        if (mire > clock) modifierVisual(target, AncientSpell.BIND_FEET, mire - clock);
        else if (active != null) endAura(target, active, AncientSpell.BIND_FEET);
    }

    private static void modifierVisual(LivingEntity target, AncientSpell spell, long remaining) {
        State status = state(target);
        long now = time(target);
        long expiry = now + remaining;
        Aura active = status.visuals.get(spell);
        if (active != null && active.expiry() == expiry) return;
        if (active != null) endAura(target, status, spell);
        Aura aura = new Aura(AncientSpellFx.nextInstance(), -1, target.position(), expiry);
        status.visuals.put(spell, aura);
        aura(target, spell, aura, now, AncientSpellFx.Phase.BEGIN);
    }

    private static long time(LivingEntity entity) { return entity.level().getGameTime(); }
    private static State state(LivingEntity entity) { return STATES.computeIfAbsent(entity, key -> new State()); }

    static void slow(LivingEntity target, double strength, int duration) {
        var attribute = target.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attribute == null || AncientFields.boss(target)) return;
        var status = state(target);
        long now = time(target);
        if (status.slow > now && status.slowAmount > strength) return;
        long expiry = now + duration;
        if (status.slow > now && status.slowAmount == strength) expiry = Math.max(expiry, status.slow);
        status.slow = expiry;
        status.slowAmount = strength;
        attribute.removeModifier(SLOW_ID);
        attribute.addTransientModifier(new AttributeModifier(SLOW_ID, "ancient movement seal", -strength, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    static void sleep(LivingEntity target, int ticks) {
        var status = state(target);
        if (status.asleep <= time(target)) status.frozen = target.position();
        status.asleep = time(target) + ticks;
        if (target instanceof Mob mob) { mob.getNavigation().stop(); mob.setTarget(null); }
    }

    static void stun(LivingEntity target, int ticks) {
        var status = state(target);
        if (!stopped(status, time(target))) status.frozen = target.position();
        status.stunned = time(target) + ticks;
        if (target instanceof Mob mob) { mob.getNavigation().stop(); mob.setTarget(null); }
    }

    static boolean claimHealPulse(LivingEntity ally) {
        long now = time(ally);
        var status = state(ally);
        if (status.healed > now) return false;
        status.healed = now + 20;
        return true;
    }

    public static boolean castBlocked(LivingEntity entity) {
        // 封 (rework, 2026-11-26): a sealed player cannot start ancient, legacy or rework casts until expiry.
        if (com.example.akaishi.forbidden.magic.rework.ReworkSeal.castSealed(entity)) return true;
        var status = STATES.get(entity);
        if (status == null) return false;
        long now = time(entity);
        return status.silenced > now || status.disarmed > now || stopped(status, now);
    }

    public static boolean aiSuspended(Mob mob) {
        var status = STATES.get(mob);
        return status != null && Math.max(status.asleep, status.stunned) > time(mob);
    }

    /** 蛛行术贴墙判定：玩家移动由客户端结算，服务端 horizontalCollision 恒为 false。
     *  沿水平视线前探 0.08 格，只取跨步高度（0.6）以上的身体段，台阶/半砖不触发；越过墙顶后自然停止。 */
    static boolean againstWall(LivingEntity entity) {
        Vec3 look = entity.getLookAngle();
        double horizontal = Math.hypot(look.x, look.z);
        if (horizontal < 1e-4) return false;
        var box = entity.getBoundingBox();
        if (box.maxY - box.minY <= .7) return false;
        var probe = new net.minecraft.world.phys.AABB(box.minX, box.minY + .6, box.minZ, box.maxX, box.maxY - .05, box.maxZ)
                .move(look.x / horizontal * .08, 0, look.z / horizontal * .08);
        return !entity.level().noCollision(entity, probe);
    }

    static boolean anchored(LivingEntity entity) {
        var status = STATES.get(entity);
        return status != null && (status.anchor > time(entity) || stopped(status, time(entity)));
    }

    private static boolean stopped(State state, long now) { return state.stasis > now || state.asleep > now || state.stunned > now; }

    static void apply(ServerPlayer caster, AncientSpell spell, LivingEntity target, float power) {
        if (target == null) target = caster;
        long time = time(target);
        double p = Math.max(0, power - 1);
        var status = state(target);
        switch (spell) {
            case STUPEFY -> sleep(target, 60);
            case SILENCE -> { status.silenced = time + 40; interrupt(target); }
            case DISARM -> { status.disarmed = time + 60; interrupt(target); }
            case SOUL_ANCHOR -> status.anchor = time + Math.round(20 * Math.min(8, 4 * (1 + .5 * p)));
            case WALL_CRAWL -> status.crawl = time + Math.round(20 * Math.min(10, 6 * (1 + .5 * p)));
            case ECHO_SCOUT -> { status.reveal = time + 80; status.radius = Math.min(24, 12 * (1 + .5 * p)); }
            case TRACKING_MARK -> state(caster).tracking = new Tracking(target, time + Math.round(20 * Math.min(30, 15 * (1 + .5 * p))), AncientSpellFx.nextInstance());
            case HEALING_BANE -> status.bane = time + 120;
            case ORBITING_WARD -> {
                if (status.shield != null) AncientStatusFx.stop(caster, spell, status.shield.visual);
                int step = (int)Math.floor(p * 5 + 1e-5);
                status.shield = new Shield(time + 240, 2 + step, step);
                shieldVisual(caster, status.shield, -1);
            }
            case GOLDEN_STASIS -> {
                status.stasis = time + AncientStatusFx.STASIS_TICKS;
                status.stasisFxReady = time;
                status.stasisPower = power;
                status.frozen = caster.position();
            }
            case DEATH_MARK -> {
                if (status.mark != null) AncientStatusFx.stop(target, spell, status.mark.visual);
                status.mark = new Mark(caster, time + 120, 40 * power);
                markVisual(target, status.mark, time);
            }
            case UNDEAD_BANE -> { status.undead = time + 240; status.undeadPower = power; }
            case ARTHROPOD_BANE -> { status.arthropod = time + 240; status.arthropodPower = power; }
            case TEMPORARY_ENCHANT -> { status.enchant = time + 200; status.enchantPower = power; }
            case COUNTER_SIGIL -> { status.counter = time + 160; status.counterPower = power; }
            default -> throw new IllegalArgumentException("Not a status: " + spell);
        }
        long expiry = switch (spell) {
            case STUPEFY -> status.asleep;
            case SILENCE -> status.silenced;
            case DISARM -> status.disarmed;
            case SOUL_ANCHOR -> status.anchor;
            case HEALING_BANE -> status.bane;
            case GOLDEN_STASIS -> status.stasis;
            case UNDEAD_BANE -> status.undead;
            case ARTHROPOD_BANE -> status.arthropod;
            case TEMPORARY_ENCHANT -> status.enchant;
            case COUNTER_SIGIL -> status.counter;
            default -> 0;
        };
        if (expiry > time) {
            endAura(target, status, spell);
            var aura = new Aura(AncientSpellFx.nextInstance(), caster.getId(), target.position(), expiry);
            status.visuals.put(spell, aura);
            aura(target, spell, aura, time, AncientSpellFx.Phase.BEGIN);
        }
        if (spell == AncientSpell.WALL_CRAWL || spell == AncientSpell.ECHO_SCOUT)
            AncientStatusFx.burst(caster, spell, AncientSpellFx.Phase.BEGIN, caster.position(), caster.position(),
                    caster.getId(), spell == AncientSpell.ECHO_SCOUT ? (float)status.radius : 1.15f, 12);
    }

    static void link(ServerPlayer owner, List<LivingEntity> targets, float power) {
        double p = Math.max(0, power - 1);
        var chain = new Chain(owner, List.copyOf(targets), (float)Math.min(.30, .15 + .10 * p),
                time(owner) + Math.round(20 * Math.min(8, 6 * (1 + .5 * p))));
        for (var target : targets) state(target).chain = chain;
        refreshChain(chain, AncientSpellFx.Phase.BEGIN);
    }

    private static void refreshChain(Chain chain) {
        refreshChain(chain, AncientSpellFx.Phase.UPDATE);
    }

    private static void refreshChain(Chain chain, AncientSpellFx.Phase phase) {
        var first = leader(chain);
        var ready = first == null ? java.util.List.<LivingEntity>of()
                : chain.members.stream().filter(other -> other != first && activeLink(chain, first, other)).toList();
        for (int i = 0; i < chain.links.length; i++) {
            if (i < ready.size()) {
                var other = ready.get(i);
                AncientStatusFx.emit(other, AncientSpell.SOUL_CHAIN, phase, chain.links[i], first.getEyePosition(),
                        other.getEyePosition(), first.getId(), .12f, 0, 9);
                chain.rendered[i] = true;
            } else if (chain.rendered[i]) {
                AncientStatusFx.stop(chain.owner, AncientSpell.SOUL_CHAIN, chain.links[i]);
                chain.rendered[i] = false;
            }
        }
    }

    private static LivingEntity leader(Chain chain) {
        return chain.members.stream().filter(entity -> entity.isAlive() && entity.level() == chain.owner.level()
                && STATES.get(entity) != null && STATES.get(entity).chain == chain).findFirst().orElse(null);
    }

    private static boolean activeLink(Chain chain, LivingEntity from, LivingEntity to) {
        var first = STATES.get(from);
        var second = STATES.get(to);
        return first != null && second != null && first.chain == chain && second.chain == chain
                && from.level() == to.level() && from.isAlive() && to.isAlive() && from.distanceToSqr(to) <= 144;
    }

    private static void interrupt(LivingEntity target) {
        if (target instanceof ServerPlayer player) {
            AncientCastRuntime.interrupt(player);
            MagicCastManager.stop(player);
            ReworkServerSessions.cancel(player, ReworkCastSessions.Stop.RELEASED);
            player.stopUsingItem();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void attack(LivingAttackEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel)) return;
        DamageSource source = event.getSource();
        if (source.getEntity() instanceof LivingEntity attacker) {
            var origin = STATES.get(attacker);
            if (origin != null && event.getSource().getDirectEntity() == attacker
                    && (!source.is(ReworkDamageTypes.FAMILY) && origin.disarmed > time(attacker) || stopped(origin, time(attacker)))) {
                event.setCanceled(true);
                return;
            }
        }
        var target = event.getEntity();
        var status = STATES.get(target);
        long now = time(target);
        if (status != null && status.stasis > now && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
            var aura = status.visuals.get(AncientSpell.GOLDEN_STASIS);
            if (aura != null && event.getAmount() > 0 && now >= status.stasisFxReady) {
                status.stasisFxReady = now + 3;
                Vec3 center = target.getBoundingBox().getCenter();
                Vec3 position = source.getSourcePosition();
                Vec3 normal = position == null ? Vec3.ZERO : position.subtract(center).normalize();
                if (normal.lengthSqr() < .99) normal = new Vec3(0, 1, 0);
                AncientStatusFx.emit(target, AncientSpell.GOLDEN_STASIS, AncientSpellFx.Phase.HIT, aura.id(),
                        center, center.add(normal), aura.caster(), 0, 0, 0);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void playerAttack(AttackEntityEvent event) {
        var status = STATES.get(event.getEntity());
        if (status != null && (status.disarmed > time(event.getEntity()) || stopped(status, time(event.getEntity())))) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void newProjectile(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel) || !(event.getEntity() instanceof Projectile bolt)
                || bolt.tickCount != 0 || event.loadedFromDisk() || !(bolt.getOwner() instanceof LivingEntity owner)) return;
        var status = STATES.get(owner);
        if (!(owner instanceof Player) && status != null && (status.disarmed > time(owner) || stopped(status, time(owner)))) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void rangedItem(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var status = STATES.get(player);
        if (status == null) return;
        long now = time(player);
        var item = event.getItemStack().getItem();
        if (stopped(status, now) || status.disarmed > now && (item instanceof net.minecraft.world.item.ProjectileWeaponItem
                || item instanceof net.minecraft.world.item.TridentItem)) event.setCanceled(true);
    }

    private static final int BANE_FLASH_TICKS = 9;

    @SubscribeEvent
    public static void heal(LivingHealEvent event) {
        var target = event.getEntity();
        if (!(target.level() instanceof ServerLevel)) return;
        var status = STATES.get(target);
        long now = time(target);
        if (status == null || status.bane <= now) return;
        float original = event.getAmount();
        float reduced = original * .5f;
        event.setAmount(reduced);
        float missing = target.getMaxHealth() - target.getHealth();
        if (now < status.baneFxReady || !Float.isFinite(original) || reduced <= 0 || missing <= reduced) return;
        var aura = status.visuals.get(AncientSpell.HEALING_BANE);
        if (aura == null) return;
        // Retain only a few visual candidates until dispatch finishes. Do not emit on a heal
        // another listener subsequently cancels or rewrites, or when the health cap masks the cut.
        if (status.baneHeals == null) status.baneHeals = new ArrayList<>(2);
        if (status.baneHeals.size() < 4) status.baneHeals.add(new BaneHealFeedback(event, original, reduced, missing, aura.caster()));
    }

    private static void baneFeedback(LivingEntity target, State status, long now) {
        var pending = status.baneHeals;
        if (pending == null) return;
        status.baneHeals = null;
        if (now < status.baneFxReady) return;
        float strongest = 0;
        int caster = -1;
        for (var heal : pending) {
            if (heal.event().isCanceled() || heal.event().getAmount() != heal.reduced()) continue;
            float suppressed = Math.min(heal.original(), heal.missing()) - heal.reduced();
            if (suppressed > strongest) {
                strongest = suppressed;
                caster = heal.caster();
            }
        }
        if (strongest <= 0) return;
        status.baneFxReady = now + BANE_FLASH_TICKS;
        Vec3 at = target.position();
        AncientStatusFx.burst(target, AncientSpell.HEALING_BANE, AncientSpellFx.Phase.PULSE,
                at, at, caster, Math.min(strongest, 64), BANE_FLASH_TICKS);
    }

    @SubscribeEvent
    public static void teleport(EntityTeleportEvent event) {
        if (event.getEntity() instanceof LivingEntity entity && anchored(entity)
                && (event instanceof EntityTeleportEvent.EnderPearl || event instanceof EntityTeleportEvent.ChorusFruit)) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void hurt(LivingHurtEvent event) {
        var target = event.getEntity();
        if (!(target.level() instanceof ServerLevel level) || event.getAmount() <= 0) return;
        var status = STATES.get(target);
        long now = time(target);
        var origin = event.getSource().getEntity();
        if (status != null && status.asleep > now && origin instanceof LivingEntity && !secondary) {
            status.asleep = 0;
            endAura(target, status, AncientSpell.STUPEFY);
            event.setAmount(event.getAmount() * 2);
        }
        if (!event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            float reduction = AncientFields.sanctuaryReduction(target);
            if (reduction > 0) event.setAmount(event.getAmount() * (1 - reduction));
        }
        if (status != null && status.shield != null && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            var shield = status.shield;
            if (shield.expiry <= now || shield.hits.isEmpty()) return;
            // First draft: select the facing segment where possible. Undirected hits consume one nearest segment.
            Vec3 impact = event.getSource().getSourcePosition();
            int index = 0;
            if (impact != null && shield.hits.size() > 1) {
                Vec3 delta = impact.subtract(target.position());
                double angle = Math.toDegrees(Math.atan2(delta.z, delta.x)) - AncientStatusFx.orbitPhase(now, shield.rate);
                index = Math.floorMod((int)Math.round(angle * shield.hits.size() / 360), shield.hits.size());
            }
            float remainder = shield.hits.get(index) - event.getAmount();
            int before = shield.hits.size();
            boolean breaks = remainder <= 0;
            // Report the selected slot before compacting the surviving orbit.
            var contact = breaks ? AncientSpellFx.Phase.HIT : AncientSpellFx.Phase.PULSE;
            AncientStatusFx.emit(target, AncientSpell.ORBITING_WARD, contact, AncientSpellFx.nextInstance(),
                    target.position(), target.position(), index, before, shield.rate, breaks ? 12 : 8);
            if (!breaks) shield.hits.set(index, remainder);
            else {
                shield.hits.remove(index);
                if (shield.hits.isEmpty()) { AncientStatusFx.stop(target, AncientSpell.ORBITING_WARD, shield.visual); status.shield = null; }
                else shieldVisual(target, shield, index);
            }
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damage(LivingDamageEvent event) {
        if (secondary || !(event.getEntity().level() instanceof ServerLevel level) || event.getAmount() <= 0) return;
        var victim = event.getEntity();
        var status = STATES.get(victim);
        var source = event.getSource();
        long now = time(victim);
        float actual = Math.min(event.getAmount(), victim.getHealth());
        if (status != null) {
            if (status.chain != null && status.chain.valid(victim, now) && status.chain.ready <= now) {
                var link = status.chain;
                var recipients = link.members.stream().filter(other -> other != victim && activeLink(link, victim, other)).toList();
                if (!recipients.isEmpty()) {
                    link.ready = now + 10;
                    Vec3 originPoint = victim.getEyePosition();
                    defer(level, () -> {
                        for (var other : recipients) {
                            var current = STATES.get(other);
                            if (current == null || current.chain != link || !other.isAlive() || other.level() != level
                                    || link.owner.level() != level || !link.owner.isAlive()) continue;
                            hitSecondary(link.owner, other, AncientSpell.SOUL_CHAIN, actual * link.ratio);
                            if (originPoint.distanceToSqr(other.getEyePosition()) <= 128d * 128)
                                AncientStatusFx.burst(other, AncientSpell.SOUL_CHAIN, AncientSpellFx.Phase.PULSE, originPoint, other.getEyePosition(), victim.getId(), .19f, 5);
                        }
                    });
                }
            }
            if (status.mark != null && status.mark.end > now && source.getEntity() == status.mark.owner
                    && source.getDirectEntity() != null && !AncientFields.isFieldDamage()) {
                var mark = status.mark;
                mark.damage = Math.min(mark.ceiling, mark.damage + .30f * actual);
            }
            if (status.counter > now && victim instanceof ServerPlayer owner && source.getEntity() instanceof LivingEntity attacker
                    && AncientTargeting.hostile(owner, attacker) && owner.distanceToSqr(attacker) <= 256
                    && AncientFields.visible(owner, owner.getEyePosition(), attacker.getEyePosition())) {
                status.counter = 0;
                endAura(victim, status, AncientSpell.COUNTER_SIGIL);
                Vec3 position = owner.position();
                AncientStatusFx.burst(owner, AncientSpell.COUNTER_SIGIL, AncientSpellFx.Phase.PULSE,
                        position, position, owner.getId(), 0, 8);
                float amount = 10 * status.counterPower;
                defer(level, () -> hitSecondary(owner, attacker, AncientSpell.COUNTER_SIGIL, amount));
            }
        }
        if (source.getDirectEntity() instanceof ServerPlayer attacker && !source.is(ReworkDamageTypes.FAMILY)) {
            var attack = STATES.get(attacker);
            if (attack == null || !AncientTargeting.hostile(attacker, victim) || attack.bonusHit.getOrDefault(victim.getUUID(), 0L) > now) return;
            AncientSpell spell = null;
            float amount = 0;
            if (victim.getMobType() == net.minecraft.world.entity.MobType.UNDEAD && attack.undead > now) { spell = AncientSpell.UNDEAD_BANE; amount = 4 * attack.undeadPower; }
            else if (victim.getMobType() == net.minecraft.world.entity.MobType.ARTHROPOD && attack.arthropod > now) { spell = AncientSpell.ARTHROPOD_BANE; amount = 4 * attack.arthropodPower; }
            else if (attack.enchant > now && !attacker.getMainHandItem().isEmpty()) { spell = AncientSpell.TEMPORARY_ENCHANT; amount = 3 * attack.enchantPower; }
            if (spell != null && attack.bonusHit.size() < 128) {
                attack.bonusHit.put(victim.getUUID(), now + 10);
                AncientSpell bonus = spell; float damage = amount;
                defer(level, () -> hitSecondary(attacker, victim, bonus, damage));
            }
        }
    }

    static void hitSecondary(ServerPlayer owner, LivingEntity victim, AncientSpell spell, float amount) {
        if (!owner.isAlive() || !victim.isAlive() || !AncientTargeting.hostile(owner, victim) || owner.level() != victim.level()) return;
        boolean previous = secondary;
        secondary = true;
        try {
            float healthBefore = victim.getHealth();
            boolean landed = AncientFields.sequencedHit(owner, victim, spell, amount);
            if (spell == AncientSpell.COUNTER_SIGIL) {
                // hurt() can accept a hit that only removes absorption. Only report real health loss.
                if (landed && victim.getHealth() < healthBefore) {
                    Vec3 origin = owner.getEyePosition(), center = victim.getBoundingBox().getCenter();
                    Vec3 front = center.add(origin.subtract(center).normalize().scale(victim.getBbWidth() * .6));
                    AncientStatusFx.burst(victim, spell, AncientSpellFx.Phase.HIT, origin, front, owner.getId(), .35f, 12);
                }
            } else if (landed && (spell == AncientSpell.UNDEAD_BANE || spell == AncientSpell.ARTHROPOD_BANE
                    || spell == AncientSpell.TEMPORARY_ENCHANT)) {
                AncientStatusFx.burst(victim, spell, AncientSpellFx.Phase.HIT, owner.getEyePosition(), victim.getBoundingBox().getCenter(), owner.getId(), .35f, 6);
            }
        }
        finally { secondary = previous; }
    }

    private static void defer(ServerLevel level, Runnable hit) {
        var queue = DELAYED.computeIfAbsent(level, key -> new ArrayList<>());
        if (queue.size() < 256) queue.add(hit);
    }

    private static void shieldVisual(LivingEntity caster, Shield shield, int removed) {
        var at = caster.position();
        AncientStatusFx.emit(caster, AncientSpell.ORBITING_WARD, AncientSpellFx.Phase.UPDATE, shield.visual,
                at, at, caster.getId(), shield.hits.size(), shield.rate, removed + 1);
    }

    private static void markVisual(LivingEntity target, Mark mark, long now) {
        AncientStatusFx.emit(target, AncientSpell.DEATH_MARK, AncientSpellFx.Phase.UPDATE, mark.visual,
                target.position(), target.position(), mark.owner.getId(), 0, 0, (int)(mark.end - now));
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        var queue = DELAYED.remove(level);
        if (queue != null) queue.forEach(Runnable::run);
        long now = level.getGameTime();
        for (var entity : List.copyOf(STATES.keySet())) {
            if (entity.level() != level) continue;
            var status = STATES.get(entity);
            if (status == null) continue;
            if (!entity.isAlive() || entity.isRemoved()) { clear(entity); continue; }
            baneFeedback(entity, status, now);
            status.visuals.entrySet().removeIf(entry -> {
                var aura = entry.getValue();
                if (aura.expiry() <= now) {
                    if (entry.getKey() == AncientSpell.GOLDEN_STASIS) return false;
                    AncientStatusFx.stop(entity, entry.getKey(), aura.id());
                    return true;
                }
                if ((now + aura.id()) % 12 == 0) aura(entity, entry.getKey(), aura, now, AncientSpellFx.Phase.UPDATE);
                return false;
            });
            if (status.slow != 0 && status.slow <= now) {
                var modifier = entity.getAttribute(Attributes.MOVEMENT_SPEED);
                if (modifier != null) modifier.removeModifier(SLOW_ID);
                status.slow = 0;
            }
            if (status.stasis > 0 && status.stasis <= now) {
                status.stasis = 0;
                float before = entity.getHealth();
                entity.heal(4 * status.stasisPower);
                Aura aura = status.visuals.remove(AncientSpell.GOLDEN_STASIS);
                if (aura != null) {
                    Vec3 feet = entity.position();
                    AncientStatusFx.emit(entity, AncientSpell.GOLDEN_STASIS, AncientSpellFx.Phase.END, aura.id(),
                            feet, feet, aura.caster(), entity.getHealth() > before ? 1 : 0, 0, 0);
                }
                if (entity instanceof ServerPlayer player) AncientCastRuntime.endCooldown(player, AncientSpell.GOLDEN_STASIS);
            }
            if (stopped(status, now) && status.frozen != null) {
                if (entity instanceof Mob mob) { mob.getNavigation().stop(); mob.setTarget(null); }
                entity.setDeltaMovement(Vec3.ZERO);
                if (entity.distanceToSqr(status.frozen) > .0004) {
                    if (entity instanceof ServerPlayer player) player.connection.teleport(status.frozen.x, status.frozen.y, status.frozen.z, player.getYRot(), player.getXRot());
                    else entity.moveTo(status.frozen.x, status.frozen.y, status.frozen.z, entity.getYRot(), entity.getXRot());
                }
            }
            if (status.crawl > now && !entity.isShiftKeyDown() && (entity.horizontalCollision || againstWall(entity))) {
                entity.setDeltaMovement(entity.getDeltaMovement().x, .21, entity.getDeltaMovement().z);
                entity.fallDistance = 0;
                entity.hurtMarked = true;
            }
            if (status.shield != null && entity instanceof ServerPlayer player) {
                if (status.shield.expiry <= now) {
                    AncientStatusFx.stop(entity, AncientSpell.ORBITING_WARD, status.shield.visual);
                    status.shield = null;
                } else if (now % 4 == 0) shieldVisual(player, status.shield, -1);
            }
            if (status.chain != null) {
                var chain = status.chain;
                if (!chain.valid(entity, now)) {
                    status.chain = null;
                    for (int index = 0; index < chain.links.length; index++) {
                        if (chain.rendered[index]) AncientStatusFx.stop(entity, AncientSpell.SOUL_CHAIN, chain.links[index]);
                        chain.rendered[index] = false;
                    }
                }
                else if (now % 4 == 0 && entity == leader(chain)) refreshChain(chain);
            }
            if (status.mark != null) {
                var mark = status.mark;
                if (mark.end <= now) {
                    status.mark = null;
                    if (mark.damage > 0) hitSecondary(mark.owner, entity, AncientSpell.DEATH_MARK, mark.damage);
                    AncientStatusFx.stop(entity, AncientSpell.DEATH_MARK, mark.visual);
                    AncientStatusFx.burst(entity, AncientSpell.DEATH_MARK, AncientSpellFx.Phase.HIT, entity.position(), entity.position(), mark.owner.getId(), .3f, 6);
                } else if (now % 5 == 0) markVisual(entity, mark, now);
            }
            if (status.tracking != null && entity instanceof ServerPlayer player) {
                var tracking = status.tracking;
                if (tracking.expires() <= now || !tracking.target().isAlive() || tracking.target().level() != level
                        || !AncientTargeting.hostile(player, tracking.target())) status.tracking = null;
                else if (now % 5 == 0) for (var ally : level.players()) {
                    if ((ally == player || player.isAlliedTo(ally)) && ally.distanceToSqr(tracking.target()) < 96 * 96) {
                        Vec3 point = tracking.target().position();
                        AncientStatusFx.packet(tracking.target(), AncientSpell.TRACKING_MARK, AncientSpellFx.Phase.UPDATE,
                                tracking.visual(), point, point, player.getId(), 0, 0, 10).sendTo(ally);
                    }
                }
            }
            if (status.reveal > now && entity instanceof ServerPlayer player) {
                if ((status.reveal - now) % 24 == 8 && status.reveal - now < 80)
                    AncientStatusFx.packet(player, AncientSpell.ECHO_SCOUT, AncientSpellFx.Phase.PULSE, AncientSpellFx.nextInstance(),
                            player.position(), player.position(), player.getId(), (float)status.radius, 0, 12).sendTo(player);
                if (now % 6 == 0) for (var other : AncientFields.targets(player, player.position(), status.radius, 24,
                        target -> target != player && !(target instanceof Player) && !target.isInvisible()))
                    reveal(player, other, AncientSpell.ECHO_SCOUT, 11);
            }
            if (!status.bonusHit.isEmpty()) status.bonusHit.values().removeIf(expiry -> expiry <= now);
            if (status.inactive(now)) STATES.remove(entity);
        }
    }

    private static void reveal(ServerPlayer observer, LivingEntity target, AncientSpell spell, int ticks) {
        Vec3 at = target.position();
        AncientStatusFx.packet(target, spell, AncientSpellFx.Phase.UPDATE, 0, at, at, observer.getId(),
                0, 0, AncientStatusFx.OUTLINE_ONLY | ticks).sendTo(observer);
    }

    @SubscribeEvent
    public static void unload(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof LivingEntity entity) clear(entity);
    }

    @SubscribeEvent
    public static void unloadLevel(net.minecraftforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            DELAYED.remove(level);
        }
    }

    static void clearServerState() {
        DELAYED.clear();
        STATES.clear();
        secondary = false;
    }

    private static void clear(LivingEntity entity) {
        var status = STATES.remove(entity);
        if (status == null) return;
        var modifier = entity.getAttribute(Attributes.MOVEMENT_SPEED);
        if (modifier != null) modifier.removeModifier(SLOW_ID);
        if (entity.level() instanceof ServerLevel level) {
            if (status.shield != null) AncientStatusFx.stop(entity, AncientSpell.ORBITING_WARD, status.shield.visual);
            status.visuals.forEach((spell, aura) -> AncientStatusFx.stop(entity, spell, aura.id()));
            if (status.mark != null) AncientStatusFx.stop(entity, AncientSpell.DEATH_MARK, status.mark.visual);
        }
    }
}
