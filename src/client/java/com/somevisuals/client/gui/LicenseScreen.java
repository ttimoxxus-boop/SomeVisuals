package com.somevisuals.client.gui;

import com.somevisuals.client.license.LicenseManager;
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

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Blocking screen shown while no valid license is present. It cannot be
 * dismissed with Esc, it swallows all input and the client tick re-opens it
 * whenever the license becomes invalid again. The only ways out are activating
 * a valid key (then "Check again" or the periodic re-check closes it) or
 * quitting the game.
 */
public final class LicenseScreen extends Screen {

    private static final float W = 360f, H = 268f, RADIUS = 10f, MARGIN = 16f;
    private static final float BTN_Y = 222f, BTN_H = 28f, BTN_W = 152f, BTN2_W = 132f, BTN_GAP = 8f;

    private static final int OK = 0xFF58C08A;
    private static final int WARN = 0xFFE0A85A;
    private static final int ERR = 0xFFE86A6A;

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd.MM HH:mm");

    private final Anim open = new Anim(0f, 9f).to(1f);
    private final Anim recheckHover = new Anim(14f);
    private final Anim quitHover = new Anim(14f);

    private float uiScale = 1f, panelX, panelY;
    private boolean pointer;

    public LicenseScreen() {
        super(Text.literal("Some Visuals — License"));
    }

    @Override
    protected void init() {
        layout();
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

        boolean checkOver = Widgets.inside(mx, my, btnX(0), BTN_Y, BTN_W, BTN_H);
        boolean quitOver = Widgets.inside(mx, my, btnX(1), BTN_Y, BTN2_W, BTN_H);
        if (checkOver || quitOver) pointer = true;
        float checkHv = recheckHover.to(checkOver).get();
        float quitHv = quitHover.to(quitOver).get();

        LicenseManager.Status st = LicenseManager.status();
        int tone = tone(st);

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
        drawHeader(ctx, st, tone);
        drawBody(ctx, st, tone);
        drawButton(ctx, btnX(0), BTN_Y, BTN_W, BTN_H,
                ClickGuiText.text("Check again", "Проверить снова"), 0, checkHv);
        drawButton(ctx, btnX(1), BTN_Y, BTN2_W, BTN_H,
                ClickGuiText.text("Quit game", "Закрыть игру"), 1, quitHv);
        String hint = footerHint(st);
        Fonts.REGULAR.drawCentered(ctx, hint, panelX + (W - Fonts.REGULAR.width(hint, 5.8f)) / 2f,
                panelY + 259f, 5.8f, Theme.TEXT_MUTE);

        Render2D.setAlpha(1f);
        m.popMatrix();

        if (pointer) ctx.setCursor(StandardCursors.POINTING_HAND);
    }

    private void drawWindow(DrawContext ctx) {
        float x = panelX, y = panelY;
        Render2D.shadow(ctx, x, y, W, H, RADIUS, 22f, 0x85000000);
        Render2D.gradientV(ctx, x, y, W, H, RADIUS, 0xF5111218, 0xF50B0C10);
        Render2D.rect(ctx, x, y, W, H, RADIUS, Theme.interfaceSurface(0xA3101118));
        Render2D.outlineGradientV(ctx, x, y, W, H, RADIUS, .8f, 0x36C7DCFA, 0x1491A9C9);
    }

    private void drawHeader(DrawContext ctx, LicenseManager.Status st, int tone) {
        float tileX = panelX + MARGIN, tileY = panelY + 12f, tile = 24f;
        Render2D.rect(ctx, tileX, tileY, tile, tile, 7.5f, Theme.accent(.15f));
        Render2D.outline(ctx, tileX, tileY, tile, tile, 7.5f, .8f, Theme.accent(.34f));
        Icons.get("key").drawCentered(ctx, tileX + tile / 2f, tileY + tile / 2f, 13f, Theme.accent());

        Fonts.SEMIBOLD.drawCentered(ctx, ClickGuiText.text("License", "Лицензия"),
                panelX + MARGIN + 35f, panelY + 20f, 9.2f, Theme.TEXT);
        Fonts.REGULAR.drawCentered(ctx, ClickGuiText.text("Some Visuals license check", "Проверка ключа Some Visuals"),
                panelX + MARGIN + 35f, panelY + 31f, 6.2f, Theme.TEXT_DIM);

        boolean active = st.licensed();
        String chipText = active
                ? ClickGuiText.text("Active", "Активна")
                : ClickGuiText.text("Inactive", "Не активна");
        float chipW = Fonts.REGULAR.width(chipText, 6.2f) + 25f, chipH = 20f;
        float chipX = panelX + W - MARGIN - chipW, chipY = panelY + 14f;
        Render2D.rect(ctx, chipX, chipY, chipW, chipH, chipH / 2f, Colors.fade(tone, .11f));
        Render2D.outline(ctx, chipX, chipY, chipW, chipH, chipH / 2f, .7f, Colors.fade(tone, .34f));
        Render2D.circle(ctx, chipX + 10f, chipY + chipH / 2f, 2.4f, tone);
        Fonts.REGULAR.drawCentered(ctx, chipText, chipX + 17f, chipY + chipH / 2f, 6.2f,
                active ? Theme.TEXT : Theme.TEXT_DIM);

        Render2D.rect(ctx, panelX + MARGIN, panelY + 42f, W - MARGIN * 2f, 0.7f, 0.35f, 0x10FFFFFF);
    }

    private void drawBody(DrawContext ctx, LicenseManager.Status st, int tone) {
        float circleCx = panelX + W / 2f, circleCy = panelY + 80f;
        Render2D.circle(ctx, circleCx, circleCy, 20f, Colors.fade(tone, .10f));
        Render2D.circleOutline(ctx, circleCx, circleCy, 20f, .9f, Colors.fade(tone, .32f));
        Icons.get("key").drawCentered(ctx, circleCx, circleCy, 18f, tone);

        String title = stateTitle(st);
        Fonts.SEMIBOLD.drawCentered(ctx, title, panelX + (W - Fonts.SEMIBOLD.width(title, 9f)) / 2f,
                panelY + 114f, 9f, Theme.TEXT);

        String message = st.licensed()
                ? ClickGuiText.text("The key is bound to this computer.", "Ключ привязан к этому компьютеру.")
                : st.message();
        List<String> lines = Fonts.REGULAR.wrap(message, 6.3f, W - MARGIN * 2f - 24f);
        int max = Math.min(lines.size(), 3);
        for (int i = 0; i < max; i++) {
            String line = lines.get(i);
            Fonts.REGULAR.drawCentered(ctx, line, panelX + (W - Fonts.REGULAR.width(line, 6.3f)) / 2f,
                    panelY + 128f + i * 10.5f, 6.3f, Theme.TEXT_DIM);
        }

        if (st.hasInfo()) {
            float boxX = panelX + MARGIN + 6f, boxY = panelY + 162f;
            float boxW = W - (MARGIN + 6f) * 2f, boxH = 48f;
            Render2D.rect(ctx, boxX, boxY, boxW, boxH, 8f, Theme.interfaceSurface(0x7D12141B));
            Render2D.outline(ctx, boxX, boxY, boxW, boxH, 8f, .7f, 0x14FFFFFF);
            List<String[]> rows = infoRows(st);
            for (int i = 0; i < rows.size(); i++) {
                float rowCy = boxY + 11.5f + i * 12.5f;
                Fonts.REGULAR.drawCentered(ctx, rows.get(i)[0], boxX + 11f, rowCy, 6.0f, Theme.TEXT_MUTE);
                String value = rows.get(i)[1];
                Fonts.REGULAR.drawCentered(ctx, value,
                        boxX + boxW - 11f - Fonts.REGULAR.width(value, 6.2f), rowCy, 6.2f, Theme.TEXT);
            }
        }
    }

    private void drawButton(DrawContext ctx, float x, float y, float w, float h, String label, int style, float hv) {
        float ax = panelX + x, ay = panelY + y;
        int bg, border, text;
        if (style == 0) {
            bg = Colors.lerp(Theme.accent(.84f), Theme.accent(1f), hv);
            border = Theme.accent(.9f);
            text = 0xFF0D1118;
            if (hv > .01f) Render2D.shadow(ctx, ax, ay, w, h, 8f, 9f, Theme.accent(.18f * hv));
        } else {
            bg = Colors.lerp(0x0FFFFFFF, 0x1CFFFFFF, hv);
            border = Colors.lerp(0x18FFFFFF, 0x30FFFFFF, hv);
            text = Colors.lerp(Theme.TEXT_DIM, Theme.TEXT, hv);
        }
        Render2D.rect(ctx, ax, ay, w, h, 8f, bg);
        if (style != 0) Render2D.outline(ctx, ax, ay, w, h, 8f, .8f, border);
        Fonts.SEMIBOLD.drawCentered(ctx, label, ax + (w - Fonts.SEMIBOLD.width(label, 7.2f)) / 2f,
                ay + h / 2f, 7.2f, text);
    }

    private static float btnX(int index) {
        float total = BTN_W + BTN_GAP + BTN2_W;
        float start = (W - total) / 2f;
        return index == 0 ? start : start + BTN_W + BTN_GAP;
    }

    private static int tone(LicenseManager.Status st) {
        if (st.licensed()) return OK;
        return switch (st.state()) {
            case MISSING, OFFLINE_EXPIRED -> WARN;
            default -> ERR;
        };
    }

    private static String stateTitle(LicenseManager.Status st) {
        return switch (st.state()) {
            case ACTIVE -> ClickGuiText.text("License active", "Лицензия активна");
            case MISSING -> ClickGuiText.text("No license key", "Ключ не активирован");
            case INVALID -> ClickGuiText.text("Key does not match this PC", "Ключ не подходит этому ПК");
            case HWID_MISMATCH -> ClickGuiText.text("Key is bound to another PC", "Ключ привязан к другому ПК");
            case EXPIRED -> ClickGuiText.text("License expired", "Срок действия истёк");
            case OFFLINE_EXPIRED -> ClickGuiText.text("Online check required", "Нужна проверка онлайн");
            case ERROR -> ClickGuiText.text("License check failed", "Проверка не удалась");
        };
    }

    private static List<String[]> infoRows(LicenseManager.Status st) {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{
                ClickGuiText.text("Key", "Ключ"),
                st.keyMasked() != null ? st.keyMasked() : "—"
        });
        String term;
        if (st.perpetual()) {
            term = ClickGuiText.text("Forever", "Бессрочно");
        } else if (st.daysLeft() > 0) {
            term = ClickGuiText.text("until ", "до ") + formatDate(st.expiresAt()) + " · " + days(st.daysLeft());
        } else {
            term = ClickGuiText.text("expired ", "истёк ") + formatDate(st.expiresAt());
        }
        rows.add(new String[]{ClickGuiText.text("Term", "Срок"), term});
        if (st.hwidShort() != null && !st.hwidShort().isEmpty()) {
            rows.add(new String[]{
                    ClickGuiText.text("Bound to", "Привязка"),
                    ClickGuiText.text("PC ", "ПК ") + st.hwidShort() + "…"
            });
        }
        return rows;
    }

    private static String footerHint(LicenseManager.Status st) {
        if (st.hasInfo()) {
            String until = formatDateTime(st.tokenExpiresAt());
            return ClickGuiText.text(
                    "Offline check valid until " + until + " · online at least once every 3 days",
                    "Офлайн-проверка действует до " + until + " · нужен интернет раз в 3 дня");
        }
        return ClickGuiText.text(
                "Keys are activated in the Some Visuals launcher → License",
                "Ключ активируется в лаунчере Some Visuals → раздел «Лицензия»");
    }

    private static String days(long n) {
        long m10 = n % 10, m100 = n % 100;
        String word;
        if (m10 == 1 && m100 != 11) word = ClickGuiText.text("day", "день");
        else if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) word = ClickGuiText.text("days", "дня");
        else word = ClickGuiText.text("days", "дней");
        return n + " " + word;
    }

    private static String formatDate(long epochSeconds) {
        if (epochSeconds <= 0) return "—";
        return DATE.format(Instant.ofEpochSecond(epochSeconds).atZone(ZoneId.systemDefault()));
    }

    private static String formatDateTime(long epochSeconds) {
        if (epochSeconds <= 0) return "—";
        return DATE_TIME.format(Instant.ofEpochSecond(epochSeconds).atZone(ZoneId.systemDefault()));
    }

    private void recheck() {
        ModuleManager.COLORS.click(1.06f);
        LicenseManager.refresh();
        if (LicenseManager.isLicensed() && client != null) {
            client.setScreen(null);
        }
    }

    private void quitGame() {
        ModuleManager.COLORS.click(0.94f);
        if (client != null) client.scheduleStop();
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() != 0) return true;
        layout();
        float mx = (float) click.x() / uiScale - panelX, my = (float) click.y() / uiScale - panelY;
        if (Widgets.inside(mx, my, btnX(0), BTN_Y, BTN_W, BTN_H)) recheck();
        else if (Widgets.inside(mx, my, btnX(1), BTN_Y, BTN2_W, BTN_H)) quitGame();
        return true;
    }

    @Override
    public boolean mouseReleased(Click click) {
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        int key = input.key();
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) recheck();
        return true;
    }

    @Override
    public boolean charTyped(CharInput input) {
        return true;
    }

    @Override
    public void close() {
        // Blocking screen: it can only be closed once the license is valid.
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }
}
