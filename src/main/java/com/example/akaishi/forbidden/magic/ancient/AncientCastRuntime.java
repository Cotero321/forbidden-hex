package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.forge.CodexReadingProgress;
import com.example.akaishi.forbidden.magic.MagicAttributes;
import com.example.akaishi.forbidden.magic.MagicState;
import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.cast.MagicCastManager;
import com.example.akaishi.forbidden.magic.cast.MagicPayment;
import com.example.akaishi.forbidden.magic.cast.PaymentReceipt;
import com.example.akaishi.forbidden.magic.rework.ExactValue;
import com.example.akaishi.forbidden.magic.rework.LegacyResourceProjection;
import com.example.akaishi.forbidden.magic.rework.ReworkCooldownLedger;
import com.example.akaishi.forbidden.magic.rework.ReworkDamageTypes;
import com.example.akaishi.forbidden.magic.rework.ReworkServerSessions;
import com.example.akaishi.forbidden.magic.rework.ReworkWandProfile;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.magic.table.MagicSource;
import com.example.akaishi.forbidden.wand.WandItem;
import com.example.akaishi.forbidden.wand.WandModifiers;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.math.BigInteger;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
public final class AncientCastRuntime {
    private static final String STATE = "ForbiddenHexAncient";
    private static final String REBIRTH = "RebirthUntil";
    private static final String REBIRTH_COOLDOWN = "RebirthCooldown";
    private static final String INVULNERABLE = "RebirthInvulnerableUntil";
    private static final String ANTIDOTE = "ForbiddenHexAncientAntidote";
    private static final String MIRE = "ForbiddenHexAncientMire";
    private static final String FRACTURE = "ForbiddenHexAncientFracture";
    public static final int FLASH_WINDUP_TICKS = 30;
    public static final int FLASH_BEAM_TICKS = 20;
    private static final UUID MIRE_ID = UUID.fromString("c8386a3c-1464-4998-b233-724a1497388c");
    private static final UUID FRACTURE_ID = UUID.fromString("92dcb4dc-f9ad-4b6f-9ddd-63baca0de7dd");
    private static final Map<ServerPlayer, Pending> WINDUPS = new IdentityHashMap<>();
    private static final Map<ServerPlayer, Integer> REBIRTH_VISUALS = new IdentityHashMap<>();

    /** 停服后统一清理远古法术全子系统的服务端瞬态会话、领域、屏障与追踪表。 */
    public static void clearAllServerState() {
        WINDUPS.clear();
        REBIRTH_VISUALS.clear();
        AncientBladeWave.clearServerState();
        AncientChannels.clearServerState();
        AncientFields.clearServerState();
        AncientMinions.clearServerState();
        AncientScreens.clearServerState();
        AncientStanceBlade.clearServerState();
        AncientStatuses.clearServerState();
        AncientTerrain.clearServerState();
        AncientTreasure.clearServerState();
    }

    private record Plan(AncientSpell spell, float power, BigInteger price, int cooldown, int windup, float cooldownFactor) { }
    private record Pending(ServerLevel level, InteractionHand hand, ItemStack wand, ItemStack core,
                           Plan plan, long end, int selected, Vec3 anchor, int visual, String parts, Vec3 flashDirection) { }

    private AncientCastRuntime() { }

    public static boolean busy(ServerPlayer caster) { return WINDUPS.containsKey(caster) || AncientChannels.active(caster); }

    public static boolean cast(ServerPlayer caster, InteractionHand hand, ItemStack wand, ItemStack core) {
        var spell = AncientSpellCoreItem.spell(core);
        if (spell == null || caster.getServer() == null || !caster.getServer().isSameThread()) return false;
        if (AncientStatuses.castBlocked(caster) || !bound(caster, hand, wand, core) || !WandModifiers.validWand(wand))
            return reject(caster, hand, spell, "invalid");
        if (busy(caster) || MagicCastManager.isCasting(caster)) return reject(caster, hand, spell, "busy");
        long now = now(caster);
        CompoundTag stored = state(caster);
        settleExpiry(stored, now);
        if (stored.getLong(cdKey(spell)) > now || spell == AncientSpell.REBIRTH && stored.getLong(REBIRTH) > now)
            return reject(caster, hand, spell, "cooldown");
        Plan plan;
        try {
            var parts = ReworkWandProfile.of(WandItem.tipId(wand), WandItem.handleId(wand), WandItem.coreId(wand));
            var effect = parts.effect(spell.effectProfile(), spell.source().id(), spell.ink(), false);
            var cdFactor = effect.cooldownFactor().multiply(gearValue(MagicAttributes.cooldownMultiplier(caster)));
            int cooldown = Math.max(spell.minimumCooldownTicks(), cdFactor.multiply(spell.cooldownTicks()).ceilPriceIntExact());
            int windup = switch (spell) {
                case GREATER_HEAL -> effect.windupFactor().multiply(gearValue(MagicAttributes.castTimeMultiplier(caster)))
                        .multiply(30).ceilPriceIntExact();
                case ULTIMATE_FLASH -> FLASH_WINDUP_TICKS;
                default -> 0;
            };
            var output = effect.wandOutputFactor().multiply(gearValue(Math.max(.05f, 1 + totalSpellPower(caster, parts))));
            var cost = effect.wordCostFactors().partFactor();
            if (spell.source().isMana()) cost = cost.multiply(gearValue(MagicAttributes.manaCostMultiplier(caster)));
            plan = new Plan(spell, LegacyResourceProjection.projectForDisplay(output),
                    ExactValue.of(spell.price()).multiply(cost).ceilNonNegativePrice().max(BigInteger.ONE),
                    cooldown, windup, LegacyResourceProjection.projectForDisplay(cdFactor));
        } catch (IllegalArgumentException | ArithmeticException invalid) {
            return reject(caster, hand, spell, "invalid");
        }
        if (plan.windup() > 0) {
            int id = AncientSpellFx.nextInstance();
            Vec3 anchor = caster.position();
            var pending = new Pending(caster.serverLevel(), hand, wand, core.copy(), plan, now + plan.windup(),
                    caster.getInventory().selected, anchor, id, partsKey(wand),
                    spell == AncientSpell.ULTIMATE_FLASH ? caster.getLookAngle() : null);
            WINDUPS.put(caster, pending);
            windup(caster, pending, AncientSpellFx.Phase.BEGIN, now);
            return true;
        }
        return commit(caster, hand, wand, core, plan, now, null);
    }

    private static boolean commit(ServerPlayer caster, InteractionHand hand, ItemStack wand, ItemStack core, Plan plan, long now,
                                  Vec3 flashDirection) {
        MagicState magic = MagicStates.state(caster);
        var spell = plan.spell();
        if (magic == null || !bound(caster, hand, wand, core) || MagicCastManager.isCasting(caster))
            return reject(caster, hand, spell, "invalid");
        CompoundTag stored = state(caster);
        settleExpiry(stored, now);
        if (stored.getLong(cdKey(spell)) > now || spell == AncientSpell.REBIRTH && stored.getLong(REBIRTH) > now)
            return reject(caster, hand, spell, "cooldown");
        float power = plan.power();
        double range = switch (spell) {
            case REPULSE, PULL, ARMOR_SPLINTER -> spell.aimedTargetRange();
            case BIND_FEET -> Math.min(24, 12 * (1 + .5 * (power - 1)));
            default -> 0;
        };
        LivingEntity target = range > 0 ? AncientTargeting.aimed(caster, range) : null;
        if (range > 0 && target == null) return reject(caster, hand, spell, "no_target");
        if (spell == AncientSpell.MEND && caster.getHealth() >= caster.getMaxHealth()) return reject(caster, hand, spell, "no_target");
        var beam = flashDirection == null ? null : AncientTargeting.flash(caster, flashDirection, true);
        var healing = spell == AncientSpell.GREATER_HEAL ? caster.level().getEntitiesOfClass(LivingEntity.class,
                new AABB(caster.position(), caster.position()).inflate(4), candidate -> candidate.isAlive()
                        && candidate.getHealth() < candidate.getMaxHealth() && candidate.distanceToSqr(caster) <= 16
                        && (candidate == caster || candidate.isAlliedTo(caster) || caster.isAlliedTo(candidate))) : java.util.List.<LivingEntity>of();
        if (spell == AncientSpell.GREATER_HEAL && healing.isEmpty()) return reject(caster, hand, spell, "no_target");
        boolean baseSpell = switch (spell) {
            case ANTIDOTE, REPULSE, PULL, ARMOR_SPLINTER, BIND_FEET, MEND, ULTIMATE_FLASH, GREATER_HEAL, REBIRTH -> true;
            default -> false;
        };
        boolean placesBlocks = spell == AncientSpell.FROST_BRIDGE || spell == AncientSpell.BULWARK;
        var placement = placesBlocks ? AncientTerrain.preparePlacement(caster, spell, power) : null;
        var action = spell == AncientSpell.COMBAT_STANCE && !AncientStanceBlade.locked(caster)
                ? (AncientActions.Action) () -> AncientStanceBlade.start(caster, hand, wand, power, plan.cooldownFactor())
                : baseSpell || placesBlocks ? null : AncientActions.prepare(caster, spell, power, hand);
        var channel = spell.channel() ? AncientChannels.prepare(caster, spell, power, plan.price(), hand, wand, core) : null;
        if (!baseSpell && action == null && channel == null && placement == null)
            return reject(caster, hand, spell, "no_target");
        String partsBefore = partsKey(wand);
        var cooldowns = magic.reworkCooldowns();
        var ticket = cooldowns.reserveShared(now, ReworkCooldownLedger.GcdMode.NORMAL);
        if (ticket == null) return reject(caster, hand, spell, "cooldown");
        try {
            ServerLevel world = caster.serverLevel();
            var sigil = spell == AncientSpell.SAVING_SIGIL ? null : activeSigil(caster);
            BigInteger quote = applySigil(plan.price(), sigil);
            PaymentReceipt receipt = MagicPayment.payQuoted(caster, spell.source(), quote, account(wand, magic, spell.source()));
            if (receipt == null) return reject(caster, hand, spell, "resources");
            BooleanSupplier validCast = () -> caster.serverLevel() == world && !caster.hasDisconnected()
                    && bound(caster, hand, wand, core) && partsBefore.equals(partsKey(wand))
                    && !AncientStatuses.castBlocked(caster) && !MagicCastManager.isCasting(caster)
                    && (channel == null || AncientChannels.validTarget(caster, channel));
            BooleanSupplier authorize = () -> validCast.getAsBoolean() && cooldowns.commitReserved(ticket);
            boolean authorized = false;
            try {
                // Keep the cooldown reservation pending during Forge placement callbacks.
                authorized = placement == null ? authorize.getAsBoolean()
                        : validCast.getAsBoolean() && placement.install(caster, authorize);
            } finally {
                if (!authorized) MagicPayment.refund(caster, receipt, 1);
            }
            if (!authorized) return reject(caster, hand, spell, "invalid");
            CodexReadingProgress.mark(caster, "ancient_cast");
            consumeSigil(caster, sigil, hand);
            if (spell != AncientSpell.REBIRTH) {
                int delayed = switch (spell) { case GOLDEN_STASIS -> AncientStatusFx.STASIS_TICKS; case SANCTUARY -> 120;
                    case FLAME_BREATH -> 80; case LIFE_SIPHON -> 100; case DISINTEGRATION_RAY -> 50; case SHIELD_SPLINTER -> 10; case IMPERIUS -> 160; case VEX_SUMMON -> 300; default -> 0; };
                stored.putLong(cdKey(spell), now + plan.cooldown() + delayed);
                if (delayed > 0 || spell == AncientSpell.COMBAT_STANCE) stored.putInt("Deferred_" + spell.id(), plan.cooldown());
            }
            switch (spell) {
                case MEND -> {
                    heal(caster, hand, spell, caster, 4f * power);
                }
                case ANTIDOTE -> {
                    boolean purged = caster.removeEffect(MobEffects.POISON);
                    caster.getPersistentData().putLong(ANTIDOTE, now + Math.round(20 * Math.min(6f, 2f * power)));
                    vital(caster, hand, spell, caster, AncientSpellFx.Phase.HIT, AncientSpellFx.nextInstance(), 14, purged ? 1 : 0);
                }
                case REPULSE, PULL, ARMOR_SPLINTER, BIND_FEET -> {
                    if (!strike(caster, hand, spell, target, power, now)) return true;
                }
                case ULTIMATE_FLASH -> {
                    LivingEntity flashTarget = beam.target();
                    boolean flashHit = flashTarget != null && AncientTargeting.hostile(caster, flashTarget)
                            && flashTarget.hurt(ReworkDamageTypes.source(world, caster, spell.ink()), 40 * power);
                    int flashId = AncientSpellFx.nextInstance();
                    long visualTick = world.getGameTime();
                    new AncientSpellFx(spell, AncientSpellFx.Phase.BEGIN, flashId, visualTick, caster.getId(), hand,
                            beam.from(), beam.to(), -1, AncientTargeting.FLASH_WIDTH, FLASH_BEAM_TICKS, 0).send(world);
                    if (flashHit && flashTarget != null && !flashTarget.isRemoved() && flashTarget.level() == world) {
                        Vec3 point = chest(flashTarget);
                        new AncientSpellFx(spell, AncientSpellFx.Phase.HIT, flashId, visualTick, caster.getId(), hand,
                                point, point, flashTarget.getId(), 0, 0, 0).send(world);
                    }
                    if (beam.wallFace() != null) {
                        Vec3 point = beam.wallPoint();
                        Vec3 normal = Vec3.atLowerCornerOf(beam.wallFace().getNormal());
                        new AncientSpellFx(spell, AncientSpellFx.Phase.HIT, flashId, visualTick, caster.getId(), hand,
                                point, point.add(normal), -1, 1.2f, 0, 0).send(world);
                    }
                }
                case GREATER_HEAL -> {
                    for (LivingEntity ally : healing) if (ally.isAlive() && ally.level() == world && ally.distanceToSqr(caster) <= 16)
                        heal(caster, hand, spell, ally, 12 * power);
                }
                case REBIRTH -> {
                    int protection = Math.round(20 * Math.min(180, 60 * power));
                    stored.putLong(REBIRTH, now + protection);
                    stored.putInt(REBIRTH_COOLDOWN, plan.cooldown());
                    caster.displayClientMessage(Component.translatable("spell.forbidden_hex.ancient.rebirth.armed", protection / 20), true);
                    refreshRebirth(caster, stored, now);
                }
                case FROST_BRIDGE, BULWARK -> placement.finish();
                default -> { if (channel != null) AncientChannels.start(caster, channel); else action.apply(); }
            }
            Vec3 origin = caster.getEyePosition();
            new AncientSpellFx(spell, AncientSpellFx.Phase.COMMIT, AncientSpellFx.nextInstance(), world.getGameTime(),
                    caster.getId(), hand, origin, origin, -1, 0, 0, AncientSpellFx.OUTLET_SIGNATURE).send(world);
            return true;
        } finally {
            cooldowns.abortReservation(ticket);
        }
    }

    private static boolean strike(ServerPlayer caster, InteractionHand hand, AncientSpell spell, LivingEntity target, float power, long now) {
        if (target.level() != caster.level() || !AncientTargeting.hostile(caster, target))
            return reject(caster, hand, spell, "no_target");
        Vec3 hit = chest(target);
        if (spell == AncientSpell.BIND_FEET) {
            if (!applyModifier(target, Attributes.MOVEMENT_SPEED, MIRE_ID, MIRE, -.5, AttributeModifier.Operation.MULTIPLY_TOTAL, now + 60))
                return resist(caster, hand, spell, target, hit);
        } else {
            boolean armorFractured = false;
            float damage = spell == AncientSpell.REPULSE ? 4 : spell == AncientSpell.PULL ? 3 : 6;
            boolean applied = target.hurt(ReworkDamageTypes.source(caster.serverLevel(), caster, spell.ink()), damage * power);
            if (!applied) return resist(caster, hand, spell, target, hit);
            if (target.isAlive() && !target.isRemoved() && target.level() == caster.level()) {
                if (spell == AncientSpell.ARMOR_SPLINTER) {
                    armorFractured = applyModifier(target, Attributes.ARMOR, FRACTURE_ID, FRACTURE, -3,
                            AttributeModifier.Operation.ADDITION, now + 120);
                } else {
                    Vec3 separation = target.position().subtract(caster.position()).multiply(1, 0, 1);
                    Vec3 delta = separation.normalize();
                    if (spell == AncientSpell.PULL) delta = delta.scale(-Math.min(3, Math.max(0, separation.length() - 1)));
                    else delta = delta.scale(4 * (1 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)));
                    Vec3 before = target.position();
                    target.move(MoverType.SELF, delta);
                    if (target instanceof ServerPlayer moved && before.distanceToSqr(moved.position()) > 1e-8)
                        moved.teleportTo(moved.getX(), moved.getY(), moved.getZ());
                    AncientStrikeFx.hit(caster, hand, spell, target, hit, hit.add(target.position().subtract(before)));
                    return true;
                }
            }
            AncientStrikeFx.hit(caster, hand, spell, target, hit, hit, armorFractured ? 1 : 0);
            return true;
        }
        AncientStrikeFx.hit(caster, hand, spell, target, hit, hit);
        return true;
    }

    private static Vec3 chest(LivingEntity target) {
        return target.position().add(0, target.getBbHeight() * .57, 0);
    }

    private static boolean resist(ServerPlayer caster, InteractionHand hand, AncientSpell spell, LivingEntity target, Vec3 hit) {
        AncientStrikeFx.feedback(caster.serverLevel(), caster, hand, spell, AncientStrikeFx.RESIST, hit, target.getId());
        return false;
    }

    private static void heal(ServerPlayer caster, InteractionHand hand, AncientSpell spell, LivingEntity target, float amount) {
        float before = target.getHealth();
        target.heal(amount);
        float restored = target.getHealth() - before;
        if (restored > 0) vital(caster, hand, spell, target, AncientSpellFx.Phase.HIT, AncientSpellFx.nextInstance(), 12, Math.min(64f, restored));
    }

    private static void vital(ServerPlayer caster, InteractionHand hand, AncientSpell spell, LivingEntity target,
                              AncientSpellFx.Phase phase, int instance, float ticks, float amount) {
        var point = target.position();
        new AncientSpellFx(spell, phase, instance, caster.level().getGameTime(), caster.getId(), hand,
                point, point, target.getId(), ticks, amount, 0).send(caster.serverLevel());
    }

    private static void refreshRebirth(ServerPlayer caster, CompoundTag data, long now) {
        long protectedUntil = data.getLong(INVULNERABLE);
        long remaining = Math.max(protectedUntil, data.getLong(REBIRTH)) - now;
        if (remaining <= 0) {
            stopRebirth(caster);
            return;
        }
        int instance = REBIRTH_VISUALS.computeIfAbsent(caster, ignored -> AncientSpellFx.nextInstance());
        vital(caster, InteractionHand.MAIN_HAND, AncientSpell.REBIRTH, caster, AncientSpellFx.Phase.UPDATE,
                instance, Math.min(24, remaining), protectedUntil > now ? 1 : 0);
    }

    private static void stopRebirth(ServerPlayer caster) {
        Integer instance = REBIRTH_VISUALS.remove(caster);
        if (instance != null) vital(caster, InteractionHand.MAIN_HAND, AncientSpell.REBIRTH, caster,
                AncientSpellFx.Phase.STOP, instance, 0, 0);
    }

    private static boolean applyModifier(LivingEntity target, Attribute attribute, UUID id, String key,
                                      double amount, AttributeModifier.Operation operation, long expiry) {
        var value = target.getAttribute(attribute);
        if (value == null) return false;
        value.removeModifier(id);
        value.addTransientModifier(new AttributeModifier(id, key, amount, operation));
        target.getPersistentData().putLong(key, expiry);
        return true;
    }

    @SubscribeEvent
    public static void tickPlayer(TickEvent.PlayerTickEvent tick) {
        if (tick.phase != TickEvent.Phase.END || !(tick.player instanceof ServerPlayer caster)) return;
        long now = now(caster);
        if (caster.getPersistentData().contains(STATE)) {
            var data = state(caster);
            settleExpiry(data, now);
            if (now % 20 == 0) refreshRebirth(caster, data, now);
        }
        Pending pending = WINDUPS.get(caster);
        if (pending == null) return;
        if (!bound(caster, pending.hand(), pending.wand(), pending.core()) || caster.serverLevel() != pending.level()
                || caster.getInventory().selected != pending.selected() || MagicCastManager.isCasting(caster)
                || AncientStatuses.castBlocked(caster) || !pending.parts().equals(partsKey(pending.wand()))
                || caster.distanceToSqr(pending.anchor()) > .16) {
            interrupt(caster);
        } else if (pending.end() <= now) {
            WINDUPS.remove(caster);
            boolean completed = commit(caster, pending.hand(), pending.wand(), pending.core(), pending.plan(), now,
                    pending.flashDirection());
            windup(caster, pending, completed ? AncientSpellFx.Phase.END : AncientSpellFx.Phase.STOP, now);
        } else if (now % (pending.flashDirection() == null ? 10 : 3) == 0) {
            windup(caster, pending, AncientSpellFx.Phase.UPDATE, now);
        }
    }

    @SubscribeEvent
    public static void tickLiving(LivingEvent.LivingTickEvent event) {
        var entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel server)) return;
        var data = entity.getPersistentData();
        if (!data.contains(FRACTURE) && !data.contains(MIRE)) return;
        long now = server.getServer().overworld().getGameTime();
        expire(entity, Attributes.ARMOR, FRACTURE_ID, FRACTURE, now, -3, AttributeModifier.Operation.ADDITION);
        expire(entity, Attributes.MOVEMENT_SPEED, MIRE_ID, MIRE, now, -.5, AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    private static void expire(LivingEntity target, Attribute attribute, UUID id, String key, long now,
                               double amount, AttributeModifier.Operation operation) {
        var data = target.getPersistentData();
        if (!data.contains(key)) return;
        long expiry = data.getLong(key);
        var value = target.getAttribute(attribute);
        if (expiry <= now) {
            if (value != null) value.removeModifier(id);
            data.remove(key);
        } else if (value != null && value.getModifier(id) == null) {
            value.addTransientModifier(new AttributeModifier(id, key, amount, operation));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void potion(MobEffectEvent.Applicable event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getEffectInstance().getEffect() == MobEffects.POISON
                && player.getPersistentData().getLong(ANTIDOTE) > now(player)) event.setResult(Event.Result.DENY);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void revive(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!player.getPersistentData().contains(STATE)) return;
        CompoundTag stored = state(player);
        long tick = now(player);
        settleExpiry(stored, tick);
        if (stored.getLong(REBIRTH) <= tick || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        finishRebirth(stored, tick);
        stored.putLong(INVULNERABLE, tick + 60);
        event.setCanceled(true);
        player.setHealth(player.getMaxHealth());
        player.setAbsorptionAmount(Math.max(player.getAbsorptionAmount(), 40));
        visual(player, AncientSpell.REBIRTH, AncientCastFx.Kind.REBIRTH, player.position(), player.position(), 2.4f, 24);
        vital(player, InteractionHand.MAIN_HAND, AncientSpell.REBIRTH, player, AncientSpellFx.Phase.HIT,
                AncientSpellFx.nextInstance(), 24, 0);
        refreshRebirth(player, stored, tick);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void protect(LivingAttackEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.getPersistentData().contains(STATE)
                && state(player).getLong(INVULNERABLE) > now(player)
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) { stopRebirth(player); interrupt(player); }
    }

    @SubscribeEvent
    public static void changeWorld(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) { REBIRTH_VISUALS.remove(player); interrupt(player); }
    }

    @SubscribeEvent
    public static void clonePlayer(PlayerEvent.Clone event) {
        if (!(event.getOriginal() instanceof ServerPlayer original) || !(event.getEntity() instanceof ServerPlayer replacement)) return;
        stopRebirth(original);
        interrupt(original);
        if (!original.getPersistentData().contains(STATE)) return;
        var copied = state(original).copy();
        if (event.isWasDeath()) {
            if (copied.contains(REBIRTH)) finishRebirth(copied, now(replacement));
            copied.remove(INVULNERABLE);
        }
        replacement.getPersistentData().put(STATE, copied);
    }

    public static void releaseChannel(ServerPlayer caster) { AncientChannels.interrupt(caster); }

    public static void interrupt(ServerPlayer caster) {
        AncientChannels.interrupt(caster);
        var pending = WINDUPS.remove(caster);
        if (pending != null) {
            windup(caster, pending, AncientSpellFx.Phase.STOP, now(caster));
            AncientStrikeFx.feedback(pending.level(), caster, pending.hand(), pending.plan().spell(), AncientStrikeFx.CANCEL,
                    pending.anchor(), -1);
        }
    }

    private static void windup(ServerPlayer caster, Pending pending, AncientSpellFx.Phase phase, long now) {
        int duration = pending.plan().windup();
        int remaining = (int)Math.min(duration, Math.max(0, pending.end() - now));
        if (pending.flashDirection() != null) {
            boolean active = phase == AncientSpellFx.Phase.BEGIN || phase == AncientSpellFx.Phase.UPDATE;
            var line = active ? AncientTargeting.flashPreview(caster, pending.flashDirection()) : null;
            Vec3 start = line == null ? pending.anchor() : line.from();
            Vec3 end = line == null ? start : line.to();
            new AncientSpellFx(AncientSpell.ULTIMATE_FLASH, phase == AncientSpellFx.Phase.BEGIN ? AncientSpellFx.Phase.CHARGE : phase,
                    pending.visual(), pending.level().getGameTime(), caster.getId(), pending.hand(), start, end, -1, remaining, 0, 0)
                    .send(pending.level());
            return;
        }
        float progress = 1f - remaining / (float) duration;
        new AncientSpellFx(pending.plan().spell(), phase, pending.visual(), pending.level().getGameTime(), caster.getId(),
                pending.hand(), pending.anchor(), pending.anchor(), -1, progress, 1f / duration, AncientStrikeFx.STRIKE).send(pending.level());
    }

    public record Sigil(long expiry, int basisPoints) { }

    static void savingSigil(ServerPlayer caster, float power) {
        var stored = state(caster);
        stored.putLong("SigilDeadline", now(caster) + 160);
        stored.putInt("SigilDiscount", Math.round(10000 * Math.min(.35f, .20f + .10f * Math.max(0, power - 1))));
    }

    public static Sigil activeSigil(ServerPlayer caster) {
        if (!caster.getPersistentData().contains(STATE)) return null;
        var stored = state(caster);
        long deadline = stored.getLong("SigilDeadline");
        return deadline > now(caster) ? new Sigil(deadline, stored.getInt("SigilDiscount")) : null;
    }

    public static BigInteger applySigil(BigInteger price, Sigil sigil) {
        if (sigil == null || price.signum() <= 0) return price;
        int discount = Math.max(0, Math.min(3500, sigil.basisPoints()));
        return price.multiply(BigInteger.valueOf(10000 - discount)).add(BigInteger.valueOf(9999)).divide(BigInteger.valueOf(10000));
    }

    public static void consumeSigil(ServerPlayer caster, Sigil sigil, InteractionHand hand) {
        if (sigil == null || !sigil.equals(activeSigil(caster))) return;
        var stored = state(caster);
        stored.remove("SigilDeadline");
        stored.remove("SigilDiscount");
        AncientFields.spendSigil(caster, hand);
    }

    static void endCooldown(ServerPlayer caster, AncientSpell spell) {
        var stored = state(caster);
        String key = "Deferred_" + spell.id();
        if (!stored.contains(key)) return;
        stored.putLong(cdKey(spell), now(caster) + stored.getInt(key));
        stored.remove(key);
    }

    private static ExactValue gearValue(float factor) {
        return LegacyResourceProjection.importFiniteFloat(factor);
    }

    static String partsKey(ItemStack wand) {
        return WandItem.tipId(wand) + '|' + WandItem.handleId(wand) + '|' + WandItem.coreId(wand);
    }

    private static void settleExpiry(CompoundTag data, long now) {
        long deadline = data.getLong(REBIRTH);
        if (deadline > 0 && deadline <= now) finishRebirth(data, deadline);
        if (data.contains(INVULNERABLE) && data.getLong(INVULNERABLE) <= now) data.remove(INVULNERABLE);
    }

    private static void finishRebirth(CompoundTag data, long at) {
        data.putLong(cdKey(AncientSpell.REBIRTH), at + Math.max(6000, data.getInt(REBIRTH_COOLDOWN)));
        data.remove(REBIRTH);
        data.remove(REBIRTH_COOLDOWN);
    }

    static PaymentReceipt.CarrierAccount account(ItemStack wand, MagicState state, MagicSource source) {
        var cap = LegacyResourceProjection.importFiniteFloat(WandModifiers.extraPoolCapacity(WandItem.parts(wand), state.poolCapacity(source), source));
        return new PaymentReceipt.CarrierAccount() {
            public ItemStack carrier() { return wand; }
            public boolean supportsExactBalance() { return true; }
            public float available() { return LegacyResourceProjection.projectForDisplay(availableExact()); }
            public ExactValue availableExact() { return WandItem.extraExact(wand, source).min(cap); }
            public void setBalanceExact(ExactValue amount) { WandItem.setExtraExact(wand, source, amount.clamp(ExactValue.ZERO, cap)); }
            public void setBalance(float amount) { setBalanceExact(LegacyResourceProjection.importFiniteFloat(amount)); }
        };
    }

    static boolean bound(ServerPlayer player, InteractionHand hand, ItemStack wand, ItemStack core) {
        return player.getServer() != null && player.getServer().isSameThread() && player.isAlive() && !player.isRemoved()
                && !player.isSpectator() && player.getItemInHand(hand) == wand && wand.getCount() == 1
                && ItemStack.isSameItemSameTags(core, WandItem.spell(wand));
    }

    private static CompoundTag state(ServerPlayer caster) {
        var root = caster.getPersistentData();
        if (!root.contains(STATE)) root.put(STATE, new CompoundTag());
        return root.getCompound(STATE);
    }

    private static String cdKey(AncientSpell spell) { return "CD_" + spell.id(); }
    private static long now(ServerPlayer player) { return ReworkServerSessions.clock(player); }

    private static boolean reject(ServerPlayer player, InteractionHand hand, AncientSpell spell, String reason) {
        int mode = switch (reason) {
            case "cooldown" -> AncientStrikeFx.COOLDOWN;
            case "resources" -> AncientStrikeFx.RESOURCES;
            case "no_target" -> AncientStrikeFx.NO_TARGET;
            default -> AncientStrikeFx.INVALID;
        };
        AncientStrikeFx.feedback(player.serverLevel(), player, hand, spell, mode, player.getEyePosition(), -1);
        player.displayClientMessage(Component.translatable("spell.forbidden_hex.ancient.reject." + reason), true);
        return false;
    }

    private static void visual(ServerPlayer caster, AncientSpell spell, AncientCastFx.Kind kind,
                               Vec3 from, Vec3 to, float size, int ticks) {
        new AncientCastFx(kind, from, to, size, MagicInkTable.get(spell.ink()).rgb(), ticks).send(caster.serverLevel());
    }

    /** 法强 = 护甲法强 + 法杖三段部件法强（2026-12-06 部件 v2），共用 MAX_SPELL_POWER 上限。 */
    public static float totalSpellPower(net.minecraft.world.entity.LivingEntity caster, ReworkWandProfile parts) {
        float wand = LegacyResourceProjection.projectForDisplay(parts.spellPower());
        return Math.min((float) MagicAttributes.MAX_SPELL_POWER, MagicAttributes.spellPower(caster) + wand);
    }
}
