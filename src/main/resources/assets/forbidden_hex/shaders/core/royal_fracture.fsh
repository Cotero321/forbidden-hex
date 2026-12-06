#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float GlowStrength;
uniform float forbidden_hex_FissureDensity;
uniform float forbidden_hex_FissureScroll;
uniform float forbidden_hex_CourtFlameMode;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

float forbidden_hex_splinter(float cell) {
    return fract(sin(cell * 127.1 + 13.7) * 43758.5453);
}

void main() {
    vec2 uv = texCoord0;
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);

    // Mode 1 keeps the doorway prelude. Mode 2 preserves the whole textured flame in the wide court shot.
    if (forbidden_hex_CourtFlameMode >= 0.5) {
        float swaySpeed = max(forbidden_hex_FissureScroll, 0.20) * 6.2831853;
        float height = clamp(1.0 - uv.y, 0.0, 1.0);
        float sway = (0.065 * sin(VisualTime * swaySpeed + height * 5.2) + 0.03 * cos(VisualTime * swaySpeed * 1.45 - height * 8.0)) * height;
        vec2 flameUv = vec2(clamp(uv.x + sway, 0.0, 1.0), uv.y);
        vec4 sampleTex = texture(Sampler0, flameUv);
        if (forbidden_hex_CourtFlameMode >= 1.5) {
            vec4 color = sampleTex * vertexColor * ColorModulator;
            color.rgb *= clamp(GlowStrength, 0.0, 2.0);
            color.a *= fog;
            if (color.a < 0.003) discard;
            fragColor = color;
            return;
        }
        float lateral = abs(flameUv.x - 0.5) * 2.0;
        float taper = mix(0.92, 0.24, smoothstep(0.10, 0.98, height));
        float edgeAa = clamp(fwidth(lateral) * 0.65, 0.01, 0.08);
        float body = 1.0 - smoothstep(max(0.0, taper - 0.16), taper + edgeAa, lateral);
        float baseFade = smoothstep(0.0, 0.14, height) * (1.0 - smoothstep(0.84, 1.0, height));
        float lick = 0.78 + 0.22 * sin(height * 9.5 - VisualTime * swaySpeed * 1.35 + uv.x * 4.0);
        vec3 rootTeal = vec3(0.14, 0.48, 0.51);
        vec3 midCyan = vec3(0.31, 0.89, 0.82);
        vec3 tipWhite = vec3(0.76, 0.97, 1.0);
        vec3 grad = mix(rootTeal, midCyan, smoothstep(0.08, 0.62, height));
        grad = mix(grad, tipWhite, smoothstep(0.60, 0.96, height) * (1.0 - smoothstep(0.0, 0.55, lateral)));
        vec4 color = sampleTex * vertexColor * ColorModulator;
        color.rgb = mix(color.rgb, color.rgb * grad * 1.18, 0.72) * clamp(GlowStrength, 0.0, 2.0);
        color.a *= body * baseFade * lick * fog;
        if (color.a < 0.003) discard;
        fragColor = color;
        return;
    }

    float along = uv.x * clamp(forbidden_hex_FissureDensity, 1.0, 18.0);
    float cell = floor(along);
    float f = fract(along);
    float join = mix(0.23, 0.71, forbidden_hex_splinter(cell + 67.0));
    float start = mix(-0.18, 0.18, forbidden_hex_splinter(cell));
    float inner = mix(-0.23, 0.23, forbidden_hex_splinter(cell + 41.0));
    float end = mix(-0.18, 0.18, forbidden_hex_splinter(cell + 1.0));
    float vein = f < join ? mix(start, inner, f / join) : mix(inner, end, (f - join) / (1.0 - join));
    float y = uv.y - 0.5;
    float crease = abs(y - vein);
    // Keep the silver grain from strobing as the ribbon recedes to subpixel size.
    float aliasWidth = clamp(fwidth(crease) * 0.55, 0.005, 0.040);
    float cut = 1.0 - smoothstep(0.020, 0.046 + aliasWidth, crease);
    float shoulder = (1.0 - smoothstep(0.051, 0.17, crease)) * 0.25;

    float branchLength = mix(0.15, 0.26, forbidden_hex_splinter(cell + 107.0));
    float branchAge = clamp((f - join) / branchLength, 0.0, 1.0);
    float branchEnd = inner + (forbidden_hex_splinter(cell + 79.0) > 0.5 ? 0.22 : -0.22);
    float branchDistance = abs(y - mix(inner, branchEnd, branchAge));
    float branch = step(join, f) * (1.0 - smoothstep(0.36, 1.0, branchAge));
    branch *= (1.0 - smoothstep(0.013, 0.045, branchDistance)) * 0.60;

    float travel = fract(uv.x * 1.20 - VisualTime * clamp(forbidden_hex_FissureScroll, 0.0, 2.0));
    float pulse = 0.63 + (1.0 - smoothstep(0.03, 0.26, abs(travel - 0.50))) * 0.37;
    float lip = 1.0 - smoothstep(0.31, 0.49, abs(y));
    float endFade = smoothstep(0.0, 0.10, uv.x) * (1.0 - smoothstep(0.91, 1.0, uv.x));
    vec4 color = texture(Sampler0, uv) * vertexColor * ColorModulator;
    color.a *= max(cut + shoulder * (1.0 - cut), branch) * pulse * lip * endFade * fog;
    if (color.a < 0.003) discard;
    float grain = (1.0 - smoothstep(0.006, 0.024 + aliasWidth, crease)) * cut;
    color.rgb = mix(color.rgb, vec3(0.82, 0.73, 0.96), grain * (pulse - 0.63) * 1.12);
    color.rgb *= clamp(GlowStrength, 0.0, 2.0);
    fragColor = color;
}
