package com.somevisuals.client.hud;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.gui.DrawContext;

public final class VanillaHudAnchor extends HudWidget {
    private final boolean boss;

    VanillaHudAnchor(boolean boss) {
        super(boss ? "vanilla_boss" : "vanilla_sidebar", boss ? "Босс-бар" : "Скорборд", boss ? .5f : 1f, boss ? 0f : .5f);
        this.boss = boss;
        w = boss ? 182 : 100;
        h = boss ? 20 : 74;
    }

    @Override public boolean isVisible() { return ModuleManager.VANILLA_HUD.isEnabled(); }
    @Override public void setVisible(boolean visible) { ModuleManager.VANILLA_HUD.setEnabled(visible); }
    @Override protected void layout(boolean editing) {}
    @Override protected void draw(DrawContext ctx, boolean editing) {}
    @Override public void setScale(float scale) {}

    public void renderAtOffset(DrawContext ctx, Runnable draw) {
        if (!isVisible()) {
            draw.run();
            return;
        }
        float dx = (fx - (boss ? .5f : 1f)) * Math.max(0, ctx.getScaledWindowWidth() - w - 2 * MARGIN);
        float dy = (fy - (boss ? 0f : .5f)) * Math.max(0, ctx.getScaledWindowHeight() - h - 2 * MARGIN);
        var matrices = ctx.getMatrices();
        matrices.pushMatrix();
        try {
            matrices.translate(Math.round(dx), Math.round(dy));
            draw.run();
        } finally {
            matrices.popMatrix();
        }
    }
}
