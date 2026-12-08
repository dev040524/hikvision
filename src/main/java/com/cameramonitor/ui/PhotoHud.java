package com.cameramonitor.ui;

import com.cameramonitor.ModConfig;
import com.cameramonitor.PhotoMode;
import com.cameramonitor.PhotoStore;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.Identifier;

import java.util.Locale;

/**
 * Видоискатель в стиле цифровых фотоаппаратов Sony: тонкие панели сверху и снизу, технические индикаторы,
 * рамка автофокуса, сетка, шкала экспозиции. Рисуется поверх картинки и не зависит от темы мода и от фильтров.
 */
public final class PhotoHud {
    private static final int ORANGE = 0xFFFF7A00;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int DIM = 0xFFA8A8A8;
    private static final int GREEN = 0xFF53E36B;
    private static final int RED = 0xFFFF3B30;
    private static final int PANEL = 0xB0000000;

    private PhotoHud() {}

    private static String tr(String key, Object... a) {
        return net.minecraft.text.Text.translatable("cameramonitor.photo." + key, a).getString();
    }

    public static void render(DrawContext g, MinecraftClient c) {
        ClientPlayerEntity p = c.player;
        if (p == null || c.world == null) return;
        TextRenderer font = c.textRenderer;
        ModConfig cfg = ModConfig.get();
        int w = g.getScaledWindowWidth(), h = g.getScaledWindowHeight();
        long now = System.currentTimeMillis();
        long since = now - PhotoMode.flashAt();
        boolean justShot = since >= 0 && since < 350;

        // ---- маска формата кадра: за пределами выбранного формата кадр обрежется при сохранении
        int[] asp = PhotoMode.ASPECTS[cfg.photoAspect];
        int ax = 0, ay = 0, aw = w, ah = h;
        if (asp[0] > 0) {
            double target = (double) asp[0] / asp[1], cur = (double) w / h;
            if (cur > target) { aw = (int) Math.round(h * target); ax = (w - aw) / 2; }
            else { ah = (int) Math.round(w / target); ay = (h - ah) / 2; }
            int shade = 0xC0000000;
            if (ax > 0) { g.fill(0, 0, ax, h, shade); g.fill(ax + aw, 0, w, h, shade); }
            if (ay > 0) { g.fill(0, 0, w, ay, shade); g.fill(0, ay + ah, w, h, shade); }
            UiUtil.outline(g, ax, ay, aw, ah, 0x80FFFFFF);
        }

        // ---- сетка внутри кадра
        int gt = cfg.photoGridType;
        if (gt > 0) {
            int col = 0x50FFFFFF;
            if (gt == 1) { // правило третей
                g.fill(ax + aw / 3, ay, ax + aw / 3 + 1, ay + ah, col);
                g.fill(ax + aw * 2 / 3, ay, ax + aw * 2 / 3 + 1, ay + ah, col);
                g.fill(ax, ay + ah / 3, ax + aw, ay + ah / 3 + 1, col);
                g.fill(ax, ay + ah * 2 / 3, ax + aw, ay + ah * 2 / 3 + 1, col);
            } else if (gt == 2) { // сетка 4×4
                for (int k = 1; k < 4; k++) {
                    g.fill(ax + aw * k / 4, ay, ax + aw * k / 4 + 1, ay + ah, col);
                    g.fill(ax, ay + ah * k / 4, ax + aw, ay + ah * k / 4 + 1, col);
                }
            } else { // центральный крест
                g.fill(ax + aw / 2, ay, ax + aw / 2 + 1, ay + ah, col);
                g.fill(ax, ay + ah / 2, ax + aw, ay + ah / 2 + 1, col);
            }
        }

        // ---- рамка автофокуса
        int fw = 46, fh = 32, fx = w / 2 - fw / 2, fy = h / 2 - fh / 2, fl = 9;
        int fc = justShot ? GREEN : WHITE;
        corner(g, fx, fy, fl, 1, 1, fc);
        corner(g, fx + fw - 1, fy, fl, -1, 1, fc);
        corner(g, fx, fy + fh - 1, fl, 1, -1, fc);
        corner(g, fx + fw - 1, fy + fh - 1, fl, -1, -1, fc);
        g.fill(w / 2 - 1, h / 2, w / 2 + 2, h / 2 + 1, fc); // центральная точка

        // ---- верхняя панель
        g.fill(0, 0, w, 16, PANEL);
        g.fill(0, 16, w, 17, 0x40FFFFFF);
        int x = 6;
        UiUtil.outline(g, x, 3, 11, 11, ORANGE);
        g.drawText(font, cfg.photoManual ? "M" : "P", x + 3, 5, ORANGE, false);
        x += 16;
        String filter = tr("filter." + PhotoMode.filterId()).toUpperCase(Locale.ROOT);
        g.drawText(font, filter, x, 5, WHITE, false);
        x += font.getWidth(filter) + 10;
        if (PhotoMode.selfie() || PhotoMode.tripod()) {
            String badge = tr(PhotoMode.tripod() ? "tripod" : "selfie");
            g.fill(x, 3, x + font.getWidth(badge) + 6, 14, ORANGE);
            g.drawText(font, badge, x + 3, 5, 0xFF000000, false);
        }

        // центр: готовность / таймер
        int left = PhotoMode.timerRemaining();
        String mid;
        int midCol;
        if (left > 0) {
            boolean blink = (now / 250) % 2 == 0;
            mid = tr("timer.counting", left);
            midCol = blink ? RED : 0xFF8A1F18;
        } else {
            mid = "STBY";
            midCol = GREEN;
        }
        int mx0 = (w - font.getWidth(mid)) / 2;
        g.fill(mx0 - 9, 6, mx0 - 3, 12, midCol); // индикатор готовности / отсчёта
        g.drawText(font, mid, mx0, 5, midCol, false);

        // справа: формат, счётчик, батарея
        int rx = w - 6;
        rx = battery(g, rx, 4);
        String cnt = String.format(Locale.ROOT, "[%04d]", PhotoStore.total());
        rx -= font.getWidth(cnt) + 8;
        g.drawText(font, cnt, rx, 5, WHITE, false);
        String fmt = "PNG  " + aspect(c);
        rx -= font.getWidth(fmt) + 8;
        g.drawText(font, fmt, rx, 5, DIM, false);

        // ---- нижняя панель: выдержка, диафрагма, ISO, шкала экспозиции, зум
        int by = h - 18;
        g.fill(0, by, w, h, PANEL);
        g.fill(0, by - 1, w, by, 0x40FFFFFF);
        boolean man = cfg.photoManual;
        String shutter = "1/" + PhotoMode.shutterNow(c);
        String fno = "F" + (PhotoMode.apertureNow() % 1 == 0 ? String.valueOf((int) PhotoMode.apertureNow()) : String.valueOf(PhotoMode.apertureNow()));
        String iso = "ISO " + PhotoMode.isoNow(c);
        int ex = 8;
        for (String part : new String[]{shutter, fno, iso}) {
            g.drawText(font, part, ex, by + 5, man ? ORANGE : WHITE, false);
            ex += font.getWidth(part) + 10;
        }

        // шкала EV по центру
        int sx = w / 2 - 54, sy = by + 5;
        for (int i = -3; i <= 3; i++) {
            int tx = sx + 54 + i * 16; // метка на каждый 1 EV
            g.fill(tx, sy + (i == 0 ? 0 : 2), tx + 1, sy + 9, i == 0 ? WHITE : DIM);
        }
        int ev = PhotoMode.evSteps();
        int mx = sx + 54 + ev * 8;
        g.fill(mx - 2, sy + 10, mx + 3, sy + 11, ORANGE);
        g.fill(mx - 1, sy + 9, mx + 2, sy + 10, ORANGE);
        g.fill(mx, sy + 8, mx + 1, sy + 9, ORANGE);
        String evs = (ev > 0 ? "+" : "") + String.format(Locale.ROOT, "%.1f", ev * 0.5) + " EV";
        g.drawText(font, evs, sx - font.getWidth(evs) - 8, by + 5, ev == 0 ? WHITE : ORANGE, false);

        int timer = cfg.photoTimer;
        String[] wbl = {"AWB", "DAY", "CLOUD", "SHADE", "TUNG", "FLUO"};
        String focus = "";
        if (cfg.photoFocus == 2) {
            focus = "MF " + String.format(Locale.ROOT, "%.1f", cfg.photoFocusDist) + "m   ";
        } else if (cfg.photoFocus == 1) {
            focus = "AF";
            if (!PhotoMode.selfie() && !PhotoMode.tripod() && c.crosshairTarget != null
                    && c.crosshairTarget.getType() != net.minecraft.util.hit.HitResult.Type.MISS) {
                focus += " " + String.format(Locale.ROOT, "%.1f", c.crosshairTarget.getPos().distanceTo(p.getEyePos())) + "m";
            }
            focus += "   ";
        }
        String right = focus + (timer > 0 ? "T" + timer + "s   " : "") + (cfg.photoHdr ? "HDR   " : "")
                + (asp[0] > 0 ? asp[0] + ":" + asp[1] + "   " : "")
                + (PhotoMode.zoom() > 1.01f ? String.format(Locale.ROOT, "×%.1f   ", PhotoMode.zoom()) : "") + wbl[cfg.photoWb];
        g.drawText(font, right, w - font.getWidth(right) - 8, by + 5, WHITE, false);

        // ---- подсказки по клавишам
        String inv = c.options.inventoryKey.getBoundKeyLocalizedText().getString();
        String hint = tr("hint", inv);
        g.drawText(font, hint, (w - font.getWidth(hint)) / 2, by - 12, 0xB0FFFFFF, true);

        // ---- превью последнего снимка
        Identifier thumb = PhotoStore.lastThumbId();
        if (thumb != null && since >= 350 && since < 2600) {
            int slide = (int) Math.max(0, 40 - (since - 350) / 3);
            int fade = since > 2200 ? (int) (2600 - since) : 400;
            if (fade > 0) {
                int tw = PhotoStore.THUMB_W, th = PhotoStore.THUMB_H;
                int tx = w - tw - 14 + slide, ty = by - th - 14;
                UiUtil.outline(g, tx - 2, ty - 2, tw + 4, th + 4, ORANGE);
                g.drawTexture(RenderPipelines.GUI_TEXTURED, thumb, tx, ty, 0f, 0f, tw, th, tw, th);
                g.drawText(font, tr("saved"), tx, ty - 12, WHITE, true);
            }
        }

        // ---- эффект спуска: шторки затвора + белая вспышка
        if (since >= 0 && since < 260) {
            float closing = since < 60 ? since / 60f : since < 120 ? 1f - (since - 60) / 60f : 0f;
            int bar = (int) (closing * h / 2f);
            if (bar > 0) {
                g.fill(0, 0, w, bar, 0xFF000000);
                g.fill(0, h - bar, w, h, 0xFF000000);
            }
            if (since < 200) {
                int a = (int) (190 * (1f - since / 200f));
                g.fill(0, 0, w, h, (a << 24) | 0xFFFFFF);
            }
        }
    }

    private static void corner(DrawContext g, int x, int y, int len, int dx, int dy, int col) {
        g.fill(Math.min(x, x + dx * len), y, Math.max(x + 1, x + dx * len + 1), y + 1, col);
        g.fill(x, Math.min(y, y + dy * len), x + 1, Math.max(y + 1, y + dy * len + 1), col);
    }

    private static int battery(DrawContext g, int right, int y) {
        int bw = 16, bh = 8, x = right - bw - 2;
        UiUtil.outline(g, x, y, bw, bh, WHITE);
        g.fill(x + bw, y + 2, x + bw + 2, y + bh - 2, WHITE);
        g.fill(x + 2, y + 2, x + bw - 5, y + bh - 2, GREEN);
        return x - 4;
    }

    private static String aspect(MinecraftClient c) {
        int fw = c.getWindow().getFramebufferWidth(), fh = c.getWindow().getFramebufferHeight();
        if (fh <= 0) return "";
        double r = (double) fw / fh;
        if (Math.abs(r - 16.0 / 9) < 0.03) return "16:9";
        if (Math.abs(r - 16.0 / 10) < 0.03) return "16:10";
        if (Math.abs(r - 4.0 / 3) < 0.03) return "4:3";
        return String.format(Locale.ROOT, "%.2f:1", r);
    }
}
