package com.example.akaishi.forbidden.forge.client.visual;

import com.example.akaishi.AkaishiMod;
import com.example.akaishi.forbidden.forge.client.ForbiddenVisualConfig;
import com.example.akaishi.forbidden.forge.magic.visual.SpellVfx;
import com.example.akaishi.forbidden.visual.api.client.render.EnergyRenderTypes;
import com.example.akaishi.forbidden.visual.api.client.render.PostComposite;
import com.example.akaishi.forbidden.visual.api.client.render.PostCompositeLayer;
import com.example.akaishi.forbidden.mixin.visual.PostChainAccess;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import com.example.akaishi.forbidden.visual.api.client.post.ClientPostEffects;
import com.example.akaishi.forbidden.visual.api.client.ClientShaderCompatibility;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualBudget;
import com.example.akaishi.forbidden.visual.api.client.ClientVisualClock;
import com.example.akaishi.forbidden.visual.api.client.render.ClientVisualShaders;
import com.example.akaishi.forbidden.visual.api.client.render.VisualFxRenderer;
import com.example.akaishi.forbidden.visual.api.client.render.VisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.render.VisualRenderTypes;
import com.example.akaishi.forbidden.visual.internal.client.VisualPipelineShaders;
import com.example.akaishi.forbidden.visual.api.client.pipeline.GeometryPass;
import com.example.akaishi.forbidden.forge.client.visual.ForbiddenVisualMaterials;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualPipelineFrame;
import com.example.akaishi.forbidden.visual.api.client.pipeline.VisualRenderGraph;
import com.example.akaishi.forbidden.visual.internal.client.RenderGraphPassExecutor;
import java.util.Map;

/** Explicit development check: runClient -PvisualSmokeTest, without opening or modifying a world. */
@Mod.EventBusSubscriber(modid = AkaishiMod.MOD_ID, value = Dist.CLIENT)
public final class ClientVisualSmokeTest {
    private static int stage;
    private static int ticks;
    private static CompletableFuture<Void> reload;
    private static boolean reloadVerified;
    private static boolean customProgramsVerified;
    private static int effectStreamSignature = -1;
    private static CompletableFuture<Void> compositeCheck;

    private ClientVisualSmokeTest() { }

    static boolean readyForScene() {
        return !Boolean.getBoolean("forbidden_hex.visualSmokeTest") || reloadVerified;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (!Boolean.getBoolean("forbidden_hex.visualSmokeTest") || event.phase != TickEvent.Phase.END || stage == 2) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        boolean shaderCompatTest = Boolean.getBoolean("forbidden_hex.shaderCompatTest");
        boolean nodesOnly = shaderCompatTest && Boolean.getBoolean("forbidden_hex.spellNodeMaterialsOnly");
        if (++ticks > 2400) {
            throw new IllegalStateException("Visual smoke test timed out waiting for resource reload");
        }
        boolean worldScene = shaderCompatTest || ClientVisualSceneTest.enabled()
                || Boolean.getBoolean("forbidden_hex.circleSceneTest") || Boolean.getBoolean("forbidden_hex.sanitySceneTest");
        if (minecraft.getOverlay() != null || (worldScene && minecraft.level == null)
                || (shaderCompatTest && ClientShaderCompatibility.state() != com.example.akaishi.forbidden.visual.api.compat.ShaderCompatibility.State.ACTIVE)) {
            return;
        }
        try {
            if (stage == 0) {
                if (!nodesOnly) customProgramsVerified = verify(minecraft);
                if (shaderCompatTest) {
                    compositeCheck = new CompletableFuture<>();
                    PostComposite.register(new ResourceLocation(AkaishiMod.MOD_ID, "shader_smoke"), new PostCompositeLayer() {
                        @Override public void render(Frame frame) {
                            if (compositeCheck.isDone()) return;
                            try {
                                verifyCompositeMaterial(minecraft, nodesOnly);
                                compositeCheck.complete(null);
                            } catch (IOException | RuntimeException failure) {
                                compositeCheck.completeExceptionally(failure);
                            }
                        }
                    });
                }
                stage = 1;
            } else if (reload == null) {
                if (shaderCompatTest && !compositeCheck.isDone()) return;
                if (shaderCompatTest) compositeCheck.join();
                if (nodesOnly) {
                    stage = 2;
                    minecraft.stop();
                    return;
                }
                reload = minecraft.reloadResourcePacks();
            } else if (reload.isDone()) {
                reload.join();
                if (!reloadVerified) {
                    if (stage == 1) {
                        require(verify(minecraft) == customProgramsVerified, "Smoke validation changed branch across resource reload");
                        if (shaderCompatTest) compositeCheck = new CompletableFuture<>();
                        stage = 3;
                    }
                    if (shaderCompatTest && !compositeCheck.isDone()) return;
                    if (shaderCompatTest) compositeCheck.join();
                    reloadVerified = true;
                    LogUtils.getLogger().info("VISUAL_SMOKE_TEST PASSED: {}; budget and distance bounds; resource reload; shader_state={}",
                            customProgramsVerified ? "custom core shader, material batches, forced vanilla fallback and post programs"
                                    : "post-composite floating light compilation, link and material binding before and after reload",
                            ClientShaderCompatibility.state());
                }
                if (Boolean.getBoolean("forbidden_hex.circleSceneTest") || Boolean.getBoolean("forbidden_hex.sanitySceneTest")) {
                    stage = 2;
                } else if (!ClientVisualSceneTest.enabled() || ClientVisualSceneTest.finished()) {
                    stage = 2;
                    minecraft.stop();
                } else {
                    ClientVisualSceneTest.start();
                }
            }
        } catch (IOException | RuntimeException exception) {
            LogUtils.getLogger().error("VISUAL_SMOKE_TEST FAILED", exception);
            throw new IllegalStateException("Visual smoke test failed", exception);
        }
    }

    private static void verifyCompositeMaterial(Minecraft minecraft, boolean nodesOnly) throws IOException {
        require(PostComposite.inScope() && PostComposite.deferred(), "Floating light probe ran outside post-composite");
        var resources = minecraft.getResourceManager();
        var descriptor = ForbiddenVisualShaders.PURGE_SWEEP;
        try (var reader = resources.openAsReader(descriptor.withPath("shaders/core/" + descriptor.getPath() + ".json"))) {
            var json = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
            int program = GL20.glCreateProgram();
            try {
                attachProbeStage(minecraft, program, json.get("vertex").getAsString(), GL20.GL_VERTEX_SHADER, ".vsh");
                attachProbeStage(minecraft, program, json.get("fragment").getAsString(), GL20.GL_FRAGMENT_SHADER, ".fsh");
                GL20.glLinkProgram(program);
                require(GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) != 0, GL20.glGetProgramInfoLog(program));
            } finally {
                GL20.glDeleteProgram(program);
            }
        }
        require(ClientVisualShaders.available(descriptor), "Floating light shader unavailable after composite");
        if (nodesOnly) {
            checkNodeBinding(ForbiddenVisualMaterials.SPELL_NODE, SpellVfx.GLOW, 4f);
            checkNodeBinding(ForbiddenVisualMaterials.HEX_ORB_NODE, SpellVfx.COMET, 5f);
            checkNodeBinding(ForbiddenVisualMaterials.OFFERING_ORBIT, SpellVfx.RING, 6f);
            LogUtils.getLogger().info("POST_COMPOSITE_SPELL_NODES compiled, linked and bound modes 4, 5, 6; shader_state={}", ClientShaderCompatibility.state());
        } else {
            var shader = checkNodeBinding(ForbiddenVisualMaterials.FLOATING_LIGHT, SpellVfx.GLOW, 3f);
            LogUtils.getLogger().info("POST_COMPOSITE_FLOATING_LIGHT compiled, linked and bound program {}", shader.getId());
        }
    }

    private static ShaderInstance checkNodeBinding(ResourceLocation material, ResourceLocation texture, float mode) {
        require(GeometryPass.supportsMaterial(material), material + " rejected the native material stream layout");
        var shader = ClientVisualShaders.bind(VisualMaterials.get(material));
        var type = VisualRenderTypes.material(material, texture);
        require(type != RenderType.entityTranslucentEmissive(texture), material + " selected the fallback material");
        ShaderInstance previous = RenderSystem.getShader();
        type.setupRenderState();
        try {
            require(RenderSystem.getShader() == shader, material + " bound a different program");
            checkScalar(shader.getUniform("forbidden_hex_PurgeMode"), mode);
            shader.apply();
            try {
                require(GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) == shader.getId(), "Floating light GL program mismatch");
                int location = GL20.glGetUniformLocation(shader.getId(), "forbidden_hex_PurgeMode");
                require(location >= 0 && GL20.glGetUniformf(shader.getId(), location) == mode, material + " GL mode mismatch");
                require(GL11.glIsEnabled(GL11.GL_DEPTH_TEST) && !GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK),
                        "Floating light must test scene depth and write color only");
            } finally {
                shader.clear();
            }
        } finally {
            type.clearRenderState();
            RenderSystem.setShader(() -> previous);
        }
        return shader;
    }

    private static void attachProbeStage(Minecraft minecraft, int program, String name, int type, String suffix) throws IOException {
        ResourceLocation id = new ResourceLocation(name);
        try (var reader = minecraft.getResourceManager().openAsReader(id.withPath("shaders/core/" + id.getPath() + suffix))) {
            int stageId = GL20.glCreateShader(type);
            try {
                GL20.glShaderSource(stageId, reader.lines().collect(java.util.stream.Collectors.joining("\n")));
                GL20.glCompileShader(stageId);
                require(GL20.glGetShaderi(stageId, GL20.GL_COMPILE_STATUS) != 0, GL20.glGetShaderInfoLog(stageId));
                GL20.glAttachShader(program, stageId);
            } finally {
                GL20.glDeleteShader(stageId);
            }
        }
    }

    private static void checkMaterialBlend(ResourceLocation texture) {
        ShaderInstance previous = RenderSystem.getShader();
        ShaderInstance opaque = GameRenderer.getPositionColorShader();
        require(opaque != null, "Missing vanilla position/color shader");
        try {
            opaque.apply();
            opaque.clear();
            checkMaterialBlend(VisualMaterials.PULSE_FRONT, texture, GL11.GL_ONE_MINUS_SRC_ALPHA);
            checkMaterialBlend(VisualMaterials.GLOW, texture, GL11.GL_ONE);
            checkMaterialBlend(VisualMaterials.GLOW_ALPHA, texture, GL11.GL_ONE_MINUS_SRC_ALPHA);
            checkMaterialBlend(VisualMaterials.PULSE_FRONT, texture, GL11.GL_ONE_MINUS_SRC_ALPHA);
        } finally {
            RenderSystem.setShader(() -> previous);
        }
    }

    private static void checkMaterialBlend(ResourceLocation material, ResourceLocation texture, int expectedDestination) {
        RenderType renderType = VisualRenderTypes.material(material, texture);
        renderType.setupRenderState();
        try {
            ShaderInstance shader = RenderSystem.getShader();
            require(shader != null, "Missing shader for " + material);
            try {
                shader.apply();
                require(GL11.glIsEnabled(GL11.GL_BLEND)
                                && GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB) == GL11.GL_SRC_ALPHA
                                && GL11.glGetInteger(GL14.GL_BLEND_DST_RGB) == expectedDestination
                                && GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA) == GL11.GL_ONE
                                && GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA) == GL11.GL_ONE_MINUS_SRC_ALPHA,
                        "Shader application selected the wrong blend for " + material);
            } finally {
                shader.clear();
            }
        } finally {
            renderType.clearRenderState();
        }
    }

    private static void verifyVisualClock() {
        long startTick = 987_624_000L;
        float before = ClientVisualClock.elapsedWorldSeconds(startTick, startTick + 71_999L, 0.5f);
        float after = ClientVisualClock.elapsedWorldSeconds(startTick, startTick + 72_000L, 0.5f);
        require(Math.abs(after - before - 0.05f) < 0.001f, "Visual clock jumped at 72,000 ticks");
        require(Math.abs(ClientVisualClock.elapsedWorldSeconds(startTick, startTick, 0.5f) - 0.025f) < 0.0001f,
                "Visual clock lost sub-tick precision in an old world");
    }

    private static boolean verify(Minecraft minecraft) throws IOException {
        boolean shaderCompatTest = Boolean.getBoolean("forbidden_hex.shaderCompatTest");
        if (!shaderCompatTest) {
            require(ForbiddenVisualConfig.ENERGY_SHADERS.get(), "Custom smoke requires visuals.energyShaders=true");
            require(!ForbiddenVisualConfig.FORCE_VANILLA_RENDERING.get(),
                    "Custom smoke requires visuals.forceVanillaRendering=false");
            require(ClientShaderCompatibility.allowsCustomPrograms(), "Custom smoke requires confirmed inactive or absent shader packs");
            var geometry = VisualPipelineShaders.geometry();
            require(geometry != null && VisualPipelineShaders.streamLayout(geometry, false),
                    "Pipeline geometry shader was not registered with the expected stream layout");
            require(ClientVisualShaders.energyStreamAvailable(),
                    "Energy shader does not satisfy the native textured stream contract");
            require(ClientVisualShaders.streamAvailable(ForbiddenVisualShaders.SOUL_THREAD),
                    "Soul thread shader does not satisfy the native material stream contract");
        }
        if (shaderCompatTest || ClientVisualSceneTest.enabled() || Boolean.getBoolean("forbidden_hex.circleSceneTest")
                || Boolean.getBoolean("forbidden_hex.sanitySceneTest")) {
            require(minecraft.level != null, "World visual validation requires the isolated test world");
            if (shaderCompatTest) {
                require(ClientShaderCompatibility.state() == com.example.akaishi.forbidden.visual.api.compat.ShaderCompatibility.State.ACTIVE,
                        "Shader compatibility smoke test did not reach ACTIVE state");
            }
        } else {
            require(minecraft.level == null, "Smoke validation must not run inside an existing world");
        }
        require(ClientVisualBudget.contractCheck(), "Visual budget failed exhaustion, tick, config or world reset checks");
        verifyVisualClock();
        require(ClientVisualShaders.registered(ClientVisualShaders.SIGIL_WEAVE), "Ritual weave shader was not registered");
        verifyDetailBounds(minecraft);
        SpellGeometryCheck.verify();
        com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosBladeTrailCheck.verify();
        LogUtils.getLogger().info("BOSS_BLADE_HISTORY_CHECK PASSED");
        com.example.akaishi.forbidden.forge.boss.agaitolos.AgaitolosAnimationCheck.verify();
        LogUtils.getLogger().info("BOSS_BAKED_ANIMATION_CHECK PASSED");
        com.example.akaishi.forbidden.brewing.client.BrewingResourceCheck.verify(minecraft);
        com.example.akaishi.forbidden.ore.client.ForbiddenOreResourceCheck.verify(minecraft);
        ResourceLocation texture = new ResourceLocation("minecraft", "textures/misc/white.png");
        if (!ClientShaderCompatibility.allowsCustomPrograms()) {
            require(!ClientVisualShaders.available(ClientVisualShaders.ENERGY), "Shader-pack fallback kept the local core shader available");
            require(!EnergyRenderTypes.flowEnabled(), "Shader-pack fallback retained custom UV flow");
            require(VisualRenderTypes.material(VisualMaterials.FLOW, texture) == RenderType.entityTranslucentEmissive(texture),
                    "Shader-pack fallback did not return the vanilla emissive render type");
            require(VisualFxRenderer.material(VisualMaterials.FLOW_ACCENT, texture)
                    == RenderType.entityTranslucentEmissive(texture),
                    "Global material entry point bypassed the vanilla shader fallback");
            require(VisualFxRenderer.material(VisualMaterials.PULSE_FRONT, texture)
                    == RenderType.entityTranslucentEmissive(texture), "Pulse did not fall back under a shader pack");
            require(ClientVisualShaders.bind(VisualMaterials.get(VisualMaterials.FLOW))
                    == GameRenderer.getRendertypeEntityTranslucentEmissiveShader(),
                    "Shader-pack fallback bound a local shader");
            return false;
        }
        require(ClientVisualShaders.available(ClientVisualShaders.ENERGY), "Energy shader did not load");
        require(ClientVisualShaders.available(ClientVisualShaders.SIGIL_WEAVE), "Ritual weave shader did not load");
        checkMaterialBlend(texture);
        ShaderInstance shader = ClientVisualShaders.bind(VisualMaterials.get(VisualMaterials.FLOW));
        Uniform flowSpeed = shader.getUniform("FlowSpeed");
        checkScalar(flowSpeed, 0.85f * ForbiddenVisualConfig.FLOW_SPEED.get().floatValue());
        checkScalar(shader.getUniform("PulseStrength"), 0.44f);
        checkScalar(shader.getUniform("EdgeSoftness"), 0.4f);
        checkScalar(shader.getUniform("forbidden_hex_FlowHighlight"), 0f);
        checkScalar(shader.getUniform("forbidden_hex_FlowHighlightScale"), 4f);
        checkScalar(shader.getUniform("forbidden_hex_FlowHighlightWidth"), 0.08f);
        require(EnergyRenderTypes.flowEnabled() == (Math.abs(java.util.Objects.requireNonNull(flowSpeed).getFloatBuffer().get(0)) > 0.0001f),
                "Trail UV selection disagrees with the material flow state");
        ClientVisualShaders.bind(VisualMaterials.get(VisualMaterials.GLOW));
        ClientVisualShaders.bind(VisualMaterials.get(VisualMaterials.FLOW_ACCENT));
        checkScalar(shader.getUniform("forbidden_hex_FlowHighlight"), 0.55f);
        checkScalar(shader.getUniform("forbidden_hex_FlowHighlightScale"), 5f);
        checkScalar(shader.getUniform("forbidden_hex_FlowHighlightWidth"), 0.08f);
        require(VisualFxRenderer.shaderEnabled(ClientVisualShaders.ENERGY),
                "Global shader state entry point disagreed with the compatibility gate");
        require(VisualFxRenderer.material(VisualMaterials.FLOW_ACCENT, texture)
                        == VisualRenderTypes.material(VisualMaterials.FLOW_ACCENT, texture),
                "Global material entry point did not reuse the shared RenderType cache");
        ClientVisualShaders.bind(VisualMaterials.get(VisualMaterials.PULSE_FRONT));
        checkScalar(shader.getUniform("EdgeSoftness"), 0.45f);
        checkScalar(shader.getUniform("PulseStrength"), 0f);
        checkScalar(shader.getUniform("forbidden_hex_FlowHighlight"), 0f);
        ClientVisualShaders.bind(VisualMaterials.get(VisualMaterials.GLOW));
        ShaderInstance sigil = ClientVisualShaders.bind(VisualMaterials.get(VisualMaterials.SIGIL_WEAVE));
        require(sigil.getUniform("SigilScale") != null && sigil.getUniform("EdgeSoftness") != null,
                "Ritual weave shader lost required controls");
        checkScalar(shader.getUniform("FlowSpeed"), 0f);
        checkScalar(shader.getUniform("PulseStrength"), 0f);
        checkScalar(shader.getUniform("EdgeSoftness"), 0f);
        checkScalar(shader.getUniform("GlowStrength"), ForbiddenVisualConfig.GLOW_STRENGTH.get().floatValue());
        require(VisualRenderTypes.material(VisualMaterials.FLOW, texture) == VisualRenderTypes.material(VisualMaterials.FLOW, texture),
                "Identical material/texture did not reuse its render type");
        boolean previousFallback = ForbiddenVisualConfig.FORCE_VANILLA_RENDERING.get();
        try {
            ForbiddenVisualConfig.FORCE_VANILLA_RENDERING.set(true);
            require(!ClientShaderCompatibility.allowsCustomPrograms(), "Forced compatibility mode allowed custom programs");
            require(!ClientVisualShaders.available(ClientVisualShaders.ENERGY), "Forced fallback kept the core shader available");
            require(!EnergyRenderTypes.flowEnabled(), "Fallback retained custom UV flow");
            require(VisualRenderTypes.material(VisualMaterials.FLOW, texture) == RenderType.entityTranslucentEmissive(texture),
                    "Fallback did not return the vanilla emissive render type");
            require(VisualFxRenderer.material(VisualMaterials.FLOW_ACCENT, texture)
                    == RenderType.entityTranslucentEmissive(texture),
                    "Global accent material lost the forced vanilla fallback");
            require(VisualFxRenderer.material(VisualMaterials.PULSE_FRONT, texture)
                    == RenderType.entityTranslucentEmissive(texture), "Pulse did not respect forced vanilla mode");
            require(ClientVisualShaders.bind(VisualMaterials.get(VisualMaterials.FLOW))
                    == GameRenderer.getRendertypeEntityTranslucentEmissiveShader(), "Cached material bound a custom shader during fallback");
            ForbiddenVisualConfig.FORCE_VANILLA_RENDERING.set(false);
            require(ClientVisualShaders.available(ClientVisualShaders.ENERGY), "Core shader did not recover after fallback");
            require(VisualRenderTypes.material(VisualMaterials.FLOW, texture) != RenderType.entityTranslucentEmissive(texture),
                    "Custom material did not recover after fallback");
        } finally {
            ForbiddenVisualConfig.FORCE_VANILLA_RENDERING.set(previousFallback);
        }
        TextureTarget target = new TextureTarget(32, 32, true, Minecraft.ON_OSX);
        try {
            verifyEffectStream(minecraft, target);
            for (String name : List.of("sanity_vision", "unnameable")) {
                ResourceLocation path = new ResourceLocation(AkaishiMod.MOD_ID, "shaders/post/" + name + ".json");
                try (PostChain chain = new PostChain(minecraft.getTextureManager(), minecraft.getResourceManager(), target, path)) {
                    chain.resize(32, 32);
                    for (float brightness : new float[]{0.015f, 0.06f}) {
                        for (float time : new float[]{0f, 1f, 3f, 7f}) {
                            target.setClearColor(brightness, brightness, brightness, 1f);
                            target.clear(Minecraft.ON_OSX);
                            for (PostPass pass : ((PostChainAccess) chain).forbiddenHex$getPasses()) {
                                ClientPostEffects.scalar(pass.getEffect(), "VisualTime", time);
                                ClientPostEffects.scalar(pass.getEffect(), "AkaishiGray", 1f);
                                ClientPostEffects.scalar(pass.getEffect(), "AkaishiBlood", 0.7f);
                                ClientPostEffects.scalar(pass.getEffect(), "AkaishiMono", 1f);
                                ClientPostEffects.scalar(pass.getEffect(), "AkaishiIntensity", 1f);
                            }
                            chain.process(0f);
                            target.bindWrite(false);
                            var pixel = org.lwjgl.BufferUtils.createByteBuffer(4);
                            GL11.glReadPixels(16, 16, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixel);
                            for (int channel = 0; channel < 3; channel++) {
                                require(Byte.toUnsignedInt(pixel.get(channel)) > 0,
                                        "Post effect crushed dark particle coverage: " + name + " at " + time);
                            }
                            require(GL11.glGetError() == GL11.GL_NO_ERROR, "OpenGL error while processing " + name);
                        }
                    }
                }
            }
        } finally {
            target.destroyBuffers();
            minecraft.getMainRenderTarget().bindWrite(true);
        }
        return true;
    }

    /** Exercise the registered shader instances before and after reload, on a private target only. */
    private static void verifyEffectStream(Minecraft minecraft, TextureTarget target) {
        require(ClientVisualShaders.streamAvailable(ClientVisualShaders.ASTRAL_FLOW), "Incompatible flow stream layout");
        var frame = VisualPipelineFrame.fromHost(new PostCompositeLayer.Frame(minecraft.level, null,
                new com.mojang.blaze3d.vertex.PoseStack(), new org.joml.Matrix4f(), 0),
                VisualPipelineFrame.RenderMoment.AFTER_WORLD);
        String host = VisualRenderGraph.HOST_OUTPUT;
        var binding = new VisualRenderGraph.ResourceBinding(host, target.frameBufferId, target.getColorTextureId(),
                target.width, target.height, VisualRenderGraph.PixelFormat.RGBA8, true, false, true);
        var context = new VisualRenderGraph.PassContext<>("smoke_effect", frame,
                List.of(VisualRenderGraph.ResourceUse.write(host)), Map.of(host, binding));
        target.setClearColor(0, 0, 0, 0);
        target.clear(Minecraft.ON_OSX);
        var stack = RenderSystem.getModelViewStack();
        stack.pushPose();
        try {
            stack.setIdentity();
            RenderSystem.applyModelViewMatrix();
            RenderGraphPassExecutor.<VisualPipelineFrame>using(null).execute(context, pass -> {
                RenderSystem.setShaderColor(1, 1, 1, 1);
                RenderSystem.setShaderFogStart(16);
                RenderSystem.setShaderFogEnd(64);
                var white = com.example.akaishi.forbidden.visual.api.client.geometry.EnergyGeometry.WHITE;
                require(GeometryPass.tryEffect(pass, VisualMaterials.EMISSIVE, white, Map.of(), false,
                        w -> w.quad(new org.joml.Matrix4f().translation(-.75f, -.75f, 0), .12f, 0x80ff0000)),
                        "Emissive alpha material missed the native stream");
                require(GeometryPass.tryEffect(pass, VisualMaterials.PULSE_FRONT, white,
                        Map.of("EdgeSoftness", 0f, "GlowStrength", 1f), true, w -> {
                            w.quad(new org.joml.Matrix4f(), .4f, 0x80ff0000);
                            w.quad(new org.joml.Matrix4f().translation(0, 0, -.5f), .4f, 0x8000ff00);
                        }), "Alpha sheet missed the stream");
                require(GeometryPass.tryEffect(pass, VisualMaterials.GLOW, white,
                        Map.of("GlowStrength", 1f), false,
                        w -> w.quad(new org.joml.Matrix4f().translation(-.75f, 0, 0), .2f, 0x80ffffff)),
                        "Additive energy layer missed the stream");
                require(GeometryPass.tryEffect(pass, VisualMaterials.GLOW_ALPHA, white,
                        Map.of("GlowStrength", 1f), false,
                        w -> w.quad(new org.joml.Matrix4f().translation(0, -.75f, 0), .2f, 0x80ff0000)),
                        "Alpha glow layer missed the stream");
                com.example.akaishi.forbidden.visual.api.client.particle.ParticleGraphBatch.enqueue(
                        (writer, pose, camera, partialTick) -> writer.quad(
                                new org.joml.Matrix4f().translation(.75f, .75f, 0), .12f, 0x80ffffff));
                require(com.example.akaishi.forbidden.visual.api.client.particle.ParticleGraphBatch.flush(pass),
                        "Mod particle graph batch missed the native stream");
                require(GeometryPass.tryEffect(pass, VisualMaterials.ASTRAL_FLOW, white, Map.of("Phase", .5f),
                        false, w -> w.quad(new org.joml.Matrix4f().translation(.75f, 0, 0), .1f, -1)),
                        "Astral layer missed the stream");
                require(GeometryPass.tryEffect(pass, ForbiddenVisualMaterials.FAMILIAR_SOUL, white, Map.of(),
                        false, w -> w.quad(new org.joml.Matrix4f().translation(0, .75f, 0), .2f, 0xffffffff)),
                        "Familiar soul layer missed the stream");
                var emissivePixel = org.lwjgl.BufferUtils.createByteBuffer(4);
                com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(
                        org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
                GL11.glReadPixels(4, 4, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, emissivePixel);
                int emissiveRed = emissivePixel.get(0) & 255, emissiveGreen = emissivePixel.get(1) & 255;
                int emissiveBlue = emissivePixel.get(2) & 255, emissiveAlpha = emissivePixel.get(3) & 255;
                require(emissiveRed > 100 && emissiveGreen < 10 && emissiveBlue < 10,
                        "Emissive alpha material pixel mismatch " + emissiveRed + "/" + emissiveGreen
                                + "/" + emissiveBlue + "/" + emissiveAlpha + " readFbo="
                                + GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER_BINDING)
                                + " drawFbo=" + GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING));
                var energyPixel = org.lwjgl.BufferUtils.createByteBuffer(4);
                com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(
                        org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
                GL11.glReadPixels(4, 16, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, energyPixel);
                require((energyPixel.get(0) & 255) > 110 && (energyPixel.get(1) & 255) > 110
                        && (energyPixel.get(2) & 255) > 110, "Additive material mix was not retained");
                var alphaGlowPixel = org.lwjgl.BufferUtils.createByteBuffer(4);
                com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(
                        org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
                GL11.glReadPixels(16, 4, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, alphaGlowPixel);
                require((alphaGlowPixel.get(0) & 255) > 100 && (alphaGlowPixel.get(1) & 255) < 10
                                && (alphaGlowPixel.get(3) & 255) >= 120 && (alphaGlowPixel.get(3) & 255) <= 136,
                        "Alpha glow coverage mismatch " + (alphaGlowPixel.get(0) & 255) + "/"
                                + (alphaGlowPixel.get(1) & 255) + "/" + (alphaGlowPixel.get(3) & 255));
                var pixel = org.lwjgl.BufferUtils.createByteBuffer(4);
                com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(
                        org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
                GL11.glReadPixels(16, 16, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixel);
                int red = pixel.get(0) & 255, green = pixel.get(1) & 255;
                require(red > green && green > 0, "Effect order or coverage changed " + red + "/" + green);
                var flowPixel = org.lwjgl.BufferUtils.createByteBuffer(4);
                GL11.glReadPixels(28, 16, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, flowPixel);
                int flowRed = flowPixel.get(0) & 255, flowGreen = flowPixel.get(1) & 255;
                int flowBlue = flowPixel.get(2) & 255;
                require(flowRed + flowGreen + flowBlue > 0, "FLOW shader emitted no sampled color");
                var soulPixel = org.lwjgl.BufferUtils.createByteBuffer(4);
                GL11.glReadPixels(16, 28, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, soulPixel);
                int soulRed = soulPixel.get(0) & 255, soulGreen = soulPixel.get(1) & 255;
                int soulBlue = soulPixel.get(2) & 255;
                require(soulRed + soulGreen + soulBlue > 0, "Soul thread shader emitted no sampled color");
                int signature = java.util.Objects.hash(red, green, energyPixel.get(2) & 255, energyPixel.get(1) & 255,
                        energyPixel.get(0) & 255, flowRed, flowGreen, flowBlue, soulRed, soulGreen, soulBlue);
                if (effectStreamSignature < 0) effectStreamSignature = signature;
                else require(effectStreamSignature == signature,
                        "Effect shader pixel output changed after resource reload");
                require(GL11.glGetError() == GL11.GL_NO_ERROR, "GL error in effect stream");
                LogUtils.getLogger().info("EFFECT_STREAM_CHECK PASSED alpha={}/{} additive={}/{}/{} flow={}/{}/{}",
                        red, green, energyPixel.get(2) & 255, energyPixel.get(1) & 255,
                        energyPixel.get(0) & 255, flowRed, flowGreen, flowBlue, soulRed, soulGreen, soulBlue);
            });
        } catch (Exception error) {
            throw new IllegalStateException("Native effect submission failed", error);
        } finally {
            stack.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static void verifyDetailBounds(Minecraft minecraft) {
        var particles = minecraft.options.particles();
        net.minecraft.client.ParticleStatus previousParticles = java.util.Objects.requireNonNull(particles.get());
        int previousDistance = ForbiddenVisualConfig.EFFECT_DISTANCE.get();
        int previousDetail = ForbiddenVisualConfig.DETAIL_DISTANCE.get();
        try {
            ForbiddenVisualConfig.EFFECT_DISTANCE.set(64);
            ForbiddenVisualConfig.DETAIL_DISTANCE.set(48);
            particles.set(net.minecraft.client.ParticleStatus.ALL);
            require(ClientVisualBudget.detailScale(0d) == 1f, "Near spell lost full detail");
            require(ClientVisualBudget.detailScale(49d * 49d) == 0.72f, "Distant spell retained full detail");
            require(ClientVisualBudget.detailScale(64d * 64d) == 0.5f, "Boundary spell lost its silhouette");
            require(ClientVisualBudget.detailScale(65d * 65d) == 0f, "Out-of-range spell remained visible");
            for (double invalid : new double[] {-1d, Double.NaN, Double.POSITIVE_INFINITY}) {
                require(ClientVisualBudget.detailScale(invalid) == 0f, "Invalid spell distance was accepted");
            }
            particles.set(net.minecraft.client.ParticleStatus.DECREASED);
            require(ClientVisualBudget.detailScale(0d) == 0.72f, "Reduced particles retained full geometry detail");
            particles.set(net.minecraft.client.ParticleStatus.MINIMAL);
            require(ClientVisualBudget.detailScale(0d) == 0.5f, "Minimal particles retained decoration layers");
            particles.set(net.minecraft.client.ParticleStatus.ALL);
            ForbiddenVisualConfig.EFFECT_DISTANCE.set(16);
            require(ClientVisualBudget.detailScale(17d * 17d) == 0f, "Runtime effect distance was ignored");
        } finally {
            particles.set(previousParticles);
            ForbiddenVisualConfig.EFFECT_DISTANCE.set(previousDistance);
            ForbiddenVisualConfig.DETAIL_DISTANCE.set(previousDetail);
        }
    }

    private static void checkScalar(Uniform uniform, float expected) {
        require(uniform != null && Math.abs(uniform.getFloatBuffer().get(0) - expected) < 0.0001f,
                "Material uniform was missing or leaked from another batch");
    }

    private static void require(boolean value, String message) {
        if (!value) {
            throw new IllegalStateException(message);
        }
    }
}
