package com.somevisuals.client.gui.component;

import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.gui.Widgets;
import com.somevisuals.client.module.setting.ModeSetting;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.render.font.Fonts;
import com.somevisuals.client.render.icon.Icons;
import com.somevisuals.client.util.Anim;
import com.somevisuals.client.util.Colors;
import net.minecraft.client.gui.DrawContext;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ModeComponent extends SettingComponent {

    private static final float PILL_H = 15f;
    private static final float ITEM_H = 14f;
    private static final float TEXT_SIZE = 6.2f;

    private final ModeSetting setting;
    private final Anim open = new Anim(18f);
    private final Anim pillHover = new Anim(16f);
    private final Map<String, Anim> itemHover = new HashMap<>();
    private boolean expanded;
    private int firstRow;
    private boolean opensUp;

    public ModeComponent(ModeSetting setting) {
        this.setting = setting;
    }

    @Override
    public float height() {
        return 24f;
    }

    private float pillW() {
        float max = 0;
        for (String mode : setting.getModes()) max = Math.max(max, Fonts.REGULAR.width(mode, TEXT_SIZE));
        return Math.min(w - 54f, Math.max(64f, max + 26f));
    }

    private float pillX() {
        return x + w - PAD + 3f - pillW();
    }

    private float pillY() {
        return y + (height() - PILL_H) / 2f;
    }

    @Override
    public void render(DrawContext ctx, float mx, float my) {
        float h = drawCard(ctx, mx, my);
        float o = open.to(expanded).get();
        Fonts.REGULAR.drawCentered(ctx, setting.getName(), x + PAD, y + height() / 2f, LABEL_SIZE,
                Colors.lerp(Theme.TEXT_DIM, Theme.TEXT, Math.max(h * 0.7f, o)));

        float px = pillX(), py = pillY(), pw = pillW();
        float ph = pillHover.to(Widgets.inside(mx, my, px, py, pw, PILL_H)).get();
        Render2D.rect(ctx, px, py, pw, PILL_H, 5f, Colors.lerp(Theme.SURFACE_RAISED, 0xFF24252E, ph));
        Render2D.outline(ctx, px, py, pw, PILL_H, 5f, 0.8f, Colors.lerp(0x0DFFFFFF, Theme.accent(0.6f), o));

        String text = Fonts.REGULAR.trim(setting.get(), TEXT_SIZE, pw - 22);
        float tw = Fonts.REGULAR.width(text, TEXT_SIZE);
        Fonts.REGULAR.drawCentered(ctx, text, px + (pw - 10f - tw) / 2f, py + PILL_H / 2f, TEXT_SIZE,
                Colors.lerp(Theme.TEXT_DIM, Theme.TEXT, Math.max(ph, o)));

        float cx = px + pw - 8.5f, cy = py + PILL_H / 2f;
        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().translate(cx, cy);
        ctx.getMatrices().rotate((float) Math.PI * o);
        Icons.CHEVRON.drawCentered(ctx, 0, 0, 7f, Colors.lerp(Theme.TEXT_MUTE, Theme.accent(), o));
        ctx.getMatrices().popMatrix();
    }

    @Override
    public boolean hasOverlay() {
        return expanded;
    }

    private float listH() {
        return Math.min(8, setting.getModes().size()) * ITEM_H + 4f;
    }

    private float listY() {
        return opensUp ? pillY() - listH() - 3f : pillY() + PILL_H + 3f;
    }

    public void scrollOverlay(double amount) {
        if (amount == 0) return;
        firstRow = Math.clamp(firstRow + (amount > 0 ? -1 : 1), 0, Math.max(0, setting.getModes().size() - 8));
    }

    @Override
    public void renderOverlay(DrawContext ctx, float mx, float my) {
        float o = open.get();
        if (o <= 0.01f) return;

        float prevAlpha = Render2D.alpha();
        Render2D.setAlpha(prevAlpha * o);

        opensUp = (pillY() + PILL_H + 3f + listH()) * ctx.getMatrices().m11() + ctx.getMatrices().m21()
                > ctx.getScaledWindowHeight() - 4;
        float lx = pillX(), ly = listY(), lw = pillW(), lh = listH();
        Render2D.shadow(ctx, lx, ly, lw, lh, 6f, 10f, 0x90000000);
        Render2D.rect(ctx, lx, ly, lw, lh, 6f, Theme.SURFACE_RAISED);
        Render2D.outline(ctx, lx, ly, lw, lh, 6f, 0.8f, 0x14FFFFFF);

        List<String> modes = setting.getModes();
        firstRow = Math.min(firstRow, Math.max(0, modes.size() - 8));
        for (int i = firstRow; i < Math.min(firstRow + 8, modes.size()); i++) {
            String mode = modes.get(i);
            float iy = ly + 2f + (i - firstRow) * ITEM_H;
            boolean selected = setting.is(mode);
            float ih = itemHover.computeIfAbsent(mode, m -> new Anim(18f))
                    .to(expanded && Widgets.inside(mx, my, lx, iy, lw, ITEM_H)).get();
            if (ih > 0.01f) Render2D.rect(ctx, lx + 2f, iy, lw - 4f, ITEM_H, 4.5f, Colors.fade(0x14FFFFFF, ih));
            if (selected) {
                Render2D.rect(ctx, lx + 2f, iy, lw - 4f, ITEM_H, 4.5f, Theme.accent(0.10f));
                Render2D.circle(ctx, lx + 8f, iy + ITEM_H / 2f, 1.6f, Theme.accent());
            }
            Fonts.REGULAR.drawCentered(ctx, Fonts.REGULAR.trim(mode, TEXT_SIZE, lw - 18), lx + 14f, iy + ITEM_H / 2f, TEXT_SIZE,
                    selected ? Theme.accent() : Colors.lerp(Theme.TEXT_DIM, Theme.TEXT, ih));
        }

        Render2D.setAlpha(prevAlpha);
    }

    @Override
    public boolean overlayClicked(float mx, float my, int button) {
        if (!expanded) return false;
        expanded = false;
        float ly = listY();
        if (Widgets.inside(mx, my, pillX(), ly, pillW(), listH())) {
            int row = (int) Math.floor((my - ly - 2f) / ITEM_H);
            int index = row + firstRow;
            List<String> modes = setting.getModes();
            if (button == 0 && row >= 0 && row < 8 && index < modes.size()) setting.set(modes.get(index));
            return true;
        }

        return isHovered(mx, my);
    }

    @Override
    public boolean mouseClicked(float mx, float my, int button) {
        if (!isHovered(mx, my)) return false;
        if (button == 0) {
            expanded = !expanded;
            if (expanded) firstRow = Math.clamp(setting.getModes().indexOf(setting.get()), 0, Math.max(0, setting.getModes().size() - 8));
        } else if (button == 1) {
            List<String> modes = setting.getModes();
            setting.set(modes.get((modes.indexOf(setting.get()) + 1) % modes.size()));
        }
        return true;
    }
}
