package com.somevisuals.client.gui.component;

import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.module.setting.ActionSetting;
import com.somevisuals.client.render.font.Fonts;
import net.minecraft.client.gui.DrawContext;

public final class ActionComponent extends SettingComponent {
    private final ActionSetting setting;

    public ActionComponent(ActionSetting setting) { this.setting = setting; }

    @Override public float height() { return 24f; }

    @Override public void render(DrawContext ctx, float mx, float my) {
        drawCard(ctx, mx, my);
        Fonts.SEMIBOLD.drawCentered(ctx, setting.getName(), x + PAD, y + height() / 2, LABEL_SIZE,
                isHovered(mx, my) ? Theme.accent() : Theme.TEXT);
    }

    @Override public boolean mouseClicked(float mx, float my, int button) {
        if (button != 0 || !isHovered(mx, my)) return false;
        setting.get().run();
        return true;
    }
}
