package com.somevisuals.client.module.utility;

import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.BindSetting;
import com.somevisuals.client.module.setting.BooleanSetting;
import com.somevisuals.client.module.setting.NumberSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

public final class CameraUtilities {
    private CameraUtilities() {}

    private static boolean held(Module module, BindSetting key, MinecraftClient client) {
        return module.isEnabled() && client.player != null && client.world != null && client.currentScreen == null
                && client.mouse.isCursorLocked() && key.get() != GLFW.GLFW_KEY_UNKNOWN
                && InputUtil.isKeyPressed(client.getWindow(), key.get());
    }

    public static final class FreeLook extends Module {
        public final BindSetting key = add(new BindSetting("Клавиша обзора", GLFW.GLFW_KEY_LEFT_ALT));
        private Perspective previous;
        private Entity viewer;
        private float yaw, pitch;

        public FreeLook() { super("FreeLook", "Свободный обзор по удержанию клавиши", Category.UTILITIES); }

        public void update(MinecraftClient client) {
            if (!held(this, key, client) || client.getCameraEntity() != client.player || client.player.hasVehicle()) {
                restore(client);
                return;
            }
            if (viewer == client.player) return;
            restore(client);
            viewer = client.player;
            previous = client.options.getPerspective();
            yaw = viewer.getYaw();
            pitch = viewer.getPitch();
            client.options.setPerspective(Perspective.THIRD_PERSON_BACK);
        }

        private void restore(MinecraftClient client) {
            if (previous != null && client.options.getPerspective() == Perspective.THIRD_PERSON_BACK) {
                client.options.setPerspective(previous);
            }
            previous = null;
            viewer = null;
        }

        public boolean move(MinecraftClient client, double x, double y) {
            update(client);
            if (viewer == null) return false;
            yaw = MathHelper.wrapDegrees(yaw + (float) x * .15f);
            pitch = MathHelper.clamp(pitch + (float) y * .15f, -90, 90);
            return true;
        }

        public boolean controls(Entity entity) { return viewer != null && viewer == entity; }
        public float yaw() { return yaw; }
        public float pitch() { return pitch; }
    }

    public static final class Zoom extends Module {
        public final BindSetting key = add(new BindSetting("Клавиша зума", GLFW.GLFW_KEY_C));
        public final NumberSetting factor = add(new NumberSetting("Кратность", 3, 1.5f, 12, .25f));
        public final BooleanSetting sensitivity = add(new BooleanSetting("Снижать чувствительность", true));
        private double current = 1;
        private long previousFrame;

        public Zoom() { super("Zoom", "Плавное приближение с регулировкой колёсиком", Category.UTILITIES); }

        public void update(MinecraftClient client) {
            long now = System.nanoTime();
            double dt = previousFrame == 0 ? 0 : Math.min(.05, (now - previousFrame) / 1e9);
            previousFrame = now;
            double target = held(this, key, client) ? factor.get() : 1;
            current += (target - current) * (1 - Math.exp(-dt * 18));
            if (Math.abs(current - target) < .001) current = target;
        }

        public float fov(float original) { return (float) (original / current); }
        public double mouseScale() { return sensitivity.get() ? 1 / current : 1; }

        public boolean scroll(MinecraftClient client, double amount) {
            if (amount == 0 || !held(this, key, client)) return false;
            factor.set((float) (factor.get() * Math.pow(1.2, Math.clamp(amount, -4, 4))));
            return true;
        }
    }

    public static final class NoHurtCam extends Module {
        public final NumberSetting strength = add(new NumberSetting("Сила тряски, %", 0, 0, 100, 5));
        public NoHurtCam() { super("NoHurtCam", "Убирает или ослабляет наклон камеры при уроне", Category.UTILITIES); }
    }

    public static final class AutoSprint extends Module {
        public final BooleanSetting status = add(new BooleanSetting("Статус на HUD", false));
        public AutoSprint() { super("AutoSprint", "Автоматический спринт при движении вперёд", Category.UTILITIES); }
    }
}
