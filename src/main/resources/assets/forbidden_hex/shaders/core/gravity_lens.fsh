#version 150

// Samplers are private copies. The main color and depth attachments are never sampled here.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform mat4 forbidden_hex_InvProjection;
uniform mat4 forbidden_hex_LightPosition;
uniform mat4 forbidden_hex_LightColor;
uniform mat4 forbidden_hex_Screen;
uniform mat4 forbidden_hex_Optics;
uniform mat4 forbidden_hex_Scatter;
uniform float forbidden_hex_Bloom;

in vec2 texCoord0;
out vec4 fragColor;

vec3 forbidden_hex_view(vec2 uv, float z) {
    vec4 p = forbidden_hex_InvProjection * vec4(uv * 2.0 - 1.0, z * 2.0 - 1.0, 1.0);
    return p.w > 0.000001 ? p.xyz / p.w : vec3(0.0);
}

float forbidden_hex_depth(vec2 uv, float z) {
    return z >= 1.0 ? 1e6 : -forbidden_hex_view(uv, z).z;
}

// Protect all four texels that the linear color sampler can draw from. Never clamp to the edge.
vec3 forbidden_hex_tap(vec2 pixel, vec2 size, float plane, vec3 fallback) {
    ivec2 p = ivec2(floor(pixel - 0.5));
    if (any(lessThan(p, ivec2(0))) || any(greaterThanEqual(p + ivec2(1), ivec2(size)))) return fallback;
    float nearZ = min(min(texelFetch(Sampler1, p, 0).r, texelFetch(Sampler1, p + ivec2(1,0), 0).r),
                      min(texelFetch(Sampler1, p + ivec2(0,1), 0).r, texelFetch(Sampler1, p + ivec2(1), 0).r));
    vec2 uv = pixel / size;
    float safe = smoothstep(0.0, 0.055, forbidden_hex_depth(uv, nearZ) - plane);
    return mix(fallback, textureLod(Sampler0, uv, 0.0).rgb, safe);
}

// A depth sample between source and receiver rejects common screen-space occluders.
// Interpolate reciprocal eye depth along the projected segment, not world distance.
float forbidden_hex_visibility(vec2 pivot, float lightDepth, float surfaceDepth) {
    vec2 mid = mix(texCoord0, pivot, 0.5);
    float expected = 2.0 / (1.0 / max(surfaceDepth, 0.001) + 1.0 / max(lightDepth, 0.001));
    float observed = forbidden_hex_depth(mid, textureLod(Sampler1, mid, 0.0).r);
    return smoothstep(-0.14, -0.025, observed - expected);
}

// A homogeneous sphere clipped at the first opaque intersection. The chord integral of
// transmittance is analytical, so camera motion does not reveal ray-march layers.
float forbidden_hex_volume(vec3 ray, vec3 center, float radius, float limit) {
    float along = dot(ray, center);
    float d2 = max(0.0, dot(center, center) - along * along);
    float halfChord = sqrt(max(0.0, radius * radius - d2));
    float path = max(0.0, min(limit, along + halfChord) - max(0.0, along - halfChord));
    return (1.0 - exp(-path * 0.75 / radius)) * exp(-2.5 * d2 / (radius * radius));
}

vec3 forbidden_hex_glow(vec2 uv, float radius, float scene) {
    vec2 stepUv = vec2(clamp(radius * 0.032, 1.0, 6.0)) / vec2(textureSize(Sampler2, 0));
    vec4 sum = textureLod(Sampler2, uv, 0.0) * 4.0;
    sum += (textureLod(Sampler2, uv + vec2(stepUv.x, 0.0), 0.0)
          + textureLod(Sampler2, uv - vec2(stepUv.x, 0.0), 0.0)
          + textureLod(Sampler2, uv + vec2(0.0, stepUv.y), 0.0)
          + textureLod(Sampler2, uv - vec2(0.0, stepUv.y), 0.0)) * 2.0;
    sum += textureLod(Sampler2, uv + stepUv, 0.0) + textureLod(Sampler2, uv - stepUv, 0.0);
    sum += textureLod(Sampler2, uv + vec2(stepUv.x, -stepUv.y), 0.0)
         + textureLod(Sampler2, uv + vec2(-stepUv.x, stepUv.y), 0.0);
    float depth = sum.a / max(dot(sum.rgb, vec3(0.2126, 0.7152, 0.0722)), 0.00001);
    return sum.rgb * (smoothstep(0.0, 0.055, scene - depth) / 16.0);
}

void main() {
    vec2 size = vec2(textureSize(Sampler1, 0));
    vec2 pixel = gl_FragCoord.xy;
    vec4 original = texelFetch(Sampler0, ivec2(pixel), 0);
    float z = texelFetch(Sampler1, ivec2(pixel), 0).r;
    vec3 surface = forbidden_hex_view(texCoord0, z);
    vec3 normal = cross(dFdx(surface), dFdy(surface));
    normal *= inversesqrt(max(1e-16, dot(normal, normal)));
    float distanceToSurface = z < 1.0 ? length(surface) : 1e6;
    float scene = z < 1.0 ? -surface.z : 1e6;
    vec3 ray = surface / max(0.00001, length(surface));
    vec3 energy = vec3(0.0);
    float glowRadius = 0.0;
    float nearest = 1e6;
    float guards[4];

    for (int i = 0; i < 4; ++i) {
        guards[i] = 0.0;
        vec4 screen = forbidden_hex_Screen[i];
        vec4 source = forbidden_hex_LightPosition[i];
        if (screen.z <= 0.0) continue;
        float r = length(pixel - screen.xy) / screen.z;
        if (r >= 1.0) continue;
        float edge = 1.0 - smoothstep(0.72, 1.0, r);
        float plane = -source.z;
        float visible = smoothstep(0.0, 0.055, scene - plane);
        vec4 optical = forbidden_hex_Optics[i];
        if (visible > 0.0 && dot(optical.xyz, vec3(1.0)) > 0.0) {
            guards[i] = visible * edge;
            nearest = min(nearest, plane);
        }
        if (optical.w > 0.0 && visible > 0.0) glowRadius = max(glowRadius, screen.z * visible);
        vec4 light = forbidden_hex_LightColor[i];
        float density = forbidden_hex_Scatter[i].x;
        if (light.a <= 0.0 && density <= 0.0) continue;
        vec2 pivot = clamp(screen.xy / size, vec2(0.0), vec2(1.0));
        float seen = forbidden_hex_depth(pivot, textureLod(Sampler1, pivot, 0.0).r);
        float unoccluded = smoothstep(-0.08, 0.015, seen - plane);
        if (unoccluded <= 0.0) continue;
        if (density > 0.0) {
            float haze = forbidden_hex_volume(ray, source.xyz, source.w, distanceToSurface);
            energy += light.rgb * (density * haze * unoccluded * edge * 0.42);
        }
        if (light.a > 0.0 && z < 1.0 && scene > 0.0) {
            vec3 toLight = source.xyz - surface;
            float d = length(toLight);
            float attenuation = 1.0 - smoothstep(0.0, source.w, d);
            float diffuse = max(0.0, dot(normal, toLight / max(d, 0.0001)));
            float power = attenuation * attenuation * diffuse * edge * light.a * unoccluded;
            if (power > 0.001) {
                float visibility = forbidden_hex_visibility(pivot, plane, scene);
                energy += (0.25 + 0.7 * original.rgb) * light.rgb * (power * visibility);
            }
        }
    }

    // Only overlapping fields in the nearest eye-depth band cooperate. A distant lens
    // cannot pull the foreground layer back into view.
    vec2 bend = vec2(0.0), smear = vec2(0.0), split = vec2(0.0);
    float protectedPlane = nearest;
    for (int i = 0; i < 4; ++i) {
        if (guards[i] <= 0.0) continue;
        float plane = -forbidden_hex_LightPosition[i].z;
        float band = 1.0 - smoothstep(0.04, 0.25, plane - nearest);
        if (band <= 0.0) continue;
        protectedPlane = max(protectedPlane, plane);
        vec4 screen = forbidden_hex_Screen[i];
        vec2 delta = pixel - screen.xy;
        float r = length(delta) / screen.z;
        vec2 radial = delta / max(length(delta), 0.0001);
        vec2 tangent = vec2(-radial.y, radial.x);
        float weight = guards[i] * band * smoothstep(0.025, 0.15, r);
        float flow = sin(screen.w * 0.075 - r * 10.0);
        vec3 controls = forbidden_hex_Optics[i].xyz;
        bend += (radial * (0.34 + 0.09 * flow) + tangent * 0.30) * (screen.z * controls.x * weight);
        smear += radial * (min(12.0, screen.z * 0.09) * controls.y * weight);
        split += radial * (min(2.6, screen.z * 0.018) * controls.z * weight);
    }
    vec3 color = original.rgb;
    if (nearest < 1e6) {
        bend *= min(1.0, 156.0 / max(0.001, length(bend)));
        vec2 center = pixel + bend;
        color = forbidden_hex_tap(center, size, protectedPlane, original.rgb);
        if (dot(smear, smear) > 0.01) {
            smear *= min(1.0, 12.0 / max(0.001, length(smear)));
            color = color * 0.5 + 0.25 * (forbidden_hex_tap(center + smear, size, protectedPlane, color)
                                       + forbidden_hex_tap(center - smear, size, protectedPlane, color));
        }
        if (dot(split, split) > 0.005) {
            split *= min(1.0, 2.6 / max(0.001, length(split)));
            color.r = mix(color.r, forbidden_hex_tap(center + split, size, protectedPlane, color).r, 0.65);
            color.b = mix(color.b, forbidden_hex_tap(center - split, size, protectedPlane, color).b, 0.65);
        }
    }
    if (forbidden_hex_Bloom > 0.0 && glowRadius > 0.0) {
        vec3 hdr = forbidden_hex_glow(texCoord0, glowRadius, scene);
        energy += hdr * (0.33 / (1.0 + 0.53 * max(hdr.r, max(hdr.g, hdr.b))));
    }
    // Compress only the additive effect. The pack may already have tone-mapped the world.
    fragColor = vec4(color + (1.0 - color) * (1.0 - exp(-energy)), original.a);
}
