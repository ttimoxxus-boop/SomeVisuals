package com.somevisuals.client.module.utility;

import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.BindSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public final class PlayerTracerModule extends Module {
    private final BindSetting nearKey = add(new BindSetting("Клавиша команды /near"));
    private boolean held;

    public PlayerTracerModule() {
        super("Player Tracer", "Отправляет команду /near по клавише", Category.UTILITIES);
    }

    public void tick(MinecraftClient client) {
        int key = nearKey.get();
        boolean pressed = key != GLFW.GLFW_KEY_UNKNOWN && InputUtil.isKeyPressed(client.getWindow(), key);
        boolean justPressed = pressed && !held;
        held = pressed;
        if (!isEnabled() || !justPressed || client.player == null || client.currentScreen != null) return;
        var network = client.getNetworkHandler();
        if (network != null) network.sendChatCommand("near");
    }
}
