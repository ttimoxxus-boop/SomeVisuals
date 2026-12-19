#version 330
#moj_import <minecraft:globals.glsl>
in vec3 localPosition;
in vec4 tint;
out vec4 fragColor;
void main() {
    float phase = dot(localPosition, vec3(8.0, 10.0, 7.0)) - GameTime * 1400.0;
    float pulse = pow(0.5 + 0.5 * sin(phase), 3.0);
    #if SV_PATTERN == 1
    vec2 grid = abs(fract(gl_FragCoord.xy / 12.0 + vec2(GameTime * 70.0)) - .5);
    pulse = smoothstep(.39, .49, max(grid.x, grid.y));
    #elif SV_PATTERN == 2
    pulse = smoothstep(-.4, 1.6, sin(phase) + sin(localPosition.y * 19.0 + GameTime * 950.0));
    #elif SV_PATTERN == 3
    pulse = .5 + .5 * sin(phase * .37);
    #endif
    fragColor = vec4(mix(tint.rgb * 0.65, vec3(1.0), pulse * 0.65), tint.a * (0.65 + pulse * 0.35));
}
