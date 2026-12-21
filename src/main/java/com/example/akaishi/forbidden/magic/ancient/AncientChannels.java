package com.example.akaishi.forbidden.magic.ancient;

import com.example.akaishi.forbidden.magic.MagicStates;
import com.example.akaishi.forbidden.magic.cast.MagicPayment;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.math.BigInteger;
import java.util.IdentityHashMap;
import java.util.Map;

/** Each continuation segment settles before any corresponding damage or visual update. */
@Mod.EventBusSubscriber(modid = "forbidden_hex")
final class AncientChannels {
    private static final Map<ServerPlayer, Channel> ACTIVE = new IdentityHashMap<>();

    static void clearServerState() {
        ACTIVE.clear();
    }

    private AncientChannels() { }

    static final class Channel {
        final ServerLevel level;
        final AncientSpell spell;
        final float power;
        final BigInteger price;
        final InteractionHand hand;
        final ItemStack wand;
        final ItemStack core;
        final String parts;
        final Vec3 position;
        final LivingEntity locked;
        final int visual = AncientSpellFx.nextInstance();
        final int selected;
        final int segment, interval, duration;
        final java.util.Set<java.util.UUID> contacted = new java.util.HashSet<>();
        Vec3 direction;
        int age;
        int paidSegments = 1;

        Channel(ServerPlayer caster, AncientSpell spell, float power, BigInteger price, InteractionHand hand,
                ItemStack wand, ItemStack core, LivingEntity locked) {
            this.level = caster.serverLevel();
            this.spell = spell;
            this.power = power;
            this.price = price;
            this.hand = hand;
            this.wand = wand;
            this.core = core.copy();
            this.parts = AncientCastRuntime.partsKey(wand);
            this.position = caster.position();
            this.locked = locked;
            this.direction = caster.getLookAngle();
            this.selected = caster.getInventory().selected;
            this.segment = spell == AncientSpell.DISINTEGRATION_RAY ? 10 : 20;
            this.interval = spell == AncientSpell.DISINTEGRATION_RAY ? 5 : spell == AncientSpell.FLAME_BREATH ? 10 : 20;
            this.duration = spell == AncientSpell.DISINTEGRATION_RAY ? 50 : spell == AncientSpell.FLAME_BREATH ? 80 : 100;
        }
    }

    static Channel prepare(ServerPlayer caster, AncientSpell spell, float power, BigInteger price, InteractionHand hand,
                           ItemStack wand, ItemStack core) {
        var victim = spell == AncientSpell.LIFE_SIPHON ? AncientTargeting.aimed(caster, 10) : null;
        return spell == AncientSpell.LIFE_SIPHON && victim == null ? null : new Channel(caster, spell, power, price, hand, wand, core, victim);
    }

    static void start(ServerPlayer caster, Channel channel) {
        ACTIVE.put(caster, channel);
        caster.startUsingItem(channel.hand);
        pulse(caster, channel);
    }

    static boolean active(ServerPlayer caster) { return ACTIVE.containsKey(caster); }

    static void interrupt(ServerPlayer caster) {
        Channel channel = ACTIVE.remove(caster);
        if (channel == null) return;
        if (caster.getUseItem() == channel.wand) caster.stopUsingItem();
        signal(caster, channel, AncientSpellFx.Phase.STOP, channel.position, channel.position, -1, false);
        AncientCastRuntime.endCooldown(caster, channel.spell);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer caster)) return;
        var channel = ACTIVE.get(caster);
        if (channel == null) return;
        if (!valid(caster, channel) || ++channel.age >= channel.duration) { interrupt(caster); return; }
        if (channel.age >= channel.paidSegments * channel.segment) {
            var magic = MagicStates.state(caster);
            if (magic == null) { interrupt(caster); return; }
            var receipt = MagicPayment.payQuoted(caster, channel.spell.source(), channel.price,
                    AncientCastRuntime.account(channel.wand, magic, channel.spell.source()));
            if (receipt == null) { interrupt(caster); return; }
            if (!valid(caster, channel) || ACTIVE.get(caster) != channel) {
                MagicPayment.refund(caster, receipt, 1);
                interrupt(caster);
                return;
            }
            channel.paidSegments++;
        }
        if (channel.age % channel.interval == 0) pulse(caster, channel);
    }

    private static boolean valid(ServerPlayer caster, Channel channel) {
        if (caster.serverLevel() != channel.level || !AncientCastRuntime.bound(caster, channel.hand, channel.wand, channel.core)
                || !AncientCastRuntime.partsKey(channel.wand).equals(channel.parts) || caster.getInventory().selected != channel.selected
                || !caster.isUsingItem() || caster.getUseItem() != channel.wand || AncientStatuses.castBlocked(caster)) return false;
        if (channel.spell == AncientSpell.DISINTEGRATION_RAY && caster.distanceToSqr(channel.position) > .16) return false;
        return validTarget(caster, channel);
    }

    static boolean validTarget(ServerPlayer caster, Channel channel) {
        LivingEntity target = channel.locked;
        return target == null || target.level() == channel.level && !target.isRemoved()
                && (!(target instanceof ServerPlayer player) || !player.hasDisconnected())
                && AncientTargeting.hostile(caster, target) && caster.distanceToSqr(target) <= 100
                && AncientFields.visible(caster, caster.getEyePosition(), target.getBoundingBox().getCenter());
    }

    private static boolean pulseDamage(ServerPlayer caster, Channel channel, LivingEntity target, float amount) {
        return channel.contacted.add(target.getUUID()) ? AncientFields.hit(caster, target, channel.spell, amount)
                : AncientFields.sequencedHit(caster, target, channel.spell, amount);
    }

    private static void pulse(ServerPlayer caster, Channel channel) {
        var spell = channel.spell;
        Vec3 eye = caster.getEyePosition();
        if (spell == AncientSpell.LIFE_SIPHON) {
            float before = channel.locked.getHealth();
            AncientFields.hit(caster, channel.locked, spell, 3 * channel.power);
            float casterBefore = caster.getHealth();
            caster.heal(Math.max(0, before - channel.locked.getHealth()) * .5f);
            // Bit 0 still means loss of target health. Here p1 is only a bounded receiving cue.
            new AncientSpellFx(spell, AncientSpellFx.Phase.PULSE, channel.visual, channel.level.getGameTime(),
                    caster.getId(), channel.hand, eye, channel.locked.getBoundingBox().getCenter(), channel.locked.getId(),
                    channel.interval, caster.getHealth() > casterBefore ? 1f : 0f,
                    channel.locked.getHealth() < before ? 1 : 0).send(channel.level);
            return;
        }
        if (spell == AncientSpell.DISINTEGRATION_RAY) {
            Vec3 desired = caster.getLookAngle();
            double angle = Math.acos(Math.max(-1, Math.min(1, channel.direction.dot(desired))));
            double max = Math.toRadians(12);
            if (angle > 1e-4 && angle > max) {
                Vec3 perpendicular = desired.subtract(channel.direction.scale(desired.dot(channel.direction))).normalize();
                if (perpendicular.lengthSqr() > 0) channel.direction = channel.direction.scale(Math.cos(max)).add(perpendicular.scale(Math.sin(max))).normalize();
            } else channel.direction = desired;
            var beam = AncientTargeting.beam(caster, channel.direction, 30, .5);
            if (beam.target() != null && pulseDamage(caster, channel, beam.target(), 6 * channel.power))
                AncientStatuses.slow(beam.target(), .20, 8);
            signal(caster, channel, AncientSpellFx.Phase.PULSE, beam.from(), beam.to(),
                    beam.target() == null ? -1 : beam.target().getId(), beam.target() != null || beam.wallPoint() != null);
            return;
        }
        Vec3 facing = caster.getLookAngle();
        Vec3 cap = AncientFields.clip(channel.level, caster, eye, eye.add(facing.scale(8))).getLocation();
        var contacts = new java.util.ArrayList<AncientSpellFx>(2);
        for (var enemy : AncientFields.targets(caster, eye, 8.6, 24, living -> AncientTargeting.hostile(caster, living))) {
            Vec3 point = enemy.getBoundingBox().getCenter();
            Vec3 offset = point.subtract(eye);
            double proj = offset.dot(facing);
            if (proj > 0 && proj <= 8 && offset.lengthSqr() - proj * proj <= .25 * proj * proj
                    && AncientFields.visible(caster, eye, point)) {
                float health = enemy.getHealth(), absorption = enemy.getAbsorptionAmount();
                if (pulseDamage(caster, channel, enemy, 2 * channel.power) && contacts.size() < 2
                        && (enemy.getHealth() < health || enemy.getAbsorptionAmount() < absorption)) {
                    // Present only the opening contact after the visible fire starts to reach the target.
                    // The hit above keeps its original tick. Later pulses run through an established stream.
                    float visualDelay = channel.age == 0 ? (float)Math.ceil(Math.max(0, proj - 1.05) / .74) : 0;
                    contacts.add(new AncientSpellFx(spell, AncientSpellFx.Phase.HIT, AncientSpellFx.nextInstance(),
                            channel.level.getGameTime(), caster.getId(), channel.hand, eye, point, enemy.getId(), visualDelay, 0, 0));
                }
            }
        }
        signal(caster, channel, AncientSpellFx.Phase.PULSE, eye, cap, -1, false);
        contacts.forEach(contact -> contact.send(channel.level));
    }

    private static void signal(ServerPlayer caster, Channel channel, AncientSpellFx.Phase phase,
                               Vec3 from, Vec3 to, int target, boolean contact) {
        new AncientSpellFx(channel.spell, phase, channel.visual, channel.level.getGameTime(), caster.getId(),
                channel.hand, from, to, target, channel.interval, 0, contact ? 1 : 0).send(channel.level);
    }
}
