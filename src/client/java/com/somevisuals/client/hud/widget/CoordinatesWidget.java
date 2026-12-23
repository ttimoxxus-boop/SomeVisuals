package com.somevisuals.client.hud.widget;

import com.somevisuals.client.hud.HudDraw;
import com.somevisuals.client.hud.HudWidget;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.module.setting.BooleanSetting;
import com.somevisuals.client.render.font.Fonts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.World;

public class CoordinatesWidget extends HudWidget {

    private static final float SIZE = 6.2f, ROW = 10f, VALUES_X = 49;

    private final BooleanSetting direction = option("Направление", true);
    private final BooleanSetting nether = option("Незер / Верхний мир", false);

    private String coords = "";
    private String dir = "";
    private String other = "";
    private String speed = "";
    private String otherLabel = "Незер";

    public CoordinatesWidget() {
        super("coordinates", "Координаты", 0f, 1f);
    }

    @Override
    public boolean isVisible() {
        return ModuleManager.HUD.coordinates.get();
    }

    @Override
    public void setVisible(boolean v) {
        ModuleManager.HUD.coordinates.set(v);
    }

    @Override
    protected void layout(boolean editing) {
        PlayerEntity player = MinecraftClient.getInstance().player;
        if (player == null) {
            coords = "0    0    0";
            dir = "";
            other = "";
            speed = "0.00 бл/с";
        } else {
            int px = (int) Math.floor(player.getX()), py = (int) Math.floor(player.getY()), pz = (int) Math.floor(player.getZ());
            coords = px + "    " + py + "    " + pz;
            String facing = switch (player.getHorizontalFacing().asString()) {
                case "north" -> "Север";
                case "east" -> "Восток";
                case "west" -> "Запад";
                default -> "Юг";
            };
            dir = direction.get() ? facing + "   " + Math.floorMod(Math.round(player.getYaw()), 360) + "°" : "";
            boolean inNether = player.getEntityWorld().getRegistryKey() == World.NETHER;
            otherLabel = inNether ? "Верхний мир" : "Незер";
            other = nether.get() ? (inNether ? (px * 8) + "    " + (pz * 8) : Math.floorDiv(px, 8) + "    " + Math.floorDiv(pz, 8)) : "";
            speed = String.format(java.util.Locale.ROOT, "%.2f бл/с", player.getVelocity().horizontalLength() * 20);
        }
        float valueWidth = 0;
        for (String value : new String[]{coords, dir, other, speed}) valueWidth = Math.max(valueWidth, Fonts.SEMIBOLD.width(value, SIZE));
        w = Math.max(100, VALUES_X + valueWidth + HudDraw.PAD_X);
        h = 2 * HudDraw.PAD_Y + ROW * (2 + (dir.isEmpty() ? 0 : 1) + (other.isEmpty() ? 0 : 1));
    }

    @Override
    protected void draw(DrawContext ctx, boolean editing) {
        HudDraw.card(ctx, x, y, w, h, 6);
        float dy = HudDraw.PAD_Y + ROW / 2;
        row(ctx, "XYZ", coords, dy);
        if (!other.isEmpty()) row(ctx, otherLabel, other, dy += ROW);
        if (!dir.isEmpty()) row(ctx, "Направление", dir, dy += ROW);
        row(ctx, "Скорость", speed, dy + ROW);
    }

    private void row(DrawContext ctx, String label, String value, float dy) {
        Fonts.REGULAR.drawCentered(ctx, label, x + HudDraw.PAD_X, y + dy, 5.8f, HudDraw.LABEL);
        Fonts.SEMIBOLD.drawCentered(ctx, value, x + VALUES_X, y + dy, SIZE, HudDraw.TEXT);
    }
}
