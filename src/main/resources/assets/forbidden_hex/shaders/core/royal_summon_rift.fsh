#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float GlowStrength;
uniform float forbidden_hex_SummonMode;
uniform float forbidden_hex_TearIntensity;
uniform float forbidden_hex_SwirlSpeed;
uniform float forbidden_hex_RiftOpen;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

float forbidden_hex_hash(float seed) {
    return fract(sin(seed * 127.1 + 19.3) * 43758.5453);
}

void main() {
    vec2 coord = texCoord0;
    vec2 coordDx = dFdx(coord);
    vec2 coordDy = dFdy(coord);
    float coordFootprintY = fwidth(coord.y);
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    float speed = clamp(forbidden_hex_SwirlSpeed, 0.05, 4.0);
    float tear = clamp(forbidden_hex_TearIntensity, 0.0, 2.5);
    float openAmount = clamp(forbidden_hex_RiftOpen, 0.0, 1.5);
    float glow = clamp(GlowStrength, 0.0, 3.0);

    if (forbidden_hex_SummonMode < 0.5) {
        vec4 maskSample = textureGrad(Sampler0, coord, coordDx, coordDy);
        vec2 centered = coord * 2.0 - 1.0;
        vec2 stretched = vec2(centered.x * 1.42, centered.y);
        float radial = length(stretched);
        float angle = atan(stretched.y, stretched.x);
        float swirlWave = 0.5 + 0.5 * sin(angle * 3.0 - radial * 9.5 + VisualTime * speed * 3.4);
        float innerDepth = smoothstep(0.08, 0.92, radial);

        vec3 abyssCore = vec3(0.024, 0.012, 0.056);
        vec3 deepViolet = vec3(0.110, 0.048, 0.230);
        vec3 edgeViolet = vec3(0.355, 0.185, 0.640);

        float rimBand = smoothstep(0.28, 0.86, maskSample.a) * (1.0 - smoothstep(0.84, 0.99, maskSample.a));
        vec3 coreColor = mix(abyssCore, deepViolet, innerDepth * (0.46 + 0.34 * swirlWave));
        coreColor = mix(coreColor, edgeViolet, rimBand * (0.52 + 0.28 * tear));
        coreColor = mix(coreColor, vertexColor.rgb * maskSample.rgb, 0.26);

        vec4 color = vec4(coreColor * ColorModulator.rgb, maskSample.a * vertexColor.a * ColorModulator.a);
        color.a *= clamp(0.68 + 0.32 * openAmount, 0.0, 1.0) * fog;
        if (color.a < 0.003) discard;
        fragColor = color;
        return;
    }

    if (forbidden_hex_SummonMode < 1.5) {
        vec2 scrollCoord = vec2(fract(coord.x - VisualTime * speed * 0.14), coord.y);
        vec4 maskSample = textureGrad(Sampler0, scrollCoord, coordDx, coordDy);

        float segmentCoord = fract(coord.x) * 14.0;
        float segmentIndex = mod(floor(segmentCoord), 14.0);
        float nextSegmentIndex = mod(segmentIndex + 1.0, 14.0);
        float segmentFrac = fract(segmentCoord);
        float joinPoint = mix(0.24, 0.74, forbidden_hex_hash(segmentIndex + 17.0));
        float offsetStart = mix(-0.14, 0.14, forbidden_hex_hash(segmentIndex));
        float offsetMid = mix(-0.18, 0.18, forbidden_hex_hash(segmentIndex + 43.0));
        float offsetEnd = mix(-0.14, 0.14, forbidden_hex_hash(nextSegmentIndex));
        float jaggedCenter = segmentFrac < joinPoint
            ? mix(offsetStart, offsetMid, segmentFrac / joinPoint)
            : mix(offsetMid, offsetEnd, (segmentFrac - joinPoint) / (1.0 - joinPoint));

        float ridgeTarget = 0.70 + jaggedCenter * 0.42 * tear;
        float ridgeDist = abs(coord.y - ridgeTarget);
        float antiAlias = clamp(coordFootprintY * 0.90, 0.005, 0.045);
        float cyanLip = 1.0 - smoothstep(0.025, 0.088 + antiAlias, ridgeDist);
        float violetShoulder = smoothstep(0.10, ridgeTarget - 0.02, coord.y) * (1.0 - smoothstep(ridgeTarget + 0.02, 0.94, coord.y));

        float travelWave = 0.72 + 0.28 * sin(coord.x * 18.8495 - VisualTime * speed * 4.2);
        vec3 outerPurple = vec3(0.494, 0.290, 0.851);
        vec3 innerCyan = vec3(0.388, 0.863, 0.804);
        vec3 razorWhite = vec3(0.815, 0.980, 1.000);

        vec3 tearColor = mix(outerPurple, innerCyan, clamp(cyanLip * 0.88 + 0.12 * travelWave, 0.0, 1.0));
        tearColor = mix(tearColor, razorWhite, cyanLip * (0.48 + 0.34 * travelWave));

        float rimShape = max(maskSample.a * 0.86, max(cyanLip * 0.96, violetShoulder * 0.62));
        float borderFade = smoothstep(0.02, 0.10, coord.y) * (1.0 - smoothstep(0.88, 0.97, coord.y));
        vec4 color = vec4(tearColor * glow, rimShape * borderFade * vertexColor.a) * ColorModulator;
        color.rgb = mix(color.rgb, color.rgb * (0.55 + 0.45 * vertexColor.rgb), 0.35);
        color.a *= clamp(0.65 + 0.35 * openAmount, 0.0, 1.0) * fog;
        if (color.a < 0.003) discard;
        fragColor = color;
        return;
    }

    if (forbidden_hex_SummonMode < 2.5) {
        vec4 maskSample = textureGrad(Sampler0, coord, coordDx, coordDy);
        float streamPhase = fract(coord.x * 2.2 - VisualTime * speed * 0.95);
        float streak = 0.62 + 0.38 * (1.0 - smoothstep(0.06, 0.34, abs(streamPhase - 0.5)));
        float filamentDist = abs(coord.y - (0.72 - 0.04 * coord.x));
        float filamentAa = clamp(coordFootprintY * 0.85, 0.004, 0.035);
        float filament = 1.0 - smoothstep(0.018, 0.072 + filamentAa, filamentDist);

        vec3 royalViolet = vec3(0.345, 0.192, 0.620);
        vec3 courtPurple = vec3(0.545, 0.340, 0.875);
        vec3 cyanEdge = vec3(0.410, 0.870, 0.835);

        vec3 armColor = mix(royalViolet, courtPurple, clamp(coord.x * 0.75 + 0.25 * streak, 0.0, 1.0));
        armColor = mix(armColor, cyanEdge, filament * (0.58 + 0.32 * streak));

        float endFade = smoothstep(0.02, 0.16, coord.x) * (1.0 - smoothstep(0.78, 0.98, coord.x));
        vec4 color = vec4(armColor * glow, maskSample.a * streak * endFade * vertexColor.a) * ColorModulator;
        color.a *= fog;
        if (color.a < 0.003) discard;
        fragColor = color;
        return;
    }

    vec4 pulseSample = textureGrad(Sampler0, coord, coordDx, coordDy);
    vec2 radialVec = coord * 2.0 - 1.0;
    float radius = length(radialVec);
    float ringAngle = atan(radialVec.y, radialVec.x);
    float harmonic = 0.84 + 0.16 * sin(ringAngle * 4.0 + VisualTime * speed * 5.0);
    float coreBoost = 1.0 - smoothstep(0.0, 0.58, radius);

    vec4 color = pulseSample * vertexColor * ColorModulator;
    vec3 coolHighlight = vec3(0.765, 0.965, 1.000);
    color.rgb = mix(color.rgb, coolHighlight, clamp(coreBoost * 0.38 + pulseSample.a * 0.24 * tear, 0.0, 0.72));
    color.rgb *= glow * harmonic;
    color.a *= fog;
    if (color.a < 0.003) discard;
    fragColor = color;
}