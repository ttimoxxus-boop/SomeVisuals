package com.somevisuals.client.module.utility;

import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.ModeSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

public final class ItemPickupLoggerModule extends Module {
    private final ModeSetting output = add(new ModeSetting("Показывать", "Чат", "Над хотбаром"));

    public ItemPickupLoggerModule() {
        super("Item Pickup Logger", "Сообщает о подборе предметов с земли", Category.UTILITIES);
    }

    public void pickup(MinecraftClient client, ItemStack stack, int count) {
        if (client.player == null || stack.isEmpty()) return;
        client.player.sendMessage(Text.literal("+" + count + " ").append(stack.getName()), output.is("Над хотбаром"));
    }
}
