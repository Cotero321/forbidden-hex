package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.magic.ancient.AncientFields.Cue;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientFieldBrush.*;
import static com.example.akaishi.forbidden.magic.ancient.AncientSpell.*;

final class AncientActionRecipes {
    private AncientActionRecipes() { }

    static void paint(AncientFieldBrush brush, AncientSpellFx event, Cue cue, float age, Vec3 outlet, Vec3 end) {
        float size = event.p0();
        switch (cue) {
            case WALL_HIT -> {
                Vec3 normal = end.normalize();
                brush.arc(normal.scale(.02), normal, size, size, 0, 360, .38f * (1 - age / 12), brush.rim);
            }
            case SOUL_RISE -> {
                float fade = Math.max(0, 1 - age / 20);
                Vec3 center = UP.scale(age * .1);
                brush.orb(center, .16f + .12f * fade, .19f + .15f * fade, age * .08f, .72f * fade, brush.rim);
                brush.arc(center, UP, .28f + .06f * (float) Math.sin(age * .35), .025f,
                        age * 8, 180, .6f * fade, CORE);
            }
            case HEAL -> {
                float progress = Mth.clamp(age / 12, 0, 1);
                brush.ring(UP.scale(.06 + progress * end.y), .6f * (1 - progress) + .15f, .06f, .65f * (1 - age / 14), brush.rim);
                for (int index = 0; index < Math.min(12, Math.max(2, Math.round(size * 2))); index++) {
                    Vec3 point = radial(index * 2.4 + progress * 2, .72 * (1 - progress), .06).lerp(end, progress);
                    brush.crystal(point, .035f, .07f, index * 60, CORE, .65f * (1 - age / 14));
                }
            }
            case THORNS -> {
                for (int index = 0; index < 3; index++) {
                    Vec3 tip = radial(index * 2.094, .4 * (1 - age / 4), .04);
                    brush.tube(tip.add(radial(index * 2.094, .28, .11)), tip, .065f, .005f, brush.ink, .8f);
                }
            }
            case RESCUE -> {
                if (outlet != null) {
                    brush.tube(outlet, end, .03f, .03f, brush.rim, .72f);
                    float fraction = ((event.flags() & 65535) + age) % 5 / 5;
                    brush.orb(end.lerp(outlet, fraction), .065f, .065f, age, .8f, CORE);
                }
                brush.orb(end, .11f, .15f, 0, .65f, brush.rim);
                for (int finger = 0; finger < 4; finger++) brush.tube(end.add((finger - 1.5) * .055, .08, 0), end.add((finger - 1.5) * .075, .23, 0), .025f, .015f, brush.rim, .75f);
            }
            case SPLINTER -> {
                Vec3 axis = (outlet == null ? end : end.subtract(outlet)).normalize();
                if (outlet != null) brush.tube(outlet, outlet.lerp(end, Math.min(1, (age + 1) / 3)), .10f, .008f, brush.ink, .85f);
                if (event.p1() > 0) brush.arc(end, axis, .35f, .085f, 30, 290, .8f, brush.rim);
            }
            case LIGHTNING -> lightning(brush, Vec3.ZERO, end, .225f, event.instance(), age, .8f);
            case ACTION -> action(brush, event, age, outlet, end);
            default -> { }
        }
    }

    private static void action(AncientFieldBrush brush, AncientSpellFx event, float age, Vec3 outlet, Vec3 end) {
        float radius = event.p0();
        switch (event.spell()) {
            case STUPEFY -> {
                if (outlet != null && age < 4) brush.tube(outlet, end, .025f, .025f, brush.rim, .8f * (1 - age / 4));
            }
            case CHAIN_LIGHTNING -> {
                int hop = event.flags() & 3;
                if (age >= hop && (hop > 0 || outlet != null)) lightning(brush, hop == 0 ? outlet : Vec3.ZERO, end, .06f, event.instance(), age - hop, .4f);
            }
            case SONIC_BOOM -> {
                if (outlet == null) return;
                Vec3 axis = end.subtract(outlet).normalize();
                float fade = 1 - age / 12;
                brush.tube(outlet, end, .16f * fade, .30f * fade, brush.ink, .45f * fade);
                double length = end.distanceTo(outlet);
                for (int index = 0; index < 3; index++) {
                    double distance = age * 6 - index * 1.5;
                    if (distance >= 0 && distance <= length) brush.arc(outlet.add(axis.scale(distance)), axis, .5f + .025f * age, .06f, 0, 360, .8f * fade, brush.rim);
                }
            }
            case KINDLE -> {
                if (outlet == null) return;
                float fade = Math.max(0, 1 - age / 4);
                if (fade > 0) {
                    brush.tube(outlet, end, radius / 2, radius / 2, brush.ink, fade * .8f);
                    brush.tube(outlet, end, radius / 9, radius / 9, CORE, fade);
                }
            }
            case KILLING_CURSE -> killingCurse(brush, event, age, outlet, end);
            case SELF_BURST -> {
                if (age < 3) {
                    for (int index = 0; index < 12; index++) brush.crystal(radial(index * Math.PI / 6, 2 - .6 * age, .6), .045f, .06f, 0, brush.rim, .7f);
                } else {
                    float progress = Math.min(1, (age - 3) / 6);
                    float fade = Math.max(0, 1 - (age - 3) / 8);
                    brush.ring(UP.scale(.06), radius * (.3f + .7f * progress), .15f, .8f * fade, brush.rim);
                    brush.orb(Vec3.ZERO, radius * progress, radius * .6f * progress, age * .06f, .3f * fade, brush.ink);
                }
            }
            case HEALING_BANE -> {
                float progress = Math.min(1, (age + 1) / 8);
                float fade = Math.min(1, (14 - age) / 6);
                Vec3 feet = UP.scale(.06);
                brush.ring(feet, radius * progress, radius * progress, .16f * fade, brush.shade);
                brush.ring(feet.add(0, .01, 0), radius * progress, .12f, .85f * fade, brush.rim);
                AncientOmen.thorns(AncientInlay.local(brush.sink(), brush.matrix(), brush.detail),
                            radius * progress, age, fade);
            }
            default -> { }
        }
    }

    /**
     * IV09 阿瓦达索命：OUTLET→目标胸口的直线咒光，3t 长满（宽 .12、CORE 芯 .03），
     * 两股细缠丝绕主光推进以区别于引火；5–9t 尾端向目标收束后淡出。
     * 命中（flags&1）时 3t 起播 1.5× 冲击与沿轴外扩的终止环；击杀魂光由 SOUL_RISE 单独绘制。
     * 纯视觉：时长仍由 lifetime 的 27t 约束，不改判定与结算。
     */
    private static void killingCurse(AncientFieldBrush brush, AncientSpellFx event, float age, Vec3 outlet, Vec3 end) {
        Vec3 span = outlet == null ? end : end.subtract(outlet);
        double length = span.length();
        if (length < 1e-4) return;
        AncientDread.curse(brush, event, age, outlet, end);
        Vec3 axis = span.scale(1 / length), side = side(axis), up = axis.cross(side);
        float grow = Math.min(1, (age + 1) / 3);
        float tail = Mth.clamp((age - 5) / 4, 0, 1);
        float fade = 1 - tail;
        if (fade > 0 && outlet != null) {
            double from = tail * .85;
            Vec3 head = outlet.lerp(end, grow), back = outlet.lerp(end, from);
            brush.tube(back, head, .02f, .06f, brush.ink, .8f * fade);
            brush.tube(back, head, .006f, .015f, CORE, fade);
            int steps = brush.detail > .72f ? 12 : 7;
            int strands = brush.detail > .5f ? 2 : 0;
            for (int strand = 0; strand < strands; strand++) {
                Vec3 previous = null;
                for (int index = 0; index <= steps; index++) {
                    double fraction = from + (grow - from) * index / steps;
                    double turn = fraction * length * 2.2 + strand * Math.PI - age * .9;
                    double swell = .09 * Math.sin(Math.PI * Mth.clamp(fraction / grow, 0, 1));
                    Vec3 point = outlet.add(span.scale(fraction))
                            .add(side.scale(Math.cos(turn) * swell)).add(up.scale(Math.sin(turn) * swell));
                    if (previous != null) brush.tube(previous, point, .012f, .012f, brush.rim, .55f * fade);
                    previous = point;
                }
            }
            if (age < 3) brush.orb(head, .07f, .07f, age, .85f, CORE);
            brush.arc(outlet.add(axis.scale(.05)), axis, .12f + .03f * Math.min(age, 4), .04f, 0, 360,
                    .6f * Math.max(0, 1 - age / 6), brush.rim);
        }
        if ((event.flags() & 1) != 0 && age >= 3) {
            float hit = age - 3;
            brush.arc(end.subtract(axis.scale(.1)), axis, .25f + hit * .06f, .05f, 0, 360,
                    .7f * Math.max(0, 1 - hit / 8), brush.rim);
            AncientInlay impact = AncientInlay.local(brush.sink(), brush.matrix(), brush.detail);
            float flash = Math.max(0, 1 - hit / 20);
            impact.solid().gem(end, end.add(axis.scale(.25)), side.scale(.19), up.scale(.19), .42,
                    brush.rim, 0xf3eaff, .72f * flash);
        }
    }

    private static void lightning(AncientFieldBrush brush, Vec3 start, Vec3 end, float width, int seed, float age, float radius) {
        Vec3 axis = end.subtract(start).normalize(), side = side(axis), up = axis.cross(side);
        Vec3 previous = start;
        int count = brush.detail > .72f ? 9 : 6;
        float fade = Math.max(0, 1 - age / 9);
        for (int index = 1; index <= count; index++) {
            double phase = index * 2.4 + seed * .73 + Math.floor(age / 2) * 2;
            Vec3 next = start.lerp(end, index / (double) count);
            if (index < count) next = next.add(side.scale(.25 * Math.cos(phase))).add(up.scale(.2 * Math.sin(phase)));
            brush.tube(previous, next, width, width, brush.ink, .65f * fade);
            brush.tube(previous, next, width * .22f, width * .22f, CORE, fade);
            previous = next;
        }
        brush.arc(end, axis, radius * (.3f + age / 10), .05f, 0, 360, .7f * fade, brush.rim);
    }

    /** IV14 原版回退浪头；着色器路径见 {@link AncientFrenzyWaveVisual}。 */
}
