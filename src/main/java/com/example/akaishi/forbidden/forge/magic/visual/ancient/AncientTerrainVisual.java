package com.example.akaishi.forbidden.forge.magic.visual.ancient;

import com.example.akaishi.forbidden.block.AkaishiForbiddenBlocks;
import com.ssakuracotero.umbralib.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.magic.ancient.AncientSpell;
import com.example.akaishi.forbidden.magic.ancient.AncientSpellFx;
import com.example.akaishi.forbidden.magic.particle.AkaishiMagicParticles;
import com.example.akaishi.forbidden.magic.table.MagicInkTable;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualBudgets;

public final class AncientTerrainVisual implements AncientFxDirector.Effect {
    private final List<BlockPos> cells = new ArrayList<>();
    private AncientSpellFx state;
    private long born, expiry, lastTick = Long.MIN_VALUE;
    private int ink, visible, retired;
    private Block material;
    private Vec3 lastShoulder;

    public static void register() {
        AncientFxDirector.registerRecipe(AncientSpell.FLOATING_LIGHT, AncientTerrainVisual::new);
        AncientFxDirector.registerRecipe(AncientSpell.FROST_BRIDGE, AncientTerrainVisual::new);
        AncientFxDirector.registerRecipe(AncientSpell.BULWARK, AncientBulwarkVisual::new);
    }

    @Override public boolean fadeOnStop() { return true; }

    @Override public void onEvent(ClientLevel level, AncientSpellFx packet) {
        if (packet.phase() == AncientSpellFx.Phase.STOP || packet.phase() == AncientSpellFx.Phase.END) {
            expiry = Math.min(expiry, packet.worldTick());
            return;
        }
        if (packet.phase() != AncientSpellFx.Phase.BEGIN && packet.phase() != AncientSpellFx.Phase.UPDATE) return;
        boolean lantern = packet.spell() == AncientSpell.FLOATING_LIGHT;
        if (state == null) {
            born = packet.worldTick();
            ink = MagicInkTable.get(packet.spell().ink()).rgb();
            if (!lantern) readFormation(packet);
        }
        state = packet;
        expiry = packet.worldTick() + Mth.clamp(packet.flags(), 0, lantern ? 3600 : 300);
    }

    private void readFormation(AncientSpellFx packet) {
        Vec3 normal = packet.b().subtract(packet.a());
        Direction heading = Direction.getNearest(normal.x, 0, normal.z);
        Direction side = heading.getClockWise();
        BlockPos origin = BlockPos.containing(packet.a());
        material = AkaishiForbiddenBlocks.ANCIENT_FROST.get();
        for (int row = 0; row < 6; row++) {
            for (int lane = 0; lane < 2; lane++) {
                int mask = (int) (lane == 0 ? packet.p0() : packet.p1());
                if ((mask & (1 << row)) != 0) cells.add(origin.relative(heading, row).relative(side, lane));
            }
        }
    }

    private long lightEnd() { return Math.min(expiry, state.worldTick() + 30); }

    private Vec3 shoulder(ClientLevel level, float partial) {
        if (!(level.getEntity(state.casterId()) instanceof LivingEntity caster) || !caster.isAlive()) return lastShoulder;
        float yaw = Mth.rotLerp(partial, caster.yBodyRotO, caster.yBodyRot) * Mth.DEG_TO_RAD;
        return caster.getPosition(partial).add(-.45 * Mth.cos(yaw), caster.getBbHeight() + .4, -.45 * Mth.sin(yaw));
    }

    private double bob(long now, float partial) {
        return .06 * Math.sin(((now - born) % 40 + partial) * Math.PI / 20);
    }

    @Override public boolean tick(ClientLevel level) {
        if (state == null) return false;
        long now = level.getGameTime();
        boolean lantern = state.spell() == AncientSpell.FLOATING_LIGHT;
        if (now >= (lantern ? lightEnd() + 10 : expiry + 10)) return false;
        if (now < born || now == lastTick) return true;
        lastTick = now;
        if (lantern) {
            if (now < lightEnd()) tickLight(level, now);
        } else {
            sampleBlocks(level, now);
        }
        return true;
    }

    private void tickLight(ClientLevel level, long now) {
        lastShoulder = shoulder(level, 1);
        if (lastShoulder == null) return;
        float detail = ClientVisualBudget.detailScale(level, lastShoulder);
        long age = now - born;
        if (detail <= .5f || age % (detail > .72f ? 10 : 20) != 0) return;
        Random random = new Random(state.instance() ^ age);
        Vec3 at = lastShoulder.add((random.nextDouble() - .5) * .10, bob(now, 0) + .10, (random.nextDouble() - .5) * .10);
        AkaishiMagicParticles.photon(level, ink, at.x, at.y, at.z, 0, .035, 0, .65f, 1);
    }

    private void sampleBlocks(ClientLevel level, long now) {
        for (int index = 0; index < cells.size(); index++) {
            int bit = 1 << index;
            BlockPos cell = cells.get(index);
            if ((retired & bit) != 0) continue;
            if (!level.hasChunkAt(cell)) {
                visible &= ~bit;
            } else if (level.getBlockState(cell).is(material)) {
                visible |= bit;
            } else if ((visible & bit) != 0) {
                visible &= ~bit;
                retired |= bit;
                fragments(level, cell, index, now);
            }
        }
    }

    private void fragments(ClientLevel level, BlockPos cell, int index, long now) {
        Vec3 at = Vec3.atCenterOf(cell);
        float detail = ClientVisualBudget.detailScale(level, at);
        if (detail <= .5f) return;
        int budget = Math.min(24, cells.size() * 2);
        int count = detail > .72f ? (index + 1) * budget / cells.size() - index * budget / cells.size() : 1;
        var chips = new BlockParticleOption(ParticleTypes.BLOCK, material.defaultBlockState());
        Random random = new Random((state.instance() ^ (now - born)) + index * 7919L);
        for (int particle = 0; particle < count && ForbiddenVisualBudgets.SPELL.reserve(level, at, 1); particle++) {
            double offsetX = random.nextDouble() - .5, offsetZ = random.nextDouble() - .5;
            level.addParticle(chips, at.x + offsetX * .8, at.y + .35, at.z + offsetZ * .8,
                    offsetX * .12, .035 + random.nextDouble() * .055, offsetZ * .12);
        }
    }

    @Override public void render(ClientLevel level, RenderLevelStageEvent frame, MultiBufferSource.BufferSource buffers) {
        render(level, frame.getPoseStack(), frame.getCamera(), frame.getPartialTick(), buffers);
    }

    void render(ClientLevel level, PoseStack pose, Camera eye, float partial, MultiBufferSource.BufferSource buffers) {
        if (state == null || level.getGameTime() < born) return;
        long now = level.getGameTime();
        float age = now - born + partial;
        boolean lantern = state.spell() == AncientSpell.FLOATING_LIGHT;
        Vec3 origin = lantern ? (now < lightEnd() ? shoulder(level, partial) : lastShoulder) : state.a();
        if (origin == null || !lantern && (visible == 0 || now >= expiry)) return;
        float detail = ClientVisualBudget.detailScale(level, origin);
        if (detail <= 0) return;
        float untilExpiry = expiry - now - partial;
        float remaining = lantern ? lightEnd() + 10 - now - partial : untilExpiry;
        // Ⅰ-C：I06 浮光术 / I14 霜桥术着色器可用时走专用写法（世界坐标、未平移的视图矩阵），否则回到原配方。
        Vec3 camera = eye.getPosition();
        Matrix4f view = new Matrix4f(pose.last().pose());
        if (lantern ? AncientFloatingLightVisual.paint(buffers, view, camera, origin.add(0, bob(now, partial), 0), age,
                remaining, untilExpiry, detail, ink)
                : AncientFrostBridgeVisual.paint(buffers, view, camera, origin, cells, visible, age, remaining, detail, ink))
            return;
        Vec3 relative = origin.subtract(camera);
        pose.translate(relative.x, relative.y, relative.z);
        var brush = new AncientFieldBrush(pose, buffers, ink, detail, eye.rotation());
        if (lantern) {
            pose.translate(0, bob(now, partial), 0);
            AncientTerrainRecipes.light(brush, age, remaining, untilExpiry);
        } else {
            AncientTerrainRecipes.frost(brush, BlockPos.containing(origin), cells, visible, age, remaining);
        }
    }
}
