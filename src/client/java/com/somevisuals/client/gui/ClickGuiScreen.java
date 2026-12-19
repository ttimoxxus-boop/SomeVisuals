package com.somevisuals.client.gui;

import com.somevisuals.client.Config;
import com.somevisuals.client.SomeVisualsClient;
import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.module.client.ClickGuiModule;
import com.somevisuals.client.render.BlurEffect;
import com.somevisuals.client.render.ClientLogo;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.render.font.Fonts;
import com.somevisuals.client.render.icon.Icons;
import com.somevisuals.client.util.Anim;
import com.somevisuals.client.util.Colors;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.cursor.StandardCursors;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.util.Window;
import net.minecraft.text.Text;
import org.joml.Matrix3x2fStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class ClickGuiScreen extends Screen {

    private static final float W = 440f, H = 276f, RADIUS = 9f, MARGIN = 13f;
    private static final float HEADER_Y = 12f, LOGO = 22f;
    private static final float TABS_Y = 12f, TABS_H = 22f;
    private static final float BODY_Y = 47f, FOOTER_H = 24f;
    private static final float SEARCH_W = 94f, SEARCH_H = 20f;
    private static final float COL_GAP = 8f, CARD_GAP = 6f;

    private static Category category = Category.VISUALS;
    private static float offsetX, offsetY;

    private final Anim open = new Anim(0f, 10f);
    private boolean closing;

    private float uiScale = 1f, appliedScale = -1f, animScale = 1f, panelX, panelY;
    private float rawMouseX, rawMouseY;
    private boolean mouseDown, pointer, ibeam, swallowChar;

    private final Anim tabIndicator = new Anim(16f);
    private boolean tabIndicatorPlaced;
    private final Map<Category, Anim> tabHover = new EnumMap<>(Category.class);
    private final Map<Category, Anim> tabActive = new EnumMap<>(Category.class);


    private final Map<Module, ModuleCard> cards = new HashMap<>();
    private final Anim scroll = new Anim(16f);
    private final Anim content = new Anim(0f, 9f);
    private float contentH;
    private List<ModuleCard> visibleCards = List.of();

    private String search = "";
    private boolean searchFocused;
    private final Anim searchFocus = new Anim(14f);
    private final Anim searchHover = new Anim(14f);
    private final Anim configHover = new Anim(14f);
    private static final float CONFIG_W = 74f, CONFIG_H = 18f;

    private boolean dragging;
    private float dragStartX, dragStartY, dragOffsetX, dragOffsetY;

    private final Screen parent;

    public ClickGuiScreen() {
        this(null);
    }

    public ClickGuiScreen(Screen parent) {
        super(Text.literal("Click GUI"));
        this.parent = parent;
        open.to(1f);
        content.to(1f);
    }

    private static ClickGuiModule settings() {
        return ModuleManager.CLICK_GUI;
    }

    private float bodyX() {
        return panelX + MARGIN;
    }

    private float bodyW() {
        return W - MARGIN * 2f;
    }

    private float bodyY() {
        return panelY + BODY_Y;
    }

    private float bodyH() {
        return H - BODY_Y - FOOTER_H - 4f;
    }

    private float columnW() {
        return (bodyW() - COL_GAP) / 2f;
    }

    private float searchX() {
        return panelX + W - MARGIN - SEARCH_W;
    }

    private float searchY() {
        return panelY + HEADER_Y + (LOGO - SEARCH_H) / 2f;
    }

    private float tabsX() {
        return panelX + MARGIN + LOGO + 8f;
    }

    private float tabsY() {
        return panelY + TABS_Y;
    }

    private float tabW() {
        return 56f;
    }

    private float footerY() {
        return panelY + H - FOOTER_H;
    }

    private boolean themePage;

    private boolean overTheme(float mx, float my) {
        return Widgets.inside(mx, my, searchX() - 28, searchY(), 22, SEARCH_H);
    }

    private float configX() {
        return panelX + W - MARGIN - CONFIG_W;
    }

    private float configY() {
        return footerY() + (FOOTER_H - CONFIG_H) / 2f;
    }

    private boolean overConfig(float mx, float my) {
        return Widgets.inside(mx, my, configX(), configY(), CONFIG_W, CONFIG_H);
    }

    private void updateLayout() {
        if (!mouseDown || appliedScale < 0) appliedScale = settings().scale.get();
        Window window = client.getWindow();
        float guiScale = window.getScaleFactor();
        float desired = Math.max(1f, window.getFramebufferHeight() / 1080f * 2f) * appliedScale;
        float fit = Math.min((width - 12f) / W, (height - 12f) / H);
        uiScale = Math.min(desired / guiScale, fit);
        Render2D.setPixelScale(guiScale * uiScale);

        float vw = width / uiScale, vh = height / uiScale;
        float baseX = (vw - W) / 2f, baseY = (vh - H) / 2f;
        offsetX = clamp(offsetX, 4f - baseX, vw - W - 4f - baseX);
        offsetY = clamp(offsetY, 4f - baseY, vh - H - 4f - baseY);
        panelX = Render2D.snap(baseX + offsetX);
        panelY = Render2D.snap(baseY + offsetY);
    }

    private float toVirtualX(double x) {
        float cx = panelX + W / 2f;
        return ((float) x / uiScale - cx) / animScale + cx;
    }

    private float toVirtualY(double y) {
        float cy = panelY + H / 2f;
        return ((float) y / uiScale - cy) / animScale + cy;
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (client.world == null) renderPanoramaBackground(ctx, delta);
        float dim = settings().dim.get() * Anim.easeOutCubic(open.get());
        if (dim > 0.005f) {
            float prev = Render2D.alpha();
            Render2D.setAlpha(1f);
            Render2D.gradientV(ctx, 0, 0, width, height, 0, Colors.withAlpha(0xFF05060A, dim * 0.5f), Colors.withAlpha(0xFF05060A, dim));
            Render2D.setAlpha(prev);
        }
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        float openT = open.get();
        if (closing && openT < 0.02f) {
            client.setScreen(parent);
            return;
        }
        float ease = Anim.easeOutCubic(openT);

        updateLayout();
        if (settings().blur.get()) BlurEffect.capture(ctx);

        animScale = 0.94f + 0.06f * ease;
        rawMouseX = mouseX / uiScale;
        rawMouseY = mouseY / uiScale;
        float mx = toVirtualX(mouseX), my = toVirtualY(mouseY);
        pointer = false;
        ibeam = false;

        if (dragging) {
            offsetX = dragOffsetX + (rawMouseX - dragStartX);
            offsetY = dragOffsetY + (rawMouseY - dragStartY);
        }

        Matrix3x2fStack m = ctx.getMatrices();
        m.pushMatrix();
        m.scale(uiScale, uiScale);
        float cx = panelX + W / 2f, cy = panelY + H / 2f;
        m.translate(cx, cy);
        m.scale(animScale, animScale);
        m.translate(-cx, -cy);
        Render2D.setAlpha(ease);

        drawWindow(ctx);
        drawHeader(ctx, mx, my);
        drawTabs(ctx, mx, my);
        drawBody(ctx, mx, my);
        drawFooter(ctx, mx, my);
        for (ModuleCard card : visibleCards) card.renderOverlays(ctx, mx, my);
        if (anyOverlay()) pointer = true;

        Render2D.setAlpha(1f);
        m.popMatrix();

        if (dragging) ctx.setCursor(StandardCursors.RESIZE_ALL);
        else if (ibeam) ctx.setCursor(StandardCursors.IBEAM);
        else if (pointer) ctx.setCursor(StandardCursors.POINTING_HAND);
    }

    private void drawWindow(DrawContext ctx) {
        float x = panelX, y = panelY;
        Render2D.shadow(ctx, x, y, W, H, RADIUS, 22f, 0x85000000);

        boolean glass = settings().blur.get()
                && Render2D.blur(ctx, x, y, W, H, RADIUS, Colors.withAlpha(0xFF08090E, settings().glass.get()));
        if (!glass) Render2D.gradientV(ctx, x, y, W, H, RADIUS, 0xF5111218, 0xF50B0C10);

        Render2D.rect(ctx, x, y, W, H, RADIUS, Theme.interfaceSurface(0xA3101118));
        Render2D.outlineGradientV(ctx, x, y, W, H, RADIUS, .8f, 0x36C7DCFA, 0x1491A9C9);
    }

    private void drawHeader(DrawContext ctx, float mx, float my) {
        float lx = panelX + MARGIN, ly = panelY + HEADER_Y;

        ClientLogo.draw(ctx, lx, ly, LOGO);

        float sx = searchX(), sy = searchY();
        boolean themeHovered = overTheme(mx, my);
        if (themeHovered) pointer = true;
        Render2D.rect(ctx, sx - 28, sy, 22, SEARCH_H, 7, themePage ? Theme.accent(0.28f) : themeHovered ? 0x20FFFFFF : 0x0DFFFFFF);
        Icons.SETTINGS.drawCentered(ctx, sx - 17, sy + SEARCH_H / 2, 10, Theme.accent());
        boolean over = Widgets.inside(mx, my, sx, sy, SEARCH_W, SEARCH_H);
        if (over) ibeam = true;
        float f = searchFocus.to(searchFocused).get();
        float hv = searchHover.to(over).get();
        float r = SEARCH_H / 2f;

        Render2D.rect(ctx, sx, sy, SEARCH_W, SEARCH_H, r, Colors.lerp(0x0DFFFFFF, 0x16FFFFFF, Math.max(hv, f)));
        if (f > 0.01f) Render2D.shadow(ctx, sx, sy, SEARCH_W, SEARCH_H, r, 8f, Theme.accent(0.18f * f));
        Render2D.outline(ctx, sx, sy, SEARCH_W, SEARCH_H, r, 1f, Colors.lerp(0x0CFFFFFF, Theme.accent(0.6f), f));
        Icons.SEARCH.drawCentered(ctx, sx + 11f, sy + r, 8f, Colors.lerp(Theme.TEXT_MUTE, Theme.accent(), f));

        float textX = sx + 20f, maxW = SEARCH_W - 28f;
        if (search.isEmpty()) {
             Fonts.REGULAR.drawCentered(ctx, ClickGuiText.text("Search", "Поиск"), textX, sy + r, 6.2f, Theme.TEXT_MUTE);
        } else {
            Fonts.REGULAR.drawCentered(ctx, Fonts.REGULAR.trim(search, 6.2f, maxW), textX, sy + r, 6.2f, Theme.TEXT);
        }
        if (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0) {
            float caret = textX + Math.min(Fonts.REGULAR.width(search, 6.2f), maxW) + 0.8f;
            Render2D.rect(ctx, caret, sy + r - 4f, 0.8f, 8f, 0.4f, Theme.accent());
        }
    }

    private void drawTabs(DrawContext ctx, float mx, float my) {
        float x = tabsX(), y = tabsY(), h = TABS_H, slot = tabW();

        float target = x + 2f + category.ordinal() * slot;
        if (!tabIndicatorPlaced) {
            tabIndicator.snap(target);
            tabIndicatorPlaced = true;
        }
        float ix = tabIndicator.to(target).get();
        float searching = themePage ? 0f : search.isBlank() ? 1f : 0.35f;
        Render2D.rect(ctx, x, y, slot * Category.values().length + 4, h, 7f, 0x451B2533);
        Render2D.rect(ctx, ix + 3f, y + 2f, slot - 6f, h - 4f, 5f, Theme.accent(.15f * searching));
        Render2D.rect(ctx, ix + (slot - 18f) / 2f, y + h - 2.5f, 18f, 1.25f, 0.6f, Theme.accent(0.9f * searching));

        for (Category cat : Category.values()) {
            float sx = x + 2f + cat.ordinal() * slot;
            boolean over = Widgets.inside(mx, my, sx, y, slot, h);
            if (over) pointer = true;
            float hv = tabHover.computeIfAbsent(cat, c -> new Anim(14f)).to(over).get();
            float a = tabActive.computeIfAbsent(cat, c -> new Anim(c == category ? 1f : 0f, 12f)).to(cat == category).get() * searching;

            String label = ClickGuiText.category(cat);
            float textW = Fonts.SEMIBOLD.width(label, 7.4f);
            float cx = sx + (slot - textW) / 2f, cy = y + h / 2f;
            int text = Colors.lerp(Colors.lerp(Theme.TEXT_DIM, Theme.TEXT, hv * .55f), Theme.TEXT, a);
            Fonts.SEMIBOLD.drawCentered(ctx, label, cx, cy, 7.4f, text);
        }
    }

    private List<Module> filteredModules() {
        if (themePage) return List.of(ModuleManager.CLICK_GUI, ModuleManager.COLORS);
        if (search.isBlank()) return ModuleManager.byCategory(category);
        String q = search.toLowerCase(Locale.ROOT).trim();
        return ModuleManager.all().stream()
                .filter(mod -> mod.getName().toLowerCase(Locale.ROOT).contains(q)
                        || ClickGuiText.module(mod.getName()).toLowerCase(Locale.ROOT).contains(q)
                        || mod.getDescription().toLowerCase(Locale.ROOT).contains(q))
                .toList();
    }

    private void drawBody(DrawContext ctx, float mx, float my) {
        float x = bodyX(), y = bodyY(), w = bodyW(), h = bodyH(), colW = columnW();
        boolean inBody = Widgets.inside(mx, my, x, y, w, h) && !dragging && !anyOverlay();

        List<Module> modules = filteredModules();
        if (modules.isEmpty()) {
            visibleCards = List.of();
            contentH = 0;
            drawEmpty(ctx, x, y, w, h);
            return;
        }

        float c = Anim.easeOutCubic(content.get());
        float prev = Render2D.alpha();
        Render2D.setAlpha(prev * c);
        Render2D.pushScissor(ctx, x - 8f, y, w + 16f, h);

        float top = y - scroll.get() + (1f - c) * 10f;
        float[] columns = {top, top};
        List<ModuleCard> visible = new ArrayList<>(modules.size());
        for (int i = 0; i < modules.size(); i++) {
            Module module = modules.get(i);
            ModuleCard card = cards.computeIfAbsent(module, ModuleCard::new);
            int col = i % 2;
            float cardX = x + col * (colW + COL_GAP);
            card.render(ctx, cardX, columns[col], colW, mx, my, inBody);
            if (inBody && card.isPointerOver(mx, my)) pointer = true;
            columns[col] += card.h + CARD_GAP;
            visible.add(card);
        }
        visibleCards = visible;
        contentH = Math.max(columns[0], columns[1]) - top - CARD_GAP;

        Render2D.popScissor(ctx);
        Render2D.setAlpha(prev);

        float max = Math.max(0f, contentH - h);
        if (scroll.target() > max) scroll.to(max);
        if (max > 0.5f) {
            float trackH = h - 8f;
            float thumbH = Math.max(18f, trackH * h / contentH);
            float thumbY = y + 4f + (trackH - thumbH) * (scroll.get() / max);
            Render2D.rect(ctx, x + w + 5f, thumbY, 2f, thumbH, 1f, 0x22FFFFFF);
        }
    }

    private void drawEmpty(DrawContext ctx, float x, float y, float w, float h) {
        boolean searching = !search.isBlank();
        float cx = x + w / 2f, cy = y + h / 2f - 12f;
        Render2D.circle(ctx, cx, cy - 4f, 18f, 0x0AFFFFFF);
        Render2D.circleOutline(ctx, cx, cy - 4f, 18f, 0.8f, 0x10FFFFFF);
        (searching ? Icons.SEARCH : category.icon()).drawCentered(ctx, cx, cy - 4f, 16f, Theme.TEXT_MUTE);

        String title = searching ? ClickGuiText.text("No results", "Ничего не найдено") : ClickGuiText.text("No modules", "Здесь пока пусто");
        String sub = searching ? ClickGuiText.text("Try another query", "Попробуй другой запрос") : ClickGuiText.category(category);
        Fonts.SEMIBOLD.drawCentered(ctx, title, cx - Fonts.SEMIBOLD.width(title, 7.4f) / 2f, cy + 24f, 7.4f, Theme.TEXT_DIM);
        Fonts.REGULAR.drawCentered(ctx, sub, cx - Fonts.REGULAR.width(sub, 6f) / 2f, cy + 35f, 6f, Theme.TEXT_MUTE);
    }

    private void drawFooter(DrawContext ctx, float mx, float my) {
        float y = footerY(), cy = y + FOOTER_H / 2f;
        Render2D.rect(ctx, panelX + MARGIN, y, bodyW(), 0.7f, 0.35f, 0x0EFFFFFF);

        float hx = panelX + MARGIN;
        hx = hint(ctx, hx, cy, "LMB", ClickGuiText.text("toggle", "вкл / выкл"));
        hx = hint(ctx, hx + 8f, cy, "RMB", ClickGuiText.text("settings", "настройки"));
        hint(ctx, hx + 8f, cy, "MMB", ClickGuiText.text("bind key", "назначить клавишу"));

        boolean configHovered = overConfig(mx, my);
        if (configHovered) pointer = true;
        float chv = configHover.to(configHovered).get();
        float cx = configX(), cyBtn = configY();
        Render2D.rect(ctx, cx, cyBtn, CONFIG_W, CONFIG_H, 6f, Colors.lerp(0x0DFFFFFF, 0x20FFFFFF, chv));
        Render2D.outline(ctx, cx, cyBtn, CONFIG_W, CONFIG_H, 6f, .7f,
                Colors.lerp(0x12FFFFFF, Theme.accent(.45f), chv));
        String configLabel = ClickGuiText.text("Configs", "Конфиги");
        float configLabelW = Fonts.SEMIBOLD.width(configLabel, 6.2f);
        float configContentW = 9.5f + 4.5f + configLabelW;
        float configOriginX = cx + (CONFIG_W - configContentW) / 2f;
        float midY = cyBtn + CONFIG_H / 2f;
        Icons.CONFIG.drawCentered(ctx, configOriginX + 4.75f, midY, 9.5f, Colors.lerp(Theme.TEXT_DIM, Theme.accent(), chv));
        Fonts.SEMIBOLD.drawCentered(ctx, configLabel, configOriginX + 14f, midY, 6.2f, Colors.lerp(Theme.TEXT_DIM, Theme.TEXT, chv));
    }

    private float hint(DrawContext ctx, float x, float cy, String key, String text) {
        float kw = Fonts.SEMIBOLD.width(key, 5.2f) + 8f;
        Render2D.rect(ctx, x, cy - 5f, kw, 10f, 3f, 0x10FFFFFF);
        Fonts.SEMIBOLD.drawCentered(ctx, key, x + 4f, cy, 5.2f, Theme.TEXT_DIM);
        return x + kw + 4f + Fonts.REGULAR.drawCentered(ctx, text, x + kw + 4f, cy, 5.6f, Theme.TEXT_MUTE);
    }

    private boolean anyOverlay() {
        for (ModuleCard card : visibleCards) if (card.hasOverlay()) return true;
        return false;
    }

    private void setCategory(Category cat) {
        if (cat == category && search.isBlank() && !themePage) return;
        themePage = false;
        category = cat;
        search = "";
        searchFocused = false;
        scroll.snap(0f);
        content.snap(0f).to(1f);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (closing) return true;
        mouseDown = true;
        float mx = toVirtualX(click.x()), my = toVirtualY(click.y());
        int button = click.button();

        if (anyOverlay()) {
            boolean consumed = false;
            for (ModuleCard card : visibleCards) if (card.overlayClicked(mx, my, button)) consumed = true;
            if (consumed) {
                ModuleManager.COLORS.click(1.05f);
                return true;
            }
        }

        if (button == 0 && overTheme(mx, my)) {
            ModuleManager.COLORS.click(1.12f);
            themePage = !themePage;
            search = "";
            searchFocused = false;
            scroll.snap(0);
            content.snap(0).to(1);
            return true;
        }

        if (button == 0 && overConfig(mx, my)) {
            ModuleManager.COLORS.click(1.12f);
            Config.save();
            mouseDown = false;
            dragging = false;
            for (ModuleCard card : visibleCards) card.mouseClicked(-1e4f, -1e4f, button);
            client.setScreen(new ConfigProfilesScreen(this));
            return true;
        }

        for (Category cat : Category.values()) {
            if (Widgets.inside(mx, my, tabsX() + 2f + cat.ordinal() * tabW(), tabsY(), tabW(), TABS_H)) {
                setCategory(cat);
                ModuleManager.COLORS.click(1.12f);
                return true;
            }
        }

        searchFocused = !themePage && Widgets.inside(mx, my, searchX(), searchY(), SEARCH_W, SEARCH_H);
        if (searchFocused) return true;

        boolean inBody = Widgets.inside(mx, my, bodyX(), bodyY(), bodyW(), bodyH());
        boolean handled = false;
        boolean toggled = false;
        for (ModuleCard card : visibleCards) {
            if (!handled && inBody) {
                boolean wasEnabled = card.module.isEnabled();
                if (card.mouseClicked(mx, my, button)) {
                    handled = true;
                    toggled = wasEnabled != card.module.isEnabled();
                    continue;
                }
            }
            card.mouseClicked(-1e4f, -1e4f, button);
        }
        if (handled) {
            if (!toggled) ModuleManager.COLORS.click(button == 0 ? 1f : .89f);
            return true;
        }

        boolean header = Widgets.inside(mx, my, panelX, panelY, W, BODY_Y - 3f);
        boolean footer = Widgets.inside(mx, my, panelX, footerY(), W, FOOTER_H);
        if (button == 0 && (header || footer)) {
            dragging = true;
            dragStartX = rawMouseX;
            dragStartY = rawMouseY;
            dragOffsetX = offsetX;
            dragOffsetY = offsetY;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(Click click) {
        mouseDown = false;
        dragging = false;
        for (ModuleCard card : cards.values()) card.mouseReleased();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (anyOverlay()) {
            for (ModuleCard card : visibleCards) card.scrollOverlay(vertical);
            return true;
        }
        float mx = toVirtualX(mouseX), my = toVirtualY(mouseY);
        if (Widgets.inside(mx, my, bodyX(), bodyY(), bodyW(), bodyH())) {
            float max = Math.max(0f, contentH - bodyH());
            scroll.to(clamp(scroll.target() - (float) vertical * 28f, 0f, max));
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int key = input.key();
        swallowChar = false;
        for (ModuleCard card : visibleCards) {
            if (card.keyPressed(key)) {
                swallowChar = true;
                return true;
            }
        }

        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (anyOverlay()) {
                for (ModuleCard card : visibleCards) card.overlayClicked(-1e4f, -1e4f, 0);
            } else if (!search.isEmpty()) {
                search = "";
                searchFocused = false;
            } else {
                close();
            }
            return true;
        }
        if (key == SomeVisualsClient.clickGuiKey() && !searchFocused) {
            close();
            return true;
        }
        if (key == GLFW.GLFW_KEY_BACKSPACE && !search.isEmpty()) {
            boolean ctrl = (input.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0;
            search = ctrl ? "" : search.substring(0, search.offsetByCodePoints(search.length(), -1));
            scroll.snap(0f);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER && searchFocused) {
            searchFocused = false;
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharInput input) {
        if (swallowChar) {
            swallowChar = false;
            return true;
        }
        if (themePage) return true;
        if (!input.isValidChar()) return false;
        if (search.length() >= 24) return true;
        search += input.asString();
        searchFocused = true;
        scroll.snap(0f);
        return true;
    }

    @Override
    public void close() {
        if (closing) return;
        Config.save();
        closing = true;
        dragging = false;
        open.to(0f);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private static float clamp(float v, float min, float max) {
        return max < min ? min : Math.max(min, Math.min(max, v));
    }
}
