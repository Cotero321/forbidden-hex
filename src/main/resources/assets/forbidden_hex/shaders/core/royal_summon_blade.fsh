#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float GlowStrength;
uniform float forbidden_hex_BladeMode;
uniform float forbidden_hex_BladeFlow;
uniform float forbidden_hex_BladePulse;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

void main() {
    vec2 coord = texCoord0;
    float uvFootprintX = fwidth(coord.x);
    float uvFootprintY = fwidth(coord.y);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    float flow = clamp(forbidden_hex_BladeFlow, 0.05, 4.0);
    float pulse = clamp(forbidden_hex_BladePulse, 0.0, 1.5);
    float glow = clamp(GlowStrength, 0.0, 3.0);

    vec4 maskSample = texture(Sampler0, coord);

    if (forbidden_hex_BladeMode < 0.5) {
        float arcPos = clamp(coord.x, 0.0, 1.0);
        float edgePos = clamp(coord.y, 0.0, 1.0);
        float edgeAa = clamp(uvFootprintY * 0.75, 0.004, 0.035);
        float razor = 1.0 - smoothstep(0.025, 0.13 + edgeAa, abs(edgePos - 0.83));

        float shimmerCoord = fract(arcPos * 1.15 - VisualTime * flow * 0.68);
        float shimmerWave = 1.0 - smoothstep(0.04, 0.24, abs(shimmerCoord - 0.5));
        float catchBand = pulse > 0.01
            ? (1.0 - smoothstep(0.04, 0.22, abs(arcPos - clamp(pulse, 0.0, 1.0)))) * smoothstep(0.0, 0.25, pulse)
            : 0.0;

        vec3 coolPurple = vec3(0.325, 0.185, 0.565);
        vec3 royalTeal = vec3(0.240, 0.675, 0.715);
        vec3 cyanWhite = vec3(0.810, 0.975, 1.000);

        vec3 sheen = mix(coolPurple, royalTeal, smoothstep(0.18, 0.78, arcPos * 0.62 + edgePos * 0.52));
        sheen = mix(sheen, cyanWhite, clamp(razor * (0.58 + 0.30 * shimmerWave) + catchBand * 0.62, 0.0, 0.95));

        vec4 color = vec4(sheen * glow, maskSample.a * vertexColor.a) * ColorModulator;
        color.rgb = mix(color.rgb, color.rgb * (0.65 + 0.35 * vertexColor.rgb), 0.30);
        color.a *= (0.80 + 0.20 * shimmerWave + 0.28 * catchBand) * fog;
        if (color.a < 0.003) discard;
        fragColor = color;
        return;
    }

    if (forbidden_hex_BladeMode < 1.5) {
        float arcPos = clamp(coord.x, 0.0, 1.0);
        float freshness = clamp(coord.y, 0.0, 1.0);
        float wakeAge = 1.0 - freshness;

        float grainCoord = (arcPos * 3.8 + wakeAge * 2.2) * 5.0;
        float grainFootprint = uvFootprintX * 19.0 + uvFootprintY * 11.0;
        float grainMask = 1.0 - smoothstep(0.08, 0.34, grainFootprint);
        float grainLine = 1.0 - smoothstep(0.03, 0.10 + min(grainFootprint, 0.06), abs(fract(grainCoord + 0.5) - 0.5));
        float flowMod = 0.78 + 0.22 * sin(arcPos * 10.0 - wakeAge * 8.0 - VisualTime * flow * 3.6);

        vec3 deepViolet = vec3(0.231, 0.118, 0.361);
        vec3 courtPurple = vec3(0.376, 0.220, 0.640);
        vec3 freshTeal = vec3(0.320, 0.790, 0.795);
        vec3 tipCyan = vec3(0.750, 0.965, 0.995);

        vec3 wakeColor = mix(deepViolet, courtPurple, pow(max(freshness, 1.0e-4), 0.85));
        wakeColor = mix(wakeColor, freshTeal, smoothstep(0.45, 0.96, freshness) * (0.45 + 0.55 * arcPos));
        wakeColor = mix(wakeColor, tipCyan, grainLine * grainMask * smoothstep(0.58, 0.98, freshness) * 0.58);

        float tailFade = pow(max(freshness, 1.0e-4), 1.35);
        float edgeTaper = smoothstep(0.02, 0.14, arcPos) * (1.0 - smoothstep(0.93, 1.0, arcPos));
        vec4 color = vec4(wakeColor * glow, maskSample.a * tailFade * edgeTaper * flowMod * vertexColor.a) * ColorModulator;
        color.a *= fog;
        if (color.a < 0.003) discard;
        fragColor = color;
        return;
    }

    float tipAge = clamp(coord.x, 0.0, 1.0);
    float across = abs(coord.y - 0.5) * 2.0;
    float acrossAa = clamp(uvFootprintY * 1.50, 0.005, 0.045);
    float coreThread = 1.0 - smoothstep(0.10, 0.72 + acrossAa, across);
    float fade = pow(max(1.0 - tipAge, 1.0e-4), 1.45);
    vec3 threadColor = mix(vec3(0.388, 0.863, 0.804), vec3(0.840, 0.985, 1.000), (1.0 - across) * 0.68 + fade * 0.24);
    vec4 color = vec4(threadColor * glow, coreThread * fade * vertexColor.a) * ColorModulator;
    color.a *= fog;
    if (color.a < 0.003) discard;
    fragColor = color;
}