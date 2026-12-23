package com.somevisuals.client.module.visual;

import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.NumberSetting;
import com.somevisuals.client.module.setting.ModeSetting;
import com.somevisuals.client.module.setting.BooleanSetting;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Arm;
import net.minecraft.util.math.RotationAxis;

public final class HandAnimationsModule extends Module {
    public enum Preset {
        Bonk, Spin;

        public void apply(MatrixStack m, Arm arm, float progress, float strength) {
            switch (this) {
                case Spin -> x(m, -360 * progress);
                case Bonk -> {
                    float s = (float) Math.sin(Math.sqrt(progress) * Math.PI) * strength;
                    m.translate(0, -.18f * s, -.12f * s);
                    x(m, -95 * s);
                }
            }
        }

        private static void x(MatrixStack m, float degrees) { m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(degrees)); }
    }

    public final ModeSetting mode = add(new ModeSetting("Режим", java.util.Arrays.stream(Preset.values()).map(Preset::name).toArray(String[]::new)));
    public final BooleanSetting onlySword = add(new BooleanSetting("Только мечи", false));
    public final BooleanSetting animate = add(new BooleanSetting("Анимация рук", true));
    public final NumberSetting strength = add(new NumberSetting("Амплитуда, %", 100, 25, 150, 5));
    public final BooleanSetting offhand = add(new BooleanSetting("Настраивать вторую руку", true));
    public final BooleanSetting noEquipReset = add(new BooleanSetting("No Equip Reset", false));
    public final NumberSetting swingSpeed = add(new NumberSetting("Swing Speed", 1.4f, .2f, 2.5f, .05f));
    public final NumberSetting depth = add(new NumberSetting("Сдвиг по глубине", 0, -1f, 1f, 0.01f));
    public final NumberSetting horizontal = add(new NumberSetting("Сдвиг по горизонтали", 0, -1f, 1f, 0.01f));
    public final NumberSetting vertical = add(new NumberSetting("Сдвиг по вертикали", 0, -1f, 1f, 0.01f));
    public final NumberSetting rotX = add(new NumberSetting("Поворот X", 0, -90, 90, 1));
    public final NumberSetting rotY = add(new NumberSetting("Поворот Y", 0, -90, 90, 1));
    public final NumberSetting rotZ = add(new NumberSetting("Поворот Z", 0, -90, 90, 1));
    public final NumberSetting scale = add(new NumberSetting("Размер", 1, .3f, 1.5f, .01f));

    public HandAnimationsModule() {
        super("Custom Hand", "Анимация взмаха и положение предмета", Category.VISUALS);
        mode.visibleIf(animate::get);
        strength.visibleIf(() -> customSwing() && mode.is("Bonk"));
        swingSpeed.visibleIf(this::customSwing);
    }

    public boolean customSwing() { return animate.get(); }
}
