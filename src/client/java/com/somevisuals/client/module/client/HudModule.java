package com.somevisuals.client.module.client;

import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.BooleanSetting;
import com.somevisuals.client.module.setting.ModeSetting;
import com.somevisuals.client.module.setting.NumberSetting;

public class HudModule extends Module {
    public final BooleanSetting keys = add(new BooleanSetting("Keystrokes", false));
    public final BooleanSetting binds = add(new BooleanSetting("Keybinds", false));
    public final BooleanSetting potions = add(new BooleanSetting("Potions", false));
    public final ModeSetting potionStyle = add(new ModeSetting("Вид зелий", "Круглые", "Список"));
    public final BooleanSetting death = add(new BooleanSetting("Метка смерти", false));
    public final BooleanSetting inventory = add(new BooleanSetting("Inventory HUD", false));
    public final BooleanSetting cooldowns = add(new BooleanSetting("Кулдаун", false));
    public final BooleanSetting hotbarCooldowns = add(new BooleanSetting("Кулдауны на хотбаре", true));
    public final BooleanSetting media = add(new BooleanSetting("MediaPlayerWidget", false));
    public final BooleanSetting lyrics = add(new BooleanSetting("Караоке в плеере", true));

    public final BooleanSetting blur = add(new BooleanSetting("Размытие", true));
    public final NumberSetting glass = add(new NumberSetting("Плотность стекла", 0.62f, 0.45f, 0.95f, 0.05f));
    public final BooleanSetting watermark = add(new BooleanSetting("Watermark", true));
    public final BooleanSetting moduleList = add(new BooleanSetting("Список модулей", true));
    public final BooleanSetting coordinates = add(new BooleanSetting("Координаты", true));
    public final BooleanSetting armorHud = add(new BooleanSetting("Armor HUD", true));

    public HudModule() {
        super("HUD", "Элементы на экране. Открой чат, чтобы двигать", Category.HUD);
        enableByDefault();
        lyrics.visibleIf(media::get);
        add(new com.somevisuals.client.module.setting.ActionSetting("Папка субтитров .lrc",
                com.somevisuals.client.utility.MediaLyrics::openFolder)).visibleIf(media::get);
    }
}
