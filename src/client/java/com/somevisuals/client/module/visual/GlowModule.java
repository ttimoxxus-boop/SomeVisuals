package com.somevisuals.client.module.visual;

import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.ColorSetting;
import com.somevisuals.client.module.setting.NumberSetting;
import com.somevisuals.client.module.setting.ModeSetting;
import com.somevisuals.client.module.setting.BooleanSetting;

public final class GlowModule extends Module {
    public final ColorSetting start = add(new ColorSetting("Начало градиента", 0xFF59A6FF));
    public final ColorSetting end = add(new ColorSetting("Конец градиента", 0xFFAB7BFF));
    public final NumberSetting duration = add(new NumberSetting("Длительность (с)", 0.75f, 0.2f, 3f, 0.05f));
    public final NumberSetting range = add(new NumberSetting("Дальность", 32, 4, 64, 1));

    public final NumberSetting radius = new NumberSetting("Радиус", 1.4f, 0.4f, 4, 0.05f);
    public final NumberSetting thickness = new NumberSetting("Толщина", 0.1f, 0.02f, 0.3f, 0.01f);
    public final NumberSetting width = new NumberSetting("Ширина шлейфа, %", 100, 25, 200, 5);
    public final NumberSetting glow = new NumberSetting("Сила свечения", 100, 0, 200, 5);
    public final ModeSetting style = new ModeSetting("Стиль", "Кольцо", "Иней", "Двойная волна", "Руны", "Соты", "Созвездие");
    public final NumberSetting spin = new NumberSetting("Вращение", 1, 0, 3, .1f);
    public final BooleanSetting accents = new BooleanSetting("Световые акценты", true);
    public final ModeSetting trailStyle = new ModeSetting("Стиль шлейфа", "Лента", "Сплошная линия", "Двойная волна", "Искры", "Лавандовая лента", "Комета");
    public final BooleanSetting firstPerson = new BooleanSetting("Показ от первого лица", true);
    public GlowModule(String name, String description) {
        super(name, description, Category.VISUALS);
        if (name.equals("Jump Circles")) {
            add(style, radius, thickness, spin, accents);
            spin.visibleIf(() -> style.is("Соты") || style.is("Созвездие"));
            accents.visibleIf(() -> style.is("Соты") || style.is("Созвездие"));
        }
        else add(width);
        if (name.equals("Trails")) {
            add(trailStyle, glow, firstPerson);
            glow.visibleIf(() -> trailStyle.is("Сплошная линия"));
            end.visibleIf(() -> !trailStyle.is("Сплошная линия"));
        }
    }
}
