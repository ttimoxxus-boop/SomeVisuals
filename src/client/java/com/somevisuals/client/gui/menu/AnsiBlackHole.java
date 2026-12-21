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
import java.util.Arrays;
import java.util.Random;

/**
 * ANSI-art main menu backdrop: "Чёрная дыра".
 * The mouse cursor is a singularity: stars (*, +, ✦) are dragged towards it along
 * spiral paths and stretch into dashes (-, /, \) as they speed up. A dark void
 * sits at the very centre, framed by a bright orange/yellow accretion disk of
 * ANSI block glyphs (▓, ▒ and a faint ░ corona).
 */
public final class AnsiBlackHole {
    private static final int ATLAS_W = 256;
    private static final int ATLAS_H = 32;
    private static final int TEX_CELL = 16;
    private static final int GLYPHS = 9;
    private static final int STAR = 0, PLUS = 1, SPARKLE = 2, DASH = 3, SLASH = 4, BACKSLASH = 5,
            BLOCK_DARK = 6, BLOCK_MEDIUM = 7, BLOCK_LIGHT = 8;

    private static final float HORIZON = .060f;
    private static final float DISK_OUTER = 2.75f;
    private static final int MAX_STARS = 1500;

    private static GpuImage atlas;
    private static TextureSetup atlasSetup;
    private static final float[][] quads = new float[GLYPHS][];
    private static final int[][] colors = new int[GLYPHS][];
    private static final int[] counts = new int[GLYPHS];

    private static int[] cellGlyph = new int[0];
    private static int[] cellColor = new int[0];

    private static final Star[] stars = new Star[MAX_STARS];
    static {
        for (int i = 0; i < stars.length; i++) stars[i] = new Star();
    }
    private static int activeStars;
    private static final Random random = new Random();

    private static long lastOpenedAt;
    private static long lastFrameNs;
    private static float lastAspect = -1f;
    private static float pointerX, pointerY;
    private static float smoothX, smoothY;
    private static float aspect = 16f / 9f;

    private AnsiBlackHole() {}

    public static void draw(DrawContext ctx, int width, int height, int mouseX, int mouseY, long openedAt) {
        if (width <= 0 || height <= 0) return;
        long now = System.nanoTime();
        aspect = width / (float) height;
        float cellW = Math.max(6f, width / 150f);
        float cellH = Math.max(10.5f, Math.min(cellW * 1.95f, height / 38f));
        int cols = Math.max(1, (int) Math.ceil(width / cellW));
        int rows = Math.max(1, (int) Math.ceil(height / cellH));

        float targetX = Math.clamp(mouseX / (float) width, 0f, 1f) * aspect;
        float targetY = Math.clamp(mouseY / (float) height, 0f, 1f);

        boolean reinit = lastOpenedAt != openedAt || Math.abs(aspect - lastAspect) > .01f || activeStars == 0;
        if (reinit) {
            lastOpenedAt = openedAt;
            lastAspect = aspect;
            lastFrameNs = now;
            pointerX = smoothX = targetX;
            pointerY = smoothY = targetY;
            initStars(cols * rows);
        } else {
            float dt = Math.clamp((now - lastFrameNs) / 1_000_000_000f, 0f, .05f);
            lastFrameNs = now;
            float follow = dt <= 0f ? 0f : 1f - (float) Math.exp(-dt * 14f);
            smoothX += (targetX - smoothX) * follow;
            smoothY += (targetY - smoothY) * follow;
            pointerX = smoothX;
            pointerY = smoothY;
            if (dt > 0f) step(dt);
        }
        double elapsed = Math.max(0, (now - openedAt) / 1_000_000_000.0);

        // Deep space backdrop with a barely visible theme wash.
        Render2D.gradientV(ctx, 0, 0, width, height, 0, 0xFF010207, 0xFF050A15);
        int interfaceTint = Theme.interfaceTint();
        if ((interfaceTint >>> 24) != 0) ctx.fill(0, 0, width, height, Colors.fade(interfaceTint, .10f));

        int accent = Theme.accent() | 0xFF000000;
        int accent2 = Theme.accent2() | 0xFF000000;

        int cells = cols * rows;
        if (cellGlyph.length < cells) {
            cellGlyph = new int[cells];
            cellColor = new int[cells];
        }
        Arrays.fill(cellGlyph, 0, cells, -1);

        // 1. Stars and stretched dashes.
        for (int i = 0; i < activeStars; i++) {
            Star s = stars[i];
            int col = (int) (s.x / aspect * cols);
            int row = (int) (s.y * rows);
            if (col < 0 || col >= cols || row < 0 || row >= rows) continue;
            int idx = row * cols + col;
            if (cellGlyph[idx] != -1) continue;

            float dx = s.x - pointerX, dy = s.y - pointerY;
            float r = (float) Math.sqrt(dx * dx + dy * dy);
            float heat = Math.clamp(1f - r / (HORIZON * 9.5f), 0f, 1f);
            float speed = (float) Math.sqrt(s.vx * s.vx + s.vy * s.vy);
            int glyph;
            int color;
            float alpha;
            if (speed < .055f) {
                glyph = s.baseGlyph;
                float twinkle = .82f + .18f * (float) Math.sin(elapsed * 2.1 + s.seed * 41f + s.x * 3f);
                int base = switch (glyph) {
                    case PLUS -> Colors.lerp(0xFFFFE4C2, accent2, .25f);
                    case SPARKLE -> Colors.lerp(0xFFE8F1FF, accent2, .45f);
                    default -> Colors.lerp(0xFFD6E4FF, accent, .24f);
                };
                int hotColor = Colors.lerp(0xFFFF8A2A, 0xFFFFD65C, .55f);
                color = Colors.lerp(base, hotColor, heat * .5f);
                alpha = (glyph == SPARKLE ? .97f : .78f) * twinkle;
            } else {
                float horizontal = Math.abs(s.vx);
                float slash = Math.abs(s.vx - s.vy) * .70710678f;
                float backslash = Math.abs(s.vx + s.vy) * .70710678f;
                if (horizontal >= slash && horizontal >= backslash) glyph = DASH;
                else if (slash >= backslash) glyph = SLASH;
                else glyph = BACKSLASH;
                int base = Colors.lerp(0xFFE8F3FF, accent, .28f);
                int hot = Colors.lerp(0xFFFF781F, 0xFFFFDC6A, Math.clamp(speed / .55f, 0f, 1f));
                color = Colors.lerp(base, hot, Math.clamp(heat * .85f + speed * .22f, 0f, .92f));
                alpha = .78f + .22f * Math.clamp(speed / .45f, 0f, 1f);
            }
            cellGlyph[idx] = glyph;
            cellColor[idx] = withAlpha(color, alpha);
        }

        // 2. Void + swirling accretion disk.
        float outer = HORIZON * DISK_OUTER;
        int minCol = Math.max(0, (int) Math.floor((pointerX - outer) / aspect * cols));
        int maxCol = Math.min(cols - 1, (int) Math.ceil((pointerX + outer) / aspect * cols));
        int minRow = Math.max(0, (int) Math.floor((pointerY - outer) * rows));
        int maxRow = Math.min(rows - 1, (int) Math.ceil((pointerY + outer) * rows));
        float time = (float) elapsed;
        for (int row = minRow; row <= maxRow; row++) {
            float wy = (row + .5f) / rows;
            for (int col = minCol; col <= maxCol; col++) {
                float wx = (col + .5f) / cols * aspect;
                float dx = wx - pointerX, dy = wy - pointerY;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                float h = dist / HORIZON;
                if (h > DISK_OUTER) continue;
                int idx = row * cols + col;
                if (h < 1.04f) {
                    cellGlyph[idx] = -1;
                    continue;
                }
                float angle = (float) Math.atan2(dy, dx);
                float spin = time * (3.2f + 4.8f / Math.max(1f, h));
                float wave = .5f + .5f * (float) Math.sin(angle * 3f + spin * 2f - h * 4.5f
                        + (float) Math.sin(angle * 5f - time * 1.4f + h * 2.2f) * .55f);
                float grain = .5f + .5f * (float) Math.sin(angle * 9f + time * 6f + h * 8f);
                int glyph;
                int color;
                float alpha;
                if (h < 1.52f) {
                    glyph = (wave > .22f || grain > .60f) ? BLOCK_DARK : BLOCK_MEDIUM;
                    float hotMix = Math.clamp((1.52f - h) / .48f + (wave - .5f) * .35f, 0f, 1f);
                    color = Colors.lerp(0xFFFF8A2A, 0xFFFFE9A0, hotMix);
                    alpha = .96f + .04f * wave;
                } else if (h < 2.15f) {
                    glyph = wave > .54f ? BLOCK_DARK : BLOCK_MEDIUM;
                    float mix = Math.clamp((2.15f - h) / .63f * .75f + grain * .25f, 0f, 1f);
                    color = Colors.lerp(0xFFFF6E18, 0xFFFFB43A, mix);
                    alpha = .88f + .10f * wave;
                } else {
                    float fade = Math.clamp((DISK_OUTER - h) / .60f, 0f, 1f);
                    if (wave > .58f) glyph = BLOCK_MEDIUM;
                    else if (wave > .30f) glyph = BLOCK_LIGHT;
                    else continue;
                    color = Colors.lerp(0xFFC24A14, 0xFFFF8A2A, fade);
                    alpha = fade * .80f;
                }
                cellGlyph[idx] = glyph;
                cellColor[idx] = withAlpha(color, alpha);
            }
        }

        // 3. Emit the ANSI grid.
        for (int i = 0; i < GLYPHS; i++) counts[i] = 0;
        for (int row = 0; row < rows; row++) {
            float y = row * cellH;
            for (int col = 0; col < cols; col++) {
                int idx = row * cols + col;
                int glyph = cellGlyph[idx];
                if (glyph < 0) continue;
                add(glyph, col * cellW, y, cellW, cellH, cellColor[idx]);
            }
        }
        TextureSetup setup = atlas();
        for (int i = 0; i < GLYPHS; i++) {
            if (counts[i] > 0) Render2D.texturedQuadsColored(ctx, setup, quads[i], colors[i], counts[i]);
        }

        // Soft frame vignette.
        Render2D.gradientV(ctx, 0, 0, width, height * .12f, 0, 0x88010308, 0x00010308);
        Render2D.gradientV(ctx, 0, height * .80f, width, height * .20f, 0, 0x00010308, 0xCC010308);
    }

    private static void initStars(int cellCount) {
        random.setSeed(0x5EEDBEEFL ^ System.nanoTime());
        activeStars = Math.clamp(cellCount / 6, 360, MAX_STARS);
        for (int i = 0; i < activeStars; i++) spawn(stars[i], true);
    }

    private static void spawn(Star s, boolean initial) {
        float minDist = HORIZON * 3.2f;
        for (int tries = 0; tries < 24; tries++) {
            float x = random.nextFloat() * aspect;
            float y = random.nextFloat();
            float dx = x - pointerX, dy = y - pointerY;
            if (dx * dx + dy * dy > minDist * minDist) {
                s.x = x;
                s.y = y;
                break;
            }
            if (tries == 23) {
                s.x = pointerX < aspect * .5f ? aspect * .94f : aspect * .06f;
                s.y = pointerY < .5f ? .92f : .08f;
            }
        }
        s.vx = (random.nextFloat() - .5f) * .03f;
        s.vy = (random.nextFloat() - .5f) * .03f;
        s.seed = random.nextFloat();
        float pick = random.nextFloat();
        s.baseGlyph = pick < .64f ? STAR : pick < .89f ? PLUS : SPARKLE;
    }

    private static void step(float dt) {
        for (int i = 0; i < activeStars; i++) {
            Star s = stars[i];
            float dx = pointerX - s.x, dy = pointerY - s.y;
            float r2 = dx * dx + dy * dy;
            float r = (float) Math.sqrt(r2) + 1e-5f;
            float pull = .0042f / (r2 + .011f);
            float swirl = .0024f / (r + .042f);
            float ax = dx / r * pull - dy / r * swirl;
            float ay = dy / r * pull + dx / r * swirl;
            s.vx += ax * dt;
            s.vy += ay * dt;
            float speed = (float) Math.sqrt(s.vx * s.vx + s.vy * s.vy);
            if (speed > .95f) {
                float scale = .95f / speed;
                s.vx *= scale;
                s.vy *= scale;
            }
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            if (r < HORIZON || s.x < -.08f || s.x > aspect + .08f || s.y < -.08f || s.y > 1.08f) {
                spawn(s, false);
            }
        }
    }

    private static int withAlpha(int color, float alpha) {
        int a = Math.round(Math.clamp(alpha, 0f, 1f) * 255f);
        return (a << 24) | (color & 0xFFFFFF);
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
                // * (8-ray asterisk)
                if ((adx <= .8f && ady <= 6.2f) || (ady <= .8f && adx <= 5.4f)
                        || (Math.abs(adx - ady) <= .85f && adx <= 4.2f)) set(img, STAR * TEX_CELL + x, y);
                // + (plus)
                if ((adx <= 1f && ady <= 5.6f) || (ady <= 1f && adx <= 5.6f)) set(img, PLUS * TEX_CELL + x, y);
                // ✦ (four-point sparkle)
                if ((adx <= 1.15f && ady <= 6.5f) || (ady <= 1.15f && adx <= 6.5f)
                        || (adx + ady <= 3.4f)) set(img, SPARKLE * TEX_CELL + x, y);
                // - horizontal dash
                if (adx <= 5.6f && ady <= 1f) set(img, DASH * TEX_CELL + x, y);
                // / diagonal
                if (ady <= 11.8f && Math.abs(dx + .391f * dy) <= 1.05f) set(img, SLASH * TEX_CELL + x, y);
                // \ diagonal
                if (ady <= 11.8f && Math.abs(dx - .391f * dy) <= 1.05f) set(img, BACKSLASH * TEX_CELL + x, y);
                // ▓ (75% coverage)
                if (((x & 1) != 0) || ((y & 1) != 0)) set(img, BLOCK_DARK * TEX_CELL + x, y);
                // ▒ (50% checker)
                if (((x + y) & 1) == 0) set(img, BLOCK_MEDIUM * TEX_CELL + x, y);
                // ░ (25% dither blocks)
                if ((x & 3) < 2 && (y & 3) < 2) set(img, BLOCK_LIGHT * TEX_CELL + x, y);
            }
        }
        NativeImage pixels = GpuImage.blank(ATLAS_W, ATLAS_H);
        GpuImage.blitAlpha(img, pixels, 0, 0);
        atlas = new GpuImage("somevisuals_ansi_black_hole", pixels);
        atlas.markDirty();
        atlas.setup();
        atlasSetup = TextureSetup.of(atlas.getGlTextureView(), RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
        return atlasSetup;
    }

    private static void set(BufferedImage img, int x, int y) {
        img.setRGB(x, y, 0xFFFFFFFF);
    }

    private static final class Star {
        float x, y, vx, vy, seed;
        int baseGlyph;
    }
}
