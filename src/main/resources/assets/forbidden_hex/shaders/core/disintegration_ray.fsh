#version 150

// IV15 瓦解射线：束体 / 命中瓦解点 / 杖端法印。顶点复用 forbidden_hex:energy，加色混合。
// UV 约定（由 AncientDisintegrationVisual 写入）：
//   模式0 束体：U = 沿束的米数，V = 横向 0..1（面向相机的条带）。
//   模式1 命中：UV 0..1 的面向相机方片，中心是命中点。
//   模式2 法印：UV 0..1 的方片，盘面垂直于束轴。
// 脉冲前沿、蓄能和收束写在顶点色里，这里只做连续的细节。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_RayMode;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

// GLSL leaves pow(x, y) undefined for x < 0; square explicitly.
float forbidden_hex_sq(float x) {
    return x * x;
}

const float forbidden_hex_TAU = 6.2831853;
const vec3 forbidden_hex_RAY_WHITE = vec3(0.95, 0.93, 1.0);

float forbidden_hex_hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float forbidden_hex_noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = forbidden_hex_hash(i);
    float b = forbidden_hex_hash(i + vec2(1.0, 0.0));
    float c = forbidden_hex_hash(i + vec2(0.0, 1.0));
    float d = forbidden_hex_hash(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

void main() {
    vec4 base = texture(Sampler0, texCoord0) * vertexColor * ColorModulator;
    float glow = clamp(GlowStrength, 0.0, 1.5);
    float time = mod(VisualTime * clamp(FlowSpeed, 0.0, 3.0), 600.0);
    int mode = int(forbidden_hex_RayMode + 0.5);
    float light;
    float coverage;

    if (mode == 1) {
        // 命中瓦解点：放射裂光 + 脉动光环 + 颗粒感，中心一点亮核。
        vec2 p = texCoord0 * 2.0 - 1.0;
        float r = length(p);
        vec2 dir = r > 0.0001 ? p / r : vec2(1.0, 0.0);
        float angle = atan(p.y, p.x);
        // 扰动按方向向量取样，绕一圈是连续的，没有 atan 接缝。
        float warp = forbidden_hex_noise(dir * 2.3 + vec2(time * 1.7, -time * 1.1));
        float rays = pow(abs(cos(angle * 6.0 + warp * 2.0)), 18.0) * (1.0 - smoothstep(0.15, 0.95, r));
        float beat = 0.5 + 0.5 * sin(time * 11.0);
        float ring = exp(-forbidden_hex_sq((r - (0.58 + 0.06 * beat)) / 0.06));
        float grain = forbidden_hex_noise(p * 7.0 + vec2(time * 6.0, time * 4.3));
        float corePoint = exp(-r * r * 16.0);
        float bound = 1.0 - smoothstep(0.86, 1.0, r);
        light = corePoint + ring * (0.45 + 0.35 * grain);
        coverage = clamp(corePoint + ring * (0.55 + 0.45 * grain) + rays * 0.65, 0.0, 1.0) * bound;
        if (coverage < 0.004) discard;
    } else if (mode == 2) {
        // 杖端法印：外环 12 道旋转符刻，内细环，3 道辐条。
        vec2 p = texCoord0 * 2.0 - 1.0;
        float r = length(p);
        float angle = atan(p.y, p.x);
        // 越过接缝时 cells 跳 12（整数），取 fract 后连续。
        float cells = angle / forbidden_hex_TAU * 12.0;
        float seg = fract(cells + time * 0.35);
        float dash = smoothstep(0.08, 0.18, seg) * (1.0 - smoothstep(0.58, 0.68, seg));
        float outer = exp(-forbidden_hex_sq((r - 0.78) / 0.05));
        float inner = exp(-forbidden_hex_sq((r - 0.52) / 0.025));
        float spoke = pow(abs(cos(angle * 3.0 - time * 1.2)), 40.0)
                * smoothstep(0.1, 0.5, r) * (1.0 - smoothstep(0.52, 0.6, r));
        light = outer * dash + inner * 0.6;
        coverage = clamp(outer * (0.3 + 0.7 * dash) + inner * 0.7 + spoke * 0.5, 0.0, 1.0);
        if (coverage < 0.004) discard;
    } else {
        // 束体：亮芯 + 被噪声撕开边缘的束鞘，分段亮纹向外流。
        float side = abs(texCoord0.y * 2.0 - 1.0);
        float coord = texCoord0.x * 1.25 - time * 5.0;
        // 导数在 discard 之前、对未取 fract 的连续坐标求。
        float footprint = fwidth(coord);
        float resolution = 1.0 - smoothstep(0.2, 0.7, footprint);
        float bands = pow(0.5 + 0.5 * cos(forbidden_hex_TAU * coord), 6.0);
        float core = exp(-side * side * 22.0);
        float sheath = exp(-side * side * 3.2);
        float tear = forbidden_hex_noise(vec2(texCoord0.x * 2.6 - time * 8.0, side * 5.0 + time * 1.5));
        float fray = smoothstep(0.3, 0.95, side);
        float body = sheath * (1.0 - fray * (0.35 + 0.65 * tear));
        // 远处亮纹进入亚像素时淡成平均值，只保留主体。
        float stripe = mix(0.55, bands, resolution);
        light = core * (0.8 + 0.2 * stripe) + body * 0.25 * stripe;
        coverage = clamp(core + body * (0.35 + 0.4 * stripe), 0.0, 1.0);
        if (coverage < 0.004) discard;
    }

    vec3 color = mix(base.rgb, forbidden_hex_RAY_WHITE, clamp(light * glow, 0.0, 0.92));
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    float alpha = base.a * coverage * fog;
    if (alpha < 0.003) discard;
    fragColor = vec4(color, alpha);
}
