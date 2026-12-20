package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/** Short healing. Confirmed hits gather leaves and motes into the target. */
final class AncientMendVisual implements AncientFxDirector.GraphEffect {
    private static final float RING_UV = .78f;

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
                && event.spell() == AncientSpell.MEND) {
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
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        boolean self = target == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
        float near = self ? .4f : 1f;
        float height = target.getBbHeight(), width = target.getBbWidth();
        float spin = (float) (event.instance() * .53);

        pass.facets(out -> AncientLifeBloomPass.mendFacets(
                AncientInlay.at(out, view, camera, feet, detail), age, height, width, near));
        pass.glass(out -> AncientLifeBloomPass.mendFoil(out, view, camera, feet, age, height, width, near));

        pass.material(ForbiddenVisualMaterials.VERDANT_RING, ring -> {
            if (age < 6) {
                float g = smooth(age / 6);
                quad(ring, view, camera, feet.add(0, .05, 0), UP, (.55f + .45f * g) / RING_UV, spin,
                        .6f * (1 - g) * smooth(age), ink);
            }
            float rise = smooth(age / life);
            float fade = 1 - smooth((age - 7) / Math.max(1, life - 7));
            float radius = Math.max(.42f, width * .7f) * (1 - .2f * rise);
            quad(ring, view, camera, feet.add(0, .08 + (height + .1) * rise, 0), UP, radius / RING_UV,
                    spin + .1f * age, .85f * fade * smooth(age / 1.5f), ink);
        });

        int count = Mth.clamp(Math.round(2 * event.p1()), 2, 12);
        if (detail <= .5f) count = Math.max(1, count / 2);
        Vec3 chest = feet.add(0, height * .57, 0);
        float arrive = Math.max(2, life - 3);
        int moteCount = count;
        pass.material(ForbiddenVisualMaterials.VERDANT_MOTE, glow -> {
            for (int i = 0; i < moteCount; i++) {
                float delay = i * arrive * .45f / moteCount;
                if (age < delay) continue;
                float s = smooth((age - delay) / (arrive - delay));
                double angle = event.instance() * .618 + i * 2.4;
                Vec3 from = feet.add(Math.cos(angle) * 1.1, .2 + 1.4 * (i + .5) / moteCount,
                        Math.sin(angle) * 1.1);
                Vec3 swirl = new Vec3(-Math.sin(angle), 0, Math.cos(angle)).scale(.25 * Math.sin(Math.PI * s));
                float a = .9f * near * smooth((age - delay) / 1.5f) * (1 - smooth((s - .85f) / .15f));
                facing(glow, view, camera, from.lerp(chest, s).add(swirl), .1f,
                        (float) angle + age * .15f, a, pale);
            }
            float flash = smooth((age - arrive + 1) / 1.5f)
                    * (1 - smooth((age - arrive - .5f) / 2.5f));
            if (flash > 0) facing(glow, view, camera, chest, .32f, 0, .55f * flash * near, pale);
        });
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }
}
