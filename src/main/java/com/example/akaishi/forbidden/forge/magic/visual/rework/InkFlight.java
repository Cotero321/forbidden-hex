package com.example.akaishi.forbidden.forge.magic.visual.rework;

import com.example.akaishi.forbidden.forge.magic.visual.WandTipEffects;
import com.example.akaishi.forbidden.item.MagicCoreItem;
import com.example.akaishi.forbidden.wand.WandItem;
import com.example.akaishi.forbidden.magic.rework.ReworkCastFx;
import com.example.akaishi.forbidden.magic.rework.ReworkFxDescriptor;
import com.example.akaishi.forbidden.magic.rework.ReworkSchedule;
import com.example.akaishi.forbidden.magic.rework.ReworkWordCatalog.WordKey;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.geometry.PathRibbon;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer.Frame;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.rework.ReworkDirectVisuals.*;

/** Camera-facing ink strokes on authoritative, collision-clipped segments. */
final class InkFlight {
    private InkFlight() {}

    /** The crescent is part of a live branch. Leave no trail on its previous owner position. */
    static void orbit(Frame frame, BufferSource buffers, LivingEntity owner, Vec3 point, Vec3 center,
                      ReworkFxDirector.Style style, float angle, float alpha, float plume, float detail) {
        int ink = style.ink();
        var radial = point.subtract(center);
        var paint = InkBrush.Paint.from(ink);
        var base = frame.poseStack().last().pose();
        var at = move(base, radial);
        var face = new Matrix4f(at).rotate(frame.camera().rotation());
        var view = point.subtract(frame.camera().getPosition());
        // Fold the trailing crescent first. The point stays on the actual orbit.
        float reach = .46f + .54f * plume;
        float size = .75f * reach * (float)Math.min(1, view.length());
        if (size < .02f) return;
        var rear = center.add(radial.yRot(.67f * reach));
        if (!frame.level().hasChunkAt(BlockPos.containing(rear)) || blocked(frame, owner, point, rear)) {
            InkBrush.glint(InkBrush.paper(buffers), face, 0, 0, .137f * size, alpha, paint);
            return;
        }
        var tangent = new Vec3(-radial.z, 0, radial.x).normalize();
        var out = InkBrush.paper(buffers);
        for (int i = 0; i < 2; i++) {
            boolean light = i == 1;
            PathRibbon.emit(out, base, detail > .5f ? 9 : 4, 1, 0, u -> {
                var pos = radial.yRot((float)(.16 + u * .51) * reach);
                var cross = pos.normalize().scale(.62).add(0, 1, 0);
                double width = size * (1-u) * (.059 + .11 * Math.sin(Math.PI*u));
                return InkBrush.facet(light, pos, cross.scale(width), .34,
                        paint.bank(), ink, paint.silk(), paint.light(), alpha * plume * (1 - (float)u));
            });
        }
        // The caller has already discarded spent and obstructed branches.
        var d = style.descriptor();
        if (detail > .5f && d.effects().get(0).space().branches() == 3) {
            var spine = InkBrush.plane(at, tangent, InkBrush.across(tangent, view)).scale(.54f * size, size, size);
            var edge = InkBrush.Paint.from(accent(d, WordKey.FORK, ink));
            InkFins.branch(out, spine, false, edge, 3 * angle, alpha * plume);
        }
        if (style.sustained()) {
            var collar = move(at, tangent.scale(-.25f * size)).rotate(frame.camera().rotation()).rotateZ(-angle);
            InkNib.sustain(buffers, collar, style, .31f * size, .52f, alpha * plume, Math.min(.5f, detail));
        }
        InkNib.head(buffers, at, face, tangent, view, paint, "contact_cone", size, .54f,
                3 * angle, alpha, detail);
    }

    static float projectileSize(ReworkFxDirector.Cue cue) {
        var d = cue.style().descriptor();
        var e = cue.event();
        return rain(d) ? .83f * rainWeight(d, e.reason())
                : burst(d) && d.inks().containsKey(WordKey.RAMP.word().id()) ? .74f + .26f * e.reason() : 1;
    }

    static boolean burst(ReworkFxDescriptor d) {
        return d != null && d.effects().get(0).clock().topology() == ReworkSchedule.Topology.BURST;
    }

    static boolean rain(ReworkFxDescriptor d) {
        return d != null && d.effects().get(0).clock().topology() == ReworkSchedule.Topology.RAIN;
    }

    /** Relative to an even split. The six and twelve stroke tables use the same visual range. */
    static float rainWeight(ReworkFxDescriptor d, int index) {
        var clock = d.effects().get(0).clock();
        var pulses = clock.pulses();
        if (!clock.rampBound() || index < 0 || index >= pulses.size()) return 1;
        var fraction = pulses.get(index).amountFactor();
        return fraction.numerator().floatValue() * pulses.size() / fraction.denominator().floatValue();
    }

    static int accent(ReworkFxDescriptor d, WordKey key, int fallback) {
        var ink = d.inks().get(key.word().id());
        var entry = ink == null ? null : MagicInkTable.get(ink);
        return entry == null ? fallback : entry.rgb();
    }

    static void prepare(BufferSource buffers, Matrix4f matrix, ReworkFxDirector.Cue cue, float progress) {
        notches(buffers,matrix,cue,0,0,.35f+.4f*progress);
    }

    // Each angled notch peels away only on a confirmed release.
    static void release(BufferSource buffers, Matrix4f matrix, ReworkFxDirector.Cue cue, float age) {
        notches(buffers,matrix,cue,cue.event().reason(),Math.min(1,age/3),Math.min(1,cue.ticks()-age));
    }

    private static void notches(BufferSource buffers, Matrix4f matrix, ReworkFxDirector.Cue cue,
                                int shot, float peel, float opacity) {
        var d = cue.style().descriptor();
        int count = d.effects().get(0).clock().pulses().size();
        boolean ramp = d.inks().containsKey(WordKey.RAMP.word().id());
        int edge = accent(d, WordKey.BURST, cue.style().ink());
        int hook = accent(d, WordKey.RAMP, edge);
        int shade = VisualMath.mixRgb(edge, 0x10162A, .63f);
        int gleam = VisualMath.mixRgb(hook, 0xFFF6DA, .46f);
        var level = Minecraft.getInstance().level;
        var event = cue.event();
        boolean left = level != null && level.getEntity(event.casterId()) instanceof LivingEntity owner
                && ((owner.getMainArm() == HumanoidArm.LEFT) == (event.hand() == InteractionHand.MAIN_HAND));
        float side = left ? -1 : 1;
        for (int i = shot; i < count; i++) {
            float t = i == shot ? peel : 0;
            float length = ramp ? .036f + i * .018f : .052f;
            float fade = (1 - t) * opacity;
            if (fade <= 0) continue;
            var nib = new Matrix4f(matrix).rotateZ(side * (-.48f + i * .48f))
                    .translate(side * (.128f + t * t * .078f), 0, 0).scale(side, 1, 1).rotateZ(.36f - t);
            // One tapered hook per unspent pulse. The dark bank keeps pale inks legible against sky and snow.
            var band = buffers.getBuffer(EnergyRenderTypes.material(VisualMaterials.PULSE_FRONT, EnergyGeometry.WHITE));
            PathRibbon.emit(band, nib, 5, 1, 1, u -> {
                double x = length * (u - .6);
                double y = .011 * (1 - 2*u) + length * .43 * Math.pow(u, 4);
                double width = .002 + .012 * Math.sin(Math.PI * u);
                return new PathRibbon.Section(new PathRibbon.Edge(new Vec3(x,y-width,0), shade, fade),
                        new PathRibbon.Edge(new Vec3(x,y+width,0), edge, fade));
            });
            dot(buffers,nib.translate(length*.4f,length*.43f-.011f,0),.009f,fade,gleam,false);
        }
    }

    static void paint(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, Vec3 visualOutlet, float age, float detail) {
        if (cue.style().delivery().equals(WordKey.SWEEP.label())) {
            sweep(frame, buffers, cue, visualOutlet, age, detail);
            return;
        }
        var d = cue.style().descriptor();
        if (d != null && (rain(d) || d.inks().containsKey(WordKey.FALL.word().id()))) {
            descend(frame, buffers, cue, age, detail);
            return;
        }
        float tip = Math.min(1, visualOutlet != null ? age : age / 2);
        float retreat = visualOutlet == null ? 0 : FxEnvelope.smooth((age - .7f) / (cue.ticks() - .7f));
        stroke(frame, buffers, cue, visualOutlet == null ? cue.event().a() : visualOutlet, age, detail, tip, retreat);
    }

    /** A single compressed droplet on each confirmed segment. The tip only belongs to the leading segment. */
    private static void descend(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, float age, float detail) {
        var e = cue.event();
        Vec3 along = e.b().subtract(e.a());
        if (along.lengthSqr() < 1e-8) return;
        var style = cue.style();
        boolean rain = rain(style.descriptor());
        var paint = InkBrush.Paint.from(style.ink());
        int accent = accent(style.descriptor(), rain ? WordKey.RAIN : WordKey.FALL, paint.silk());
        float tip = Math.min(1, age);
        var offset = along.scale(tip - 1);
        var view = e.b().add(offset).subtract(frame.camera().getPosition());
        float size = (rain ? projectileSize(cue) : 1.21f) * (float)Math.min(1, view.length());
        var matrix = move(frame.poseStack().last().pose(), offset);
        var side = InkBrush.across(along, view);
        var out = InkBrush.paper(buffers);
        // At a tick boundary the last and first cross-sections use the same passage time.
        for (int i = 0; i < 2 && tip > 0; i++) {
            boolean light = i == 1;
            PathRibbon.emit(out, matrix, detail > .5f ? 5 : 3, 1, 0, u -> {
                float t = age - tip + (float)u * tip;
                float fade = 1 - FxEnvelope.smooth(t / (cue.ticks() - 1));
                double width = size * fade * (rain ? .063 : .09) * (.72 + .28 * Math.cos(t * 2.6));
                return InkBrush.facet(light, along.scale(-u * tip), side.scale(width), .23,
                        paint.bank(), paint.body(), accent, paint.light(), fade);
            });
        }
        if (age >= 1) return;
        var axial = InkBrush.plane(matrix, along.normalize(), side).scale(size);
        var face = new Matrix4f(matrix).rotate(frame.camera().rotation()).scale(size);
        if (rain) {
            InkBrush.cut(out, axial, 1, paint.bank(), paint.body(), paint.silk(), paint.light(),
                    -.64, 0, -.175, .012, 0, 0, .151);
            InkBrush.glint(out, face, 0, 0, .091f, .9f, paint);
        } else {
            // The broad shoulders of a falling mass meet at one point. No shell before impact.
            for (int i = 0; i < 2; i++) {
                var wing = new Matrix4f(axial).scale(1, i == 0 ? 1 : -1, 1);
                InkBrush.cut(out, wing, 1, paint.bank(), paint.body(), accent, paint.light(),
                        -.69, .21, -.28, .145, 0, 0, .126);
            }
            InkBrush.gem(out, axial, -.19f, 0, .19f, .071f, paint.silk(), paint.light(), 1);
            InkBrush.glint(out, face, 0, 0, .148f, 1, paint);
        }
        if (detail > .5f) InkBrush.light(buffers,face,rain ? .29f : .43f,.67f,paint.body());
    }

    /** The first stroke starts at the crystal. The fan then follows only verified, unobstructed spans. */
    private static void sweep(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, Vec3 outlet,
                              float age, float detail) {
        var event = cue.event();
        Vec3 end = event.b().subtract(event.a());
        var matrix = frame.poseStack().last().pose();
        int ink = cue.style().ink();
        int shade = VisualMath.mixRgb(ink, 0x181437, .47f);
        int rim = VisualMath.mixRgb(ink, 0xFFF5DB, .72f);
        if (cue.sweepStart() == null) {
            // Start, obstruction, missing samples, or first contact. Stay on this clipped ray.
            float fade = 1 - FxEnvelope.smooth(age / 1.7f);
            if (fade > 0) {
                var view = frame.camera().getPosition().subtract(event.b());
                // Keep the release attached while the first span opens, then lift the brush.
                float reach = 1 - FxEnvelope.smooth((age - .82f) / .88f);
                Vec3 tail = outlet == null ? end.scale(-.32 * fade) : outlet.subtract(event.b()).scale(reach);
                var across = InkBrush.across(tail, view);
                PathRibbon.emit(InkBrush.paper(buffers), matrix, 6, 1, 0, u -> {
                    double width = .112 * (1-u) * (.55 + 2.8*u) * fade;
                    return InkBrush.stroke(tail.scale(u), across.scale(width), shade, rim, fade);
                });
            }
            return;
        }
        var start = cue.sweepStart().b().subtract(cue.sweepStart().a());
        var drift = cue.sweepStart().a().subtract(event.a());
        double radius = end.length();
        int slices = detail > .5f ? 9 : 4;
        float extent = Math.min(1, .1f + age);
        Vec3 normal = start.cross(end).normalize();
        var surface = buffers.getBuffer(EnergyRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE));
        // Both edges lie inside the swept radius. Fade each cross-section from its own passage
        // time so adjoining spans share the same width and opacity at the seam.
        for (int layer = 0; layer < 2; layer++) {
            boolean edge = layer == 1;
            PathRibbon.emit(surface, matrix, slices, extent, 1, u -> {
                float elapsed = (float)(age + 1 - u);
                float fade = 1 - FxEnvelope.smooth(elapsed / cue.ticks());
                var radial = start.lerp(end, u).normalize();
                var outer = radial.scale(radius).subtract(end).add(drift.scale(1 - u));
                double width = (.06 + .52 * fade) * (.09 + .91 * FxEnvelope.smooth(elapsed * 1.72f));
                // A slightly banked lip keeps the blade readable when viewed nearly edge-on.
                // Tilt the inside down, away from the eye just above the sweep pivot.
                var inner = outer.subtract(radial.scale(width)).subtract(normal.scale(.16 * width));
                var line = outer.subtract(radial.scale(width * .32)).subtract(normal.scale(.17 * width));
                return edge
                        ? new PathRibbon.Section(new PathRibbon.Edge(line, rim, .95f * fade),
                                new PathRibbon.Edge(outer, ink, fade))
                        : new PathRibbon.Section(new PathRibbon.Edge(inner, shade, .68f * fade),
                                new PathRibbon.Edge(line, ink, fade));
            });
        }
        if (detail <= .5f) return;
        var paint = InkBrush.Paint.from(ink);
        if (age < 1) {
            var tip = start.lerp(end, extent).normalize().scale(radius - .045).subtract(end).add(drift.scale(1 - extent));
            var nib = move(matrix, tip).rotate(frame.camera().rotation()).rotateZ(-.49f);
            InkBrush.glint(surface, nib, 0, 0, .166f, .97f, paint);
            InkBrush.light(buffers, nib, .29f, .71f, ink);
        }
    }

    private static void stroke(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, Vec3 start,
                               float age, float detail, float tipProgress, float withdraw) {
        var e = cue.event();
        var style = cue.style();
        int rgb = style.ink();
        String ink = style.inkId();
        boolean star = ink.equals("xing");
        float size = projectileSize(cue);
        float fade = 1 - age / cue.ticks();
        // A head-on stroke is strongly foreshortened. Keep its silhouette until the tail fades.
        float width = (star ? .067f : .086f) * size * (.45f + .55f * fade);
        var fullSpan = start.subtract(e.b());
        var span = fullSpan.scale(tipProgress - withdraw);
        var tipOffset = fullSpan.scale(1-tipProgress);
        var matrix = move(frame.poseStack().last().pose(),tipOffset);
        var eye = frame.camera().getPosition().subtract(e.b()).subtract(tipOffset);
        var paint = InkBrush.Paint.from(rgb);
        var across = InkBrush.across(fullSpan, eye);
        var out = InkBrush.paper(buffers);
        for (int i = 0; i < 2; i++) {
            boolean light = i == 1;
            PathRibbon.emit(out, matrix, detail > .5f ? 8 : 4, 1, 0, u -> {
                double pressure = width * (1 - u) * (.52 + 2.25 * u);
                return InkBrush.facet(light, span.scale(u), across.scale(pressure), .25,
                        paint.bank(), rgb, paint.silk(), star ? 0xFFEDCB : paint.light(), fade);
            });
        }
        flecks(frame, buffers, cue, matrix, span, age, detail, size, fade);
    }

    static void flecks(Frame frame, BufferSource buffers, ReworkFxDirector.Cue cue, Matrix4f matrix,
                       Vec3 span, float age, float detail, float size, float fade) {
        if (detail <= .5f || fade <= 0 || span.lengthSqr() < 1e-6) return;
        var e = cue.event();
        int rgb = cue.style().ink();
        String ink = cue.style().inkId();
        boolean star = ink.equals("xing");
        int marks = detail < 1 ? 2 : 4;
        var p = InkBrush.Paint.from(rgb);
        var out = InkBrush.paper(buffers);
        for (int i = 0; i < marks; i++) {
            double u = (i + .5) / marks;
            float sign = (i & 1) == 0 ? 1 : -1;
            float x = sign * (.045f + age * .026f);
            float y = (float)Math.sin(i * 2.4 + e.worldTick() * .43) * .065f;
            float roll = i * 1.73f + age * .26f;
            switch (ink) {
                case "chi" -> y += age * .054f;
                case "rang" -> y -= age * age * .019f;
                case "ju" -> { x *= 1.5f; roll = .58f; }
                case "man" -> { x *= u; y += .08f * u; }
                case "shi" -> { x *= fade; y *= fade; }
                case "xu" -> { x = sign * .06f; y = 0; roll = 0; }
                case "hun" -> roll *= 3;
                case "yuan" -> { x *= fade * fade; y -= .024f * age; }
                case "yao" -> { x *= 1 + age * .35f; y *= 1 + age; }
                case "an" -> y += .045f * (float)Math.sin(age + i);
                case "xing" -> roll = .7854f;
                default -> { }
            }
            var fleck = move(matrix,span.scale(u)).rotate(frame.camera().rotation()).translate(x,y,0).rotateZ(roll);
            float radius = size * (.024f + .016f * (1 - (float)u));
            if (star) InkBrush.glint(out, fleck, 0, 0, radius * 1.74f, fade, p);
            else InkBrush.gem(out, fleck, 0, 0, radius, radius * .32f, p.body(), p.silk(), fade * .88f);
        }
    }

    static final class LaunchTrace {
        private boolean sampled;
        private boolean firstPerson;
        private Vec3 outlet;

        boolean firstPerson() { return firstPerson; }

        Vec3 sample(Frame frame, ReworkFxDirector.Cue cue, float age) {
            if (!sampled) {
                // A late hand sample must never pull an already visible projectile back to its caster.
                sampled = true;
                if (age < 2 && (cue.style().delivery().equals(WordKey.PROJECT.label())
                        || cue.style().delivery().equals(WordKey.SWEEP.label()))) {
                    firstPerson = localHand(cue);
                    outlet = pathOutlet(frame, cue);
                }
            }
            return outlet;
        }
    }

    private static boolean localHand(ReworkFxDirector.Cue cue) {
        var mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getId() == cue.event().casterId()
                && mc.getCameraEntity() == mc.player && mc.options.getCameraType().isFirstPerson();
    }

    /** An active beam follows the displayed hand, but its paid endpoint stays frozen. */
    static Vec3 streamOutlet(Frame frame, ReworkFxDirector.Cue cue) {
        var event = cue.event();
        if (event.a().distanceToSqr(event.b()) < 1e-6) return event.a();
        Vec3 visible = pathOutlet(frame, cue);
        if (visible != null) return visible;
        // A channel is clipped by the server. For an attachment the eye may see past
        // a corner that hides the target from the physical wand. Keep only the result there.
        if (cue.style().delivery().equals(WordKey.ATTACH.label())
                && frame.level().getEntity(event.casterId()) instanceof LivingEntity caster
                && blocked(frame, caster, event.a(), event.a().lerp(event.b(), .999))) return null;
        return event.a();
    }

    /** Sample in the untouched world view, before any cue translates to its target. */
    static Vec3 wandTip(Frame frame, ReworkFxDirector.Cue cue) {
        var event = cue.event();
        if (!(frame.level().getEntity(event.casterId()) instanceof LivingEntity caster) || !caster.isAlive()) return null;
        var wand = caster.getItemInHand(event.hand());
        var style = cue.style();
        var d = style.descriptor();
        if (!(wand.getItem() instanceof WandItem) || !samePart(style.tip(), WandItem.tipId(wand))) return null;
        if (d != null) {
            if (!samePart(d.handle(), WandItem.handleId(wand)) || !samePart(d.core(), WandItem.coreId(wand))) return null;
            var core = WandItem.spell(wand);
            if (!(core.getItem() instanceof MagicCoreItem) || !MagicCoreItem.validStoredTarget(core)
                    || MagicCoreItem.semanticVersion(core) != MagicCoreItem.REWORK_VERSION
                    || !d.source().equals(MagicCoreItem.source(core).id())) return null;
            // Equal main inks do not imply the same spell. Compare the seed without compiling a plan per frame.
            int next = 0;
            var tokens = style.tokens();
            for (int slot = 0; slot < MagicCoreItem.SLOTS; slot++) {
                String word = MagicCoreItem.rawWord(core, slot);
                if (word.isEmpty()) continue;
                if (next >= tokens.size() || !word.equals(tokens.get(next))) return null;
                // Match ReworkCorePlans.putIfAbsent for older cores with a repeated word.
                String ink = d.inks().get(word);
                if (ink != null && tokens.indexOf(word) == next && !ink.equals(MagicCoreItem.rawInk(core, slot))) return null;
                next++;
            }
            String target = MagicCoreItem.rawTargetWord(core);
            if (!target.isEmpty() && (next >= tokens.size() || !target.equals(tokens.get(next++)))) return null;
            if (next != tokens.size()) return null;
        }
        return WandTipEffects.worldTip(frame.level(), caster.getUUID(), event.hand(), frame.poseStack(),
                frame.projection(), frame.camera().getPosition(), frame.partialTick());
    }

    static Vec3 visibleTip(Frame frame, ReworkFxDirector.Cue cue) {
        var event = cue.event();
        var tip = wandTip(frame, cue);
        if (tip == null || !(frame.level().getEntity(event.casterId()) instanceof LivingEntity caster)
                || event.a().distanceToSqr(tip) > 2.25) return null;
        Vec3 eye = localHand(cue) ? frame.camera().getPosition() : caster.getEyePosition(frame.partialTick());
        return blocked(frame, caster, eye, tip) ? null : tip;
    }

    private static Vec3 pathOutlet(Frame frame, ReworkFxDirector.Cue cue) {
        var event = cue.event();
        var outlet = visibleTip(frame, cue);
        if (outlet == null || !(frame.level().getEntity(event.casterId()) instanceof LivingEntity caster)
                || event.b().subtract(outlet).dot(event.b().subtract(event.a())) <= 0) return null;
        // A hand pose can extend around a near block. Keep the paid segment if this ray is blocked.
        return blocked(frame, caster, outlet, outlet.lerp(event.b(), .999)) ? null : outlet;
    }

    private static boolean samePart(String expected, String held) {
        return expected.equals(held) || expected.equals("forbidden_hex:" + held);
    }

    private static boolean blocked(Frame frame, LivingEntity caster, Vec3 a, Vec3 b) {
        return frame.level().clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,caster))
                .getType() == HitResult.Type.BLOCK;
    }

    private static Matrix4f move(Matrix4f matrix, Vec3 offset) {
        return new Matrix4f(matrix).translate((float)offset.x,(float)offset.y,(float)offset.z);
    }
}
