#version 150

// Half-resolution linear emission from selected world sources. Never extract an HDR signal
// from the already composited scene. Sampler0 is our immutable depth snapshot.
uniform sampler2D Sampler0;
uniform mat4 forbidden_hex_InvProjection;
uniform mat4 forbidden_hex_LightPosition;
uniform mat4 forbidden_hex_LightColor;
uniform mat4 forbidden_hex_Screen;
uniform mat4 forbidden_hex_Optics;

in vec2 texCoord0;
out vec4 fragColor;

float forbidden_hex_eyeDepth(vec2 uv) {
    float z = textureLod(Sampler0, uv, 0.0).r;
    if (z >= 1.0) return 1e6;
    vec4 p = forbidden_hex_InvProjection * vec4(uv * 2.0 - 1.0, z * 2.0 - 1.0, 1.0);
    return p.w > 0.000001 ? max(0.0, -p.z / p.w) : 0.0;
}

void main() {
    vec2 size = vec2(textureSize(Sampler0, 0));
    float surface = forbidden_hex_eyeDepth(texCoord0);
    vec3 emission = vec3(0.0);
    float farthest = 0.0;
    for (int i = 0; i < 4; ++i) {
        vec4 screen = forbidden_hex_Screen[i];
        float glow = forbidden_hex_Optics[i].w;
        if (glow <= 0.001 || screen.z <= 0.0) continue;
        vec2 delta = (texCoord0 * size - screen.xy) / max(3.0, screen.z);
        float d2 = dot(delta, delta);
        float center = -forbidden_hex_LightPosition[i].z;
        if (d2 >= 0.2 || surface < center) continue;
        vec2 pivot = clamp(screen.xy / size, vec2(0.0), vec2(1.0));
        float visible = smoothstep(-0.03, 0.03, forbidden_hex_eyeDepth(pivot) - center);
        vec3 tint = forbidden_hex_LightColor[i].rgb;
        // A tight core and a broad shoulder provide energy at different spatial scales.
        float profile = 6.0 * exp(-175.0 * d2) + 1.7 * exp(-32.0 * d2);
        float intensity = profile * glow * visible;
        emission += tint * tint * intensity;
        if (intensity > 0.001) farthest = max(farthest, center);
    }
    // Soft-knee threshold at L=0.35. Scale all three components together to retain hue.
    float luma = dot(emission, vec3(0.2126, 0.7152, 0.0722));
    float knee = clamp(luma - 0.15, 0.0, 0.4);
    float bright = max(luma - 0.35, knee * knee / 0.8);
    // Private alpha carries the light depth weighted by brightness for the later filter.
    fragColor = vec4(emission * (bright / max(luma, 0.00001)), farthest * bright);
}
