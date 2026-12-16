package com.example.akaishi.forbidden.forge.magic.visual.ancient.arc;

import com.example.akaishi.forbidden.forge.magic.visual.WandTipEffects;
import com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFxDirector;
import com.example.akaishi.forbidden.magic.ancient.AncientCastRuntime;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellCoreItem;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.FxAnchor;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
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
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AncientFlashVisual implements AncientFxDirector.Effect {
    private static final int WHITE = 0xFFFFF1;
    private static final int IVORY = 0xFFF0BA;
    private static final int GOLD = 0xF0BE60;
    private static final int RED = 0xF13A36;
    private static final int APRICOT = 0xFF955B;
    private static final int ICE = 0x77E4FF;
    private static final int LILAC = 0xC5A1FF;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 RIGHT = new Vec3(1, 0, 0);
    private static final int BEAM_TICKS = AncientCastRuntime.FLASH_BEAM_TICKS;
    private static final int CHARGE_TICKS = AncientCastRuntime.FLASH_WINDUP_TICKS;
    private static final int WALL_TICKS = 12;
    private static final int LEAD_STEPS = 8;
    private static final float CHARGE_TURNS = 3.25f;
    // A Gaussian truncated only once its coverage drops below one colour step.
    private static final float[] GAUSSIAN = {1, .91f, .687f, .43f, .223f, .096f, .034f, .01f, 0};
    private static final float[][] RING = {
            {-1, 0}, {-.707f, -.707f}, {0, -1}, {.707f, -.707f},
            {1, 0}, {.707f, .707f}, {0, 1}, {-.707f, .707f}
    };
    // Radius, exposure, base colour and spectral separation at the initial white flash.
    private record Band(float radius, float exposure, int tint, float separation, float soft) {
        Band(float radius, float exposure, int tint, float separation) {
            this(radius, exposure, tint, separation, (float)Math.exp(-1.17 * radius * radius));
        }
    }
    private static final Band[] PROFILE = {
            new Band(0, 1, WHITE, 0), new Band(.27f, 1, WHITE, 0), new Band(.47f, .96f, IVORY, 0),
            new Band(.59f, .92f, 0xFFED67, .38f), new Band(.72f, .77f, 0xFFCE3C, 1),
            new Band(.85f, .43f, GOLD, .95f), new Band(1.07f, .2f, GOLD, .56f),
            new Band(1.46f, .072f, GOLD, .24f), new Band(1.95f, .016f, APRICOT, 0), new Band(2.5f, 0, APRICOT, 0)
    };
    private static final double MIN_LENGTH = .002;
    private static final double CAMERA_WARNING_CLEARANCE = 1.15;

    private AncientSpellFx charge;
    private AncientSpellFx beam;
    private Vec3 releaseTip;
    private AncientSpellFx target;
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
                if (packet.targetId() >= 0) {
                    target = packet;
                } else {
                    wall = packet;
                    wallLight = AncientFlashLight.wall(level, packet);
                }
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
                || target != null && now < target.worldTick() + WALL_TICKS
                || wall != null && now < wall.worldTick() + WALL_TICKS;
    }

    @Override public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        float partial = frame.partialTick();
        Vec3 camera = frame.camera().getPosition();
        Matrix4f view = frame.poseStack().last().pose();
        if (charge != null) {
            float remaining = charge.p0() - (level.getGameTime() - charge.worldTick()) - partial;
            if (remaining > 0 && ClientVisualBudget.detailScale(level, charge.nearest(camera)) > 0) {
                boolean own = !frame.camera().isDetached() && frame.camera().getEntity().getId() == charge.casterId();
                telegraph(frame, buffers, view, camera, remaining, own);
            }
        }
        if (beam != null) {
            float age = (level.getGameTime() - beam.worldTick()) + partial;
            float detail = ClientVisualBudget.detailScale(level, beam.nearest(camera));
            if (age >= 0 && age < BEAM_TICKS && detail > 0) flash(frame, buffers, view, camera, age, detail);
        }
        for (int i = 0; i < 2; i++) {
            AncientSpellFx hit = i == 0 ? target : wall;
            if (hit == null) continue;
            float age = (level.getGameTime() - hit.worldTick()) + partial;
            float detail = ClientVisualBudget.detailScale(level, hit.a());
            if (age >= 0 && age < WALL_TICKS && detail > 0)
                impact(buffers.getBuffer(EnergyRenderTypes.glow(EnergyGeometry.WHITE)), view, camera, hit, age, detail);
        }
    }

    private static Vec3 crystal(PostCompositeLayer.Frame frame, AncientSpellFx event, Vec3 camera) {
        if (!(frame.level().getEntity(event.casterId()) instanceof Player caster)) return null;
        WandFocus active = focus(caster);
        if (active == null || active.event().instance() != event.instance() || active.event().hand() != event.hand())
            return null;
        Vec3 tip = WandTipEffects.worldTip(frame.level(), caster.getUUID(), event.hand(), frame.poseStack(),
                frame.projection(), camera, frame.partialTick());
        return tip != null && tip.distanceToSqr(event.a()) < 4 ? tip : null;
    }

    // Only the short lead turns with the crystal. Keep the long warning on the server's locked line.
    private void telegraph(PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers, Matrix4f view,
                           Vec3 camera, float remaining, boolean own) {
        Vec3 delta = charge.b().subtract(charge.a());
        double length = delta.length();
        if (length < MIN_LENGTH) return;
        Vec3 axis = delta.scale(1 / length);
        Vec3 eye = camera.subtract(charge.a());
        Vec3 tip = crystal(frame, charge, camera);
        Vec3 root = tip == null ? null : tip.subtract(charge.a());
        if (root != null && root.dot(axis) >= length - MIN_LENGTH) root = null;
        double join = junction(root, axis, length, own);
        Vec3 knot = axis.scale(join);
        float t = FxEnvelope.smooth(1 - remaining / CHARGE_TICKS);
        float heat = FxEnvelope.smooth((12 - remaining) / 9f);
        float surge = FxEnvelope.env(5.5f - remaining, 2, .5f, 1.65f);
        float width = (own ? .009f : .012f) * (1 + .88f * t);
        float alpha = .56f + .44f * t;
        int tint = mix(GOLD, RED, heat);
        Matrix4f at = shifted(view, eye.reverse());

        // A remote observer can cross the warning. Split the span instead of filling the camera with red.
        double along = eye.dot(axis);
        double gap = own ? 0 : Math.sqrt(Math.max(0, CAMERA_WARNING_CLEARANCE * CAMERA_WARNING_CLEARANCE
                - eye.subtract(axis.scale(along)).lengthSqr()));
        boolean split = gap > 0 && along + gap > 0 && along - gap < length;
        VertexConsumer glow = buffers.getBuffer(EnergyRenderTypes.glow(EnergyGeometry.WHITE));
        Vec3 across = across(axis, eye);
        if (split) {
            warningSpan(glow, at, axis, across, join, along - gap, width, alpha, tint, surge, true, true);
            warningSpan(glow, at, axis, across, Math.max(join, along + gap), length, width, alpha, tint, surge, false, false);
        } else {
            warningSpan(glow, at, axis, across, join, length, width, alpha, tint, surge, root != null, false);
        }
        if (axis.cross(eye).lengthSqr() < .08 && (!split || along + gap < join)) {
            Vec3 point = knot.subtract(eye);
            float size = Math.min(.1f, (float)point.length() * .017f);
            haze(glow, view, point, size, alpha, tint);
            haze(glow, view, point, size * .4f, alpha, IVORY);
        }
        if (root != null && (own || eye.distanceTo(root) > CAMERA_WARNING_CLEARANCE
                && (!split || along - gap > join || along + gap < root.dot(axis)))) {
            Vec3 start = root.subtract(eye);
            Vec3 prev = root;
            Vec3 normal = across(knot.subtract(root).normalize(), start.reverse());
            float previous = 0;
            int shade = IVORY;
            float headOn = 1 - FxEnvelope.smooth((float)axis.cross(eye).length() / .75f);
            for (int i = 1; i <= LEAD_STEPS; i++) {
                float u = (float)i / LEAD_STEPS;
                Vec3 next = lead(root, axis, join, u);
                int color = mix(IVORY, tint, FxEnvelope.smooth(u * 1.6f));
                float light = alpha * (1 - headOn * FxEnvelope.smooth((u - .46f) / .54f));
                strand(glow, at, prev, next, normal, width * 2, width * 2, previous, light, shade, color);
                prev = next;
                previous = light;
                shade = color;
            }
            if (surge > .01f)
                strand(glow, at, root, knot, across, .02f, .54f, surge * .17f, surge * .46f, IVORY, IVORY);
            gather(glow, view, start, t, surge, own);
        }
    }

    private static void warningSpan(VertexConsumer out, Matrix4f at, Vec3 axis, Vec3 across, double from, double to,
                                    float width, float alpha, int tint, float surge, boolean lead, boolean cut) {
        if (to - from < MIN_LENGTH) return;
        double soft = Math.min((to - from) * .22, .86);
        Vec3 a = axis.scale(from), b = axis.scale(to);
        Vec3 x = axis.scale(from + soft), y = axis.scale(to - soft);
        float start = lead ? alpha : 0;
        strand(out, at, a, x, across, width * 2, width * 7, 0, alpha * .24f, tint, tint);
        strand(out, at, x, y, across, width * 7, width * 13, alpha * .24f, alpha * .48f, tint, tint);
        strand(out, at, y, b, across, width * 13, width * 2, alpha * .48f, 0, tint, tint);
        strand(out, at, a, x, across, width * 2, width * 2.7f, start, alpha, tint, tint);
        strand(out, at, x, y, across, width * 2.7f, width * 3, alpha, alpha, tint, tint);
        strand(out, at, y, b, across, width * 3, width, alpha, cut ? 0 : alpha * .5f, tint, tint);
        strand(out, at, a, x, across, width * .52f, width * .6f, start, alpha, IVORY, IVORY);
        strand(out, at, x, y, across, width * .6f, width * .72f, alpha, alpha, IVORY, IVORY);
        strand(out, at, y, b, across, width * .72f, width * .42f, alpha, cut ? 0 : alpha, IVORY, IVORY);
        if (surge > .01f) {
            strand(out, at, a, y, across, .54f, 1.2f, .46f * surge * start, .7f * surge * alpha, IVORY, GOLD);
            strand(out, at, y, b, across, 1.2f, .1f, .7f * surge * alpha, 0, GOLD, GOLD);
        }
    }

    private static void gather(VertexConsumer out, Matrix4f view, Vec3 start, float t, float surge, boolean own) {
        float distance = (float)start.length();
        if (t < .01f || distance < .2f) return;
        float radius = Math.min(.74f, distance * (own ? .16f : .22f));
        Matrix4f at = facing(view, start);
        float power = (.54f + .46f * t) * t;
        EnergyGeometry.disc(out, at, radius * (1.14f + .92f * surge), 20, .55f * power, 0, .36f, 1, .84f);
        spark(out, at, radius * (.24f + .76f * t + .62f * surge), power);
        for (int i = 0; i < 3; i++) {
            float a = i * 2.0943952f + t * 3.8f;
            Matrix4f ray = new Matrix4f(at).rotateZ(a);
            float r = radius * (1 - t);
            strand(out, ray, new Vec3(r * .55, 0, 0), new Vec3(r * 1.82, 0, 0), UP,
                    .063f * r, .004f * r, t * (1 - t) * 3.4f, 0, IVORY, i == 0 ? ICE : i == 1 ? APRICOT : LILAC);
        }
    }

    private static double junction(Vec3 root, Vec3 axis, double length, boolean own) {
        double offset = root == null ? 0 : Math.max(0, root.dot(axis));
        return offset + Math.min(own ? 3.9 : 1.42, (length - offset) * .46);
    }

    private static Vec3 lead(Vec3 root, Vec3 axis, double join, float u) {
        double axial = root.dot(axis);
        return axis.scale(Mth.lerp(u, axial, join)).add(root.subtract(axis.scale(axial)).scale((1 - u) * (1 - u)));
    }

    private record Section(Vec3 center, float width, float brightness, float fringe, float core, float diffuse,
                           float groundClearance) { }

    private void flash(PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers, Matrix4f view,
                       Vec3 camera, float age, float detail) {
        Vec3 origin = beam.a();
        Vec3 delta = beam.b().subtract(origin);
        double length = delta.length();
        if (length < MIN_LENGTH) return;
        Vec3 axis = delta.scale(1 / length);
        boolean own = !frame.camera().isDetached() && frame.camera().getEntity().getId() == beam.casterId();
        if (releaseTip == null && age < 1.5f) {
            Vec3 tip = crystal(frame, beam, camera);
            if (tip != null && tip.subtract(origin).dot(axis) < length - MIN_LENGTH) releaseTip = tip;
        }
        // A missing pose may arrive on the next render frame. Never light the caster's eye in its place.
        Vec3 root = releaseTip == null ? null : releaseTip.subtract(origin);
        double join = junction(root, axis, length, own);
        Vec3 eye = camera.subtract(origin);
        Matrix4f at = shifted(view, eye.reverse());
        Vec3 across = across(axis, eye);
        double offset = axis.cross(eye).length();
        if (root != null && offset < .025)
            across = across(axis.scale(join).subtract(root).normalize(), eye.subtract(root));
        boolean contact = wall != null && wall.instance() == beam.instance()
                && wall.a().distanceToSqr(beam.b()) < beam.p0() * beam.p0();
        float width = beam.p0() * .5f;
        float flash = 1 - FxEnvelope.smooth((age - 1.25f) / 3.05f);
        float tail = 1 - FxEnvelope.smooth((age - 2) / (BEAM_TICKS - 2));
        float spill = .58f * flash + .28f * tail;
        VertexConsumer surface = buffers.getBuffer(EnergyGeometry.energyType());
        AncientFlashLight.paintFloor(floorLight, surface, view, camera, origin, axis, length, width * (.68f + .32f * flash), spill);
        if (contact)
            AncientFlashLight.paintWall(wallLight, surface, view, camera, wall.a(),
                    width * (.58f + .66f * FxEnvelope.smooth(age / 3f)), .57f * flash + .36f * tail);

        Section[] slices = age < 9 ? sections(root, axis, length, join, eye, own, contact, width, age, detail) : null;
        float sideView = FxEnvelope.smooth((float)offset / 1.7f);
        if (slices != null && sideView > .01f) core(surface, at, slices, axis, across, sideView);
        // Acquire the second buffer only after the floor, wall and white core are complete.
        VertexConsumer glow = buffers.getBuffer(EnergyRenderTypes.glow(EnergyGeometry.WHITE));
        if (slices != null) {
            // A viewer inside the beam sees its soft cross section, not a fan of edge-on strips.
            float visibility = own ? 1 : FxEnvelope.smooth((float)offset / .95f);
            if (visibility > .01f) radiance(glow, at, slices, across, visibility, own && root != null ? 1 - sideView : 0);
            if (root != null && age < 3.4f) {
                Vec3 start = root.subtract(eye);
                float scale = Math.min(width * 1.18f, (float)start.length() * (own ? .19f : .46f));
                if (scale > .025f) spark(glow, facing(view, start), scale, 1 - FxEnvelope.smooth(age / 3.4f));
            }
            // An observer looking down the axis sees the cross section rather than the long sides.
            float axial = (1 - sideView) * (own && length < 2 ? .34f : 1);
            if (axial > 0) {
                boolean forward = frame.camera().getLookVector().dot((float)axis.x, (float)axis.y, (float)axis.z) >= 0;
                double along = eye.dot(axis);
                for (int i = 0; i < slices.length; i++) {
                    Section s = slices[forward ? i : slices.length - 1 - i];
                    double distance = (s.center.dot(axis) - along) * (forward ? 1 : -1);
                    if (distance < (own ? .64 : 1.05) || s.brightness < .02f || s.width < .001f) continue;
                    if (own && root != null && i < LEAD_STEPS && forward) continue;
                    Vec3 p = s.center.subtract(eye);
                    float radius = Math.min(s.width * 2.55f, (float)p.length() * .28f);
                    Matrix4f face = facing(view, p);
                    float light = axial * s.brightness;
                    EnergyGeometry.disc(glow, face, radius, 24, .76f * light, 0, 1, .73f, .29f);
                    EnergyGeometry.disc(glow, face, radius * .57f, 24, light, 0, 1, .98f, .85f);
                    break;
                }
            }
        }
        if (detail > .5f && length - join > 1 && age > 1 && sideView > .05f)
            flow(glow, at, axis, eye, join, length, width, age, tail, sideView);
    }

    /** A fast white crest, then a much thinner gold afterimage. Extinction travels towards the wall. */
    private Section[] sections(Vec3 root, Vec3 axis, double length, double join, Vec3 eye, boolean own,
                               boolean contact, float width, float age, float detail) {
        int neck = root == null ? 0 : LEAD_STEPS;
        int steps = detail > .5f ? Mth.clamp(Mth.ceil((length - join) * .85), 6, 18) : 5;
        int fan = contact ? 7 : 1;
        Section[] result = new Section[neck + steps + fan];
        double run = length - join;
        double shoulder = length - Math.min(2.8, run * .34);
        // Limit the unanchored near fade even for very long beams at low detail.
        double stride = (shoulder - join) / (steps - 1);
        double first = join + (root == null ? Math.min(1.2, stride) : stride);
        for (int i = 0; i < result.length; i++) {
            float flare = Math.max(0, (float)(i - neck - steps + 1) / fan);
            double d = i <= neck ? join : flare > 0 ? Mth.lerp(flare, shoulder, length)
                    : Mth.lerp((i - neck - 1) / (steps - 2.0), first, shoulder);
            float u = i < neck ? i / (float)neck : 1;
            Vec3 p = i < neck ? lead(root, axis, join, u) : axis.scale(d);
            float along = (float)(d / length) * u;
            float local = age - .58f * along;
            float open = .52f + .48f * FxEnvelope.smooth((local + .17f) / 1.12f);
            float close = 1 - FxEnvelope.smooth((local - 1.14f) / 2.55f);
            float fringe = FxEnvelope.env(local + .14f, .83f, .36f, 1.22f);
            float light = 1 - FxEnvelope.smooth((age - 3.85f - along * 3.25f) / 1.9f);
            float swell = 1 + .027f * (float)Math.sin(d * 1.85 - age * 3.7) * close;
            float envelope = .041f + .959f * open * close * swell;
            float taper = FxEnvelope.smooth(u);
            if (i < neck) light *= 1 - FxEnvelope.smooth((age - 2.24f - u) / 1.52f);
            float diffuse = contact ? FxEnvelope.smooth(flare) : 0;
            if (contact) {
                float spread = FxEnvelope.smooth((age + .35f) / 2.65f);
                taper *= 1 + flare * flare * (.44f + .56f * spread);
                // Let the scattered light take over before the wall. A bright last cross
                // section projects an obvious flat polygon even when the sides are soft.
                light *= (1 - .24f * diffuse) * (1 - FxEnvelope.smooth((flare - .61f) / .39f));
                fringe *= 1 - flare;
            } else if (flare >= 1) {
                taper *= .04f;
                light = 0;
            }
            float distance = (float)eye.distanceTo(p);
            float radius = Math.min(width * envelope * taper, distance * (own ? .114f : .42f));
            float clearance = own ? FxEnvelope.smooth((distance - .18f) / .34f)
                    : FxEnvelope.smooth((distance - .65f) / 1.28f);
            light *= clearance * (.64f + .36f * close);
            if (root == null && i == 0) light = 0;
            result[i] = new Section(p, radius, light, fringe, light * (1 - FxEnvelope.smooth(flare * 1.6f)),
                    diffuse, aboveFloor(beam.a().add(p)));
        }
        return result;
    }

    // Reuse the faces already found for the ground reflection. Only soften a known nearby floor.
    private float aboveFloor(Vec3 point) {
        double nearest = 1.01;
        float height = Float.POSITIVE_INFINITY;
        for (AncientFlashLight.Face face : floorLight) {
            double x = face.block().getX() + .5 - point.x;
            double z = face.block().getZ() + .5 - point.z;
            double dy = point.y - face.block().getY() - 1;
            double distance = x * x + z * z;
            if (distance < nearest && dy > .18) {
                nearest = distance;
                height = (float)dy;
            }
        }
        return height;
    }

    private static float floorFade(float height, double offset) {
        return FxEnvelope.smooth((height + (float)offset) / Math.min(.84f, height));
    }

    /** An emissive 3-D spine. Fade the grazing faces so its polygon outline never defines the glow. */
    private static void core(VertexConsumer out, Matrix4f at, Section[] sections, Vec3 axis, Vec3 across, float strength) {
        Vec3 towards = across.cross(axis);
        for (int i = 0; i < RING.length; i++) {
            float[] a = RING[i], b = RING[(i + 1) % RING.length];
            Vec3 left = across.scale(.57f * a[0]).add(towards.scale(.57f * a[1]));
            Vec3 right = across.scale(.57f * b[0]).add(towards.scale(.57f * b[1]));
            float la = .9f * strength * Math.abs(a[1]), ra = .9f * strength * Math.abs(b[1]);
            for (int j = 1; j < sections.length; j++) {
                Section s = sections[j - 1], t = sections[j];
                if (s.core + t.core < .004f) continue;
                vertex(out, at, s.center.add(left.scale(s.width)), WHITE, la * s.core);
                vertex(out, at, s.center.add(right.scale(s.width)), WHITE, ra * s.core);
                vertex(out, at, t.center.add(right.scale(t.width)), WHITE, ra * t.core);
                vertex(out, at, t.center.add(left.scale(t.width)), WHITE, la * t.core);
            }
        }
    }

    // Sample light across the projected axis, not at the hard edge of another uniformly tinted tube.
    private static void radiance(VertexConsumer out, Matrix4f at, Section[] sections, Vec3 across,
                                 float visibility, float headOn) {
        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 side = across.scale(sign);
            int chroma = sign == 1 ? 0xFF261E : 0x23F9FF;
            for (int j = 1; j < sections.length; j++) {
                Section a = sections[j - 1], b = sections[j];
                if (a.brightness + b.brightness < .004f) continue;
                Vec3 p = a.center, q = b.center;
                int left = WHITE, right = WHITE;
                float la = a.brightness * visibility * (1 - headOn * FxEnvelope.smooth((j - 1f) / LEAD_STEPS));
                float lb = b.brightness * visibility * (1 - headOn * FxEnvelope.smooth((float)j / LEAD_STEPS));
                if (la + lb < .004f) continue;
                float ap = la, bp = lb;
                for (int k = 1; k < PROFILE.length; k++) {
                    Band band = PROFILE[k];
                    int sa = mix(band.tint, chroma, band.separation * a.fringe);
                    int sb = mix(band.tint, chroma, band.separation * b.fringe);
                    Vec3 nextP = a.center.add(side.scale(a.width * band.radius));
                    Vec3 nextQ = b.center.add(side.scale(b.width * band.radius));
                    float an = la * Mth.lerp(a.diffuse, band.exposure, band.soft);
                    float bn = lb * Mth.lerp(b.diffuse, band.exposure, band.soft);
                    an *= floorFade(a.groundClearance, nextP.y - a.center.y);
                    bn *= floorFade(b.groundClearance, nextQ.y - b.center.y);
                    vertex(out, at, p, left, ap);
                    vertex(out, at, nextP, sa, an);
                    vertex(out, at, nextQ, sb, bn);
                    vertex(out, at, q, right, bp);
                    ap = an;
                    bp = bn;
                    p = nextP;
                    q = nextQ;
                    left = sa;
                    right = sb;
                }
            }
        }
    }

    /** Only residual light travels after the strike. It breaks up, without looping or lighting the hand again. */
    private static void flow(VertexConsumer out, Matrix4f at, Vec3 axis, Vec3 eye, double join, double length,
                             float width, float age, float tail, float sideView) {
        Vec3 side = transverse(axis), up = axis.cross(side);
        double run = length - join;
        int steps = Mth.clamp(Mth.ceil(run * 1.4), 12, 30);
        // Looking down the axis, a projected helix would read as a rotating flat stamp.
        for (int lane = 0; lane < 3; lane++) {
            Vec3 prev = null;
            float previous = 0;
            int tint = lane == 0 ? GOLD : lane == 1 ? IVORY : APRICOT;
            for (int i = 0; i <= steps; i++) {
                float u = (float)i / steps;
                double d = join + u * run;
                float phase = age - (1.8f + u * 3.7f + lane * .47f);
                float fall = FxEnvelope.env(phase, 1.22f, .36f, 5.15f);
                float spread = FxEnvelope.smooth(phase / 6);
                double turn = lane * 2.1 + d * .79 - age * .38 + .48 * Math.sin(d * 1.05 + lane);
                Vec3 radial = side.scale(Math.cos(turn)).add(up.scale(Math.sin(turn)));
                double offset = width * (.035 + .37 * spread) * (.75 + .22 * Math.sin(d * 1.15 - age * .7));
                Vec3 p = axis.scale(d).add(radial.scale(offset));
                float fade = fall * sideView * (.39f + .13f * (float)Math.sin(d * .94 + lane * 2 - age)) *
                        FxEnvelope.smooth(Math.min(u, 1 - u) * 8) * clearance(eye, p);
                if (prev != null && previous + fade > .008f) {
                    Vec3 n = across(p.subtract(prev).normalize(), eye.subtract(p));
                    strand(out, at, prev, p, n, .026f, .026f, previous, fade, tint, tint);
                    strand(out, at, prev, p, n, .135f, .135f, previous * .23f, fade * .23f, tint, tint);
                }
                prev = p;
                previous = fade;
            }
        }
        int count = Mth.clamp(Mth.ceil(run * 2.7), 12, 56);
        for (int i = 0; i < count; i++) {
            float u = (i + .37f) / count;
            float elapsed = age - (2.5f + u * 3.4f + i % 4 * .22f);
            float fade = FxEnvelope.env(elapsed, 1.6f, 1, 9 + i % 4) * tail;
            if (fade <= .008f) continue;
            float t = elapsed / 12;
            double a = i * 2.39996 + t;
            double r = width * (.025 + (.53 + .12 * (i % 6)) * t);
            double d = join + run * (u + (1 - u) * t * .32);
            if (d >= length) continue;
            Vec3 p = axis.scale(d).add(side.scale(Math.cos(a) * r)).add(up.scale(Math.sin(a) * r));
            Vec3 end = p.add(axis.scale(Math.min(length - d, (.064 + .042 * (i % 5)) * (1 - .6 * t))));
            int tint = i % 7 == 0 ? ICE : i % 4 == 0 ? APRICOT : GOLD;
            Vec3 mid = p.lerp(end, .6);
            float alpha = fade * clearance(eye, p) * sideView;
            if (alpha < .008f) continue;
            Vec3 n = across(axis, eye.subtract(p));
            float size = .012f + .004f * (i % 3);
            strand(out, at, p, mid, n, size, size, 0, alpha, tint, IVORY);
            strand(out, at, mid, end, n, size, size, alpha, 0, IVORY, tint);
        }
    }

    private static float clearance(Vec3 eye, Vec3 p) {
        return FxEnvelope.smooth(((float)eye.distanceTo(p) - 1.2f) / 1.4f);
    }

    // The light spreads along the surface, with a soft shoulder in the air on the incident side.
    private void impact(VertexConsumer out, Matrix4f view, Vec3 camera, AncientSpellFx hit, float age, float detail) {
        boolean block = hit.targetId() < 0;
        Vec3 normal = block ? hit.b().subtract(hit.a()) : beam == null ? UP : beam.a().subtract(beam.b());
        if (normal.lengthSqr() < 1e-6) return;
        normal = normal.normalize();
        Vec3 contact = (block ? FxAnchor.hit(hit.a(), normal) : hit.a()).subtract(camera);
        float scale = Math.min(block ? 1 : .63f, (float)contact.length() * .21f);
        if (scale < .02f) return;
        float peak = 1 - FxEnvelope.smooth((age - 1.32f) / 3.48f);
        float tail = 1 - FxEnvelope.smooth((age - 1.4f) / (WALL_TICKS - 1.4f));
        float spread = 1 - (float)Math.exp(-.62 * (age + .28f));
        float width = scale * (1.91f + 2.06f * spread);
        int sides = detail > .5f ? 24 : 14;
        float height = aboveFloor(hit.a());
        scatter(out, view, contact, normal, width, scale * 3.25f, .11f * peak + .18f * tail, GOLD, sides, block, height);
        scatter(out, view, contact, normal, width * .78f, scale * 2.52f, .16f * peak + .2f * tail, IVORY, sides, block, height);
        scatter(out, view, contact, normal, width * .48f, scale * 1.92f, .44f * peak + .17f * tail, WHITE, sides, block, height);
        if (detail <= .5f) return;

        Vec3 side = transverse(normal);
        Vec3 up = normal.cross(side);
        // Sparse points travel through the volume. No flat star, contour or solid cap.
        for (int i = 0; i < 25; i++) {
            float t = (age - (i * 17 % 23) * .096f) / WALL_TICKS;
            if (t <= 0) continue;
            float travel = 1 - (1 - t) * (1 - t) * (1 - t);
            double angle = i * 2.399963 + .33 * Math.sin(4.3 * i);
            Vec3 radial = side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            double axial = .13 + .71 * ((i * 13 % 23) / 22.0);
            if (!block && (i & 1) == 0) axial = -axial;
            Vec3 ray = radial.scale(Math.sqrt(1 - axial * axial)).add(normal.scale(axial));
            float distance = scale * (.48f + travel * (1.15f + (i * 7 % 11) * .151f));
            Vec3 head = contact.add(ray.scale(distance));
            float intensity = FxEnvelope.smooth(t * 11) * tail * (.37f + .075f * (i * 7 % 9));
            float size = scale * (.012f + .003f * (i % 7)) * (1 - .38f * t);
            int tint = i % 8 == 0 ? ICE : i % 3 == 0 ? IVORY : GOLD;
            haze(out, view, head, size, intensity, WHITE);
            haze(out, view, head, size * 4.7f, intensity * .21f, tint);
        }
    }

    // Project an ellipsoid in its unit sphere. Compress only the wall-facing half along
    // the normal so that every depth shares one peak and no separated discs appear edge-on.
    private static void scatter(VertexConsumer out, Matrix4f view, Vec3 contact, Vec3 normal, float radius,
                                float depth, float intensity, int tint, int sides, boolean block, float height) {
        if (intensity < .004f) return;
        double offset = block ? depth * .143 : 0;
        Vec3 center = contact.add(normal.scale(offset));
        Vec3 ray = stretch(center, normal, 1 / radius, 1 / depth).normalize();
        if (ray.lengthSqr() < .5) return;
        Vec3 across = across(normal, ray);
        Vec3 u = across.scale(radius);
        Vec3 outward = ray.cross(across);
        Vec3 v = stretch(outward, normal, radius, depth);
        Vec3 back = block ? stretch(outward, normal, radius, (float)offset) : v;
        Vec3 last = u;
        for (int i = 1; i <= sides; i++) {
            double angle = i * Math.PI * 2 / sides;
            Vec3 next = u.scale(Math.cos(angle)).add((i <= sides / 2 ? v : back).scale(Math.sin(angle)));
            Vec3 left = center, right = center;
            float prevLeft = intensity, prevRight = intensity;
            for (int k = 1; k < GAUSSIAN.length; k++) {
                float r = k / (float)(GAUSSIAN.length - 1);
                float alpha = intensity * GAUSSIAN[k];
                Vec3 a = center.add(last.scale(r)), b = center.add(next.scale(r));
                float nextLeft = alpha * floorFade(height, a.y - contact.y);
                float nextRight = alpha * floorFade(height, b.y - contact.y);
                vertex(out, view, left, tint, prevLeft);
                vertex(out, view, a, tint, nextLeft);
                vertex(out, view, b, tint, nextRight);
                vertex(out, view, right, tint, prevRight);
                left = a;
                right = b;
                prevLeft = nextLeft;
                prevRight = nextRight;
            }
            last = next;
        }
    }

    private static Vec3 stretch(Vec3 point, Vec3 axis, float radius, float depth) {
        return point.scale(radius).add(axis.scale(point.dot(axis) * (depth - radius)));
    }

    private static void haze(VertexConsumer out, Matrix4f view, Vec3 p, float radius, float alpha, int tint) {
        if (alpha < .008f || p.lengthSqr() < .04) return;
        EnergyGeometry.disc(out, facing(view, p), radius, 8, alpha, 0,
                (tint >> 16 & 255) / 255f, (tint >> 8 & 255) / 255f, (tint & 255) / 255f);
    }

    private static void spark(VertexConsumer out, Matrix4f at, float radius, float power) {
        EnergyGeometry.disc(out, at, radius, 20, .47f * power, 0, 1, .68f, .2f);
        EnergyGeometry.disc(out, at, radius * .52f, 16, .91f * power, 0, 1, .93f, .56f);
        EnergyGeometry.disc(out, at, radius * .21f, 12, power, 0, 1, 1, 1);
    }

    private static void strand(VertexConsumer out, Matrix4f at, Vec3 a, Vec3 b, Vec3 across, float from, float to,
                               float near, float far, int first, int last) {
        for (int sign = -1; sign <= 1; sign += 2) {
            vertex(out, at, a, first, near);
            vertex(out, at, a.add(across.scale(sign * from)), first, 0);
            vertex(out, at, b.add(across.scale(sign * to)), last, 0);
            vertex(out, at, b, last, far);
        }
    }

    private static Vec3 across(Vec3 axis, Vec3 eye) {
        Vec3 n = axis.cross(eye);
        return n.lengthSqr() < 1e-7 ? transverse(axis) : n.normalize();
    }

    private static Matrix4f facing(Matrix4f view, Vec3 relative) {
        return shifted(view, relative).rotate(face(relative.reverse().normalize()));
    }

    private static int mix(int a, int b, float t) {
        return (int)Mth.lerp(t, a >> 16 & 255, b >> 16 & 255) << 16
                | (int)Mth.lerp(t, a >> 8 & 255, b >> 8 & 255) << 8
                | (int)Mth.lerp(t, a & 255, b & 255);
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
