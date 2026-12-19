package com.somevisuals.client.module;

import com.somevisuals.client.render.icon.Icon;
import com.somevisuals.client.render.icon.Icons;

public enum Category {
    VISUALS("Visuals", "render"),
    HUD("HUD", "client"),
    UTILITIES("Utilities", "misc");

    public final String title;
    private final String iconName;

    Category(String title, String iconName) {
        this.title = title;
        this.iconName = iconName;
    }

    public Icon icon() {
        return Icons.get(iconName);
    }
}
