package com.somevisuals.client.gui.menu;

import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.render.font.Fonts;
import com.somevisuals.client.utility.LocalAccounts;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.cursor.StandardCursors;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

final class AccountSwitcherScreen extends Screen {
    private final Screen parent;
    private final long openedAt = System.nanoTime();
    private final List<MenuButton> rows = new ArrayList<>();
    private List<String> profiles = List.of();
    private TextFieldWidget name;
    private String input = "", status = "";
    private int first, x, y, panelWidth, panelHeight;
    private int statusY;

    AccountSwitcherScreen(Screen parent) {
        super(Text.literal("Account Switcher"));
        this.parent = parent;
    }

    @Override protected void init() {
        panelWidth = Math.min(244, width - 16);
        try {
            profiles = LocalAccounts.names();
        } catch (IOException e) {
            status = "Не удалось прочитать профили";
        }
        int count = Math.min(Math.max(1, profiles.size()), Math.clamp((height - 123) / 20, 1, 5));
        panelHeight = 113 + count * 20;
        x = Math.max(8, width - MenuBackdrop.gutter(width) - panelWidth);
        y = Math.max(4, Math.min(height - panelHeight - 4, height / 10));
        int left = x + 8, inner = panelWidth - 16;
        name = addDrawableChild(new NameField(textRenderer, left, y + 34, inner));
        name.setMaxLength(16);
        name.setText(input);
        name.setChangedListener(value -> input = value);
        rows.clear();
        for (int i = 0; i < count; i++) {
            int row = i;
            rows.add(button(left, y + 54 + i * 20, inner, Text.empty(), "player", () -> name.setText(profiles.get(first + row))));
        }
        int actions = y + 64 + count * 20;
        int half = (inner - 4) / 2;
        button(left, actions, half, Text.literal("Выбрать"), "player", this::select);
        button(left + half + 4, actions, inner - half - 4, Text.literal("Аккаунт лаунчера"), "player", () -> {
            LocalAccounts.restore();
            close();
        });
        int backWidth = Math.min(90, inner);
        button(x + (panelWidth - backWidth) / 2, actions + 23, backWidth, Text.literal("Назад"), "exit", this::close);
        statusY = actions - 7;
        updateRows();
    }

    private MenuButton button(int x, int y, int width, Text label, String icon, Runnable action) {
        return addDrawableChild(new MenuButton(x, y, width, 17, label, icon, false, action));
    }

    private void select() {
        try {
            LocalAccounts.select(input.strip());
            close();
        } catch (IllegalArgumentException e) {
            status = e.getMessage();
        } catch (IOException e) {
            status = "Не удалось сохранить профиль";
        }
    }

    private void updateRows() {
        first = Math.clamp(first, 0, Math.max(0, profiles.size() - rows.size()));
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            row.visible = first + i < profiles.size();
            if (row.visible) row.setMessage(Text.literal(profiles.get(first + i)));
        }
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (vertical == 0) return false;
        first += vertical > 0 ? -1 : 1;
        updateRows();
        return true;
    }

    @Override public void renderBackground(DrawContext ctx, int mx, int my, float delta) {}

    @Override public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() == 0 && (click.x() < x || click.x() >= x + panelWidth
                || click.y() < y || click.y() >= y + panelHeight) && AnsiNightSky.click(click.x(), click.y())) return true;
        return super.mouseClicked(click, doubled);
    }

    @Override public void render(DrawContext ctx, int mx, int my, float delta) {
        Render2D.setPixelScale(client.getWindow().getScaleFactor());
        Render2D.setAlpha(1);
        AnsiNightSky.draw(ctx, width, height, mx, my, openedAt);
        Render2D.shadow(ctx, x, y, panelWidth, panelHeight, 9, 12, 0x74000000);
        Render2D.rect(ctx, x, y, panelWidth, panelHeight, 9, 0xF00B0B0B);
        Render2D.outline(ctx, x, y, panelWidth, panelHeight, 9, .7f, 0x24FFFFFF);
        Fonts.SEMIBOLD.drawCentered(ctx, "Account Switcher", x + 8, y + 11, 8, Theme.TEXT);
        String current = client.getSession().getUsername() + (LocalAccounts.selected() == null ? " · лаунчер" : " · локальный профиль");
        Fonts.REGULAR.drawCentered(ctx, current, x + 8, y + 24, 6.3f, Theme.TEXT_DIM);
        if (profiles.isEmpty()) Fonts.REGULAR.drawCentered(ctx, "Нет сохранённых ников", x + 10, y + 62, 6, Theme.TEXT_DIM);
        if (!status.isEmpty()) Fonts.REGULAR.drawCentered(ctx, Fonts.REGULAR.trim(status, 6, panelWidth - 16),
                x + 8, statusY, 6, 0xFFFFB5AD);
        super.render(ctx, mx, my, delta);
    }

    @Override public void close() { client.setScreen(parent); }

    private static final class NameField extends TextFieldWidget {
        private static final String LABEL = "Локальный ник";
        private static final int PAD = 7;
        private static final float FONT = 7;
        private int anchor;
        private long blinkStart;

        NameField(TextRenderer renderer, int x, int y, int width) {
            super(renderer, x, y, width, 17, Text.literal(LABEL));
            setDrawsBackground(false);
        }

        @Override public void setSelectionEnd(int end) {
            super.setSelectionEnd(end);
            anchor = Math.clamp(end, 0, getText().length());
        }

        @Override public void setCursor(int cursor, boolean selecting) {
            super.setCursor(cursor, selecting);
            blinkStart = System.nanoTime();
        }

        @Override public void setFocused(boolean focused) {
            super.setFocused(focused);
            blinkStart = System.nanoTime();
        }

        @Override public void onClick(Click click, boolean doubled) {
            if (doubled && !getText().isEmpty()) {
                setCursorToEnd(false);
                setSelectionEnd(0);
            } else setCursor(indexAt(click.x()), click.hasShift());
        }

        @Override protected void onDrag(Click click, double dx, double dy) {
            setCursor(indexAt(click.x()), true);
        }

        private float widthTo(int index) {
            return Fonts.REGULAR.width(getText().substring(0, index), FONT);
        }

        private float textX() {
            return getX() + PAD - Math.max(0, widthTo(getCursor()) - Math.max(1, getWidth() - PAD * 2 - 1));
        }

        private int indexAt(double x) {
            String value = getText();
            double offset = x - textX();
            for (int i = 0; i < value.length();) {
                int next = i + Character.charCount(value.codePointAt(i));
                if (offset < (widthTo(i) + widthTo(next)) / 2) return i;
                i = next;
            }
            return value.length();
        }

        @Override public void renderWidget(DrawContext ctx, int mx, int my, float delta) {
            int x = getX(), y = getY(), width = getWidth(), height = getHeight();
            boolean focused = isFocused();
            Render2D.rect(ctx, x, y, width, height, 5, focused ? 0xFF303030 : 0xFF232323);
            Render2D.outline(ctx, x, y, width, height, 5, .7f, focused ? 0x9FFFFFFF : 0x24FFFFFF);
            if (isHovered()) ctx.setCursor(StandardCursors.IBEAM);
            if (width <= PAD * 2) return;
            ctx.enableScissor(x + PAD, y + 1, x + width - PAD, y + height - 1);
            try {
                float origin = textX(), caret = origin + widthTo(getCursor());
                if (focused && !getSelectedText().isEmpty()) {
                    float other = origin + widthTo(Math.min(anchor, getText().length()));
                    Render2D.rect(ctx, Math.min(caret, other), y + 3, Math.abs(caret - other), height - 6, 2, Theme.accent(.35f));
                }
                boolean empty = getText().isEmpty();
                Fonts.REGULAR.drawCentered(ctx, empty ? LABEL : getText(), origin, y + height / 2f, FONT,
                        empty ? 0xFFA2AEC0 : Theme.TEXT);
                if (focused && (System.nanoTime() - blinkStart) / 500_000_000L % 2 == 0)
                    Render2D.rect(ctx, caret, y + 4, .75f, height - 8, 0, Theme.accent());
            } finally {
                ctx.disableScissor();
            }
        }
    }
}
