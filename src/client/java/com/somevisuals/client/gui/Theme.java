package com.somevisuals.client.gui;

import com.somevisuals.client.util.Anim;
import com.somevisuals.client.util.Colors;
import com.somevisuals.client.module.ModuleManager;

public final class Theme {

    public enum Accent {
        PERIWINKLE("Перивинкл", 0xFF8C9EFF, 0xFFB69CFF),
        ROSE("Роза", 0xFFE5737F, 0xFFF29E7C),
        VIOLET("Фиалка", 0xFF8A72F2, 0xFFCB7CF4),
        MINT("Мята", 0xFF5DD39E, 0xFF5BC0E8),
        SILVER("Серебро", 0xFFC2C6D0, 0xFF8D93A3);

        public final String title;
        public final int primary;
        public final int secondary;

        Accent(String title, int primary, int secondary) {
            this.title = title;
            this.primary = primary;
            this.secondary = secondary;
        }
    }

    public static final int SURFACE_RAISED = 0xFF252525;
    public static final int TRACK = 0xFF2C2C2C;
    public static final int TEXT = 0xFFF0F0F0;
    public static final int TEXT_DIM = 0xFFAAAAAA;
    public static final int TEXT_MUTE = 0xFF858585;
    public static final int CONTROL = 0xFFE2E2E2;

    public static int control(float alpha) { return Colors.fade(CONTROL, alpha); }

    private static Accent current = Accent.PERIWINKLE;
    private static int fromPrimary = current.primary;
    private static int fromSecondary = current.secondary;
    private static final Anim BLEND = new Anim(1f, 8f);

    private Theme() {
    }

    public static Accent current() {
        return current;
    }

    public static void setInstant(Accent accent) {
        current = accent;
        ModuleManager.COLORS.primary.set(accent.primary);
        ModuleManager.COLORS.secondary.set(accent.secondary);
        fromPrimary = accent.primary;
        fromSecondary = accent.secondary;
        BLEND.snap(1f);
    }

    public static void set(Accent accent) {
        if (accent == current) return;
        fromPrimary = accent();
        fromSecondary = accent2();
        current = accent;
        ModuleManager.COLORS.primary.set(accent.primary);
        ModuleManager.COLORS.secondary.set(accent.secondary);
        BLEND.snap(0f).to(1f);
    }

    public static int accent() {
        return Colors.lerp(fromPrimary, ModuleManager.COLORS.primary.get(), BLEND.get());
    }

    public static int accent2() {
        return Colors.lerp(fromSecondary, ModuleManager.COLORS.secondary.get(), BLEND.get());
    }

    public static int accent(float alpha) {
        return Colors.fade(accent(), alpha);
    }

    public static int tint(int base, float amount) {
        return Colors.lerp(base, accent() | 0xFF000000, amount) & 0x00FFFFFF | (base & 0xFF000000);
    }

    public static int interfaceTint() { return ModuleManager.COLORS.interfaceColor.get(); }

    public static int interfaceSurface(int base) {
        int tint = interfaceTint();
        float amount = (tint >>> 24) / 255f;
        int shade = Colors.lerp(0xFF101722, tint | 0xFF000000, .40f);
        return (base & 0xFF000000) | (Colors.lerp(base, shade, amount * .72f) & 0xFFFFFF);
    }
}
