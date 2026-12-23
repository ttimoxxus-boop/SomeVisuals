#version 330

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
    mat4 TextureMat;
};

in vec4 vertexColor;
in vec4 rightColor;
in vec2 localPos;
flat in vec2 rectSize;
flat in ivec2 shapeParams;

out vec4 fragColor;

float sdRoundBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

float dither(vec2 co) {
    return fract(sin(dot(co, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
}

void main() {
    vec2 halfSize = rectSize * 0.5;
    vec2 params = vec2(shapeParams) / 16.0;
    float radius = min(params.x, min(halfSize.x, halfSize.y));
    float d = sdRoundBox(localPos - halfSize, halfSize, radius);

    vec2 screenGradient = vec2(dFdx(d), dFdy(d));
    float aa = max(dot(abs(screenGradient), vec2(0.5)), 1e-4);
    float alpha = 1.0 - smoothstep(-aa, aa, d);

    float thickness = shapeParams.y == 4095 ? length(screenGradient) : params.y;
    if (thickness > 0.0 && thickness < min(halfSize.x, halfSize.y)) {
        alpha -= 1.0 - smoothstep(-aa, aa, d + thickness);
    }

    // Both edge colors interpolate vertically; mixing across x is bilinear over the whole quad.
    vec4 color = mix(vertexColor, rightColor, clamp(localPos.x / rectSize.x, 0.0, 1.0));
    color.a *= alpha;
    if (color.a <= 0.002) {
        discard;
    }
    color.rgb += dither(gl_FragCoord.xy) / 255.0;
    fragColor = color * ColorModulator;
}
