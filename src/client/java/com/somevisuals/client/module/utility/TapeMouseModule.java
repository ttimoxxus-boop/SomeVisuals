package com.somevisuals.client.module.utility;

import com.somevisuals.client.mixin.MinecraftClientAccessor;
import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.ModeSetting;
import com.somevisuals.client.module.setting.NumberSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import org.lwjgl.glfw.GLFW;

import java.util.concurrent.ThreadLocalRandom;

public final class TapeMouseModule extends Module {

    private final ModeSetting button = add(new ModeSetting("Кнопка", "Левая", "Правая", "Обе"));
    private final ModeSetting activation = add(new ModeSetting("Активация", "Всегда", "При зажатии"));
    private final NumberSetting cps = add(new NumberSetting("CPS", 10f, 1f, 30f, 1f));
    private final NumberSetting jitter = add(new NumberSetting("Разброс CPS", 1.5f, 0f, 8f, 0.5f));
    private long nextClick;
    private long lastTick;

    public TapeMouseModule() {
        super("Tape Mouse", "Автокликер с настраиваемой скоростью и разбросом", Category.UTILITIES);
    }

    @Override
    protected void onDisable() {
        nextClick = 0;
        lastTick = 0;
    }

    public void tick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (!isEnabled() || player == null || client.world == null || client.interactionManager == null
                || client.currentScreen != null || !client.mouse.isCursorLocked() || !client.isWindowFocused()
                || !player.isAlive() || player.isSpectator() || player.isUsingItem()) {
            nextClick = 0;
            lastTick = 0;
            return;
        }
        boolean left = !button.is("Правая");
        boolean right = !button.is("Левая");
        if (activation.is("При зажатии")) {
            long handle = client.getWindow().getHandle();
            if (left) left = GLFW.glfwGetMouseButton(handle, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
            if (right) right = GLFW.glfwGetMouseButton(handle, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
            if (!left && !right) {
                nextClick = 0;
                lastTick = 0;
                return;
            }
        }
        long now = System.nanoTime();
        if (nextClick == 0 || now - lastTick > 500_000_000L) nextClick = now;
        lastTick = now;
        MinecraftClientAccessor accessor = (MinecraftClientAccessor) client;
        int guard = 0;
        while (now >= nextClick && guard++ < 4) {
            if (left) {
                accessor.somevisuals$setAttackCooldown(0);
                accessor.somevisuals$doAttack();
            }
            if (right) {
                accessor.somevisuals$setItemUseCooldown(0);
                accessor.somevisuals$doItemUse();
            }
            nextClick += interval();
        }
        long interval = interval();
        if (nextClick > now + interval) nextClick = now + interval;
    }

    private long interval() {
        float value = cps.get();
        float spread = jitter.get();
        if (spread > 0f) value += ThreadLocalRandom.current().nextFloat() * 2f * spread - spread;
        value = Math.max(1f, Math.min(60f, value));
        return (long) (1_000_000_000.0 / value);
    }
}
