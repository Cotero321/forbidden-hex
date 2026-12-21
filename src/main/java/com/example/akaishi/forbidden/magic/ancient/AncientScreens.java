package com.example.akaishi.forbidden.magic.ancient;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

@Mod.EventBusSubscriber(modid = "forbidden_hex")
final class AncientScreens {
    private static final Map<ServerLevel, List<Screen>> ACTIVE = new IdentityHashMap<>();

    static void clearServerState() {
        ACTIVE.clear();
    }
    private AncientScreens() { }

    private static final class Screen {
        final ServerPlayer owner;
        final AncientSpell kind;
        final long end;
        final int visual = AncientSpellFx.nextInstance();
        float amount;
        int reflections = 3;
        Screen(ServerPlayer owner, AncientSpell kind, float power) {
            this.owner = owner;
            this.kind = kind;
            this.end = owner.level().getGameTime() + (kind == AncientSpell.WIND_SCREEN ? 80 : 60);
            this.amount = (kind == AncientSpell.WIND_SCREEN ? 12 : 20) * power;
        }
        boolean mirror() { return kind == AncientSpell.MIRROR_WARD; }
        Vec3 normal() { return owner.getLookAngle().normalize(); }
        Vec3 point() { return owner.getEyePosition().add(normal().scale(1.5)).add(0, -.32, 0); }
    }

    static void start(ServerPlayer owner, AncientSpell spell, float power) {
        var level = owner.serverLevel();
        var entries = ACTIVE.computeIfAbsent(level, unused -> new ArrayList<>());
        entries.removeIf(screen -> {
            if (screen.owner != owner || screen.kind != spell) return false;
            screenEvent(level, screen, AncientSpellFx.Phase.STOP, screen.point(), screen.point(), screen.visual);
            return true;
        });
        var screen = new Screen(owner, spell, power);
        entries.add(screen);
        show(level, screen);
    }

    private static void show(ServerLevel level, Screen screen) {
        Vec3 at = screen.point();
        screenEvent(level, screen, AncientSpellFx.Phase.UPDATE, at.add(screen.normal()), at, screen.visual);
    }

    private static void screenEvent(ServerLevel level, Screen screen, AncientSpellFx.Phase phase, Vec3 from, Vec3 to, int instance) {
        if (from.distanceToSqr(to) > 128 * 128) to = from;
        new AncientSpellFx(screen.kind, phase, instance, level.getGameTime(), screen.owner.getId(),
                net.minecraft.world.InteractionHand.MAIN_HAND, from, to, -1, screen.reflections, 0, 0).send(level);
    }

    static float intercept(ServerPlayer shooter, AncientSpell spell, Vec3 from, Vec3 to, float nominal, boolean reflected,
                           boolean canReflect) {
        var level = shooter.serverLevel();
        var list = ACTIVE.get(level);
        if (list == null) return nominal;
        record Crossing(Screen screen, double tickFraction) { }
        var crossings = new ArrayList<Crossing>();
        for (Screen screen : list) {
            if (screen.owner == shooter || screen.owner.level() != level || !screen.owner.isAlive() || !AncientTargeting.hostile(shooter, screen.owner)
                    || screen.mirror() && (reflected || !canReflect) || screen.end <= level.getGameTime()
                    || screen.mirror() && screen.reflections <= 0 || !screen.mirror() && screen.amount <= 0) continue;
            double t = crossing(from, to, screen);
            if (t >= 0) crossings.add(new Crossing(screen, t));
        }
        crossings.sort(java.util.Comparator.comparingDouble(Crossing::tickFraction));
        float remaining = nominal;
        for (Crossing crossing : crossings) {
            Screen screen = crossing.screen();
            Vec3 at = from.lerp(to, crossing.tickFraction());
            if (screen.mirror()) {
                screen.reflections--;
                show(level, screen);
                Vec3 incoming = to.subtract(from).normalize();
                Vec3 normal = screen.normal();
                Vec3 outgoing = incoming.subtract(normal.scale(2 * incoming.dot(normal)));
                boolean launches = AncientFields.room(screen.owner, 1);
                // The HIT names its mirror instance so the client can animate the actual pane.
                Vec3 accent = launches ? at.add(outgoing.scale(.8)) : at;
                new AncientSpellFx(screen.kind, AncientSpellFx.Phase.HIT, AncientSpellFx.nextInstance(),
                        level.getGameTime(), screen.owner.getId(), net.minecraft.world.InteractionHand.MAIN_HAND,
                        at, accent, screen.visual, screen.reflections, launches ? 1 : 0, 0).send(level);
                if (launches) AncientFields.reflect(screen.owner, spell, at, outgoing, Math.min(remaining, screen.amount));
                return 0;
            }
            float absorbed = Math.min(remaining, screen.amount);
            screenEvent(level, screen, AncientSpellFx.Phase.HIT, at, at.add(screen.normal()), AncientSpellFx.nextInstance());
            screen.amount -= absorbed;
            remaining -= absorbed;
            if (remaining <= 0) return 0;
        }
        return remaining;
    }

    private static double crossing(Vec3 from, Vec3 to, Screen screen) {
        Vec3 n = screen.normal(), center = screen.point();
        double front = from.subtract(center).dot(n), back = to.subtract(center).dot(n);
        if (front <= 1e-5 || back > 0) return -1;
        double t = front / (front - back);
        Vec3 axis = n.cross(Math.abs(n.y) >= .98 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 off = from.lerp(to, t).subtract(center);
        return Math.abs(off.dot(axis)) <= 1.5 && Math.abs(off.dot(axis.cross(n))) <= 1.5 ? t : -1;
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        // Check the previous-to-next arrow segment before vanilla collision handling.
        if (!(event.level instanceof ServerLevel level)) return;
        var list = ACTIVE.get(level);
        if (list == null) return;
        if (event.phase == TickEvent.Phase.START) for (var screen : list) {
            if (screen.mirror() || screen.amount <= 0 || screen.owner.level() != level || !screen.owner.isAlive()
                    || screen.end <= level.getGameTime()) continue;
            Vec3 at = screen.point();
            for (var arrow : level.getEntitiesOfClass(AbstractArrow.class, new AABB(at, at).inflate(6), candidate -> candidate.getOwner() != screen.owner
                    && candidate.getDeltaMovement().lengthSqr() > .002)) {
                if (arrow.getOwner() instanceof net.minecraft.world.entity.LivingEntity other && !AncientTargeting.hostile(screen.owner, other)) continue;
                double fraction = crossing(arrow.position(), arrow.position().add(arrow.getDeltaMovement()), screen);
                if (fraction < 0) continue;
                Vec3 contact = arrow.position().add(arrow.getDeltaMovement().scale(fraction));
                double speed = arrow.getDeltaMovement().length();
                double cost = arrow.getBaseDamage() * speed;
                if (screen.amount >= cost) { arrow.discard(); screen.amount -= (float)cost; }
                else { arrow.setBaseDamage((cost - screen.amount) / speed); screen.amount = 0; }
                screenEvent(level, screen, AncientSpellFx.Phase.HIT, contact, contact.add(screen.normal()), AncientSpellFx.nextInstance());
                if (screen.amount <= 0) break;
            }
        }
        else {
            list.removeIf(screen -> {
                if (screen.owner.level() == level && screen.owner.isAlive() && !screen.owner.hasDisconnected()
                        && screen.end > level.getGameTime() && screen.reflections > 0 && screen.amount > 0) {
                    if (level.getGameTime() % 4 == 0) show(level, screen);
                    return false;
                }
                screenEvent(level, screen, AncientSpellFx.Phase.STOP, screen.point(), screen.point(), screen.visual);
                return true;
            });
            if (list.isEmpty()) ACTIVE.remove(level);
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) ACTIVE.remove(level);
    }
}
