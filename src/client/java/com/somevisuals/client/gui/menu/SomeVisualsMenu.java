package com.somevisuals.client.gui.menu;

import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.render.ClientLogo;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.render.font.Fonts;
import com.somevisuals.client.util.Anim;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerWarningScreen;
import net.minecraft.client.gui.screen.option.OptionsScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.text.Text;

public final class SomeVisualsMenu extends Screen {
    private static final int MARGIN = MenuBackdrop.MARGIN;
    private final Anim entrance = new Anim(0f, 9f).to(1f);
    private final long openedAt = System.nanoTime();
    private int firstRow;
    private int menuWidth;

    public SomeVisualsMenu() {
        super(Text.literal("Some Visuals"));
    }

    @Override protected void init() {
        int rowHeight = Math.clamp((height - 75) / 5 - 4, 12, 23);
        int step = rowHeight + 4;
        menuWidth = Math.max(1, Math.min(174, width - 32));
        int rowsHeight = step * 4 + rowHeight;
        firstRow = Math.min(Math.max(66, (height - rowsHeight) / 2 + 21), height - rowsHeight - 15);
        int x = (width - menuWidth) / 2;

        button(x, firstRow, menuWidth, rowHeight, Text.translatable("menu.singleplayer"), "player",
                () -> client.setScreen(new SelectWorldScreen(this)));
        var multiplayer = button(x, firstRow + step, menuWidth, rowHeight, Text.translatable("menu.multiplayer"), "activity",
                () -> client.setScreen(client.options.skipMultiplayerWarning ? new MultiplayerScreen(this) : new MultiplayerWarningScreen(this)));
        multiplayer.active = client.isMultiplayerEnabled();
        button(x, firstRow + 2 * step, menuWidth, rowHeight, Text.translatable("menu.options"), "settings",
                () -> client.setScreen(new OptionsScreen(this, client.options)));
        button(x, firstRow + 3 * step, menuWidth, rowHeight, Text.literal("Account Switcher"), "player",
                () -> client.setScreen(new AccountSwitcherScreen(this)));
        int quitWidth = Math.min(116, menuWidth);
        addDrawableChild(new MenuButton((width - quitWidth) / 2, firstRow + 4 * step + 3, quitWidth, rowHeight - 3,
                Text.translatable("menu.quit"), "exit", true, client::scheduleStop));
        int originalWidth = Math.min(96, menuWidth);
        button(MARGIN + 5, MARGIN + 5, originalWidth, 16, Text.translatable("menu.somevisuals.original"), null,
                () -> client.setScreen(new OriginalMenu(this)));
    }


    private MenuButton button(int x, int y, int w, int h, Text label, String icon, Runnable action) {
        return addDrawableChild(new MenuButton(x, y, w, h, label, icon, false, action));
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public void renderBackground(DrawContext ctx, int mx, int my, float delta) {}

    @Override public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() == 0) {
            boolean overControl = false;
            for (var child : children()) {
                if (child.isMouseOver(click.x(), click.y())) {
                    overControl = true;
                    break;
                }
            }
            if (!overControl && AnsiNightSky.click(click.x(), click.y())) return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override public void render(DrawContext ctx, int mx, int my, float delta) {
        Render2D.setPixelScale(client.getWindow().getScaleFactor());
        Render2D.setAlpha(1f);
        AnsiNightSky.draw(ctx, width, height, mx, my, openedAt);
        Render2D.setAlpha(0.35f + 0.65f * Anim.easeOutCubic(entrance.get()));
        try {
            float center = width / 2f;
            ClientLogo.draw(ctx, center - 13, firstRow - 63, 26);
            String title = getTitle().getString();
            float titleSize = 18;
            float titleWidth = Fonts.SEMIBOLD.width(title, titleSize);
            Fonts.SEMIBOLD.drawCentered(ctx, title, center - titleWidth / 2, firstRow - 26, titleSize,
                    Theme.accent() | 0xFF000000);
            centered(ctx, Text.translatable("menu.somevisuals.subtitle").getString(), firstRow - 10, 6.8f, 0xFFE0E9F4);
            String version = "MINECRAFT JAVA EDITION  /  1.21.11";
            Fonts.REGULAR.drawCentered(ctx, version, MARGIN + 8, height - MARGIN - 8, 5.5f, 0xFFA8BDCE);
            String hint = "нажми на падающую звезду";
            Fonts.REGULAR.drawCentered(ctx, hint, width - MARGIN - 8 - Fonts.REGULAR.width(hint, 5.5f),
                    height - MARGIN - 8, 5.5f, 0xFF70849A);
            super.render(ctx, mx, my, delta);
        } finally {
            Render2D.setAlpha(1f);
        }
    }

    private void centered(DrawContext ctx, String label, float y, float size, int color) {
        Fonts.REGULAR.drawCentered(ctx, label, (width - Fonts.REGULAR.width(label, size)) / 2, y, size, color);
    }

    private static final class OriginalMenu extends TitleScreen {
        private final Screen parent;

        private OriginalMenu(Screen parent) { this.parent = parent; }
        @Override public boolean shouldCloseOnEsc() { return true; }
        @Override public void close() { client.setScreen(parent); }
    }
}
