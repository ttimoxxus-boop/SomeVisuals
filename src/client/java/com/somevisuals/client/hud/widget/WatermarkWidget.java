package com.somevisuals.client.hud.widget;

import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.hud.HudDraw;
import com.somevisuals.client.hud.HudWidget;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.module.setting.BooleanSetting;
import com.somevisuals.client.render.ClientLogo;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.render.font.Fonts;
import com.somevisuals.client.render.icon.Icon;
import com.somevisuals.client.render.icon.Icons;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.PlayerListEntry;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public class WatermarkWidget extends HudWidget {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final float H = 20f, TITLE = 7.4f, VALUE = 6.4f, UNIT = 5.6f;

    private final BooleanSetting nick = option("Ник", true);
    private final BooleanSetting fps = option("FPS", true);
    private final BooleanSetting ping = option("Пинг", true);
    private final BooleanSetting time = option("Время", true);

    private record Segment(Icon icon, String value, String unit) {
    }

    private final List<Segment> segments = new ArrayList<>();

    public WatermarkWidget() {
        super("watermark", "Watermark", 0f, 0f);
    }

    @Override
    public boolean isVisible() {
        return ModuleManager.HUD.watermark.get();
    }

    @Override
    public void setVisible(boolean visible) {
        ModuleManager.HUD.watermark.set(visible);
    }

    @Override
    protected void layout(boolean editing) {
        MinecraftClient client = MinecraftClient.getInstance();
        segments.clear();
        if (nick.get()) segments.add(new Segment(Icons.get("player"), com.somevisuals.client.utility.StreamerPrivacy.name(client.getSession().getUsername()), ""));
        if (fps.get()) segments.add(new Segment(Icons.get("activity"), String.valueOf(client.getCurrentFps()), " fps"));
        if (ping.get()) {
            int latency = ping(client);
            segments.add(new Segment(Icons.get("signal"), latency < 0 ? "—" : Integer.toString(latency), latency < 0 ? "" : " ms"));
        }
        if (time.get()) segments.add(new Segment(Icons.get("clock"), LocalTime.now().format(TIME), ""));

        float width = 6f + 13f + 5f + Fonts.SEMIBOLD.width("Some Visuals", TITLE) + 7f;
        for (Segment s : segments) {
            width += 8f + 7f + 3.5f + Fonts.SEMIBOLD.width(s.value, VALUE) + Fonts.REGULAR.width(s.unit, UNIT);
        }
        w = width;
        h = H;
    }

    private static int ping(MinecraftClient client) {
        if (client.getNetworkHandler() == null || client.player == null || client.isInSingleplayer()) return -1;
        PlayerListEntry entry = client.getNetworkHandler().getPlayerListEntry(client.player.getUuid());
        return entry == null ? -1 : entry.getLatency();
    }

    @Override
    protected void draw(DrawContext ctx, boolean editing) {
        HudDraw.glass(ctx, x, y, w, h, 7f);

        float cy = y + h / 2f;
        ClientLogo.draw(ctx, x + 6f, y + 3.5f, 13f);

        float tx = x + 24f;
        tx += Fonts.SEMIBOLD.drawGradient(ctx, "Some Visuals", tx, cy, TITLE, Theme.accent2(), Theme.accent()) + 3f;

        for (Segment s : segments) {
            tx += 4f;
            Render2D.rect(ctx, tx, y + 6f, 0.8f, h - 12f, 0.4f, 0x1EFFFFFF);
            tx += 4f;
            s.icon.drawCentered(ctx, tx + 3.5f, cy, 7f, Theme.accent());
            tx += 7f + 3.5f;
            tx += Fonts.SEMIBOLD.drawCentered(ctx, s.value, tx, cy, VALUE, Theme.TEXT);
            if (!s.unit.isEmpty()) tx += Fonts.REGULAR.drawCentered(ctx, s.unit, tx, cy, UNIT, Theme.TEXT_DIM);
        }
    }
}
