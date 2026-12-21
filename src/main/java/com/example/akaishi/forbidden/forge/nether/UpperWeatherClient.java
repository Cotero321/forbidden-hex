package com.example.akaishi.forbidden.forge.nether;

import com.example.akaishi.forbidden.AkaishiForbiddenMod;
import com.example.akaishi.forbidden.ember.EmberGate;
import com.example.akaishi.forbidden.nether.survival.UpperWeather;
import com.example.akaishi.forbidden.nether.survival.UpperWeather.Phase;
import com.mojang.blaze3d.vertex.PoseStack;
import com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipeline;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import dev.architectury.networking.NetworkManager;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import java.lang.ref.WeakReference;

public final class UpperWeatherClient {
    private static WeakReference<ClientLevel> received = new WeakReference<>(null);
    private static Phase phase = Phase.CLEAR;
    private static String disturbance = "";
    private static int seconds;
    private static long synchronizedAt;
    private static float previousWetness;
    private static long wetnessChangedAt;
    private static BlockPos[] vents = new BlockPos[0];
    private static final ResourceLocation PIPELINE_ID = new ResourceLocation(AkaishiForbiddenMod.MOD_ID, "upper_weather");

    private UpperWeatherClient() {}

    public static void register() {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, UpperWeather.CHANNEL, (buf, context) -> {
            Phase next = buf.readEnum(Phase.class);
            var dimension = buf.readResourceLocation();
            String event = buf.isReadable() ? buf.readUtf(32) : "";
            int remaining = buf.isReadable() ? buf.readUnsignedByte() : 0;
            int count = buf.isReadable() ? buf.readUnsignedByte() : 0;
            if (count > 4 || buf.readableBytes() < count * Long.BYTES) return;
            BlockPos[] locations = new BlockPos[count];
            for (int i = 0; i < count; i++) locations[i] = buf.readBlockPos();
            context.queue(() -> {
                var level = Minecraft.getInstance().level;
                if (level != null && level.dimension().location().equals(dimension)) {
                    if (level.dimension() == EmberGate.EMBER && (received.get() != level || next != phase)) {
                        previousWetness = emberWetness(level);
                        wetnessChangedAt = level.getGameTime();
                    }
                    received = new WeakReference<>(level);
                    phase = next;
                    disturbance = event;
                    seconds = remaining;
                    synchronizedAt = level.getGameTime();
                    vents = locations;
                }
            });
        });
        MinecraftForge.EVENT_BUS.addListener(UpperWeatherClient::tick);
        VisualPipeline.registerWorldGraphPass(PIPELINE_ID,
                () -> {
                    var minecraft = Minecraft.getInstance();
                    var level = minecraft.level;
                    return level != null && (level.dimension() == EmberGate.EMBER || wet(level,
                            minecraft.gameRenderer.getMainCamera().getPosition()));
                }, UpperWeatherClient::draw);
    }

    static int remaining(ClientLevel level, String event) {
        if (received.get() != level || !event.equals(disturbance)) return 0;
        long elapsed = Math.max(0, level.getGameTime() - synchronizedAt);
        return (int)Math.max(0, seconds * 20L - elapsed);
    }

    static float redMoon(ClientLevel level) {
        int ticks = remaining(level, "RED_MOON");
        return Mth.clamp((1800 - ticks) / 400f, 0, 1) * Math.min(1, ticks / 80f);
    }

    static float emberAshfall(ClientLevel level) {
        int ticks = remaining(level, "ASHFALL");
        float rise = Mth.clamp((1800 - ticks) / 400f, 0, 1);
        return rise * Mth.clamp(ticks / 100f, 0, 1);
    }

    static boolean emberSkyExposed(ClientLevel level, Vec3 eye) {
        var column = BlockPos.containing(eye);
        if (column.getY() >= level.getMaxBuildHeight()) return level.hasChunkAt(column);
        return UpperWeather.exposed(level, column);
    }

    static boolean wet(ClientLevel level, Vec3 eye) {
        return received.get() == level && (phase == Phase.RAIN || phase == Phase.STORM)
                && (level.dimension() != EmberGate.EMBER || emberSkyExposed(level, eye));
    }

    /** Visual blend for the exposed Ember sky. Repeated forecast packets do not restart the transition. */
    static float emberWetness(ClientLevel level) {
        if (received.get() != level) return 0;
        float target = switch (phase) {
            case STORM -> 1f;
            case RAIN -> .55f;
            default -> 0f;
        };
        float elapsed = Mth.clamp((level.getGameTime() - wetnessChangedAt) / 36f, 0, 1);
        return Mth.lerp(elapsed, previousWetness, target);
    }

    private static void draw(VisualPipelineFrame frame,
                             VisualRenderGraph.PassContext<VisualPipelineFrame> pass) {
        ClientLevel level = frame.level();
        PoseStack pose = frame.poseStack();
        Camera camera = frame.camera();
        float partial = frame.partialTick();
        var eye = camera.getPosition();
        GeometryPass.tryEffect(pass, VisualMaterials.EMISSIVE, EnergyGeometry.WHITE,
                java.util.Map.of(), false, out -> emitWorldEffects(level, pose, camera, eye, partial, out));
    }

    private static void emitWorldEffects(ClientLevel level, PoseStack pose, Camera camera, Vec3 eye,
                                         float partial, EnergyGeometry.Sink out) {
        EmberMirages.draw(level, pose, eye, partial, out);
        if (level.dimension() == EmberGate.EMBER && received.get() == level
                && level.getGameTime() - synchronizedAt < 100)
            EmberCalderaEffects.draw(level, pose, camera, partial, out, vents);
        if (!wet(level, eye)) return;
        boolean ember = level.dimension() == EmberGate.EMBER;
        if (!ember && (eye.y < 128 || NetherAtmosphere.sample(level, eye).upperStrength() < 0.01f)) return;
        if (ember && NetherSkyRenderer.obscured(camera)) return;
        rain(level, pose, eye, partial, ember, out);
    }

    private static void rain(ClientLevel level, PoseStack pose, Vec3 eye, float partial, boolean ember,
                             EnergyGeometry.Sink vertices) {
        var matrix = pose.last().pose();
        int cx = Mth.floor(eye.x), cz = Mth.floor(eye.z), cy = Mth.floor(eye.y);
        boolean hollows = !ember && region(level, BlockPos.containing(eye)) == NetherAtmosphere.Region.SOULLIGHT_HOLLOWS;
        int radius = Minecraft.getInstance().options.getEffectiveRenderDistance() < 6 ? 7 : 11;
        double time = (level.getGameTime() % 64000L) + partial;
        boolean storm = phase == Phase.STORM;
        int spacing = ember && !storm ? 6 : 5;
        int base = Math.floorDiv(cy - radius, spacing) * spacing;
        for (int x = cx - radius; x <= cx + radius; x++) for (int z = cz - radius; z <= cz + radius; z++) {
            int seed = (int) Mth.getSeed(x, 0, z);
            if (ember ? (seed & 7) >= (storm ? 5 : 3) : !hollows && (seed & 3) == 0) continue;
            double jitterX = ((seed >>> 4) & 255) / 256.0;
            double jitterZ = ((seed >>> 12) & 255) / 256.0;
            // Keep the slanted rain inside the column whose heightmap clips the streak.
            double dx = x + (ember ? .18 + jitterX * .64 : jitterX) - eye.x;
            double dz = z + (ember ? .18 + jitterZ * .64 : jitterZ) - eye.z;
            double distance = Math.sqrt(dx * dx + dz * dz);
            if (distance >= radius || distance < 1.35 || !level.hasChunk(x >> 4, z >> 4)) continue;
            int floor = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            if (!ember) floor = Math.max(128, floor);
            double fall = ember ? (storm ? .92 : .68) / spacing : .13125;
            double t = (seed >>> 20) / 4096.0 - time * fall;
            double offset = (t - Math.floor(t)) * spacing;
            for (double y = base + offset; y <= cy + radius; y += spacing) {
                if (y < floor || y < cy - radius) continue;
                float halfLength = (float) Math.min(ember ? (storm ? .36 : .25) : .32, (y - floor) / 2);
                float near = (float) Mth.clamp((distance - 1.35) / 2.4, 0, 1);
                float width = (ember ? .012f : .013f) * near;
                float alpha = (float)(near * (1 - distance / radius)
                        * (ember ? (storm ? .48 : .33) : (storm ? .72 : .52)));
                if (ember) alpha *= (float) Mth.clamp((radius - Math.abs(y - eye.y)) / 3, 0, 1);
                streak(vertices, matrix, (float)dx, (float)(y - eye.y - halfLength), (float)dz,
                        ember ? -halfLength * (storm ? .28f : .13f) : .015f, halfLength, 0,
                        (float)(dz / distance * width), 0, (float)(-dx / distance * width), alpha,
                        ember ? .64f : .53f, ember ? .67f : .70f, ember ? .70f : .72f);
            }
        }
        if (storm && !ember) {
            var flash = flash(level, eye);
            int age = (int)Math.floorMod(level.getGameTime(), 223L);
            if (age <= 4 && flash.distanceTo(eye) < 240) {
                var p = flash.subtract(eye);
                for (int i = 0; i < 5; i++) {
                    float dy = i % 2 == 0 ? 1.5f : -1.5f;
                    streak(vertices, matrix, (float)p.x + i * 6, (float)p.y,
                            (float)p.z, 3, dy, 0, 0, 0.15f, 0, (5 - age) / 6f, .75f, .85f, .9f);
                }
            }
        }
    }

    private static void streak(EnergyGeometry.Sink v, org.joml.Matrix4f m,
            float x, float y, float z, float dx, float dy, float dz, float sx, float sy, float sz,
            float alpha, float r, float g, float b) {
        EnergyGeometry.vertex(v, m, x-dx-sx, y-dy-sy, z-dz-sz, 0, 0, r,g,b,alpha);
        EnergyGeometry.vertex(v, m, x-dx+sx, y-dy+sy, z-dz+sz, 0, 1, r,g,b,alpha);
        EnergyGeometry.vertex(v, m, x+dx+sx, y+dy+sy, z+dz+sz, 1, 1, r,g,b,alpha);
        EnergyGeometry.vertex(v, m, x+dx-sx, y+dy-sy, z+dz-sz, 1, 0, r,g,b,alpha);
    }

    static Vec3 litCloud(ClientLevel level, Vec3 eye) {
        return level.dimension() != EmberGate.EMBER && phase == Phase.STORM && wet(level, eye) && level.getGameTime() % 223 < 5
                ? flash(level, eye) : null;
    }

    private static Vec3 flash(ClientLevel level, Vec3 eye) {
        long beat = level.getGameTime() / 223;
        int cellX = Math.floorDiv(Mth.floor(eye.x), 192), cellZ = Math.floorDiv(Mth.floor(eye.z), 192);
        long seed = Mth.getSeed(cellX, (int)beat, cellZ);
        return new Vec3(cellX * 192 + 22 + (seed & 127), NetherAshClouds.BASE_Y - 2, cellZ * 192 + 22 + ((seed >>> 9) & 127));
    }

    private static NetherAtmosphere.Region region(ClientLevel level, BlockPos pos) {
        return level.getBiome(pos).unwrapKey().map(key -> NetherAtmosphere.region(key.location())).orElse(null);
    }

    private static void tick(TickEvent.ClientTickEvent event) {
        var mc = Minecraft.getInstance();
        if (event.phase == TickEvent.Phase.END) EmberMirages.tick(mc);
        if (event.phase == TickEvent.Phase.END && !mc.isPaused()) {
            EmberCalderaEffects.tick(mc);
            EmberAmbience.tick(mc);
        }
        var level = mc.level;
        if (event.phase != TickEvent.Phase.END || mc.isPaused() || level == null || received.get() != level
                || mc.player == null || phase == Phase.CLEAR) return;
        boolean ember = level.dimension() == EmberGate.EMBER;
        var camera = mc.gameRenderer.getMainCamera();
        if (ember && (!camera.isInitialized() || NetherSkyRenderer.obscured(camera))) return;
        var eye = ember ? camera.getPosition() : mc.player.getEyePosition();
        var pos = BlockPos.containing(eye);
        if (ember ? !emberSkyExposed(level, eye) : mc.player.getY() < 128 || region(level, pos) == null) return;
        long tick = level.getGameTime();
        if (!ember && phase == Phase.STORM && tick % 223 == 0) {
            var storm = flash(level, eye);
            level.playLocalSound(storm.x, storm.y, storm.z, SoundEvents.LIGHTNING_BOLT_THUNDER,
                    SoundSource.WEATHER, 9, 0.68f, true);
        }
        for (int i = 0; i < 5; i++) {
            int x = pos.getX() + level.random.nextInt(19) - 9;
            int z = pos.getZ() + level.random.nextInt(19) - 9;
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            var hit = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
            if ((!ember && hit.getY() < 128) || Math.abs(hit.getY() - pos.getY()) > 12) continue;
            var state = level.getBlockState(hit);
            double px = x + level.random.nextDouble(), pz = z + level.random.nextDouble();
            if (phase == Phase.WIND) {
                if (ember || region(level, hit) == NetherAtmosphere.Region.ASHEN_MEADOW)
                    level.addParticle(ParticleTypes.ASH, px, hit.getY() + 1.25, pz, .16, .01, .02);
            } else if (phase == Phase.DRIPPING) {
                if (state.is(BlockTags.LEAVES)) {
                    for (int depth = 0; depth < 6 && level.getBlockState(hit.below()).is(BlockTags.LEAVES); depth++)
                        hit = hit.below();
                }
                if ((state.is(BlockTags.LEAVES) || state.is(com.example.akaishi.forbidden.nether.survival.UpperWeatherContent.STONE_GUTTER.get()))
                        && level.isEmptyBlock(hit.below()))
                    level.addParticle(ParticleTypes.DRIPPING_WATER, px, hit.getY() - .05, pz, 0, 0, 0);
            } else {
                var fluid = state.getFluidState();
                double height = fluid.isEmpty() ? state.getShape(level, hit).max(net.minecraft.core.Direction.Axis.Y)
                        : fluid.getHeight(level, hit);
                if (!Double.isFinite(height)) continue;
                level.addParticle(fluid.is(FluidTags.LAVA) ? ParticleTypes.WHITE_ASH
                        : (fluid.isEmpty() ? ParticleTypes.RAIN : ParticleTypes.SPLASH),
                        px, hit.getY() + height + .04, pz, 0, .015, 0);
                if (i == 0 && tick % 24 == 0) {
                    boolean covered = !UpperWeather.exposed(level, pos);
                    com.example.akaishi.forbidden.forge.magic.sound.SpellSoundHandler.INSTANCE.playPlan(
                            com.example.akaishi.forbidden.sound.composer.WorldAndUiAudioComposer.weatherLocal(
                                    covered ? SoundEvents.WEATHER_RAIN_ABOVE : SoundEvents.WEATHER_RAIN,
                                    new Vec3(px, hit.getY() + 1, pz), covered ? .19f : .33f, .72f));
                }
            }
        }
    }
}
