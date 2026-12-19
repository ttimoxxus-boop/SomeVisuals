package com.somevisuals.client.module.client;

import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.ColorSetting;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

public final class ThemeModule extends Module {
    private static final SoundEvent SWITCH = SoundEvent.of(Identifier.of("somevisuals", "ui.switch"));
    public final ColorSetting primary = add(new ColorSetting("Основной цвет", 0xFF8C9EFF));
    public final ColorSetting secondary = add(new ColorSetting("Второй цвет", 0xFFB69CFF));
    public final com.somevisuals.client.module.setting.BooleanSetting sounds = add(new com.somevisuals.client.module.setting.BooleanSetting("Звуки интерфейса", true));
    public final com.somevisuals.client.module.setting.NumberSetting soundVolume = add(new com.somevisuals.client.module.setting.NumberSetting("Громкость интерфейса", .35f, 0, 1, .05f));
    public final com.somevisuals.client.module.setting.ModeSetting logoStyle = add(new com.somevisuals.client.module.setting.ModeSetting("Логотип", "Оригинал", "Чёрно-белый", "Цвета темы", "Свои цвета"));
    public final ColorSetting logoDark = add(new ColorSetting("Логотип: тени", 0xFF26314B));
    public final ColorSetting logoLight = add(new ColorSetting("Логотип: свет", 0xFFC9DCFF));
    public final ColorSetting interfaceColor = add(new ColorSetting("Оттенок интерфейса", 0x00101722));

    public ThemeModule() {
        super("Цветовая тема", "Градиент интерфейса и HUD", Category.HUD);
        setToggleable(false);
        soundVolume.visibleIf(sounds::get);
        logoDark.visibleIf(() -> logoStyle.is("Свои цвета"));
        logoLight.visibleIf(() -> logoStyle.is("Свои цвета"));
        add(new com.somevisuals.client.module.setting.ActionSetting("Применить тему ко всем визуалам", this::applyToVisuals));
    }

    public void click(float pitch) {
        if (!sounds.get() || soundVolume.get() <= 0) return;
        net.minecraft.client.MinecraftClient.getInstance().getSoundManager().play(
                net.minecraft.client.sound.PositionedSoundInstance.ui(SWITCH, pitch, soundVolume.get()));
    }


    private void applyToVisuals() {
        for (var module : com.somevisuals.client.module.ModuleManager.byCategory(Category.VISUALS)) {
            int index = 0;
            for (var setting : module.getSettings()) if (setting instanceof ColorSetting color) {
                int rgb = (index++ % 2 == 0 ? primary : secondary).get() & 0xFFFFFF;
                color.set((color.get() & 0xFF000000) | rgb);
            }
        }
    }
}
