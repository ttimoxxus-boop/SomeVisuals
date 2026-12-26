package com.somevisuals.client.gui.menu;

import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.gui.Widgets;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.render.font.Fonts;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.cursor.StandardCursors;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class AboutScreen extends Screen {
    private static final float BODY = 6.2f;
    private static final float LINE = 10f;
    private static final String DISCORD = "https://discord.gg/kHhfREbtrF";
    private static final String SITE = "https://some-visuals.netlify.app";

    private final Screen parent;
    private final long openedAt = System.nanoTime();
    private final List<String> body = new ArrayList<>();
    private final List<String> credits = new ArrayList<>();
    private int x, y, panelWidth, panelHeight, dividerY;
    private String discordLabel = "Discord: discord.gg/kHhfREbtrF";
    private float discordX, discordY, discordWidth, discordHeight = 12f;
    private String siteLabel = "Сайт: some-visuals.netlify.app";
    private float siteX, siteY, siteWidth, siteHeight = 12f;

    AboutScreen(Screen parent) {
        super(Text.translatable("menu.somevisuals.about.title"));
        this.parent = parent;
    }

    private static String version() {
        return FabricLoader.getInstance().getModContainer("somevisuals")
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString())
                .orElse("0.0.1");
    }

    @Override protected void init() {
        panelWidth = Math.max(120, Math.min(236, width - 16));
        float textWidth = panelWidth - 22;
        body.clear();
        credits.clear();
        for (String key : new String[]{
                "menu.somevisuals.about.creator",
                "menu.somevisuals.about.beta",
                "menu.somevisuals.about.thanks"}) {
            body.addAll(Fonts.REGULAR.wrap(Text.translatable(key).getString(), BODY, textWidth));
        }
        credits.addAll(Fonts.REGULAR.wrap(Text.translatable("menu.somevisuals.about.ai").getString(), BODY, textWidth));
        panelHeight = Math.round(42 + (body.size() + credits.size()) * LINE + 10 + 71);
        x = (width - panelWidth) / 2;
        y = Math.max(6, (height - panelHeight) / 2);
        dividerY = Math.round(y + 42 + body.size() * LINE + 5);
        discordLabel = Text.translatable("menu.somevisuals.about.discord", "discord.gg/kHhfREbtrF").getString();
        discordWidth = Fonts.SEMIBOLD.width(discordLabel, BODY) + 10f;
        discordX = x + (panelWidth - discordWidth) / 2f;
        discordY = y + panelHeight - 44;
        siteLabel = Text.translatable("menu.somevisuals.about.site", "some-visuals.netlify.app").getString();
        siteWidth = Fonts.SEMIBOLD.width(siteLabel, BODY) + 10f;
        siteX = x + (panelWidth - siteWidth) / 2f;
        siteY = discordY - 16;
        int backWidth = Math.min(88, panelWidth - 20);
        addDrawableChild(new MenuButton(x + (panelWidth - backWidth) / 2, y + panelHeight - 26, backWidth, 17,
                Text.translatable("menu.somevisuals.about.back"), "exit", false, this::close));
    }

    private void openLink(String url) {
        try {
            Util.getOperatingSystem().open(url);
        } catch (Exception ignored) {
        }
    }

    @Override public boolean shouldCloseOnEsc() { return true; }

    @Override public void renderBackground(DrawContext ctx, int mx, int my, float delta) {}

    @Override public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() == 0 && Widgets.inside((float) click.x(), (float) click.y(),
                siteX, siteY, siteWidth, siteHeight)) {
            openLink(SITE);
            return true;
        }
        if (click.button() == 0 && Widgets.inside((float) click.x(), (float) click.y(),
                discordX, discordY, discordWidth, discordHeight)) {
            openLink(DISCORD);
            return true;
        }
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
        float cx = x + panelWidth / 2f;
        centered(ctx, Text.translatable("menu.somevisuals.about.title").getString().toUpperCase(Locale.ROOT),
                cx, y + 14, 8, Theme.TEXT, true);
        centered(ctx, "Some Visuals  ·  " + Text.translatable("menu.somevisuals.about.version", version()).getString(),
                cx, y + 27, BODY, Theme.TEXT_DIM, false);
        float lineY = y + 42;
        for (String line : body) {
            centered(ctx, line, cx, lineY, BODY, Theme.TEXT, false);
            lineY += LINE;
        }
        Render2D.rect(ctx, cx - 26, dividerY, 52, .7f, 0, 0x24FFFFFF);
        lineY = dividerY + 11;
        for (String line : credits) {
            centered(ctx, line, cx, lineY, BODY, Theme.TEXT_DIM, false);
            lineY += LINE;
        }
        boolean siteHover = Widgets.inside(mx, my, siteX, siteY, siteWidth, siteHeight);
        boolean linkHover = Widgets.inside(mx, my, discordX, discordY, discordWidth, discordHeight);
        if (siteHover || linkHover) ctx.setCursor(StandardCursors.POINTING_HAND);
        drawLink(ctx, cx, siteX, siteY, siteWidth, siteHeight, siteLabel, siteHover);
        drawLink(ctx, cx, discordX, discordY, discordWidth, discordHeight, discordLabel, linkHover);
        super.render(ctx, mx, my, delta);
    }

    private void drawLink(DrawContext ctx, float cx, float linkX, float linkY, float linkWidth, float linkHeight,
                          String label, boolean hover) {
        if (hover) Render2D.rect(ctx, linkX, linkY, linkWidth, linkHeight, 5, 0x1AFFFFFF);
        float linkTextWidth = Fonts.SEMIBOLD.width(label, BODY);
        float linkTextX = cx - linkTextWidth / 2f;
        Fonts.SEMIBOLD.drawCentered(ctx, label, linkTextX, linkY + linkHeight / 2f, BODY,
                hover ? 0xFFFFFFFF : 0xFFB3BECC);
        Render2D.rect(ctx, linkTextX, linkY + linkHeight - 2.5f, linkTextWidth, .6f, 0,
                hover ? 0xA0FFFFFF : 0x40FFFFFF);
    }

    private void centered(DrawContext ctx, String text, float cx, float cy, float size, int color, boolean bold) {
        var font = bold ? Fonts.SEMIBOLD : Fonts.REGULAR;
        font.drawCentered(ctx, text, cx - font.width(text, size) / 2f, cy, size, color);
    }

    @Override public void close() { client.setScreen(parent); }
}
