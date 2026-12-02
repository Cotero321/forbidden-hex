package com.example.akaishi.forbidden.magic.ancient;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public final class AncientStrikeFx {
    public static final int STRIKE = 0x53000000;
    public static final int FEEDBACK = 0x54000000;
    public static final int COOLDOWN = 1, RESOURCES = 2, NO_TARGET = 3, CANCEL = 4, RESIST = 5, INVALID = 6;

    private AncientStrikeFx() { }

    static void feedback(ServerLevel level, ServerPlayer caster, InteractionHand hand, AncientSpell spell,
                         int reason, Vec3 point, int targetId) {
        boolean resist = reason == RESIST;
        var packet = new AncientSpellFx(spell, resist ? AncientSpellFx.Phase.RESIST : AncientSpellFx.Phase.FAIL,
                AncientSpellFx.nextInstance(), level.getGameTime(), caster.getId(), hand, point, point, targetId,
                0, 0, FEEDBACK | reason);
        if (resist || reason == CANCEL) packet.send(level);
        else packet.sendTo(caster);
    }

    static void hit(ServerPlayer caster, InteractionHand hand, AncientSpell spell, LivingEntity target, Vec3 before, Vec3 after) {
        hit(caster, hand, spell, target, before, after, 0);
    }

    static void hit(ServerPlayer caster, InteractionHand hand, AncientSpell spell, LivingEntity target,
                    Vec3 before, Vec3 after, float detail) {
        new AncientSpellFx(spell, AncientSpellFx.Phase.HIT, AncientSpellFx.nextInstance(), caster.level().getGameTime(),
                caster.getId(), hand, before, after, target.getId(), detail, 0, STRIKE).send(caster.serverLevel());
    }
}
