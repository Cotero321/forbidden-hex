package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/**
 * I05 解毒术（第01轮重做）。服务端施放后发一次 HIT：targetId = 施法者，p0 = 寿命 14t，p1 = 1 表示当时身上有中毒并已排出。
 * <ul>
 *   <li>净化地环（antidote_bloom 模式 0）：脚下 .06，半径 .62 → 1.0，叶瓣缓转；1t 亮起，6t 起淡出。</li>
 *   <li>净光点（模式 1）：6 颗白芯淡绿光点（{@code mix(蔓, 白, .5)}）绕身体螺旋上升到 1.9 高，与原版中毒的暗绿旋涡反差。</li>
 *   <li>排毒（模式 2，仅 p1 &gt; 0）：4 颗暗绿浊团从胸口沿水平四向甩出 .9 格并略下坠，非加色。</li>
 *   <li>免毒期间不加腰环（同特效单）。</li>
 * </ul>
 * 施法者第一人称时光点和浊团压到 40%，地环保持。细节 ≤ .5 时光点 3 颗、浊团 2 颗。
 * 回退：着色器不可用时整件交给原 {@link AncientVitalVisual}（含其光子与圆环）。
 */
final class AncientAntidoteVisual implements AncientFxDirector.Effect {
    private static final float RING_UV = .8f;
    private static final int MOTES = 6, PURGE = 4;

    private final AncientVitalVisual fallback = new AncientVitalVisual();
    private AncientSpellFx event;
    private int ink = 0x4CAF50, pale;

    @Override
    public void onEvent(ClientLevel level, AncientSpellFx next) {
        fallback.onEvent(level, next);
        event = next;
        ink = MagicInkTable.get(next.spell().ink()).rgb();
        pale = mix(ink, 0xFFFFFF, .5f);
    }

    @Override
    public boolean tick(ClientLevel level) {
        if (event == null) return false;
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.ANTIDOTE_BLOOM)) return fallback.tick(level);
        return level.getGameTime() - event.worldTick() < life();
    }

    private float life() { return Math.max(1, event.p0()); }

    @Override
    public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (event == null) return;
        if (!ClientVisualShaders.available(ForbiddenVisualShaders.ANTIDOTE_BLOOM)) {
            fallback.render(level, frame, buffers);
            return;
        }
        if (event.phase() != AncientSpellFx.Phase.HIT) return;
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
        var minecraft = Minecraft.getInstance();
        boolean self = target == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
        float near = self ? .4f : 1f;
        float t = age / life;
        float fade = 1 - smooth((age - 6) / (life - 6));

        float radius = .62f + .38f * smooth(t);
        quad(buffer(buffers, ForbiddenVisualMaterials.ANTIDOTE_RING), view, camera, feet.add(0, .06, 0), UP,
                radius / RING_UV, (float) (event.instance() * .53) + .08f * age, .8f * smooth(age) * fade, ink);

        float height = target.getBbHeight();
        float width = target.getBbWidth();
        int motes = detail <= .5f ? 3 : MOTES;
        VertexConsumer glow = buffer(buffers, ForbiddenVisualMaterials.ANTIDOTE_MOTE);
        for (int i = 0; i < motes; i++) {
            float delay = i * 1.2f;
            float s = smooth((age - delay) / (life - delay - 1));
            if (s <= 0) continue;
            double angle = event.instance() * .618 + i * Math.PI * 2 / motes + s * 2.2;
            double r = (width / 2 + .35) * (1 - .35 * s);
            Vec3 at = feet.add(Math.cos(angle) * r, .15 + (height + .1) * s, Math.sin(angle) * r);
            float a = .9f * near * smooth((age - delay) / 1.5f) * (1 - smooth((s - .75f) / .25f));
            facing(glow, view, camera, at, .11f, 0, a, pale);
        }

        if (event.p1() > 0 && age < 10) {
            int count = detail <= .5f ? 2 : PURGE;
            VertexConsumer murk = buffer(buffers, ForbiddenVisualMaterials.ANTIDOTE_PURGE);
            Vec3 chest = feet.add(0, height * .57, 0);
            float s = smooth(age / 6);
            for (int i = 0; i < count; i++) {
                double angle = event.instance() * .9 + i * Math.PI * 2 / count;
                Vec3 at = chest.add(Math.cos(angle) * (width / 2 + .9 * s), -.25 * s * s, Math.sin(angle) * (width / 2 + .9 * s));
                float a = .85f * near * smooth(age / 1.2f) * (1 - smooth((age - 5) / 5));
                facing(murk, view, camera, at, .14f * (1 + .4f * s), (float) angle + age * .2f, a, 0x244325);
            }
        }
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }
}
