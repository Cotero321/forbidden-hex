package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx.Phase;
import com.example.akaishi.forbidden.magic.ancient.AncientStanceBlade;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

/** The hands and the blade use the same grip coordinates in each render pass. */
@Mod.EventBusSubscriber(modid = "forbidden_hex", value = Dist.CLIENT)
public final class AncientCombatPose {
    // Centered Java item space: both grip centers lie in leather; the guard support sits on the flat.
    private static final double GRIP_Y = (-7.85 - 8) / 16;
    private static final Vec3 LOWER_GRIP = new Vec3(0, (-11.98 - 8) / 16, 0);
    private static final Vec3 GUARD_PALM = new Vec3(-.92 / 16, (6.75 - 8) / 16, .78 / 16);
    private static final float FIRST_PERSON_BLADE_SCALE = 1f;
    private static final float THIRD_PERSON_BLADE_SCALE = .67f;
    private static final Map<AbstractClientPlayer, Swing> SWINGS = new WeakHashMap<>();
    // The server only advances its stroke cycle for an accepted strike and announces that stroke with the
    // blade wave. Rejected clicks send nothing, so following the last confirmed stroke keeps pose and wave aligned.
    private static final Map<AbstractClientPlayer, Stroke> CONFIRMED = new WeakHashMap<>();
    private static final Map<PlayerModel<?>, TorsoBase> TORSOS = new WeakHashMap<>();

    private record TorsoBase(PartPose body, PartPose head, PartPose rightArm, PartPose leftArm, PartPose hat) {}

    enum Stroke { THRUST, FORWARD_CUT, RISING_CUT;
        Stroke next() {
            return switch (this) {
                case THRUST -> FORWARD_CUT;
                case FORWARD_CUT -> RISING_CUT;
                case RISING_CUT -> THRUST;
            };
        }
    }

    /**
     * The stroke runs on its own clock, sized to the blade's attack interval rather than vanilla's
     * 6-tick arm swing, so the coil, the burst and the follow-through each have time to read.
     */
    private record Swing(InteractionHand hand, ItemStack blade, Stroke stroke, float duration, long startTick,
                         PoseFrame start, boolean suppressed) {
        boolean matches(InteractionHand usedHand, ItemStack held) {
            return hand == usedHand && (blade == held || AncientStanceBlade.sameBlade(blade, held));
        }

        float progress(AbstractClientPlayer player, float partial) {
            return (float)((player.level().getGameTime() - startTick + partial) / duration);
        }

        boolean active(AbstractClientPlayer player, float partial) {
            float progress = progress(player, partial);
            return progress >= 0 && progress < 1;
        }

        Swing suppress() { return suppressed ? this : new Swing(hand, blade, stroke, duration, startTick, start, true); }
    }

    private static final float MIN_STROKE_TICKS = 6, MAX_STROKE_TICKS = 13;

    private static float strokeTicks(ItemStack blade, int vanilla) {
        double rate = blade.hasTag() ? blade.getTag().getDouble("AttacksPerSecond") : 0;
        float interval = rate > 0 ? (float)(20 / Mth.clamp(rate, 1, 4)) : vanilla;
        return Mth.clamp(interval, Math.max(vanilla, MIN_STROKE_TICKS), MAX_STROKE_TICKS);
    }

    record Cue(Phase phase, InteractionHand hand, float age, PoseFrame start) {
        int priority() { return phase == Phase.COMMIT ? 3 : phase == Phase.RESIST ? 2 : 1; }

        PoseFrame frame() {
            return switch (phase) {
                case CHARGE -> start.toward(HELD, FxEnvelope.smooth(age / 2.15f))
                        .toward(READY, FxEnvelope.smooth((age - AncientStanceBlade.GUARD_TICKS) / 2f));
                case RESIST -> {
                    if (age < .72f) yield start.toward(RECOIL, FxEnvelope.smooth(age / .72f));
                    yield RECOIL.toward(HELD, FxEnvelope.smooth((age - .72f) / 2.03f))
                            .toward(READY, FxEnvelope.smooth((age - 2.75f) / 4.25f));
                }
                case COMMIT -> executionPose(age, start);
                default -> READY;
            };
        }
    }

    private record Action(InteractionHand hand, HumanoidArm arm, Phase phase, float time, Stroke stroke, PoseFrame frame) {
        boolean execute() { return phase == Phase.COMMIT; }

        float guardWeight() { return frame.guardWeight(); }

        float bladeCharge() {
            if (execute()) return (float)Math.sin(Math.PI * Mth.clamp((time - 1.15f) / 7.8f, 0, 1));
            if (stroke == null) return phase == Phase.RESIST ? .62f * (1 - smooth(time / 3)) : 0;
            float release = switch (stroke) {
                case THRUST -> THRUST_RELEASE;
                case FORWARD_CUT -> FORWARD_CUT.release();
                case RISING_CUT -> RISING_CUT.release();
            };
            return smooth((time - release * .5f) / .16f) * (1 - smooth((time - .62f) / .34f));
        }

        AncientBladeTrail.Motion trailMotion() {
            if (phase == Phase.CHARGE || phase == Phase.RESIST) return AncientBladeTrail.Motion.GUARD;
            if (execute()) return time >= 1.7f && time <= 7.8f ? AncientBladeTrail.Motion.EXECUTION : AncientBladeTrail.Motion.SETTLE;
            if (stroke == null) return AncientBladeTrail.Motion.IDLE;
            return switch (stroke) {
                case THRUST -> time >= THRUST_CONTACT && time < THRUST_PAUSE_END ? AncientBladeTrail.Motion.THRUST_CONTACT
                        : time >= THRUST_RELEASE && time < THRUST_CONTACT ? AncientBladeTrail.Motion.THRUST : AncientBladeTrail.Motion.SETTLE;
                case FORWARD_CUT -> FORWARD_CUT.sweeping(time) ? AncientBladeTrail.Motion.CUT : AncientBladeTrail.Motion.SETTLE;
                case RISING_CUT -> RISING_CUT.sweeping(time) ? AncientBladeTrail.Motion.CUT : AncientBladeTrail.Motion.SETTLE;
            };
        }
    }

    private record Rig(Vec3 grip, Vec3 direction, float roll, float scale) {
        Quaternionf rotation() {
            return Axis.ZP.rotation((float) Math.atan2(-direction.x, direction.y))
                    .mul(Axis.XP.rotation((float) Math.asin(direction.z)))
                    .mul(Axis.YP.rotationDegrees(roll));
        }

        Vec3 supportOffset(Action action) {
            float brace = supportContact(action.guardWeight());
            Vec3 palm = LOWER_GRIP.lerp(GUARD_PALM.multiply(side(action.arm()), 1, 1), brace);
            // Raise the support hand off the broad face during the change of grips so it clears the crossguard.
            palm = palm.add(0, 0, .24 * brace * (1 - brace));
            return rotated(palm.subtract(0, GRIP_Y, 0).scale(scale));
        }

        Vec3 supportAxis(Action action) {
            return direction.lerp(rotated(new Vec3(0, 0, 1)), supportContact(action.guardWeight()));
        }

        private Vec3 rotated(Vec3 local) {
            Vector3f out = rotation().transform(vector(local));
            return new Vec3(out.x, out.y, out.z);
        }
    }

    // Right-side view-space choreography. Mirror the entire pose for a left-hand grip.
    // Rotations are in degrees; torso weight shifts are in model pixels for the world rig.
    private record Body(float yaw, float pitch, float roll, float down, float forward) {
        private static final Body STILL = new Body(0, 0, 0, 0, 0);

        Body toward(Body next, float t) {
            return new Body(Mth.lerp(t, yaw, next.yaw), Mth.lerp(t, pitch, next.pitch),
                    Mth.lerp(t, roll, next.roll), Mth.lerp(t, down, next.down), Mth.lerp(t, forward, next.forward));
        }
    }

    private record Key(Vec3 grip, Vec3 axis, float roll, Body body, Vec3 firstGrip, Vec3 firstAxis, float firstRoll) {
        Key(Vec3 grip, Vec3 axis, float roll, Body body) {
            this(grip, axis, roll, body, grip, axis, roll);
        }

        Key firstPlacement(Vec3 position, Vec3 direction, float roll) {
            return new Key(grip, axis, this.roll, body, position, direction.normalize(), roll);
        }

        Key firstPosition(double x, double y, double z) {
            return firstPlacement(new Vec3(x, y, z), firstAxis, firstRoll);
        }

        Key edgeLeading(Vec3 travel, Vec3 firstTravel) {
            return new Key(grip, axis, edgeRoll(axis.normalize(), travel, roll), body, firstGrip,
                    firstAxis, edgeRoll(firstAxis.normalize(), firstTravel, firstRoll));
        }

        Key(double x, double y, double z, double dx, double dy, double dz, float roll) {
            this(new Vec3(x, y, z), new Vec3(dx, dy, dz), roll, Body.STILL);
        }

        Key toward(Key next, float amount) {
            return new Key(grip.lerp(next.grip, amount), axis.lerp(next.axis, amount), roll + amount * Mth.wrapDegrees(next.roll - roll),
                    body.toward(next.body, amount), firstGrip.lerp(next.firstGrip, amount), firstAxis.lerp(next.firstAxis, amount),
                    firstRoll + amount * Mth.wrapDegrees(next.firstRoll - firstRoll));
        }
    }

    record PoseFrame(Key key, float guardWeight, float aimWeight, float thrustAlignment, float supportGrip) {
        PoseFrame(Key key, float guardWeight, float aimWeight) { this(key, guardWeight, aimWeight, 0, 1); }

        PoseFrame toward(PoseFrame next, float amount) {
            return new PoseFrame(key.toward(next.key, amount), Mth.lerp(amount, guardWeight, next.guardWeight),
                    Mth.lerp(amount, aimWeight, next.aimWeight), Mth.lerp(amount, thrustAlignment, next.thrustAlignment),
                    Mth.lerp(amount, supportGrip, next.supportGrip));
        }
    }

    /** The actual moving edge leads the cut. Derive wrist roll from the useful cutting part of the blade. */
    private static final double CUT_SAMPLE_RADIUS = (AncientSpellbladeGeometry.TIP_Y - GRIP_Y) * .76;
    private record Cut(Key load, Key control, Key finish, float release, float finishTime, float settle) {
        Key keyAt(float t) { return load.toward(control, t).toward(control.toward(finish, t), t); }

        float pathTime(float time) { return smooth((time - release) / (finishTime - release)); }

        float rollBlend(float time) {
            if (time < release) return smooth(time / release);
            if (time > settle) return 1 - smooth((time - settle) / (1 - settle));
            return 1;
        }

        private Key cuttingKey(float t) {
            Key before = keyAt(Math.max(0, t - .018f)), after = keyAt(Math.min(1, t + .018f));
            return keyAt(t).edgeLeading(bladePoint(after, false).subtract(bladePoint(before, false)),
                    bladePoint(after, true).subtract(bladePoint(before, true)));
        }

        PoseFrame at(float time, PoseFrame start, PoseFrame rest) {
            if (time < release) return start.toward(oneHanded(cuttingKey(0)), smooth(time / release));
            if (time < finishTime) return oneHanded(cuttingKey(pathTime(time)));
            PoseFrame follow = oneHanded(cuttingKey(1));
            return time < settle ? follow : follow.toward(rest, smooth((time - settle) / (1 - settle)));
        }

        boolean sweeping(float time) { return time >= release && time <= settle; }
    }

    private static Vec3 bladePoint(Key key, boolean first) {
        Vec3 grip = first ? key.firstGrip() : key.grip();
        Vec3 axis = first ? key.firstAxis() : key.axis();
        return grip.add(axis.normalize().scale(CUT_SAMPLE_RADIUS * (first ? FIRST_PERSON_BLADE_SCALE : THIRD_PERSON_BLADE_SCALE)));
    }

    private static float edgeRoll(Vec3 axis, Vec3 travel, float fallback) {
        Vec3 tangent = travel.subtract(axis.scale(travel.dot(axis)));
        if (tangent.lengthSqr() < 1e-7) return fallback;
        Quaternionf basis = new Rig(Vec3.ZERO, axis, 0, 1).rotation();
        Vector3f local = basis.conjugate().transform(vector(tangent));
        // Rotating around local Y sends the model's +X cutting edge toward -Z.
        return (float)Math.toDegrees(Math.atan2(-local.z, local.x));
    }

    private static float smooth(float value) { return FxEnvelope.smooth(Mth.clamp(value, 0, 1)); }
    private static PoseFrame aimed(Key key) { return new PoseFrame(key, 0, 1); }
    private static PoseFrame oneHanded(Key key) { return new PoseFrame(key, 0, 1, 0, 0); }

    private static Key key(double x, double y, double z, double dx, double dy, double dz, float roll, Body body) {
        return new Key(new Vec3(x, y, z), new Vec3(dx, dy, dz).normalize(), roll, body);
    }

    // The broad face lies on the model's Z plane. Rotate its X cutting edge toward -Z at rest.
    private static final PoseFrame READY = new PoseFrame(new Key(.39, -.56, -1.57, .345, .938, -.045, 88)
            .firstPlacement(new Vec3(.49, -.67, -1.74), new Vec3(.19, .91, -.37), 87), 0, 0);
    private static final PoseFrame HELD = new PoseFrame(new Key(.38, -.47, -1.63, -.91, .38, -.14, 5)
            .firstPosition(.59, -.63, -1.86), 1, .45f);
    private static final PoseFrame RECOIL = new PoseFrame(new Key(.41, -.53, -1.47, -.88, .40, -.25, -8)
            .firstPosition(.61, -.69, -1.71), 1, .45f);
    private static final PoseFrame EXECUTION_READY = aimed(new Key(.43, -.36, -1.27, .42, .60, -.68, -29)
            .firstPlacement(new Vec3(.51, -.68, -1.50), new Vec3(.42, .60, -.68), 65));
    private static final PoseFrame EXECUTION_DRIVE = aimed(new Key(.48, -.29, -2.12, .065, .54, -.84, 18)
            .firstPlacement(new Vec3(.51, -.58, -2.18), new Vec3(.065, .54, -.84), 84));
    private static final PoseFrame EXECUTION_FINISH = aimed(new Key(.37, -.16, -1.99, .16, .83, -.54, 27)
            .firstPlacement(new Vec3(.40, -.64, -2.01), new Vec3(.16, .83, -.54), 84));
    private static final float THRUST_RELEASE = .29f;
    private static final float THRUST_CONTACT = .49f;
    private static final float THRUST_PAUSE_END = .61f;
    private static final float THRUST_FOLLOW = .68f;
    private static final float THRUST_RETRACT = .88f;
    private static final Vec3 FIRST_THRUST_AXIS = new Vec3(-.16, .22, -1).normalize();
    private static final Vec3 FIRST_THRUST_LOAD = new Vec3(.51, -.71, -1.38);
    // Third person chambers the hilt beside the head with the point forward (an ox guard), then drives the
    // arm out to full extension at shoulder height. A hilt parked at the hip only slid the blade along its
    // own axis, which both third-person cameras see end-on: the arm and the torso have to carry the read.
    private static final Key THRUST_LOAD = key(.52, .25, -1.13, -.18, -.12, -1, 130,
            new Body(-25, -3, 6, .40f, -.60f)).firstPlacement(FIRST_THRUST_LOAD, FIRST_THRUST_AXIS, 120);
    // Drive from the sword side, not the centre line: a hilt on the midline sat in front of the chin for the
    // front camera and behind the torso for the back camera.
    private static final Key THRUST_HIT = key(.36, -.24, -1.74, -.25, -.04, -1, 130,
            new Body(20, 14, -3, .95f, 1.40f))
            .firstPlacement(FIRST_THRUST_LOAD.add(FIRST_THRUST_AXIS.scale(.87)), FIRST_THRUST_AXIS, 120);
    private static final Key THRUST_FOLLOW_KEY = key(.34, -.25, -1.78, -.24, -.04, -1, 130,
            new Body(22, 15, -3, 1.0f, 1.50f))
            .firstPlacement(FIRST_THRUST_LOAD.add(FIRST_THRUST_AXIS.scale(.91)), FIRST_THRUST_AXIS, 120);
    // A descending diagonal: high right to low left. The sweep plane is the old level cut turned ~20 degrees
    // about the view axis (12 in first person, where a steeper finish would leave the bottom of the frame),
    // so the wake shows its face from the front and back cameras instead of collapsing into a line.
    private static final Cut FORWARD_CUT = new Cut(
            // Third person loads above the shoulder with the tip raised behind it; a grip level with the
            // shoulder made the rigid vanilla arm stick straight out sideways.
            key(.58, .34, -1.19, .38, .88, .29, 97, new Body(-37, -4, 10, .08f, -.50f))
                    .firstPlacement(new Vec3(1.02, -.51, -2.33), new Vec3(.916, .266, -.30), 0),
            // Mid-swing chops forward and down rather than straight ahead: a level pass keeps the forward
            // axis inside the sweep plane, which front and back cameras then see edge-on.
            key(.30, -.38, -2.72, .045, -.41, -.91, 131, new Body(-1, 15, 1, .70f, 1.30f))
                    .firstPlacement(new Vec3(.23, -.50, -2.92), new Vec3(.025, .17, -1), 0),
            // Settle at the hip, not the thigh: a low finish dragged the whole wake across the legs.
            key(-.60, -.50, -1.92, -.955, -.06, -.29, 83, new Body(46, 13, -12, .74f, .88f))
                    .firstPlacement(new Vec3(-.75, -.77, -2.43), new Vec3(-.963, -.082, -.263), 0),
            // A longer gather, then a faster drop: the weight reads in the downswing, not in the wind-up.
            .25f, .62f, .72f);
    private static final Cut RISING_CUT = new Cut(
            // Low guard with the tip angled forward above the ground; a steeper tip sank into the floor and
            // the clipped wake read as a lozenge at the feet.
            key(.70, -.80, -1.62, .55, -.38, -.74, 62, new Body(-34, 16, 10, 1.26f, -.29f))
                    // First person keeps the low guard on screen: a tip-down load hides the blade below the frame.
                    .firstPlacement(new Vec3(.92, -.96, -2.30), new Vec3(.70, -.14, -.70), 0),
            key(.22, -.33, -3.05, .09, .38, -.92, 60, new Body(6, 6, -1, .57f, 1.28f))
                    .firstPlacement(new Vec3(.28, -.70, -2.88), new Vec3(.10, .40, -.91), 0),
            // Finish high in front, tip still leaning forward: ending above and behind the head read as
            // shouldering the blade rather than completing a cut.
            key(-.40, .36, -2.10, -.45, .80, -.40, 95, new Body(40, -4, -9, -.30f, .80f))
                    .firstPlacement(new Vec3(-.55, -.30, -2.43), new Vec3(-.54, .835, -.105), 0),
            .245f, .71f, .775f);

    private static PoseFrame thrust(float time, PoseFrame start, PoseFrame rest) {
        if (time < THRUST_RELEASE) return start.toward(axial(THRUST_LOAD), smooth(time / THRUST_RELEASE));
        if (time < THRUST_CONTACT) return axial(THRUST_LOAD.toward(THRUST_HIT,
                smooth((time - THRUST_RELEASE) / (THRUST_CONTACT - THRUST_RELEASE))));
        if (time < THRUST_PAUSE_END) return axial(THRUST_HIT);
        if (time < THRUST_FOLLOW) return axial(THRUST_HIT.toward(THRUST_FOLLOW_KEY,
                smooth((time - THRUST_PAUSE_END) / (THRUST_FOLLOW - THRUST_PAUSE_END))));
        if (time < THRUST_RETRACT) return axial(THRUST_FOLLOW_KEY.toward(THRUST_LOAD,
                smooth((time - THRUST_FOLLOW) / (THRUST_RETRACT - THRUST_FOLLOW))));
        return axial(THRUST_LOAD).toward(rest, smooth((time - THRUST_RETRACT) / (1 - THRUST_RETRACT)));
    }

    private static PoseFrame axial(Key key) { return new PoseFrame(key, 0, 1, 1, 1); }

    private AncientCombatPose() {}

    private static boolean isBlade(ItemStack stack) { return stack.getItem() instanceof AncientStanceBlade; }

    /** Called in vanilla's accepted branch, just before the old swing clock is overwritten. */
    public static void onSwing(AbstractClientPlayer player, InteractionHand hand, int duration) {
        ItemStack blade = player.getItemInHand(hand);
        Swing previous = SWINGS.get(player);
        if (!isBlade(blade)) {
            SWINGS.remove(player);
            CONFIRMED.remove(player);
            return;
        }
        Action prior = action(player, Minecraft.getInstance().getFrameTime());
        PoseFrame start = prior != null && prior.hand() == hand ? prior.frame() : READY;
        boolean fresh = previous == null || !previous.matches(hand, blade);
        if (fresh) CONFIRMED.remove(player);
        Stroke confirmed = CONFIRMED.get(player);
        Stroke next = fresh ? Stroke.THRUST : confirmed != null ? confirmed.next() : previous.stroke().next();
        SWINGS.put(player, new Swing(hand, blade, next, strokeTicks(blade, Math.max(duration, 1)),
                player.level().getGameTime(), start, prior != null && prior.execute()));
    }

    /** Record the pose before inserting the new cue; a later guard must not release a half-played swing. */
    static PoseFrame beginCue(LivingEntity holder, InteractionHand hand, float partial) {
        if (!(holder instanceof AbstractClientPlayer player)) return READY;
        Action prior = action(player, partial);
        Swing swing = SWINGS.get(player);
        if (swing != null && swing.active(player, partial)) SWINGS.put(player, swing.suppress());
        return prior != null && prior.hand() == hand ? prior.frame() : READY;
    }

    static void clear() {
        SWINGS.clear();
        CONFIRMED.clear();
    }

    /** Called for a blade wave's BEGIN: the stroke the server actually committed for this caster. */
    static void confirmStroke(ClientLevel level, int casterId, int flags) {
        if (level.getEntity(casterId) instanceof AbstractClientPlayer player)
            CONFIRMED.put(player, Stroke.values()[Math.min(2, flags & 3)]);
    }

    public static boolean overridesVanillaSwing(LivingEntity entity) {
        return entity instanceof AbstractClientPlayer player && action(player, Minecraft.getInstance().getFrameTime()) != null;
    }

    /** PlayerRenderer shares its model across players. Restore pivots before vanilla evaluates the next pose. */
    public static void restoreTorso(PlayerModel<?> model) {
        TorsoBase base = TORSOS.remove(model);
        if (base == null) return;
        model.body.loadPose(base.body());
        model.head.loadPose(base.head());
        model.rightArm.loadPose(base.rightArm());
        model.leftArm.loadPose(base.leftArm());
        model.hat.loadPose(base.hat());
    }

    private static Action action(AbstractClientPlayer player, float partial) {
        Action action = resolve(player, partial);
        if (action == null || action.frame().supportGrip() <= 0 || !frontView(player)) return action;
        // Facing the camera the off hand would cross the chest and hide the blade; keep the sword one-handed.
        PoseFrame f = action.frame();
        return new Action(action.hand(), action.arm(), action.phase(), action.time(), action.stroke(),
                new PoseFrame(f.key(), f.guardWeight(), f.aimWeight(), f.thrustAlignment(), 0));
    }

    private static boolean frontView(AbstractClientPlayer player) {
        var client = Minecraft.getInstance();
        return client.getCameraEntity() == player && !AncientExecutionCamera.activeFrame()
                && client.options.getCameraType() == net.minecraft.client.CameraType.THIRD_PERSON_FRONT;
    }

    private static Action resolve(AbstractClientPlayer player, float partial) {
        if (!player.isAlive() || player.isSpectator() || player.isSleeping()) return null;
        Cue cue = AncientFxDirector.stanceCue(player, partial);
        if (cue != null && !isBlade(player.getItemInHand(cue.hand()))) cue = null;
        if (cue != null && cue.phase() == Phase.COMMIT) return fromCue(player, cue);
        Swing swing = SWINGS.get(player);
        if (swing != null && !swing.matches(swing.hand(), player.getItemInHand(swing.hand()))) {
            SWINGS.remove(player);
            swing = null;
        }
        if (swing != null && !swing.suppressed() && swing.active(player, partial)) {
            // Own clock: the stroke outlasts vanilla's 6-tick arm swing, so swingTime cannot drive it.
            float progress = Mth.clamp(swing.progress(player, partial), 0, 1);
            PoseFrame rest = cue != null && cue.hand() == swing.hand() ? cue.frame() : READY;
            PoseFrame frame = switch (swing.stroke()) {
                case THRUST -> thrust(progress, swing.start(), rest);
                case FORWARD_CUT -> FORWARD_CUT.at(progress, swing.start(), rest);
                case RISING_CUT -> RISING_CUT.at(progress, swing.start(), rest);
            };
            return new Action(swing.hand(), arm(player, swing.hand()), Phase.HIT, progress, swing.stroke(), frame);
        }
        if (cue != null) return fromCue(player, cue);
        if (isBlade(player.getMainHandItem())) return new Action(InteractionHand.MAIN_HAND, player.getMainArm(), Phase.UPDATE, 0, null, READY);
        if (isBlade(player.getOffhandItem())) return new Action(InteractionHand.OFF_HAND, player.getMainArm().getOpposite(), Phase.UPDATE, 0, null, READY);
        return null;
    }

    private static Action fromCue(AbstractClientPlayer player, Cue cue) {
        return new Action(cue.hand(), arm(player, cue.hand()), cue.phase(), cue.age(), null, cue.frame());
    }

    private static HumanoidArm arm(AbstractClientPlayer player, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
    }

    private static double side(HumanoidArm arm) { return arm == HumanoidArm.RIGHT ? 1 : -1; }

    static boolean holdsBlade(LivingEntity entity) {
        return isBlade(entity.getMainHandItem()) || isBlade(entity.getOffhandItem());
    }

    /** For the pose mixin: while a blade is held the swing animation already posed the flash gesture. */
    public static boolean holdsBladeForFlash(LivingEntity entity) { return holdsBlade(entity); }

    /**
     * The local visual library only consults the blade while one is held, so a swing with something else and no blade in either
     * hand no longer reaches {@link #onSwing}. Drop that player's stroke cycle here, as onSwing would have.
     */
    @SubscribeEvent
    public static void clientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || (SWINGS.isEmpty() && CONFIRMED.isEmpty())) return;
        SWINGS.keySet().removeIf(player -> player.swinging && !holdsBlade(player));
        CONFIRMED.keySet().removeIf(player -> player.swinging && !holdsBlade(player));
    }

    /** One first-person hand of the local player, called by the local visual library; {@code true} skips vanilla for this hand. */
    static boolean firstPerson(InteractionHand hand, ItemStack stack, float partial, PoseStack pose,
                               MultiBufferSource buffers, int light) {
        var client = Minecraft.getInstance();
        var player = client.player;
        if (player == null || client.getCameraEntity() != player || !client.options.getCameraType().isFirstPerson()) return false;
        Action action = action(player, partial);
        if (action == null) return false;
        if (hand != action.hand()) return true;
        if (!isBlade(stack) || !(client.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer)) return false;
        Rig rig = firstPersonRig(action);
        firstArm(player, renderer.getModel(), action.arm(), rig.grip(), rig.direction(), 1, pose, buffers, light);
        float support = action.frame().supportGrip();
        HumanoidArm offArm = action.arm().getOpposite();
        Vec3 freeHand = new Vec3(side(offArm) * .96, -1.08, -.94);
        Vec3 supportHand = freeHand.lerp(rig.grip().add(rig.supportOffset(action)), support);
        firstArm(player, renderer.getModel(), offArm, supportHand, rig.supportAxis(action), support,
                pose, buffers, light);
        paint(player, stack, action, rig, pose, buffers, light, null);
        return true;
    }

    private static Vec3 palm(AbstractClientPlayer player, HumanoidArm arm) {
        double palmX = ("slim".equals(player.getModelName()) ? .5 : 1) / 16d;
        return new Vec3(-side(arm) * palmX, .542, 0);
    }

    private static Quaternionf aim(Vec3 localPalm, Vec3 direction) {
        Vec3 axis = direction.normalize();
        Vec3 from = localPalm.normalize();
        return new Quaternionf().rotationTo(0, 1, 0, (float)axis.x, (float)axis.y, (float)axis.z)
                .mul(new Quaternionf().rotationTo((float)from.x, (float)from.y, (float)from.z, 0, 1, 0));
    }

    /**
     * Roll the arm about its own length so the closed fist (the hand's local -Z, which vanilla uses as the
     * held-item axis) wraps the handle: the blade then passes through the fist instead of crossing the wrist.
     */
    private static Quaternionf grip(Quaternionf base, Vec3 armDirection, Vec3 blade, float weight) {
        if (blade == null || weight <= 0) return base;
        Vector3f d = new Vector3f((float)armDirection.x, (float)armDirection.y, (float)armDirection.z).normalize();
        Vector3f fist = base.transform(new Vector3f(0, 0, -1));
        Vector3f axis = new Vector3f((float)blade.x, (float)blade.y, (float)blade.z).normalize();
        fist.sub(new Vector3f(d).mul(fist.dot(d)));
        axis.sub(new Vector3f(d).mul(axis.dot(d)));
        float reach = axis.length();
        // A blade nearly in line with the forearm has no meaningful roll; fade out instead of spinning.
        float amount = weight * Mth.clamp((reach - .15f) / .35f, 0, 1);
        if (amount <= 0 || fist.lengthSquared() < 1e-6f) return base;
        fist.normalize();
        axis.normalize();
        // The grip is an undirected axis. Take the closer end to keep a fist from flipping by 180 degrees.
        float dot = fist.dot(axis);
        if (dot < 0) axis.negate();
        float angle = (float)Math.atan2(d.dot(new Vector3f(fist).cross(axis)), Math.abs(dot));
        return new Quaternionf().rotationAxis(angle * amount * smooth(Math.abs(dot) / .25f), d).mul(base);
    }

    private static void firstArm(AbstractClientPlayer player, PlayerModel<?> model, HumanoidArm arm,
                                 Vec3 grip, Vec3 blade, float weight, PoseStack pose, MultiBufferSource buffers, int light) {
        Vec3 local = palm(player, arm);
        Vec3 shoulder = new Vec3(side(arm) * .61, -.75, -.66);
        Vec3 reach = grip.subtract(shoulder);
        Quaternionf rotation = grip(aim(local, reach), reach, blade, weight);
        pose.pushPose();
        try {
            pose.translate(grip.x, grip.y, grip.z);
            pose.mulPose(rotation);
            pose.scale(.96f, .96f, .96f);
            pose.translate(-local.x, -local.y, -local.z);
            boolean right = arm == HumanoidArm.RIGHT;
            var skin = player.getSkinTextureLocation();
            skinPart(right ? model.rightArm : model.leftArm, pose, buffers.getBuffer(RenderType.entitySolid(skin)), light);
            if (player.isModelPartShown(right ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE))
                skinPart(right ? model.rightSleeve : model.leftSleeve, pose, buffers.getBuffer(RenderType.entityTranslucent(skin)), light);
        } finally { pose.popPose(); }
    }

    private static void skinPart(ModelPart part, PoseStack pose, VertexConsumer out, int light) {
        PartPose saved = part.storePose();
        float xScale = part.xScale, yScale = part.yScale, zScale = part.zScale;
        boolean visible = part.visible;
        try {
            part.loadPose(PartPose.ZERO);
            part.visible = true;
            part.render(pose, out, light, OverlayTexture.NO_OVERLAY);
        } finally {
            part.loadPose(saved);
            part.xScale = xScale;
            part.yScale = yScale;
            part.zScale = zScale;
            part.visible = visible;
        }
    }

    public static void thirdPersonArms(AbstractClientPlayer player, PlayerModel<?> model, float partial) {
        Action action = action(player, partial);
        if (action == null) return;
        poseTorso(player, model, action);
        poseLegs(model, action);
        Rig rig = modelRig(player, model, action);
        aimArm(player, model, action.arm(), rig.grip(), rig.direction(), 1, 1, true);
        float support = action.frame().supportGrip();
        HumanoidArm offArm = action.arm().getOpposite();
        // A free hand that hangs plumb reads as a puppet; let it swing out and back against the torso twist.
        float counter = Mth.clamp(Math.abs(action.frame().key().body().yaw()) / 40f, 0, 1) * (1 - support);
        Vec3 freeHand = shoulder(model, offArm).add(-side(offArm) * (.19 + .22 * counter), .46 - .10 * counter, -.15 + .34 * counter);
        Vec3 supportHand = freeHand.lerp(rig.grip().add(rig.supportOffset(action)), support);
        aimArm(player, model, offArm, supportHand, rig.supportAxis(action), 1, support, false);
    }

    private static ModelPart armPart(PlayerModel<?> model, HumanoidArm arm) {
        return arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
    }

    private static Vec3 shoulder(PlayerModel<?> model, HumanoidArm arm) {
        ModelPart part = armPart(model, arm);
        return new Vec3(part.x / 16d, part.y / 16d, part.z / 16d);
    }

    private static void aimArm(AbstractClientPlayer player, PlayerModel<?> model, HumanoidArm side, Vec3 grip, Vec3 blade, float weight, float grasp, boolean primary) {
        ModelPart part = armPart(model, side);
        Vec3 reach = grip.subtract(shoulder(model, side));
        Vec3 palm = palm(player, side);
        Quaternionf saved = new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot);
        Vector3f local = vector(palm);
        Vector3f start = saved.transform(new Vector3f(local)).normalize();
        Vector3f end = vector(reach).normalize();
        // Interpolate the actual palm direction, then roll around it. Blending two Euler poses
        // also blended their twist and could throw the support hand away from the hilt.
        Quaternionf turn = new Quaternionf().rotationTo(start, end);
        Quaternionf rotation = primary ? aim(palm, reach) : new Quaternionf().slerp(turn, weight).mul(saved);
        Vector3f own = rotation.transform(new Vector3f(local));
        rotation = grip(rotation, new Vec3(own.x, own.y, own.z), blade, grasp);
        putArmRotation(part, rotation);
        (side == HumanoidArm.RIGHT ? model.rightSleeve : model.leftSleeve).copyFrom(part);
    }

    private static void putArmRotation(ModelPart part, Quaternionf rotation) {
        // ModelPart uses Rz * Ry * Rx. In the shipped JOML the ZYX extractor adds y? in the X denominator,
        // which throws the palm away from the grip during roll. Extract the matching basis explicitly.
        Quaternionf q = rotation.normalize();
        double x = q.x, y = q.y, z = q.z, w = q.w;
        double sinY = Mth.clamp(2 * (w * y - z * x), -1, 1);
        part.yRot = (float)Math.asin(sinY);
        if (Math.abs(sinY) > .99999999) {
            part.xRot = (float)Math.atan2(2 * (w * x - y * z), 1 - 2 * (x * x + z * z));
            part.zRot = 0;
        } else {
            part.xRot = (float)Math.atan2(2 * (w * x + y * z), 1 - 2 * (x * x + y * y));
            part.zRot = (float)Math.atan2(2 * (w * z + x * y), 1 - 2 * (y * y + z * z));
        }
    }

    public static boolean thirdPersonItem(AbstractClientPlayer player, ItemStack stack, HumanoidArm arm,
                                          PoseStack pose, MultiBufferSource buffers, int light) {
        Action action = action(player, Minecraft.getInstance().getFrameTime());
        if (action == null) return false;
        if (action.arm() != arm) return true;
        if (!isBlade(stack) || !(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer)) return false;
        ReachFrame reach = reachFrame(player, renderer.getModel(), action);
        paint(player, stack, action, modelRig(reach, action), pose, buffers, light, reach);
        return true;
    }

    private static float supportContact(float weight) {
        return smooth(weight / .88f);
    }

    private static Vector3f vector(Vec3 v) { return new Vector3f((float)v.x, (float)v.y, (float)v.z); }

    private static Rig firstPersonRig(Action action) {
        Key pose = action.frame().key();
        double sign = side(action.arm());
        return new Rig(pose.firstGrip().multiply(sign, 1, 1), pose.firstAxis().multiply(sign, 1, 1).normalize(),
                (float)(pose.firstRoll() * sign), FIRST_PERSON_BLADE_SCALE);
    }

    private static Rig screenRig(Action action) {
        Key pose = action.frame().key();
        double sign = side(action.arm());
        return new Rig(pose.grip().multiply(sign, 1, 1), pose.axis().multiply(sign, 1, 1).normalize(),
                (float)(pose.roll() * sign), THIRD_PERSON_BLADE_SCALE);
    }

    private static void poseTorso(AbstractClientPlayer player, PlayerModel<?> model, Action action) {
        Body body = action.frame().key().body();
        if (body.equals(Body.STILL)) return;
        TORSOS.put(model, new TorsoBase(model.body.storePose(), model.head.storePose(), model.rightArm.storePose(),
                model.leftArm.storePose(), model.hat.storePose()));
        float mirror = (float)side(action.arm());
        float yaw = body.yaw() * mirror * Mth.DEG_TO_RAD;
        float pitch = body.pitch() * Mth.DEG_TO_RAD;
        float roll = body.roll() * mirror * Mth.DEG_TO_RAD;
        Quaternionf turn = new Quaternionf().rotationZYX(roll, yaw, pitch);
        // Turn around the hips; keep the head looking at the target. Vanilla's cuboids keep their dimensions.
        turnPivot(model.body, turn, body);
        turnPivot(model.head, turn, body);
        turnPivot(model.leftArm, turn, body);
        turnPivot(model.rightArm, turn, body);
        model.body.xRot += pitch;
        model.body.yRot += yaw;
        model.body.zRot += roll;
        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
    }

    /**
     * The torso drives the stance: forward weight becomes a stride on the sword-arm side, a lowered torso
     * widens the feet. Vanilla resets leg rotations at the start of every setupAnim, so adding is safe.
     */
    private static void poseLegs(PlayerModel<?> model, Action action) {
        Body body = action.frame().key().body();
        if (body.equals(Body.STILL)) return;
        float mirror = (float)side(action.arm());
        float stride = Mth.clamp(body.forward() / 1.3f, -.6f, 1f) * .46f;
        float spread = Mth.clamp(body.down(), 0, 1.3f) * .11f;
        boolean right = action.arm() == HumanoidArm.RIGHT;
        ModelPart lead = right ? model.rightLeg : model.leftLeg, trail = right ? model.leftLeg : model.rightLeg;
        lead.xRot -= stride;
        trail.xRot += stride * .75f;
        lead.zRot += spread * mirror;
        trail.zRot -= spread * mirror;
        // The hips follow a part of the shoulder turn so the feet do not stay squared while the chest twists.
        float hips = body.yaw() * mirror * Mth.DEG_TO_RAD * .25f;
        lead.yRot += hips;
        trail.yRot += hips;
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);
    }

    private static void turnPivot(ModelPart part, Quaternionf turn, Body body) {
        Vector3f offset = turn.transform(new Vector3f(part.x, part.y - 10, part.z));
        part.setPos(offset.x, offset.y + 10 + body.down(), offset.z - body.forward());
    }

    private static PoseFrame executionPose(float time, PoseFrame from) {
        if (time < 2.2f) return from.toward(EXECUTION_READY, FxEnvelope.smooth(time / 2.2f));
        if (time < 4.9f) return EXECUTION_READY.toward(EXECUTION_DRIVE, FxEnvelope.smooth((time - 2.2f) / 2.7f));
        if (time < 7.4f) return EXECUTION_DRIVE.toward(EXECUTION_FINISH, FxEnvelope.smooth((time - 4.9f) / 2.5f));
        return EXECUTION_FINISH.toward(READY, FxEnvelope.smooth((time - 7.4f) / (AncientStanceBlade.EXECUTION_TICKS - 7.4f)));
    }

    private record WorldKey(Vec3 grip, Vec3 direction) {}

    private static WorldKey worldKey(ReachFrame reach, Action action, Rig screen) {
        Vec3 pos = screen.grip();
        float aim = action.frame().aimWeight();
        float yaw = Mth.clamp(reach.yaw(), -.90f, .90f) * aim;
        float pitch = Mth.clamp(reach.pitch(), -.95f, .95f) * -.56f * aim;
        Vec3 localAxis = screen.direction().multiply(-1, -1, 1);
        Vec3 direction = localAxis.xRot(pitch).yRot(yaw).normalize();
        Vec3 desired = new Vec3(-pos.x * .96, .395 - (pos.y + .48) * .88, -.30 + (pos.z + 1.37) * .83);
        return new WorldKey(desired.xRot(pitch).yRot(yaw), direction);
    }

    private static Vec3 reachPoint(Vec3 center, Vec3 target, double length) {
        Vec3 radial = target.subtract(center);
        if (radial.lengthSqr() < 1e-8) return center.add(0, length, 0);
        return center.add(radial.normalize().scale(length));
    }

    private record ReachFrame(Vec3 main, Vec3 other, double mainLength, double otherLength, float yaw, float pitch) { }

    private static ReachFrame reachFrame(AbstractClientPlayer player, PlayerModel<?> model, Action action) {
        HumanoidArm hand = action.arm(), other = hand.getOpposite();
        return new ReachFrame(shoulder(model, hand), shoulder(model, other), palm(player, hand).length(),
                palm(player, other).length(), model.head.yRot, model.head.xRot);
    }

    private static Rig modelRig(AbstractClientPlayer player, PlayerModel<?> model, Action action) {
        return modelRig(reachFrame(player, model, action), action);
    }

    private static Rig modelRig(ReachFrame reach, Action action) {
        Rig rig = placeModelRig(reach, action);
        Cut cut = action.stroke() == Stroke.FORWARD_CUT ? FORWARD_CUT
                : action.stroke() == Stroke.RISING_CUT ? RISING_CUT : null;
        if (cut == null) return rig;
        float blend = cut.rollBlend(action.time());
        if (blend < .001f) return rig;
        float path = cut.pathTime(action.time());
        Rig before = placeCutSample(reach, action, cut.keyAt(Math.max(0, path - .018f)));
        Rig after = placeCutSample(reach, action, cut.keyAt(Math.min(1, path + .018f)));
        // Compute the tangent with the same single-hand reach used during the cut,
        // so the authored screen-space derivative cannot skew the tracked world-space blade.
        Vec3 travel = after.grip().subtract(before.grip())
                .add(after.direction().subtract(before.direction()).scale(CUT_SAMPLE_RADIUS * rig.scale()));
        float expected = (float)(cut.cuttingKey(path).roll() * side(action.arm()));
        Vec3 axis = after.direction().add(before.direction()).normalize();
        float correction = Mth.wrapDegrees(edgeRoll(axis, travel, expected) - expected);
        return new Rig(rig.grip(), rig.direction(), rig.roll() + blend * correction, rig.scale());
    }

    private static Rig placeCutSample(ReachFrame reach, Action action, Key key) {
        return placeModelRig(reach, new Action(action.hand(), action.arm(), action.phase(),
                action.time(), action.stroke(), oneHanded(key)));
    }

    private static Rig placeModelRig(ReachFrame reachFrame, Action action) {
        Rig screen = screenRig(action);
        WorldKey target = worldKey(reachFrame, action, screen);
        Vec3 desired = target.grip(), direction = target.direction();
        Vec3 shoulder = reachFrame.main();
        double reach = reachFrame.mainLength();
        Vec3 grip = reachPoint(shoulder, desired, reach);
        float support = action.frame().supportGrip();
        if (support <= 0) return new Rig(grip, direction, screen.roll(), screen.scale());
        // Solve the two palm reaches together. The second sphere is translated by the exact
        // animated sword-space palm offset, so the sword stays attached through guard and recovery.
        Vec3 offset = new Rig(grip, direction, screen.roll(), screen.scale()).supportOffset(action);
        Vec3 centers = reachFrame.other().subtract(offset).subtract(shoulder);
        double distance = centers.length();
        double secondReach = reachFrame.otherLength();
        if (distance > Math.max(1e-4, Math.abs(reach - secondReach)) && distance < reach + secondReach) {
            Vec3 normal = centers.scale(1 / distance);
            double along = (reach * reach - secondReach * secondReach + distance * distance) / (2 * distance);
            Vec3 circle = shoulder.add(normal.scale(along));
            Vec3 wanted = desired.subtract(circle);
            Vec3 radial = wanted.subtract(normal.scale(wanted.dot(normal))).normalize();
            if (radial.lengthSqr() < 1e-6) {
                Vec3 forward = new Vec3(0, 0, -1);
                radial = forward.subtract(normal.scale(forward.dot(normal))).normalize();
            }
            Vec3 shared = circle.add(radial.scale(Math.sqrt(Math.max(0, reach * reach - along * along))));
            grip = support >= 1 ? shared : reachPoint(shoulder, grip.lerp(shared, support), reach);
        }
        // The model-space conversion is a half-turn around Z, not a mirror: preserve the blade roll.
        return new Rig(grip, direction, screen.roll(), screen.scale());
    }

    private static AncientBladeTrail.CutReplay cutReplay(AbstractClientPlayer player, Action action,
                                                         PoseStack handPose, ReachFrame reach) {
        Cut cut = action.stroke() == Stroke.FORWARD_CUT ? FORWARD_CUT
                : action.stroke() == Stroke.RISING_CUT ? RISING_CUT : null;
        Swing swing = SWINGS.get(player);
        if (cut == null || swing == null || action.time() <= cut.release()
                || (reach != null && action.time() > cut.settle() + .06f)) return null;
        Matrix4f hand = new Matrix4f(handPose.last().pose());
        double duration = swing.duration();
        double sign = side(action.arm());
        return new AncientBladeTrail.CutReplay((action.time() - cut.release()) * duration,
                (action.time() - cut.finishTime()) * duration, age -> {
            float sampleTime = (float)(action.time() - age / duration);
            Key key = cut.cuttingKey(cut.pathTime(sampleTime));
            Rig sample = reach == null
                    ? new Rig(key.firstGrip().multiply(sign, 1, 1), key.firstAxis().multiply(sign, 1, 1).normalize(),
                            (float)(key.firstRoll() * sign), FIRST_PERSON_BLADE_SCALE)
                    : modelRig(reach, new Action(action.hand(), action.arm(), action.phase(), sampleTime, action.stroke(), oneHanded(key)));
            return new Matrix4f(hand).translate(vector(sample.grip())).rotate(sample.rotation())
                    .scale(sample.scale()).translate(0, (float)-GRIP_Y, 0);
        });
    }

    private static void paint(AbstractClientPlayer player, ItemStack stack, Action action, Rig rig, PoseStack pose,
                              MultiBufferSource buffers, int light, ReachFrame reach) {
        if (!(player.level() instanceof ClientLevel level)) return;
        boolean first = reach == null;
        var replay = cutReplay(player, action, pose, reach);
        pose.pushPose();
        try {
            pose.translate(rig.grip().x, rig.grip().y, rig.grip().z);
            pose.mulPose(rig.rotation());
            pose.scale(rig.scale(), rig.scale(), rig.scale());
            pose.translate(0, -GRIP_Y, 0);
            Minecraft.getInstance().getItemRenderer().renderStatic(player, stack, ItemDisplayContext.NONE, false,
                    pose, buffers, level, light, OverlayTexture.NO_OVERLAY, player.getId());
            AncientSpellbladeGeometry.paintAura(level, player, pose, buffers, first, action.bladeCharge());
            AncientFxDirector.paintStanceBlade(player, pose, buffers, first);
            // Capture the exact sword transform after positioning it for this camera.
            if (first) AncientBladeTrail.firstPerson(level, player, action.hand(), pose, buffers, action.trailMotion(), replay);
            else AncientBladeTrail.captureWorld(level, player, action.hand(), pose, action.trailMotion(), replay);
        } finally { pose.popPose(); }
    }
}
