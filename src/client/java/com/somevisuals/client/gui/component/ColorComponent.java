package com.somevisuals.client.gui.component;

import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.module.setting.ColorSetting;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.render.font.Fonts;
import net.minecraft.client.gui.DrawContext;

import java.awt.Color;

public final class ColorComponent extends SettingComponent {
    private static final float TOP = 20, FIELD = 32, ALPHA_Y = 65;
    private final ColorSetting setting;
    private final float[] hsv = new float[3];
    private int color;
    private int dragging;

    public ColorComponent(ColorSetting setting) {
        this.setting = setting;
        sync();
    }

    @Override public float height() { return 77; }

    @Override public void render(DrawContext ctx, float mx, float my) {
        if (color != setting.get()) sync();
        if (dragging != 0 && mx > -9000) update(mx, my);
        drawCard(ctx, mx, my);
        float left = x + PAD, width = w - PAD * 2;
        Fonts.REGULAR.drawCentered(ctx, Fonts.REGULAR.trim(setting.getName(), LABEL_SIZE, width - 23), left, y + 10, LABEL_SIZE, Theme.TEXT);
        Render2D.rect(ctx, left + width - 17, y + 5, 17, 10, 3, Theme.TRACK);
        Render2D.rect(ctx, left + width - 17, y + 5, 17, 10, 3, color);

        Render2D.gradientH(ctx, left, y + TOP, width, FIELD, 3, 0xFFFFFFFF, Color.HSBtoRGB(hsv[0], 1, 1));
        Render2D.gradientV(ctx, left, y + TOP, width, FIELD, 3, 0x00000000, 0xFF000000);
        marker(ctx, left + width * hsv[1], y + TOP + FIELD * (1 - hsv[2]));

        for (int i = 0; i < 6; i++) {
            Render2D.gradientH(ctx, left + width * i / 6, y + 55, width / 6, 6, 0,
                    Color.HSBtoRGB(i / 6f, 1, 1), Color.HSBtoRGB((i + 1) / 6f, 1, 1));
        }
        marker(ctx, left + width * hsv[0], y + 58);
        Fonts.SEMIBOLD.drawCentered(ctx, "A", left, y + 68, 6, Theme.TEXT_DIM);
        int rgb = color & 0xFFFFFF;
        Render2D.rect(ctx, left + 12, y + ALPHA_Y, width - 12, 6, 3, Theme.TRACK);
        Render2D.gradientH(ctx, left + 12, y + ALPHA_Y, width - 12, 6, 3, rgb, rgb | 0xFF000000);
        marker(ctx, left + 12 + (width - 12) * (color >>> 24) / 255f, y + 68);
    }

    @Override public boolean mouseClicked(float mx, float my, int button) {
        if (button != 0 || !isHovered(mx, my) || mx < x + PAD || mx > x + w - PAD) return false;
        float row = my - y;
        if (row >= TOP && row <= TOP + FIELD) dragging = 1;
        else if (row >= 54 && row <= 62) dragging = 2;
        else if (row >= 64 && row <= 72 && mx >= x + PAD + 12) dragging = 3;
        else return false;
        update(mx, my);
        return true;
    }

    @Override public void mouseReleased() { dragging = 0; }

    private void sync() {
        color = setting.get();
        Color.RGBtoHSB(color >>> 16 & 255, color >>> 8 & 255, color & 255, hsv);
    }

    private void update(float mx, float my) {
        float offset = mx - x - PAD, width = w - PAD * 2;
        float horizontal = Math.clamp(offset / width, 0, 1);
        if (dragging == 1) {
            hsv[1] = horizontal;
            hsv[2] = 1 - Math.clamp((my - y - TOP) / FIELD, 0, 1);
        } else if (dragging == 2) {
            hsv[0] = horizontal;
        }
        int alpha = dragging == 3 ? Math.round(255 * Math.clamp((offset - 12) / (width - 12), 0, 1)) : color >>> 24;
        color = (dragging == 3 ? color : Color.HSBtoRGB(hsv[0], hsv[1], hsv[2])) & 0xFFFFFF | alpha << 24;
        setting.set(color);
    }

    private static void marker(DrawContext ctx, float x, float y) {
        Render2D.circle(ctx, x, y, 3.3f, 0xFF15151A);
        Render2D.circleOutline(ctx, x, y, 3, 1.2f, 0xFFFFFFFF);
    }
}
