package com.somevisuals.client.gui;

import com.somevisuals.client.Config;
import com.somevisuals.client.ConfigProfiles;
import com.somevisuals.client.SomeVisualsClient;
import com.somevisuals.client.module.ModuleManager;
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

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class ConfigProfilesScreen extends Screen {

    private static final float W = 420f, H = 286f, RADIUS = 10f, MARGIN = 13f;
    private static final float CONTENT_Y = 47f, CONTENT_H = 190f;

    private static final float LIST_X = MARGIN, LIST_Y = CONTENT_Y, LIST_W = 212f, LIST_H = CONTENT_H;
    private static final float ROW_H = 26f, ROW_STEP = 30f, ROW_GAP = ROW_STEP - ROW_H;
    private static final float ROW_AREA_X = LIST_X + 7f, ROW_AREA_W = LIST_W - 14f;
    private static final float ROW_AREA_Y = LIST_Y + 28f, ROW_AREA_H = LIST_H - 36f;

    private static final float DETAIL_X = 231f, DETAIL_Y = CONTENT_Y, DETAIL_W = 176f, DETAIL_H = CONTENT_H;
    private static final float INNER_X = DETAIL_X + 11f, INNER_W = DETAIL_W - 22f;
    private static final float FIELD_Y = CONTENT_Y + 21f, FIELD_H = 25f;
    private static final float STATUS_CY = CONTENT_Y + 54f;
    private static final float SAVE_Y = CONTENT_Y + 65f, SAVE_H = 26f;
    private static final float SMALL_Y = CONTENT_Y + 97f, SMALL_H = 23f, SMALL_W = (INNER_W - 6f) / 2f;
    private static final float DELETE_X = INNER_X + SMALL_W + 6f;
    private static final float FOLDER_Y = CONTENT_Y + 126f;
    private static final float PATH_CY = CONTENT_Y + 156.5f;
    private static final float INFO_CY = CONTENT_Y + 166.5f, NOTE_Y = CONTENT_Y + 175.5f, NOTE_STEP = 8.2f;

    private static final float BACK_X = W - MARGIN - 78f, BACK_Y = 248f, BACK_W = 78f, BACK_H = 24f;

    private static final float DIALOG_W = 256f, DIALOG_H = 114f, DIALOG_BTN_W = 110f, DIALOG_BTN_H = 24f;
    private static final int MAX_NAME = 40;

    private static final int STYLE_PRIMARY = 0, STYLE_SECONDARY = 1, STYLE_DANGER = 2;
    private static final int TONE_NEUTRAL = 0, TONE_OK = 1, TONE_ERROR = 2;

    private final Screen parent;
    private final Anim open = new Anim(0f, 9f).to(1f);
    private final Map<String, Anim> hovers = new HashMap<>();
    private final Anim scrollY = new Anim(16f);

    private List<String> profiles = List.of();
    private String input = "", selected = "", active = "";
    private int cursor, anchor = -1, firstRow;
    private boolean nameFocused, draggingInput;
    private long blinkStart = System.nanoTime();
    private String lastRowClick = "";
    private long lastRowClickAt;

    private String status = "";
    private int statusTone = TONE_NEUTRAL;
    private Dialog dialog;
    private long dialogOpenedAt;

    private float uiScale = 1f, panelX, panelY;
    private boolean pointer, ibeam;

    ConfigProfilesScreen(Screen parent) {
        super(Text.literal("Configs"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        layout();
        refreshProfiles();
        active = Config.activeProfile();
        clampScroll();
    }

    private void layout() {
        if (client == null) return;
        Window window = client.getWindow();
        float guiScale = Math.max(1f, window.getScaleFactor());
        float desired = Math.max(1f, window.getFramebufferHeight() / 1080f * 2f) * ModuleManager.CLICK_GUI.scale.get();
        float fit = Math.min((width - 12f) / W, (height - 12f) / H);
        uiScale = Math.max(0.1f, Math.min(desired / guiScale, fit));
        Render2D.setPixelScale(guiScale * uiScale);
        float vw = width / uiScale, vh = height / uiScale;
        panelX = Render2D.snap((vw - W) / 2f);
        panelY = Render2D.snap((vh - H) / 2f);
    }

    private int visibleRows() {
        return (int) ((ROW_AREA_H + ROW_GAP) / ROW_STEP);
    }

    private int maxFirstRow() {
        return Math.max(0, profiles.size() - visibleRows());
    }

    private void clampScroll() {
        firstRow = Math.clamp(firstRow, 0, maxFirstRow());
        float max = maxFirstRow() * ROW_STEP;
        if (scrollY.target() > max) scrollY.to(max);
        if (scrollY.get() > max) scrollY.snap(max);
    }

    private void refreshProfiles() {
        try {
            profiles = ConfigProfiles.list();
        } catch (IOException e) {
            profiles = List.of();
            setStatus("Не удалось прочитать список профилей", TONE_ERROR);
        }
        clampScroll();
    }

    private void reveal(String name) {
        int index = profiles.indexOf(name);
        if (index < 0) return;
        int visible = visibleRows();
        if (index < firstRow) firstRow = index;
        if (index >= firstRow + visible) firstRow = index - visible + 1;
        firstRow = Math.clamp(firstRow, 0, maxFirstRow());
        scrollY.to(firstRow * ROW_STEP);
    }

    private String canonical(String name) {
        if (name == null || name.isEmpty()) return null;
        for (String profile : profiles) {
            if (profile.equalsIgnoreCase(name)) return profile;
        }
        return null;
    }

    private void setStatus(String text, int tone) {
        status = text == null ? "" : text;
        statusTone = tone;
    }

    private float hover(String id, boolean over) {
        return hovers.computeIfAbsent(id, k -> new Anim(14f)).to(over).get();
    }

    private static void clickSound(float pitch) {
        ModuleManager.COLORS.click(pitch);
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        if (client.world == null) renderPanoramaBackground(ctx, delta);
        float prev = Render2D.alpha();
        Render2D.setAlpha(1f);
        Render2D.gradientV(ctx, 0, 0, width, height, 0, 0x9905060A, 0xCC05060A);
        Render2D.setAlpha(prev);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        layout();
        float ease = Anim.easeOutCubic(open.get());
        float mx = mouseX / uiScale - panelX, my = mouseY / uiScale - panelY;
        pointer = false;
        ibeam = false;

        Matrix3x2fStack m = ctx.getMatrices();
        m.pushMatrix();
        m.scale(uiScale, uiScale);
        float cx = panelX + W / 2f, cy = panelY + H / 2f;
        float scale = 0.975f + 0.025f * ease;
        m.translate(cx, cy);
        m.scale(scale, scale);
        m.translate(-cx, -cy);
        Render2D.setAlpha(ease);

        drawWindow(ctx);
        drawHeader(ctx);
        drawList(ctx, mx, my);
        drawDetails(ctx, mx, my);
        drawFooter(ctx, mx, my);
        if (dialog != null) drawDialog(ctx, mx, my);

        Render2D.setAlpha(1f);
        m.popMatrix();

        if (ibeam) ctx.setCursor(StandardCursors.IBEAM);
        else if (pointer) ctx.setCursor(StandardCursors.POINTING_HAND);
    }

    private void drawWindow(DrawContext ctx) {
        float x = panelX, y = panelY;
        Render2D.shadow(ctx, x, y, W, H, RADIUS, 22f, 0x85000000);
        Render2D.gradientV(ctx, x, y, W, H, RADIUS, 0xF5111218, 0xF50B0C10);
        Render2D.rect(ctx, x, y, W, H, RADIUS, Theme.interfaceSurface(0xA3101118));
        Render2D.outlineGradientV(ctx, x, y, W, H, RADIUS, .8f, 0x36C7DCFA, 0x1491A9C9);
    }

    private void drawHeader(DrawContext ctx) {
        float tileX = panelX + MARGIN, tileY = panelY + 11f, tile = 24f;
        Render2D.rect(ctx, tileX, tileY, tile, tile, 7.5f, Theme.accent(.15f));
        Render2D.outline(ctx, tileX, tileY, tile, tile, 7.5f, .8f, Theme.accent(.34f));
        Icons.CONFIG.drawCentered(ctx, tileX + tile / 2f, tileY + tile / 2f, 12.5f, Theme.accent());

        Fonts.SEMIBOLD.drawCentered(ctx, ClickGuiText.text("Configs", "Конфиги"), panelX + 46f, panelY + 20f, 9.2f, Theme.TEXT);
        Fonts.REGULAR.drawCentered(ctx, ClickGuiText.text("Theme, functions, settings, binds and HUD", "Тема, функции, настройки, бинды и HUD"),
                panelX + 46f, panelY + 31f, 6.2f, Theme.TEXT_DIM);

        boolean hasActive = !active.isEmpty();
        String chipText = hasActive
                ? ClickGuiText.text("Active: ", "Активный: ") + active
                : ClickGuiText.text("No active profile", "Активный профиль не выбран");
        chipText = Fonts.REGULAR.trim(chipText, 6.2f, 140f);
        float chipW = Fonts.REGULAR.width(chipText, 6.2f) + 25f, chipH = 20f;
        float chipX = panelX + W - MARGIN - chipW, chipY = panelY + 14f;
        Render2D.rect(ctx, chipX, chipY, chipW, chipH, chipH / 2f, hasActive ? Theme.accent(.11f) : 0x0DFFFFFF);
        Render2D.outline(ctx, chipX, chipY, chipW, chipH, chipH / 2f, .7f, hasActive ? Theme.accent(.32f) : 0x16FFFFFF);
        Render2D.circle(ctx, chipX + 10f, chipY + chipH / 2f, 2.4f, hasActive ? Theme.accent() : Theme.TEXT_MUTE);
        Fonts.REGULAR.drawCentered(ctx, chipText, chipX + 17f, chipY + chipH / 2f, 6.2f, hasActive ? Theme.TEXT : Theme.TEXT_DIM);

        Render2D.rect(ctx, panelX + MARGIN, panelY + 41f, W - MARGIN * 2f, 0.7f, 0.35f, 0x10FFFFFF);
    }

    private void subPanel(DrawContext ctx, float x, float y, float w, float h) {
        Render2D.rect(ctx, panelX + x, panelY + y, w, h, 8f, Theme.interfaceSurface(0x7D12141B));
        Render2D.outline(ctx, panelX + x, panelY + y, w, h, 8f, .7f, 0x14FFFFFF);
    }

    private void drawList(DrawContext ctx, float mx, float my) {
        subPanel(ctx, LIST_X, LIST_Y, LIST_W, LIST_H);

        Fonts.SEMIBOLD.drawCentered(ctx, ClickGuiText.text("Profiles", "Профили"), panelX + LIST_X + 11f, panelY + LIST_Y + 13f, 6.4f, Theme.TEXT_DIM);
        String count = String.valueOf(profiles.size());
        Fonts.SEMIBOLD.drawCentered(ctx, count, panelX + LIST_X + LIST_W - 11f - Fonts.SEMIBOLD.width(count, 5.8f),
                panelY + LIST_Y + 13f, 5.8f, Theme.TEXT_MUTE);
        Render2D.rect(ctx, panelX + LIST_X + 8f, panelY + LIST_Y + 23.5f, LIST_W - 16f, 0.6f, 0.3f, 0x0CFFFFFF);

        float vx = panelX + ROW_AREA_X, vy = panelY + ROW_AREA_Y;
        boolean overArea = dialog == null && Widgets.inside(mx, my, ROW_AREA_X, ROW_AREA_Y, ROW_AREA_W, ROW_AREA_H);

        Render2D.pushScissor(ctx, vx, vy, ROW_AREA_W, ROW_AREA_H);
        if (profiles.isEmpty()) {
            float cx = vx + ROW_AREA_W / 2f, cy = vy + ROW_AREA_H / 2f - 14f;
            Render2D.circle(ctx, cx, cy, 17f, 0x0AFFFFFF);
            Render2D.circleOutline(ctx, cx, cy, 17f, .8f, 0x12FFFFFF);
            Icons.CONFIG.drawCentered(ctx, cx, cy, 14f, Theme.TEXT_MUTE);
            String title = ClickGuiText.text("No profiles yet", "Пока нет профилей");
            Fonts.SEMIBOLD.drawCentered(ctx, title, cx - Fonts.SEMIBOLD.width(title, 6.8f) / 2f, cy + 28f, 6.8f, Theme.TEXT_DIM);
            String sub = ClickGuiText.text("Enter a name on the right", "Введи имя справа и нажми «Сохранить»");
            Fonts.REGULAR.drawCentered(ctx, sub, cx - Fonts.REGULAR.width(sub, 5.4f) / 2f, cy + 39f, 5.4f, Theme.TEXT_MUTE);
        } else {
            float scroll = scrollY.get();
            for (int i = 0; i < profiles.size(); i++) {
                String name = profiles.get(i);
                float ry = vy + i * ROW_STEP - scroll;
                if (ry + ROW_H < vy - 2f || ry > vy + ROW_AREA_H + 2f) continue;
                boolean hovered = overArea && Widgets.inside(mx, my, ROW_AREA_X, ry, ROW_AREA_W, ROW_H);
                float hv = hover("row:" + name, hovered);
                boolean isActive = name.equals(active);
                boolean isSelected = name.equals(selected);

                int bg = isActive ? Theme.accent(.14f) : isSelected ? 0x18FFFFFF : Colors.lerp(0x07FFFFFF, 0x13FFFFFF, hv);
                Render2D.rect(ctx, vx, ry, ROW_AREA_W, ROW_H, 7f, bg);
                if (isActive) Render2D.outline(ctx, vx, ry, ROW_AREA_W, ROW_H, 7f, .8f, Theme.accent(.55f));
                else if (isSelected) Render2D.outline(ctx, vx, ry, ROW_AREA_W, ROW_H, 7f, .8f, Theme.accent(.34f));
                else if (hv > .02f) Render2D.outline(ctx, vx, ry, ROW_AREA_W, ROW_H, 7f, .7f, Colors.withAlpha(0xFFFFFF, .07f * hv));

                float nameMax = ROW_AREA_W - 20f;
                if (isActive) {
                    String badge = ClickGuiText.text("active", "активный");
                    float bw = Fonts.SEMIBOLD.width(badge, 5.2f) + 12f;
                    float bx = vx + ROW_AREA_W - 7f - bw, by = ry + (ROW_H - 13f) / 2f;
                    Render2D.rect(ctx, bx, by, bw, 13f, 6.5f, Theme.accent(.2f));
                    Fonts.SEMIBOLD.drawCentered(ctx, badge, bx + 6f, ry + ROW_H / 2f, 5.2f, Theme.accent());
                    nameMax -= bw + 6f;
                }
                String shown = Fonts.SEMIBOLD.trim(name, 7f, nameMax);
                int textColor = isActive || isSelected ? Theme.TEXT : Colors.lerp(Theme.TEXT_DIM, Theme.TEXT, hv);
                Fonts.SEMIBOLD.drawCentered(ctx, shown, vx + 10f, ry + ROW_H / 2f, 7f, textColor);
                if (hovered) pointer = true;
            }
        }
        Render2D.popScissor(ctx);

        if (profiles.size() > visibleRows()) {
            float contentH = profiles.size() * ROW_STEP - ROW_GAP;
            float thumbH = Math.max(16f, ROW_AREA_H * ROW_AREA_H / contentH);
            int max = maxFirstRow();
            float progress = max == 0 ? 0f : Math.min(1f, Math.max(0f, scrollY.get() / (max * ROW_STEP)));
            float thumbY = vy + (ROW_AREA_H - thumbH) * progress;
            Render2D.rect(ctx, vx + ROW_AREA_W + 2f, thumbY, 2f, thumbH, 1f, 0x26FFFFFF);
        }
    }

    private void drawDetails(DrawContext ctx, float mx, float my) {
        subPanel(ctx, DETAIL_X, DETAIL_Y, DETAIL_W, DETAIL_H);
        boolean noDialog = dialog == null;

        Fonts.SEMIBOLD.drawCentered(ctx, ClickGuiText.text("Profile name", "Имя профиля"), panelX + INNER_X, panelY + CONTENT_Y + 12f, 6.2f, Theme.TEXT_DIM);

        float fx = panelX + INNER_X, fy = panelY + FIELD_Y;
        boolean fieldHovered = noDialog && Widgets.inside(mx, my, INNER_X, FIELD_Y, INNER_W, FIELD_H);
        if (fieldHovered) ibeam = true;
        float fh = hover("field", fieldHovered);
        Render2D.rect(ctx, fx, fy, INNER_W, FIELD_H, 6f, Theme.interfaceSurface(nameFocused ? 0xFF1C2432 : Colors.lerp(0xFF151922, 0xFF1A1F2B, fh)));
        Render2D.outline(ctx, fx, fy, INNER_W, FIELD_H, 6f, .8f,
                nameFocused ? Theme.accent(.72f) : Colors.lerp(0x22FFFFFF, 0x3AFFFFFF, fh));
        float textCy = fy + FIELD_H / 2f;
        if (input.isEmpty()) {
            Fonts.REGULAR.drawCentered(ctx, ClickGuiText.text("For example, PvP", "Например, PvP"), fx + 9f, textCy, 7f, Theme.TEXT_MUTE);
        } else {
            float offset = inputOffset();
            Render2D.pushScissor(ctx, fx + 8f, fy + 1f, INNER_W - 16f, FIELD_H - 2f);
            if (hasSelection()) {
                float x1 = Fonts.REGULAR.width(input.substring(0, selStart()), 7f);
                float x2 = Fonts.REGULAR.width(input.substring(0, selEnd()), 7f);
                Render2D.rect(ctx, fx + 9f - offset + x1, fy + 6f, Math.max(1.5f, x2 - x1), 13f, 2.5f, Theme.accent(.32f));
            }
            Fonts.REGULAR.drawCentered(ctx, input, fx + 9f - offset, textCy, 7f, Theme.TEXT);
            if (nameFocused && (System.nanoTime() - blinkStart) / 500_000_000L % 2 == 0) {
                float caret = fx + 9f - offset + Fonts.REGULAR.width(input.substring(0, cursor), 7f);
                Render2D.rect(ctx, caret, fy + 7f, .8f, 11f, .4f, Theme.accent());
            }
            Render2D.popScissor(ctx);
        }

        String statusLine = status.isEmpty()
                ? ClickGuiText.text("Up to 40 letters, digits, space, - and _", "До 40 символов: буквы, цифры, пробел, - и _")
                : status;
        int statusColor = status.isEmpty() ? Theme.TEXT_MUTE
                : statusTone == TONE_ERROR ? 0xFFFF9B95 : statusTone == TONE_OK ? 0xFF8FE0B0 : Theme.TEXT_DIM;
        Fonts.REGULAR.drawCentered(ctx, Fonts.REGULAR.trim(statusLine, 5.6f, INNER_W), panelX + INNER_X, panelY + STATUS_CY, 5.6f, statusColor);

        boolean existing = canonical(input.strip()) != null;
        float saveHover = hover("save", noDialog && Widgets.inside(mx, my, INNER_X, SAVE_Y, INNER_W, SAVE_H));
        if (noDialog && Widgets.inside(mx, my, INNER_X, SAVE_Y, INNER_W, SAVE_H)) pointer = true;
        drawButton(ctx, INNER_X, SAVE_Y, INNER_W, SAVE_H, ClickGuiText.text("Save", "Сохранить"), STYLE_PRIMARY, saveHover, true);

        boolean overLoad = noDialog && existing && Widgets.inside(mx, my, INNER_X, SMALL_Y, SMALL_W, SMALL_H);
        boolean overDelete = noDialog && existing && Widgets.inside(mx, my, DELETE_X, SMALL_Y, SMALL_W, SMALL_H);
        float loadHover = hover("load", overLoad);
        float deleteHover = hover("delete", overDelete);
        if (overLoad || overDelete) pointer = true;
        drawButton(ctx, INNER_X, SMALL_Y, SMALL_W, SMALL_H, ClickGuiText.text("Load", "Загрузить"), STYLE_SECONDARY, loadHover, existing);
        drawButton(ctx, DELETE_X, SMALL_Y, SMALL_W, SMALL_H, ClickGuiText.text("Delete", "Удалить"), STYLE_DANGER, deleteHover, existing);

        boolean overFolder = noDialog && Widgets.inside(mx, my, INNER_X, FOLDER_Y, INNER_W, SMALL_H);
        float folderHover = hover("folder", overFolder);
        if (overFolder) pointer = true;
        drawButton(ctx, INNER_X, FOLDER_Y, INNER_W, SMALL_H, ClickGuiText.text("Open folder", "Открыть папку"), STYLE_SECONDARY, folderHover, true);
        String folderPath = Fonts.REGULAR.trim(ConfigProfiles.displayFolder(), 5.1f, INNER_W);
        Fonts.REGULAR.drawCentered(ctx, folderPath, panelX + INNER_X + (INNER_W - Fonts.REGULAR.width(folderPath, 5.1f)) / 2f,
                panelY + PATH_CY, 5.1f, Theme.TEXT_MUTE);

        if (active.isEmpty()) {
            String line = ClickGuiText.text("No active profile", "Активный профиль не выбран");
            Fonts.REGULAR.drawCentered(ctx, Fonts.REGULAR.trim(line, 5.8f, INNER_W), panelX + INNER_X, panelY + INFO_CY, 5.8f, Theme.TEXT_DIM);
            drawWrapped(ctx, ClickGuiText.text("Theme, all functions, their settings and binds, HUD and inventory layout are saved.",
                    "Сохраняются тема, все функции, их настройки и бинды, HUD и раскладка инвентаря."), INNER_X, NOTE_Y, INNER_W, 5.5f, Theme.TEXT_MUTE);
        } else {
            String prefix = ClickGuiText.text("Active: ", "Активный: ");
            float pw = Fonts.REGULAR.width(prefix, 5.8f);
            String shown = Fonts.REGULAR.trim(active, 5.8f, INNER_W - pw);
            Fonts.REGULAR.drawCentered(ctx, prefix, panelX + INNER_X, panelY + INFO_CY, 5.8f, Theme.TEXT_DIM);
            Fonts.REGULAR.drawCentered(ctx, shown, panelX + INNER_X + pw, panelY + INFO_CY, 5.8f, Theme.accent());
            drawWrapped(ctx, ClickGuiText.text("Changes in ClickGUI save theme, all functions, settings and HUD to the active profile.",
                    "Изменения в ClickGUI сохраняют тему, все функции, настройки и HUD в активный профиль."), INNER_X, NOTE_Y, INNER_W, 5.5f, Theme.TEXT_MUTE);
        }
    }

    private void drawWrapped(DrawContext ctx, String text, float x, float topCy, float maxWidth, float size, int color) {
        List<String> lines = Fonts.REGULAR.wrap(text, size, maxWidth);
        int count = Math.min(lines.size(), 3);
        for (int i = 0; i < count; i++) {
            Fonts.REGULAR.drawCentered(ctx, lines.get(i), panelX + x, panelY + topCy + i * NOTE_STEP, size, color);
        }
    }

    private void drawFooter(DrawContext ctx, float mx, float my) {
        boolean noDialog = dialog == null;
        Fonts.REGULAR.drawCentered(ctx, ClickGuiText.text("Click to select, double-click to load", "Клик — выбрать, двойной клик — загрузить"),
                panelX + MARGIN + 1f, panelY + BACK_Y + BACK_H / 2f, 5.8f, Theme.TEXT_MUTE);
        boolean overBack = noDialog && Widgets.inside(mx, my, BACK_X, BACK_Y, BACK_W, BACK_H);
        float hv = hover("back", overBack);
        if (overBack) pointer = true;
        drawButton(ctx, BACK_X, BACK_Y, BACK_W, BACK_H, ClickGuiText.text("Back", "Назад"), STYLE_SECONDARY, hv, true);
    }

    private void drawButton(DrawContext ctx, float x, float y, float w, float h, String label, int style, float hv, boolean enabled) {
        float ax = panelX + x, ay = panelY + y;
        int bg, border, text;
        if (!enabled) {
            bg = 0x08FFFFFF;
            border = 0x0FFFFFFF;
            text = Theme.TEXT_MUTE;
        } else if (style == STYLE_PRIMARY) {
            bg = Colors.lerp(Theme.accent(.84f), Theme.accent(1f), hv);
            border = Theme.accent(.9f);
            text = 0xFF0D1118;
            if (hv > .01f) Render2D.shadow(ctx, ax, ay, w, h, 8f, 9f, Theme.accent(.18f * hv));
        } else if (style == STYLE_DANGER) {
            bg = Colors.lerp(0x1AFF7A7A, 0x2EFF7A7A, hv);
            border = Colors.lerp(0x40FF9A9A, 0x70FF9A9A, hv);
            text = 0xFFFFB3AE;
        } else {
            bg = Colors.lerp(0x0FFFFFFF, 0x1CFFFFFF, hv);
            border = Colors.lerp(0x18FFFFFF, 0x30FFFFFF, hv);
            text = Colors.lerp(Theme.TEXT_DIM, Theme.TEXT, hv);
        }
        Render2D.rect(ctx, ax, ay, w, h, 7f, bg);
        if (style != STYLE_PRIMARY || !enabled) Render2D.outline(ctx, ax, ay, w, h, 7f, .8f, border);
        float fontSize = h >= 26f ? 7.2f : 6.7f;
        Fonts.SEMIBOLD.drawCentered(ctx, label, ax + (w - Fonts.SEMIBOLD.width(label, fontSize)) / 2f, ay + h / 2f, fontSize, text);
    }

    private float dialogY() {
        return (H - DIALOG_H) / 2f;
    }

    private float dialogCancelX() {
        return (W - DIALOG_W) / 2f + 14f;
    }

    private float dialogOkX() {
        return dialogCancelX() + DIALOG_BTN_W + 8f;
    }

    private float dialogBtnY() {
        return dialogY() + DIALOG_H - 36f;
    }

    private void drawDialog(DrawContext ctx, float mx, float my) {
        float vw = panelX * 2f + W, vh = panelY * 2f + H;
        Render2D.rect(ctx, 0, 0, vw, vh, 0, 0x99040609);

        float dx = panelX + (W - DIALOG_W) / 2f, dy = panelY + dialogY();
        Render2D.shadow(ctx, dx, dy, DIALOG_W, DIALOG_H, 9f, 18f, 0x85000000);
        Render2D.gradientV(ctx, dx, dy, DIALOG_W, DIALOG_H, 9f, 0xFA171920, 0xFA0E0F14);
        Render2D.rect(ctx, dx, dy, DIALOG_W, DIALOG_H, 9f, Theme.interfaceSurface(0x8C111319));
        Render2D.outline(ctx, dx, dy, DIALOG_W, DIALOG_H, 9f, .9f, dialog.danger ? 0x66FF8A8A : Theme.accent(.48f));

        Fonts.SEMIBOLD.drawCentered(ctx, dialog.title, dx + 16f, dy + 23f, 8f, Theme.TEXT);
        List<String> lines = Fonts.REGULAR.wrap(dialog.message, 6.2f, DIALOG_W - 32f);
        int count = Math.min(lines.size(), 3);
        for (int i = 0; i < count; i++) {
            Fonts.REGULAR.drawCentered(ctx, lines.get(i), dx + 16f, dy + 42f + i * 9.6f, 6.2f, Theme.TEXT_DIM);
        }

        float cx = dialogCancelX(), ox = dialogOkX(), by = dialogBtnY();
        boolean overCancel = Widgets.inside(mx, my, cx, by, DIALOG_BTN_W, DIALOG_BTN_H);
        boolean overOk = Widgets.inside(mx, my, ox, by, DIALOG_BTN_W, DIALOG_BTN_H);
        if (overCancel || overOk) pointer = true;
        drawButton(ctx, cx, by, DIALOG_BTN_W, DIALOG_BTN_H, ClickGuiText.text("Cancel", "Отмена"), STYLE_SECONDARY,
                hover("dialog:cancel", overCancel), true);
        drawButton(ctx, ox, by, DIALOG_BTN_W, DIALOG_BTN_H, dialog.confirmLabel,
                dialog.danger ? STYLE_DANGER : STYLE_PRIMARY, hover("dialog:ok", overOk), true);
    }

    private float inputOffset() {
        float cursorW = Fonts.REGULAR.width(input.substring(0, cursor), 7f);
        return Math.max(0f, cursorW - (INNER_W - 18f));
    }

    private int indexAt(float mx) {
        double rel = mx - (INNER_X + 9f - inputOffset());
        float before = 0f;
        for (int i = 0; i < input.length(); ) {
            int next = input.offsetByCodePoints(i, 1);
            float after = Fonts.REGULAR.width(input.substring(0, next), 7f);
            if (rel < (before + after) / 2f) return i;
            before = after;
            i = next;
        }
        return input.length();
    }

    private boolean hasSelection() {
        return anchor >= 0 && anchor != cursor;
    }

    private int selStart() {
        return Math.min(anchor, cursor);
    }

    private int selEnd() {
        return Math.max(anchor, cursor);
    }

    private String selectedText() {
        return hasSelection() ? input.substring(selStart(), selEnd()) : "";
    }

    private void onInputChanged() {
        selected = "";
        status = "";
        statusTone = TONE_NEUTRAL;
        blinkStart = System.nanoTime();
    }

    private void deleteSelection() {
        if (!hasSelection()) return;
        input = input.substring(0, selStart()) + input.substring(selEnd());
        cursor = selStart();
        anchor = -1;
        onInputChanged();
    }

    private void deleteSelectionOr(int direction) {
        blinkStart = System.nanoTime();
        if (hasSelection()) {
            deleteSelection();
            return;
        }
        if (direction < 0) {
            if (cursor <= 0) return;
            int prev = input.offsetByCodePoints(cursor, -1);
            input = input.substring(0, prev) + input.substring(cursor);
            cursor = prev;
        } else {
            if (cursor >= input.length()) return;
            int next = input.offsetByCodePoints(cursor, 1);
            input = input.substring(0, cursor) + input.substring(next);
        }
        anchor = -1;
        onInputChanged();
    }

    private void moveCursor(int direction, boolean shift) {
        blinkStart = System.nanoTime();
        int target = cursor;
        if (direction < 0 && cursor > 0) target = input.offsetByCodePoints(cursor, -1);
        if (direction > 0 && cursor < input.length()) target = input.offsetByCodePoints(cursor, 1);
        if (shift) {
            if (anchor < 0) anchor = cursor;
            cursor = target;
            if (anchor == cursor) anchor = -1;
        } else {
            cursor = target;
            anchor = -1;
        }
    }

    private void setCursorPos(int pos, boolean shift) {
        blinkStart = System.nanoTime();
        int target = Math.clamp(pos, 0, input.length());
        if (shift) {
            if (anchor < 0) anchor = cursor;
            cursor = target;
            if (anchor == cursor) anchor = -1;
        } else {
            cursor = target;
            anchor = -1;
        }
    }

    private static boolean allowedChar(int cp) {
        return Character.isLetterOrDigit(cp) || cp == ' ' || cp == '-' || cp == '_';
    }

    private static String sanitize(String raw) {
        if (raw == null) return "";
        StringBuilder out = new StringBuilder();
        raw.codePoints().forEach(cp -> {
            if (allowedChar(cp) && !Character.isISOControl(cp)) out.appendCodePoint(cp);
        });
        return out.toString();
    }

    private void insert(String raw) {
        String addition = sanitize(raw);
        if (addition.isEmpty()) return;
        if (hasSelection()) {
            input = input.substring(0, selStart()) + input.substring(selEnd());
            cursor = selStart();
            anchor = -1;
        }
        if (cursor == 0) addition = addition.stripLeading();
        if (addition.isEmpty()) return;
        int room = MAX_NAME - input.length();
        if (room <= 0) return;
        StringBuilder cut = new StringBuilder();
        addition.codePoints().forEach(cp -> {
            if (cut.length() + Character.charCount(cp) <= room) cut.appendCodePoint(cp);
        });
        if (cut.length() == 0) return;
        addition = cut.toString();
        input = input.substring(0, cursor) + addition + input.substring(cursor);
        cursor += addition.length();
        anchor = -1;
        onInputChanged();
    }

    private void saveProfile() {
        String name = input.strip();
        if (name.isEmpty()) {
            setStatus(ClickGuiText.text("Enter a profile name", "Введи имя профиля"), TONE_ERROR);
            return;
        }
        if (!ConfigProfiles.valid(name)) {
            setStatus(ClickGuiText.text("Up to 40 letters, digits, space, - and _", "Имя: до 40 букв, цифр, пробелов, - и _"), TONE_ERROR);
            return;
        }
        String existing = canonical(name);
        if (existing != null && !existing.equals(Config.activeProfile())) {
            openDialog(ClickGuiText.text("Overwrite profile?", "Перезаписать профиль?"),
                    ClickGuiText.text("Profile \"" + existing + "\" already exists. Its settings will be replaced with the current ones.",
                            "Профиль «" + existing + "» уже существует. Его настройки будут заменены текущими."),
                    ClickGuiText.text("Overwrite", "Перезаписать"), false, () -> writeProfile(existing, true));
        } else {
            writeProfile(existing != null ? existing : name, false);
        }
    }

    private void writeProfile(String name, boolean overwrite) {
        try {
            ConfigProfiles.saveAndActivate(name);
            active = Config.activeProfile();
            selected = name;
            input = name;
            cursor = input.length();
            anchor = -1;
            nameFocused = false;
            setStatus(overwrite
                    ? ClickGuiText.text("Profile \"" + name + "\" overwritten", "Профиль «" + name + "» перезаписан")
                    : ClickGuiText.text("Saved to profile \"" + name + "\"", "Сохранено в профиль «" + name + "»"), TONE_OK);
            refreshProfiles();
            reveal(name);
        } catch (Exception e) {
            setStatus(errorMessage(e, "Не удалось сохранить профиль"), TONE_ERROR);
        }
    }

    private void loadProfile() {
        String trimmed = input.strip();
        String name = canonical(trimmed);
        if (name == null) {
            setStatus(trimmed.isEmpty()
                    ? ClickGuiText.text("Pick a profile from the list", "Выбери профиль из списка")
                    : ClickGuiText.text("Profile not found", "Профиль не найден"), TONE_ERROR);
            return;
        }
        loadName(name);
    }

    private void loadName(String name) {
        try {
            ConfigProfiles.load(name);
            active = Config.activeProfile();
            selected = name;
            input = name;
            cursor = input.length();
            anchor = -1;
            nameFocused = false;
            setStatus(ClickGuiText.text("Profile \"" + name + "\" loaded", "Профиль «" + name + "» загружен"), TONE_OK);
            refreshProfiles();
            reveal(name);
        } catch (Exception e) {
            setStatus(errorMessage(e, "Не удалось загрузить профиль"), TONE_ERROR);
        }
    }

    private void deleteProfile() {
        String name = canonical(input.strip());
        if (name == null) {
            setStatus(ClickGuiText.text("Profile not found", "Профиль не найден"), TONE_ERROR);
            return;
        }
        openDialog(ClickGuiText.text("Delete profile?", "Удалить профиль?"),
                ClickGuiText.text("Profile \"" + name + "\" will be deleted. This cannot be undone.",
                        "Профиль «" + name + "» будет удалён. Это действие нельзя отменить."),
                ClickGuiText.text("Delete", "Удалить"), true, () -> removeProfile(name));
    }

    private void removeProfile(String name) {
        try {
            ConfigProfiles.delete(name);
            active = Config.activeProfile();
            if (name.equals(selected) || name.equals(input.strip())) {
                input = "";
                cursor = 0;
                anchor = -1;
                selected = "";
            }
            setStatus(ClickGuiText.text("Profile \"" + name + "\" deleted", "Профиль «" + name + "» удалён"), TONE_OK);
            refreshProfiles();
        } catch (Exception e) {
            setStatus(errorMessage(e, "Не удалось удалить профиль"), TONE_ERROR);
        }
    }

    private void openFolder() {
        try {
            ConfigProfiles.openFolder();
            setStatus(ClickGuiText.text("Configs folder opened", "Папка с конфигами открыта"), TONE_NEUTRAL);
        } catch (Exception e) {
            setStatus(errorMessage(e, "Не удалось открыть папку"), TONE_ERROR);
        }
    }

    private static String errorMessage(Exception e, String fallback) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? fallback : message;
    }

    private void openDialog(String title, String message, String confirmLabel, boolean danger, Runnable action) {
        dialog = new Dialog(title, message, confirmLabel, danger, action);
        dialogOpenedAt = System.currentTimeMillis();
        nameFocused = false;
        draggingInput = false;
        clickSound(1.02f);
    }

    private void confirmDialog() {
        Dialog current = dialog;
        dialog = null;
        if (current != null) {
            clickSound(1.06f);
            current.action.run();
        }
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        layout();
        float mx = (float) click.x() / uiScale - panelX, my = (float) click.y() / uiScale - panelY;
        int button = click.button();

        if (dialog != null) {
            if (button == 0) {
                if (Widgets.inside(mx, my, dialogCancelX(), dialogBtnY(), DIALOG_BTN_W, DIALOG_BTN_H)) {
                    dialog = null;
                    clickSound(0.95f);
                } else if (Widgets.inside(mx, my, dialogOkX(), dialogBtnY(), DIALOG_BTN_W, DIALOG_BTN_H)) {
                    confirmDialog();
                }
            }
            return true;
        }

        if (button != 0) return true;

        if (Widgets.inside(mx, my, BACK_X, BACK_Y, BACK_W, BACK_H)) {
            clickSound(1f);
            close();
            return true;
        }
        if (Widgets.inside(mx, my, INNER_X, SAVE_Y, INNER_W, SAVE_H)) {
            nameFocused = false;
            clickSound(1.06f);
            saveProfile();
            return true;
        }
        boolean existing = canonical(input.strip()) != null;
        if (existing && Widgets.inside(mx, my, INNER_X, SMALL_Y, SMALL_W, SMALL_H)) {
            clickSound(1.04f);
            loadProfile();
            return true;
        }
        if (existing && Widgets.inside(mx, my, DELETE_X, SMALL_Y, SMALL_W, SMALL_H)) {
            clickSound(0.98f);
            deleteProfile();
            return true;
        }
        if (Widgets.inside(mx, my, INNER_X, FOLDER_Y, INNER_W, SMALL_H)) {
            clickSound(1.02f);
            openFolder();
            return true;
        }
        if (Widgets.inside(mx, my, INNER_X, FIELD_Y, INNER_W, FIELD_H)) {
            nameFocused = true;
            draggingInput = true;
            blinkStart = System.nanoTime();
            cursor = indexAt(mx);
            anchor = cursor;
            return true;
        }
        nameFocused = false;
        draggingInput = false;

        if (Widgets.inside(mx, my, ROW_AREA_X, ROW_AREA_Y, ROW_AREA_W, ROW_AREA_H)) {
            int index = rowAt(mx, my);
            if (index >= 0 && index < profiles.size()) {
                String name = profiles.get(index);
                long now = System.currentTimeMillis();
                boolean doubleClick = name.equals(lastRowClick) && now - lastRowClickAt < 400;
                lastRowClick = name;
                lastRowClickAt = now;
                selected = name;
                input = name;
                cursor = input.length();
                anchor = -1;
                status = "";
                statusTone = TONE_NEUTRAL;
                blinkStart = System.nanoTime();
                clickSound(1.08f);
                if (doubleClick) loadName(name);
                return true;
            }
        }
        return true;
    }

    private int rowAt(float mx, float my) {
        float offset = my - ROW_AREA_Y + scrollY.get();
        if (offset < 0) return -1;
        int index = (int) (offset / ROW_STEP);
        float within = offset - index * ROW_STEP;
        if (within > ROW_H) return -1;
        return index;
    }

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        if (dialog != null) return true;
        if (draggingInput && nameFocused) {
            layout();
            float mx = (float) click.x() / uiScale - panelX;
            cursor = indexAt(mx);
            blinkStart = System.nanoTime();
            return true;
        }
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        draggingInput = false;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (dialog != null) return true;
        layout();
        float mx = (float) mouseX / uiScale - panelX, my = (float) mouseY / uiScale - panelY;
        if (vertical != 0 && Widgets.inside(mx, my, LIST_X, CONTENT_Y, LIST_W, LIST_H)) {
            int max = maxFirstRow();
            int next = Math.clamp(firstRow + (vertical > 0 ? -1 : 1), 0, max);
            if (next != firstRow) {
                firstRow = next;
                scrollY.to(firstRow * ROW_STEP);
            }
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int key = input.key();
        if (dialog != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                dialog = null;
                clickSound(0.95f);
            } else if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)
                    && System.currentTimeMillis() - dialogOpenedAt > 250) {
                confirmDialog();
            }
            return true;
        }
        if (nameFocused) {
            boolean ctrl = (input.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0;
            boolean shift = (input.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0;
            if (ctrl) {
                switch (key) {
                    case GLFW.GLFW_KEY_A -> {
                        anchor = 0;
                        cursor = this.input.length();
                        blinkStart = System.nanoTime();
                    }
                    case GLFW.GLFW_KEY_V -> insert(client.keyboard.getClipboard());
                    case GLFW.GLFW_KEY_C -> {
                        if (hasSelection()) client.keyboard.setClipboard(selectedText());
                    }
                    case GLFW.GLFW_KEY_X -> {
                        if (hasSelection()) {
                            client.keyboard.setClipboard(selectedText());
                            deleteSelection();
                        }
                    }
                    default -> {
                    }
                }
                return true;
            }
            switch (key) {
                case GLFW.GLFW_KEY_BACKSPACE -> deleteSelectionOr(-1);
                case GLFW.GLFW_KEY_DELETE -> deleteSelectionOr(1);
                case GLFW.GLFW_KEY_LEFT -> moveCursor(-1, shift);
                case GLFW.GLFW_KEY_RIGHT -> moveCursor(1, shift);
                case GLFW.GLFW_KEY_HOME -> setCursorPos(0, shift);
                case GLFW.GLFW_KEY_END -> setCursorPos(this.input.length(), shift);
                case GLFW.GLFW_KEY_ESCAPE -> {
                    nameFocused = false;
                    draggingInput = false;
                }
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                    nameFocused = false;
                    draggingInput = false;
                    clickSound(1.06f);
                    saveProfile();
                }
                default -> {
                }
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE || key == SomeVisualsClient.clickGuiKey()) {
            close();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharInput input) {
        if (dialog != null) return true;
        if (!nameFocused) return false;
        if (!input.isValidChar()) return false;
        if ((input.modifiers() & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT)) != 0) return true;
        insert(input.asString());
        return true;
    }

    @Override
    public void close() {
        Config.save();
        client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private static final class Dialog {
        final String title, message, confirmLabel;
        final boolean danger;
        final Runnable action;

        Dialog(String title, String message, String confirmLabel, boolean danger, Runnable action) {
            this.title = title;
            this.message = message;
            this.confirmLabel = confirmLabel;
            this.danger = danger;
            this.action = action;
        }
    }
}
