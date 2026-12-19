package com.somevisuals.client.module.visual;

import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.BooleanSetting;
import com.somevisuals.client.module.setting.ColorSetting;
import com.somevisuals.client.module.setting.ModeSetting;
import com.somevisuals.client.module.setting.NumberSetting;

public final class ParticleEffectModule extends Module {
    public final ModeSetting style;
    public final ColorSetting color = add(new ColorSetting("Цвет и прозрачность", 0xD06DBDFF));
    public final NumberSetting duration = add(new NumberSetting("Длительность (с)", 0.8f, 0.25f, 2f, 0.05f));
    public final NumberSetting size = add(new NumberSetting("Размер", 0.85f, 0.3f, 1.8f, 0.05f));
    public final BooleanSetting compact = new BooleanSetting("Компактная анимация на HUD", true);
    public final BooleanSetting hideDeathModel = new BooleanSetting("Hide Death Model", true);
    public final BooleanSetting sound = new BooleanSetting("Звук эффекта", true);
    public final NumberSetting soundVolume = new NumberSetting("Громкость эффекта", .4f, 0, 1, .05f);

    public ParticleEffectModule(String name, String description, String... styles) {
        super(name, description, Category.VISUALS);
        style = add(new ModeSetting("Стиль", styles));
        if (name.equals("Totem Effect")) add(compact);
        else {
            add(hideDeathModel, sound, soundVolume);
            soundVolume.visibleIf(sound::get);
            duration.visibleIf(() -> !style.is("Soul"));
            color.visibleIf(() -> style.is("Soul") || style.is("Frost"));
        }
    }

}
