package com.example.akaishi.forbidden.visual.api.client.particle;

import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualCulling;
import com.example.akaishi.forbidden.visual.api.particle.GlowMoteOptions;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * Additive glow mote (client). Drawn only through the Forbidden Hex geometry stream with {@code SRC_ALPHA, ONE}
 * blending, so it only ever brightens what is behind it. Depth writes are off, so overlapping motes add up instead
 * of cutting each other. It has no vanilla particle-render path.
 *
 * <p>Brightness is carried by the colour, not the alpha: additive output is {@code rgb * alpha}, so fading the
 * colour keeps the sprite's stepped alpha (pixel-cluster edges) intact and avoids the shader's alpha discard popping
 * the mote out early. Fade: quick linear rise over the first 15% of the life, then {@code (1-p)^1.6} ease-out;
 * {@link GlowMoteOptions#TWINKLE} multiplies a flicker. Size shrinks to 55% unless {@link GlowMoteOptions#NO_SHRINK}.
 *
 * <p>Register with {@code event.registerSpriteSet(type, sprites -> new GlowMoteParticle.Provider(sprites, count))},
 * where {@code count} is the number of textures in the particle definition JSON.
 */
public final class GlowMoteParticle extends TextureSheetParticle implements ParticleGraphBatch.Emitter {
    private static final float FADE_IN = 0.15f;
    private static final float FADE_OUT_POWER = 1.6f;
    private static final float SHRINK_TO = 0.55f;
    /** Vanilla {@code Particle#tick} applies {@code 0.04 * gravity} per tick. */
    private static final float VANILLA_GRAVITY_SCALE = 0.04f;

    private final float baseSize;
    private final float baseR;
    private final float baseG;
    private final float baseB;
    private final float phase;
    private final boolean twinkle;
    private final boolean shrink;

    private GlowMoteParticle(ClientLevel level, double x, double y, double z,
                             double vx, double vy, double vz, TextureAtlasSprite sprite, GlowMoteOptions options) {
        super(level, x, y, z);
        this.xd = vx;
        this.yd = vy;
        this.zd = vz;
        this.lifetime = options.life();
        this.baseSize = options.size();
        this.quadSize = this.baseSize;
        this.friction = options.drag();
        this.gravity = options.gravity() / VANILLA_GRAVITY_SCALE;
        this.hasPhysics = false;
        this.roll = 0f;
        this.oRoll = 0f;
        int rgb = options.rgb();
        this.baseR = (rgb >> 16 & 255) / 255f;
        this.baseG = (rgb >> 8 & 255) / 255f;
        this.baseB = (rgb & 255) / 255f;
        this.phase = this.random.nextFloat() * Mth.TWO_PI;
        this.twinkle = options.has(GlowMoteOptions.TWINKLE);
        this.shrink = !options.has(GlowMoteOptions.NO_SHRINK);
        this.alpha = 1f;
        this.setSprite(sprite);
        this.applyIntensity(0f);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.CUSTOM;
    }

    @Override
    public void render(com.mojang.blaze3d.vertex.VertexConsumer consumer, Camera camera, float partialTick) {
        // ParticleRenderType.CUSTOM leaves BufferBuilder unstarted; route network/engine motes into additive graph batch.
        ParticleGraphBatch.enqueueAdditive(this);
    }

    @Override
    public int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public float getQuadSize(float partialTick) {
        if (!this.shrink) return this.baseSize;
        float p = Mth.clamp((this.age + partialTick) / Math.max(1, this.lifetime), 0f, 1f);
        return this.baseSize * (1f - (1f - SHRINK_TO) * p);
    }

    /** Emits the same camera-facing atlas quad into the Forbidden Hex geometry stream. */
    @Override
    public void emit(GeometryPass.Writer out, Matrix4f viewPose, Camera camera, float partialTick) {
        ParticleGraphBatch.EyeBasis basis = new ParticleGraphBatch.EyeBasis();
        basis.setup(viewPose, camera, null);
        emitEyeBillboard(out, basis, partialTick);
    }

    @Override
    public void emitEyeBillboard(GeometryPass.Writer out, ParticleGraphBatch.EyeBasis basis, float partialTick) {
        float half = this.getQuadSize(partialTick) * 0.5f;
        double wx = Mth.lerp(partialTick, this.xo, this.x);
        double wy = Mth.lerp(partialTick, this.yo, this.y);
        double wz = Mth.lerp(partialTick, this.zo, this.z);
        if (!VisualCulling.isSphereVisible(basis.frustum(), wx, wy, wz, half * 1.5, 0.25)) {
            return;
        }
        this.applyIntensity(partialTick);
        basis.writeQuad(out, wx, wy, wz, half, half, 0f,
                this.getU0(), this.getV0(), this.getU1(), this.getV1(),
                rCol, gCol, bCol, alpha);
    }

    private void applyIntensity(float partialTick) {
        float t = this.age + partialTick;
        float p = Mth.clamp(t / Math.max(1, this.lifetime), 0f, 1f);
        float k = p < FADE_IN
                ? Math.max(0.2f, p / FADE_IN)
                : (float) Math.pow((1f - p) / (1f - FADE_IN), FADE_OUT_POWER);
        if (this.twinkle) {
            k *= 0.75f + 0.25f * Mth.sin(t * 2.1f + this.phase);
        }
        this.rCol = this.baseR * k;
        this.gCol = this.baseG * k;
        this.bCol = this.baseB * k;
    }

    public static final class Provider implements ParticleProvider<GlowMoteOptions> {
        /**
         * {@link SpriteSet} has no indexed lookup in 1.20.1; {@code get(age, lifetime)} maps to
         * {@code age * (size - 1) / lifetime}, so {@code get(i, count - 1)} is sprite {@code i}.
         */
        private final SpriteSet sprites;
        private final int spriteCount;

        public Provider(SpriteSet sprites, int spriteCount) {
            this.sprites = sprites;
            this.spriteCount = Math.max(1, spriteCount);
        }

        @Override
        public Particle createParticle(GlowMoteOptions options, ClientLevel level,
                                       double x, double y, double z, double vx, double vy, double vz) {
            int variant = Math.floorMod(options.variant(), this.spriteCount);
            TextureAtlasSprite sprite = this.sprites.get(variant, Math.max(1, this.spriteCount - 1));
            return new GlowMoteParticle(level, x, y, z, vx, vy, vz, sprite, options);
        }
    }
}
