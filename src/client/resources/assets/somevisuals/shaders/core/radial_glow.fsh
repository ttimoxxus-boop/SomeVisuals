#version 330

in vec2 glowPos;
in vec4 vertexColor;
flat in float profile;
out vec4 fragColor;

float segment(vec2 p, vec2 a, vec2 b) {
    vec2 v = b - a;
    return length(p - a - v * clamp(dot(p - a, v) / dot(v, v), 0.0, 1.0));
}

float angleOf(vec2 p) {
    return abs(p.x) > 0.00001 ? atan(p.y, p.x) : sign(p.y) * 1.5707963;
}

float particleDistance(vec2 p, int shape, float age) {
    float r = length(p);
    if (shape == 0) return abs(p.x) * 1.9 + abs(p.y) - 0.60;
    if (shape == 1) return r - 0.29;
    if (shape == 2) {
        float angle = angleOf(p);
        return r - (0.32 + 0.32 * pow(0.5 + 0.5 * cos(angle * 3.0), 2.0));
    }
    if (shape == 3) return r - (0.20 + 0.56 * pow(abs(cos(angleOf(p) * 2.0)), 9.0));
    if (shape == 4) return min(length(p - vec2(0.26, 0.0)) - 0.20,
        length(vec2((p.x + 0.15) * 1.25, p.y * 3.6)) - 0.45);
    if (shape == 5) return max(r - 0.59, 0.52 - length(p - vec2(0.30, 0.13)));
    if (shape == 6) return segment(vec2(p.x, abs(p.y)), vec2(-0.25, 0.52), vec2(0.28, 0.0)) - 0.075;
    if (shape == 7) {
        float ellipse = length(p * vec2(1.0, 1.8));
        return min(abs(ellipse - 0.63) - 0.055, length(p - vec2(0.48, 0.23)) - 0.12);
    }
    if (shape == 8) return max(abs(r - 0.53) - 0.075, (0.42 - abs(p.y)) * 0.62);
    if (shape == 9) return segment(p, vec2(-0.61, -0.15), vec2(0.52, 0.12)) - 0.075;
    if (shape == 10) return min(length(p - vec2(-0.42, 0.20)) - 0.13,
        min(length(p - vec2(0.0, -0.31)) - 0.19, length(p - vec2(0.48, 0.26)) - 0.095));
    if (shape == 11) return max(0.0, r - 0.68) + r * abs(sin(3.0 * angleOf(p))) - 0.064;
    if (shape == 12) return min(abs(r - (0.24 + 0.12 * age)), abs(r - (0.48 + 0.16 * age))) - 0.048;
    if (shape == 13) {
        float wave = abs(sin(angleOf(p) - r * 7.0 + age * 3.0));
        return max(r - 0.68, wave * max(0.13, r) - 0.062);
    }
    if (shape == 14) return min(length(p - vec2(0.0, -0.19)) - 0.32,
        max(abs(p.x) * 1.82 + p.y - 0.64, -p.y - 0.21));
    if (shape == 15) {
        float a = angleOf(p);
        float reach = 0.4672
            + 0.0555 * cos(a * 2.0) + 0.0045 * sin(a * 2.0)
            - 0.0008 * cos(a * 3.0) + 0.0260 * sin(a * 3.0)
            + 0.0067 * cos(a * 4.0) - 0.0098 * sin(a * 4.0)
            + 0.0027 * cos(a * 5.0) - 0.0971 * sin(a * 5.0)
            - 0.0110 * cos(a * 6.0) - 0.0015 * sin(a * 6.0)
            + 0.0083 * cos(a * 7.0) - 0.0407 * sin(a * 7.0)
            + 0.0098 * cos(a * 8.0) - 0.0034 * sin(a * 8.0)
            + 0.0021 * cos(a * 9.0) - 0.0084 * sin(a * 9.0)
            - 0.0115 * cos(a * 10.0) - 0.0050 * sin(a * 10.0)
            - 0.0116 * cos(a * 12.0) - 0.0010 * sin(a * 12.0);
        return r - reach;
    }
    return min(length(p - vec2(0.0, -0.19)) - 0.32,
        max(abs(p.x) * 1.82 + p.y - 0.64, -p.y - 0.21));
}

void main() {
    if (profile == -2.0) {
        fragColor = vertexColor;
        return;
    }
    if (profile <= -20.0 && profile >= -22.0) {
        float u = abs(glowPos.x);
        float glow = -profile - 20.0;
        float falloff = 1.0 - smoothstep(0.82, 1.0, u);
        float body = (1.0 - smoothstep(.60, .82, u)) * .24;
        float edge = 1.0 - smoothstep(.018, .095, abs(u - .71));
        float threads = 1.0 - smoothstep(.006, .024, min(abs(u - .22), abs(u - .44)));
        float halo = 1.0 - smoothstep(.035, .28, abs(u - .71));
        fragColor = vec4(mix(vertexColor.rgb, vec3(1), min(.32, glow * .16) * edge),
            vertexColor.a * falloff * min(1.0, body + .53 * edge + .17 * threads + .32 * glow * halo));
        return;
    }
    if (profile == -16.0) {
        float u = abs(glowPos.x);
        float body = 1.0 - smoothstep(0.18, 1.0, u);
        float hem = 1.0 - smoothstep(0.0, 0.19, abs(u - 0.72));
        fragColor = vec4(vertexColor.rgb, vertexColor.a * (0.28 * body + 0.49 * hem));
        return;
    }
    if (profile <= -32.0) {
        float encoded = -profile - 32.0;
        int shape = int(encoded);
        float age = fract(encoded) * 2.0;
        float d = particleDistance(glowPos, shape, age);
        if (shape == 15) {
            float bloom = 1.0 - smoothstep(-0.04, 0.34, d);
            float body = 1.0 - smoothstep(-0.14, 0.10, d);
            float core = 1.0 - smoothstep(-0.30, -0.05, d);
            float mask = 1.0 - smoothstep(0.72, 0.98, length(glowPos));
            float alpha = clamp(mask * (0.35 * bloom * bloom + 0.55 * body + 0.45 * core), 0.0, 1.0);
            fragColor = vec4(vec3(1.0), alpha * vertexColor.a);
            return;
        }
        float aa = clamp(fwidth(d) * 0.55, 0.009, 0.085);
        float mask = 1.0 - smoothstep(0.76, 1.0, length(glowPos));
        float core = 1.0 - smoothstep(-aa, aa, d);
        float halo = 1.0 - smoothstep(-0.02, 0.28, d);
        fragColor = vec4(mix(vertexColor.rgb, vec3(1), 0.28 * core),
            vertexColor.a * mask * (0.7 * core + 0.3 * halo * halo));
        return;
    }
    float r = profile == -1.0 ? abs(glowPos.x) : length(glowPos);
    float d = profile > 0.0 ? abs(r - profile) / max(1.0 - profile, 0.0001) : r;
    float halo = 1.0 - smoothstep(0.0, 1.0, d);
    float coreD = d;
    if (profile <= -3.0) {
        float lobes = -3.0 - profile;
        float angle = abs(glowPos.x) > 0.00001 ? atan(glowPos.y, glowPos.x) : sign(glowPos.y) * 1.5707963;
        float reach = mix(0.28, 1.0, pow(abs(cos(angle * lobes * 0.5)), 6.0));
        coreD = r / reach;
    }
    float coreExtent = profile <= -3.0 ? 0.53 : 0.23;
    float core = 1.0 - smoothstep(0.025, min(0.85, coreExtent + fwidth(coreD)), coreD);
    fragColor = vec4(mix(vertexColor.rgb, vec3(1), 0.24 * core),
        vertexColor.a * (0.36 * halo * halo + 0.64 * core));
}
