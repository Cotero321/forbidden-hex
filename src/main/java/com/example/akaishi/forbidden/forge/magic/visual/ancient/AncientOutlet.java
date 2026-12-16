package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;
import com.example.akaishi.forbidden.visual.api.math.VisualMath;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientPrism.*;

/** Gesture at the wand only. A commit says nothing about the eventual target, damage or healing. */
enum AncientOutlet {
    DEDICATED, BLADE, FORK, FROST, PEEL, LIGHT, PUSH, HOOK, CRACK, BIND, LEAF, ECHO, FLAME,
    EYE, CUT, SEAL, GUARD, WING, CINDER, BOLT, WOUND, FALL, VORTEX, FIELD;

    static AncientOutlet of(AncientSpell spell) {
        return switch (spell) {
            // These already own the release, replace the wand or deliberately have no extra effect.
            case SONIC_BOOM, TEMPORARY_ENCHANT, STUPEFY, FLAME_BREATH, CHAIN_LIGHTNING, LIFE_SIPHON,
                    SELF_BURST, WITHER_BOMB, SAVING_SIGIL, ULTIMATE_FLASH, COMBAT_STANCE, GREATER_HEAL,
                    KILLING_CURSE, IMPERIUS, FRENZY_WAVE, DISINTEGRATION_RAY -> DEDICATED;
            case UNDEAD_BANE, ARTHROPOD_BANE -> BLADE;
            case HOMING_MISSILES -> FORK;
            case ICE_ARROW, FROST_BRIDGE, FROST_TRAP -> FROST;
            case ANTIDOTE, PURGE_FIELD -> PEEL;
            case FLOATING_LIGHT, REBIRTH -> LIGHT;
            case REPULSE -> PUSH;
            case PULL, RESCUE_HAND -> HOOK;
            case ARMOR_SPLINTER, SHIELD_SPLINTER, CORE_ERUPTION -> CRACK;
            case BIND_FEET, WALL_CRAWL, SOUL_ANCHOR, SOUL_CHAIN -> BIND;
            case MEND, HEALING_FIELD -> LEAF;
            case ECHO_SCOUT -> ECHO;
            case KINDLE, MAGMA_RIFT -> FLAME;
            case TRACKING_MARK, TREASURE_SIGHT -> EYE;
            case BLINK, SWAP -> CUT;
            case SILENCE, DISARM -> SEAL;
            case COUNTER_SIGIL, WIND_SCREEN, ORBITING_WARD, BULWARK, GOLDEN_STASIS, MIRROR_WARD -> GUARD;
            case VEX_SUMMON -> WING;
            case DRAGON_BOMB -> CINDER;
            case THUNDERCLOUD -> BOLT;
            case HEALING_BANE, DEATH_MARK, TORMENT -> WOUND;
            case METEOR -> FALL;
            case GRAVITY_WELL, ARCANE_STORM -> VORTEX;
            case SANCTUARY, SOUL_PRISON -> FIELD;
        };
    }

    /** Three gold facets lift off the glass as the projectiles leave the wand. Local forward is -Z. */
    static void release(MultiBufferSource buffers, PoseStack pose, float age, float detail, int metal) {
        float open = FxEnvelope.smooth(age / 1.85f);
        float fade = FxEnvelope.smooth((age - 3.15f) / 4.35f);
        float alpha = (.36f + .64f * open) * (1 - fade);
        float radius = .21f + .77f * open + .23f * fade;
        float spin = -.54f * (1 - open) + .063f * age;
        float flash = FxEnvelope.pop(age, .9f, 3.55f);
        int gold = VisualMath.mixRgb(metal, 0xFFF1B0, .67f);
        var out = AncientPrism.glass(buffers);
        if (detail > .5f) {
            pose.pushPose();
            pose.translate(0, 0, -.14f - .21f * fade);
            pose.mulPose(Axis.ZP.rotation(-.14f * age));
            AncientPrism.WHEEL.stamp(out, pose.last().pose(), radius * 1.32f, alpha * .68f, gold);
            pose.popPose();
        }
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotation(spin));
        AncientPrism.GATE.stamp(out, pose.last().pose(), radius, alpha, 0xFFFFFF);
        pose.popPose();
        float lift = FxEnvelope.smooth((age - .3f) / 3.5f);
        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotation(spin + i * 2.0943952f));
            pose.translate(0, radius * (.28f + .4f * lift), -.12f - .82f * lift);
            pose.mulPose(Axis.XP.rotation(-.95f * lift));
            AncientPrism.SHARD.stamp(out, pose.last().pose().rotateZ(1.5708f).scale(1.18f, .76f, 1),
                    .28f * radius, alpha * .9f, gold);
            pose.popPose();
        }
        var glow = AncientPrism.light(buffers);
        AncientPrism.HALO.stamp(glow, pose.last().pose(), radius * 1.69f, .54f * alpha, 0xAD52FF);
        pose.mulPose(Axis.ZP.rotation(.33f + age * .24f));
        AncientPrism.STAR.stamp(glow, pose.last().pose(), .24f + .62f * flash, .47f * alpha + .43f * flash, gold);
    }

    /** The leading edges split off the tip. A second beat in the metal carries the higher tiers. */
    void paint(MultiBufferSource buffers, Matrix4f pose, AncientSpell spell, float age, float detail, int ink, int metal) {
        if (this == DEDICATED || this == FORK) return;
        float open = FxEnvelope.smooth(age / 1.93f);
        float fold = FxEnvelope.smooth((age - 2.23f) / 4.77f);
        float strength = (.33f + .67f * open) * (1 - FxEnvelope.smooth((age - 3.28f) / 4.22f));
        if (strength <= .01f) return;
        float beat = spell.tier() >= 3 ? FxEnvelope.pop(age - 2.31f, .91f, 2.13f) : 0;
        float flash = FxEnvelope.pop(age, .97f, 2.71f) + beat * .76f;
        int brass = VisualMath.mixRgb(metal, 0xFFECB4, .59f);
        int bright = VisualMath.mixRgb(ink, 0xFFFFFF, spell.ink().equals("yuan") ? .46f : .27f);
        int rim = VisualMath.mixRgb(bright, brass, .61f);
        var out = AncientPrism.glass(buffers);
        var cut = new Cut(pose, out, strength);
        float spread = .19f + .81f * open;
        float travel = .14f + .72f * open + .43f * fold;
        float drift = .18f + .53f * open + .43f * fold;
        float pitch = .11f + .5f * fold;
        boolean rich = detail > .5f;
        switch (this) {
            case PUSH, HOOK, ECHO -> {
                boolean hook = this == HOOK;
                float radius = hook ? .28f + .61f * (1 - fold) : .16f + .61f * open + .31f * fold;
                float depth = hook ? 1.13f * (1 - fold) : travel;
                float turn = (1 - open) * -.56f + fold * (hook ? -1.21f : .36f);
                for (int i = 0; i < 2; i++) {
                    float angle = turn + i * PI;
                    cut.orbit(hook ? CROOK : GALE, angle, radius * spread, depth, -.49f + fold,
                            .91f * spread, .91f * spread, 1, bright);
                    if (this == ECHO) {
                        float following = 1.19f + .32f * fold;
                        cut.orbit(GALE, angle - .22f, following * radius, depth * .41f,
                                pitch, .47f * spread, .69f * spread, .71f, rim);
                    }
                }
            }
            case BLADE, FROST, CRACK, CUT -> {
                boolean cold = this == FROST;
                float angle = this == CUT ? .95f : .4f + .76f * open + .35f * fold;
                for (int s = -1; s <= 1; s += 2) {
                    float a = this == CUT ? angle : PI / 2 - s * angle;
                    if (this == CRACK) {
                        cut.leaf(FAULT, s * (.42f * open + .48f * fold), s * .23f, travel,
                                a + s * fold, -pitch, .86f * spread, .96f * spread, 1, bright);
                    } else {
                        float x = s * (this == CUT ? .43f * (1 - 2 * open) : .43f * spread + .29f * fold);
                        float y = this == CUT ? s * (.73f * fold - .26f) : -.12f * spread;
                        cut.leaf(cold ? RIME : SABRE, x, y, travel, a, -.46f - .57f * fold,
                                (this == CUT ? 1.48f : .93f) * spread, .88f * spread, 1, cold ? 0x9AEAFF : bright);
                    }
                    if (rich) cut.orbit(SHARD, a + s * .42f, .58f + drift, .34f,
                            .36f, .37f * spread, .31f, .89f, brass);
                }
                if (cold) cut.leaf(RIME, 0, .57f * drift, travel * 1.33f, PI / 2, -.61f,
                        1.12f * spread, .68f, 1, 0xD4F9FF);
            }
            case LEAF, PEEL -> {
                // Open around the painted base of each leaf. Stagger depth to keep the fan readable edge-on.
                float peel = this == PEEL ? .21f * open + .52f * fold : .12f * fold;
                float base = .04f * spread + peel;
                float lift = .03f * open + .12f * fold;
                float turn = .59f + .54f * open + .26f * fold;
                for (int s = -1; s <= 1; s += 2) {
                    float angle = PI / 2 - s * turn;
                    float tilt = .21f - s * (.16f + .12f * open) + .19f * fold;
                    cut.leaf(SPRIG, base * s, lift, .06f + peel, angle, tilt,
                            (.98f - s * .06f) * spread, s * .92f * spread, 1, bright);
                    if (this == PEEL) cut.leaf(SPRIG, base * s, lift - .10f * spread,
                            .04f + .37f * fold, angle - .84f * s, .11f - .55f * s + .16f * fold,
                            .74f * spread, s * .61f * spread, .86f, brass);
                }
                if (this == LEAF) cut.leaf(SPRIG, 0, lift, .05f + peel, PI / 2 - .23f, .26f + .18f * fold,
                        .89f * spread, .49f * spread, 1, 0xC9FF9A);
            }
            case WING, GUARD -> {
                boolean guard = this == GUARD;
                float hinge = guard ? .91f - .74f * open + .52f * fold : drift * .72f;
                float turn = guard ? .46f * (1 - open) : .11f + .52f * open + .38f * fold;
                for (int s = -1; s <= 1; s += 2) {
                    float lift = guard ? -.08f : .08f + .35f * open + .25f * fold;
                    float angle = guard ? s * turn : PI / 2 - s * turn;
                    AncientPrism plate = guard ? AEGIS : BARB;
                    cut.leaf(plate, hinge * s, lift, travel, angle, pitch - .62f,
                            (guard ? s : 1) * .98f * spread, (guard ? 1 : s) * spread, 1, bright);
                    if (rich) cut.leaf(plate, s * drift, lift - .52f * spread,
                            .33f, angle - .64f * s, -.23f + fold, (guard ? s : 1) * .71f * spread,
                            (guard ? 1 : s) * .59f * spread, .73f, rim);
                }
            }
            case LIGHT, EYE, BIND, SEAL -> {
                if (this == LIGHT) {
                    cut.leaf(SUN, 0, 0, travel, .42f * age, .29f * fold,
                            1.32f * spread, 1.32f * spread, 1, bright);
                } else {
                    float gap = this == SEAL ? .19f + .61f * (1 - open) : .49f * open * (1 - fold);
                    for (int s = -1; s <= 1; s += 2) {
                        if (this == BIND) {
                            cut.leaf(LINK, .37f * s * open, 0, .56f * travel,
                                    s * (.91f - 1.64f * open - .71f * fold), .6f * s,
                                    1.09f * spread, .81f * spread, 1, s > 0 ? bright : rim);
                        } else {
                            cut.leaf(this == EYE ? LID : LATCH, 0, s * gap, travel,
                                    s * .12f * fold, .4f * fold, 1.23f * spread, s * spread, 1, bright);
                        }
                    }
                    if (this == EYE) cut.leaf(SHARD, 0, 0, .43f, PI / 2, 0,
                            .69f * open * (1 - fold), .53f, 1, brass);
                }
            }
            case FLAME, CINDER, WOUND, FALL, BOLT -> {
                boolean rise = this == FLAME || this == CINDER;
                float vertical = rise ? 1 : -1;
                for (int s = -1; s <= 1; s += 2) {
                    float u = FxEnvelope.smooth((age - (s == 1 ? .73f : 0)) / 2.13f);
                    float angle = vertical * PI / 2 - s * (.45f * u + .23f * fold);
                    float lift = vertical * (.33f * u + .48f * fold);
                    var shape = this == BOLT ? FORKED : this == WOUND || this == CINDER ? BARB : AncientPrism.FLAME;
                    int tint = this == FALL || this == FLAME ? 0xFFFFE2 : bright;
                    cut.leaf(shape, s * (.35f * u + .42f * fold), lift, travel, angle,
                            -.41f + fold, .96f * u, s * .81f * u, 1, tint);
                }
                if (this == FALL) cut.leaf(STONE, 0, .21f - .93f * fold, .12f, -.22f * age, .14f,
                        .72f * spread, .72f * spread, 1, 0xFFFFFF);
                else if (this == FLAME) cut.leaf(AncientPrism.FLAME, -.04f, .64f * drift, .24f,
                        PI / 2 + .17f * (float) Math.sin(age), -.44f, 1.06f * spread, .73f * spread, 1, 0xFFF6BD);
                else if (rich) cut.leaf(this == BOLT ? FORKED : FAULT, 0, vertical * .63f * drift, .1f,
                        vertical * PI / 2, .41f, spread, .71f, .95f, rim);
            }
            case FIELD, VORTEX -> {
                boolean gravity = spell == AncientSpell.GRAVITY_WELL;
                boolean prison = spell == AncientSpell.SOUL_PRISON;
                float turn = (gravity ? -1 : 1) * (.23f * age + .54f * open);
                float radius = gravity ? 1.24f - .8f * fold : drift;
                if (this == VORTEX) {
                    float size = spread * (gravity ? 1.31f - .61f * fold : 1.24f);
                    for (int i = 0; i < 3; i++)
                        cut.orbit(CURL, turn + i * 2.0943952f, radius * .31f, travel,
                                -.59f, size, size, 1, i == 0 ? rim : bright);
                } else {
                    for (int i = 0; i < 4; i++)
                        cut.orbit(prison ? CROOK : AEGIS, turn + i * PI / 2, radius, travel,
                                .35f - fold, .65f * spread, .73f * spread, 1, bright);
                }
                if (rich) cut.leaf(WHEEL, 0, 0, .16f, -turn * .61f, .18f,
                        1.51f * spread, 1.51f * spread, .43f + .42f * beat, brass);
            }
            case DEDICATED, FORK -> { return; }
        }
        if (rich && spell.tier() >= 3 && this != FIELD && this != VORTEX) {
            // Let the main shape open first. The gold marks only carry the second beat.
            float accent = FxEnvelope.env(age - 1.65f, 1.18f, .62f, 2.24f);
            if (accent > .01f) {
                float t = .72f + .41f * open + .18f * fold;
                float sign = this == FALL || this == BOLT || this == WOUND ? 1 : -1;
                cut.leaf(SCRIPT, 0, sign * (1.04f + .23f * fold), .08f, sign * (.29f - .36f * open), .21f,
                        t, .25f * t, .91f * accent, brass);
            }
        }
        // All glass precedes glow. The immediate host buffer may switch its backing store here.
        var light = AncientPrism.light(buffers);
        boolean sprout = this == LEAF || this == PEEL;
        Matrix4f root = sprout ? new Matrix4f(pose).rotate(new Quaternionf().setFromUnnormalized(pose).conjugate()) : pose;
        HALO.stamp(light, root, .61f + .94f * spread, strength * (.28f + .27f * flash), ink);
        if (flash > .01f)
            STAR.stamp(light, new Matrix4f(root).rotateZ(.64f - age * .21f),
                    .35f + .57f * flash, strength * flash, brass);
        if (rich && !sprout) {
            for (int i = 0; i < 3; i++) {
                float angle = i * 2.0943952f + .34f * age;
                float size = (.13f + .12f * (float) Math.sin(age * 1.46f + i)) * spread;
                Matrix4f at = new Matrix4f(pose).rotateZ(angle).translate(1.34f * drift, 0, -.37f * travel);
                STAR.stamp(light, at, size, .89f * strength, rim);
            }
        }
    }

    private static final float PI = (float) Math.PI;

    /** Signed width or height mirrors one half of a hinge. Positive depth follows the caster's gaze. */
    private record Cut(Matrix4f pose, VertexConsumer out, float strength) {
        void leaf(AncientPrism part, float x, float y, float depth, float angle, float tilt,
                  float rx, float ry, float alpha, int color) {
            Matrix4f at = new Matrix4f(pose).translate(x, y, -depth).rotateZ(angle).rotateY(tilt);
            if (part == SPRIG) {
                // The root is at (9, 80) in the 128 x 128 tile, on the folded vein.
                at.rotateX(.38f).scale(rx, ry, Math.abs(ry)).translate(.86f, .26f, 0);
                part.sprig(out, at, strength * alpha, color);
            } else {
                part.stamp(out, at.scale(rx, ry, 1), 1, strength * alpha, color);
            }
        }

        void orbit(AncientPrism part, float angle, float radius, float depth, float tilt,
                   float rx, float ry, float alpha, int color) {
            leaf(part, (float) Math.cos(angle) * radius, (float) Math.sin(angle) * radius, depth,
                    angle, tilt, rx, ry, alpha, color);
        }
    }
}
