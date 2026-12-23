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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class ClickGuiScreen extends Screen {

    private static final float W = 600f, H = 370f, RADIUS = 10f, MARGIN = 13f, SIDE = 118f;
    private static final float HEADER_Y = 12f, LOGO = 16f;
    private static final float TABS_Y = 79f, TABS_H = 21f;
    private static final float BODY_Y = 44f, FOOTER_H = 9f;
    private static final float SEARCH_W = 83f, SEARCH_H = 19f;
    private static final float COL_GAP = 5f, CARD_GAP = 5f;

    private enum Section {
        PLAYER("Player", "Игрок", "player"), VISUAL("Visual", "Визуал", "render"),
        WORLD("World", "Мир", "compass"), MISC("Misc", "Разное", "misc"),
        INTERFACE("Interface", "Интерфейс", "client"), THEME("Theme", "Тема", "settings"),
        SETTINGS("Settings", "Настройки", "settings");
        final String en, ru, icon;
        Section(String en, String ru, String icon) { this.en = en; this.ru = ru; this.icon = icon; }
        String title() { return ClickGuiText.text(en, ru); }
    }
    private static final List<Section> TABS = List.of(Section.PLAYER, Section.VISUAL, Section.WORLD, Section.MISC);
    private static final List<Section> CLIENT_TABS = List.of(Section.INTERFACE, Section.THEME, Section.SETTINGS);
    private static final List<Module> PLAYER = List.of(ModuleManager.AUTO_SPRINT, ModuleManager.FREE_LOOK, ModuleManager.ZOOM,
            ModuleManager.NO_HURT_CAM, ModuleManager.ITEM_SWAP, ModuleManager.ELYTRA_SWAP, ModuleManager.TAPE_MOUSE,
            ModuleManager.FAKE_PLAYER, ModuleManager.FAST_EXP);
    private static final List<Module> WORLD = List.of(ModuleManager.CUSTOM_WORLD, ModuleManager.ATMOSPHERE, ModuleManager.BRIGHT,
            ModuleManager.PARTICLES, ModuleManager.BLOCK_HIGHLIGHT);
    private static Section section = Section.PLAYER;
    private static float offsetX, offsetY;

    private final Anim open = new Anim(0f, 10f);
    private boolean closing;

    private float uiScale = 1f, appliedScale = -1f, animScale = 1f, panelX, panelY;
    private float rawMouseX, rawMouseY;
    private boolean mouseDown, pointer, ibeam, swallowChar;

    private int filter;
    private boolean boundOnly;


    private final Map<Module, ModuleCard> cards = new HashMap<>();
    private final Anim scroll = new Anim(16f);
    private final Anim content = new Anim(0f, 9f);
    private final Anim navPosition = new Anim(19f);
    private final Anim navOpacity = new Anim(16f);
    private float lastNavRow = Float.NaN;
    private float contentH;
    private List<ModuleCard> visibleCards = List.of();

    private String search = "";
    private boolean searchFocused;
    private final Anim searchFocus = new Anim(14f);
    private final Anim searchHover = new Anim(14f);
    private static final float CONFIG_W = 102f, CONFIG_H = 21f;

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
        return panelX + SIDE + MARGIN;
    }

    private float bodyW() {
        return W - SIDE - MARGIN * 2f;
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
        return panelX + 8;
    }

    private float searchY() {
        return panelY + 38;
    }

    private float tabsX() {
        return panelX + 8;
    }

    private float tabsY() {
        return panelY + TABS_Y;
    }

    private float tabW() {
        return SIDE - 16;
    }

    private float footerY() {
        return panelY + H - FOOTER_H;
    }

    private boolean settingsPage() { return search.isBlank() && (section == Section.THEME || section == Section.SETTINGS); }

    private float configX() {
        return tabsX();
    }

    private float configY() {
        return panelY + 178;
    }

    private boolean overConfig(float mx, float my) {
        return Widgets.inside(mx, my, configX(), configY(), CONFIG_W, CONFIG_H);
    }

    private void updateLayout() {
        if (!mouseDown || appliedScale < 0) appliedScale = settings().scale.get();
        Window window = client.getWindow();
        float guiScale = window.getScaleFactor();
        float desired = Math.max(.5f, window.getFramebufferHeight() / 1080f * 2.54f) * appliedScale;
        float fit = Math.max(.05f, Math.min((width - 12f) / W, (height - 12f) / H));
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
            Render2D.gradientV(ctx, 0, 0, width, height, 0, Colors.withAlpha(0xFF090909, dim * 0.55f), Colors.withAlpha(0xFF090909, dim));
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
        drawNavSelection(ctx);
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
                && Render2D.blur(ctx, x, y, W, H, RADIUS, Colors.withAlpha(0xFF181818, settings().glass.get()));
        Render2D.gradientV(ctx, x, y, W, H, RADIUS, glass ? 0xDB111111 : 0xFC101010, 0xFC080808);
        Render2D.rect(ctx, x, y, SIDE, H, RADIUS, 0xFF0B0B0B);
        Render2D.rect(ctx, x + SIDE - RADIUS, y, RADIUS, H, 0, 0xFF0B0B0B);
    }

    private void drawHeader(DrawContext ctx, float mx, float my) {
        float lx = panelX + MARGIN, ly = panelY + HEADER_Y;

        ClientLogo.draw(ctx, lx, ly, LOGO);
        Fonts.SEMIBOLD.drawCentered(ctx, "Some Visuals", lx + LOGO + 6, ly + 5, 9.2f, Theme.TEXT);
        Fonts.REGULAR.drawCentered(ctx, "Minecraft · 1.21.11", lx + LOGO + 6, ly + 13, 5.7f, Theme.TEXT_DIM);

        var modules = sectionModules();
        String title = search.isBlank() ? section.title() : ClickGuiText.text("Search", "Поиск");
        Fonts.SEMIBOLD.drawCentered(ctx, title, bodyX(), panelY + 20, 13, Theme.TEXT);
        long active = modules.stream().filter(Module::isEnabled).count();
        if (!settingsPage()) Fonts.REGULAR.drawCentered(ctx, ClickGuiText.text("Enabled ", "Включено ") + active
                + ClickGuiText.text(" of ", " из ") + modules.size(), bodyX(), panelY + 32, 6.4f, Theme.TEXT_DIM);
        drawFilters(ctx, mx, my);

        float sx = searchX(), sy = searchY();
        boolean over = Widgets.inside(mx, my, sx, sy, SEARCH_W, SEARCH_H);
        if (over) ibeam = true;
        float f = searchFocus.to(searchFocused).get();
        float hv = searchHover.to(over).get();
        float r = SEARCH_H / 2f;

        Render2D.rect(ctx, sx, sy, SEARCH_W, SEARCH_H, 6, Colors.lerp(0x0DFFFFFF, 0x20FFFFFF, Math.max(hv, f)));
        if (f > .01f) Render2D.outline(ctx, sx, sy, SEARCH_W, SEARCH_H, 6, .6f, Colors.fade(0xFFBBBBBB, f * .55f));
        Icons.SEARCH.drawCentered(ctx, sx + 10f, sy + r, 8f, Theme.TEXT_DIM);

        float textX = sx + 17f, maxW = SEARCH_W - 22f;
        if (search.isEmpty()) {
             Fonts.REGULAR.drawCentered(ctx, ClickGuiText.text("Search", "Поиск"), textX, sy + r, 6.2f, Theme.TEXT_MUTE);
             if (!searchFocused) {
                 Render2D.rect(ctx, sx + SEARCH_W - 13, sy + 5.5f, 9, 8, 2.5f, 0x16FFFFFF);
                 Fonts.REGULAR.drawCentered(ctx, "/", sx + SEARCH_W - 10, sy + r, 5.2f, Theme.TEXT_DIM);
             }
        } else {
            Fonts.REGULAR.drawCentered(ctx, Fonts.REGULAR.trim(search, 6.2f, maxW), textX, sy + r, 6.2f, Theme.TEXT);
        }
        if (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0) {
            float caret = textX + Math.min(Fonts.REGULAR.width(search, 6.2f), maxW) + 0.8f;
            Render2D.rect(ctx, caret, sy + r - 4f, 0.8f, 8f, 0.4f, Theme.TEXT);
        }
        float kx = sx + SEARCH_W + 3;
        boolean keysOver = Widgets.inside(mx, my, kx, sy, 16, SEARCH_H);
        if (keysOver) pointer = true;
        Render2D.rect(ctx, kx, sy, 16, SEARCH_H, 5.5f, boundOnly ? 0xFF3B3B3B : keysOver ? 0xFF222222 : 0xFF151515);
        Icons.KEYBOARD.drawCentered(ctx, kx + 8, sy + r, 9, boundOnly || keysOver ? Theme.TEXT : Theme.TEXT_DIM);
    }

    private void drawTabs(DrawContext ctx, float mx, float my) {
        Fonts.SEMIBOLD.drawCentered(ctx, ClickGuiText.text("Modules", "Модули"), tabsX() + 6, tabsY() - 8, 5.8f, Theme.TEXT_DIM);
        for (int i = 0; i < TABS.size(); i++) {
            Section tab = TABS.get(i);
            float y = tabsY() + i * TABS_H;
            boolean over = Widgets.inside(mx, my, tabsX(), y, tabW(), TABS_H);
            sideRow(ctx, y, Icons.get(tab.icon), tab.title(), over, search.isBlank() && section == tab);
            String count = Long.toString(modules(tab).stream().filter(Module::isEnabled).count());
            Fonts.REGULAR.drawCentered(ctx, count, tabsX() + tabW() - 7 - Fonts.REGULAR.width(count, 5.7f), y + TABS_H / 2, 5.7f, Theme.TEXT_DIM);
        }
    }

    private void drawNavSelection(DrawContext ctx) {
        int main = TABS.indexOf(section), clientTab = CLIENT_TABS.indexOf(section);
        float row = main >= 0 ? tabsY() - panelY + main * TABS_H : configY() - panelY + (clientTab + 1) * TABS_H;
        if (Float.isNaN(lastNavRow)) navPosition.snap(row);
        lastNavRow = row;
        float y = panelY + navPosition.to(row).get();
        float alpha = navOpacity.to(search.isBlank()).get();
        if (alpha < .01f) return;
        Render2D.gradientH(ctx, tabsX(), y, tabW(), TABS_H - 1, 6, Colors.fade(0xFF262626, alpha), Colors.fade(0xFF151515, alpha));
        Render2D.shadow(ctx, tabsX() + 2.5f, y + 6, 1, 9, .5f, 4, Colors.fade(0xAAFFFFFF, alpha));
        Render2D.rect(ctx, tabsX() + 2.5f, y + 6, 1, 9, .5f, Colors.fade(0xFFF4F4F4, alpha));
    }

    private final Map<String, Anim> navInk = new HashMap<>();

    private void sideRow(DrawContext ctx, float y, com.somevisuals.client.render.icon.Icon icon, String label, boolean over, boolean selected) {
        if (over) pointer = true;
        float emphasis = navInk.computeIfAbsent(label, key -> new Anim(selected ? 1f : 0f, 17f)).to(selected ? 1 : over ? .58f : 0).get();
        if (!selected && emphasis > .01f) Render2D.rect(ctx, tabsX(), y, tabW(), TABS_H - 1, 6, Colors.fade(0x10FFFFFF, emphasis));
        int color = Colors.lerp(Theme.TEXT_DIM, Theme.TEXT, emphasis);
        icon.drawCentered(ctx, tabsX() + 12, y + TABS_H / 2, 8, color);
        Fonts.SEMIBOLD.drawCentered(ctx, label, tabsX() + 23, y + TABS_H / 2, 7.1f, color);
    }

    private float filterX() { return panelX + W - MARGIN - 81; }
    private float filterY() { return panelY + 16; }

    private void drawFilters(DrawContext ctx, float mx, float my) {
        if (settingsPage()) return;
        float px = filterX() - 107, py = filterY();
        boolean overProfile = Widgets.inside(mx, my, px, py, 80, 18);
        boolean overReset = Widgets.inside(mx, my, px + 85, py, 18, 18);
        if (overProfile || overReset) pointer = true;
        Render2D.rect(ctx, px, py, 80, 18, 6, overProfile ? 0xFF222222 : 0xFF171717);
        Render2D.outline(ctx, px, py, 80, 18, 6, .45f, 0x18FFFFFF);
        String profile = Config.activeProfile();
        if (profile.isBlank()) profile = ClickGuiText.text("Default profile", "Стандартный профиль");
        Fonts.REGULAR.drawCentered(ctx, Fonts.REGULAR.trim(profile, 6.2f, 68), px + 7, py + 9, 6.2f, Theme.TEXT_DIM);
        Render2D.rect(ctx, px + 85, py, 18, 18, 6, overReset ? 0xFF242424 : 0xFF171717);
        Fonts.REGULAR.drawCentered(ctx, "↻", px + 90, py + 9, 8f, Theme.TEXT_DIM);
        Render2D.rect(ctx, filterX(), filterY(), 81, 18, 6, 0xFF171717);
        String[] labels = {ClickGuiText.text("All", "Все"), ClickGuiText.text("On", "Вкл"), ClickGuiText.text("Off", "Выкл")};
        for (int i = 0; i < labels.length; i++) {
            float x = filterX() + i * 27;
            boolean over = Widgets.inside(mx, my, x, filterY(), 27, 18);
            if (over) pointer = true;
            if (i == filter || over) Render2D.rect(ctx, x + 1.5f, filterY() + 1.5f, 24, 15, 5, i == filter ? 0xFF444444 : 0x19FFFFFF);
            String label = labels[i];
            Fonts.SEMIBOLD.drawCentered(ctx, label, x + (27 - Fonts.SEMIBOLD.width(label, 6.3f)) / 2, filterY() + 9, 6.3f,
                    i == filter || over ? Theme.TEXT : Theme.TEXT_DIM);
        }
    }

    private List<Module> filteredModules() {
        var modules = sectionModules();
        if (settingsPage()) return modules;
        return modules.stream().filter(mod -> (filter == 0 || mod.isEnabled() == (filter == 1))
                && (!boundOnly || mod.getKey() != GLFW.GLFW_KEY_UNKNOWN)).toList();
    }

    private List<Module> sectionModules() {
        if (search.isBlank()) return modules(section);
        String q = search.toLowerCase(Locale.ROOT).trim();
        return ModuleManager.all().stream()
                .filter(mod -> mod.getName().toLowerCase(Locale.ROOT).contains(q)
                        || ClickGuiText.module(mod.getName()).toLowerCase(Locale.ROOT).contains(q)
                        || mod.getDescription().toLowerCase(Locale.ROOT).contains(q))
                .toList();
    }

    private static List<Module> modules(Section tab) {
        return switch (tab) {
            case PLAYER -> PLAYER;
            case VISUAL -> ModuleManager.byCategory(Category.VISUALS).stream().filter(m -> !WORLD.contains(m)).toList();
            case WORLD -> WORLD;
            case MISC -> ModuleManager.byCategory(Category.UTILITIES).stream().filter(m -> !PLAYER.contains(m)).toList();
            case INTERFACE -> ModuleManager.byCategory(Category.HUD).stream().filter(m -> m != ModuleManager.CLICK_GUI).toList();
            case THEME -> List.of(ModuleManager.COLORS);
            case SETTINGS -> List.of(ModuleManager.CLICK_GUI);
        };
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
        (searching ? Icons.SEARCH : Icons.get(section.icon)).drawCentered(ctx, cx, cy - 4f, 16f, Theme.TEXT_MUTE);

        String title = searching || filter != 0 || boundOnly ? ClickGuiText.text("No results", "Ничего не найдено") : ClickGuiText.text("No modules", "Здесь пока пусто");
        String sub = boundOnly ? ClickGuiText.text("Turn off the bind filter", "Отключи фильтр биндов")
                : filter != 0 ? ClickGuiText.text("Try All", "Попробуй фильтр «Все»")
                : searching ? ClickGuiText.text("Try another query", "Попробуй другой запрос") : section.title();
        Fonts.SEMIBOLD.drawCentered(ctx, title, cx - Fonts.SEMIBOLD.width(title, 7.4f) / 2f, cy + 24f, 7.4f, Theme.TEXT_DIM);
        Fonts.REGULAR.drawCentered(ctx, sub, cx - Fonts.REGULAR.width(sub, 6f) / 2f, cy + 35f, 6f, Theme.TEXT_MUTE);
    }

    private void drawFooter(DrawContext ctx, float mx, float my) {
        Fonts.SEMIBOLD.drawCentered(ctx, ClickGuiText.text("Client", "Клиент"), tabsX() + 6, configY() - 8, 5.8f, Theme.TEXT_DIM);
        sideRow(ctx, configY(), Icons.CONFIG, ClickGuiText.text("Configs", "Конфиги"), overConfig(mx, my), false);
        for (int i = 0; i < CLIENT_TABS.size(); i++) {
            Section tab = CLIENT_TABS.get(i);
            float row = configY() + (i + 1) * TABS_H;
            sideRow(ctx, row, Icons.get(tab.icon), tab.title(), Widgets.inside(mx, my, configX(), row, CONFIG_W, CONFIG_H),
                    search.isBlank() && section == tab);
        }
        float y = panelY + H - 25;
        if (client.player != null) com.somevisuals.client.hud.HudDraw.head(ctx, client.player, tabsX() + 4, y, 16);
        String user = com.somevisuals.client.utility.StreamerPrivacy.name(client.getSession().getUsername());
        Fonts.SEMIBOLD.drawCentered(ctx, Fonts.SEMIBOLD.trim(user, 7.4f, 48), tabsX() + 27, y + 5, 7.4f, Theme.TEXT);
        String profile = Config.activeProfile();
        if (profile.isBlank()) profile = ClickGuiText.text("Default profile", "Стандартный профиль");
        Fonts.REGULAR.drawCentered(ctx, Fonts.REGULAR.trim(profile, 5.8f, 48), tabsX() + 27, y + 13, 5.8f, Theme.TEXT_DIM);
        boolean langOver = Widgets.inside(mx, my, tabsX() + 76, y, 26, 16);
        if (langOver) pointer = true;
        Render2D.rect(ctx, tabsX() + 76, y, 26, 16, 5, langOver ? 0xFF272727 : 0xFF171717);
        Fonts.SEMIBOLD.drawCentered(ctx, ClickGuiText.text("EN", "RU"), tabsX() + 84.5f, y + 8, 6f, Theme.TEXT_DIM);
    }

    private boolean anyOverlay() {
        for (ModuleCard card : visibleCards) if (card.hasOverlay()) return true;
        return false;
    }

    private void setSection(Section tab) {
        if (tab == section && search.isBlank()) return;
        section = tab;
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

        if (button == 0 && (overConfig(mx, my) || !settingsPage() && Widgets.inside(mx, my, filterX() - 107, filterY(), 80, 18))) {
            ModuleManager.COLORS.click(1.12f);
            Config.save();
            mouseDown = false;
            dragging = false;
            for (ModuleCard card : visibleCards) card.mouseClicked(-1e4f, -1e4f, button);
            client.setScreen(new ConfigProfilesScreen(this));
            return true;
        }

        if (button == 0 && Widgets.inside(mx, my, tabsX() + 76, panelY + H - 25, 26, 16)) {
            settings().russian.set(!settings().russian.get());
            Config.changed();
            return true;
        }
        if (button == 0 && !settingsPage() && Widgets.inside(mx, my, filterX() - 22, filterY(), 18, 18)) {
            filter = 0;
            boundOnly = false;
            search = "";
            searchFocused = false;
            scroll.snap(0);
            return true;
        }
        if (button == 0 && !settingsPage() && Widgets.inside(mx, my, filterX(), filterY(), 81, 18)) {
            filter = Math.min(2, (int) ((mx - filterX()) / 27));
            scroll.snap(0);
            return true;
        }
        for (int i = 0; i < TABS.size(); i++) {
            if (button == 0 && Widgets.inside(mx, my, tabsX(), tabsY() + i * TABS_H, tabW(), TABS_H)) {
                setSection(TABS.get(i));
                ModuleManager.COLORS.click(1.12f);
                return true;
            }
        }

        if (button == 0) {
            for (int i = 0; i < CLIENT_TABS.size(); i++) if (Widgets.inside(mx, my, configX(), configY() + (i + 1) * TABS_H, CONFIG_W, CONFIG_H)) {
                setSection(CLIENT_TABS.get(i));
                ModuleManager.COLORS.click(1.12f);
                return true;
            }
            if (Widgets.inside(mx, my, searchX() + SEARCH_W + 3, searchY(), 16, SEARCH_H)) {
                boundOnly = !boundOnly;
                if (settingsPage()) setSection(Section.PLAYER);
                scroll.snap(0);
                return true;
            }
        }
        searchFocused = Widgets.inside(mx, my, searchX(), searchY(), SEARCH_W, SEARCH_H);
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
            } else if (searchFocused || !search.isEmpty()) {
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
        if (key == GLFW.GLFW_KEY_SLASH && !searchFocused && !anyOverlay()) {
            searchFocused = true;
            swallowChar = true;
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
        if (settingsPage() && !searchFocused) return true;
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
