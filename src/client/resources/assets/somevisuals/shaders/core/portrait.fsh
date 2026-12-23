#version 330

uniform sampler2D Sampler0;
in vec4 vertexColor;
in vec2 localPos;
flat in vec2 rectSize;
flat in ivec2 shapeParams;
out vec4 fragColor;

void main() {
    vec2 halfSize = rectSize * 0.5;
    float r = min(float(shapeParams.x) / 16.0, halfSize.x);
    vec2 p = abs(localPos - halfSize) - halfSize + r;
    float d = length(max(p, 0.0)) + min(max(p.x, p.y), 0.0) - r;
    float aa = max(fwidth(d) * 0.5, 0.0001);
    vec2 pixel = clamp(localPos / rectSize, 0.0, 0.9999) * 8.0;
    vec4 face = texture(Sampler0, (pixel + vec2(8.0, 8.0)) / 64.0);
    vec4 hat = texture(Sampler0, (pixel + vec2(40.0, 8.0)) / 64.0);
    fragColor = vec4(mix(face.rgb, hat.rgb, hat.a), face.a * vertexColor.a * (1.0 - smoothstep(-aa, aa, d)));
}
