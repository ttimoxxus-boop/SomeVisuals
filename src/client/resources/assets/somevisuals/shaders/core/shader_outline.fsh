#version 330
#moj_import <minecraft:globals.glsl>
in vec3 localPosition;
in vec4 tint;
out vec4 fragColor;
void main() {
    float phase = dot(localPosition, vec3(8.0, 10.0, 7.0)) - GameTime * 1400.0;
    float pulse = pow(0.5 + 0.5 * sin(phase), 3.0);
    vec3 shine = vec3(1.0);
    #if SV_PATTERN == 1
    vec2 grid = abs(fract(gl_FragCoord.xy / 12.0 + vec2(GameTime * 70.0)) - .5);
    pulse = smoothstep(.39, .49, max(grid.x, grid.y));
    #elif SV_PATTERN == 2
    pulse = smoothstep(-.4, 1.6, sin(phase) + sin(localPosition.y * 19.0 + GameTime * 950.0));
    #elif SV_PATTERN == 3
    pulse = .5 + .5 * sin(phase * .37);
    #elif SV_PATTERN == 4
    float scan = .5 + .5 * sin(gl_FragCoord.y * .34 + GameTime * 2800.0 + sin(gl_FragCoord.x * .11) * 1.4);
    pulse = pow(scan, 3.0) * .9 + .1;
    #elif SV_PATTERN == 5
    vec2 q = (localPosition.xy + localPosition.z * .45) * 9.0;
    vec2 cell = floor(q);
    float h = fract(sin(dot(cell, vec2(127.1, 311.7))) * 43758.5453);
    vec2 f = fract(q) - .5;
    float facet = abs(f.x * (h - .5) + f.y * (h * 1.7 - .85)) * 2.4;
    pulse = smoothstep(.12, .55, facet + .28 * sin(phase * .3 + h * 6.2831));
    #elif SV_PATTERN == 6
    pulse = pow(.5 + .5 * sin(phase * .5 + sin(localPosition.y * 13.0 + GameTime * 1200.0) * 1.6), 3.0);
    #elif SV_PATTERN == 7
    pulse = .45 + .55 * pow(.5 + .5 * sin(phase * .42), 2.0);
    shine = .55 + .45 * cos(6.2831 * (vec3(0.0, .33, .67)
            + (localPosition.x + localPosition.y * 1.4 - localPosition.z) * .16 + GameTime * .18));
    #endif
    fragColor = vec4(mix(tint.rgb * 0.65, shine, pulse * 0.65), tint.a * (0.65 + pulse * 0.35));
}
