package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.effect.VisualEffectAssets;
import com.example.akaishi.forbidden.visual.api.client.effect.VisualEffectPlayer;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.ancient.AncientStatusFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import org.joml.Quaternionf;

import static com.example.akaishi.forbidden.magic.ancient.AncientSpellFx.Phase;
import com.example.akaishi.forbidden.visual.api.client.FxAnchor;

public final class AncientStatusVisuals implements AncientFxDirector.GraphEffect {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final int IMPERIUS_INK = 0x7A6FE8;
    private static final net.minecraft.resources.ResourceLocation FX_DARK_DISSIPATE =
            net.minecraft.resources.ResourceLocation.tryBuild("forbidden_hex", "word_cast_fizzle");
    private static boolean registered;
    private AncientSpellFx event;
    private long birth, expiry, stop = Long.MAX_VALUE;
    private int color;
    private FxFeedback.Assembly controlWand;

    public static void register() {
        if (!registered) {
            AncientFxDirector.registerSignature(AncientStatusFx.SIGNATURE, AncientStatusVisuals::new);
            registered = true;
        }
    }

    @Override public boolean fadeOnStop() { return true; }

    static boolean reveal(ClientLevel level, AncientSpellFx packet) {
        if (packet.phase() != Phase.UPDATE || (packet.flags() & 0xff000000) != AncientStatusFx.SIGNATURE) return false;
        boolean outlineOnly = (packet.flags() & AncientStatusFx.OUTLINE_ONLY) != 0;
        if (outlineOnly || packet.spell() == AncientSpell.TRACKING_MARK)
            com.example.akaishi.forbidden.forge.magic.visual.AncientCastVisuals.reveal(level, packet.targetId(),
                    packet.worldTick() + (packet.flags() & 255));
        return outlineOnly;
    }

    @Override public void onEvent(ClientLevel level, AncientSpellFx packet) {
        long now = packet.spell() == AncientSpell.COUNTER_SIGIL && (packet.phase() == Phase.PULSE || packet.phase() == Phase.HIT)
                ? level.getGameTime() : packet.worldTick();
        if (packet.phase() == Phase.STOP || packet.phase() == Phase.END) {
            if (stop == Long.MAX_VALUE && event != null && event.spell() == AncientSpell.FRENZY_WAVE)
                mist(level, packet.b().add(0, .8, 0), 2, false);
            if (stop == Long.MAX_VALUE && event != null && event.spell() == AncientSpell.IMPERIUS)
                imperiusStop(level, event);
            stop = Math.min(stop, now);
            expiry = stop + fadeTicks();
            return;
        }
        // The server reuses visual slots when the leader or membership changes.
        boolean fresh = event == null || stop != Long.MAX_VALUE || packet.spell() == AncientSpell.SOUL_CHAIN
                && (event.casterId() != packet.casterId() || event.targetId() != packet.targetId());
        if (fresh) {
            birth = now;
            if (packet.spell() == AncientSpell.IMPERIUS && packet.p1() != 0
                    && level.getEntity(packet.casterId()) instanceof LivingEntity caster)
                controlWand = FxFeedback.Assembly.capture(caster.getItemInHand(packet.hand()), packet);
        }
        stop = Long.MAX_VALUE;
        event = packet;
        color = MagicInkTable.get(packet.spell().ink()).rgb();
        int remaining = payload();
        expiry = now + Math.max(1, Math.min(remaining, leased(packet) ? 17 : 240));
        if (fresh && packet.phase() == Phase.BEGIN && packet.spell() == AncientSpell.DISARM
                && !AncientDeclarativeFx.hasAsset(AncientDeclarativeFx.FX_SEVER_EROSION))
            sparks(level, packet.b().add(0, .9, 0), 3);
        if (fresh && packet.phase() == Phase.BEGIN && packet.spell() == AncientSpell.SOUL_ANCHOR
                && !AncientDeclarativeFx.hasAsset(AncientDeclarativeFx.FX_ARM_SIGIL))
            sparks(level, packet.b().add(0, .32, 0), 4);
        if (fresh && packet.phase() == Phase.RESIST) {
            if (packet.spell() == AncientSpell.VEX_SUMMON) mist(level, packet.b(), 8, true);
            else sparks(level, packet.a(), 4);
        }
        if (fresh && packet.phase() == Phase.BEGIN && packet.spell() == AncientSpell.FRENZY_WAVE
                && !AncientDeclarativeFx.hasAsset(AncientDeclarativeFx.FX_SEVER_EROSION))
            mist(level, packet.b(), 3, false);
        if (fresh && packet.phase() == Phase.HIT) {
            int count = switch (packet.spell()) {
                case UNDEAD_BANE -> AncientDeclarativeFx.hasAsset(AncientDeclarativeFx.FX_IMPACT_BLOOM) ? 0 : 4;
                case ARTHROPOD_BANE -> AncientDeclarativeFx.hasAsset(AncientDeclarativeFx.FX_IMPACT_BLOOM) ? 0 : 3;
                case COUNTER_SIGIL -> AncientDeclarativeFx.hasAsset(AncientDeclarativeFx.FX_BARRIER_RIPPLE) ? 0 : 5;
                default -> 0;
            };
            sparks(level, packet.b(), count);
            // 终焉刻印到期：6 颗暗色烟尘从头顶刻印处散开（特效单 IV07），不用亮色光子。
            if (packet.spell() == AncientSpell.DEATH_MARK) mist(level, packet.b().add(0, 2.0, 0), 6, true);
        }
    }

    private int payload() { return event.flags() & 0x00ffffff; }
    private int fadeTicks() { return event != null && event.spell() == AncientSpell.STUPEFY ? 6 : 4; }
    private static boolean leased(AncientSpellFx packet) {
        return packet.phase() == Phase.UPDATE || packet.phase() == Phase.BEGIN && switch (packet.spell()) {
            case WALL_CRAWL, ECHO_SCOUT, COMBAT_STANCE -> false;
            default -> true;
        };
    }

    private void sparks(ClientLevel level, Vec3 point, int count) {
        if (count == 0 || ClientVisualBudget.detailScale(level, point) <= .5f) return;
        for (int index = 0; index < count; index++) {
            double angle = Math.PI * 2 * index / count + event.instance();
            double vertical = event.spell() == AncientSpell.ARTHROPOD_BANE ? -.06 : .045;
            AkaishiMagicParticles.photon(level, color, point.x, point.y, point.z, .08 * Math.cos(angle), vertical, .08 * Math.sin(angle), .09f, 1);
        }
    }

    private static void mist(ClientLevel level, Vec3 at, int count, boolean dark) {
        if (ClientVisualBudget.detailScale(level, at) <= .5f) return;
        if (dark && count > 1 && FX_DARK_DISSIPATE != null && VisualEffectAssets.get(FX_DARK_DISSIPATE).isPresent()) {
            float scale = count >= 7 ? 0.64f : 0.52f;
            VisualEffectPlayer.play(FX_DARK_DISSIPATE, at,
                    VisualEffectPlayer.Params.optical(0x361A46, 0x704C82, scale, 0.72f, null, 0, 0f));
            return;
        }
        var dust = new net.minecraft.core.particles.DustParticleOptions(dark ? new org.joml.Vector3f(.20f, .09f, .25f)
                : new org.joml.Vector3f(.67f, .19f, .56f), dark ? .7f : .5f);
        for (int index = 0; index < count; index++) {
            if (!AkaishiMagicParticles.allowLocal(level, at.x, at.y, at.z)) break;
            double angle = index * 2.4 + level.getGameTime() * .23;
            double dx = Math.cos(angle) * .09, dz = Math.sin(angle) * .09;
            level.addParticle(dust,
                    at.x + dx, at.y + .04 * (index % 3), at.z + dz, dx * .4, dark && count == 1 ? -.06 : .045, dz * .4);
        }
    }

    private static void imperiusStop(ClientLevel level, AncientSpellFx event) {
        if (event.p1() != 0 || !(level.getEntity(event.targetId()) instanceof LivingEntity target)) return;
        Vec3 feet = target.getPosition(1);
        float height = Mth.clamp(target.getBbHeight(), .45f, 3f);
        float scale = Mth.clamp(target.getBbWidth() / .6f, .8f, 1.6f);
        Vec3 cross = feet.add(0, height + .55 * scale + .05 * Math.sin(level.getGameTime() / 10.0), 0);
        if (ClientVisualBudget.detailScale(level, cross) <= .5f) return;
        if (!target.isAlive() || target.isDeadOrDying()) {
            Vec3 head = feet.add(0, height, 0);
            if (FX_DARK_DISSIPATE != null && VisualEffectAssets.get(FX_DARK_DISSIPATE).isPresent()) {
                VisualEffectPlayer.play(FX_DARK_DISSIPATE, head,
                        VisualEffectPlayer.Params.optical(0x3B2058, 0x8A76C2, 0.44f, 0.66f, null, 0, 0f));
            } else {
                var ash = new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(.22f, .14f, .30f), .65f);
                for (int index = 0; index < 3; index++) {
                    if (!AkaishiMagicParticles.allowLocal(level, head.x, head.y, head.z)) break;
                    double angle = index * 2.1 + event.instance();
                    level.addParticle(ash,
                            head.x + .1 * Math.cos(angle), head.y + .05 * index,
                            head.z + .1 * Math.sin(angle), .02 * Math.cos(angle), .04, .02 * Math.sin(angle));
                }
            }
            return;
        }
        for (int index = 0; index < 6; index++) {
            double angle = Math.PI * index / 3 + event.instance();
            AkaishiMagicParticles.photon(level, IMPERIUS_INK, cross.x, cross.y, cross.z,
                    .07 * Math.cos(angle), .03, .07 * Math.sin(angle), .07f, 1);
        }
    }

    @Override public boolean tick(ClientLevel level) {
        if (event == null || level.getGameTime() >= expiry) return false;
        if (controlWand != null && (!(level.getEntity(event.casterId()) instanceof LivingEntity owner)
                || !owner.isAlive() || !controlWand.matches(owner.getItemInHand(event.hand()), event))) controlWand = null;
        if (stop == Long.MAX_VALUE && (event.phase() == Phase.BEGIN || event.phase() == Phase.UPDATE)
                && level.getEntity(event.targetId()) instanceof LivingEntity target) {
            long beat = level.getGameTime() + event.instance();
            if (event.spell() == AncientSpell.FRENZY_WAVE && beat % 8 == 0) mist(level, target.getBoundingBox().getCenter(), 1, false);
            // 眼点只在细节 1 时画（特效单 IV14）。
            if (event.spell() == AncientSpell.FRENZY_WAVE && beat % 4 == 0 && ClientVisualBudget.detailScale(level, target.position()) >= 1f) {
                Vec3 look = target.getLookAngle();
                Vec3 eye = target.getEyePosition().add(look.scale(target.getBbWidth() * .5));
                Vec3 side = look.cross(UP).normalize().scale(target.getBbWidth() * .25);
                for (int sign : new int[]{-1, 1}) {
                    Vec3 point = eye.add(side.scale(sign));
                    AkaishiMagicParticles.photon(level, color, point.x, point.y, point.z, 0, 0, 0, .045f, 1);
                }
            }
            if (event.spell() == AncientSpell.VEX_SUMMON && beat % 16 == 0) mist(level, target.getBoundingBox().getCenter(), 1, true);
        }
        return true;
    }

    @Override public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        pass.facets(out -> renderWorld(level, frame, out));
    }

    private void renderWorld(ClientLevel level, VisualPipelineFrame frame, EnergyGeometry.Sink out) {
        if (event == null) return;
        float partial = frame.partialTick();
        double now = level.getGameTime() + (double)partial;
        if (now >= expiry || now < birth) return;
        var target = level.getEntity(event.targetId()) instanceof LivingEntity living ? living : null;
        Vec3 camera = frame.camera().getPosition();
        Vec3 feet = target == null ? event.b() : target.getPosition(partial);
        float height = target == null ? 1.8f : target.getBbHeight();
        float detail = ClientVisualBudget.detailScale(level, event.nearest(camera));
        if (detail <= 0) return;
        var paint = new Paint(frame.poseStack(), out, camera, frame.camera().rotation(), color);
        float age = (float)(now - birth);
        float alpha = stop == Long.MAX_VALUE ? 1 : Mth.clamp((float)(expiry - now) / fadeTicks(), 0, 1);
        float remaining = payload() - (float)(now - event.worldTick());
        Vec3 chest = feet.add(0, height * .57, 0), head = feet.add(0, height + .25, 0);
        Vec3 look = target == null ? new Vec3(0, 0, 1) : target.getViewVector(partial);
        switch (event.spell()) {
            case SOUL_CHAIN -> chain(level, paint, partial, age, alpha, detail);
            case HEALING_BANE -> {
                if (target != null && target.isAlive()) healingBane(paint, head.add(0, .31, 0), age, alpha, detail);
            }
            case SOUL_ANCHOR -> {
                if (target != null && target.isAlive()) soulAnchor(paint, feet, height, target.getBbWidth(), detail, age, alpha);
            }
            // I12/I15：着色器可用时走专用写法，否则回到原地环。
            case ECHO_SCOUT, WALL_CRAWL -> {
                paint.ring(event.a().add(0, .045, 0), .08f + event.p0() * Math.min(1, age / 12), .07f, 0, 360,
                        .45f * (1 - age / 13), true);
            }
            case COUNTER_SIGIL -> counterSigil(paint, frame, target, chest, look, age, remaining, detail);
            // I01/I02：着色器可用时走专用写法，否则回到原 buff。
            case UNDEAD_BANE, ARTHROPOD_BANE -> {
                buff(paint, feet, look, height, age, alpha);
            }
            case TEMPORARY_ENCHANT -> {
                if (event.phase() == Phase.HIT) {
                    AncientAegis.enchantHit(AncientInlay.at(out, frame.poseStack().last().pose(),
                            camera, event.b(), detail), age, alpha);
                } else {
                    AncientAegis.enchant(AncientInlay.at(out, frame.poseStack().last().pose(),
                            camera, feet, detail), look, height, age, alpha);
                }
            }
            case TRACKING_MARK -> {
                if (event.phase() == Phase.HIT) breakRing(paint, head, .3f, age, 6);
                // I16：着色器可用时走专用方框款写法，否则回到原 mark / square / 地环。
                else {
                    paint.mark(head, 1, .19f, .65f * alpha);
                    paint.square(head, .22f, .5f * alpha);
                    paint.ring(feet.add(0, .04, 0), (target == null ? .3f : target.getBbWidth() * .5f) + .3f,
                            .035f, 0, 360, .35f * alpha, true);
                }
            }
            case DEATH_MARK -> deathMark(paint, feet, head, age, remaining, alpha, now, detail);
            // IV11：抽魂 → 系线 → 操偶，规格见协作资料 visual/魂魄出窍_02/特效规格.md。
            case IMPERIUS -> {
                // The crown follows the controlled actor even after the owner has put the wand away.
                if (event.p1() == 0 || controlWand != null)
                    control(paint, feet, head, chest, look, target, detail, age, now, alpha);
            }
            case VEX_SUMMON -> {
                // III02：着色器可用时走专用写法（非加色主体 + 加色亮缘），否则回到原写法。
                if (event.phase() == Phase.COMMIT) {
                    paint.ring(event.b().add(0, .025, 0), .7f, .05f, 0, 360, .65f * (1 - age / 16), true);
                    if (age < 8) {
                        paint.at(event.b());
                        paint.cylinder(.3f, 1.5f * age / 8, 16, .55f, .15f);
                        paint.pose.popPose();
                    }
                } else if (event.phase() == Phase.HIT) {
                    paint.line(event.a(), event.b(), .04f, .85f * (1 - age / 7));
                    new Paint(paint.pose, paint.surface, paint.camera, paint.cameraRotation, 0xCE9BE3)
                            .line(event.a(), event.b(), .012f, .72f * (1 - age / 7));
                }
            }
            // II03 沉睡态：着色器可用时走专用写法，否则回到原 mark。
            case STUPEFY -> {
                for (int index = 0; index < 3; index++) paint.mark(radial(head.add(0, -.2, 0), .35, now * 6 + index * 120), 2, .08f, .75f * alpha);
            }
            // IV14 狂暴态：着色器可用时走专用写法，否则回到原 control。
            case FRENZY_WAVE -> {
                control(paint, feet, head, chest, look, target, detail, age, now, alpha);
            }
            // II10 缄默态：着色器可用时走专用写法，否则回到原 control。
            case SILENCE -> {
                control(paint, feet, head, chest, look, target, detail, age, now, alpha);
            }
            // II13 缴械态：着色器可用时走专用写法，否则回到原 control。
            case DISARM -> {
                control(paint, feet, head, chest, look, target, detail, age, now, alpha);
            }
            // I09 破甲：着色器可用时走专用写法，否则回到原 control。
            case ARMOR_SPLINTER -> {
                control(paint, feet, head, chest, look, target, detail, age, now, alpha);
            }
            // I10 缚足态：着色器可用时走专用藤缠写法，否则回到原 control。
            case BIND_FEET -> {
                control(paint, feet, head, chest, look, target, detail, age, now, alpha);
            }
            default -> { }
        }
    }

    private void chain(ClientLevel level, Paint paint, float partial, float age, float alpha, float detail) {
        boolean pulse = event.phase() == Phase.PULSE;
        LivingEntity source = level.getEntity(event.casterId()) instanceof LivingEntity living ? living : null;
        LivingEntity target = level.getEntity(event.targetId()) instanceof LivingEntity living ? living : null;
        // Ordinary links require both live members. A five-tick transfer belongs to the two reported
        // positions, even if one of them is no longer the leader or has already moved out of range.
        if (!pulse && (source == null || target == null || !source.isAlive() || !target.isAlive()
                || source.position().distanceToSqr(target.position()) > 144)) return;
        Vec3 start = shoulder(source, event.a(), partial, pulse);
        Vec3 end = shoulder(target, event.b(), partial, pulse);
        double span = start.distanceTo(end);
        if (span < .04 || span > 16) return;
        Vec3 along = end.subtract(start).scale(1 / span);
        start = start.add(along.scale(inset(source, span)));
        end = end.subtract(along.scale(inset(target, span)));
        double length = start.distanceTo(end);
        double droop = Math.min(.38, length * .064);
        Paint rim = new Paint(paint.pose, paint.surface, paint.camera, paint.cameraRotation, 0x93eee3);
        if (pulse) {
            chainRelay(paint, rim, start, end, droop, age, alpha);
            Vec3 front = chainPath(start, end, droop, Mth.clamp(age / 3.35, 0, 1));
            AncientOmen.relay(paint.atAnchor( front, detail), along, age, alpha);
            return;
        }
        Paint links = new Paint(paint.pose, paint.surface, paint.camera, paint.cameraRotation, 0x43aaa7);
        int count = Mth.clamp((int) Math.round(length / .47), 1, 28);
        double step = 1d / count;
        // A single rigid link spans both shoulders. Sagging its centre would detach both ends.
        double slack = count == 1 ? 0 : droop * (1 + .64 * (1 - Mth.clamp(age / 6, 0, 1)));
        Vec3 first = start;
        for (int index = 0; index < count; index++) {
            double t = (index + .5) * step;
            Vec3 next = chainPath(start, end, slack, (index + 1) * step);
            float settle = Mth.clamp((age - (float) t * 3.6f) / 2.3f, 0, 1);
            float lock = 4 * settle * (1 - settle);
            if (settle < 1) paint.line(first, next, .028f, .51f * (1 - settle) * alpha);
            Vec3 axis = next.subtract(first).normalize();
            Vec3 side = axis.cross(Math.abs(axis.y) > .94 ? new Vec3(1, 0, 0) : UP).normalize();
            Vec3 other = axis.cross(side);
            double roll = (index % 2 == 0 ? .56 : -.94) + .52 * (1 - settle);
            Vec3 plane = side.scale(Math.cos(roll)).add(other.scale(Math.sin(roll)));
            double half = count == 1 ? length * .5 + Math.min(.16, span * .18)
                    : Math.min(first.distanceTo(next) * .63, .36);
            Vec3 center = chainPath(start, end, slack, t);
            chainLink(links, rim, center, axis.scale(half * (.65 + .35 * settle)),
                    plane.scale(Math.min(.128, half * .76) * (.58 + .42 * settle + .21 * lock)),
                    (.26f + .60f * settle + .27f * lock) * alpha, detail > .5f);
            first = next;
        }
        if (length > .62) {
            AncientOmen.coupler(paint.atAnchor( start, detail), along, age, alpha);
            AncientOmen.coupler(paint.atAnchor( end, detail), along.reverse(), age - 3.6f, alpha);
        }
    }

    private static Vec3 shoulder(LivingEntity actor, Vec3 eye, float partial, boolean pulse) {
        if (actor == null) return eye.add(0, -.23, 0);
        return pulse ? eye.add(0, -actor.getBbHeight() * .20, 0)
                : actor.getPosition(partial).add(0, actor.getBbHeight() * .69, 0);
    }

    private static double inset(LivingEntity actor, double span) {
        return Math.min(span * .30, actor == null ? .3 : actor.getBbWidth() * .5 + .023);
    }

    private static Vec3 chainPath(Vec3 from, Vec3 to, double droop, double t) {
        return from.lerp(to, t).add(0, -4 * droop * t * (1 - t), 0);
    }

    private static void chainLink(Paint body, Paint rim, Vec3 center, Vec3 along, Vec3 side, float alpha, boolean facet) {
        Vec3[] shape = {along, along.scale(.48).add(side), along.scale(-.48).add(side),
                along.reverse(), along.scale(-.48).subtract(side), along.scale(.48).subtract(side)};
        for (int i = 0; i < shape.length; i++) {
            Vec3 a = shape[i], b = shape[(i + 1) % shape.length];
            Paint face = i == 1 || i == 4 ? rim : body;
            face.quad(center.add(a), center.add(b), center.add(b.scale(.64)), center.add(a.scale(.64)), alpha);
            if (facet && i == 1) {
                Vec3 lip = along.cross(side).normalize().scale(.024);
                body.quad(center.add(a).add(lip), center.add(b).add(lip), center.add(b), center.add(a), alpha * .69f);
            }
        }
    }

    private static void chainRelay(Paint tail, Paint light, Vec3 start, Vec3 end, double droop, float age, float alpha) {
        // A relay may run between two non-leaders, so only show the actual pulse's path here.
        double front = Mth.clamp(age / 3.35, 0, 1);
        double back = Mth.clamp((age - 1.25) / 3.35, 0, 1);
        float fade = (1 - Mth.clamp((age - 3.35f) / 1.65f, 0, 1)) * alpha;
        Vec3 head = chainPath(start, end, droop, front);
        if (back < front) {
            Vec3 last = chainPath(start, end, droop, back);
            for (int i = 1; i <= 5; i++) {
                Vec3 next = chainPath(start, end, droop, Mth.lerp(i / 5d, back, front));
                float ramp = i / 5f * fade;
                tail.line(last, next, .12f, .65f * ramp);
                light.line(last, next, .044f, .90f * ramp);
                last = next;
            }
            light.gem(head, .095f, .125f, .94f * fade);
        }
        if (age >= 2.8f) {
            float echo = Mth.clamp((age - 2.8f) / 2.2f, 0, 1);
            float radius = .11f + echo * .18f;
            for (int i = 0; i < 3; i++)
                light.ring(end, radius, .044f, 15 + i * 120 + echo * 36, 62, .86f * (1 - echo) * alpha, false);
        }
    }

    private static Vec3 radial(Vec3 center, double radius, double degrees) {
        double angle = Math.toRadians(degrees);
        return center.add(radius * Math.cos(angle), 0, radius * Math.sin(angle));
    }

    /**
     * IV07 终焉刻印：头顶 size .30 刻印＋120t 倒计时弧（外加淡色满圈轨道，读作表盘），
     * 剩余 40t 起刻印与弧 2Hz 搏动；脚下暗环随服务端 5t 刷新外扩一圈。
     * 到期（HIT）刻印闪亮后碎成晶片外抛下坠，暗色烟尘在 onEvent 发出。纯视觉，不改结算时刻。
     */
    /**
     * IV07 终焉刻印。黯墨 0x5A2070 在加色混合下几乎不可见（方案“暗墨特例”），主体走非加色体积、亮边走加色。
     * 调度器共用一个即时缓冲，换渲染类型会结束上一批：先写完全部主体，再取加色缓冲写亮边，并停在加色缓冲上。
     */
    private void deathMark(Paint paint, Vec3 feet, Vec3 head, float age, float remaining,
                           float alpha, double now, float detail) {
        Paint ink = new Paint(paint.pose, paint.surface, paint.camera,
                paint.cameraRotation, color);
        int rimRgb = AkaishiMagicParticles.photonRgb(color);
        if (event.phase() == Phase.HIT) {
            float t = Mth.clamp(age / 8, 0, 1), fade = 1 - t;
            float flash = .30f + .06f * age;
            if (age < 2) ink.mark(head, 8, flash, .8f * (1 - age / 2));
            int shards = detail > .5f ? 6 : 3;
            for (int i = 0; i < shards; i++) {
                Vec3 shard = radial(head.add(0, .12 * t - .55 * t * t, 0), .08 + .45 * t,
                        event.instance() * 41d + i * 360d / shards);
                ink.gem(shard, .05f * (1 - .5f * t), .10f, .8f * fade);
            }
            Paint rim = new Paint(paint.pose, paint.surface, paint.camera,
                    paint.cameraRotation, rimRgb);
            if (age < 2) rim.ring(head, flash + .02f, .012f, 0, 360, .7f * (1 - age / 2), false);
            breakRing(rim, head, .3f, age, 6);
            AncientOmen.hourglass(paint.atAnchor( head, detail), age, 0, 1, fade, true);
            return;
        }
        float left = Mth.clamp(remaining / 120, 0, 1);
        boolean urgent = remaining < 40;
        float beat = urgent ? .5f + .5f * Mth.cos((float) (now * Math.PI / 5)) : 1;
        float countdown = urgent ? .035f + .015f * beat : .035f;
        Vec3 ground = feet.add(0, .045, 0);
        float refresh = Mth.clamp((float) (now - event.worldTick()) / 5f, 0, 1);
        // 主体（非加色暗墨）：头顶标 size .30、倒计时环（张角 120t 内 360→0）、脚下暗环。
        ink.mark(head, 8, .30f + (urgent ? .03f * beat : 0), Math.min(.8f, (.55f + .2f * beat) * alpha));
        ink.ring(head, .34f, countdown, 90, 360 * left, .75f * alpha, false);
        ink.ring(ground, .62f, .04f, 0, 360, .6f * alpha, true);
        // 亮边（加色，photonRgb 提亮）：外细环、倒计时环外缘、标心微光、脚下环外缘、每 5t 刷新的扩散环。
        Paint rim = new Paint(paint.pose, paint.surface, paint.camera,
                paint.cameraRotation, rimRgb);
        rim.ring(head, .40f, .012f, 0, 360, .22f * alpha, false);
        rim.ring(head, .348f, .008f, 90, 360 * left, (.55f + (urgent ? .25f * beat : 0)) * alpha, false);
        rim.mark(head, 8, .11f, .35f * alpha);
        rim.ring(ground.add(0, .003, 0), .63f, .01f, 0, 360, .35f * alpha, true);
        rim.ring(ground.add(0, .005, 0), .62f + .18f * refresh, .03f, 0, 360, .3f * (1 - refresh) * alpha, true);
        AncientOmen.hourglass(paint.atAnchor( head, detail), age, left, urgent ? beat : 0, alpha, false);
    }

    private static void breakRing(Paint paint, Vec3 point, float size, float age, float duration) {
        for (int piece = 0; piece < 3; piece++) paint.ring(point, size + age * .025f, .035f, piece * 120 + age * 2,
                100 - 5 * age, .8f * Math.max(0, 1 - age / duration), false);
    }

    private void counterSigil(Paint ink, VisualPipelineFrame frame, LivingEntity wearer, Vec3 chest, Vec3 look,
                              float age, float remaining, float detail) {
        Paint dusk = new Paint(ink.pose, ink.surface, ink.camera, ink.cameraRotation, 0x1c3f53);
        Paint blue = new Paint(ink.pose, ink.surface, ink.camera, ink.cameraRotation, 0x64b3cf);
        Paint edge = new Paint(ink.pose, ink.surface, ink.camera, ink.cameraRotation, 0xd3f6ff);
        if (event.phase() == Phase.HIT) {
            counterImpact(dusk, blue, edge, age, detail);
            return;
        }
        if (stop != Long.MAX_VALUE || wearer == null || !wearer.isAlive()) return;
        boolean spent = event.phase() == Phase.PULSE;
        var client = Minecraft.getInstance();
        boolean firstPerson = wearer == client.player && frame.camera().getEntity() == wearer
                && client.options.getCameraType().isFirstPerson();
        int offHand = wearer.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1;
        float size = firstPerson ? .145f : .26f;
        float hover = spent ? 0 : Mth.sin(age * .19f);
        Vec3 point;
        if (firstPerson) {
            Vec3 forward = new Vec3(frame.camera().getLookVector());
            Vec3 left = new Vec3(frame.camera().getLeftVector());
            Vec3 up = new Vec3(frame.camera().getUpVector());
            point = ink.camera.add(forward.scale(1.08)).add(left.scale(offHand * .60)).add(up.scale(-.325 + hover * .016));
        } else {
            Vec3 forward = look.multiply(1, 0, 1).normalize();
            Vec3 left = UP.cross(forward);
            point = chest.add(forward.scale(.30)).add(left.scale(offHand * (.18 + wearer.getBbWidth() / 2))).add(0, hover * .023, 0);
        }
        if (spent) {
            // One physical seal folds about its spine before the two leaves peel away.
            float fold = Mth.clamp(age / 2.6f, 0, 1);
            if (fold < 1) {
                drawCounterSeal(dusk, blue, edge, point, size * (1 - .20f * fold), offHand,
                        .28f + .22f * fold, 1 - .91f * fold, .88f);
            } else {
                float release = Mth.clamp((age - 2.6f) / 5.4f, 0, 1);
                drawSealFragments(dusk, blue, edge, point, size, release);
            }
            return;
        }
        float fade = Mth.clamp(remaining / 9, 0, 1);
        float ingress = .65f + .35f * Mth.clamp(age / 4, 0, 1);
        drawCounterSeal(dusk, blue, edge, point, size * ingress, offHand, .44f + .23f * hover,
                1.02f + .17f * Mth.cos(age * .15f), .86f * fade);
        AncientAegis.counter(AncientInlay.at(ink.surface, frame.poseStack().last().pose(), ink.camera, point, detail),
                new Vec3(frame.camera().getLeftVector()), new Vec3(frame.camera().getUpVector()),
                size * ingress, age, fade);
    }

    private static void drawCounterSeal(Paint dusk, Paint blue, Paint edge, Vec3 point, float size,
                                        int side, float tilt, float spread, float alpha) {
        Vec3 top = counterPoint(blue, point, size, -.10f * side, 1, -.19f);
        Vec3 bottom = counterPoint(blue, point, size, .11f * side, -.89f, -.12f);
        Vec3 ridge = counterPoint(blue, point, size, .05f * side, .06f, .38f);
        for (int wing = -1; wing <= 1; wing += 2) {
            boolean bright = wing == side;
            float bend = wing * side * tilt;
            Vec3 gap = counterPoint(blue, point, size, wing * .12f * spread, .15f, .24f);
            Vec3 shoulder = counterPoint(blue, point, size, wing * (.89f - .11f * bend) * spread, .43f, bend - .22f);
            Vec3 beak = counterPoint(blue, point, size, wing * (.76f - .10f * bend) * spread, -.39f, bend - .33f);
            counterFacet(bright ? blue : dusk, top, shoulder, gap, alpha * .94f);
            counterFacet(bright ? dusk : blue, gap, shoulder, beak, alpha * .78f);
            counterFacet(dusk, gap, beak, bottom, alpha * .73f);
            edge.line(top, shoulder, size * .045f, alpha * (bright ? .88f : .39f));
            blue.line(beak, bottom, size * .046f, alpha * .72f);
            Vec3 shoulderInset = shoulder.lerp(gap, .27), beakInset = beak.lerp(gap, .30);
            if (bright) {
                edge.line(shoulderInset, shoulderInset.lerp(beakInset, .28), size * .062f, alpha * .68f);
                edge.line(beakInset, beakInset.lerp(shoulderInset, .22), size * .058f, alpha * .55f);
            }
        }
        edge.line(top.lerp(ridge, .22), ridge, size * .08f, alpha * .93f);
        blue.line(ridge, bottom.lerp(ridge, .16), size * .055f, alpha * .74f);
    }

    private static void drawSealFragments(Paint dusk, Paint blue, Paint edge, Vec3 point, float size, float release) {
        float alpha = (1 - release) * (1 - .5f * release);
        for (int i = 0; i < 4; i++) {
            int side = (i & 1) == 0 ? -1 : 1;
            float x = side * (.13f + release * (.85f + .27f * i));
            float y = .28f - i * .27f - .34f * release * release;
            float z = -.20f - .61f * release;
            float length = (.34f - .045f * i) * (1 - .55f * release);
            Vec3 a = counterPoint(blue, point, size, x, y, z);
            Vec3 b = counterPoint(blue, point, size, x + side * length, y + length * .42f, z - .07f);
            Vec3 c = counterPoint(blue, point, size, x + side * length * .28f, y - length, z + .08f);
            counterFacet(i == 0 || i == 3 ? blue : dusk, a, b, c, alpha * .85f);
            edge.line(a, b, size * .052f, alpha * .82f);
        }
    }

    private void counterImpact(Paint dusk, Paint blue, Paint edge, float age, float detail) {
        float t = Mth.clamp(age / 12, 0, 1), fade = (1 - t) * (1 - t * .44f);
        // The sender places the snapshot on the surface facing the source, not at the camera.
        Vec3 center = event.b();
        Vec3 normal = event.a().subtract(center).multiply(1, 0, 1).normalize();
        if (normal.lengthSqr() < .01) normal = new Vec3(0, 0, 1);
        Vec3 across = UP.cross(normal);
        float size = event.p0();
        if (age < 3.6f) {
            // A tapered wake gathers at the confirmed contact; it never starts at the eye.
            float draw = Mth.clamp(age / 3.6f, 0, 1);
            Vec3 direction = event.a().subtract(center);
            double reach = Math.min(2.1, direction.length() * .56) * (1 - .74 * draw);
            Vec3 wake = center.add(direction.normalize().scale(reach)).add(across.scale(-.19 - .18 * draw));
            Vec3 turn = wake.lerp(center, .58).add(across.scale(.11)).add(0, -.08, 0);
            Vec3 lip = turn.add(0, .12f * (1 - draw), 0);
            counterFacet(blue, wake, lip, center, (1 - draw) * .68f);
            edge.line(turn, center, (1 - draw) * .068f, (1 - draw) * .70f);
        }
        Vec3 tail = center.add(across.scale(size * -1.16)).add(0, size * .85, 0);
        Vec3 knee = center.add(across.scale(size * -.13)).add(0, size * .14, 0).add(normal.scale(.040));
        Vec3 end = center.add(across.scale(size * 1.27)).add(0, size * -.63, 0);
        Vec3 tip = knee.lerp(end, Mth.clamp(age / 2.8f, 0, 1));
        Vec3 open = center.add(0, -.12f - .14f * t, 0).add(normal.scale(.08));
        counterFacet(dusk, tail, knee, open, fade * .89f);
        counterFacet(blue, knee, tip, open, fade * .70f);
        edge.line(tail, knee, (.069f - .029f * t), fade * .94f);
        edge.line(knee, tip, (.064f - .028f * t), fade);
        if (detail > .5f && age > 1) {
            for (int i = 0; i < 3; i++) {
                double travel = t * (.34 + i * .08);
                Vec3 fleck = knee.lerp(end, .27 * i).add(across.scale(travel)).add(normal.scale(.05 + travel))
                        .add(0, (.10 - .09 * i) * (1 + t), 0);
                Vec3 lip = fleck.add(across.scale(.11f * fade)).add(0, .049, 0);
                counterFacet(blue, fleck, lip, fleck.add(0, -.068, 0), fade * .68f);
            }
        }
    }

    private static void counterFacet(Paint paint, Vec3 a, Vec3 b, Vec3 c, float alpha) {
        paint.quad(a, b, c, c, alpha);
    }

    private static Vec3 counterPoint(Paint paint, Vec3 origin, float size, float x, float y, float z) {
        var offset = new org.joml.Vector3f(x * size, y * size, z * size);
        paint.cameraRotation.transform(offset);
        return origin.add(new Vec3(offset));
    }

    private void buff(Paint paint, Vec3 feet, Vec3 look, float height, float age, float alpha) {
        boolean hit = event.phase() == Phase.HIT;
        Vec3 plate = hit ? event.b() : feet.add(0, height * .48, 0);
        int spikes = switch (event.spell()) { case UNDEAD_BANE -> 4; case ARTHROPOD_BANE -> 6; default -> 3; };
        if (!hit) paint.ring(plate, .42f, .035f, 0, 360, .35f * alpha, true);
        Vec3 mark = hit ? plate : plate.add(look.multiply(1, 0, 1).normalize().scale(.42));
        paint.mark(mark, spikes - 3, hit ? .35f : .14f, (hit ? .9f : .5f) * alpha);
        if (hit) {
            paint.slash(plate, .3f, 38, .045f, .85f * (1 - age / 6));
            if (spikes != 3) paint.slash(plate, .25f, -48, .045f, .85f * (1 - age / 6));
        }
    }

    private void healingBane(Paint paint, Vec3 head, float age, float alpha, float detail) {
        Paint dark = new Paint(paint.pose, paint.surface, paint.camera, paint.cameraRotation, 0x3d3b1a);
        Paint leaf = new Paint(paint.pose, paint.surface, paint.camera, paint.cameraRotation, 0xcecf6b);
        Paint clipped = new Paint(paint.pose, paint.surface, paint.camera, paint.cameraRotation, 0xffc878);
        if (event.phase() != Phase.PULSE) {
            float settle = Mth.clamp(age / 6, 0, 1);
            // A broken heal glyph is readable by silhouette as well as colour.
            float ink = (.76f + .20f * (1 - settle)) * alpha;
            dark.healBacking(head, ink * .75f);
            leaf.healCross(head, .16f + (1 - settle) * .035f, ink);
            clipped.slash(head.add(0, .016, 0), .285f, -43, .032f, ink);
            AncientOmen.blighter(paint.atAnchor( head, detail), age, alpha, false);
            return;
        }
        float energy = .77f + .23f * Mth.clamp(event.p0() / 6, 0, 1);
        float fade = Mth.clamp(1 - age / 9, 0, 1) * alpha;
        float lift = Mth.clamp(age / 3, 0, 1);
        float scatter = Mth.clamp((age - 2.1f) / 6.9f, 0, 1);
        Vec3 cut = head.add(0, .39, 0);
        leaf.healCross(cut.add(0, -.34 * (1 - lift), 0), .12f + lift * .10f,
                energy * fade * (1 - scatter));
        if (age < 5) clipped.slash(cut, .26f + .065f * age, -43, .064f, energy * fade);
        if (scatter > 0) {
            int shards = detail > .5f ? 6 : 3;
            for (int i = 0; i < shards; i++) {
                Vec3 point = radial(cut.add(0, -.44 * scatter * scatter + .04 * (i & 1), 0),
                        .09 + .41 * scatter, event.instance() * 37d + i * (360d / shards));
                clipped.gem(point, .045f * (1 - .4f * scatter), .09f, energy * fade);
            }
        }
        AncientOmen.blighter(paint.atAnchor( cut, detail), age, energy * fade, true);
    }

    private void soulAnchor(Paint paint, Vec3 feet, float height, float width, float detail, float age, float alpha) {
        // The original position stays fixed. The lower-body seal follows the target without implying a root.
        Vec3 origin = event.a().add(0, .065, 0);
        Vec3 seal = feet.add(0, Mth.clamp(height * .32, .23f, .88f), 0);
        float close = Mth.clamp(age / 6, 0, 1);
        float radius = Mth.clamp(width * .72f + .18f, .40f, 2.10f) + .18f * (1 - close);
        float glow = (.62f + .30f * (1 - close)) * alpha;
        Paint edge = new Paint(paint.pose, paint.surface, paint.camera, paint.cameraRotation, 0xf0c9f6);
        Paint ink = new Paint(paint.pose, paint.surface, paint.camera, paint.cameraRotation, 0x793ca0);

        // Four anchored corner strokes stay still; the captive bands close around the moving target.
        for (int corner = 0; corner < 4; corner++) {
            int angle = 45 + corner * 90;
            ink.ring(origin, .63f, .075f, angle - 20, 40, .8f * alpha, true);
            edge.ring(origin.add(0, .003, 0), .64f, .035f, angle - 9, 18, glow, true);
        }
        ink.gem(origin.add(0, .16 * alpha, 0), .11f, .20f, .78f * alpha);
        edge.gem(origin.add(0, .16 * alpha, 0), .044f, .111f, glow);
        for (int arm = 0; arm < 3; arm++) {
            float angle = 12 + arm * 120 + 46 * (1 - close);
            ink.ring(seal, radius, .072f, angle, 84, .78f * alpha, true);
            edge.ring(seal.add(0, .009, 0), radius, .027f, angle + 12, 30, glow, true);
            edge.gem(radial(seal, radius - .025f, angle + 84), .037f, .069f, glow);
        }

        Vec3 from = origin.add(0, .18, 0);
        float sag = (float)Math.min(.22, from.distanceTo(seal) * .055);
        Vec3 previous = from;
        for (int i = 1; i <= 6; i++) {
            Vec3 next = anchorCord(from, seal, sag, i / 6d);
            ink.line(previous, next, .053f, .73f * alpha);
            edge.line(previous, next, .016f, .56f * alpha);
            previous = next;
        }
        if (detail > .5f && from.distanceToSqr(seal) > .64) {
            for (int i = 0; i < 3; i++) {
                double t = 1 - (age / 15d + i / 3d) % 1;
                edge.gem(anchorCord(from, seal, sag, t), .032f, .049f, glow);
            }
        }
        AncientOmen.anchor(paint.atAnchor( origin, detail), seal.subtract(origin), radius, age, alpha);
    }

    private static Vec3 anchorCord(Vec3 from, Vec3 end, float sag, double t) {
        return from.lerp(end, t).add(0, -4 * sag * t * (1 - t), 0);
    }

    private void control(Paint paint, Vec3 feet, Vec3 head, Vec3 chest, Vec3 look, LivingEntity target,
                         float detail, float age, double now, float alpha) {
        int code = switch (event.spell()) {
            case ARMOR_SPLINTER -> 11;
            case BIND_FEET -> 14; case SILENCE -> 15; case DISARM -> 16; default -> 17;
        };
        if (code == 17 && event.phase() == Phase.HIT) {
            Vec3 direction = event.b().subtract(event.a()).normalize();
            paint.arcFacing(chest.add(direction.scale(.42)), direction, .50f, .04f, 100, 1 - age / 4);
            return;
        }
        boolean nearby = feet.distanceToSqr(paint.camera) <= 16 * 16 && detail > .5f;
        if (nearby) {
            float pulse = code == 17 ? (float)(.48 + .12 * Math.sin(now * Math.PI * .15)) : .45f;
            paint.mark(head, code, .16f, pulse * alpha);
            paint.at(head);
            paint.pose.mulPose(paint.cameraRotation);
            paint.band(.19f, .02f, code * 23, 45 + (code - 11) * 18, pulse * alpha);
            paint.pose.popPose();
        }
        switch (code) {
            case 14 -> {
                double radius = (target == null ? .3 : target.getBbWidth() / 2) + .12;
                double height = .7 * (target == null ? 1.8 : target.getBbHeight());
                for (int strand = 0; strand < 2; strand++) {
                    double start = now % 360 + strand * 180;
                    Vec3 last = radial(feet, radius, start);
                    for (int index = 1; index <= 16; index++) {
                        double t = index / 16d * Math.min(1, age / 6);
                        Vec3 next = radial(feet.add(0, height * t, 0), radius, start + 450 * t);
                        paint.line(last, next, .05f, .60f * alpha);
                        last = next;
                    }
                }
            }
            case 15 -> {
                Vec3 brow = head.add(0, -.38, 0);
                for (int lock = 0; lock < 4; lock++) {
                    paint.ring(brow, .45f, .035f, lock * 90 + 5, 80, .6f * alpha, true);
                    paint.gem(radial(brow, .45, lock * 90), .035f, .065f, alpha);
                }
            }
            case 16 -> {
                if (age < 5) {
                    Vec3 side = look.cross(UP).normalize().scale(target != null && target.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT ? -.4 : .4);
                    Vec3 hand = chest.add(side).add(look.scale(.24));
                    paint.slash(hand, .2f, 45, .04f, .9f * alpha);
                    paint.slash(hand, .2f, -45, .04f, .9f * alpha);
                }
            }
            case 17 -> {
                if (age < 4 && event.phase() == Phase.BEGIN) {
                    paint.at(chest);
                    paint.pose.mulPose(paint.cameraRotation);
                    EnergyGeometry.disc(paint.surface, paint.pose.last().pose(), .4f * Math.min(1, (age + 1) / 2), 12,
                            .8f * (1 - age / 4), .18f * (1 - age / 4), paint.red, paint.green, paint.blue);
                    paint.pose.popPose();
                }
            }
            default -> { }
        }
    }

    private record Paint(PoseStack pose, EnergyGeometry.Sink surface, Vec3 camera, Quaternionf cameraRotation, float red, float green, float blue) {
        Paint(PoseStack pose, EnergyGeometry.Sink surface, Vec3 camera, Quaternionf rotation, int color) {
            this(pose, surface, camera, rotation, (color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f);
        }
        AncientInlay atAnchor(Vec3 point, float detail) {
            return AncientInlay.at(surface, pose.last().pose(), camera, point, detail);
        }
        void at(Vec3 point) {
            pose.pushPose();
            pose.translate(point.x - camera.x, point.y - camera.y, point.z - camera.z);
        }
        void band(float radius, float width, float start, float span, float alpha) {
            EnergyGeometry.ringBand(surface, pose.last().pose(), Math.max(0, radius - width), radius, 90, start, span, alpha, alpha * .68f, red, green, blue);
        }
        void ring(Vec3 center, float radius, float width, float start, float span, float alpha, boolean ground) {
            at(center);
            pose.mulPose(ground ? Axis.XP.rotationDegrees(90) : cameraRotation);
            band(radius, width, start, span, alpha);
            pose.popPose();
        }
        void arcFacing(Vec3 center, Vec3 direction, float radius, float width, float span, float alpha) {
            at(center);
            pose.mulPose(Axis.YP.rotation((float)Math.atan2(direction.x, direction.z)));
            pose.mulPose(Axis.XP.rotation((float)-Math.asin(Mth.clamp(direction.y, -1, 1))));
            band(radius, width, 90 - span / 2, span, alpha);
            pose.popPose();
        }
        void gem(Vec3 center, float radius, float height, float alpha) {
            at(center);
            com.example.akaishi.forbidden.visual.api.client.geometry.VolumeGeometry.crystal(surface, pose,
                    radius, height, alpha, 0xEEEEEE, 0xFFFFFF, false);
            pose.popPose();
        }
        void mark(Vec3 center, int code, float radius, float alpha) {
            at(center);
            pose.mulPose(cameraRotation);
            EnergyGeometry.ringBand(surface, pose.last().pose(), radius * .68f, radius, 6, code * 21f, 280,
                    alpha, alpha * .62f, red, green, blue);
            for (int i = 0; i < 3; i++) {
                float angle = (float)Math.toRadians(code * 29 + i * 120);
                var matrix = new org.joml.Matrix4f(pose.last().pose()).rotateZ(angle).translate(radius * .83f, 0, 0);
                EnergyGeometry.ringBand(surface, matrix, radius * .12f, radius * .19f, 4, 45, 300,
                        alpha, alpha * .55f, red, green, blue);
            }
            pose.popPose();
        }
        void square(Vec3 center, float radius, float alpha) {
            at(center);
            pose.mulPose(cameraRotation);
            EnergyGeometry.ringBand(surface, pose.last().pose(), radius - .035f, radius, 4, 45, 360, alpha, alpha, red, green, blue);
            pose.popPose();
        }
        void healBacking(Vec3 center, float alpha) {
            at(center);
            pose.mulPose(cameraRotation);
            pose.translate(0, 0, -.008);
            pose.mulPose(Axis.ZP.rotationDegrees(45));
            glyphRect(-.169f, -.169f, .169f, .169f, alpha);
            pose.popPose();
        }
        void healCross(Vec3 center, float scale, float alpha) {
            at(center);
            pose.mulPose(cameraRotation);
            glyphRect(-scale, -.24f * scale, -.18f * scale, .24f * scale, alpha);
            glyphRect(.18f * scale, -.24f * scale, scale, .24f * scale, alpha);
            glyphRect(-.24f * scale, .18f * scale, .24f * scale, scale, alpha);
            glyphRect(-.24f * scale, -scale, .24f * scale, -.18f * scale, alpha);
            pose.popPose();
        }
        void glyphRect(float x0, float y0, float x1, float y1, float alpha) {
            var m = pose.last().pose();
            EnergyGeometry.vertex(surface, m, x0, y0, 0, 0, 0, red, green, blue, alpha);
            EnergyGeometry.vertex(surface, m, x1, y0, 0, 1, 0, red, green, blue, alpha);
            EnergyGeometry.vertex(surface, m, x1, y1, 0, 1, 1, red, green, blue, alpha);
            EnergyGeometry.vertex(surface, m, x0, y1, 0, 0, 1, red, green, blue, alpha);
        }
        void slash(Vec3 center, float length, float angle, float width, float alpha) {
            at(center);
            pose.mulPose(cameraRotation);
            pose.mulPose(Axis.ZP.rotationDegrees(angle));
            EnergyGeometry.texturedRibbon(surface, pose.last().pose(), 1, 0, 0, 0, 1, 0, length, width / 2, alpha, red, green, blue);
            pose.popPose();
        }
        void line(Vec3 start, Vec3 end, float width, float alpha) {
            Vec3 axis = end.subtract(start);
            if (axis.lengthSqr() < 1e-8) return;
            Vec3 side = axis.cross(camera.subtract(start));
            if (side.lengthSqr() < 1e-8) side = axis.cross(Math.abs(axis.normalize().y) > .9 ? new Vec3(1, 0, 0) : UP);
            side = side.normalize().scale(width / 2);
            quad(start.subtract(side), start.add(side), end.add(side), end.subtract(side), alpha);
        }
        void quad(Vec3 first, Vec3 second, Vec3 third, Vec3 fourth, float alpha) {
            vertex(first, 0, 0, alpha); vertex(second, 0, 1, alpha); vertex(third, 1, 1, alpha); vertex(fourth, 1, 0, alpha);
        }
        void vertex(Vec3 point, float u, float v, float alpha) {
            EnergyGeometry.vertex(surface, pose.last().pose(), (float)(point.x - camera.x), (float)(point.y - camera.y), (float)(point.z - camera.z), u, v, red, green, blue, alpha);
        }
        void cylinder(float radius, float height, int segments, float sideAlpha, float topAlpha) {
            var matrix = pose.last().pose();
            for (int i = 0; i < segments; i++) {
                double a0 = Math.PI * 2 * i / segments, a1 = Math.PI * 2 * (i + 1) / segments;
                float x0 = (float)Math.cos(a0) * radius, z0 = (float)Math.sin(a0) * radius;
                float x1 = (float)Math.cos(a1) * radius, z1 = (float)Math.sin(a1) * radius;
                EnergyGeometry.vertex(surface, matrix, x0, 0, z0, 0, 0, red, green, blue, sideAlpha);
                EnergyGeometry.vertex(surface, matrix, x1, 0, z1, 1, 0, red, green, blue, sideAlpha);
                EnergyGeometry.vertex(surface, matrix, x1, height, z1, 1, 1, red, green, blue, sideAlpha * .1f);
                EnergyGeometry.vertex(surface, matrix, x0, height, z0, 0, 1, red, green, blue, sideAlpha * .1f);
            }
            var cap = new org.joml.Matrix4f(matrix).translate(0, height, 0).rotateX((float)-Math.PI / 2);
            EnergyGeometry.disc(surface, cap, radius, segments, topAlpha, 0, red, green, blue);
        }
    }
}
