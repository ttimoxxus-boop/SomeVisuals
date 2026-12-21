package com.somevisuals.client.module.visual;

import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.NumberSetting;
import com.somevisuals.client.module.setting.ModeSetting;
import com.somevisuals.client.module.setting.BooleanSetting;

public final class HandAnimationsModule extends Module {
    public enum Preset { Swipe, Tap, Spin, Flick, Slash, Stab, Slam, Twirl }

    public final ModeSetting mode = add(new ModeSetting("Стиль", Preset.Swipe.name(), Preset.Tap.name(),
            Preset.Spin.name(), Preset.Flick.name(), Preset.Slash.name(), Preset.Stab.name(),
            Preset.Slam.name(), Preset.Twirl.name()));
    public final NumberSetting swingDuration = add(new NumberSetting("Длительность взмаха, с", .30f, .16f, .45f, .01f));
    public final BooleanSetting onlySword = add(new BooleanSetting("Только мечи", false));
    public final BooleanSetting animate = add(new BooleanSetting("Анимация рук", true));
    public final NumberSetting depth = add(new NumberSetting("Сдвиг по глубине", 0, -0.5f, 0.5f, 0.01f));
    public final NumberSetting horizontal = add(new NumberSetting("Сдвиг по горизонтали", 0, -0.5f, 0.5f, 0.01f));
    public final NumberSetting vertical = add(new NumberSetting("Сдвиг по вертикали", 0, -0.5f, 0.5f, 0.01f));
    public final NumberSetting rotX = add(new NumberSetting("Поворот X", 0, -90, 90, 1));
    public final NumberSetting rotY = add(new NumberSetting("Поворот Y", 0, -90, 90, 1));
    public final NumberSetting rotZ = add(new NumberSetting("Поворот Z", 0, -90, 90, 1));
    public final NumberSetting scale = add(new NumberSetting("Размер", 1, .5f, 1.5f, .01f));

    public HandAnimationsModule() {
        super("Custom Hand", "Анимация взмаха и положение предмета", Category.VISUALS);
        mode.visibleIf(animate::get);
        swingDuration.visibleIf(animate::get);
    }
}
