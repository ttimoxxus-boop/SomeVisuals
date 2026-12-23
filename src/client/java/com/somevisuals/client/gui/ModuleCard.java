package com.somevisuals.client.gui;

import com.somevisuals.client.gui.component.BindComponent;
import com.somevisuals.client.gui.component.ActionComponent;
import com.somevisuals.client.module.setting.ActionSetting;
import com.somevisuals.client.gui.component.ColorComponent;
import com.somevisuals.client.module.setting.ColorSetting;
import com.somevisuals.client.gui.component.BooleanComponent;
import com.somevisuals.client.gui.component.ModeComponent;
import com.somevisuals.client.gui.component.SettingComponent;
import com.somevisuals.client.gui.component.SliderComponent;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.BindSetting;
import com.somevisuals.client.module.setting.BooleanSetting;
import com.somevisuals.client.module.setting.ModeSetting;
import com.somevisuals.client.module.setting.NumberSetting;
import com.somevisuals.client.module.setting.Setting;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.render.font.Fonts;
import com.somevisuals.client.render.icon.Icons;
import com.somevisuals.client.util.Anim;
import com.somevisuals.client.util.Colors;
import net.minecraft.client.gui.DrawContext;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

final class ModuleCard {

    static final float HEADER_H = 35f;
    private static final float RADIUS = 8f;
    private static final float PAD = 10f;
    private static final float INSET = 6f;
    private static final float ROW_GAP = 4f;

    private record Row(Setting<?> setting, SettingComponent component) {
    }

    final Module module;
    private final List<Row> rows = new ArrayList<>();
    private final Anim enabled;
    private final Anim hover = new Anim(14f);
    private final Anim expand = new Anim(12f);
    private final Anim chevronHover = new Anim(16f);
    private boolean expanded;
    private boolean binding;

    float x, y, w, h;

    ModuleCard(Module module) {
        this.module = module;
        this.expanded = module == com.somevisuals.client.module.ModuleManager.COLORS;
        this.enabled = new Anim(module.isEnabled() ? 1f : 0f, 14f);
        for (Setting<?> setting : module.getSettings()) {
            SettingComponent component = switch (setting) {
                case BooleanSetting b -> new BooleanComponent(b);
                case ActionSetting action -> new ActionComponent(action);
                case NumberSetting n -> new SliderComponent(n);
                case ModeSetting m -> new ModeComponent(m);
                case BindSetting b -> new BindComponent(b.getName(), b::get, b::set);
                case ColorSetting color -> new ColorComponent(color);
                default -> null;
            };
            if (component != null) rows.add(new Row(setting, component));
        }
    }

    boolean hasSettings() {
        return !rows.isEmpty();
    }

    private List<Row> visibleRows() {
        List<Row> list = new ArrayList<>(rows.size());
        for (Row row : rows) if (row.setting == null || row.setting.isVisible()) list.add(row);
        return list;
    }

    private float rowsHeight() {
        float total = 0;
        for (Row row : visibleRows()) total += row.component.height() + ROW_GAP;
        return total;
    }

    private float expandProgress() {
        return Anim.easeOutCubic(expand.to(expanded).get());
    }

    float height() {
        float e = expandProgress();
        return e <= 0.001f ? HEADER_H : HEADER_H + (rowsHeight() + INSET - ROW_GAP + 2f) * e;
    }

    private float switchX() {
        return x + w - PAD - Widgets.SWITCH_W;
    }

    private float chevronX() {
        return module.isToggleable() ? (binding || module.getKey() != GLFW.GLFW_KEY_UNKNOWN ? bindX() : switchX()) - 14f : x + w - PAD - 8f;
    }

    private float bindWidth() {
        return module.getKey() == GLFW.GLFW_KEY_UNKNOWN ? 17 : Math.min(37, Math.max(17, Fonts.REGULAR.width(BindComponent.keyName(module.getKey()), 5.4f) + 8));
    }

    private float bindX() { return switchX() - bindWidth() - 4; }

    private boolean overBind(float mx, float my) {
        return module.isToggleable() && (binding || module.getKey() != GLFW.GLFW_KEY_UNKNOWN)
                && Widgets.inside(mx, my, bindX(), y + (HEADER_H - 12) / 2, bindWidth(), 12);
    }

    private boolean overChevron(float mx, float my) {
        return hasSettings() && Widgets.inside(mx, my, chevronX() - 4f, y + 6f, 16f, HEADER_H - 12f);
    }

    boolean isOverHeader(float mx, float my) {
        return Widgets.inside(mx, my, x, y, w, HEADER_H);
    }

    void render(DrawContext ctx, float x, float y, float w, float mx, float my, boolean interactive) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = height();

        float e = enabled.to(module.isEnabled()).get();
        float hv = hover.to(interactive && isOverHeader(mx, my)).get();
        float ex = expandProgress();

        float emphasis = Math.max(e * 0.75f, Math.max(hv, ex * 0.65f));
        int surface = Colors.lerp(0xFF151515, 0xFF222222, emphasis);
        Render2D.gradientH(ctx, x, y, w, h, RADIUS, Colors.lerp(0xFF151515, 0xFF191919, hv), surface);
        if (module.isToggleable() && e > .01f) {
            float marker = 4 + 9 * e;
            float top = y + (HEADER_H - marker) * .5f;
            Render2D.shadow(ctx, x + 2.5f, top, 1, marker, .5f, 4, Theme.control(.24f * e));
            Render2D.rect(ctx, x + 2.5f, top, 1, marker, .5f, Theme.control(.85f * e));
        }

        float right = (hasSettings() ? chevronX() : module.isToggleable() ?
                (binding || module.getKey() != GLFW.GLFW_KEY_UNKNOWN ? bindX() : switchX()) : x + w - PAD) - 6f;

        String name = Fonts.SEMIBOLD.trim(ClickGuiText.module(module.getName()), 7.4f, right - (x + PAD));
        Fonts.SEMIBOLD.drawCentered(ctx, name, x + PAD, y + 12.5f, 7.4f,
                Colors.lerp(Theme.TEXT_DIM, Theme.TEXT, Math.max(e, Math.max(hv * 0.6f, module.isToggleable() ? 0f : 0.8f))));
        String desc = Fonts.REGULAR.trim(module.getDescription(), 5.8f, right - (x + PAD));
        Fonts.REGULAR.drawCentered(ctx, desc, x + PAD, y + 23.5f, 5.8f, Colors.lerp(Theme.TEXT_MUTE, Theme.TEXT_DIM, Math.max(e, hv * 0.5f)));

        if (module.isToggleable()) {
            float bx = bindX(), bw = bindWidth();
            boolean hot = interactive && overBind(mx, my);
            if (binding || module.getKey() != GLFW.GLFW_KEY_UNKNOWN) {
                Render2D.rect(ctx, bx, y + (HEADER_H - 12) / 2, bw, 12, 3, hot || binding ? 0x30FFFFFF : 0x14FFFFFF);
                String key = binding ? "…" : Fonts.REGULAR.trim(BindComponent.keyName(module.getKey()), 5.4f, bw - 4);
                Fonts.REGULAR.drawCentered(ctx, key, bx + (bw - Fonts.REGULAR.width(key, 5.4f)) / 2, y + HEADER_H / 2, 5.4f, Theme.TEXT);
            }
            Widgets.toggle(ctx, switchX(), y + (HEADER_H - Widgets.SWITCH_H) / 2, e, hv);
        }

        if (hasSettings()) {
            float ch = chevronHover.to(interactive && overChevron(mx, my)).get();
            float cx = chevronX() + 4f, cy = y + HEADER_H / 2f;
            ctx.getMatrices().pushMatrix();
            ctx.getMatrices().translate(cx, cy);
            ctx.getMatrices().rotate((float) Math.PI * ex);
            Icons.CHEVRON.drawCentered(ctx, 0, 0, 8f, Colors.lerp(Theme.TEXT_MUTE, Theme.TEXT, Math.max(ch, ex)));
            ctx.getMatrices().popMatrix();
        }

        if (ex > 0.001f) {
            float prev = Render2D.alpha();
            Render2D.setAlpha(prev * ex);
            Render2D.rect(ctx, x + PAD, y + HEADER_H - 0.5f, w - PAD * 2f, 0.7f, 0.35f, 0x10FFFFFF);
            Render2D.pushScissor(ctx, x, y + HEADER_H, w, h - HEADER_H);
            boolean rowsInteractive = interactive && expanded && ex > 0.9f;
            float rmx = rowsInteractive ? mx : -1e4f, rmy = rowsInteractive ? my : -1e4f;
            float yy = y + HEADER_H + INSET - 2f;
            for (Row row : visibleRows()) {
                row.component.setBounds(x + INSET, yy, w - INSET * 2f);
                row.component.render(ctx, rmx, rmy);
                yy += row.component.height() + ROW_GAP;
            }
            Render2D.popScissor(ctx);
            Render2D.setAlpha(prev);
        }
    }

    void renderOverlays(DrawContext ctx, float mx, float my) {
        if (!expanded) return;
        for (Row row : visibleRows()) row.component.renderOverlay(ctx, mx, my);
    }

    boolean hasOverlay() {
        for (Row row : rows) if (row.component.hasOverlay()) return true;
        return false;
    }

    void scrollOverlay(double amount) {
        for (Row row : visibleRows()) {
            if (row.component instanceof ModeComponent mode && mode.hasOverlay()) mode.scrollOverlay(amount);
        }
    }

    boolean overlayClicked(float mx, float my, int button) {
        boolean consumed = false;
        for (Row row : rows) {
            if (row.component.hasOverlay() && row.component.overlayClicked(mx, my, button)) consumed = true;
        }
        return consumed;
    }

    boolean isPointerOver(float mx, float my) {
        if (isOverHeader(mx, my)) return true;
        if (!expanded) return false;
        for (Row row : visibleRows()) if (row.component.isHovered(mx, my)) return true;
        return false;
    }

    boolean mouseClicked(float mx, float my, int button) {
        if (overBind(mx, my) || (button == 2 && module.isToggleable() && isOverHeader(mx, my))) {
            binding = button == 0 || button == 2;
            if (button == 1) saveBind(GLFW.GLFW_KEY_UNKNOWN);
            return true;
        }
        binding = false;
        if (isOverHeader(mx, my)) {
            boolean expandClick = button == 1 || (button == 0 && (overChevron(mx, my) || !module.isToggleable()));
            if (expandClick && hasSettings()) expanded = !expanded;
            else if (button == 0) module.toggle();
            return true;
        }
        if (expanded && Widgets.inside(mx, my, x, y, w, h)) {
            for (Row row : visibleRows()) {
                if (row.component.mouseClicked(mx, my, button)) return true;
            }
            return true;
        }
        for (Row row : rows) row.component.mouseClicked(-1e4f, -1e4f, button);
        return false;
    }

    void mouseReleased() {
        for (Row row : rows) row.component.mouseReleased();
    }

    boolean keyPressed(int key) {
        if (binding) {
            binding = false;
            if (key == GLFW.GLFW_KEY_BACKSPACE || key == GLFW.GLFW_KEY_DELETE) saveBind(GLFW.GLFW_KEY_UNKNOWN);
            else if (key != GLFW.GLFW_KEY_ESCAPE && key != com.somevisuals.client.SomeVisualsClient.clickGuiKey()) saveBind(key);
            return true;
        }
        for (Row row : rows) if (row.component.keyPressed(key)) return true;
        return false;
    }

    private void saveBind(int key) {
        module.setKey(key);
        com.somevisuals.client.Config.save();
    }
}
