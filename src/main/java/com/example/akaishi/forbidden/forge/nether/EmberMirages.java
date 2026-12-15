package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.config.ModConfig;
import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.ember.EmberMineralContent;
import com.example.akaishi.forbidden.nether.NetherTerrainBlocks;
import com.example.akaishi.forbidden.nether.survival.UpperMiningContent;
import com.example.akaishi.forbidden.ore.ForbiddenOres;
import com.example.akaishi.forbidden.sanity.ClientSanityData;
import com.example.akaishi.forbidden.sanity.SanityPenalties;
import com.example.akaishi.forbidden.sanity.SanityThresholds;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.render.VisualRenderTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.lang.ref.WeakReference;

/** Client-only impressions. No entities, world mutations or game events. */
final class EmberMirages {
    private static final String CHANNEL = "forbidden_hex:ember_mirage";
    private static final RandomSource RANDOM = RandomSource.create();
    private static WeakReference<LocalPlayer> owner = new WeakReference<>(null);
    private static Vec3 anchor;
    private static BlockPos mineral;
    private static int wait, age, duration, steps, stride;
    private static Vec3 foot;

    private EmberMirages() {}

    private static int tier(LocalPlayer player) {
        if (player == null || player.level().dimension() != EmberGate.EMBER || !player.isAlive()
                || player.isCreative() || player.isSpectator() || !ModConfig.sanityEnabled
                || !ClientSanityData.hasData()) return 0;
        var values = ClientSanityData.snapshot();
        if (values.sanc() <= 0) return 0;
        return SanityPenalties.tierOfPercent(SanityThresholds.percentOf(values.san(), values.sanc()));
    }

    private static void clearImage() {
        if (anchor != null) ClientVisualBudget.reportActive(CHANNEL, 0);
        anchor = null;
        mineral = null;
    }

    static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        int tier = tier(player);
        if (tier < SanityPenalties.TIER_40 || player != owner.get() || mc.level == null) {
            clearImage();
            steps = 0;
            wait = 0;
            if (player != owner.get()) owner = new WeakReference<>(player);
            return;
        }
        if (mc.isPaused()) return;
        ClientLevel level = mc.level;
        Vec3 eye = player.getEyePosition();
        if (anchor != null) {
            if (++age >= duration || !level.hasChunkAt(BlockPos.containing(anchor))
                    || (mineral != null && !ore(level.getBlockState(mineral)))
                    || (mineral == null && (eye.distanceToSqr(anchor) < 36
                    || player.getLookAngle().dot(anchor.subtract(eye).normalize()) > .992))
                    || clip(player, eye, anchor).getType() != HitResult.Type.MISS) clearImage();
        }
        if (steps > 0 && --stride <= 0) {
            BlockHitResult hit = ground(player, foot);
            if (hit.getType() == HitResult.Type.BLOCK) {
                var state = level.getBlockState(hit.getBlockPos());
                var sound = state.getSoundType(level, hit.getBlockPos(), player).getStepSound();
                Vec3 p = hit.getLocation();
                level.playLocalSound(p.x, p.y, p.z, sound, SoundSource.AMBIENT,
                        .36f + RANDOM.nextFloat()*.1f, .82f + RANDOM.nextFloat()*.16f, false);
            }
            foot = foot.lerp(player.position(), .13);
            stride = 7 + RANDOM.nextInt(5);
            steps--;
        }
        if (wait == 0) {
            wait = 100 + RANDOM.nextInt(160);
            return;
        }
        if (--wait > 0) return;
        wait = (tier >= SanityPenalties.TIER_20 ? 220 : 440) + RANDOM.nextInt(260);
        int kind = RANDOM.nextInt(3);
        if (kind == 0 && glint(player, eye)) return;
        if (kind != 2 && figure(player, eye)) return;
        foot = player.position().add(Vec3.directionFromRotation(0, player.getYRot()
                + (RANDOM.nextBoolean() ? 132 : -132)).scale(5 + RANDOM.nextInt(3)));
        steps = 2 + RANDOM.nextInt(3);
        stride = 1;
    }

    private static BlockHitResult clip(LocalPlayer player, Vec3 from, Vec3 to) {
        return player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
    }

    private static BlockHitResult ground(LocalPlayer player, Vec3 p) {
        return clip(player, p.add(0, 2, 0), p.add(0, -4, 0));
    }

    private static boolean figure(LocalPlayer player, Vec3 eye) {
        float side = RANDOM.nextBoolean() ? 1 : -1;
        for (int i = 0; i < 6; i++, side = -side) {
            float yaw = player.getYRot() + side*(16 + RANDOM.nextInt(16));
            Vec3 p = player.position().add(Vec3.directionFromRotation(0, yaw).scale(10 + RANDOM.nextInt(9)));
            if (!player.level().hasChunkAt(BlockPos.containing(p))) continue;
            BlockHitResult floor = ground(player, p);
            if (floor.getType() != HitResult.Type.BLOCK || floor.getDirection() != Direction.UP
                    || !player.level().getFluidState(floor.getBlockPos()).isEmpty()) continue;
            Vec3 mid = floor.getLocation().add(0, 1, 0);
            if (clip(player, mid.add(0,-.96,0), mid.add(0,1,0)).getType() == HitResult.Type.MISS
                    && clip(player, eye, mid).getType() == HitResult.Type.MISS && show(mid, 34)) return true;
        }
        return false;
    }

    private static boolean glint(LocalPlayer player, Vec3 eye) {
        // Sample only first visible hits. Do not scan buried blocks or mark anything through walls.
        for (int i = 0; i < 25; i++) {
            Vec3 ray = Vec3.directionFromRotation(player.getXRot() + (i/5-2)*6, player.getYRot() + (i%5-2)*8);
            BlockHitResult hit = clip(player, eye, eye.add(ray.scale(10)));
            if (hit.getType() != HitResult.Type.BLOCK || !ore(player.level().getBlockState(hit.getBlockPos()))) continue;
            Vec3 point = hit.getLocation().subtract(ray.scale(.035));
            if (point.distanceToSqr(eye) < 1 || !show(point, 15)) continue;
            mineral = hit.getBlockPos();
            return true;
        }
        return false;
    }

    private static boolean ore(BlockState state) {
        return state.is(EmberMineralContent.RED_FIRE_ESSENCE_ORE.get()) || state.is(ForbiddenOres.DEEPSLATE_SILVER_ORE.get())
                || state.is(UpperMiningContent.EMBER_IRON_ORE.get()) || state.is(UpperMiningContent.EMBER_GEM_ORE.get())
                || state.is(ForbiddenOres.DEEPSLATE_CINNABAR_ORE.get()) || state.is(Blocks.DEEPSLATE_DIAMOND_ORE)
                || state.is(ForbiddenOres.DEEPSLATE_MAGIC_STONE_ORE.get()) || state.is(NetherTerrainBlocks.NETHER_SULFUR_ORE.get());
    }

    private static boolean show(Vec3 point, int ticks) {
        if (ClientVisualBudget.detailScale(Minecraft.getInstance().level, point) <= 0
                || !ClientVisualBudget.admitEffect(CHANNEL)) return false;
        anchor = point;
        duration = ticks;
        age = 0;
        return true;
    }

    static void draw(ClientLevel level, PoseStack pose, Vec3 eye, float partial, MultiBufferSource.BufferSource buffers) {
        if (anchor == null || level.dimension() != EmberGate.EMBER || level != Minecraft.getInstance().level) return;
        float t = Mth.clamp((age + partial)/duration, 0, 1);
        float fade = Mth.sin(t*Mth.PI);
        var type = VisualRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE);
        var v = buffers.getBuffer(type);
        Vec3 p = anchor.subtract(eye);
        pose.pushPose();
        try {
            pose.translate(p.x, p.y, p.z);
            if (mineral == null) {
                pose.mulPose(com.mojang.math.Axis.YP.rotation((float)Math.atan2(-p.x, -p.z)));
                float a = fade*.84f;
                patch(v, pose, 0,.78f,.19f,.22f,a);
                patch(v, pose, 0,.50f,.32f,.10f,a);
                patch(v, pose, 0,.02f,.23f,.38f,a);
                patch(v, pose,-.29f,.04f,.06f,.36f,a);
                patch(v, pose, .29f,.10f,.06f,.30f,a);
                patch(v, pose,-.13f,-.68f,.09f,.32f,a);
                patch(v, pose, .13f,-.63f,.09f,.27f,a);
            } else {
                pose.mulPose(Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
                pose.mulPose(com.mojang.math.Axis.ZP.rotation(.32f+t*.36f));
                for (int i = 0; i < 2; i++) {
                    pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(90));
                    pose.pushPose();
                    pose.scale(.16f*fade, .014f, 1);
                    EnergyGeometry.texturedQuad(v, pose.last().pose(), 1, fade, 1,.81f,.53f);
                    pose.popPose();
                }
            }
        } finally {
            pose.popPose();
            buffers.endBatch(type);
        }
    }

    private static void patch(VertexConsumer v, PoseStack pose, float x, float y, float w, float h, float alpha) {
        pose.pushPose();
        pose.translate(x,y,0);
        pose.scale(w,h,1);
        EnergyGeometry.texturedQuad(v, pose.last().pose(), 1, alpha,.055f,.04f,.085f);
        pose.popPose();
    }
}
