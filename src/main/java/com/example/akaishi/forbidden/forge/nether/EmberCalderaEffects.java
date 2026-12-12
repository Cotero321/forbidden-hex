package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.nether.survival.UpperFluidContent;
import com.example.akaishi.forbidden.ore.ForbiddenOres;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import com.example.akaishi.forbidden.nether.survival.UpperWeather;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ssakuracotero.umbralib.api.client.ClientVisualBudget;
import com.ssakuracotero.umbralib.api.client.geometry.EnergyGeometry;
import com.ssakuracotero.umbralib.api.client.render.VisualMaterials;
import com.ssakuracotero.umbralib.api.client.render.VisualRenderTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.lang.ref.WeakReference;
import java.util.ArrayList;

/** World-space weather geometry, submitted through the same post-composite pass as rain. */
final class EmberCalderaEffects {
    private static final String CHANNEL = "forbidden_hex:ember_fallout";
    private static final RandomSource RNG = RandomSource.create();
    private static final ArrayList<Fleck> FALLING = new ArrayList<>();
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);
    private enum Kind { ASH, DUST, SILT, HEAT, CRYSTAL }
    private record Fleck(Vec3 start, Vec3 velocity, long born, float size, Kind kind, BlockPos anchor) {
        Vec3 position(double age) {
            double sway = kind == Kind.HEAT ? Math.sin(age*.23+start.z)*.13 : 0;
            return start.add(velocity.scale(age)).add(sway, kind == Kind.DUST ? -.004*age*age : 0, 0);
        }
    }

    private EmberCalderaEffects() {}

    private static float intensity(int ticks) {
        return Mth.clamp((1800-ticks)/400f, 0, 1) * Mth.clamp(ticks/80f, 0, 1);
    }

    static void tick(Minecraft mc) {
        var level = mc.level;
        if (world.get() != level || (!FALLING.isEmpty() && (level == null || mc.player == null))) {
            FALLING.clear();
            ClientVisualBudget.reportActive(CHANNEL, 0);
            world = new WeakReference<>(level);
        }
        if (level == null || level.dimension() != EmberGate.EMBER || mc.player == null) return;
        long now = level.getGameTime();
        Vec3 eye = mc.player.getEyePosition();
        int ash = UpperWeatherClient.remaining(level, "ASHFALL");
        int quake = UpperWeatherClient.remaining(level, "TREMOR");
        float hush = intensity(UpperWeatherClient.remaining(level, "STILLNESS"));
        FALLING.removeIf(f -> {
            long age = now-f.born;
            if (age < 0 || age >= 55 || (f.kind == Kind.ASH && ash == 0)) return true;
            Vec3 at = f.position(age);
            BlockPos p = BlockPos.containing(at);
            if (eye.distanceToSqr(at) > 24*24 || !level.hasChunkAt(p)) return true;
            if (f.kind == Kind.SILT) return !UpperFluidContent.isSinkingWater(level.getFluidState(p));
            if (f.anchor != null && (!level.hasChunkAt(f.anchor) || (f.kind == Kind.HEAT
                    ? !level.getFluidState(f.anchor).is(FluidTags.LAVA) : !crystal(level, f.anchor)))) return true;
            return !level.isEmptyBlock(p);
        });
        ClientVisualBudget.reportActive(CHANNEL, FALLING.size());
        if (FALLING.size() >= 96) return;
        float detail = ClientVisualBudget.detailScale(level, eye);
        if (detail <= 0) return;
        sampleSurfaces(level, eye, now, detail);
        if (hush >= 1) return;
        boolean outside = UpperWeather.exposed(level, BlockPos.containing(eye));
        if (outside && ash == 0 || !outside && eye.y >= 0) return;
        int attempts = outside ? 4 : quake > 0 ? 2 : 1;
        float chance = outside ? .17f + .62f*intensity(ash) :
                quake > 0 ? .15f + .6f*intensity(quake) : .045f;
        for (int i = 0; i < attempts && FALLING.size() < 96; i++) {
            if (RNG.nextFloat() > chance*detail*(1-hush)) continue;
            double x = eye.x + RNG.nextDouble()*18-9, z = eye.z + RNG.nextDouble()*18-9;
            BlockPos p = BlockPos.containing(x, eye.y + (outside ? 4 + RNG.nextInt(5) : 1), z);
            if (!level.hasChunkAt(p) || !level.isEmptyBlock(p)) continue;
            if (outside) {
                if (!UpperWeather.exposed(level, p)) continue;
            } else {
                // A bounded upward probe finds the actual ceiling, even in tall caverns.
                int limit = p.getY() + 20;
                while (p.getY() < limit && level.isEmptyBlock(p.above())) p = p.above();
                if (!level.getBlockState(p.above()).isSolidRender(level, p.above())) continue;
            }
            if (!ClientVisualBudget.admitEffect(CHANNEL)) break;
            var velocity = outside ? new Vec3(.11 + RNG.nextDouble()*.1, -.15 - RNG.nextDouble()*.09, .035)
                    : new Vec3((RNG.nextDouble()-.5)*.04, -.04, (RNG.nextDouble()-.5)*.04);
            FALLING.add(new Fleck(new Vec3(x,p.getY()+.9,z), velocity, now, .025f + RNG.nextFloat()*.045f,
                    outside ? Kind.ASH : Kind.DUST, null));
        }
    }

    private static boolean crystal(ClientLevel level, BlockPos p) {
        var state = level.getBlockState(p);
        return state.is(ForbiddenOres.DEEPSLATE_MAGIC_STONE_ORE.get()) || state.is(Blocks.AMETHYST_CLUSTER);
    }

    private static void sampleSurfaces(ClientLevel level, Vec3 eye, long now, float detail) {
        boolean submerged = UpperFluidContent.isSinkingWater(level.getFluidState(BlockPos.containing(eye)));
        int emitted = 0;
        for (int i = 0; i < (int)(detail*16) && FALLING.size() < 96 && emitted < 2; i++) {
            Vec3 point = eye.add(RNG.nextDouble()*10-5, RNG.nextDouble()*8-5, RNG.nextDouble()*10-5);
            BlockPos p = BlockPos.containing(point);
            if (!level.hasChunkAt(p)) continue;
            var fluid = level.getFluidState(p);
            Fleck f;
            if (UpperFluidContent.isSinkingWater(fluid)) {
                f = new Fleck(point, new Vec3(.006,.009,-.003), now, .022f, Kind.SILT, null);
            } else if (submerged) continue;
            else if (fluid.is(FluidTags.LAVA) && level.isEmptyBlock(p.above())) {
                f = new Fleck(new Vec3(point.x,p.getY()+1.04,point.z), new Vec3(0,.034,0), now, .29f, Kind.HEAT, p);
            } else if (crystal(level,p)) {
                var face = Direction.getNearest(eye.x-p.getX()-.5,eye.y-p.getY()-.5,eye.z-p.getZ()-.5);
                var air = p.relative(face);
                if (!level.hasChunkAt(air) || !level.isEmptyBlock(air)) continue;
                f = new Fleck(Vec3.atCenterOf(p).relative(face,.54), Vec3.ZERO, now, .085f, Kind.CRYSTAL, p);
            } else continue;
            if (!ClientVisualBudget.admitEffect(CHANNEL)) break;
            FALLING.add(f);
            emitted++;
        }
    }

    static void draw(ClientLevel level, PoseStack pose, Vec3 eye, float partial,
                     MultiBufferSource.BufferSource buffers, BlockPos[] vents) {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        if (world.get() != level || (vents.length == 0 && FALLING.isEmpty())) return;
        boolean submerged = UpperFluidContent.isSinkingWater(level.getFluidState(BlockPos.containing(eye)));
        if (camera.getEntity() instanceof net.minecraft.world.entity.LivingEntity living
                && (living.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)
                || living.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS))) return;
        if (!submerged && NetherSkyRenderer.obscured(camera)) return;
        var type = VisualRenderTypes.material(VisualMaterials.EMISSIVE, EnergyGeometry.WHITE);
        var out = buffers.getBuffer(type);
        try {
            int ticks = UpperWeatherClient.remaining(level, "ERUPTION");
            float pressure = intensity(ticks);
            float burst = pressure * Mth.clamp((1400-ticks)/40f, 0, 1);
            for (var vent : vents) {
                if (submerged) break;
                if (!level.hasChunkAt(vent) || !level.getFluidState(vent).is(FluidTags.LAVA)
                        || !UpperWeather.exposed(level, vent.above())) continue;
                Vec3 center = Vec3.atCenterOf(vent);
                float detail = ClientVisualBudget.detailScale(level, center);
                if (detail <= 0) continue;
                double time = ((level.getGameTime() + (vent.asLong() & 4095)) % 72000 + partial) / 20.0;
                plume(out, pose, center.subtract(eye), time, detail, pressure, burst);
            }
            for (var f : FALLING) {
                if (submerged && f.kind != Kind.SILT) continue;
                double age = level.getGameTime()-f.born+partial;
                Vec3 p = f.position(age).subtract(eye);
                float fade = (float)Mth.clamp(Math.min(age/5, (55-age)/10), 0, 1);
                var m = new Matrix4f(pose.last().pose()).translate((float)p.x,(float)p.y,(float)p.z)
                        .rotate(camera.rotation()).rotateZ((float)age*.12f);
                switch (f.kind) {
                    case HEAT -> EnergyGeometry.disc(out, m.rotateZ((float)-age*.12f).scale(1,.22f,1),
                            f.size, 8, fade*.15f, 0, 1,.65f,.32f);
                    case SILT -> EnergyGeometry.texturedQuad(out,m,f.size,fade*.52f,.52f,.87f,.79f);
                    case CRYSTAL -> {
                        float moon = UpperWeatherClient.redMoon(level);
                        float glow = fade*(.5f+.5f*Mth.sin((float)age*.17f));
                        EnergyGeometry.disc(out,m,f.size*(1+moon),6,glow,0,.65f+.35f*moon,.72f-.53f*moon,1-.73f*moon);
                    }
                    default -> EnergyGeometry.texturedQuad(out, m, f.size, fade*.75f, f.kind == Kind.ASH ? .61f : .49f, .435f, .39f);
                }
            }
        } finally {
            buffers.endBatch(type);
        }
    }

    private static void plume(VertexConsumer out, PoseStack pose, Vec3 center, double time,
                              float detail, float pressure, float burst) {
        var facing = Minecraft.getInstance().gameRenderer.getMainCamera().rotation();
        int layers = detail < .8f ? 12 : 20;
        float height = 59 + 24*pressure + 32*burst;
        double phase = time*layers/12;
        for (int i = layers-1; i >= 0; i--) {
            double id = i-Math.floor(phase);
            float t = (float)((id+phase)/layers);
            float band = (float)Math.sin(id*2.4);
            float radius = (4.8f + 9*t) * (1 + .35f*pressure);
            float x = (float)center.x + t*t*(21 + 12*burst) + band*radius*.42f;
            float y = (float)center.y + t*height;
            float z = (float)center.z + t*7 + radius*.29f*(float)Math.cos(id*2.4);
            float fade = Math.min(1,t*12)*Math.min(1,(1-t)*4);
            float heat = Math.max(0, 1-t*3)*(.18f+.54f*pressure);
            float shade = .21f + .055f*band + t*.11f;
            var m = new Matrix4f(pose.last().pose()).translate(x,y,z).rotate(facing).rotateZ(band);
            EnergyGeometry.disc(out, m, radius, 8, fade*(.56f+.21f*pressure), fade*.035f,
                    shade + heat, shade*.84f + heat*.21f, shade*.88f);
        }
        if (burst <= 0) return;
        int sparks = detail < .8f ? 12 : 28;
        for (int i = 0; i < sparks; i++) {
            float t = (float)((time/3 + i*.618) % 1);
            float angle = i*2.4f;
            float spread = t*(12 + (i%6)*3);
            float x = (float)center.x + Mth.cos(angle)*spread;
            float y = (float)center.y + 4*t*(1-t)*(27 + i%7*4);
            float z = (float)center.z + Mth.sin(angle)*spread;
            var m = new Matrix4f(pose.last().pose()).translate(x,y,z).rotate(facing).rotateZ(angle);
            EnergyGeometry.texturedQuad(out,m,.23f + (i%4)*.11f,burst*Math.min(1,(1-t)*5),1,.62f-.4f*t,.08f);
        }
    }
}
