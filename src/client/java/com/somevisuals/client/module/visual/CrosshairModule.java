package com.somevisuals.client.module.visual;

import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.BooleanSetting;
import com.somevisuals.client.module.setting.NumberSetting;
import com.somevisuals.client.module.setting.ColorSetting;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.util.Anim;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

public final class CrosshairModule extends Module {
    private final com.somevisuals.client.module.setting.ModeSetting shape = add(new com.somevisuals.client.module.setting.ModeSetting("Форма", "Крест", "Точка", "Круг"));
    private final NumberSetting length = add(new NumberSetting("Длина", 5, 1, 16, 1));
    private final NumberSetting gap = add(new NumberSetting("Зазор", 3, 0, 12, 1));
    private final NumberSetting thickness = add(new NumberSetting("Толщина", 1, 1, 5, 1));
    private final BooleanSetting dot = add(new BooleanSetting("Точка", true));
    private final BooleanSetting dynamic = add(new BooleanSetting("Динамический", false));
    private final BooleanSetting accent = add(new BooleanSetting("Цвет темы", false));
    private final ColorSetting fill = add(new ColorSetting("Цвет прицела", 0xFFFFFFFF));
    private final ColorSetting outline = add(new ColorSetting("Цвет обводки", 0xB0000000));
    private final NumberSetting border = add(new NumberSetting("Толщина обводки", 1, 0, 3, 0.25f));
    private final NumberSetting rounding = add(new NumberSetting("Скругление", 0.5f, 0, 3, 0.25f));
    private final Anim spread = new Anim(0f, 16f);

    public CrosshairModule() {
        super("Crosshair", "Настраиваемый статический или динамический прицел", Category.VISUALS);
        length.visibleIf(() -> !shape.is("Точка"));
        gap.visibleIf(() -> !shape.is("Точка"));
        dynamic.visibleIf(() -> !shape.is("Точка"));
        dot.visibleIf(() -> !shape.is("Точка"));
        fill.visibleIf(() -> !accent.get());
        outline.visibleIf(() -> border.get() > 0);
        rounding.visibleIf(() -> shape.is("Крест"));
    }

    public void draw(DrawContext ctx, MinecraftClient client, float tickProgress) {
        float x = ctx.getScaledWindowWidth() / 2f;
        float y = ctx.getScaledWindowHeight() / 2f;
        float expansion = 0;
        if (dynamic.get() && client.player != null) {
            expansion = (1f - client.player.getAttackCooldownProgress(tickProgress)) * 5f
                    + Math.min(4f, (float) client.player.getVelocity().horizontalLength() * 15f);
        }
        float distance = gap.get() + spread.to(expansion).get();
        float size = length.get(), width = thickness.get(), half = width / 2f;
        int color = accent.get() ? Theme.accent() : fill.get();
        if (!shape.is("Крест")) {
            float edge = border.get();
            if (shape.is("Точка")) {
                if (edge > 0) Render2D.circle(ctx, x, y, half + edge, outline.get());
                Render2D.circle(ctx, x, y, half, color);
            } else {
                float r = distance + size + width;
                if (edge > 0) Render2D.circleOutline(ctx, x, y, r + edge, width + 2 * edge, outline.get());
                Render2D.circleOutline(ctx, x, y, r, width, color);
                if (dot.get()) {
                    if (edge > 0) Render2D.circle(ctx, x, y, half + edge, outline.get());
                    Render2D.circle(ctx, x, y, half, color);
                }
            }
            return;
        }
        float[] positions = {x - distance - size, y - half, size, width,
                x + distance, y - half, size, width, x - half, y - distance - size, width, size,
                x - half, y + distance, width, size, x - half, y - half, width, width};
        int elements = dot.get() ? 5 : 4;
        float stroke = border.get(), radius = rounding.get();
        for (int i = 0; stroke > 0 && i < elements * 4; i += 4) {
            Render2D.rect(ctx, positions[i] - stroke, positions[i + 1] - stroke,
                    positions[i + 2] + 2 * stroke, positions[i + 3] + 2 * stroke, radius + stroke, outline.get());
        }
        for (int i = 0; i < elements * 4; i += 4) {
            Render2D.rect(ctx, positions[i], positions[i + 1], positions[i + 2], positions[i + 3], radius, color);
        }
    }

}
