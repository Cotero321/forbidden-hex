package com.example.akaishi.forbidden.visual.api.client.particle;

import com.example.akaishi.forbidden.visual.api.particle.PhotonOptions;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualCulling;
import com.example.akaishi.forbidden.visual.internal.client.InstancedQuadStream;
import org.joml.Matrix4f;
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
        float spin = Mth.lerp(partialTick, this.oRoll, this.roll);
        basis.writeQuad(out, wx, wy, wz, half, half, spin,
                this.getU0(), this.getV0(), this.getU1(), this.getV1(),
                rCol, gCol, bCol, alpha);
    }

    @Override
    public void emitBillboard(GeometryPass.Writer out, Matrix4f viewPose, net.minecraft.client.Camera camera,
                              Frustum frustum, Vector3f camRight, Vector3f camUp,
                              float[] corners12, float partialTick) {
        float half = this.getQuadSize(partialTick) * 0.5f;
        double wx = Mth.lerp(partialTick, this.xo, this.x);
        double wy = Mth.lerp(partialTick, this.yo, this.y);
        double wz = Mth.lerp(partialTick, this.zo, this.z);
        if (!VisualCulling.isSphereVisible(frustum, wx, wy, wz, half * 1.5, 0.25)) {
            return;
        }
        var camPos = camera.getPosition();
        float cx = (float) (wx - camPos.x);
        float cy = (float) (wy - camPos.y);
        float cz = (float) (wz - camPos.z);
        float spin = Mth.lerp(partialTick, this.oRoll, this.roll);
        InstancedQuadStream.expandBillboardCorners(camRight, camUp, cx, cy, cz, half, half, spin, corners12);
        float u0 = this.getU0(), u1 = this.getU1(), v0 = this.getV0(), v1 = this.getV1();
        out.vertex(viewPose, corners12[0], corners12[1], corners12[2], u0, v1, rCol, gCol, bCol, alpha);
        out.vertex(viewPose, corners12[3], corners12[4], corners12[5], u0, v0, rCol, gCol, bCol, alpha);
        out.vertex(viewPose, corners12[6], corners12[7], corners12[8], u1, v0, rCol, gCol, bCol, alpha);
        out.vertex(viewPose, corners12[9], corners12[10], corners12[11], u1, v1, rCol, gCol, bCol, alpha);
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
