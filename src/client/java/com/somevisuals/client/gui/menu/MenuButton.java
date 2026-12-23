package com.somevisuals.client.gui.menu;

import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.render.font.Fonts;
import com.somevisuals.client.render.icon.Icons;
import com.somevisuals.client.util.Anim;
import com.somevisuals.client.util.Colors;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

final class MenuButton extends ClickableWidget {
    private final String icon;
    private final boolean quit;
    private final Runnable action;
    private final Anim highlight = new Anim(15f);
    private float displaySize;
    private boolean primary;

    MenuButton editorial(float size, boolean primary) {
        displaySize = size;
        this.primary = primary;
        return this;
    }

    MenuButton(int x, int y, int w, int h, Text label, String icon, boolean quit, Runnable action) {
        super(x, y, w, h, label);
        this.icon = icon;
        this.quit = quit;
        this.action = action;
    }

    @Override protected void renderWidget(DrawContext ctx, int mx, int my, float delta) {
        float hover = highlight.to(active && (isHovered() || isFocused())).get();
        float x = getX(), y = getY(), h = getHeight(), w = getWidth();
        if (displaySize > 0) {
            MenuBackdrop.action(ctx, getMessage().getString(), x, y, w, h, displaySize, primary, active, hover);
            return;
        }
        if (icon == null) {
            Fonts.SEMIBOLD.drawCentered(ctx, getMessage().getString(), x, y + h / 2, 6.2f,
                    Colors.lerp(0xFFB3BECC, 0xFFFFFFFF, hover));
            return;
        }
        Render2D.gradientV(ctx, x, y, w, h, 5,
                Colors.lerp(0xE0191919, 0xEC303030, hover), Colors.lerp(0xE0141414, 0xEC252525, hover));
        int textColor = active ? 0xFFF0F0F0 : 0xFFA0A0A0;
        if (icon != null) Icons.get(icon).drawCentered(ctx, x + 12, y + h / 2, 8, quit ? 0xFFC9A6A6 : textColor);
        float labelSize = h < 19 ? 6.2f : 7.3f;
        float inset = icon == null ? 0 : 7;
        String label = Fonts.SEMIBOLD.trim(getMessage().getString(), labelSize, w - 12 - (icon == null ? 0 : 23));
        float labelWidth = Fonts.SEMIBOLD.width(label, labelSize);
        Fonts.SEMIBOLD.drawCentered(ctx, label, x + (w - labelWidth) / 2 + inset, y + h / 2, labelSize, textColor);
    }

    @Override public void onClick(Click click, boolean doubled) { action.run(); }

    @Override public boolean keyPressed(KeyInput input) {
        if (!active || !visible) return false;
        int key = input.key();
        if (key != GLFW.GLFW_KEY_ENTER && key != GLFW.GLFW_KEY_KP_ENTER && key != GLFW.GLFW_KEY_SPACE) return false;
        playDownSound(net.minecraft.client.MinecraftClient.getInstance().getSoundManager());
        action.run();
        return true;
    }

    @Override protected void appendClickableNarrations(NarrationMessageBuilder builder) { appendDefaultNarrations(builder); }
}
