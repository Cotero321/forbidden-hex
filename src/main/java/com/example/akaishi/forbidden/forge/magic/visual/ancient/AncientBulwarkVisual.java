package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.block.AkaishiForbiddenBlocks;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.Deque;
import com.example.akaishi.forbidden.visual.api.math.FxEnvelope;

/** Paints both faces of the existing temporary blocks and reacts to authoritative blocked hits. */
final class AncientBulwarkVisual implements AncientFxDirector.Effect {
    private static final int BLOCKS = 15;
    private static final int IMPACT_TICKS = 11;
    private static final int SHATTER_TICKS = 12;
    private static final int BRASS = 0xcc9863;
    private static final int PALE = 0xffe3ab;
    private static final int CRYSTAL = 0xcc83eb;

    private record Contact(Vec3 point, Vec3 normal, BlockPos cell, long tick) { }

    private final Deque<Contact> hits = new ArrayDeque<>(4);
    private final BlockPos[] cells = new BlockPos[BLOCKS];
    private Vec3 origin, forward, across;
    private long born, expiry;
    private int visible, lastVisible;
    private long lastVisibleAt;
    private float integrity = 1;
    private Contact shatter;
    private int brokenCells;

    @Override public boolean fadeOnStop() { return true; }

    @Override public void onEvent(ClientLevel level, AncientSpellFx packet) {
        switch (packet.phase()) {
            case BEGIN -> {
                if (origin != null) return;
                origin = packet.a();
                Direction heading = Direction.getNearest(packet.b().x - origin.x, 0, packet.b().z - origin.z);
                Direction side = heading.getClockWise();
                forward = Vec3.atLowerCornerOf(heading.getNormal());
                across = Vec3.atLowerCornerOf(side.getNormal());
                BlockPos bottom = BlockPos.containing(origin);
                for (int index = 0; index < BLOCKS; index++)
                    cells[index] = bottom.relative(side, index / 3 - 2).above(index % 3);
                born = packet.worldTick();
                expiry = born + Mth.clamp(packet.flags(), 0, 120);
                sample(level);
            }
            case HIT -> {
                if (origin == null || packet.worldTick() >= expiry || shatter != null) return;
                Vec3 normal = packet.b().subtract(packet.a()).normalize();
                if (normal.lengthSqr() < .99) return;
                var hit = new Contact(packet.a().subtract(origin), normal,
                        BlockPos.containing(packet.a().subtract(normal.scale(.02))), packet.worldTick());
                integrity = Mth.clamp(packet.p0(), 0, 1);
                if (packet.flags() == 1) {
                    shatter = hit;
                    brokenCells = visible != 0 ? visible : packet.worldTick() - lastVisibleAt <= 2 ? lastVisible : 0;
                } else {
                    if (hits.size() == 4) hits.removeFirst();
                    hits.addLast(hit);
                }
            }
            case STOP, END -> expiry = Math.min(expiry, packet.worldTick());
            default -> { }
        }
    }

    @Override public boolean tick(ClientLevel level) {
        if (origin == null) return false;
        long now = level.getGameTime();
        if (shatter != null) return now - shatter.tick() < SHATTER_TICKS;
        if (now >= expiry) return false;
        while (!hits.isEmpty() && now - hits.getFirst().tick() >= IMPACT_TICKS) hits.removeFirst();
        sample(level);
        return true;
    }

    private void sample(ClientLevel level) {
        visible = 0;
        var barrier = AkaishiForbiddenBlocks.ANCIENT_BARRIER.get();
        for (int index = 0; index < BLOCKS; index++) {
            BlockPos cell = cells[index];
            if (level.hasChunkAt(cell) && level.getBlockState(cell).is(barrier)) visible |= 1 << index;
        }
        if (visible != 0) {
            lastVisible = visible;
            lastVisibleAt = level.getGameTime();
        }
    }

    @Override public void render(ClientLevel level, PostCompositeLayer.Frame frame, MultiBufferSource.BufferSource buffers) {
        if (origin == null) return;
        float age = level.getGameTime() - born + frame.partialTick();
        float remaining = expiry - level.getGameTime() - frame.partialTick();
        if (age < 0 || shatter == null && (visible == 0 || remaining <= 0)) return;
        float detail = ClientVisualBudget.detailScale(level, origin);
        if (detail <= 0) return;
        var pose = frame.poseStack();
        Vec3 relative = origin.subtract(frame.camera().getPosition());
        pose.translate(relative.x, relative.y, relative.z);
        var brush = new AncientFieldBrush(pose, buffers, CRYSTAL, detail, frame.camera().rotation());
        if (shatter != null) {
            shatter(brush, level.getGameTime() - shatter.tick() + frame.partialTick());
            return;
        }
        Matrix4f matrix = pose.last().pose();
        VertexConsumer lines = buffers.getBuffer(EnergyGeometry.energyType());

        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 normal = forward.scale(sign);
            for (int index = 0; index < BLOCKS; index++) {
                if ((visible & (1 << index)) == 0) continue;
                int x = index / 3 - 2;
                int y = index % 3;
                panel(lines, matrix, normal, x, y, age, remaining, detail);
            }
        }
        for (Contact hit : hits) {
            if (!level.hasChunkAt(hit.cell()) || !level.getBlockState(hit.cell()).is(AkaishiForbiddenBlocks.ANCIENT_BARRIER.get())) continue;
            impact(lines, matrix, hit, level.getGameTime() - hit.tick() + frame.partialTick(), brush.segments);
        }
        if (detail > .5f && age < 11 && EnergyRenderTypes.flowEnabled()) {
            VertexConsumer flow = buffers.getBuffer(EnergyRenderTypes.flow(EnergyGeometry.WHITE));
            for (int sign = -1; sign <= 1; sign += 2) {
                for (int index = 0; index < BLOCKS; index++) {
                    if ((visible & (1 << index)) == 0) continue;
                    int x = index / 3 - 2;
                    int y = index % 3;
                    float lift = (age - Math.abs(x) * 1.1f) * .36f - .48f;
                    if (Math.abs(lift - y) > .47f) continue;
                    ribbon(flow, matrix, forward.scale(sign), x - .46, lift, x + .46, lift,
                            .025, PALE, .38f, .517);
                }
            }
        }
    }

    private void panel(VertexConsumer out, Matrix4f matrix, Vec3 normal, int x, int y, float age, float remaining, float detail) {
        float localAge = age - Math.abs(x) * 1.1f - y * 1.55f;
        float sustain = FxEnvelope.smooth((remaining - y * 3f) / 10f);
        float alpha = FxEnvelope.smooth(localAge / 2.5f) * (.12f + .88f * sustain);
        if (alpha <= .01f) return;
        float opening = Math.max(0, 1 - Math.abs(localAge - 2.5f) / 3);
        float stress = 1 - integrity;
        float line = (.46f + .30f * opening + .19f * stress) * alpha;
        double inset = .522;
        // Paired braces above and below each joint read as one wall, even when a cell is missing.
        if (y == 0 || y == 2) {
            double edge = y + (y == 0 ? -.43 : .43);
            ribbon(out, matrix, normal, x - .496, edge, x + .496, edge, .025, BRASS, line, inset);
            if (detail > .5f) ribbon(out, matrix, normal, x - .43, edge * .94 + .06, x + .43,
                    edge * .94 + .06, .008, PALE, .50f * line, inset);
        }
        if (Math.abs(x) == 2) {
            double edge = x + Math.copySign(.43, x);
            ribbon(out, matrix, normal, edge, y - .49, edge, y + .49, .024, BRASS, line, inset);
        }
        boolean keystone = x == 0 && y == 1;
        double width = keystone ? .45 : y == 1 ? .32 : .22;
        double height = keystone ? .46 : y == 1 ? .32 : .23;
        int tint = 0xff0000 | (Mth.lerpInt(stress, 0xe3, 0xa1) << 8) | Mth.lerpInt(stress, 0xab, 0x81);
        diamond(out, matrix, normal, x, y, width, height, tint, line, inset);
        if (y == 1) {
            if (x != -2) ribbon(out, matrix, normal, x - .496, y, x - width, y, .013, BRASS, line, inset);
            if (x != 2) ribbon(out, matrix, normal, x + width, y, x + .496, y, .013, BRASS, line, inset);
        }
        if (keystone) {
            float beat = .68f + .22f * (float) Math.sin(age * .23);
            diamond(out, matrix, normal, x, y, .20, .29, tint, line * beat, inset + .001);
            ribbon(out, matrix, normal, x, y - .17, x, y + .17, .019, PALE, line * beat, inset + .002);
        } else if (detail > .5f && y == 1) {
            diamond(out, matrix, normal, x, y, .12, .16, CRYSTAL, .85f * line, inset + .001);
        }
        if (detail > .5f && y == 1) {
            if (stress > .18f) {
                float crack = FxEnvelope.smooth((stress - .18f) / .46f) * alpha;
                ribbon(out, matrix, normal, x - .13, y + .29, x + .02, y + .10, .010, tint, crack, inset + .002);
                ribbon(out, matrix, normal, x + .02, y + .10, x - .08, y - .05, .010, tint, crack, inset + .002);
                ribbon(out, matrix, normal, x - .08, y - .05, x + .16, y - .32, .010, tint, crack, inset + .002);
            }
        }
    }

    private void diamond(VertexConsumer out, Matrix4f matrix, Vec3 normal, double x, double y,
                         double w, double h, int color, float alpha, double inset) {
        ribbon(out, matrix, normal, x - w, y, x, y + h, .013, color, alpha, inset);
        ribbon(out, matrix, normal, x, y + h, x + w, y, .013, color, alpha, inset);
        ribbon(out, matrix, normal, x + w, y, x, y - h, .013, color, alpha, inset);
        ribbon(out, matrix, normal, x, y - h, x - w, y, .013, color, alpha, inset);
    }

    private void impact(VertexConsumer out, Matrix4f matrix, Contact hit, float age, int segments) {
        if (age < 0 || age >= IMPACT_TICKS) return;
        float fade = 1 - age / IMPACT_TICKS;
        Vec3 normal = hit.normal();
        Vec3 u = AncientFieldBrush.side(normal);
        Vec3 v = normal.cross(u);
        Vec3 center = hit.point().add(normal.scale(.031));
        double radius = .08 + .21 * age;
        for (int index = 0; index < segments; index++) {
            double a = index * Math.PI * 2 / segments;
            double b = (index + 1) * Math.PI * 2 / segments;
            Vec3 alongA = u.scale(Math.cos(a)).add(v.scale(Math.sin(a)));
            Vec3 alongB = u.scale(Math.cos(b)).add(v.scale(Math.sin(b)));
            Vec3 edgeA = center.add(alongA.scale(radius));
            Vec3 edgeB = center.add(alongB.scale(radius));
            if (!onFacade(edgeA, hit, normal) || !onFacade(edgeB, hit, normal)) continue;
            double width = .032 + .035 * fade;
            quad(out, matrix, edgeA.subtract(alongA.scale(width)), edgeA, edgeB,
                    edgeB.subtract(alongB.scale(width)), PALE, .88f * fade * fade);
        }
    }

    private boolean onFacade(Vec3 point, Contact hit, Vec3 normal) {
        if (Math.abs(normal.dot(forward)) > .9) {
            int column = Mth.floor(point.dot(across) + 2.5);
            int row = Mth.floor(point.y + .5);
            return column >= 0 && column < 5 && row >= 0 && row < 3
                    && (visible & (1 << (column * 3 + row))) != 0;
        }
        return BlockPos.containing(point.add(origin).subtract(normal.scale(.055))).equals(hit.cell());
    }

    private void shatter(AncientFieldBrush brush, float age) {
        if (age < 0 || age >= SHATTER_TICKS) return;
        float progress = age / SHATTER_TICKS;
        float alpha = 1 - FxEnvelope.smooth(progress);
        int stride = brush.detail > .72f ? 1 : brush.detail > .5f ? 2 : 3;
        for (int index = 0; index < BLOCKS; index += stride) {
            if ((brokenCells & (1 << index)) == 0) continue;
            int x = index / 3 - 2;
            int y = index % 3;
            // The shards separate outward and toward the struck face.
            Vec3 local = across.scale(x).add(0, y, 0);
            double offset = (index * 7 % 13 - 6) / 20.0;
            Vec3 shard = local.add(across.scale(offset + x * progress * .20))
                    .add(shatter.normal().scale(.27 + progress * .72))
                    .add(0, .10 + age * (.047 + offset * .06) - .0074 * age * age, 0);
            brush.crystal(shard, (.055f + (index % 3) * .022f) * alpha,
                    (.22f + (index % 4) * .055f) * alpha, index * 37 + age * (12 + index % 7),
                    index % 4 == 0 ? PALE : CRYSTAL, .84f * alpha);
        }
        if (Math.abs(shatter.normal().dot(forward)) > .9 && age < 5) {
            VertexConsumer out = brush.buffers.getBuffer(EnergyGeometry.energyType());
            Matrix4f matrix = brush.pose.last().pose();
            for (int index = 0; index < BLOCKS; index++) {
                if ((brokenCells & (1 << index)) == 0) continue;
                double x = index / 3 - 2;
                double y = index % 3;
                double width = .35 * (1 - age / 6f);
                diamond(out, matrix, shatter.normal(), x, y, width, width, PALE, .74f * (1 - age / 5f), .54);
            }
        }
    }

    private void ribbon(VertexConsumer out, Matrix4f matrix, Vec3 normal, double x, double y, double x2, double y2,
                        double width, int color, float alpha, double depth) {
        double length = Math.hypot(x2 - x, y2 - y);
        double dx = -(y2 - y) * width / length;
        double dy = (x2 - x) * width / length;
        Vec3 a = across.scale(x).add(0, y, 0).add(normal.scale(depth));
        Vec3 b = across.scale(x2).add(0, y2, 0).add(normal.scale(depth));
        Vec3 bias = across.scale(dx).add(0, dy, 0);
        quad(out, matrix, a.subtract(bias), b.subtract(bias), b.add(bias), a.add(bias), color, alpha);
    }

    private static void quad(VertexConsumer out, Matrix4f matrix, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int rgb, float alpha) {
        vertex(out, matrix, a, 0, 0, rgb, alpha);
        vertex(out, matrix, b, 1, 0, rgb, alpha);
        vertex(out, matrix, c, 1, 1, rgb, alpha);
        vertex(out, matrix, d, 0, 1, rgb, alpha);
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, Vec3 point, float u, float v, int rgb, float alpha) {
        EnergyGeometry.vertex(out, matrix, (float) point.x, (float) point.y, (float) point.z, u, v,
                (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }
}
