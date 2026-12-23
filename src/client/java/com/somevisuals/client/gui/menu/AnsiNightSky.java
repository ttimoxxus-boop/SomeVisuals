package com.somevisuals.client.gui.menu;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.render.GpuImage;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.util.Colors;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.TextureSetup;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * ANSI-art main menu backdrop: a living night sky.
 * Thousands of small stars are born, twinkle and fade away again, the Milky Way
 * adds a faint diagonal haze and every few seconds a shooting star draws a long
 * glowing trail across the sky. The mouse works like a lens: stars around the
 * cursor grow into brighter glyphs and sparkle. A left click on a shooting star
 * catches it and turns it into a short supernova with shockwave rings and sparks.
 */
public final class AnsiNightSky {
    private static final int ATLAS_W = 256;
    private static final int ATLAS_H = 32;
    private static final int TEX_CELL = 16;
    private static final int GLYPHS = 9;
    private static final int DOT = 0, STAR = 1, PLUS = 2, SPARKLE = 3, DASH = 4,
            SLASH = 5, BACKSLASH = 6, RING = 7, FLARE = 8;

    private static final int MAX_STARS = 1500;
    private static final int MAX_SHOOTING = 4;
    private static final int MAX_BURSTS = 5;

    private static GpuImage atlas;
    private static TextureSetup atlasSetup;
    private static final float[][] quads = new float[GLYPHS][];
    private static final int[][] colors = new int[GLYPHS][];
    private static final int[] counts = new int[GLYPHS];

    private static final Star[] stars = new Star[MAX_STARS];
    static {
        for (int i = 0; i < stars.length; i++) stars[i] = new Star();
    }
    private static int activeStars;
    private static final List<ShootingStar> shooting = new ArrayList<>();
    private static final List<Burst> bursts = new ArrayList<>();
    private static final Random random = new Random();

    private static long lastOpenedAt;
    private static long lastFrameNs;
    private static float lastAspect = -1f;
    private static float aspect = 16f / 9f;
    private static int lastWidth;
    private static int lastHeight;
    private static float pointerX = .5f, pointerY = .5f;
    private static float smoothX = .5f, smoothY = .5f;
    private static float nextShooting;

    private AnsiNightSky() {}

    public static void draw(DrawContext ctx, int width, int height, int mouseX, int mouseY, long openedAt) {
        if (width <= 0 || height <= 0) return;
        long now = System.nanoTime();
        lastWidth = width;
        lastHeight = height;
        aspect = width / (float) height;
        float cellW = Math.max(6f, width / 150f);
        float cellH = Math.max(10.5f, Math.min(cellW * 1.95f, height / 38f));
        int cols = Math.max(1, (int) Math.ceil(width / cellW));
        int rows = Math.max(1, (int) Math.ceil(height / cellH));

        float targetX = Math.clamp(mouseX / (float) width, 0f, 1f);
        float targetY = Math.clamp(mouseY / (float) height, 0f, 1f);
        boolean reinit = lastOpenedAt != openedAt || Math.abs(aspect - lastAspect) > .01f || activeStars == 0;
        if (reinit) {
            lastOpenedAt = openedAt;
            lastAspect = aspect;
            lastFrameNs = now;
            pointerX = smoothX = targetX;
            pointerY = smoothY = targetY;
            initStars(cols * rows);
            shooting.clear();
            bursts.clear();
            nextShooting = 1.2f + random.nextFloat() * 1.1f;
            spawnShooting();
            spawnShooting();
        } else {
            float dt = Math.clamp((now - lastFrameNs) / 1_000_000_000f, 0f, .05f);
            lastFrameNs = now;
            if (dt > 0f) {
                step(dt);
                float follow = 1f - (float) Math.exp(-dt * 18f);
                smoothX += (targetX - smoothX) * follow;
                smoothY += (targetY - smoothY) * follow;
                pointerX = smoothX;
                pointerY = smoothY;
            }
        }
        double elapsed = Math.max(0, (now - openedAt) / 1_000_000_000.0);
        float time = (float) elapsed;

        int accent = 0xFFCFCFCF;
        int accent2 = 0xFF888888;

        // Deep night sky, a faint diagonal Milky Way and a soft theme wash.
        MenuBackdrop.draw(ctx, net.minecraft.client.MinecraftClient.getInstance(), width, height);
        Render2D.gradientV(ctx, 0, 0, width, height, 0, 0x7A080808, 0x50191919);
        drawMilkyWay(ctx, width, height, accent);
        int interfaceTint = Theme.interfaceTint();
        if ((interfaceTint >>> 24) != 0) ctx.fill(0, 0, width, height, Colors.fade(interfaceTint, .08f));

        for (int i = 0; i < GLYPHS; i++) counts[i] = 0;

        drawStars(width, height, cellW, cellH, time, accent, accent2);
        drawShooting(width, height, cellW, cellH, time);
        drawBursts(width, height, cellW, cellH, time, accent, accent2);

        TextureSetup setup = atlas();
        for (int i = 0; i < GLYPHS; i++) {
            if (counts[i] > 0) Render2D.texturedQuadsColored(ctx, setup, quads[i], colors[i], counts[i]);
        }

        // A short screen-wide flash when a shooting star is caught.
        float flash = 0f;
        for (Burst b : bursts) {
            if (b.age < .22f) flash += (1f - b.age / .22f) * .055f;
        }
        if (flash > .002f) ctx.fill(0, 0, width, height, Colors.withAlpha(accent, Math.min(.12f, flash)));

        // Vignette keeps the menu text readable.
        Render2D.gradientV(ctx, 0, 0, width, height * .13f, 0, 0x99010308, 0x00010308);
        Render2D.gradientV(ctx, 0, height * .79f, width, height * .21f, 0, 0x00010308, 0xCC010308);
    }

    /** Catches a shooting star under the cursor. Returns true when the click was consumed. */
    public static boolean click(double mouseX, double mouseY) {
        if (lastWidth <= 0 || lastHeight <= 0) return false;
        float nx = (float) Math.clamp(mouseX / lastWidth, 0f, 1f);
        float ny = (float) Math.clamp(mouseY / lastHeight, 0f, 1f);
        for (int i = 0; i < shooting.size(); i++) {
            ShootingStar s = shooting.get(i);
            float dx = (nx - s.x) * aspect;
            float dy = ny - s.y;
            boolean hit = dx * dx + dy * dy < .0032f;
            if (!hit) {
                float tailX = s.x - s.vx * s.trail;
                float tailY = s.y - s.vy * s.trail;
                hit = pointSegment(nx * aspect, ny, s.x * aspect, s.y, tailX * aspect, tailY) < .028f;
            }
            if (hit) {
                shooting.remove(i);
                spawnBurst(s.x, s.y);
                return true;
            }
        }
        return false;
    }

    private static void initStars(int cellCount) {
        random.setSeed(0x5EED5EEDL ^ System.nanoTime());
        activeStars = Math.clamp(cellCount / 5, 380, MAX_STARS);
        for (int i = 0; i < activeStars; i++) spawnStar(stars[i], true);
    }

    private static void spawnStar(Star s, boolean initial) {
        s.x = random.nextFloat();
        float band = .70f - .50f * s.x;
        if (random.nextFloat() < .55f) {
            s.y = Math.clamp(band + (float) random.nextGaussian() * .115f, .015f, .985f);
        } else {
            s.y = .015f + random.nextFloat() * .97f;
        }
        s.vx = (random.nextFloat() - .5f) * .010f;
        s.vy = (random.nextFloat() - .5f) * .007f;
        s.life = 5f + random.nextFloat() * 12f;
        s.age = initial ? random.nextFloat() * s.life : 0f;
        s.peak = .34f + random.nextFloat() * .66f;
        s.size = .78f + random.nextFloat() * .52f;
        s.phase = random.nextFloat() * 6.2831f;
        s.twinkleSpeed = .55f + random.nextFloat() * 1.9f;
        s.tone = random.nextFloat();
        s.magnitude = random.nextFloat();
    }

    private static void step(float dt) {
        for (int i = 0; i < activeStars; i++) {
            Star s = stars[i];
            s.age += dt;
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            if (s.age >= s.life || s.x < -.02f || s.x > 1.02f || s.y < -.02f || s.y > 1.02f) {
                spawnStar(s, false);
            }
        }

        nextShooting -= dt;
        if (nextShooting <= 0f) {
            spawnShooting();
            nextShooting = 1.8f + random.nextFloat() * 3.4f;
        }
        for (int i = shooting.size() - 1; i >= 0; i--) {
            ShootingStar s = shooting.get(i);
            s.age += dt;
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            if (s.age >= s.life || s.x < -.25f || s.x > 1.25f || s.y > 1.2f) shooting.remove(i);
        }

        for (int i = bursts.size() - 1; i >= 0; i--) {
            Burst b = bursts.get(i);
            b.age += dt;
            if (b.age >= b.life) {
                bursts.remove(i);
                continue;
            }
            float drag = (float) Math.exp(-1.6f * dt);
            for (Particle p : b.particles) {
                p.age += dt;
                if (p.age >= p.life) continue;
                p.vy += .20f * dt;
                p.vx *= drag;
                p.vy *= drag;
                p.x += p.vx * dt;
                p.y += p.vy * dt;
            }
        }
    }

    private static void spawnShooting() {
        if (shooting.size() >= MAX_SHOOTING) return;
        ShootingStar s = new ShootingStar();
        boolean right = random.nextBoolean();
        float angle = (float) Math.toRadians(20 + random.nextFloat() * 35);
        float speed = .26f + random.nextFloat() * .20f;
        s.vx = (right ? 1f : -1f) * (float) Math.cos(angle) * speed / Math.max(.65f, aspect);
        s.vy = (float) Math.sin(angle) * speed;
        s.x = right ? -.06f + random.nextFloat() * .34f : .72f + random.nextFloat() * .34f;
        s.y = .02f + random.nextFloat() * .34f;
        s.life = 1.5f + random.nextFloat() * .8f;
        s.trail = .30f + random.nextFloat() * .28f;
        s.seed = random.nextFloat() * 6.2831f;
        float pick = random.nextFloat();
        if (pick < .42f) s.color = 0xFFDCEBFF;
        else if (pick < .74f) s.color = 0xFFFFE1A0;
        else s.color = Colors.lerp(0xFFFFFFFF, Theme.accent2() | 0xFF000000, .55f);
        shooting.add(s);
    }

    private static void spawnBurst(float x, float y) {
        if (bursts.size() >= MAX_BURSTS) bursts.remove(0);
        int accent = Theme.accent() | 0xFF000000;
        int accent2 = Theme.accent2() | 0xFF000000;
        Burst b = new Burst();
        b.x = x;
        b.y = y;
        b.life = 1.5f;
        b.ringMax = .26f + random.nextFloat() * .10f;
        b.seed = random.nextFloat() * 6.2831f;
        b.color = accent;
        b.color2 = accent2;
        int[] palette = {0xFFFFFFFF, accent, accent2, 0xFFFFD98A, 0xFFBFE0FF};
        b.particles = new Particle[34 + random.nextInt(12)];
        for (int i = 0; i < b.particles.length; i++) {
            Particle p = new Particle();
            float angle = random.nextFloat() * 6.2831f;
            float speed = .10f + random.nextFloat() * .42f;
            p.x = x;
            p.y = y;
            p.vx = (float) Math.cos(angle) * speed / Math.max(.7f, aspect);
            p.vy = (float) Math.sin(angle) * speed - .04f;
            p.life = .55f + random.nextFloat() * .75f;
            p.size = .78f + random.nextFloat() * .65f;
            float glyphPick = random.nextFloat();
            p.glyph = glyphPick < .36f ? FLARE : glyphPick < .66f ? STAR : glyphPick < .86f ? PLUS : SPARKLE;
            p.color = palette[random.nextInt(palette.length)];
            b.particles[i] = p;
        }
        bursts.add(b);
    }

    private static void drawMilkyWay(DrawContext ctx, int width, int height, int accent) {
        int band = Colors.withAlpha(Colors.lerp(0xFF22345A, accent, .20f), .055f);
        int clear = 0x00000000;
        int slices = 40;
        float half = height * .20f;
        for (int i = 0; i < slices; i++) {
            float x = i / (float) slices * width;
            float w = width / (float) slices + 1f;
            float nx = (i + .5f) / slices;
            float cy = height * (.70f - .50f * nx);
            Render2D.gradientV(ctx, x, cy - half, w, half, 0, clear, band);
            Render2D.gradientV(ctx, x, cy, w, half, 0, band, clear);
        }
    }

    private static void drawStars(int width, int height, float cellW, float cellH,
                                  float time, int accent, int accent2) {
        for (int i = 0; i < activeStars; i++) {
            Star s = stars[i];
            float dx = (s.x - pointerX) * aspect;
            float dy = s.y - pointerY;
            float hover = (float) Math.exp(-(dx * dx + dy * dy) * 46f);
            float twinkle = .62f + .38f * (float) Math.sin(
                    time * (s.twinkleSpeed + hover * 5.5f) + s.phase + hover * 2.1f);
            float fadeIn = smooth01(s.age / 1.0f);
            float fadeOut = smooth01((s.life - s.age) / 2.0f);
            float alpha = s.peak * fadeIn * fadeOut * (.55f + .45f * twinkle);
            alpha = Math.min(1f, alpha * (1f + hover * 1.35f));
            if (alpha < .012f) continue;

            int glyph = baseGlyph(s.magnitude);
            if (hover > .16f) glyph = promote(glyph);
            if (hover > .48f) glyph = promote(glyph);

            int base = starColor(s.tone, accent, accent2);
            int color = Colors.lerp(base, 0xFFFFFFFF, Math.min(.82f, hover * .72f));
            if (hover > .22f) color = Colors.lerp(color, accent2, hover * .20f);
            color = Colors.withAlpha(color, alpha);

            float px = s.x * width;
            float py = s.y * height;
            float scale = s.size * (1f + hover * .50f);
            float w = cellW * scale;
            float h = cellH * scale;

            if (hover > .34f) {
                int glow = Colors.withAlpha(Colors.lerp(accent2, 0xFFFFFFFF, .45f), alpha * hover * .10f);
                add(DOT, px - cellW * 1.9f, py - cellH * 1.9f, cellW * 3.8f, cellH * 3.8f, glow);
            }
            add(glyph, px - w / 2f, py - h / 2f, w, h, color);
        }
    }

    private static void drawShooting(int width, int height, float cellW, float cellH, float time) {
        for (ShootingStar s : shooting) {
            float fadeIn = smooth01(s.age / .12f);
            float fadeOut = smooth01((s.life - s.age) / .35f);
            float fade = fadeIn * fadeOut;
            if (fade <= .01f) continue;

            float lengthPx = (float) Math.sqrt(
                    Math.pow(s.vx * s.trail * width, 2) + Math.pow(s.vy * s.trail * height, 2));
            int samples = Math.clamp((int) (lengthPx / 5f), 10, 42);
            int trailGlyph = trailGlyph(s.vx, s.vy);

            for (int i = 0; i < samples; i++) {
                float t = i / (float) (samples - 1);
                float px = (s.x - s.vx * s.trail * t) * width;
                float py = (s.y - s.vy * s.trail * t) * height;
                int glyph;
                if (i == 0) glyph = SPARKLE;
                else if (i < 3) glyph = STAR;
                else if (i < 7) glyph = PLUS;
                else if (t < .58f) glyph = trailGlyph;
                else glyph = DOT;
                float shimmer = .78f + .22f * (float) Math.sin(time * 21f + s.seed + t * 9f);
                float alpha = (float) Math.pow(1f - t, 1.5) * fade * shimmer;
                int color = Colors.lerp(0xFFFFFFFF, s.color, .18f + .68f * t);
                color = Colors.withAlpha(color, alpha);
                float scale = 1.16f - .46f * t;
                float w = cellW * scale;
                float h = cellH * scale;
                add(glyph, px - w / 2f, py - h / 2f, w, h, color);
            }

            float hx = s.x * width;
            float hy = s.y * height;
            int halo = Colors.withAlpha(s.color, fade * .16f);
            add(DOT, hx - cellW * 1.7f, hy - cellH * 1.7f, cellW * 3.4f, cellH * 3.4f, halo);
        }
    }

    private static void drawBursts(int width, int height, float cellW, float cellH,
                                   float time, int accent, int accent2) {
        for (Burst b : bursts) {
            float p = Math.clamp(b.age / b.life, 0f, 1f);
            float cx = b.x * width;
            float cy = b.y * height;

            // White-hot core and a short, bright flash.
            if (b.age < .24f) {
                float flash = 1f - b.age / .24f;
                int core = Colors.withAlpha(Colors.lerp(0xFFFFFFFF, accent, .22f), .92f * flash);
                float size = cellW * (2.0f + 2.4f * (1f - flash));
                add(FLARE, cx - size / 2f, cy - size, size, size * 2f, core);
                int glow = Colors.withAlpha(Colors.lerp(accent2, 0xFFFFFFFF, .35f), .16f * flash);
                add(DOT, cx - cellW * 4.4f, cy - cellH * 4.4f, cellW * 8.8f, cellH * 8.8f, glow);
            }

            // Two expanding shockwave rings.
            float radius1 = b.ringMax * easeOutCubic(Math.min(1f, p * 1.28f));
            float radius2 = b.ringMax * .64f * easeOutCubic(Math.min(1f, Math.max(0f, p - .10f) / .90f));
            float alpha1 = (float) Math.pow(1f - p, 1.8) * .92f;
            float alpha2 = (float) Math.pow(1f - p, 2.4) * .55f;
            drawRing(cx, cy, radius1, alpha1, b.color, b.seed, time, cellW, cellH);
            drawRing(cx, cy, radius2, alpha2, b.color2, b.seed + 2.4f, time, cellW, cellH);

            // A small star is reborn where the shooting star was caught.
            if (b.age > .30f) {
                float rp = (b.age - .30f) / (b.life - .30f);
                float ra = (float) Math.sin(rp * Math.PI);
                int remnant = Colors.withAlpha(Colors.lerp(0xFFFFFFFF, b.color2, .42f), ra * .9f);
                float size = cellW * (1.25f + rp * .55f);
                add(SPARKLE, cx - size / 2f, cy - size, size, size * 2f, remnant);
            }

            for (Particle particle : b.particles) {
                if (particle.age >= particle.life) continue;
                float lp = particle.age / particle.life;
                float alpha = (float) Math.pow(1f - lp, 1.25);
                float px = particle.x * width;
                float py = particle.y * height;
                float w = cellW * particle.size;
                float h = cellH * particle.size;
                int head = Colors.withAlpha(Colors.lerp(particle.color, 0xFFFFFFFF, .30f), alpha);
                add(particle.glyph, px - w / 2f, py - h / 2f, w, h, head);

                int trail = trailGlyph(particle.vx, particle.vy);
                for (int k = 1; k <= 3; k++) {
                    float tx = (particle.x - particle.vx * .032f * k) * width;
                    float ty = (particle.y - particle.vy * .032f * k) * height;
                    float ta = alpha * (1f - k * .25f) * .52f;
                    int color = Colors.withAlpha(particle.color, ta);
                    float tw = cellW * particle.size * .82f;
                    float th = cellH * particle.size * .82f;
                    add(trail, tx - tw / 2f, ty - th / 2f, tw, th, color);
                }
            }
        }
    }

    private static void drawRing(float cx, float cy, float radius, float alpha, int color,
                                 float seed, float time, float cellW, float cellH) {
        if (radius <= .001f || alpha <= .012f) return;
        float radiusPx = radius * (float) lastHeight;
        int count = Math.clamp((int) (6.2831f * radiusPx / (cellW * .85f)), 16, 170);
        for (int i = 0; i < count; i++) {
            float angle = i / (float) count * 6.2831f;
            float shimmer = .72f + .28f * (float) Math.sin(angle * 5f + time * 3f + seed);
            int c = Colors.withAlpha(Colors.lerp(0xFFFFFFFF, color, .28f + .42f * shimmer), alpha * shimmer);
            int glyph = i % 3 == 0 ? SPARKLE : RING;
            float px = cx + (float) Math.cos(angle) * radiusPx;
            float py = cy + (float) Math.sin(angle) * radiusPx;
            float w = cellW * .84f;
            float h = cellH * .84f;
            add(glyph, px - w / 2f, py - h / 2f, w, h, c);
        }
    }

    private static int baseGlyph(float magnitude) {
        if (magnitude < .34f) return DOT;
        if (magnitude < .64f) return PLUS;
        if (magnitude < .88f) return STAR;
        return SPARKLE;
    }

    private static int promote(int glyph) {
        return switch (glyph) {
            case DOT -> PLUS;
            case PLUS -> STAR;
            default -> SPARKLE;
        };
    }

    private static int starColor(float tone, int accent, int accent2) {
        if (tone < .60f) return Colors.lerp(0xFFDCEBFF, accent, .18f + tone * .25f);
        if (tone < .84f) return Colors.lerp(0xFFFFE6B4, accent2, .18f);
        return Colors.lerp(0xFFF6F8FF, accent2, .52f);
    }

    private static int trailGlyph(float vx, float vy) {
        float ax = Math.abs(vx * aspect);
        float ay = Math.abs(vy);
        if (ay < ax * .45f) return DASH;
        return vx * vy > 0f ? BACKSLASH : SLASH;
    }

    private static float pointSegment(float px, float py, float ax, float ay, float bx, float by) {
        float abx = bx - ax, aby = by - ay;
        float length = abx * abx + aby * aby;
        float t = length <= 1e-8f ? 0f : Math.clamp(((px - ax) * abx + (py - ay) * aby) / length, 0f, 1f);
        float dx = px - (ax + abx * t);
        float dy = py - (ay + aby * t);
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private static float smooth01(float t) {
        t = Math.clamp(t, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static float easeOutCubic(float t) {
        float f = 1f - Math.clamp(t, 0f, 1f);
        return 1f - f * f * f;
    }

    private static void add(int glyph, float x, float y, float w, float h, int color) {
        int count = counts[glyph];
        float[] buf = quads[glyph];
        if (buf == null) {
            buf = quads[glyph] = new float[512 * 8];
            colors[glyph] = new int[512];
        } else if ((count + 1) * 8 > buf.length) {
            int capacity = buf.length / 8;
            float[] grown = new float[capacity * 2 * 8];
            System.arraycopy(buf, 0, grown, 0, buf.length);
            quads[glyph] = buf = grown;
            colors[glyph] = Arrays.copyOf(colors[glyph], capacity * 2);
        }
        int o = count * 8;
        buf[o] = x;
        buf[o + 1] = y;
        buf[o + 2] = x + w;
        buf[o + 3] = y + h;
        float u0 = glyph * TEX_CELL / (float) ATLAS_W;
        float u1 = (glyph + 1) * TEX_CELL / (float) ATLAS_W;
        buf[o + 4] = u0;
        buf[o + 5] = 0f;
        buf[o + 6] = u1;
        buf[o + 7] = 1f;
        colors[glyph][count] = color;
        counts[glyph] = count + 1;
    }

    private static TextureSetup atlas() {
        if (atlasSetup != null) return atlasSetup;
        BufferedImage img = new BufferedImage(ATLAS_W, ATLAS_H, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < ATLAS_H; y++) {
            for (int x = 0; x < TEX_CELL; x++) {
                float dx = x - 7.5f, dy = y - 15.5f;
                float adx = Math.abs(dx), ady = Math.abs(dy);
                float dist = (float) Math.sqrt(dx * dx + dy * dy);

                // · tiny diamond dot
                if (adx + ady <= 1.9f) set(img, DOT * TEX_CELL + x, y);
                // * eight-ray asterisk
                if ((adx <= .8f && ady <= 5.8f) || (ady <= .8f && adx <= 5.8f)
                        || (Math.abs(adx - ady) <= .75f && adx <= 4.1f)) set(img, STAR * TEX_CELL + x, y);
                // + plus
                if ((adx <= 1f && ady <= 4.9f) || (ady <= 1f && adx <= 4.9f)) set(img, PLUS * TEX_CELL + x, y);
                // ✦ tapered four-point sparkle
                float taperX = 1.30f * (1f - ady / 7.6f);
                float taperY = 1.30f * (1f - adx / 7.6f);
                if ((adx <= Math.max(.55f, taperX) && ady <= 7.4f)
                        || (ady <= Math.max(.55f, taperY) && adx <= 7.4f)
                        || (adx <= 1.0f && ady <= 1.0f)) set(img, SPARKLE * TEX_CELL + x, y);
                // - horizontal dash
                if (adx <= 5.7f && ady <= .9f) set(img, DASH * TEX_CELL + x, y);
                // / diagonal
                if (ady <= 11.6f && Math.abs(dx + .391f * dy) <= 1.0f) set(img, SLASH * TEX_CELL + x, y);
                // \ diagonal
                if (ady <= 11.6f && Math.abs(dx - .391f * dy) <= 1.0f) set(img, BACKSLASH * TEX_CELL + x, y);
                // ○ hollow ring
                if (Math.abs(dist - 5.6f) <= 1.0f) set(img, RING * TEX_CELL + x, y);
                // ✕ thin diagonal flare
                if (Math.abs(adx - ady) <= .8f && adx <= 4.5f) set(img, FLARE * TEX_CELL + x, y);
            }
        }
        NativeImage pixels = GpuImage.blank(ATLAS_W, ATLAS_H);
        GpuImage.blitAlpha(img, pixels, 0, 0);
        atlas = new GpuImage("somevisuals_ansi_night_sky", pixels);
        atlas.markDirty();
        atlas.setup();
        atlasSetup = TextureSetup.of(atlas.getGlTextureView(), RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
        return atlasSetup;
    }

    private static void set(BufferedImage img, int x, int y) {
        img.setRGB(x, y, 0xFFFFFFFF);
    }

    private static final class Star {
        float x, y, vx, vy;
        float age, life, peak, size, phase, twinkleSpeed, tone, magnitude;
    }

    private static final class ShootingStar {
        float x, y, vx, vy, age, life, trail, seed;
        int color;
    }

    private static final class Burst {
        float x, y, age, life, ringMax, seed;
        int color, color2;
        Particle[] particles;
    }

    private static final class Particle {
        float x, y, vx, vy, age, life, size;
        int glyph, color;
    }
}
