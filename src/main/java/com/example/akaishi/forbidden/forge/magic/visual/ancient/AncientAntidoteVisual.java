package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/** Confirmed antidote hits cleanse the target and visibly shed poisoned motes. */
final class AncientAntidoteVisual implements AncientFxDirector.GraphEffect {
    private static final float RING_UV = .8f;
    private static final int MOTES = 6;

    private AncientSpellFx event;
    private boolean emitted;
    private int ink = 0x4CAF50, pale;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        event = next;
        emitted = false;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
        pale = mix(ink, 0xFFFFFF, .5f);
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (event == null) return false;
        long age = level.getGameTime() - event.worldTick();
        if (age >= life()) return false;
        if (!emitted && age >= 0 && age <= 2 && event.phase() == AncientSpellFx.Phase.HIT
                && event.spell() == AncientSpell.ANTIDOTE) {
            emitted = true;
            AncientLifeParticles.emit(level, event);
        }
        return true;
    }

    private float life() { return Math.max(1, event.p0()); }

    @Override
    public void render(ClientLevel level, VisualPipelineFrame frame, AncientPass pass) {
        if (event == null || event.phase() != AncientSpellFx.Phase.HIT) return;
        float partial = frame.partialTick();
        float age = (float) (level.getGameTime() - event.worldTick()) + partial;
        float life = life();
        if (age < 0 || age >= life) return;
        LivingEntity target = level.getEntity(event.targetId()) instanceof LivingEntity living ? living : null;
        if (target == null) return;
        Vec3 camera = frame.camera().getPosition();
        Vec3 feet = target.getPosition(partial);
        float detail = ClientVisualBudget.detailScale(level, feet);
        if (detail <= 0) return;
        Matrix4f view = new Matrix4f(frame.poseStack().last().pose());
        boolean self = target == Minecraft.getInstance().player
                && Minecraft.getInstance().options.getCameraType().isFirstPerson();
        float near = self ? .4f : 1f;
        float t = age / life;
        float fade = 1 - smooth((age - 6) / (life - 6));
        float height = target.getBbHeight(), width = target.getBbWidth();

        float radius = .62f + .38f * smooth(t);
        pass.material(ForbiddenVisualMaterials.ANTIDOTE_RING, ring ->
                quad(ring, view, camera, feet.add(0, .06, 0), UP, radius / RING_UV,
                        (float) (event.instance() * .53) + .08f * age, .8f * smooth(age) * fade, ink));

        pass.facets(out -> AncientLifeBloomPass.antidoteFacets(
                AncientInlay.at(out, view, camera, feet, detail), age, height, width, near));
        pass.glass(out -> AncientLifeBloomPass.antidoteFoil(out, view, camera, feet, age, height, width,
                near, event.p1() > 0, event.instance() * .9, detail));

        int moteCount = detail <= .5f ? 3 : MOTES;
        pass.material(ForbiddenVisualMaterials.ANTIDOTE_MOTE, glow -> {
            for (int i = 0; i < moteCount; i++) {
                float delay = i * 1.2f;
                float s = smooth((age - delay) / (life - delay - 1));
                if (s <= 0) continue;
                double angle = event.instance() * .618 + i * Math.PI * 2 / moteCount + s * 2.2;
                double r = (width / 2 + .35) * (1 - .35 * s);
                Vec3 at = feet.add(Math.cos(angle) * r, .15 + (height + .1) * s, Math.sin(angle) * r);
                float a = .9f * near * smooth((age - delay) / 1.5f) * (1 - smooth((s - .75f) / .25f));
                facing(glow, view, camera, at, .11f, 0, a, pale);
            }
        });

        if (event.p1() > 0 && age < 10) {
            int count = detail <= .5f ? 2 : 4;
            float s = smooth(age / 6);
            pass.material(ForbiddenVisualMaterials.ANTIDOTE_PURGE, murk -> {
                for (int i = 0; i < count; i++) {
                    double angle = event.instance() * .9 + i * Math.PI * 2 / count;
                    Vec3 chest = feet.add(0, height * .57, 0);
                    Vec3 at = chest.add(Math.cos(angle) * (width / 2 + .9 * s), -.25 * s * s,
                            Math.sin(angle) * (width / 2 + .9 * s));
                    float a = .85f * near * smooth(age / 1.2f) * (1 - smooth((age - 5) / 5));
                    facing(murk, view, camera, at, .14f * (1 + .4f * s),
                            (float) angle + age * .2f, a, 0x244325);
                }
            });
        }
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }
}
