#version 330
in vec3 direction;
in float opacity;
flat in vec2 skyParams;
out vec4 fragColor;
float hash(vec3 p) {
    p = fract(p * vec3(.1031, .1030, .0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}
float noise3(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f*f*(3.0-2.0*f);
    return mix(mix(mix(hash(i),hash(i+vec3(1,0,0)),f.x),mix(hash(i+vec3(0,1,0)),hash(i+vec3(1,1,0)),f.x),f.y),
               mix(mix(hash(i+vec3(0,0,1)),hash(i+vec3(1,0,1)),f.x),mix(hash(i+vec3(0,1,1)),hash(i+1.0),f.x),f.y),f.z);
}
float cloud(vec3 p) {
    return noise3(p)*.55 + noise3(p*2.07)*.27 + noise3(p*4.13)*.13 + noise3(p*8.27)*.05;
}

vec3 solarDisk(vec3 background, vec3 d, vec3 axis, vec3 tone, float radius, bool eclipse, float time) {
    float angle = acos(clamp(dot(d, axis), -1.0, 1.0));
    if (angle > 0.65) return background;
    vec3 right = normalize(cross(vec3(0, 1, 0), axis));
    vec2 p = vec2(dot(d, right), dot(d, cross(axis, right))) / sin(radius);
    float polar = abs(p.x) > .0001 ? atan(p.y, p.x) : sign(p.y) * 1.5707963;
    float rays = .74 + .26 * sin(polar * 14.0 + time + sin(polar * 7.0 - time) * 1.6);
    float disc = 1.0 - smoothstep(radius - .002, radius + .002, angle);
    float rim = exp(-pow((angle - radius * 1.04) / (radius * .085), 2.0));
    float halo = exp(-max(0.0, angle - radius) * 13.0);
    background += tone * (rim * (eclipse ? 1.24 : .44) + halo * rays * .34) * (1.0 - smoothstep(.49, .65, angle));
    vec3 face = mix(tone, vec3(1), .66);
    return mix(background, eclipse ? vec3(.005) : face, disc);
}
void main() {
    vec3 d = normalize(direction);
    float time = skyParams.x;
    int flags = int(skyParams.y + 0.5);
    int mode = flags & 15;
    bool starsOn = (flags & 16) != 0;
    bool meteorsOn = (flags & 32) != 0;
    vec3 p = vec3(dot(d,vec3(.8,.6,0)),dot(d,vec3(-.6,.8,0)),d.z);
    vec3 drift = vec3(cos(time), sin(time), sin(time * 2.0)) * .48;
    float warp = cloud(p*4.5+7.0+drift)-.5;
    float gas = cloud(vec3(p.x*3.,p.y*20.+warp*5.,p.z*8.) + drift);
    float band = exp(-abs(dot(d,normalize(vec3(-.4,.75,.35)))+warp*.5)*2.7);
    float blue = pow(smoothstep(.29,.79,gas),1.6)*band;
    vec3 color = vec3(.006,.008,.018) + vec3(.105,.235,.57)*blue;
    float starScale = 1.0;
    if (mode == 1) {
        float curtain = exp(-12.0 * abs(d.y - .37 - .18 * sin(d.x * 5.0 + time) - warp));
        color += mix(vec3(.03,.78,.46), vec3(.32,.23,.90), gas) * curtain * (.3 + .7 * gas);
    } else if (mode == 2) {
        float swirl = sin(atan(p.z, p.x) * 3.0 - 8.0 * abs(p.y) + time);
        color += vec3(.52,.21,.76) * pow(max(0.0, swirl), 3.0) * band * gas;
    } else if (mode == 3) {
        float horizon = exp(-5.0 * abs(d.y + .05));
        color = mix(vec3(.026,.06,.17), vec3(.94,.31,.12), horizon) + vec3(.54,.18,.27) * blue;
        starScale = .28;
    } else if (mode == 4) {
        float veins = exp(-24.0 * abs(gas - .49));
        color = vec3(.045,.009,.014) + vec3(.94,.14,.026) * blue + vec3(1.0,.38,.07) * veins * band * .42;
        starScale = .28;
    } else if (mode == 5) {
        // Northern lights: several tall, slowly waving curtains of green and violet.
        float yaw = atan(d.z, d.x);
        color = vec3(.004,.008,.016);
        for (int i = 0; i < 4; i++) {
            float fi = float(i);
            float center = -.45 + fi * .9 + .22 * sin(d.y * 3.2 + time * .7 + fi * 1.9) + warp * .45;
            float curtain = exp(-9.0 * abs(yaw - center));
            float rays = .35 + .65 * pow(.5 + .5 * sin(yaw * 38.0 + fi * 2.4 + sin(time * 1.6 + fi) * 2.0), 1.6);
            float fade = smoothstep(.02, .34, d.y) * (1.0 - smoothstep(.62, .96, d.y));
            vec3 tone = mix(vec3(.08,.92,.54), vec3(.48,.30,.98), .5 + .5 * sin(fi * 1.7 + yaw * 2.0 + time * .4));
            tone = mix(tone, vec3(.20,.95,.82), .30 * gas);
            color += tone * curtain * rays * fade * .85;
        }
        color += vec3(.02,.05,.08) * gas;
    } else if (mode == 6) {
        // Ocean: deep teal water surface with rolling wave crests and a soft horizon glow.
        float waves = sin(d.x * 9.0 + time * 1.5 + sin(d.z * 7.0 - warp * 4.0)) * .5 + .5;
        float swell = sin(d.x * 24.0 - time * 2.2 + d.z * 11.0 + warp * 8.0) * .5 + .5;
        float crest = pow(swell, 6.0) * (.4 + .6 * waves);
        float depth = smoothstep(-.25, .9, d.y);
        color = mix(vec3(.01,.06,.11), vec3(.04,.34,.48), depth);
        color += vec3(.22,.78,.86) * crest * .75;
        color += vec3(.35,.55,.72) * exp(-8.0 * abs(d.y + .04)) * .45;
        starScale = .35;
    } else if (mode == 7) {
        color = vec3(.012,.014,.035) + vec3(.35,.48,.85) * blue * .45;
        starScale = .55;
    } else if (mode == 8) {
        float silver = smoothstep(.29, .75, gas) * (.27 + .73 * band);
        color = vec3(.008 + .16 * silver + .10 * exp(-6.0 * abs(d.y)) * cloud(d * 6.0 + drift));
        starScale = .7;
    }
    if (starsOn) {
        vec3 star = d*215.;
        float seed = hash(floor(star));
        float sparkle = (1.-smoothstep(.035,.29,length(fract(star)-.5))) * step(.84,seed);
        color += sparkle * (.72 + .28 * sin(time * 4.0 + seed * 31.0))
            * mix(vec3(.57,.74,1),vec3(1,.66,.34),smoothstep(.94,1.,seed)) * starScale;
    }
    if (meteorsOn) {
        for (int i = 0; i < 3; i++) {
            float fi = float(i);
            float cycle = fract(time * .5 + fi * .37);
            if (cycle < .35) {
                float k = cycle / .35;
                float base = fi * 2.1 + 1.3;
                vec3 a = normalize(vec3(sin(base), .62 + .12 * sin(fi * 1.7), cos(base)));
                vec3 b = normalize(vec3(sin(base + .9), .12, cos(base + .9)));
                vec3 head = normalize(mix(a, b, k));
                vec3 tail = normalize(mix(a, b, max(0.0, k - .14)));
                vec3 ab = tail - head;
                float h = clamp(dot(d - head, ab) / max(1e-5, dot(ab, ab)), 0.0, 1.0);
                float md = length(d - (head + ab * h));
                float streak = smoothstep(.020, .001, md) * (1.0 - h * .88);
                color += vec3(.78, .90, 1.0) * streak * (1.0 - k) * 1.5;
            }
        }
    }
    if ((flags & 64) != 0) {
        const vec3 sunTones[9] = vec3[9](vec3(.76,.55,1), vec3(.34,1,.69), vec3(.92,.56,1),
            vec3(1,.52,.23), vec3(1,.27,.11), vec3(.48,1,.83), vec3(.38,.84,1), vec3(1,.68,.29), vec3(.92));
        color = solarDisk(color, d, normalize(vec3(.32,.50,-.60)), sunTones[mode], mode == 7 ? .155 : .091, mode == 7, time);
    }
    if (mode == 8) color = vec3(dot(color, vec3(.2126,.7152,.0722)));
    fragColor = vec4(color, opacity);
}
