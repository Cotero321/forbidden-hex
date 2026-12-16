package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualShaders;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;

import static com.example.akaishi.forbidden.forge.magic.visual.ancient.AncientStrokes.*;

/** A spark follows the strike. Only a server-confirmed block ignition can leave embers on the block. */
final class AncientKindleVisual {
    private static final int CORE = 0xFAF7E6, EMBER = 0xFFB347, WHITE = 0xFFFFFF;
    private static final float LIFE = 12;

    private AncientKindleVisual() { }

    static boolean ready() {
        return ClientVisualShaders.available(ForbiddenVisualShaders.SELF_BURST);
    }

    /** outlet 为世界坐标出手点。 */
    static boolean paint(ClientLevel level, MultiBufferSource buffers, Matrix4f view, Vec3 camera, AncientSpellFx event,
                         Vec3 outlet, float age, float detail) {
        if (!ready()) return false;
        if (age < 0 || age >= LIFE) return true;
        int ink = MagicInkTable.get(event.spell().ink()).rgb();
        int seed = event.instance();
        Vec3 to = event.b();
        if (outlet != null && age < 4) {
            float fade = 1 - smooth((age - .65f) / 3.35f);
            Vec3 tip = outlet.lerp(to, Math.min(1, .35 + age / 1.5));
            VertexConsumer streak = buffer(buffers, ForbiddenVisualMaterials.BURST_STREAK);
            line(streak, view, camera, outlet, tip, 10, .12f, .83f * fade, ink);
            line(streak, view, camera, outlet, tip, 10, .038f, 1 - smooth(age / 1.8f), CORE);
        }
        boolean block = (event.flags() & 0xffff) == 1;
        Vec3 toward = event.a().subtract(to).normalize();
        Vec3 contact = to.add(toward.scale(block ? .035 : .26));
        if (age > .65f && age < 7)
            flare(buffers, view, camera, contact, toward, (age - .65f) / 6.35f, detail, block, seed);
        VertexConsumer dots = buffer(buffers, ForbiddenVisualMaterials.BURST_CORE);
        int embers = outlet == null ? 0 : detail > .5f ? 6 : 3;
        int ember = blend(ink, EMBER, .5f);
        for (int i = 0; i < embers; i++) {
            float u = (i + .5f + .35f * (float) jitter(seed, i)) / embers;
            float k = (age - .3f - 1.2f * u) / 7;
            if (k < 0 || k >= 1) continue;
            Vec3 p = outlet.lerp(to, u).add(.05 * jitter(seed, i + 11), .15 * k, .05 * jitter(seed, i + 23));
            float flicker = .75f + .25f * (float) Math.sin(age * 2.1 + i * 1.7);
            facing(dots, view, camera, p, .035f, age * .2f + i, .85f * (1 - smooth(k)) * flicker, ember);
        }
        int sparks = detail > .5f ? 6 : 3;
        if (block) {
            BlockPos pos = BlockPos.containing(to.subtract(toward.scale(.02)));
            if (!level.hasChunkAt(pos)) return true;
            BlockState state = level.getBlockState(pos);
            if (!state.hasProperty(BlockStateProperties.LIT) || !state.getValue(BlockStateProperties.LIT)) return true;
            VoxelShape shape = state.getShape(level, pos);
            AABB box = shape.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : shape.bounds();
            for (int i = 0; i < sparks; i++) {
                float delay = .6f + i * .35f;
                if (age < delay) continue;
                float fall = Math.min(1, (age - delay) / 5);
                Vec3 start = to.add(.12 * jitter(seed, i + 41), .35 + .1 * jitter(seed, i + 43), .12 * jitter(seed, i + 47));
                Vec3 land = new Vec3(pos.getX() + Mth.lerp(.5 + .4 * jitter(seed, i + 31), box.minX, box.maxX),
                        pos.getY() + box.maxY + .03, pos.getZ() + Mth.lerp(.5 + .4 * jitter(seed, i + 37), box.minZ, box.maxZ));
                float settle = (age - delay - 5) / Math.max(1, LIFE - delay - 5);
                float alpha = .9f * smooth((age - delay) / .6f) * (1 - smooth(settle));
                facing(dots, view, camera, start.lerp(land, fall * fall), fall < 1 ? .064f : .047f, age * .2f + i, alpha,
                        i % 2 == 0 ? ember : blend(ink, WHITE, .25f));
            }
        } else {
            for (int i = 0; i < sparks; i++) {
                float delay = .5f + i * .25f;
                float k = (age - delay) / (LIFE - .5f - delay);
                if (k < 0 || k >= 1) continue;
                double angle = seed * .618 + i * 2.4;
                double r = .18 * Math.sqrt(.5 + .5 * jitter(seed, i + 51)) + .1 * k;
                double rise = .55 * (1 - (1 - k) * (1 - k));
                double sway = .04 * Math.sin(age * .9 + i * 1.7);
                Vec3 p = contact.add(Math.cos(angle) * r + sway, rise - .1, Math.sin(angle) * r);
                float alpha = .9f * smooth(k * 8) * (1 - smooth((k - .55f) / .45f));
                facing(dots, view, camera, p, .081f * (1 - .5f * k), age * .2f + i, alpha,
                        i % 2 == 0 ? ember : blend(ink, WHITE, .25f));
            }
        }
        return true;
    }

    /** One short flare, not a burning status. Each tongue lifts from the same contact in turn. */
    private static void flare(MultiBufferSource buffers, Matrix4f view, Vec3 camera, Vec3 contact, Vec3 toward,
                              float t, float detail, boolean block, int seed) {
        var out = AncientPrism.glass(buffers);
        Vec3 across = side(toward);
        float height = block ? .36f : .56f;
        for (int i = -1; i <= 1; i++) {
            float u = (t - Math.abs(i) * .12f) / (i == 0 ? 1 : .88f);
            if (u <= 0 || u >= 1) continue;
            float growth = smooth(u / .42f);
            float lift = 1 - (1 - u) * (1 - u);
            float fade = 1 - smooth((u - .43f) / .57f);
            float length = height * (i == 0 ? 1 : .74f) * (.28f + .72f * growth) * (.32f + .68f * fade);
            float tilt = i * (.18f + .57f * growth - .46f * u) + .11f * (float) Math.sin(7 * u + i);
            Vec3 at = contact.add(across.scale(height * i * (.19 + .43 * lift)))
                    .add(0, height * (lift * .97 - Math.abs(i) * .19) + (block ? .06 : -.06), 0);
            Matrix4f pose = AncientPrism.face(view, camera, at).rotateZ(1.5708f - tilt)
                    .scale(1, i < 0 ? -.71f : .71f, 1);
            float alpha = smooth(u * 5) * fade * near(at, camera);
            AncientPrism.FLAME.stamp(out, pose, length, alpha, i == 0 ? 0xFFFFDB : 0xFFDE96);
            if (detail > .5f && i != 0) {
                // Detached coals continue upwards after the root has gone out.
                Vec3 ember = at.add(across.scale(.12 * i)).add(0, height * (.56 + .34 * u), 0);
                AncientPrism.SHARD.stamp(out, AncientPrism.face(view, camera, ember)
                        .rotateZ((float) (1.4 + .63 * jitter(seed, 211 + i) - tilt)), .12f * fade, alpha, EMBER);
            }
        }
    }

    private static int blend(int a, int b, float t) {
        return AncientIceArrowVisual.blend(a, b, t);
    }
}
