package com.somevisuals.client.module.visual;

import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.*;

public final class Visuals {
    private Visuals() {}

    public static class Effect extends Module {
        public Effect(String title, String description) {
            super(title, description, Category.VISUALS);
        }
        public boolean active() { return isEnabled(); }
        protected NumberSetting slider(String label, float value, float min, float max, float step) {
            return add(new NumberSetting(label, value, min, max, step));
        }
        protected BooleanSetting flag(String label, boolean value) { return add(new BooleanSetting(label, value)); }
        protected ColorSetting color(int value) { return add(new ColorSetting("Цвет и прозрачность", value)); }
    }

    public static final class Aspect extends Effect {
        public final ModeSetting mode = add(new ModeSetting("Формат", "4:3", "16:10", "16:9", "Свой", "Как в окне"));
        private final NumberSetting custom = slider("Соотношение", 1.5f, 1, 2.5f, 0.01f);
        public Aspect() {
            super("Aspect Ratio", "Пропорции мира без растяжения HUD");
            custom.visibleIf(() -> mode.is("Свой"));
        }
        public float ratio(float nativeRatio) {
            return switch (mode.get()) {
                case "4:3" -> 4f / 3;
                case "16:10" -> 1.6f;
                case "16:9" -> 16f / 9;
                case "Как в окне" -> nativeRatio;
                default -> custom.get();
            };
        }
    }

    public static final class Hat extends Effect {
        public final ColorSetting tint = color(0xAD8976FF);
        public final NumberSetting radius = slider("Радиус", 0.55f, 0.25f, 1, 0.05f);
        public final NumberSetting height = slider("Высота", 0.28f, 0.05f, 0.8f, 0.01f);
        public final BooleanSetting rainbow = flag("Радуга", false);
        public Hat() { super("China Hat", "Шляпа от третьего лица"); }
    }

    public static final class MotionBlur extends Effect {
        public final NumberSetting strength = slider("Strength", .65f, .1f, 2f, .05f);
        public final NumberSetting samples = slider("Samples", 8, 6, 10, 1);
        public final NumberSetting maxBlur = slider("Max Blur", 2.5f, .25f, 6, .25f);
        public final NumberSetting smoothness = slider("Smoothness", .55f, .1f, 1f, .05f);
        public final BooleanSetting disableInGui = flag("Disable in GUI", true);
        public MotionBlur() { super("Motion Blur", "Направленное размытие при повороте мышью"); }
    }

    public static final class CustomWorld extends Effect {
        public final ColorSetting sky = add(new ColorSetting("Оттенок неба", 0x7095ABFF));
        public final ColorSetting fog = add(new ColorSetting("Оттенок тумана", 0x609BABD7));
        public final ModeSetting skyStyle = add(new ModeSetting("Небо", "Шейдерное", "Обычное"));
        public final ModeSetting time = add(new ModeSetting("Время", "Сервер", "Рассвет", "День", "Закат", "Ночь"));
        public final ModeSetting weather = add(new ModeSetting("Погода", "Сервер", "Ясно", "Дождь", "Гроза"));
        public final BooleanSetting removeFog = flag("Убрать туман", true);
        public final BooleanSetting removeSun = flag("Убрать солнце", true);
        public final BooleanSetting overrideLight = flag("Своя яркость", true);
        public final NumberSetting light = slider("Яркость в пределах игры", .5f, 0, 1, .05f);

        public CustomWorld() {
            super("World Customizer", "Локальные время, небо, туман и яркость");
            light.visibleIf(overrideLight::get);
        }
    }

    public static final class Bright extends Effect {
        public final NumberSetting amount = slider("Яркость, %", 100, 0, 100, 1);
        public Bright() { super("Full Bright", "Осветление мира"); }
    }

    public static final class Hit extends Effect {
        public final ColorSetting tint = color(0x82FF609A);
        public Hit() { super("Hit Color", "Оттенок вспышки урона"); }
    }

    public static final class Boxes extends Effect {
        public final ColorSetting tint = color(0xDA82CFFF);
        public final NumberSetting width = slider("Толщина", 1.5f, 0.5f, 4, 0.25f);
        public final BooleanSetting fill = flag("Заливка", false);
        public final BooleanSetting look = flag("Направление взгляда", true);
        public final ModeSetting filter = add(new ModeSetting("Тип", "Все", "Мобы", "Игроки", "Предметы"));
        public Boxes() { super("Hitbox Customizer", "Видимые границы сущностей"); }
    }

    public static final class Particles extends Effect {
        public enum Shape {
            SHARD("Кристалл", "Осколки"), PEARL("Световая жемчужина", "Пульс"),
            PETALS("Три лепестка", "Лепестки"), STAR("Четырёхлучевая звезда", "Северные искры"),
            COMET("Комета", "Комета"), CRESCENT("Полумесяц", "Лунные серпы"),
            CHEVRON("Шеврон", "Шевроны"), ORBIT("Орбитальное кольцо", "Орбиты"),
            ARCS("Двойная дуга", "Импульсные дуги"), STREAK("Ионный штрих", "Ионные росчерки"),
            CONSTELLATION("Три звезды", "Созвездия"), FROST("Снежинка", "Иней"),
            ECHO("Кольца эха", "Эхо"), SPIRAL("Двойная спираль", "Витки"),
            DROP("Капля", "Капли"), STARFLARE("Белая звезда", "Сияющая звезда"),
            MIX("Микс форм", "Микс");

            private static final Shape[] ALL = values();
            public final String label;
            private final String previousLabel;

            Shape(String label, String previousLabel) {
                this.label = label;
                this.previousLabel = previousLabel;
            }

            public static Shape fromLabel(String label) {
                return switch (label) {
                    case "Мотыльки" -> ARCS;
                    case "Кристаллы" -> STREAK;
                    default -> {
                        for (Shape shape : ALL) if (shape.label.equals(label) || shape.previousLabel.equals(label)) yield shape;
                        yield SHARD;
                    }
                };
            }

            public static String migrateLabel(String label) {
                Shape result = fromLabel(label);
                return result == SHARD && !SHARD.previousLabel.equals(label) ? label : result.label;
            }

            public static Shape byIndex(int index) { return ALL[index]; }
            private static String[] labels() { return java.util.Arrays.stream(ALL).map(s -> s.label).toArray(String[]::new); }
        }

        public final ModeSetting shape = add(new ModeSetting("Форма", Shape.labels()));
        public final ModeSetting motion = add(new ModeSetting("Движение", "Парение", "Падение на пол", "Пыль у пола", "Снег"));
        public final BooleanSetting hits = flag("Удары", true), crits = flag("Критические удары", true), ambient = flag("World Particles", true);
        public final NumberSetting radius = slider("Радиус в мире", 8, 2, 24, .5f);
        public final NumberSetting count = slider("Количество", 12, 1, 72, 1);
        public final NumberSetting size = slider("Размер", 0.06f, 0.01f, 0.25f, 0.01f);
        public final NumberSetting lifetime = slider("Время жизни, %", 100, 50, 180, 5);
        public final NumberSetting rotation = slider("Вращение частиц", 1, 0, 3, .1f);
        public final BooleanSetting dualTint = flag("Перелив цвета", false);
        public final ColorSetting endTint = add(new ColorSetting("Конечный цвет", 0xFFE0FFEC));
        public final NumberSetting speed = slider("Скорость", 0.12f, 0.01f, 0.5f, 0.01f);
        public final NumberSetting gravity = slider("Гравитация", 0.01f, -0.03f, 0.08f, 0.01f);
        public final NumberSetting spawnHeight = slider("Высота появления", 7, 1, 16, .5f);
        public final NumberSetting bounce = slider("Отскок от пола, %", 35, 0, 90, 5);
        public final ColorSetting tint = color(0xEABF8CFF);
        public Particles() {
            super("Particles", "Плавающие частицы в мире и отдельные эффекты ударов");
            radius.visibleIf(ambient::get);
            endTint.visibleIf(dualTint::get);
            motion.visibleIf(ambient::get);
            spawnHeight.visibleIf(() -> ambient.get() && (floorMode() || motion.is("Снег")));
            bounce.visibleIf(() -> ambient.get() && motion.is("Падение на пол"));
        }
        public boolean floorMode() { return motion.is("Падение на пол"); }
        public boolean dustMode() { return motion.is("Пыль у пола"); }
    }

    public static final class Atmosphere extends Effect {
        public static final String VANILLA_FOG = "Ванильный", NO_FOG = "Без тумана";
        public final BooleanSetting customSky = flag("Кастомное небо", true);
        public final ModeSetting skyStyle = add(new ModeSetting("Небо", "Туманность", "Сияние", "Галактика", "Закат", "Лава",
                "Северное сияние", "Океан", "Затмение", "Чёрно-белый"));
        public final NumberSetting skySpeed = slider("Скорость неба", 1, .2f, 2, .1f);
        public final ModeSetting fog = add(new ModeSetting("Туман", VANILLA_FOG, NO_FOG));
        public final BooleanSetting tintLighting = flag("Тонировать освещение", true);
        public final ColorSetting worldTint = add(new ColorSetting("Оттенок мира", 0x608EA8FF));
        public final BooleanSetting sun = flag("Кастомное солнце", true);
        public final BooleanSetting stars = flag("Звёзды", true);
        public final BooleanSetting meteors = flag("Падающие звёзды", true);
        public Atmosphere() {
            super("Atmosphere", "Космическое небо, оттенок мира и дальность тумана");
            skyStyle.visibleIf(customSky::get);
            skySpeed.visibleIf(customSky::get);
            sun.visibleIf(customSky::get);
            stars.visibleIf(customSky::get);
            meteors.visibleIf(customSky::get);
            worldTint.visibleIf(tintLighting::get);
        }
    }

    public static final class Tweaks extends Effect {
        public final NumberSetting handBob = slider("Покачивание руки, %", 100, 0, 100, 5);
        public final BooleanSetting hurt = flag("Убрать тряску при уроне", true), fire = flag("Скрыть огонь", false),
                pumpkin = flag("Скрыть тыкву", false), blocks = flag("Убрать осколки блоков", false);
        public final BooleanSetting darkness = flag("Убрать тьму вардена", false);
        public final BooleanSetting waterFog = flag("Убрать туман в воде", false);
        public final BooleanSetting lavaFog = flag("Убрать туман в лаве", false);
        public Tweaks() { super("Render Tweaks", "Покачивание руки и экранные эффекты"); }
    }

    public static final class Scope extends Effect {
        public final ModeSetting style = add(new ModeSetting("Стиль", "Перекрестие", "Деления", "Кольцо"));
        public final ColorSetting tint = color(0xFFAACFFF);
        public final NumberSetting shade = slider("Затемнение краёв", 0.8f, 0, 1, 0.05f);
        public Scope() { super("Scope Overlay", "Оформление подзорной трубы"); }
    }

    public static final class Chams extends Effect {
        public final ModeSetting style;
        public final BooleanSetting heldItems = new BooleanSetting("Предметы в руках", true);
        public final ModeSetting shader = add(new ModeSetting("Шейдер", "Волны", "Сетка", "Плазма", "Перелив",
                "Неон", "Кристалл", "Поток", "Радуга"));
        public final ColorSetting start = add(new ColorSetting("Основной цвет", 0xFFE36AFF));
        public final ColorSetting end = add(new ColorSetting("Второй цвет", 0xFF7746F5));
        public Chams(String title, String description) {
            super(title, description);
            style = add(new ModeSetting("Стиль", "Заливка", "Перелив", "Шейдер", "Оба"));
            if (title.equals("Hand Chams")) add(heldItems);
            shader.visibleIf(this::usesShader);
            end.visibleIf(() -> !style.is("Заливка"));
        }
        public boolean usesShader() { return style.is("Шейдер") || style.is("Оба"); }
        public int tint() {
            if (style.is("Заливка")) return start.get();
            float phase = (float) (.5 + .5 * Math.sin((System.nanoTime() % 3_000_000_000L) * Math.PI / 1_500_000_000));
            return com.somevisuals.client.util.Colors.lerp(start.get(), end.get(), phase);
        }
    }

    public static final class TargetEsp extends Effect {
        public enum Mode { Ring, Wave, Ghost, Cube, Crystals, Argent, GlassTrails, Shuriken, Lightning }

        public final ModeSetting mode = add(new ModeSetting("Стиль", "Ring", "Wave", "Ghost", "Cube", "Crystals",
                "Argent", "Glass Trails", "Shuriken", "Lightning"));
        public final ColorSetting color1 = color(0xEAD379FF);
        public final ColorSetting color2 = add(new ColorSetting("Второй цвет", 0xE876CBFF));
        public final NumberSetting radiusScale = slider("Масштаб радиуса", 1, .7f, 1.5f, .05f);
        public final NumberSetting speed = slider("Скорость", 1, .4f, 2.5f, .05f);
        public TargetEsp() {
            super("Target ESP", "Метка последней атакованной цели");
            color1.visibleIf(() -> !presetColors());
            color2.visibleIf(() -> !presetColors() && !mode.is("Lightning"));
        }
        public boolean presetColors() {
            return mode.is("Argent") || mode.is("Glass Trails");
        }
    }

    public static final class ProjectilePreview extends Effect {
        public final BooleanSetting bow = flag("Лук", true);
        public final BooleanSetting pearl = flag("Жемчуг Края", true);
        public final BooleanSetting crossbow = flag("Арбалет", true);
        public final BooleanSetting trident = flag("Трезубец", true);
        public final BooleanSetting throwables = flag("Снежки и яйца", true);
        public final BooleanSetting bottles = flag("Зелья и опыт", true);
        public final BooleanSetting impact = flag("Метка попадания", true);
        public final ModeSetting style = add(new ModeSetting("Стиль линии", "Линия", "Штрих", "Импульс", "Лента", "Созвездие"));
        public final NumberSetting width = slider("Толщина линии", 1, .5f, 3, .1f);
        public final BooleanSetting glow = flag("Свечение", true);
        public final NumberSetting glowStrength = slider("Сила свечения", 1, .3f, 2.5f, .05f);
        public final BooleanSetting flow = flag("Бегущий свет", true);
        public final ColorSetting tint = color(0xE495D9FF);
        public ProjectilePreview() {
            super("Prediction", "Дуга до выстрела или броска");
            glowStrength.visibleIf(glow::get);
            flow.visibleIf(glow::get);
        }
    }

    public static final class LowHealth extends Effect {
        public final NumberSetting threshold = slider("Порог здоровья, %", 35, 10, 75, 5);
        public final NumberSetting strength = slider("Интенсивность, %", 80, 10, 100, 5);
        public final BooleanSetting pulse = flag("Пульсация", true);
        public LowHealth() { super("Low HP", "Красные края экрана при низком здоровье"); }
    }

    public static final class Items extends Effect {
        public final BooleanSetting percent = flag("Прочность в процентах", true), enchanted = flag("Рамка зачарований", true);
        public final ColorSetting tint = color(0xCFB188FF);
        public Items() {
            super("Item Overlay", "Прочность и зачарования на иконках");
            tint.visibleIf(enchanted::get);
        }
    }

    public static final class DamagePopups extends Effect {
        public final ColorSetting tint = color(0xFFFFB8AA);
        public final ColorSetting heavy = add(new ColorSetting("Большой урон", 0xFFFFC65C));
        public DamagePopups() { super("DamagePopups", "Числа урона по изменению здоровья"); }
    }

    public static final class EnemyPearlPrediction extends Effect {
        public final ColorSetting tint = color(0xE5B1A2FF);
        public final BooleanSetting glow = flag("Свечение", true);
        public final NumberSetting glowStrength = slider("Сила свечения", 1, .3f, 2.5f, .05f);
        public final BooleanSetting flow = flag("Бегущий свет", true);
        public EnemyPearlPrediction() {
            super("EnemyPearlPrediction", "Прогноз полёта видимых чужих пёрлов");
            glowStrength.visibleIf(glow::get);
            flow.visibleIf(glow::get);
        }
    }

    public static final class ExplosionRadius extends Effect {
        public final ColorSetting tint = color(0xCAFF835C);
        public ExplosionRadius() { super("ExplosionRadius", "Кольца вокруг видимых кристаллов и якорей"); }
    }

    public static final class BlockHighlight extends Effect {
        public final ModeSetting shader = add(new ModeSetting("Шейдер", "Волны", "Сетка", "Плазма", "Перелив",
                "Неон", "Кристалл", "Поток", "Радуга"));
        public final ModeSetting mode = add(new ModeSetting("Стиль", "Outline", "Fill", "Both", "Shader"));
        public final ColorSetting tint = color(0xD58AC9FF);
        public final NumberSetting width = slider("Толщина", 1.5f, .5f, 4, .25f);
        public final BooleanSetting progress = flag("Прогресс ломания", true);
        public final NumberSetting fillAlpha = slider("Прозрачность заливки", .24f, .02f, .8f, .02f);
        public final BooleanSetting shaderFill = flag("Заливка с шейдером", false);
        public BlockHighlight() {
            super("BlockHighlight", "Плавная подсветка блока под прицелом");
            shaderFill.visibleIf(() -> mode.is("Shader"));
            shader.visibleIf(() -> mode.is("Shader"));
            fillAlpha.visibleIf(() -> mode.is("Fill") || mode.is("Both") || mode.is("Shader") && shaderFill.get());
        }
    }
}
