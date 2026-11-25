#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform float VisualTime;
uniform float forbidden_hex_DragonCloud;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
out vec4 fragColor;

void main() {
    vec2 uv = texCoord0;
    vec4 tint = vertexColor * ColorModulator;
    float time = VisualTime;
    float fog = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), vertexDistance);
    vec3 rgb;
    float density;
    if (forbidden_hex_DragonCloud > 0.75) {
        // Positions are local block coordinates shared by all tiles in the basin mesh.
        float reach = length(uv);
        vec2 drift = vec2(time * 0.39, -time * 0.24);
        vec2 p = uv + drift;
        float broad = sin(p.x * 1.78 + p.y * 1.32 + 1.65 * sin(p.y * 1.57 - p.x * 0.87));
        float phase = p.x * 2.83 - p.y * 2.38 + broad * 1.7;
        float fine = sin(phase + 0.62 * sin(p.x * 3.8 + p.y * 4.4));
        float detail = 1.0 - smoothstep(0.38, 1.35, fwidth(phase));
        float bank = smoothstep(-0.50, 0.86, broad * 0.70 + fine * 0.30 * detail);
        density = mix(0.40, 1.0, bank) * (1.0 - smoothstep(2.45, 3.02, reach));
        rgb = mix(tint.rgb * 0.58, tint.rgb * vec3(1.14, 0.86, 1.08), bank);
    } else if (forbidden_hex_DragonCloud > 0.25) {
        float fold = sin(uv.x * 8.7 + uv.y * 4.0 - time * 2.2);
        float curl = sin(uv.x * 14.0 - uv.y * 7.0 - time * 1.4 + fold * 1.2);
        vec2 p = (uv - 0.5) * vec2(2.25, 2.05);
        p.y += 0.13 * fold * max(0.0, 1.0 - abs(p.x));
        float distanceToEdge = length(p) + 0.10 * curl;
        float coverage = (1.0 - smoothstep(0.23, 0.98 + fwidth(distanceToEdge) * 0.36, distanceToEdge))
            * smoothstep(0.0, 0.15, uv.y) * (1.0 - smoothstep(0.80, 1.0, uv.y));
        float detail = 1.0 - smoothstep(0.18, 0.78, fwidth(uv.x * 3.0 - uv.y * 1.5));
        float bank = mix(0.62, 0.55 + 0.45 * smoothstep(-0.58, 0.9, fold * 0.62 + curl * 0.38), detail);
        float grain = texture(Sampler0, uv).a;
        density = coverage * bank * (0.78 + 0.22 * grain);
        rgb = tint.rgb * (0.80 + 0.47 * bank);
    } else {
        // V wraps once around the shell. Keep the moving seams continuous across V=0/1.
        float phase = uv.x * 3.4 + uv.y * 2.0 - time * 2.0;
        phase += 0.18 * sin(uv.x * 9.0 - uv.y * 6.283185 - time * 2.9);
        float pixel = fwidth(phase);
        float thread = 1.0 - smoothstep(0.035, 0.13 + pixel, abs(fract(phase) - 0.5));
        thread *= (1.0 - smoothstep(0.19, 0.46, pixel)) * sin(3.14159265 * clamp(uv.x, 0.0, 1.0));
        rgb = mix(tint.rgb, vec3(1.0, 0.49, 0.91), thread * 0.78);
        density = texture(Sampler0, uv).a;
    }
    float alpha = clamp(tint.a * fog * density, 0.0, 1.0);
    if (alpha < 0.008) discard;
    fragColor = vec4(rgb, alpha);
}
