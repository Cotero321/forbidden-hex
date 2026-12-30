package com.example.akaishi.forbidden.visual.internal.client;

/**
 * Embedded OpenGL 4.3 Compute + Indirect Draw GLSL shader sources for the GPU particle engine.
 *
 * <p>All custom uniforms and helper functions follow the {@code forbidden_hex_} namespace contract.</p>
 */
public final class GpuParticleShaders {
    public static final int EMIT_LOCAL_SIZE = 64;
    public static final int SIM_LOCAL_SIZE = 128;

    private GpuParticleShaders() {
    }

    /** Compute pass 1: expands batched EmitDesc records in parallel directly into the GPU particle SSBO ring. */
    public static final String EMIT_COMPUTE_GLSL = """
            #version 430 core
            layout(local_size_x = 64, local_size_y = 1, local_size_z = 1) in;

            struct Particle {
                vec4 pos_age;
                vec4 vel_life;
                vec4 size_roll_glow;
                vec4 phys;
                vec4 color_meta;
            };

            struct EmitDesc {
                vec4 origin_prefixEnd;
                vec4 vel_spread;
                vec4 axis_extent;
                vec4 life_size;
                vec4 phys;
                vec4 style;
                vec4 colors_seed_prefixStart;
            };

            layout(std430, binding = 0) buffer ParticlePool {
                Particle particles[];
            };

            layout(std430, binding = 1) readonly buffer EmitQueue {
                EmitDesc emits[];
            };

            uniform uint forbidden_hex_EmitDescCount;
            uniform uint forbidden_hex_TotalEmitCount;
            uniform uint forbidden_hex_BaseCursor;
            uniform uint forbidden_hex_MaxParticles;

            uint forbidden_hex_hash(uint v) {
                uint state = v * 747796405u + 289133645u;
                uint word = ((state >> ((state >> 28u) + 4u)) ^ state) * 277803737u;
                return (word >> 22u) ^ word;
            }

            float forbidden_hex_rand01(uint v) {
                return float(forbidden_hex_hash(v) & 0x00FFFFFFu) * (1.0 / 16777216.0);
            }

            void main() {
                uint gid = gl_GlobalInvocationID.x;
                if (gid >= forbidden_hex_TotalEmitCount || forbidden_hex_EmitDescCount == 0u) return;

                // Binary search the EmitDesc owning gid using prefixEnd stored in origin_prefixEnd.w
                uint lo = 0u;
                uint hi = forbidden_hex_EmitDescCount - 1u;
                while (lo < hi) {
                    uint mid = (lo + hi) >> 1u;
                    uint endIdx = floatBitsToUint(emits[mid].origin_prefixEnd.w);
                    if (gid < endIdx) {
                        hi = mid;
                    } else {
                        lo = mid + 1u;
                    }
                }
                EmitDesc desc = emits[lo];
                uint localIdx = gid - floatBitsToUint(desc.colors_seed_prefixStart.w);
                uint baseSeed = floatBitsToUint(desc.colors_seed_prefixStart.z) + localIdx * 668265263u;

                float r0 = forbidden_hex_rand01(baseSeed);
                float r1 = forbidden_hex_rand01(baseSeed + 1u);
                float r2 = forbidden_hex_rand01(baseSeed + 2u);
                float r3 = forbidden_hex_rand01(baseSeed + 3u);
                float r4 = forbidden_hex_rand01(baseSeed + 4u);

                float z = 1.0 - 2.0 * r0;
                float rad = sqrt(max(0.0, 1.0 - z * z));
                float phi = 6.28318530718 * r1;
                vec3 dir = vec3(rad * cos(phi), z, rad * sin(phi));

                vec3 axisRaw = desc.axis_extent.xyz;
                float axisLen = length(axisRaw);
                vec3 axis = axisLen > 1e-5 ? (axisRaw / axisLen) : vec3(0.0, 1.0, 0.0);
                vec3 refUp = abs(axis.y) > 0.9 ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 1.0, 0.0);
                vec3 tang = normalize(cross(axis, refUp));
                vec3 bitang = cross(axis, tang);

                uint flags = floatBitsToUint(desc.style.w);
                uint shape = flags & 0xFu;
                float extent = desc.axis_extent.w;
                float spread = desc.vel_spread.w;

                vec3 pos = desc.origin_prefixEnd.xyz;
                vec3 vel = desc.vel_spread.xyz;

                if (shape == 0u) {
                    vel += dir * (spread * pow(r2, 1.0 / 3.0));
                } else if (shape == 1u) {
                    pos += dir * (extent * pow(r2, 1.0 / 3.0));
                    vel += dir * spread;
                } else if (shape == 2u) {
                    pos += dir * extent;
                    vel += dir * (spread * (0.65 + 0.5 * r2));
                } else if (shape == 3u) {
                    vec3 ringOff = (tang * cos(phi) + bitang * sin(phi)) * extent;
                    pos += ringOff;
                    vel += dir * spread;
                } else if (shape == 4u) {
                    float cosT = 1.0 - r0 * (1.0 - desc.style.z);
                    float sinT = sqrt(max(0.0, 1.0 - cosT * cosT));
                    vec3 cdir = axis * cosT + (tang * cos(phi) + bitang * sin(phi)) * sinT;
                    float mag = max(0.1, length(vel) + (2.0 * r2 - 1.0) * spread);
                    vel = cdir * mag;
                } else {
                    pos += axisRaw * r2;
                    vel += dir * spread;
                }

                float life = mix(desc.life_size.x, desc.life_size.y, r3);
                float sizeJitter = 0.75 + 0.5 * r4;
                uint slot = (forbidden_hex_BaseCursor + gid) % forbidden_hex_MaxParticles;

                Particle p;
                p.pos_age = vec4(pos, 0.0);
                p.vel_life = vec4(vel, life);
                p.size_roll_glow = vec4(desc.life_size.z * sizeJitter, desc.life_size.w * sizeJitter, phi, desc.style.x);
                p.phys = vec4(desc.phys.x, desc.phys.y, desc.phys.z, desc.style.y);
                p.color_meta = vec4(desc.colors_seed_prefixStart.x, desc.colors_seed_prefixStart.y, desc.phys.w, desc.style.w);
                particles[slot] = p;
            }
            """;

    /** Compute pass 2: integrates all live particles with curl turbulence & force fields and compacts AliveIndices + Indirect draw command. */
    public static final String SIM_COMPUTE_GLSL = """
            #version 430 core
            layout(local_size_x = 128, local_size_y = 1, local_size_z = 1) in;

            struct Particle {
                vec4 pos_age;
                vec4 vel_life;
                vec4 size_roll_glow;
                vec4 phys;
                vec4 color_meta;
            };

            struct ForceField {
                vec4 pos_radius;
                vec4 strength;
            };

            layout(std430, binding = 0) buffer ParticlePool {
                Particle particles[];
            };

            layout(std430, binding = 2) writeonly buffer AliveBuffer {
                uint aliveIndices[];
            };

            layout(std430, binding = 3) buffer IndirectBuffer {
                uint drawCount;
                uint instanceCount;
                uint firstVertex;
                uint baseInstance;
            };

            layout(std430, binding = 4) readonly buffer ForceFieldBuffer {
                ForceField forceFields[];
            };

            uniform uint forbidden_hex_MaxParticles;
            uniform uint forbidden_hex_ForceFieldCount;
            uniform float forbidden_hex_DeltaTime;
            uniform float forbidden_hex_Time;
            uniform vec3 forbidden_hex_OriginDelta;
            uniform vec3 forbidden_hex_AnchorWorld;

            vec3 forbidden_hex_curlNoise(vec3 p, float t) {
                vec3 q = p * 0.55 + vec3(t * 0.42, -t * 0.31, t * 0.27);
                vec3 s = sin(q);
                vec3 c = cos(q);
                float dPsiZ_dy = -s.x * s.y;
                float dPsiY_dz =  c.z * c.x;
                float dPsiX_dz = -s.y * s.z;
                float dPsiZ_dx =  c.x * c.y;
                float dPsiY_dx = -s.z * s.x;
                float dPsiX_dy =  c.y * c.z;
                return vec3(dPsiZ_dy - dPsiY_dz, dPsiX_dz - dPsiZ_dx, dPsiY_dx - dPsiX_dy) * 0.55;
            }

            void main() {
                uint gid = gl_GlobalInvocationID.x;
                if (gid >= forbidden_hex_MaxParticles) return;

                Particle p = particles[gid];
                float life = p.vel_life.w;
                if (life <= 0.0) return;

                float dt = forbidden_hex_DeltaTime;
                float nextAge = p.pos_age.w + dt;
                if (nextAge >= life) {
                    particles[gid].vel_life.w = 0.0;
                    return;
                }

                vec3 pos = p.pos_age.xyz + forbidden_hex_OriginDelta;
                vec3 vel = p.vel_life.xyz;

                if (dt > 0.0) {
                    float curlAmp = p.phys.z;
                    if (curlAmp > 1e-4) {
                        vel += forbidden_hex_curlNoise(pos + forbidden_hex_AnchorWorld, forbidden_hex_Time) * (curlAmp * dt);
                    }

                    float swirl = p.color_meta.z;
                    if (abs(swirl) > 1e-4) {
                        float ang = swirl * dt;
                        float ca = cos(ang);
                        float sa = sin(ang);
                        vel.xz = vec2(vel.x * ca - vel.z * sa, vel.x * sa + vel.z * ca);
                    }

                    for (uint i = 0u; i < forbidden_hex_ForceFieldCount; ++i) {
                        ForceField ff = forceFields[i];
                        vec3 delta = pos - ff.pos_radius.xyz;
                        float distSq = dot(delta, delta);
                        float rad = ff.pos_radius.w;
                        if (distSq >= rad * rad || distSq < 1e-6) continue;
                        float dist = sqrt(distSq);
                        float falloff = 1.0 - dist / rad;
                        falloff *= falloff;
                        vec3 n = delta / dist;
                        vel.x += (n.x * ff.strength.x - n.z * ff.strength.y) * falloff * dt;
                        vel.y += (n.y * ff.strength.x + ff.strength.z) * falloff * dt;
                        vel.z += (n.z * ff.strength.x + n.x * ff.strength.y) * falloff * dt;
                    }

                    vel.y -= p.phys.y * dt;
                    float drag = p.phys.x;
                    if (drag > 1e-4) {
                        vel *= exp(-drag * dt);
                    }
                    pos += vel * dt;
                }

                p.pos_age = vec4(pos, nextAge);
                p.vel_life = vec4(vel, life);
                particles[gid] = p;

                uint outIdx = atomicAdd(instanceCount, 1u);
                aliveIndices[outIdx] = gid;
            }
            """;

    /** Instanced indirect render vertex shader (empty VAO, 4-vertex triangle strip per live GPU particle). */
    public static final String RENDER_VERTEX_GLSL = """
            #version 430 core

            struct Particle {
                vec4 pos_age;
                vec4 vel_life;
                vec4 size_roll_glow;
                vec4 phys;
                vec4 color_meta;
            };

            layout(std430, binding = 0) readonly buffer ParticlePool {
                Particle particles[];
            };

            layout(std430, binding = 2) readonly buffer AliveBuffer {
                uint aliveIndices[];
            };

            uniform mat4 forbidden_hex_ModelViewMat;
            uniform mat4 forbidden_hex_ProjMat;
            uniform vec3 forbidden_hex_CameraRelAnchor;
            uniform vec3 forbidden_hex_CamRight;
            uniform vec3 forbidden_hex_CamUp;
            uniform float forbidden_hex_GlowMult;

            out vec2 forbidden_hex_UV;
            out vec4 forbidden_hex_Color;
            out float forbidden_hex_EyeZ;
            out float forbidden_hex_Dist;
            out float forbidden_hex_Mode;
            out float forbidden_hex_Glow;

            void main() {
                uint idx = aliveIndices[gl_InstanceID];
                Particle p = particles[idx];

                float age = p.pos_age.w;
                float life = max(0.001, p.vel_life.w);
                float t = clamp(age / life, 0.0, 1.0);

                // Smooth fast fade-in and organic tail fade-out
                float fadeIn = smoothstep(0.0, 0.09, t);
                float fadeOut = 1.0 - smoothstep(0.62, 1.0, t);
                float size = mix(p.size_roll_glow.x, p.size_roll_glow.y, smoothstep(0.0, 1.0, t));

                vec4 c0 = unpackUnorm4x8(floatBitsToUint(p.color_meta.x));
                vec4 c1 = unpackUnorm4x8(floatBitsToUint(p.color_meta.y));
                vec4 col = mix(c0, c1, smoothstep(0.0, 1.0, t));
                col.a *= fadeIn * fadeOut;

                uint flags = floatBitsToUint(p.color_meta.w);
                uint mode = (flags >> 4u) & 3u;

                // Corner in [-1, 1]^2 for GL_TRIANGLE_STRIP (0:BL, 1:TL, 2:BR, 3:TR)
                vec2 corner = vec2((gl_VertexID & 2) != 0 ? 1.0 : -1.0, (gl_VertexID & 1) != 0 ? 1.0 : -1.0);
                vec3 worldRel = p.pos_age.xyz - forbidden_hex_CameraRelAnchor;

                vec3 rightAxis;
                vec3 upAxis;
                if (mode >= 1u) {
                    vec3 vel = p.vel_life.xyz;
                    float speed = length(vel);
                    vec3 toCam = normalize(-worldRel + vec3(1e-5));
                    if (speed > 0.15) {
                        vec3 vDir = vel / speed;
                        vec3 side = cross(vDir, toCam);
                        float sLen = length(side);
                        if (sLen > 1e-4) {
                            side /= sLen;
                            float stretch = clamp(1.0 + speed * p.phys.w * 0.18, 1.0, 9.0);
                            rightAxis = side * (size * (mode == 2u ? 0.55 : 0.72));
                            upAxis = vDir * (size * stretch);
                        } else {
                            rightAxis = forbidden_hex_CamRight * size;
                            upAxis = forbidden_hex_CamUp * size;
                        }
                    } else {
                        rightAxis = forbidden_hex_CamRight * size;
                        upAxis = forbidden_hex_CamUp * size;
                    }
                } else {
                    float roll = p.size_roll_glow.z + age * 1.4;
                    float cr = cos(roll);
                    float sr = sin(roll);
                    rightAxis = (forbidden_hex_CamRight * cr + forbidden_hex_CamUp * sr) * size;
                    upAxis = (-forbidden_hex_CamRight * sr + forbidden_hex_CamUp * cr) * size;
                }

                vec3 vertexWorldRel = worldRel + rightAxis * corner.x + upAxis * corner.y;
                vec4 eyePos = forbidden_hex_ModelViewMat * vec4(vertexWorldRel, 1.0);
                gl_Position = forbidden_hex_ProjMat * eyePos;

                forbidden_hex_UV = corner * 0.5 + 0.5;
                forbidden_hex_Color = col;
                forbidden_hex_EyeZ = eyePos.z;
                forbidden_hex_Dist = length(eyePos.xyz);
                forbidden_hex_Mode = float(mode);
                forbidden_hex_Glow = max(0.2, p.size_roll_glow.w * forbidden_hex_GlowMult);
            }
            """;

    /** Soft glowing + spark streak + optional SoftIntersection depth-fade fragment shader. */
    public static final String RENDER_FRAGMENT_GLSL = """
            #version 430 core

            uniform sampler2D forbidden_hex_DepthTex;
            uniform mat4 forbidden_hex_InvProjMat;
            uniform float forbidden_hex_SoftFadeWidth;
            uniform float forbidden_hex_FogStart;
            uniform float forbidden_hex_FogEnd;
            uniform float forbidden_hex_AfterComposite;

            in vec2 forbidden_hex_UV;
            in vec4 forbidden_hex_Color;
            in float forbidden_hex_EyeZ;
            in float forbidden_hex_Dist;
            in float forbidden_hex_Mode;
            in float forbidden_hex_Glow;

            out vec4 fragColor;

            float forbidden_hex_softFade() {
                float width = forbidden_hex_SoftFadeWidth;
                if (width <= 0.0001) return 1.0;
                ivec2 texSize = textureSize(forbidden_hex_DepthTex, 0);
                if (texSize.x <= 1 || texSize.y <= 1) return 1.0;
                ivec2 coord = clamp(ivec2(gl_FragCoord.xy), ivec2(0), texSize - ivec2(1));
                float scene = texelFetch(forbidden_hex_DepthTex, coord, 0).r;
                if (!(scene >= 0.0 && scene < 1.0)) return 1.0;
                vec2 ndcXY = (gl_FragCoord.xy / vec2(texSize)) * 2.0 - 1.0;
                vec4 surface = forbidden_hex_InvProjMat * vec4(ndcXY, scene * 2.0 - 1.0, 1.0);
                if (!(surface.w > 0.00001 && surface.z < 0.0)) return 1.0;
                float gap = forbidden_hex_EyeZ - (surface.z / surface.w);
                if (gap <= 0.0) return 0.0;
                return smoothstep(0.0, width, gap);
            }

            void main() {
                vec2 p = forbidden_hex_UV * 2.0 - 1.0;
                float r2 = dot(p, p);
                if (r2 >= 1.0) discard;

                float r = sqrt(r2);
                float mask;
                float hotCore;
                if (forbidden_hex_Mode >= 1.5) {
                    // Razor-bright directional spark / diamond streak
                    float axial = max(0.0, 1.0 - abs(p.x) * 1.35) * max(0.0, 1.0 - abs(p.y));
                    float halo = pow(max(0.0, 1.0 - r), 2.2);
                    mask = clamp(axial * 1.15 + halo * 0.55, 0.0, 1.0);
                    hotCore = pow(max(0.0, 1.0 - r * 1.35), 3.0);
                } else {
                    // Soft luminous orb with crisp incandescent core
                    mask = pow(max(0.0, 1.0 - r), 1.85);
                    hotCore = pow(max(0.0, 1.0 - r * 1.25), 3.4);
                }

                float fog = 1.0 - smoothstep(forbidden_hex_FogStart, max(forbidden_hex_FogStart + 0.001, forbidden_hex_FogEnd), forbidden_hex_Dist);
                float soft = forbidden_hex_softFade();
                float alpha = forbidden_hex_Color.a * mask * fog * soft;
                if (alpha <= 0.003) discard;

                // Tone-calibrated HDR emission (slightly restrained after shader-pack tonemapping)
                float stageScale = forbidden_hex_AfterComposite > 0.5 ? 0.85 : 1.0;
                vec3 rgb = forbidden_hex_Color.rgb * (0.85 + 0.55 * forbidden_hex_Glow) + vec3(hotCore * 0.65 * forbidden_hex_Glow);
                rgb *= stageScale;
                fragColor = vec4(rgb * alpha, alpha);
            }
            """;
}
