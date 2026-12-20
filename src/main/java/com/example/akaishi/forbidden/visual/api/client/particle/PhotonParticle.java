package com.example.akaishi.forbidden.visual.api.client.particle;

import com.example.akaishi.forbidden.visual.api.particle.PhotonOptions;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.util.Mth;

/**
 * Short-lived highlight layer that adds edge sparks to a main effect; it never carries the main shape.
 * Register with {@code event.registerSpriteSet(type, PhotonParticle.Provider::new)}.
 */
public final class PhotonParticle extends TextureSheetParticle implements ParticleGraphBatch.Emitter {
    private PhotonParticle(ClientLevel level, double x, double y, double z,
                           double vx, double vy, double vz, TextureAtlasSprite sprite, PhotonOptions options) {
        super(level, x, y, z);
        this.xd = vx * options.speedMul();
        this.yd = vy * options.speedMul();
        this.zd = vz * options.speedMul();
        this.lifetime = 6 + this.random.nextInt(3);
        this.quadSize = Math.max(0.025f, 0.045f * options.sizeMul());
        this.roll = (this.random.nextFloat() - 0.5f) * 3.14f;
        int rgb = options.rgb();
        this.setColor((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
        this.setSprite(sprite);
        this.hasPhysics = false;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    public void render(com.mojang.blaze3d.vertex.VertexConsumer consumer, net.minecraft.client.Camera camera,
                       float partialTick) {
        ParticleGraphBatch.enqueue(this);
    }

    @Override
    public void emit(GeometryPass.Writer out, Matrix4f viewPose, net.minecraft.client.Camera camera,
                     float partialTick) {
        float half = this.getQuadSize(partialTick) * 0.5f;
        Vector3f center = new Vector3f((float) (net.minecraft.util.Mth.lerp(partialTick, this.xo, this.x) - camera.getPosition().x),
                (float) (net.minecraft.util.Mth.lerp(partialTick, this.yo, this.y) - camera.getPosition().y),
                (float) (net.minecraft.util.Mth.lerp(partialTick, this.zo, this.z) - camera.getPosition().z));
        Quaternionf rotation = new Quaternionf(camera.rotation());
        Vector3f[] corners = {new Vector3f(-half, -half, 0), new Vector3f(-half, half, 0),
                new Vector3f(half, half, 0), new Vector3f(half, -half, 0)};
        float spin = Mth.lerp(partialTick, this.oRoll, this.roll);
        if (spin != 0f) for (Vector3f corner : corners) corner.rotateZ(spin);
        for (Vector3f corner : corners) corner.rotate(rotation).add(center);
        float u0 = this.getU0(), u1 = this.getU1(), v0 = this.getV0(), v1 = this.getV1();
        out.vertex(viewPose, corners[0].x, corners[0].y, corners[0].z, u0, v1, rCol, gCol, bCol, alpha);
        out.vertex(viewPose, corners[1].x, corners[1].y, corners[1].z, u0, v0, rCol, gCol, bCol, alpha);
        out.vertex(viewPose, corners[2].x, corners[2].y, corners[2].z, u1, v0, rCol, gCol, bCol, alpha);
        out.vertex(viewPose, corners[3].x, corners[3].y, corners[3].z, u1, v1, rCol, gCol, bCol, alpha);
    }

    @Override
    public int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public void tick() {
        super.tick();
        float progress = (float) this.age / Math.max(1, this.lifetime);
        this.alpha = progress < 0.25f ? progress * 4f : 1f - (progress - 0.25f) / 0.75f;
        this.quadSize *= 0.985f;
    }

    public static final class Provider implements ParticleProvider<PhotonOptions> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(PhotonOptions options, ClientLevel level,
                                       double x, double y, double z, double vx, double vy, double vz) {
            return new PhotonParticle(level, x, y, z, vx, vy, vz, this.sprites.get(level.random), options);
        }
    }
}
