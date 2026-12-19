package com.somevisuals.client.utility;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.somevisuals.client.Config;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.Slot;

import java.util.Arrays;

public final class InventoryLayout {
    private static String[] items = new String[0];

    private InventoryLayout() {}

    public static boolean hasLayout() { return items.length == 36; }

    public static void capture() {
        var player = MinecraftClient.getInstance().player;
        if (player == null) return;
        items = new String[36];
        for (int i = 0; i < items.length; i++) {
            var stack = player.getInventory().getStack(i);
            items[i] = stack.isEmpty() ? "" : Registries.ITEM.getId(stack.getItem()).toString();
        }
        Config.changed();
        player.sendMessage(net.minecraft.text.Text.literal("Раскладка инвентаря сохранена"), true);
    }

    public static void highlight(DrawContext ctx, Slot slot) {
        var player = MinecraftClient.getInstance().player;
        int index = slot.getIndex();
        if (player == null || slot.inventory != player.getInventory() || index < 0 || index >= items.length) return;
        String expected = items[index];
        var actual = slot.getStack();
        if (expected.isEmpty()) {
            if (!actual.isEmpty()) ctx.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0x55F6CA40);
            return;
        }
        if (!actual.isEmpty() && expected.equals(Registries.ITEM.getId(actual.getItem()).toString())) return;
        boolean available = false;
        for (int i = 0; i < items.length; i++) {
            var stack = player.getInventory().getStack(i);
            if (!stack.isEmpty() && expected.equals(Registries.ITEM.getId(stack.getItem()).toString()) && !expected.equals(items[i])) {
                available = true;
                break;
            }
        }
        ctx.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, available ? 0x66F6CA40 : 0x66FA4E54);
    }

    public static JsonArray save() {
        var json = new JsonArray();
        Arrays.stream(items).forEach(json::add);
        return json;
    }

    public static void load(JsonElement json) {
        if (!(json instanceof JsonArray array) || array.size() != 36) {
            items = new String[0];
            return;
        }
        String[] saved = new String[36];
        for (int i = 0; i < saved.length; i++) {
            var value = array.get(i);
            saved[i] = value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : "";
        }
        items = saved;
    }
}
