#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
// Font units per blur level.
uniform float forbidden_hex_BlurStep;

out vec4 vertexColor;
// Glyphs: position inside the glyph in font units (y up). Rectangles: 0..1 across the rectangle.
out vec2 glyphPos;
// UV2.x = base bits 0-14; UV2.y = base bits 15-21 (bits 0-6), blur level (bits 7-13), rectangle flag (bit 14).
flat out int glyphBase;
flat out int glyphRect;
flat out float glyphBlur;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexColor = Color;
    glyphPos = UV0;
    int high = UV2.y & 0x7FFF;
    glyphBase = (UV2.x & 0x7FFF) | ((high & 0x7F) << 15);
    glyphRect = (high >> 14) & 1;
    glyphBlur = float((high >> 7) & 0x7F) * forbidden_hex_BlurStep;
}
