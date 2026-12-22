#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float forbidden_hex_BlurStep;

out vec4 vertexColor;
// Position inside the vector art coordinate space (y grows downward, matching SVG viewBox).
out vec2 artPos;
// UV2.x = base bits 0-14; UV2.y = base bits 15-20 (bits 0-5), blur level 0..63 (bits 6-11), grain level 0..7 (bits 12-14).
flat out int layerBase;
flat out float layerBlur;
flat out float layerGrain;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexColor = Color;
    artPos = UV0;
    int high = UV2.y & 0x7FFF;
    layerBase = (UV2.x & 0x7FFF) | ((high & 0x3F) << 15);
    layerBlur = float((high >> 6) & 0x3F) * forbidden_hex_BlurStep;
    layerGrain = float((high >> 12) & 0x7) / 7.0;
}
