package com.somevisuals.client.gui;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.TooltipComponent;
import net.minecraft.item.ItemStack;

import java.util.List;

public record ShulkerGrid(String title, List<ItemStack> slots) implements TooltipComponent {
    @Override public int getHeight(TextRenderer renderer) { return 74; }
    @Override public int getWidth(TextRenderer renderer) { return 168; }

    @Override public void drawItems(TextRenderer renderer, int left, int top, int width, int height, DrawContext ctx) {
        ctx.fill(left, top, left + 168, top + 74, 0xFF3B2A12);
        ctx.fill(left + 1, top + 1, left + 167, top + 73, 0xFFC09940);
        ctx.fill(left + 3, top + 3, left + 165, top + 71, 0xFFA78032);
        ctx.drawText(renderer, renderer.trimToWidth(title, 154), left + 5, top + 5, 0xFF2C1D0B, false);
        for (int i = 0; i < slots.size(); i++) {
            int x = left + 3 + i % 9 * 18, y = top + 16 + i / 9 * 18;
            ctx.fill(x, y, x + 18, y + 18, 0xFFD9B45F);
            ctx.fill(x, y, x + 17, y + 17, 0xFF574019);
            ctx.fill(x + 1, y + 1, x + 17, y + 17, 0xFF957439);
            ItemStack entry = slots.get(i);
            if (!entry.isEmpty()) {
                ctx.drawItem(entry, x + 1, y + 1);
                ctx.drawStackOverlay(renderer, entry, x + 1, y + 1);
            }
        }
    }
}
