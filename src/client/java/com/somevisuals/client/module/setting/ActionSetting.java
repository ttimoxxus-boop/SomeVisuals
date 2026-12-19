package com.somevisuals.client.module.setting;

public final class ActionSetting extends Setting<Runnable> {
    public ActionSetting(String name, Runnable action) {
        super(name, action);
    }
}
