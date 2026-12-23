package com.somevisuals.client.hud.widget;

import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.hud.HudWidget;
import com.somevisuals.client.hud.HudDraw;
import com.somevisuals.client.hud.Notifications;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.render.font.Fonts;
import net.minecraft.client.gui.DrawContext;

public class NotificationsWidget extends HudWidget {

    public NotificationsWidget() {
        super("notifications", "Уведомления", 1f, 0.9f);
    }

    @Override
    public boolean isVisible() {
        return ModuleManager.NOTIFICATIONS.isEnabled();
    }

    @Override
    public void setVisible(boolean v) {
        ModuleManager.NOTIFICATIONS.setEnabled(v);
    }

    @Override
    protected void layout(boolean editing) {
        w = Notifications.CARD_W;
        h = Notifications.CARD_H;
    }

    @Override
    protected void draw(DrawContext ctx, boolean editing) {
        if (editing && Notifications.isEmpty()) {
            HudDraw.card(ctx, x, y, w, h, 6);
            Fonts.SEMIBOLD.drawCentered(ctx, "Уведомления", x + HudDraw.PAD_X, y + 8, 7f, HudDraw.TEXT);
            Fonts.REGULAR.drawCentered(ctx, "Сообщение о том, что случилось", x + HudDraw.PAD_X, y + 16, 5.8f, HudDraw.LABEL);
            Render2D.rect(ctx, x + 6, y + h - 2.5f, w * .74f, .7f, .35f, 0x88FFFFFF);
        }
        Notifications.render(ctx, x, y, alignRight(), alignBottom());
    }
}
