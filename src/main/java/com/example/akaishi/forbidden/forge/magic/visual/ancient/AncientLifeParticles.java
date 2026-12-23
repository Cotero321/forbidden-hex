package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.visual.SpellCarrierForm;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Event-tick particle cues retained independently from visual-pass submission. */
final class AncientLifeParticles {
    private AncientLifeParticles() { }

    static void emit(ClientLevel level, AncientSpellFx packet) {
        if (AncientDeclarativeFx.hasAsset(AncientDeclarativeFx.FX_BLESSING_BLOOM)) return;
        float detail = ClientVisualBudget.detailScale(level, packet.a());
        if (detail <= .5f) return;
        LivingEntity target = level.getEntity(packet.targetId()) instanceof LivingEntity living ? living : null;
        if (target == null) return;
        Vec3 chest = target.getBoundingBox().getCenter();
        boolean antidote = packet.spell() == AncientSpell.ANTIDOTE;
        int count = antidote ? 6 : Math.max(2, Math.min(12, Math.round(2 * packet.p1())));
        if (detail < 1) count = Math.max(1, count / 2);
        int ink = com.example.akaishi.forbidden.magic.table.MagicInkTable.get(packet.spell().ink()).rgb();
        for (int index = 0; index < count; index++) {
            double angle = (packet.instance() * .618 + index * 2.4) % (2 * Math.PI);
            Vec3 from = target.position().add(Math.cos(angle) * 1.1,
                    .2 + 1.4 * (index + .5) / count, Math.sin(angle) * 1.1);
            if (antidote) {
                AkaishiMagicParticles.photon(level, 0xA6D7A8, from.x, from.y, from.z, 0, .075, 0, .65f, 1);
            } else {
                AkaishiMagicParticles.converge(level, packet.spell().source(), packet.spell().ink(),
                        SpellCarrierForm.ORB, ink, from.x, from.y, from.z, chest.x, chest.y, chest.z,
                        from.distanceTo(chest) / 10);
            }
        }
        if (antidote && packet.p1() > 0) {
            for (int index = 0; index < (detail < 1 ? 2 : 4); index++) {
                double angle = index * Math.PI / 2;
                AkaishiMagicParticles.photon(level, 0x244325, chest.x, chest.y, chest.z,
                        Math.cos(angle) * .12, .02, Math.sin(angle) * .12, .65f, 1);
            }
        }
    }
}
