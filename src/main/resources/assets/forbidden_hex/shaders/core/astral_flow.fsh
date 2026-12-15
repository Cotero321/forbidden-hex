#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D forbidden_hex_Noise;
uniform sampler2D forbidden_hex_Ramp;
uniform sampler2D forbidden_hex_Flipbook;
uniform mat4 ProjMat;
uniform mat4 forbidden_hex_LightPosition;
uniform mat4 forbidden_hex_LightColor;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float forbidden_hex_FadeDistance;
uniform float forbidden_hex_Strength;
uniform float forbidden_hex_Dissolve;
uniform float forbidden_hex_Border;
uniform float forbidden_hex_NoiseStrength;
uniform float forbidden_hex_FlowSpeed;
uniform float forbidden_hex_Polar;
uniform float forbidden_hex_Fresnel;
uniform float forbidden_hex_RampStrength;
uniform float forbidden_hex_FrameRate;
uniform float forbidden_hex_FlipStrength;

in vec4 forbidden_hex_Color;
in vec3 forbidden_hex_Position;
in vec3 forbidden_hex_Normal;
in vec2 forbidden_hex_UV;
in float forbidden_hex_Time;
in float forbidden_hex_Distance;
out vec4 fragColor;

// 4 by 2 secondary atlas. Keep the full standalone silhouette on Sampler0 for vanilla.
float forbidden_hex_frame(float frame, vec2 uv) {
    vec2 cell = vec2(mod(frame, 4.0), floor(frame * .25));
    vec2 grid = vec2(4.0, 2.0);
    vec2 inset = .5 * grid / vec2(textureSize(forbidden_hex_Flipbook, 0));
    return texture(forbidden_hex_Flipbook, (cell + clamp(uv, inset, 1.0 - inset)) / grid).r;
}

vec3 forbidden_hex_localLight(vec3 point) {
    vec3 light = vec3(0.0);
    for (int i = 0; i < 4; ++i) {
        vec4 source = forbidden_hex_LightPosition[i];
        if (source.w <= .0001) continue;
        vec3 delta = source.xyz - point;
        float falloff = max(0.0, 1.0 - dot(delta, delta) / (source.w * source.w));
        vec4 tint = forbidden_hex_LightColor[i];
        light += tint.rgb * (tint.a * falloff * falloff);
    }
    return min(light, vec3(1.0));
}

// Return (coverage, contact) only for a trusted depth copy held by SoftIntersection.
vec2 forbidden_hex_intersection() {
    float width = forbidden_hex_FadeDistance;
    if (width <= .0001) return vec2(1.0, 0.0);
    float scene = texelFetch(Sampler1, ivec2(gl_FragCoord.xy), 0).r;
    if (!(scene >= 0.0 && scene < 1.0)) return vec2(1.0, 0.0);
    vec2 xy = gl_FragCoord.xy * 2.0 / vec2(textureSize(Sampler1, 0)) - 1.0;
    vec4 surface = inverse(ProjMat) * vec4(xy, scene * 2.0 - 1.0, 1.0);
    if (!(surface.w > .000001 && surface.z < 0.0)) return vec2(1.0, 0.0);
    float gap = forbidden_hex_Position.z - surface.z / surface.w;
    if (gap <= 0.0) return vec2(0.0);
    return vec2(smoothstep(0.0, width, gap), 1.0 - smoothstep(0.0, width * 1.6, gap));
}

void main() {
    vec2 uv = forbidden_hex_UV;
    vec2 p = uv * 2.0 - 1.0;
    float radius = length(p);
    float angle = radius < .0001 ? 0.0 : atan(p.y, p.x) / 6.2831853;
    float phase = forbidden_hex_Time * forbidden_hex_FlowSpeed;
    // Blend sampled values rather than wrapping a fractional multiple of the angle at the seam.
    vec2 scroll = vec2(-phase, phase * .37);
    float planar = texture(forbidden_hex_Noise, fract(uv * 1.5 + scroll)).r;
    float spiral = texture(forbidden_hex_Noise, fract(vec2(2.0 * angle + radius * .27, radius) + scroll)).g;
    float detail = 1.0 - smoothstep(.02, .12, length(fwidth(uv)));
    float field = mix(planar, spiral, forbidden_hex_Polar * smoothstep(.015, .09, radius));
    float noise = mix(.5, field, forbidden_hex_NoiseStrength * detail);
    vec4 mask = texture(Sampler0, uv);
    float age = forbidden_hex_Dissolve;
    // Outer ornaments release first. The core disappears last, including both exact endpoints.
    float erosion = clamp(.58 * (1.0 - radius) + .42 * noise, 0.0, 1.0);
    float aa = clamp(fwidth(erosion), .004, .07);
    float distanceToEdge = erosion - mix(-.1, 1.1, age);
    float coverage = smoothstep(-aa, aa, distanceToEdge);
    float rim = (1.0 - smoothstep(0.0, forbidden_hex_Border + aa, distanceToEdge)) * smoothstep(0.0, .12, age);
    float frame = mod(forbidden_hex_Time * forbidden_hex_FrameRate, 8.0);
    float flip = mix(forbidden_hex_frame(floor(frame), uv), forbidden_hex_frame(mod(floor(frame) + 1.0, 8.0), uv),
                     fract(frame)) * forbidden_hex_FlipStrength * detail;
    float fog = 1.0 - smoothstep(FogStart, max(FogStart + .001, FogEnd), forbidden_hex_Distance);
    vec4 tint = forbidden_hex_Color * ColorModulator;
    float opacity = mask.a * tint.a * coverage * fog * min(1.0, forbidden_hex_Strength);
    if (opacity < .003) discard;

    vec2 intersection = forbidden_hex_intersection();
    vec3 n = forbidden_hex_Normal;
    vec3 v = forbidden_hex_Position;
    float norm = dot(n,n) * dot(v,v);
    float facing = norm > .000001 ? clamp(abs(dot(n,v)) * inversesqrt(norm), 0.0, 1.0) : 1.0;
    float fresnel = (1.0 - facing) * (1.0 - facing) * forbidden_hex_Fresnel;
    float gilding = .16 * mask.r * max(0.0, mask.r - mask.b);
    float energy = clamp(.43 * mask.r + .38 * noise + gilding + .38 * flip + .65 * rim + fresnel, .005, .995);
    vec3 ramp = texture(forbidden_hex_Ramp, vec2(energy, .5)).rgb;
    vec3 color = mix(mask.rgb, ramp, forbidden_hex_RampStrength) * (.84 + .20 * noise + .18 * flip);
    color += vec3(.92, .68, .32) * (.72 * rim + .4 * intersection.y);
    color *= 1.0 + .45 * forbidden_hex_localLight(v);
    fragColor = vec4(color * tint.rgb * max(1.0, forbidden_hex_Strength), opacity * intersection.x);
}
