package com.example.akaishi.forbidden.forge.magic.visual.ancient.arc;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFxDirector;
import com.example.akaishi.forbidden.forge.magic.visual.WandTipEffects;
import com.example.akaishi.forbidden.visual.api.client.FxAnchor;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.magic.ancient.AncientCastRuntime;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellCoreItem;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.wand.WandItem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AncientFlashVisual implements AncientFxDirector.Effect {
    private static final int WHITE = 0xFFFFF1;
    private static final int IVORY = 0xFFF0BA;
    private static final int GOLD = 0xF0BE60;
    private static final int AMBER = 0xD59846;
    private static final int RED = 0xF13A36;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 RIGHT = new Vec3(1, 0, 0);
    private static final int BEAM_TICKS = AncientCastRuntime.FLASH_BEAM_TICKS;
    private static final int CHARGE_TICKS = AncientCastRuntime.FLASH_WINDUP_TICKS;
    private static final int WALL_TICKS = 12;
    private static final float BEAM_PEAK_TICK = 8f;
    private static final float CHARGE_TURNS = 3.25f;
    private static final float[][] BEAM_PROFILE = {
            {-1f, -.53f}, {-.87f, -.87f}, {-.53f, -1f}, {.53f, -1f}, {.87f, -.87f}, {1f, -.53f},
            {1f, .53f}, {.87f, .87f}, {.53f, 1f}, {-.53f, 1f}, {-.87f, .87f}, {-1f, .53f}
    };
    private static final int BEAM_FACES = BEAM_PROFILE.length;
    private static final double MIN_LENGTH = .002;
    private static final double CAMERA_WARNING_CLEARANCE = 1.15;

    private AncientSpellFx charge;
    private AncientSpellFx beam;
    private Vec3 releaseTip;
    private AncientSpellFx wall;
    private List<AncientFlashLight.Face> floorLight = List.of();
    private List<AncientFlashLight.Face> wallLight = List.of();
    private static final Map<Integer, WandFocus> WAND_FOCUS = new LinkedHashMap<>();
    private static final int MAX_FOCUS = 128;

    private record WandFocus(Player player, AncientSpellFx event, int slot, ItemStack wand) { }

    public record WandPose(float amount, float rotationDegrees) {
        private static final WandPose REST = new WandPose(0, 0);
    }

    record WorldCast(InteractionHand hand, ItemStack wand, Vec3 axis, WandPose pose, float chargeAge, float releaseAge) { }

    @Override public void onEvent(ClientLevel level, AncientSpellFx packet) {
        switch (packet.phase()) {
            case CHARGE, UPDATE -> charge = packet;
            case BEGIN -> {
                beam = packet;
                releaseTip = null;
                floorLight = AncientFlashLight.floor(level, packet);
            }
            case HIT -> {
                wall = packet;
                wallLight = AncientFlashLight.wall(level, packet);
            }
            default -> { }
        }
    }

    public static void trackWandPose(ClientLevel level, AncientSpellFx packet) {
        if (!(level.getEntity(packet.casterId()) instanceof Player player)) return;
        WandFocus previous = WAND_FOCUS.get(player.getId());
        if (previous != null && previous.player() != player) previous = null;
        if (previous != null && previous.event().worldTick() > packet.worldTick()) return;
        switch (packet.phase()) {
            case END, STOP -> {
                if (previous != null && previous.event().instance() == packet.instance()) WAND_FOCUS.remove(player.getId());
            }
            case CHARGE, UPDATE, BEGIN -> {
                if (previous != null && previous.event().instance() == packet.instance()) {
                    WAND_FOCUS.put(player.getId(), new WandFocus(player, packet, previous.slot(), previous.wand()));
                    return;
                }
                if (previous != null && packet.phase() == AncientSpellFx.Phase.UPDATE
                        && previous.event().phase() == AncientSpellFx.Phase.BEGIN) return;
                ItemStack held = player.getItemInHand(packet.hand());
                if (!(held.getItem() instanceof WandItem) || AncientSpellCoreItem.spell(WandItem.spell(held)) != AncientSpell.ULTIMATE_FLASH) return;
                if (!WAND_FOCUS.containsKey(player.getId()) && WAND_FOCUS.size() >= MAX_FOCUS)
                    WAND_FOCUS.remove(WAND_FOCUS.keySet().iterator().next());
                WAND_FOCUS.put(player.getId(), new WandFocus(player, packet, player.getInventory().selected, held.copy()));
            }
            default -> { }
        }
    }

    public static void clearWandPose() {
        WAND_FOCUS.clear();
    }

    public static void pruneWandPoses(ClientLevel level) {
        WAND_FOCUS.values().removeIf(focus -> {
            var event = focus.event();
            return level.getEntity(event.casterId()) != focus.player() || !focus.player().isAlive()
                    || level.getGameTime() > event.worldTick() + (releasing(event) ? BEAM_TICKS : event.p0()) + 2;
        });
    }

    public static WandPose firstPersonWandPose(LocalPlayer player, InteractionHand hand, ItemStack rendered, float partialTick) {
        WandFocus focus = focus(player);
        if (focus == null || hand != focus.event().hand() || !sameWand(rendered, focus.wand())) return WandPose.REST;
        return pose(focus.event(), age(player, focus.event(), partialTick));
    }

    private static WandPose pose(AncientSpellFx event, float age) {
        boolean releasing = releasing(event);
        float remaining = (releasing ? BEAM_TICKS : event.p0()) - age;
        if (remaining <= 0) return WandPose.REST;
        if (releasing) {
            float amount = 1 - FxEnvelope.smooth((age - 1.5f) / 3.5f);
            return amount > 0 ? new WandPose(amount, 360 * (CHARGE_TURNS - .25f + .25f * amount)) : WandPose.REST;
        }
        float elapsed = Mth.clamp(CHARGE_TICKS - remaining, 0, CHARGE_TICKS);
        float progress = elapsed / CHARGE_TICKS;
        float turns = progress * Mth.lerp(progress, .65f, CHARGE_TURNS);
        return new WandPose(FxEnvelope.smooth(elapsed / 3f), 360 * turns);
    }

    public static boolean isCharging(LocalPlayer player, ItemStack rendered) {
        WandFocus focus = focus(player);
        if (focus == null || releasing(focus.event()) || !sameWand(rendered, focus.wand())) return false;
        float age = age(player, focus.event(), Minecraft.getInstance().getFrameTime());
        return age >= 0 && age < focus.event().p0();
    }

    public static float releaseFlash(LocalPlayer player, ItemStack rendered) {
        WandFocus focus = focus(player);
        if (focus == null || !releasing(focus.event()) || !sameWand(rendered, focus.wand())) return 0;
        float age = age(player, focus.event(), Minecraft.getInstance().getFrameTime());
        return age < 0 || age >= BEAM_TICKS ? 0 : 1 - FxEnvelope.smooth(age / BEAM_TICKS);
    }

    static WorldCast worldCast(Player player, float partialTick) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.getCameraEntity() == player && client.options.getCameraType().isFirstPerson()
                || player.isInvisibleTo(client.player) || player.isSleeping() || player.isFallFlying() || player.isVisuallySwimming()) return null;
        WandFocus focus = focus(player);
        if (focus == null) return null;
        AncientSpellFx event = focus.event();
        float age = age(player, event, partialTick);
        boolean releasing = releasing(event);
        if (!releasing && age >= event.p0() && age < event.p0() + 1.25f) age = Math.nextDown(event.p0());
        WandPose motion = pose(event, age);
        if (motion.amount() <= .001f) return null;
        Vec3 axis = event.b().subtract(event.a()).normalize();
        if (axis.lengthSqr() < .5) axis = player.getViewVector(partialTick);
        float chargeAge = releasing ? CHARGE_TICKS : Mth.clamp(CHARGE_TICKS - event.p0() + age, 0, CHARGE_TICKS);
        return new WorldCast(event.hand(), focus.wand(), axis, motion, chargeAge, releasing ? Math.max(0, age) : -1);
    }

    private static WandFocus focus(Player player) {
        WandFocus focus = WAND_FOCUS.get(player.getId());
        if (focus == null || focus.player() != player || !player.isAlive() || player.isSpectator()) return null;
        InteractionHand hand = focus.event().hand();
        if (player instanceof LocalPlayer && hand == InteractionHand.MAIN_HAND
                && player.getInventory().selected != focus.slot() || !sameWand(player.getItemInHand(hand), focus.wand())) return null;
        return focus;
    }

    private static float age(Player player, AncientSpellFx event, float partialTick) {
        return player.level().getGameTime() - event.worldTick() + partialTick;
    }

    private static boolean releasing(AncientSpellFx event) {
        return event.phase() == AncientSpellFx.Phase.BEGIN;
    }

    static boolean sameWand(ItemStack actual, ItemStack original) {
        return actual.getItem() instanceof WandItem && WandItem.parts(actual).equals(WandItem.parts(original))
                && ItemStack.matches(WandItem.spell(actual), WandItem.spell(original));
    }

    @Override public boolean tick(ClientLevel level) {
        long now = level.getGameTime();
        return charge != null && now < charge.worldTick() + (int)charge.p0()
                || beam != null && now < beam.worldTick() + BEAM_TICKS
                || wall != null && now < wall.worldTick() + WALL_TICKS;
    }

    @Override public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        float partial = frame.partialTick();
        Vec3 camera = frame.camera().getPosition();
        Matrix4f view = frame.poseStack().last().pose();
        VertexConsumer surface = buffers.getBuffer(EnergyGeometry.energyType());
        if (charge != null) {
            float remaining = charge.p0() - (level.getGameTime() - charge.worldTick()) - partial;
            if (remaining > 0 && ClientVisualBudget.detailScale(level, charge.nearest(camera)) > 0)
                telegraph(surface, view, camera, remaining, !frame.camera().isDetached()
                        && frame.camera().getEntity().getId() == charge.casterId());
        }
        if (beam != null) {
            float age = (level.getGameTime() - beam.worldTick()) + partial;
            float detail = ClientVisualBudget.detailScale(level, beam.nearest(camera));
            if (age >= 0 && age < BEAM_TICKS && detail > 0) flash(frame, surface, view, camera, age, detail);
        }
        if (wall != null) {
            float age = (level.getGameTime() - wall.worldTick()) + partial;
            if (age >= 0 && age < WALL_TICKS && ClientVisualBudget.detailScale(level, wall.a()) > 0)
                impact(surface, view, camera, age);
        }
    }

    private void telegraph(VertexConsumer surface, Matrix4f view, Vec3 camera, float remaining, boolean ownFirstPerson) {
        Vec3 delta = charge.b().subtract(charge.a());
        double length = delta.length();
        if (length < MIN_LENGTH) return;
        Vec3 axis = delta.scale(1 / length);
        Vec3 side = transverse(axis);
        Vec3 up = axis.cross(side);
        Vec3 near = axis.scale(Math.min(ownFirstPerson ? .85 : .38, length * .7));
        float anticipation = 1 - Mth.clamp(remaining / CHARGE_TICKS, 0, 1);
        float width = (ownFirstPerson ? .013f : .017f) + anticipation * (ownFirstPerson ? .009f : .011f);
        float opacity = .82f + anticipation * .16f;
        Matrix4f atEye = shifted(view, charge.a().subtract(camera));
        if (!ownFirstPerson) {
            Vec3 eyeToCamera = camera.subtract(charge.a());
            double cameraAlong = eyeToCamera.dot(axis);
            double lateralSquared = eyeToCamera.subtract(axis.scale(cameraAlong)).lengthSqr();
            double clearanceSquared = CAMERA_WARNING_CLEARANCE * CAMERA_WARNING_CLEARANCE - lateralSquared;
            if (clearanceSquared > 0) {
                double clearance = Math.sqrt(clearanceSquared);
                double gapStart = cameraAlong - clearance;
                double gapEnd = cameraAlong + clearance;
                if (gapEnd > 0 && gapStart < length) {
                    warningSpan(surface, atEye, axis, side, up, 0, gapStart, width, opacity, true);
                    warningSpan(surface, atEye, axis, side, up, gapEnd, length, width, opacity, false);
                    return;
                }
            }
        }
        tube(surface, atEye, Vec3.ZERO, near, side, up, 0, width * .62f, 0, opacity, RED);
        tube(surface, atEye, near, delta, side, up, width * .62f, width, opacity, opacity, RED);
        EnergyGeometry.disc(surface, shifted(atEye, delta).rotate(face(axis)), width, BEAM_FACES,
                opacity, opacity, 241 / 255f, 58 / 255f, 54 / 255f);
    }

    private static void warningSpan(VertexConsumer surface, Matrix4f view, Vec3 axis, Vec3 side, Vec3 up,
                                    double start, double end, float width, float opacity, boolean fadeOut) {
        if (end - start < MIN_LENGTH) return;
        double feather = Math.min(.55, (end - start) * .35);
        Vec3 low = axis.scale(start + feather);
        Vec3 high = axis.scale(fadeOut ? end - feather : end);
        tube(surface, view, axis.scale(start), low, side, up, width, width, 0, opacity, RED);
        tube(surface, view, low, high, side, up, width, width, opacity, opacity, RED);
        if (fadeOut) tube(surface, view, high, axis.scale(end), side, up, width, width, opacity, 0, RED);
    }

    private void flash(PostCompositeLayer.Frame frame, VertexConsumer surface, Matrix4f view, Vec3 camera, float age, float detail) {
        Vec3 origin = beam.a();
        Vec3 localEnd = beam.b().subtract(origin);
        double length = localEnd.length();
        if (length < MIN_LENGTH) return;
        Vec3 axis = localEnd.scale(1 / length);
        Vec3 wing = transverse(axis);
        Vec3 up = axis.cross(wing);
        boolean firstPerson = !frame.camera().isDetached() && frame.camera().getEntity().getId() == beam.casterId();
        float bloom = FxEnvelope.smooth(age / BEAM_PEAK_TICK);
        float expansion = .32f + .68f * bloom;
        float closing = FxEnvelope.smooth((age - BEAM_PEAK_TICK) / (BEAM_TICKS - BEAM_PEAK_TICK));
        float halfWidth = beam.p0() * .5f * expansion * (1 - .96f * closing);
        float strike = 1 - FxEnvelope.smooth(age / 2.25f);
        float brightness = (1 - closing) * (.74f + .26f * Math.max(strike, bloom));
        Vec3 junction = axis.scale(Math.min(firstPerson ? 4.4 : 1.35, length * .48));
        Vec3 shoulder = axis.scale(length - Math.min(1.6, length * .28));
        // The rotating crystal owns ignition. The warning, main shaft, floor and impact stay on the locked ray.
        // Sample once so returning the wand to the player's hand cannot turn the released beam.
        if (releaseTip == null && age < 1.5f && frame.level().getEntity(beam.casterId()) instanceof Player caster) {
            WandFocus active = focus(caster);
            if (active != null && active.event().instance() == beam.instance() && active.event().hand() == beam.hand()) {
                Vec3 tip = WandTipEffects.worldTip(frame.level(), caster.getUUID(), beam.hand(), frame.poseStack(),
                        frame.projection(), camera, frame.partialTick());
                if (tip != null && tip.distanceToSqr(origin) < 4 && tip.subtract(origin).dot(axis) < junction.length())
                    releaseTip = tip;
            }
        }
        // A missing pose may arrive on the next render frame. Never light the caster's eye in its place.
        Vec3 root = releaseTip == null ? null : releaseTip.subtract(origin);
        Matrix4f atOrigin = shifted(view, origin.subtract(camera));
        boolean hitsWall = wall != null && wall.instance() == beam.instance()
                && wall.a().distanceToSqr(beam.b()) < beam.p0() * beam.p0();
        float spill = brightness * (.32f + .50f * Math.max(bloom, strike));
        AncientFlashLight.paintFloor(floorLight, surface, view, camera, origin, axis, length, halfWidth, spill);
        if (hitsWall) AncientFlashLight.paintWall(wallLight, surface, view, camera, wall.a(), halfWidth, spill);
        float endWidth = hitsWall ? .90f : .12f;
        float endAlpha = hitsWall ? .82f : 0;
        float neck = firstPerson ? .12f : .23f;
        layer(surface, atOrigin, root, junction, shoulder, localEnd, wing, up, halfWidth, neck, endWidth,
                brightness * (firstPerson ? .014f : .06f), brightness * (.11f + .10f * strike), endAlpha, AMBER);
        layer(surface, atOrigin, root, junction, shoulder, localEnd, wing, up, halfWidth * .83f, neck, endWidth,
                brightness * .055f, brightness * (.18f + .13f * strike), endAlpha, GOLD);
        layer(surface, atOrigin, root, junction, shoulder, localEnd, wing, up, halfWidth * .65f, neck, endWidth,
                brightness * (firstPerson ? .09f : .27f), brightness * .48f, endAlpha, IVORY);
        layer(surface, atOrigin, root, junction, shoulder, localEnd, wing, up, halfWidth * .37f, neck, endWidth,
                brightness * (firstPerson ? .28f : .74f), brightness * .99f, endAlpha, WHITE);

        if (detail > .5f && length > 2.0 && brightness > .08f) {
            flow(surface, atOrigin, axis, wing, up, junction.length(), shoulder.length(), length, halfWidth,
                    endWidth, age, brightness);
        }

        Vec3 cameraUp = new Vec3(frame.camera().getUpVector());
        Vec3 ribbonUp = cameraUp.subtract(axis.scale(cameraUp.dot(axis)));
        if (ribbonUp.lengthSqr() < 1e-6) {
            Vec3 cameraRight = new Vec3(frame.camera().getLeftVector()).scale(-1);
            ribbonUp = cameraRight.subtract(axis.scale(cameraRight.dot(axis)));
        }
        if (ribbonUp.lengthSqr() > 1e-6) {
            ribbonUp = ribbonUp.normalize();
            float ribbonWidth = halfWidth * (firstPerson ? .18f : .10f);
            float ribbonEnd = hitsWall ? .78f : 0;
            coreRibbon(surface, atOrigin, root, junction, localEnd, ribbonUp,
                    ribbonWidth, ribbonWidth * .07f, brightness * (firstPerson ? .40f : .24f),
                    brightness * ribbonEnd, GOLD);
            coreRibbon(surface, atOrigin, root, junction, localEnd, ribbonUp,
                    ribbonWidth * .42f, ribbonWidth * .025f, brightness * (firstPerson ? .96f : .72f),
                    brightness * (hitsWall ? .92f : 0), WHITE);
        }

        float ignition = 1 - FxEnvelope.smooth(age / 2.8f);
        if (root != null && ignition > .01f) {
            Matrix4f cap = shifted(atOrigin, root).rotate(face(axis));
            EnergyGeometry.disc(surface, cap, halfWidth * (firstPerson ? .15f : .29f), BEAM_FACES,
                    ignition, 0, 1, .98f, .86f);
            double spread = Math.min(firstPerson ? 1.15 : .12, length * .34);
            Matrix4f flash = shifted(atOrigin, root.lerp(junction, spread / junction.length())).rotate(face(axis));
            float reach = (firstPerson ? .64f : .92f) * halfWidth;
            rays(surface, flash, reach, ignition, 0);
        }
    }

    private static void flow(VertexConsumer surface, Matrix4f view, Vec3 axis, Vec3 side, Vec3 up,
                             double neckEnd, double shoulder, double length, float width, float endWidth,
                             float age, float brightness) {
        double span = Math.min(8.0, (length - neckEnd) * .42);
        float cycle = 6.8f;
        double travel = (length - neckEnd + span) / cycle;
        for (int streak = 0; streak < 3; streak++) {
            float streakAge = age - streak * 1.22f;
            if (streakAge < 0) continue;
            double head = neckEnd + (streakAge % cycle) * travel;
            double point = head - span * .22;
            if (point <= neckEnd || point >= length) continue;
            double tail = Math.max(neckEnd, head - span);
            head = Math.min(length, head);
            float fade = FxEnvelope.smooth((float)((point - neckEnd) / span))
                    * FxEnvelope.smooth((float)((length - point) / span));
            double angle = 0.72 + streak * 2.094 + age * .09;
            Vec3 radial = side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            Vec3 tangent = axis.cross(radial);
            Vec3 start = flowPoint(axis, radial, tail, neckEnd, shoulder, length, width, endWidth);
            Vec3 middle = flowPoint(axis, radial, point, neckEnd, shoulder, length, width, endWidth);
            Vec3 end = flowPoint(axis, radial, head, neckEnd, shoulder, length, width, endWidth);
            float thickness = width * .048f;
            int tint = streak == 1 ? GOLD : WHITE;
            float alpha = .9f * fade * brightness;
            panel(surface, view, start, middle, tangent, tangent.reverse(), 0, thickness, 0, alpha, tint);
            panel(surface, view, middle, end, tangent, tangent.reverse(), thickness, 0, alpha, 0, tint);
        }
    }

    private static Vec3 flowPoint(Vec3 axis, Vec3 radial, double distance, double neckEnd, double shoulder,
                                  double length, float width, float endWidth) {
        double envelope = distance <= shoulder ? Mth.lerp((distance - neckEnd) / (shoulder - neckEnd), 1, .88)
                : Mth.lerp((distance - shoulder) / (length - shoulder), .88, endWidth);
        return axis.scale(distance).add(radial.scale(width * .78 * envelope));
    }

    private static void rays(VertexConsumer surface, Matrix4f atFlash, float reach, float alpha, float turn) {
        for (int ray = 0; ray < 4; ray++) {
            boolean major = ray % 2 == 0;
            Matrix4f facet = new Matrix4f(atFlash).rotateZ((float)Math.toRadians(turn + ray * 90));
            diamond(surface, facet, 0, reach * (major ? 1f : .47f), reach * (major ? .047f : .026f),
                    alpha * (major ? .92f : .66f), WHITE);
        }
    }

    private void impact(VertexConsumer surface, Matrix4f view, Vec3 camera, float age) {
        Vec3 normal = wall.b().subtract(wall.a()).normalize();
        if (normal.lengthSqr() == 0) return;
        Matrix4f patch = shifted(view, FxAnchor.hit(wall.a(), normal).subtract(camera)).rotate(face(normal));
        float waveTime = Mth.clamp(age / 8f, 0, 1);
        float wave = waveTime * (2 - waveTime);
        float radius = wall.p0() * (.26f + .52f * wave);
        float contact = 1 - FxEnvelope.smooth(age / 4f);
        float strength = .86f * (1 - FxEnvelope.smooth((age - 1) / 7f));
        float trace = .48f * (1 - FxEnvelope.smooth((age - 3) / (WALL_TICKS - 3f)));
        EnergyGeometry.disc(surface, patch, .40f + .18f * wave, 18, contact * .92f, 0, 1, .74f, .32f);
        EnergyGeometry.disc(surface, patch, .24f, 12, contact, 0, 1, .98f, .85f);
        if (contact > .01f) rays(surface, patch, .60f + .18f * wave, contact, 13);
        for (int fragment = 0; fragment < 5; fragment++) {
            float turn = 19 + fragment * 72 + (fragment % 2) * 10;
            band(surface, patch, radius * .94f, radius, turn, 32 - fragment * 2, strength, GOLD);
            Matrix4f mark = new Matrix4f(patch).rotateZ((float)Math.toRadians(turn + 25));
            float tip = radius + .07f + fragment % 3 * .055f;
            diamond(surface, mark, radius * .81f, tip, .042f * (1 - .64f * wave),
                    trace, fragment % 2 == 0 ? IVORY : AMBER);
        }
    }

    private static void layer(VertexConsumer surface, Matrix4f view, Vec3 root, Vec3 junction, Vec3 shoulder,
                              Vec3 end, Vec3 side, Vec3 up,
                              float width, float neck, float tip, float nearAlpha, float alpha, float endAlpha, int color) {
        if (root != null) tube(surface, view, root, junction, side, up, width * neck, width, nearAlpha, alpha, color);
        tube(surface, view, junction, shoulder, side, up, width, width * .88f, alpha, alpha * .90f, color);
        tube(surface, view, shoulder, end, side, up, width * .88f, width * tip, alpha * .90f, alpha * endAlpha, color);
    }

    private static void tube(VertexConsumer surface, Matrix4f view, Vec3 start, Vec3 end, Vec3 side, Vec3 up,
                             float startWidth, float endWidth, float startAlpha, float endAlpha, int color) {
        float[] first = BEAM_PROFILE[0];
        Vec3 left = side.scale(first[0]).add(up.scale(first[1]));
        for (int face = 1; face <= BEAM_FACES; face++) {
            float[] point = BEAM_PROFILE[face % BEAM_FACES];
            Vec3 right = side.scale(point[0]).add(up.scale(point[1]));
            panel(surface, view, start, end, left, right, startWidth, endWidth, startAlpha, endAlpha, color);
            left = right;
        }
    }

    /** Meet the four shells on the locked axis. A straight chord would leave the core outside a narrowing beam. */
    private static void coreRibbon(VertexConsumer surface, Matrix4f view, Vec3 root, Vec3 junction, Vec3 end, Vec3 up,
                                   float startWidth, float endWidth, float startAlpha, float endAlpha, int rgb) {
        float fraction = (float) (junction.length() / end.length());
        float width = Mth.lerp(fraction, startWidth, endWidth);
        float alpha = Mth.lerp(fraction, startAlpha, endAlpha);
        Vec3 down = up.reverse();
        if (root != null)
            panel(surface, view, root, junction, up, down, startWidth, width, startAlpha, alpha, rgb);
        panel(surface, view, junction, end, up, down, width, endWidth, alpha, endAlpha, rgb);
    }

    private static void panel(VertexConsumer surface, Matrix4f view, Vec3 start, Vec3 end, Vec3 left, Vec3 right,
                              float startWidth, float endWidth, float startAlpha, float endAlpha, int rgb) {
        vertex(surface, view, start.add(left.scale(startWidth)), rgb, startAlpha);
        vertex(surface, view, start.add(right.scale(startWidth)), rgb, startAlpha);
        vertex(surface, view, end.add(right.scale(endWidth)), rgb, endAlpha);
        vertex(surface, view, end.add(left.scale(endWidth)), rgb, endAlpha);
    }

    private static void diamond(VertexConsumer surface, Matrix4f matrix, float inner, float outer, float halfWidth, float alpha, int rgb) {
        vertex(surface, matrix, new Vec3(inner, 0, 0), rgb, alpha);
        vertex(surface, matrix, new Vec3(Mth.lerp(.60f, inner, outer), halfWidth, 0), rgb, alpha);
        vertex(surface, matrix, new Vec3(outer, 0, 0), rgb, alpha);
        vertex(surface, matrix, new Vec3(Mth.lerp(.60f, inner, outer), -halfWidth, 0), rgb, alpha);
    }

    private static void band(VertexConsumer surface, Matrix4f matrix, float inner, float outer, float start,
                             float span, float alpha, int rgb) {
        EnergyGeometry.ringBand(surface, matrix, inner, outer, 6, start, span, alpha, alpha * .32f,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
    }

    private static void vertex(VertexConsumer surface, Matrix4f matrix, Vec3 point, int rgb, float alpha) {
        EnergyGeometry.vertex(surface, matrix, (float)point.x, (float)point.y, (float)point.z, .5f, .5f,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    private static Vec3 transverse(Vec3 axis) {
        return axis.cross(Math.abs(axis.y) < .97 ? UP : RIGHT).normalize();
    }

    private static Matrix4f shifted(Matrix4f view, Vec3 shift) {
        return new Matrix4f(view).translate((float)shift.x, (float)shift.y, (float)shift.z);
    }

    private static Quaternionf face(Vec3 normal) {
        return new Quaternionf().rotationTo(0, 0, 1, (float)normal.x, (float)normal.y, (float)normal.z);
    }
}
