#version 330
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

in vec3 Position;
in vec2 UV0;
in vec4 Color;
in float GlowProfile;

out vec2 glowPos;
out vec4 vertexColor;
flat out float profile;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    glowPos = UV0;
    vertexColor = Color * ColorModulator;
    profile = GlowProfile;
}
