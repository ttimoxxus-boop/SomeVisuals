package com.somevisuals.client.module.setting;

import org.lwjgl.glfw.GLFW;

public class BindSetting extends Setting<Integer> {

    public BindSetting(String name) {
        this(name, GLFW.GLFW_KEY_UNKNOWN);
    }

    public BindSetting(String name, int key) {
        super(name, key);
    }
}
