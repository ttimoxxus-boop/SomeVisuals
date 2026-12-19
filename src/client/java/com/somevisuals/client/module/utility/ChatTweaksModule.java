package com.somevisuals.client.module.utility;

import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.BooleanSetting;

public final class ChatTweaksModule extends Module {
    public final BooleanSetting copy = add(new BooleanSetting("ПКМ: копировать строку", true));
    public final BooleanSetting history = add(new BooleanSetting("Расширенная история", true));
    public final BooleanSetting merge = add(new BooleanSetting("Объединять повторы", true));

    public ChatTweaksModule() { super("ChatTweaks", "Копирование, расширенная история и повторы чата", Category.UTILITIES); }
}
