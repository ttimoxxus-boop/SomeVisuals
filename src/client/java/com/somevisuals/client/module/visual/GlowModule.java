package com.somevisuals.client.module.visual;

import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.ColorSetting;
import com.somevisuals.client.module.setting.NumberSetting;
import com.somevisuals.client.module.setting.ModeSetting;

public final class GlowModule extends Module {
    public final ColorSetting start = add(new ColorSetting("Начало градиента", 0xFF59A6FF));
    public final ColorSetting end = add(new ColorSetting("Конец градиента", 0xFFAB7BFF));
    public final NumberSetting duration = add(new NumberSetting("Длительность (с)", 0.75f, 0.2f, 3f, 0.05f));
    public final NumberSetting range = add(new NumberSetting("Дальность", 32, 4, 64, 1));

    public final NumberSetting radius = new NumberSetting("Радиус", 1.4f, 0.4f, 4, 0.05f);
    public final NumberSetting thickness = new NumberSetting("Толщина", 0.1f, 0.02f, 0.3f, 0.01f);
    public final NumberSetting width = new NumberSetting("Ширина шлейфа, %", 100, 25, 200, 5);
    public final ModeSetting style = new ModeSetting("Стиль", "Кольцо", "Иней", "Двойная волна", "Руны");
    public final ModeSetting trailStyle = new ModeSetting("Стиль шлейфа", "Лента", "Сплошная линия", "Двойная волна", "Искры", "Призма");
    public GlowModule(String name, String description) {
        super(name, description, Category.VISUALS);
        if (name.equals("Jump Circles")) add(style, radius, thickness);
        else add(width);
        if (name.equals("Trails")) {
            add(trailStyle);
            end.visibleIf(() -> !trailStyle.is("Сплошная линия"));
        }
    }
}
