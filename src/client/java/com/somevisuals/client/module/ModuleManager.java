package com.somevisuals.client.module;

import com.somevisuals.client.module.client.ClickGuiModule;
import com.somevisuals.client.module.client.HudModule;
import com.somevisuals.client.module.client.ThemeModule;
import com.somevisuals.client.module.client.NotificationsModule;
import com.somevisuals.client.module.visual.CrosshairModule;
import com.somevisuals.client.module.visual.GlowModule;
import com.somevisuals.client.module.visual.HandAnimationsModule;
import com.somevisuals.client.module.visual.Visuals;
import com.somevisuals.client.module.visual.HitSoundModule;
import com.somevisuals.client.module.visual.KillSoundModule;
import com.somevisuals.client.module.visual.ParticleEffectModule;
import com.somevisuals.client.module.visual.TotemSoundModule;
import com.somevisuals.client.module.setting.ColorSetting;
import com.somevisuals.client.module.setting.BooleanSetting;
import com.somevisuals.client.module.setting.NumberSetting;
import com.somevisuals.client.module.utility.ItemPickupLoggerModule;
import com.somevisuals.client.module.utility.TotemTrackerModule;
import com.somevisuals.client.module.utility.CameraUtilities;
import com.somevisuals.client.module.utility.FastExpModule;
import com.somevisuals.client.module.utility.TapeMouseModule;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ModuleManager {

    private static final List<Module> MODULES = new ArrayList<>();
    public static final ThemeModule COLORS = new ThemeModule();

    public static final ClickGuiModule CLICK_GUI = register(new ClickGuiModule());
    public static final HudModule HUD = register(new HudModule());
    public static final com.somevisuals.client.module.setting.ModeSetting TARGET_HUD_STYLE = new com.somevisuals.client.module.setting.ModeSetting("Стиль", "Подробный", "Компактный");
    public static final Module TARGET_HUD = register(new Module("Target HUD", "Здоровье и действия последней атакованной цели", Category.HUD) {{ add(TARGET_HUD_STYLE); }});
    public static final NotificationsModule NOTIFICATIONS = register(new NotificationsModule());
    public static final Visuals.Aspect ASPECT = register(new Visuals.Aspect());
    public static final Visuals.MotionBlur MOTION_BLUR = register(new Visuals.MotionBlur());
    public static final Visuals.CustomWorld CUSTOM_WORLD = register(new Visuals.CustomWorld());
    public static final Visuals.Hat HAT = register(new Visuals.Hat());
    public static final CrosshairModule CROSSHAIR = register(new CrosshairModule());
    public static final HandAnimationsModule HAND_ANIMATIONS = register(new HandAnimationsModule());
    public static final Visuals.Bright BRIGHT = register(new Visuals.Bright());
    public static final Visuals.Hit HIT = register(new Visuals.Hit());
    public static final HitSoundModule HIT_SOUND = register(new HitSoundModule());
    public static final Visuals.Boxes BOXES = register(new Visuals.Boxes());
    public static final GlowModule JUMP_CIRCLES = register(new GlowModule("Jump Circles", "Расходящиеся кольца при прыжке"));
    public static final Visuals.Particles PARTICLES = register(new Visuals.Particles());
    public static final Visuals.Tweaks TWEAKS = register(new Visuals.Tweaks());
    public static final Visuals.Scope SCOPE = register(new Visuals.Scope());
    public static final GlowModule TRACERS = register(new GlowModule("Tracer Lines", "След собственных стрел и жемчуга"));
    public static final Visuals.ProjectilePreview PROJECTILE_PREVIEW = register(new Visuals.ProjectilePreview());
    public static final Visuals.Items ITEMS = register(new Visuals.Items());
    public static final Visuals.DamagePopups DAMAGE_POPUPS = register(new Visuals.DamagePopups());
    public static final Visuals.EnemyPearlPrediction ENEMY_PEARL = register(new Visuals.EnemyPearlPrediction());
    public static final Visuals.ExplosionRadius EXPLOSION_RADIUS = register(new Visuals.ExplosionRadius());
    public static final Visuals.BlockHighlight BLOCK_HIGHLIGHT = register(new Visuals.BlockHighlight());
    public static final Visuals.Chams HAND_CHAMS = register(new Visuals.Chams("Hand Chams", "Заливка или шейдер рук и предметов от первого лица"));
    public static final Visuals.Chams SKIN_CHAMS = register(new Visuals.Chams("Skin Chams", "Заливка своего скина от третьего лица"));
    public static final Visuals.TargetEsp TARGET_ESP = register(new Visuals.TargetEsp());
    public static final Visuals.LowHealth LOW_HEALTH = register(new Visuals.LowHealth());
    public static final ParticleEffectModule KILL_EFFECT = register(new ParticleEffectModule("Kill Effect", "Локальный эффект смерти игрока или моба",
            "Lightning", "Frost", "Soul", "Vortex", "Shatter"));
    public static final ParticleEffectModule TOTEM_EFFECT = register(new ParticleEffectModule("Totem Effect", "Заменяет частицы и всплывающий предмет", "Искры", "Души", "Портал", "Чары", "Звёзды"));
    public static final TotemSoundModule TOTEM_SOUND = register(new TotemSoundModule());
    public static final KillSoundModule KILL_SOUND = register(new KillSoundModule());
    public static final GlowModule TRAILS = register(new GlowModule("Trails", "Светящийся шлейф за своим персонажем"));
    public static final ColorSetting ARMOR_START = new ColorSetting("Начало градиента", 0xFF8C9EFF);
    public static final ColorSetting ARMOR_END = new ColorSetting("Конец градиента", 0xFFB69CFF);
    public static final NumberSetting ARMOR_SPEED = new NumberSetting("Скорость перелива", 1, 0, 3, .1f);
    public static final BooleanSetting ARMOR_DURABILITY = new BooleanSetting("Градиент прочности", true);
    public static final Module ARMOR_COLOR = register(new Module("Armor Color", "Анимированный градиент на броне", Category.VISUALS) {{
        add(ARMOR_START, ARMOR_END, ARMOR_SPEED, ARMOR_DURABILITY);
    }});
    public static final Module SHIFT_TAB = register(new Module("Shift Tab", "При Shift+Tab сортирует игроков по задержке", Category.UTILITIES) {});
    public static final Module STREAMER = register(new Module("Streamer Mode", "Скрывает имена в чате, Tab и HUD и заменяет скины", Category.UTILITIES) {});
    public static final ItemPickupLoggerModule ITEM_PICKUP_LOGGER = register(new ItemPickupLoggerModule());
    public static final TotemTrackerModule TOTEM_TRACKER = register(new TotemTrackerModule());
    public static final CameraUtilities.FreeLook FREE_LOOK = register(new CameraUtilities.FreeLook());
    public static final CameraUtilities.Zoom ZOOM = register(new CameraUtilities.Zoom());
    public static final CameraUtilities.NoHurtCam NO_HURT_CAM = register(new CameraUtilities.NoHurtCam());
    public static final CameraUtilities.AutoSprint AUTO_SPRINT = register(new CameraUtilities.AutoSprint());
    public static final FastExpModule FAST_EXP = register(new FastExpModule());
    public static final TapeMouseModule TAPE_MOUSE = register(new TapeMouseModule());
    public static final com.somevisuals.client.module.utility.ChatTweaksModule CHAT_TWEAKS = register(new com.somevisuals.client.module.utility.ChatTweaksModule());
    public static final com.somevisuals.client.module.utility.PlayerTracerModule PLAYER_TRACER = register(new com.somevisuals.client.module.utility.PlayerTracerModule());
    public static final Module CHAT_HELPER = register(new Module("Chat Helper", "Исправляет раскладку в имени команды", Category.UTILITIES) {});
    public static final BooleanSetting GUARD_CLEAR = new BooleanSetting("/clear", true);
    public static final BooleanSetting GUARD_SUICIDE = new BooleanSetting("/suicide", true);
    public static final Module COMMAND_SAFE = register(new Module("Command Safe", "Подтверждение команд /clear и /suicide повтором", Category.UTILITIES) {{
        add(GUARD_CLEAR, GUARD_SUICIDE);
    }});
    public static final Module SHULKER_PREVIEW = register(new Module("Shulker Preview", "Список содержимого шалкера во всплывающей подсказке", Category.UTILITIES) {});
    public static final NumberSetting ITEM_SPIN = new NumberSetting("Вращение в воздухе", 17, 0, 40, 1);
    public static final NumberSetting ITEM_LIFT = new NumberSetting("Высота над землёй", .02f, 0, .2f, .01f);
    public static final Module ITEM_PHYSICS = register(new Module("Item Physics", "Положение выброшенных предметов", Category.VISUALS) {{ add(ITEM_SPIN, ITEM_LIFT); }});
    public static final Module ARROW_NAMETAG = register(new Module("Arrow Nametag", "Название видимой стрелы в блоке", Category.VISUALS) {});
    public static final Module TNT_TIMER = register(new Module("TNT Timer", "Таймер над видимым динамитом", Category.VISUALS) {});
    public static final Module HIT_RANGE = register(new Module("Hit Range", "Круг стандартной досягаемости атаки", Category.VISUALS) {});
    public static final NumberSetting TAB_ROWS = new NumberSetting("Строк в колонке", 20, 8, 30, 1);
    public static final ColorSetting TAB_BACKGROUND = new ColorSetting("Фон строки", 0x30AECFFF);
    public static final Module TAB_CUSTOMIZER = register(new Module("Tab Customizer", "Колонки, фон и числовая задержка", Category.UTILITIES) {{
        add(TAB_ROWS, TAB_BACKGROUND);
    }});
    public static final BooleanSetting COMBO_PLAYERS = new BooleanSetting("Только игроки", false);
    public static final Module HIT_COUNTER = register(new Module("Hit Counter", "Серия ударов с таймером сброса", Category.HUD) {
        { add(COMBO_PLAYERS); }
        @Override protected void onDisable() { com.somevisuals.client.hud.HudManager.HIT_COUNTER.reset(); }
    });
    public static final Module MACE_HELPER = register(new Module("Mace Helper", "Кулдаун и подсказка падения с булавой", Category.HUD) {});
    public static final Visuals.Atmosphere ATMOSPHERE = register(new Visuals.Atmosphere());
    public static final Module INVENTORY_MANAGER = register(new Module("Inventory Manager", "Сравнивает раскладку с сохранённой", Category.UTILITIES) {{
        add(new com.somevisuals.client.module.setting.ActionSetting("Запомнить текущий инвентарь", com.somevisuals.client.utility.InventoryLayout::capture));
    }});
    public static final Module VANILLA_HUD = register(new Module("Vanilla HUD", "Перетаскивание босс-бара и скорборда в чате", Category.HUD) {});
    public static final com.somevisuals.client.module.setting.ModeSetting ITEM_SWAP_MODE = new com.somevisuals.client.module.setting.ModeSetting(
            "Режим", "Сфера ↔ Талик", "Два талика", "Две сферы");
    public static final Module ITEM_SWAP = register(new Module("Item Swap", "Переставляет сферы и талики в хотбаре по бинду", Category.UTILITIES) {
        { add(ITEM_SWAP_MODE); }
        @Override public void onBind() { com.somevisuals.client.utility.ItemSwap.swap(false); }
    });
    public static final Module ELYTRA_SWAP = register(new Module("Elytra Swap", "Переставляет элитру и нагрудник в хотбаре по бинду", Category.UTILITIES) {
        @Override public void onBind() { com.somevisuals.client.utility.ItemSwap.swap(true); }
    });
    public static final NumberSetting FAKE_HP = new NumberSetting("Здоровье манекена", 20, 1, 20, 1);
    public static final NumberSetting FAKE_DAMAGE = new NumberSetting("Урон тестового удара", 4, 1, 20, 1);
    public static final Module FAKE_PLAYER = register(new Module("Fake Player", "Локальный манекен для проверки эффектов", Category.UTILITIES) {
        { add(FAKE_HP, FAKE_DAMAGE, new com.somevisuals.client.module.setting.ActionSetting("Создать заново", com.somevisuals.client.render.FakePlayer::capture)); }
        @Override protected void onEnable() { com.somevisuals.client.render.FakePlayer.capture(); }
        @Override protected void onDisable() { com.somevisuals.client.render.FakePlayer.clear(); }
    });
    public static final Module OPTIMIZATION = register(new Module("Optimization", "Пропускает лишнюю подготовку визуальных эффектов вне кадра", Category.UTILITIES) {});

    private ModuleManager() {
    }

    public static void init() {
    }

    public static <T extends Module> T register(T module) {
        MODULES.add(module);
        return module;
    }

    public static List<Module> all() {
        return Collections.unmodifiableList(MODULES);
    }

    public static List<Module> byCategory(Category category) {
        return MODULES.stream().filter(m -> m.getCategory() == category).toList();
    }
}
