#version 150

// IV14 恶意收购：炼金药剂波。顶点复用 umbralib:energy。
// 模式（材质 forbidden_hex_WaveMode）：
//   0 浪体（SHADER_ALPHA 非加色）：U = 横向米数，V = 浪底 0 到浪尖 1。
//   1 残液（SHADER_ALPHA 非加色）：U = 横向米数，V = 距残液前沿的米数。
//   2 浪尖亮线（加色）：U = 沿浪线米数，V = 横向 0..1。
//   3 灰源光晕（加色）：同 2，更宽更柔。
// 横向边缘、近相机淡出与整体透明度写在顶点 alpha 里；这里只做连续的液面细节。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_WaveMode;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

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
    vec2 uv = texCoord0;
    float t = VisualTime * FlowSpeed;
    // 导数对连续坐标求，且在任何分支与丢弃之前。
    vec2 footprint = max(fwidth(uv), vec2(0.0001));
    vec4 tint = vertexColor * ColorModulator;
    vec3 base = tint.rgb;
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_WaveMode + 0.5);
    vec3 rgb;
    float alpha;

    if (mode == 0) {
        float v = clamp(uv.y, 0.0, 1.0);
        vec2 p = vec2(uv.x, v * 1.6);
        float swirl = forbidden_hex_noise(p * vec2(2.2, 3.0) + vec2(0.0, -t * 0.9));
        float foam = forbidden_hex_noise(p * 5.0 + vec2(t * 0.7, -t * 1.6));
        vec3 shade = base * 0.55;
        vec3 light = mix(base, vec3(1.0, 0.88, 0.97), 0.5);
        rgb = mix(shade, base, smoothstep(0.0, 0.55, v));
        rgb = mix(rgb, light, smoothstep(0.7, 0.98, v) * (0.55 + 0.45 * foam));
        // 上浮气泡：稀疏圆环，环宽不细于约 2.6 个像素足迹。
        vec2 cell = vec2(p.x * 2.6, p.y * 2.6 - t * 1.3);
        vec2 id = floor(cell);
        vec2 f = fract(cell) - 0.5;
        float seed = forbidden_hex_hash(id);
        vec2 jitter = (vec2(forbidden_hex_hash(id + 3.1), forbidden_hex_hash(id + 7.7)) - 0.5) * 0.4;
        float radius = 0.1 + 0.12 * forbidden_hex_hash(id + 1.9);
        float d = length(f - jitter);
        float aa = 2.6 * 2.6 * (footprint.x + footprint.y * 1.6);
        float bubble = (1.0 - smoothstep(0.0, aa + 0.03, abs(d - radius))) * step(0.58, seed)
                * smoothstep(0.08, 0.35, v);
        rgb = mix(rgb, light, bubble * 0.7);
        alpha = tint.a * (0.72 + 0.28 * swirl) * smoothstep(0.0, 0.2, v) * (1.0 - 0.35 * smoothstep(0.9, 1.0, v));
        alpha = max(alpha, tint.a * bubble * 0.8);
    } else if (mode == 1) {
        float ripple = forbidden_hex_noise(uv * vec2(1.8, 2.4) + vec2(t * 0.3, t * 0.5));
        float sheen = forbidden_hex_noise(uv * 6.0 - vec2(0.0, t * 0.8));
        rgb = mix(base * 0.6, base, ripple) + vec3(0.12) * smoothstep(0.7, 1.0, sheen);
        alpha = tint.a * (0.55 + 0.45 * ripple);
    } else if (mode == 2) {
        float across = (uv.y - 0.5) / 0.2;
        float core = exp(-across * across);
        float glint = smoothstep(0.62, 1.0, forbidden_hex_noise(vec2(uv.x * 2.8 - t * 2.4, 3.7)));
        rgb = mix(base, vec3(1.0), core * 0.55);
        alpha = tint.a * core * (0.7 + 0.6 * glint) * GlowStrength;
    } else if (mode == 3) {
        float across = (uv.y - 0.5) / 0.34;
        float core = exp(-across * across);
        rgb = base;
        alpha = tint.a * core * (0.8 + 0.2 * forbidden_hex_noise(vec2(uv.x * 1.2 - t, 1.3))) * GlowStrength;
    } else if (mode == 4) {
        // 狂暴头标：外环 + 三臂炼金漩涡 + 中心点；UV 0..1 方片。
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        float px = 2.0 * max(footprint.x, footprint.y);
        float ang = atan(p.y, p.x);
        float ring = 1.0 - smoothstep(0.055, 0.055 + px, abs(r - 0.8));
        float s = fract(ang / 6.2831853 * 3.0 + r * 1.4 - t * 0.6);
        float arm = (1.0 - smoothstep(0.1, 0.1 + px * 3.0, abs(s - 0.5))) * smoothstep(0.14, 0.22, r)
                * (1.0 - smoothstep(0.62, 0.68, r));
        float hub = 1.0 - smoothstep(0.13, 0.13 + px, r);
        float cover = max(max(ring, arm), hub);
        rgb = mix(base * 0.62, vec3(1.0, 0.9, 0.98), clamp(ring * 0.55 + hub * 0.8, 0.0, 1.0));
        alpha = tint.a * cover;
    } else {
        // 药剂溅射：参差边缘的液面圆盘 + 七瓣外溅液滴；UV 0..1 方片。
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        float px = 2.0 * max(footprint.x, footprint.y);
        float ang = atan(p.y, p.x);
        float edge = 0.55 + 0.22 * forbidden_hex_noise(vec2(ang * 2.4 + 9.0, 2.0));
        float body = 1.0 - smoothstep(edge - 0.04, edge + px, r);
        float lobe = pow(max(0.0, cos(ang * 7.0 + 1.3)), 8.0);
        float drop = (1.0 - smoothstep(0.0, 0.07 + px, abs(r - edge - 0.2))) * lobe;
        rgb = mix(base * 0.55, base, smoothstep(0.0, edge, r));
        rgb = mix(rgb, vec3(1.0, 0.88, 0.97), smoothstep(edge - 0.12, edge, r) * body * 0.5);
        alpha = tint.a * max(body * (0.6 + 0.4 * smoothstep(0.2, edge, r)), drop);
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}
