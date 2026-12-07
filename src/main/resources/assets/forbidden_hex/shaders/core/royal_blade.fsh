#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float forbidden_hex_BladeGrain;
uniform float forbidden_hex_BladeDrift;
uniform float forbidden_hex_BladeSweep;
uniform float forbidden_hex_BladeConverge;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

void main() {
    // U follows the cutting edge (0=root, 1=tip). V is sample freshness or blade width (1=cutting edge).
    float u = texCoord0.x;
    float fresh = clamp(texCoord0.y, 0.0, 1.0);
    float grainCoord = 3.4 * u - 1.45 * fresh + 0.10 * sin(u * 13.0 + fresh * 8.0);
    float footprint = fwidth(grainCoord);
    float resolution = 1.0 - smoothstep(0.075, 0.33, footprint);
    float lineDistance = abs(fract(grainCoord + 0.5) - 0.5);
    float grain = 1.0 - smoothstep(0.030, 0.089 + min(footprint, 0.065), lineDistance);

    // Keep silver mostly near the new cut and let older samples hold their cool purple tone.
    float sweep = abs(fract(u - VisualTime * clamp(forbidden_hex_BladeDrift, 0.0, 2.0) + 0.5) - 0.5);
    float flash = 1.0 - smoothstep(0.04, 0.28, sweep);
    float sheen = grain * resolution * smoothstep(0.42, 0.95, fresh) * (0.44 + 0.56 * flash);

    vec4 sampleTex = texture(Sampler0, texCoord0);
    vec4 color = sampleTex * vertexColor * ColorModulator;
    color.rgb = mix(color.rgb, vec3(0.91, 0.83, 1.0), sheen * clamp(forbidden_hex_BladeGrain, 0.0, 0.7));

    // Intro deterministic root-to-tip soul-fire ignition band (28-80t).
    float introSweep = clamp(forbidden_hex_BladeSweep, 0.0, 1.25);
    if (introSweep > 0.001) {
        float bandDist = abs(u - clamp(introSweep, 0.0, 1.0));
        float bandAa = clamp(fwidth(u) * 0.75, 0.004, 0.035);
        float coreBand = 1.0 - smoothstep(0.025, 0.11 + bandAa, bandDist);
        float rimMask = smoothstep(0.30, 0.88, fresh);
        float tipGlint = smoothstep(0.84, 0.99, u) * smoothstep(0.82, 1.0, introSweep) * rimMask;
        vec3 soulCyan = vec3(0.46, 0.93, 0.96);
        vec3 whiteHot = vec3(0.93, 0.99, 1.0);
        color.rgb = mix(color.rgb, soulCyan, coreBand * rimMask * 0.68);
        color.rgb = mix(color.rgb, whiteHot, clamp(tipGlint * 0.85 + coreBand * grain * 0.35, 0.0, 1.0));
    }

    // Intro dual-pillar reflection convergence on the outer arc (56-80t tip close-up).
    float converge = clamp(forbidden_hex_BladeConverge, 0.0, 1.0);
    if (converge > 0.001) {
        float halfGap = mix(0.24, 0.012, smoothstep(0.0, 1.0, converge));
        float lineCenter = 0.72;
        float dUpper = abs(fresh - (lineCenter + halfGap));
        float dLower = abs(fresh - (lineCenter - halfGap));
        float vAa = clamp(fwidth(fresh) * 0.75, 0.004, 0.03);
        float dualLine = max(
            1.0 - smoothstep(0.012, 0.036 + vAa, dUpper),
            1.0 - smoothstep(0.012, 0.036 + vAa, dLower)
        );
        float arcEnvelope = smoothstep(0.18, 0.45, u) * (1.0 - smoothstep(0.96, 1.0, u));
        float mergedBoost = smoothstep(0.82, 1.0, converge) * (1.0 - smoothstep(0.015, 0.055 + vAa, abs(fresh - lineCenter)));
        vec3 reflectTint = mix(vec3(0.39, 0.86, 0.84), vec3(0.92, 0.99, 1.0), mergedBoost);
        color.rgb = mix(color.rgb, reflectTint, clamp((dualLine * 0.65 + mergedBoost * 0.55) * arcEnvelope, 0.0, 0.92));
    }

    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    color.a *= fog;
    if (color.a < 0.003) discard;
    fragColor = color;
}
