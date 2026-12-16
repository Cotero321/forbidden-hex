package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.trail.VisualTrail;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.ancient.AncientStrikeFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import org.joml.Matrix4f;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

public final class AncientStrikeVisual implements AncientFxDirector.Effect {
    private final VisualTrail trail = new VisualTrail();
    private AncientSpellFx event;
    private int ink;
    private long lastTick = Long.MIN_VALUE;
    private boolean detached;

    public static void register() {
        AncientFxDirector.registerSignature(AncientStrikeFx.STRIKE, AncientStrikeVisual::new);
        AncientFxDirector.registerSignature(AncientStrikeFx.FEEDBACK, Resistance::new);
    }

    /** A rejected action has a point but no hit normal, movement, or successful spell effect. */
    private static final class Resistance implements AncientFxDirector.Effect {
        private AncientSpellFx event;

        @Override public void onEvent(ClientLevel level, AncientSpellFx packet) { event = packet; }

        @Override public boolean tick(ClientLevel level) {
            return level.getGameTime() - event.worldTick() < 4;
        }

        @Override public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
            float age = level.getGameTime() - event.worldTick() + frame.partialTick();
            if (age < 0 || age >= 4 || ClientVisualBudget.detailScale(level, event.a()) <= 0) return;
            Vec3 eye = frame.camera().getPosition();
            // The server sends the chest, inside the target. Stay on that ray and keep scene depth.
            Vec3 point = event.a();
            if (level.getEntity(event.targetId()) instanceof LivingEntity target && target.getBoundingBox().contains(point)) {
                point = target.getBoundingBox().inflate(Math.min(.19, target.getBbWidth() * .32))
                        .clip(eye, point).orElse(point);
            }
            float size = Math.min(.26f, (float) point.distanceTo(eye) * .08f);
            float split = FxEnvelope.smooth(age / 3.5f);
            var center = AncientPrism.face(frame.poseStack().last().pose(), eye, point);
            var out = AncientPrism.glass(buffers);
            for (int s = -1; s <= 1; s += 2) {
                var at = new Matrix4f(center).translate(s * size * (.64f + .74f * split), 0, 0)
                        .rotateZ(s * (.19f + .44f * split)).scale(s * .52f, 1, 1);
                AncientPrism.GALE.stamp(out, at, size, .86f * (1 - split), 0xF4E2BA);
            }
        }
    }

    @Override public void onEvent(ClientLevel level, AncientSpellFx packet) {
        event = packet;
        ink = MagicInkTable.get(packet.spell().ink()).rgb();
        if (moving() && trail.isEmpty()) trail.add(packet.a(), packet.worldTick(), 10);
    }

    private boolean moving() {
        return (event.spell() == AncientSpell.REPULSE || event.spell() == AncientSpell.PULL)
                && event.a().distanceToSqr(event.b()) > 1e-8;
    }

    private int lifetime() {
        return switch (event.spell()) {
            case ARMOR_SPLINTER -> 14;
            case BIND_FEET -> event.phase() == AncientSpellFx.Phase.PULSE ? 8 : 4;
            default -> moving() ? 10 : 4;
        };
    }

    @Override public boolean tick(ClientLevel level) {
        long now = level.getGameTime();
        long age = now - event.worldTick();
        if (age >= lifetime()) return false;
        if (lastTick == now || age < 0) return true;
        lastTick = now;
        if (moving() && !detached) {
            if (level.getEntity(event.targetId()) instanceof LivingEntity target && target.isAlive()) {
                Vec3 point = chest(target, 1);
                if (point.distanceToSqr(event.b()) > 64) detached = true;
                else trail.add(point, now, 10);
            } else detached = true;
        }
        return true;
    }

    private static Vec3 chest(LivingEntity target, float partial) {
        return target.getPosition(partial).add(0, target.getBbHeight() * .57, 0);
    }

    @Override public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        float partial = frame.partialTick();
        float age = level.getGameTime() - event.worldTick() + partial;
        if (age < 0 || age >= lifetime()) return;
        Vec3 camera = frame.camera().getPosition();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;
        var brush = new AncientFieldBrush(frame.poseStack(), buffers, ink, detail, frame.camera().rotation());
        Vec3 impact = event.a().subtract(camera);
        LivingEntity target = level.getEntity(event.targetId()) instanceof LivingEntity living ? living : null;
        if (event.phase() == AncientSpellFx.Phase.PULSE && event.spell() == AncientSpell.BIND_FEET) {
            // I10 松开：着色器可用时走专用藤写法，否则回到原 loosen。
            if (target != null && target.isAlive()
                    && !AncientBindVineVisual.loosen(frame, buffers, event, target, partial, age, detail, ink))
                loosen(brush, target, camera, partial, age, event.worldTick());
            return;
        }
        Vec3 outletWorld = FxFeedback.launchOutlet(level, event, frame);
        Vec3 outlet = outletWorld == null ? null : outletWorld.subtract(camera);
        if (event.spell() == AncientSpell.ARMOR_SPLINTER) {
            // I09：着色器可用时走专用写法（世界坐标），否则回到原 splinter。
            if (!AncientArmorSplinterVisual.strike(frame, buffers, event, outletWorld,
                    event.a(), age, detail, ink))
                splinter(brush, outlet, impact, age);
            return;
        }
        if (event.spell() == AncientSpell.BIND_FEET) {
            // I10 藤线：着色器可用时走专用写法，否则回到原细线。
            if (AncientBindVineVisual.strike(frame, buffers, event, outletWorld, event.a(), age, ink)) return;
        } else if (event.spell() == AncientSpell.REPULSE || event.spell() == AncientSpell.PULL) {
            // I07/I08：着色器可用时走专用写法，否则回到原细线、推波/箭纹与风线。
            if (AncientGustStrikeVisual.render(frame, buffers, event, outletWorld,
                    moving() && !detached ? gustPath(target, partial) : java.util.List.of(),
                    moving() && !detached, target == null ? .6f : target.getBbWidth(), age, detail, ink))
                return;
        }
        if (outlet != null && age < 4) ribbon(brush, outlet, impact, .05f, .85f * (1 - age / 4), ink);
        if (!moving() || detached) return;
        Vec3 axis = event.b().subtract(event.a()).normalize();
        if (event.spell() == AncientSpell.REPULSE && age < 6) {
            brush.arc(impact, axis, .3f + .9f * FxEnvelope.smooth(age / 6), .065f, 0, 180, .7f * (1 - age / 6), ink);
        } else if (event.spell() == AncientSpell.PULL && age < 8 && outlet != null) {
            chevrons(brush, impact, outlet, age);
        }
        Vec3 last = null;
        Vec3 flank = AncientFieldBrush.side(axis).scale(target == null ? .23 : target.getBbWidth() * .4);
        float alpha = .65f * (1 - age / 10);
        for (var sample : trail.samples()) {
            Vec3 point = sample.position().subtract(camera);
            if (last != null) windLines(brush, last, point, flank, alpha);
            last = point;
        }
        if (target != null && last != null) {
            Vec3 end = chest(target, partial).subtract(camera);
            if (last.distanceToSqr(end) < 64) windLines(brush, last, end, flank, alpha);
        }
    }

    /** 目标胸口的世界坐标轨迹（旧 → 新，去重），未脱离时接上当前胸口。 */
    private java.util.List<Vec3> gustPath(LivingEntity target, float partial) {
        var path = new java.util.ArrayList<Vec3>();
        for (var sample : trail.samples()) {
            Vec3 point = sample.position();
            if (path.isEmpty() || path.get(path.size() - 1).distanceToSqr(point) > 1e-6) path.add(point);
        }
        if (target != null && !detached && !path.isEmpty()) {
            Vec3 end = chest(target, partial);
            double gap = path.get(path.size() - 1).distanceToSqr(end);
            if (gap < 64 && gap > 1e-6) path.add(end);
        }
        return path;
    }

    private void chevrons(AncientFieldBrush brush, Vec3 impact, Vec3 outlet, float age) {
        Vec3 axis = outlet.subtract(impact).normalize();
        Vec3 span = AncientFieldBrush.side(axis).scale(.125);
        double distance = impact.distanceTo(outlet);
        for (int index = 0; index < 3; index++) {
            double along = (distance + 1.6) * age / 8 - .8 * index;
            if (along < 0 || along > distance) continue;
            Vec3 tip = impact.add(axis.scale(along));
            Vec3 base = tip.subtract(axis.scale(.25));
            ribbon(brush, base.add(span), tip, .03f, .78f, brush.rim);
            ribbon(brush, base.subtract(span), tip, .03f, .78f, brush.rim);
        }
    }

    private void windLines(AncientFieldBrush brush, Vec3 from, Vec3 to, Vec3 flank, float alpha) {
        ribbon(brush, from.add(flank), to.add(flank), .03f, alpha, ink);
        ribbon(brush, from.subtract(flank), to.subtract(flank), .03f, alpha, brush.rim);
    }

    private void splinter(AncientFieldBrush brush, Vec3 outlet, Vec3 impact, float age) {
        if (outlet != null && age < 4) {
            Vec3 tip = outlet.lerp(impact, FxEnvelope.smooth(Math.min(1, age / 3)));
            if (outlet.distanceToSqr(tip) > 1e-8) {
                brush.tube(outlet, tip, .02f, .12f, ink, .9f);
                Vec3 edge = AncientFieldBrush.side(tip.subtract(outlet).normalize());
                ribbon(brush, outlet.add(edge.scale(.02)), tip.add(edge.scale(.12)), .018f, .8f, brush.rim);
            }
        }
        float flight = age - 3;
        if (flight < 0) return;
        for (int index = 0; index < 3; index++) {
            double angle = event.instance() + index * Math.PI * 2 / 3;
            Vec3 shard = impact.add(AncientFieldBrush.radial(angle, .065 * flight,
                    (.12 + .02 * index) * flight - .022 * flight * flight));
            brush.crystal(shard, .06f, .09f, 24 * flight + index * 67, ink, .8f * (1 - flight / 11));
        }
    }

    private static void loosen(AncientFieldBrush brush, LivingEntity target, Vec3 camera, float partial, float age, long start) {
        float fraction = age / 8;
        Vec3 feet = target.getPosition(partial).subtract(camera);
        double radius = target.getBbWidth() * .5 + .12 + .20 * fraction;
        int segments = brush.segments;
        for (int strand = 0; strand < 2; strand++) {
            double angle = Math.toRadians(start % 360 + strand * 180 - age * 6);
            Vec3 previous = feet.add(AncientFieldBrush.radial(angle, radius, 0));
            for (int index = 1; index <= segments; index++) {
                double along = (double)index / segments;
                Vec3 point = feet.add(AncientFieldBrush.radial(angle + along * 2.5 * Math.PI * (1 - .5 * fraction),
                        radius, along * target.getBbHeight() * .7 * (1 - .65 * fraction)));
                ribbon(brush, previous, point, .05f, .6f * (1 - fraction) * Math.min(1, age / 4), brush.ink);
                previous = point;
            }
        }
    }

    private static void ribbon(AncientFieldBrush brush, Vec3 from, Vec3 to, float width, float alpha, int rgb) {
        Vec3 span = to.subtract(from);
        double length = span.length();
        if (length < .0001 || alpha <= 0) return;
        Vec3 axis = span.scale(1 / length);
        Vec3 across = axis.cross(from);
        across = across.lengthSqr() < 1e-8 ? AncientFieldBrush.side(axis) : across.normalize();
        Vec3 middle = from.lerp(to, .5);
        var matrix = new Matrix4f(brush.pose.last().pose()).translate((float) middle.x, (float) middle.y, (float) middle.z);
        EnergyGeometry.texturedRibbon(brush.buffers.getBuffer(EnergyGeometry.energyType()), matrix, (float)axis.x, (float)axis.y, (float)axis.z,
                (float)across.x, (float)across.y, (float)across.z, (float)length / 2, width / 2, alpha,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
    }
}
