package com.somevisuals.client.hud.widget;

import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.hud.HudDraw;
import com.somevisuals.client.hud.HudWidget;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.font.Fonts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import com.somevisuals.client.util.Anim;
import com.somevisuals.client.render.Render2D;

public final class TotemWidget extends HudWidget {
    private static final ItemStack ICON = new ItemStack(Items.TOTEM_OF_UNDYING);
    private String label;
    private int previousCount = -1;
    private boolean offhandReady;
    private final Anim pulse = new Anim(0f, 10f);

    public TotemWidget() {
        super("totems", "Totem Bar", 0.5f, 0.72f);
    }

    @Override public boolean isVisible() { return ModuleManager.TOTEM_TRACKER.isEnabled(); }
    @Override public void setVisible(boolean visible) { ModuleManager.TOTEM_TRACKER.setEnabled(visible); }

    @Override protected void layout(boolean editing) {
        var client = MinecraftClient.getInstance();
        var player = client.player;
        int count = 0;
        offhandReady = false;
        if (player != null) {
            var inventory = player.getInventory();
            for (int i = 0; i < 36; i++) {
                ItemStack stack = inventory.getStack(i);
                if (stack.isOf(Items.TOTEM_OF_UNDYING)) count += stack.getCount();
            }
            ItemStack offhand = player.getOffHandStack();
            offhandReady = offhand.isOf(Items.TOTEM_OF_UNDYING);
            if (offhandReady) count += offhand.getCount();
        }
        if (count != previousCount) {
            if (previousCount >= 0) pulse.snap(1f).to(0f);
            previousCount = count;
        }
        label = "Тотемы: " + count;
        w = 36 + Fonts.SEMIBOLD.width(label, 6.5f);
        h = 20;
    }

    @Override protected void draw(DrawContext ctx, boolean editing) {
        HudDraw.glass(ctx, x, y, w, h, 6f);
        float size = 14 + 2 * pulse.get();
        HudDraw.item(ctx, ICON, x + 11 - size / 2, y + 10 - size / 2, size);
        Fonts.SEMIBOLD.drawCentered(ctx, label, x + 21, y + 10, 6.5f, Theme.TEXT);
        int status = offhandReady ? 0xFFA6E4B2 : previousCount == 0 ? 0xFFFF9C96 : Theme.TEXT_MUTE;
        Render2D.circle(ctx, x + w - 7, y + 10, 1.8f, status);
    }
}
