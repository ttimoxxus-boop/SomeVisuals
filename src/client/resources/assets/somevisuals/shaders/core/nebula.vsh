#version 330
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
in vec3 Position;
in vec4 Color;
out vec3 direction;
out float opacity;
flat out vec2 skyParams;
void main() {
    direction = Position;
    opacity = Color.a;
    vec3 encoded = round(Color.rgb * 255.0);
    skyParams = vec2((encoded.r * 256.0 + encoded.g) * (6.2831853 / 65536.0), encoded.b);
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    gl_Position.z = gl_Position.w * 0.9999;
}
