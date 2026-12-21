#version 150

// II11 碎盾连刺：壤墨石刺。顶点复用 forbidden_hex:energy。
// 模式（材质 forbidden_hex_SplinterMode）；0/2 走 SHADER_ALPHA 非加色，1/3/4 走加色：
//   0 刺体：U = 根 0 到尖 1，V = 横向 0..1；两面明暗、石纹、暗裂。
//   1 刺亮边：同 0 的条带略宽，只亮两侧边与刺尖。
//   2 命中裂纹：面向相机方片，7 道放射裂纹 + 中心凹坑（暗色）。
//   3 冲击小环：面向相机方片，参差环 0.85 + 碎尘。
//   4 盾面贴片：朝施法者的方片，蜂窝纹 + 5 道放射碎裂 + 中心闪。
// 成形、淡出与近相机淡出写在顶点 alpha 里。
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_SplinterMode;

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
    vec3 warm = vec3(1.0, 0.92, 0.78);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    int mode = int(forbidden_hex_SplinterMode + 0.5);
    vec3 rgb = base;
    float alpha;

    if (mode == 0) {
        float along = clamp(uv.x, 0.0, 1.0);
        float across = (uv.y - 0.5) * 2.0;
        float facet = mix(0.55, 1.05, smoothstep(-0.25, 0.25, across));
        float grain = forbidden_hex_noise(vec2(along * 14.0, uv.y * 4.0));
        float crack = smoothstep(0.82, 0.9, forbidden_hex_noise(vec2(along * 6.0, uv.y * 2.0 + 9.0)));
        rgb = base * facet * (0.8 + 0.35 * grain) * (1.0 - 0.45 * crack);
        alpha = tint.a * (1.0 - smoothstep(0.82, 1.0, abs(across)));
    } else if (mode == 1) {
        float along = clamp(uv.x, 0.0, 1.0);
        float across = clamp(abs(uv.y - 0.5) * 2.0, 0.0, 1.0);
        float rimTerm = (1.0 - across) / 0.18;
        float rimLine = exp(-(rimTerm * rimTerm));
        float tipGlow = smoothstep(0.75, 1.0, along) * exp(-across * across * 3.0);
        float shimmer = 0.7 + 0.3 * forbidden_hex_noise(vec2(along * 10.0 - t * 4.0, 2.0));
        rgb = mix(base, warm, 0.5);
        alpha = tint.a * clamp(rimLine * 0.8 + tipGlow, 0.0, 1.0) * shimmer
                * (1.0 - smoothstep(0.96, 1.0, across)) * GlowStrength;
    } else if (mode == 2) {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        vec2 dir = p / max(r, 0.0001);
        float turns = atan(p.y, p.x) / forbidden_hex_TAU * 7.0;
        // 7 为整数：fract 后在 ±π 处连续；接缝落在两道裂纹之间。
        float k = fract(turns + 0.2 * forbidden_hex_noise(dir * 2.0 + vec2(r * 3.0, 0.0)));
        float aw = px / max(r, 0.05) / forbidden_hex_TAU * 7.0;
        float crackLine = 1.0 - smoothstep(0.035, 0.035 + aw, abs(k - 0.5));
        float reach = 0.55 + 0.35 * forbidden_hex_hash(vec2(floor(turns + 3.5), 5.0));
        float cracks = crackLine * (1.0 - smoothstep(reach - 0.1, reach, r));
        float pit = 1.0 - smoothstep(0.12, 0.22, r);
        rgb = base * 0.3;
        alpha = tint.a * clamp(cracks + pit * 0.8, 0.0, 1.0);
    } else if (mode == 3) {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        vec2 dir = p / max(r, 0.0001);
        float jag = 0.04 * (forbidden_hex_noise(dir * 3.0 + vec2(t, 2.0)) - 0.5);
        float ring = 1.0 - smoothstep(0.04, 0.04 + px, abs(r - 0.85 - jag));
        float dust = smoothstep(0.78, 0.92, forbidden_hex_noise(p * 9.0))
                * smoothstep(0.3, 0.8, r) * (1.0 - smoothstep(0.8, 0.95, r));
        rgb = mix(base, warm, 0.55);
        alpha = tint.a * clamp(ring + dust * 0.5, 0.0, 1.0) * (1.0 - smoothstep(0.96, 1.0, r)) * GlowStrength;
    } else {
        vec2 p = uv * 2.0 - 1.0;
        float r = length(p);
        vec2 hs = vec2(1.0, 1.7320508);
        vec2 q = p * 3.5;
        vec4 hc = floor(vec4(q, q - vec2(0.5, 1.0)) / hs.xyxy) + 0.5;
        vec4 hv = vec4(q - hc.xy * hs, q - (hc.zw + 0.5) * hs);
        vec2 cell = dot(hv.xy, hv.xy) < dot(hv.zw, hv.zw) ? hv.xy : hv.zw;
        vec2 ac = abs(cell);
        float hd = max(dot(ac, normalize(hs)), ac.x);
        float qpx = px * 3.5;
        float hexEdge = smoothstep(0.45 - qpx, 0.5 - qpx * 0.5, hd);
        float k = fract(atan(p.y, p.x) / forbidden_hex_TAU * 5.0 + 0.1);
        float aw = px / max(r, 0.05) / forbidden_hex_TAU * 5.0;
        float shatter = (1.0 - smoothstep(0.03, 0.03 + aw, abs(k - 0.5))) * smoothstep(0.1, 0.2, r);
        float disc = 1.0 - smoothstep(0.7, 1.0, r);
        float flash = exp(-r * r * 6.0) * 0.4;
        rgb = mix(base, vec3(1.0, 0.95, 0.85), 0.45 + 0.3 * shatter);
        alpha = tint.a * clamp((hexEdge * 0.55 + shatter * 0.9) * disc + flash, 0.0, 1.0) * GlowStrength;
    }

    alpha = clamp(alpha * fog, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = vec4(rgb, alpha);
}