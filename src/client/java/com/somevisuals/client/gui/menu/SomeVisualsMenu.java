package com.somevisuals.client.gui.menu;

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
    private final Anim entrance = new Anim(0f, 9f).to(1f);
    private final long openedAt = System.nanoTime();
    private int firstRow;
    private int menuWidth;

    public SomeVisualsMenu() {
        super(Text.literal("Some Visuals"));
    }

    @Override protected void init() {
        int rowHeight = Math.clamp(height / 15, 13, 30);
        int step = rowHeight + 1;
        menuWidth = Math.max(1, Math.min(270, width - MenuBackdrop.gutter(width) * 2));
        int rowsHeight = step * 3 + rowHeight;
        firstRow = Math.max(34, Math.min(Math.round(height * .385f), height - rowsHeight - 26));
        int x = MenuBackdrop.gutter(width);

        button(x, firstRow, menuWidth, rowHeight, Text.translatable("menu.singleplayer"), "player",
                () -> client.setScreen(new SelectWorldScreen(this))).editorial(rowHeight * .80f, true);
        var multiplayer = button(x, firstRow + step, menuWidth, rowHeight, Text.translatable("menu.multiplayer"), "activity",
                () -> client.setScreen(client.options.skipMultiplayerWarning ? new MultiplayerScreen(this) : new MultiplayerWarningScreen(this)));
        multiplayer.active = client.isMultiplayerEnabled();
        multiplayer.editorial(rowHeight * .66f, false);
        button(x, firstRow + 2 * step, menuWidth, rowHeight, Text.translatable("menu.options"), "settings",
                () -> client.setScreen(new OptionsScreen(this, client.options))).editorial(rowHeight * .66f, false);
        String user = com.somevisuals.client.utility.StreamerPrivacy.name(client.getSession().getUsername());
        int profileWidth = Math.min(115, width / 3);
        button(width - x - profileWidth, Math.max(6, height / 23), profileWidth, 14, Text.literal(user), "player",
                () -> client.setScreen(new AccountSwitcherScreen(this)));
        addDrawableChild(new MenuButton(x, firstRow + 3 * step + 5, menuWidth, rowHeight - 3,
                Text.translatable("menu.quit"), "exit", true, client::scheduleStop).editorial(rowHeight * .51f, false));
        int originalWidth = Math.min(96, menuWidth);
        button(x, height - 19, originalWidth, 13, Text.translatable("menu.somevisuals.original"), null,
                () -> client.setScreen(new OriginalMenu(this)));
        int aboutWidth = Math.min(76, Math.max(1, menuWidth - originalWidth - 4));
        button(width - x - aboutWidth, height - 19, aboutWidth, 13, Text.translatable("menu.somevisuals.about"), null,
                () -> client.setScreen(new AboutScreen(this)));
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
            int x = MenuBackdrop.gutter(width);
            ClientLogo.draw(ctx, x, firstRow - 30, 13);
            Fonts.SEMIBOLD.drawCentered(ctx, "Some Visuals", x + 19, firstRow - 23, 8, 0xFFE5E5E5);
            Fonts.REGULAR.drawCentered(ctx, "MINECRAFT JAVA  /  1.21.11", x, firstRow - 9, 5.7f, 0xFFA3A3A3);
            super.render(ctx, mx, my, delta);
        } finally {
            Render2D.setAlpha(1f);
        }
    }

    private static final class OriginalMenu extends TitleScreen {
        private final Screen parent;

        private OriginalMenu(Screen parent) { this.parent = parent; }
        @Override public boolean shouldCloseOnEsc() { return true; }
        @Override public void close() { client.setScreen(parent); }
    }
}
