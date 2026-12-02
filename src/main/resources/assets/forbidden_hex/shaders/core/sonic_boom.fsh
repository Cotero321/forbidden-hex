#version 150

// II01 音爆：飓墨声压束。顶点复用 umbralib:energy。全部加色。
// 模式（材质 forbidden_hex_BoomMode）：
//   0 声压束：面向相机条带，U = 沿线米数，V = 横向 0..1；中空压力管（两侧亮、中间淡）+ 沿束推进的压缩纹。
//   1 冲击环：垂直于束的方片，UV 0..1；主环 0.85 + 内侧两道余波 + 气浪碎纹。
//   2 墙面贴片：贴墙方片；同心声纹 3 圈 + 7 道放射震纹 + 中心压痕亮斑。
//   3 出口气爆：面向相机方片；锥形喷口光 + 外环 0.8。
// 成形、淡出与近相机淡出写在顶点 alpha 里。

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_BoomMode;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

const float forbidden_hex_TAU = 6.2831853;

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
    float px = 2.0 * max(footprint.x, footprint.y);
    vec4 tint = vertexColor * ColorModulator;
    vec3 base = tint.rgb;
    vec3 pale = vec3(0.88, 0.97, 1.0);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_BoomMode + 0.5);
    vec3 rgb = base;
    float alpha;

    if (mode == 0) {
        float across = clamp(abs(uv.y - 0.5) * 2.0, 0.0, 1.0);
        float wd = (across - 0.78) / 0.16;
        float wall = exp(-wd * wd);
        float fill = 0.18 * (1.0 - across * across);
        // 压缩纹：每米约 2.5 道，沿束向前推进（U 为米数，速度约 6 格/t 的视觉近似）。
        float wave = 0.5 + 0.5 * sin((uv.x * 2.5 - t * 18.0) * forbidden_hex_TAU);
        float bands = smoothstep(0.55, 0.95, wave) * (1.0 - across) * 0.6;
        float grain = 0.75 + 0.25 * forbidden_hex_noise(vec2(uv.x * 4.0 - t * 10.0, uv.y * 6.0));
        rgb = mix(base, pale, clamp(wall * 0.5 + bands * 0.4, 0.0, 1.0));
        alpha = tint.a * clamp(wall * 0.7 + fill + bands, 0.0, 1.0) * grain
                * (1.0 - smoothstep(0.92, 1.0, across)) * GlowStrength;
    } else if (mode == 1) {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        vec2 dir = p / max(r, 0.0001);
        float jag = 0.025 * (forbidden_hex_noise(dir * 4.0 + vec2(t * 3.0, 1.0)) - 0.5);
        float ring = 1.0 - smoothstep(0.03, 0.03 + px, abs(r - 0.85 - jag));
        float hd = (r - 0.85) / 0.08;
        float halo = exp(-hd * hd) * 0.45;
        float echo = (1.0 - smoothstep(0.015, 0.015 + px, abs(r - 0.68))) * 0.45
                + (1.0 - smoothstep(0.012, 0.012 + px, abs(r - 0.52))) * 0.22;
        float shred = smoothstep(0.7, 0.9, forbidden_hex_noise(dir * 7.0 + vec2(r * 4.0, t)))
                * smoothstep(0.45, 0.75, r) * (1.0 - smoothstep(0.85, 0.95, r));
        rgb = mix(base, pale, clamp(ring * 0.6, 0.0, 1.0));
        alpha = tint.a * clamp(ring + halo + echo + shred * 0.35, 0.0, 1.0)
                * (1.0 - smoothstep(0.96, 1.0, r)) * GlowStrength;
    } else if (mode == 2) {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        vec2 dir = p / max(r, 0.0001);
        float rings = 0.0;
        for (int i = 0; i < 3; i++) {
            float rr = fract(0.25 + float(i) / 3.0 + t * 0.9) * 0.9;
            rings += (1.0 - smoothstep(0.02, 0.02 + px, abs(r - rr))) * (1.0 - rr / 0.9);
        }
        // 7 为整数：fract 后在 ±π 处连续；扰动取自连续的 dir。
        float k = fract(atan(p.y, p.x) / forbidden_hex_TAU * 7.0 + 0.15 * forbidden_hex_noise(dir * 2.0 + r * 3.0));
        float aw = px / max(r, 0.05) / forbidden_hex_TAU * 7.0;
        float reach = 0.6 + 0.3 * forbidden_hex_noise(dir * 1.5 + 4.0);
        float cracks = (1.0 - smoothstep(0.03, 0.03 + aw, abs(k - 0.5)))
                * smoothstep(0.12, 0.22, r) * (1.0 - smoothstep(reach - 0.1, reach, r));
        float dent = exp(-r * r * 18.0);
        rgb = mix(base, pale, clamp(dent + cracks * 0.4, 0.0, 1.0));
        alpha = tint.a * clamp(rings * 0.7 + cracks * 0.8 + dent * 0.9, 0.0, 1.0)
                * (1.0 - smoothstep(0.9, 1.0, r)) * GlowStrength;
    } else {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        float core = exp(-r * r * 9.0);
        float ring = (1.0 - smoothstep(0.04, 0.04 + px, abs(r - 0.8))) * 0.7;
        float ripple = (0.5 + 0.5 * sin((r * 6.0 - t * 14.0) * forbidden_hex_TAU))
                * smoothstep(0.2, 0.4, r) * (1.0 - smoothstep(0.6, 0.8, r)) * 0.25;
        rgb = mix(base, pale, core * 0.7);
        alpha = tint.a * clamp(core + ring + ripple, 0.0, 1.0) * (1.0 - smoothstep(0.92, 1.0, r)) * GlowStrength;
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}