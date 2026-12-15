#version 150

// IV11 魂魄出窍：星色魂丝 / 魂焰 / 星环。顶点复用 forbidden_hex:energy。
// UV 约定（由 AncientImperiusVisual 写入）：
//   模式0 丝线：U = 沿长度的米数，V = 横向 0..1。
//   模式1 魂焰：U = 横向 0..1，V = 自下而上 0..1。
//   模式2 星环：U = 径向 0(内)..1(外)，V = 沿环连续的星位坐标（每 1.0 一颗星）。
// 8 tick 大脉冲与淡入淡出写在顶点色里，这里只做连续的细节。

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform mat4 ProjMat;
uniform float forbidden_hex_FadeDistance;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float FlowSpeed;
uniform float GlowStrength;
uniform float forbidden_hex_SoulMode;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

const vec3 SOUL_WHITE = vec3(0.902, 0.878, 1.0);

float hash(float n) {
    return fract(sin(n * 127.1) * 43758.5453);
}

void main() {
    vec4 base = texture(Sampler0, texCoord0) * vertexColor * ColorModulator;
    float glow = clamp(GlowStrength, 0.0, 1.5);
    float time = VisualTime * clamp(FlowSpeed, 0.0, 3.0);
    int mode = int(forbidden_hex_SoulMode + 0.5);
    float light;
    float coverage;

    if (mode == 1) {
        // 魂焰：上尖下圆的轮廓，内部向上流动的条带。
        float x = texCoord0.x * 2.0 - 1.0;
        float h = clamp(texCoord0.y, 0.0, 1.0);
        float wobble = 0.09 * sin(h * 9.0 - time * 6.0) * h;
        float width = 0.92 * pow(max(1.0 - h, 0.0), 0.72) * smoothstep(-0.04, 0.24, h);
        float d = abs(x - wobble) - width;
        float edge = clamp(fwidth(d), 0.02, 0.2);
        coverage = 1.0 - smoothstep(-edge, edge, d);
        if (coverage < 0.005) discard;
        float inner = 1.0 - clamp(abs(x - wobble) / max(width, 0.001), 0.0, 1.0);
        float bands = 0.5 + 0.5 * sin(h * 14.0 - time * 9.0 + x * 3.0);
        light = inner * inner * (0.55 + 0.35 * bands) * (1.0 - 0.45 * h);
        coverage *= 0.42 + 0.58 * inner;
    } else if (mode == 2) {
        // 星环：柔化的环身加沿环闪烁的星点。
        float radial = abs(texCoord0.x * 2.0 - 1.0);
        float body = 1.0 - smoothstep(0.35, 1.0, radial);
        float cell = floor(texCoord0.y);
        vec2 f = vec2(fract(texCoord0.y) - 0.5, (texCoord0.x - 0.5) * 0.55);
        float twinkle = 0.55 + 0.45 * sin(time * 4.0 + hash(cell) * 6.2831853);
        float footprint = fwidth(texCoord0.y);
        float resolution = 1.0 - smoothstep(0.25, 0.8, footprint);
        float star = (1.0 - smoothstep(0.05, 0.22 + min(footprint, 0.2), length(f))) * twinkle * resolution;
        light = body * 0.30 + star * 0.85;
        coverage = clamp(body * 0.62 + star, 0.0, 1.0);
        if (coverage < 0.004) discard;
    } else {
        // 丝线：亮芯 + 外晕，沿长度方向连续流动（固定 0.8 米一纹）。
        float side = abs(texCoord0.y * 2.0 - 1.0);
        float core = exp(-side * side * 6.0);
        float halo = (1.0 - side) * (1.0 - side) * 0.6;
        float coord = texCoord0.x / 0.8 - time * 1.6;
        float footprint = fwidth(coord);
        float resolution = 1.0 - smoothstep(0.15, 0.6, footprint);
        float stream = pow(0.5 + 0.5 * cos(6.2831853 * coord), 4.0);
        light = core * (0.55 + 0.45 * stream * resolution);
        coverage = clamp(light + halo, 0.0, 1.0);
        if (coverage < 0.004) discard;
    }

    vec3 color = mix(base.rgb, SOUL_WHITE, clamp(light * glow, 0.0, 0.88));
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    float alpha = base.a * coverage * fog;
    if (forbidden_hex_FadeDistance > 0.0) {
        ivec2 pixel = ivec2(gl_FragCoord.xy);
        float scene = texelFetch(Sampler1, pixel, 0).r;
        if (scene < 1.0) {
            vec2 xy = gl_FragCoord.xy * 2.0 / vec2(textureSize(Sampler1, 0)) - 1.0;
            mat4 fromClip = inverse(ProjMat);
            vec4 surface = fromClip * vec4(xy, scene * 2.0 - 1.0, 1.0);
            vec4 ribbon = fromClip * vec4(xy, gl_FragCoord.z * 2.0 - 1.0, 1.0);
            if (surface.w > 0.0 && ribbon.w > 0.0) {
                float gap = ribbon.z / ribbon.w - surface.z / surface.w;
                alpha *= smoothstep(0.0, forbidden_hex_FadeDistance, gap);
            }
        }
    }
    if (alpha < 0.003) discard;
    fragColor = vec4(color, alpha);
}
