package com.cameramonitor.ui;

import com.cameramonitor.ModConfig;
import com.cameramonitor.PhotoMode;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Меню камеры (клавиша R): фильтры, экспозиция (режим P/M, ISO, выдержка, диафрагма, EV), цвет (баланс белого, HDR)
 * и формат кадра (пропорции, сетка, таймер, зеркало). Мир за экраном виден с применёнными фильтром, экспозицией
 * и балансом белого; интерфейс этим не затрагивается.
 */
public class PhotoMenuScreen extends Screen {
    private static final int PW = 220;
    private static int tab;

    private record Row(int y, String label, Supplier<String> value) {}

    private final List<Row> rows = new ArrayList<>();
    private int panelH;

    public PhotoMenuScreen() {
        super(Text.translatable("cameramonitor.photo.menu"));
    }

    private static Text t(String k, Object... a) { return Text.translatable("cameramonitor.photo." + k, a); }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void renderBackground(DrawContext c, int mx, int my, float d) { /* виден мир с фильтром */ }

    private void rebuild() {
        clearChildren();
        init();
    }

    /** Строка «название — значение — [−] [+]». */
    private PhotoButton[] stepRow(int x, int y, String label, Supplier<String> value, Runnable minus, Runnable plus) {
        rows.add(new Row(y, label, value));
        PhotoButton m = addDrawableChild(new PhotoButton(x + PW - 52, y, 20, 16, Text.literal("−"), b -> minus.run()));
        PhotoButton p = addDrawableChild(new PhotoButton(x + PW - 28, y, 20, 16, Text.literal("+"), b -> plus.run()));
        return new PhotoButton[]{m, p};
    }

    @Override
    protected void init() {
        rows.clear();
        ModConfig cfg = ModConfig.get();
        int x = width - PW - 8, y = 26;
        String[] tabs = {"filters", "exposure", "color", "format", "focus"};
        int tw = (PW - 12) / tabs.length;
        for (int i = 0; i < tabs.length; i++) {
            final int n = i;
            addDrawableChild(new PhotoButton(x + 6 + i * tw, y + 4, tw - 2, 16, t("tab." + tabs[i]), b -> { tab = n; rebuild(); })
                    .toggled(() -> tab == n));
        }
        int ry = y + 28;
        switch (tab) {
            case 0 -> {
                for (int i = 0; i < PhotoMode.FILTERS.length; i++) {
                    final int idx = i;
                    addDrawableChild(new PhotoButton(x + 6, ry, PW - 12, 17, t("filter." + PhotoMode.FILTERS[i]),
                            b -> PhotoMode.setFilter(client, idx)).toggled(() -> PhotoMode.filterIndex() == idx));
                    ry += 19;
                }
            }
            case 1 -> {
                addDrawableChild(new PhotoButton(x + 6, ry, PW - 12, 17, net.minecraft.text.Text.literal(""), b -> { PhotoMode.toggleManual(client); rebuild(); }) {
                    @Override
                    public net.minecraft.text.Text getMessage() { return t(cfg.photoManual ? "mode.m" : "mode.p"); }
                }.toggled(() -> cfg.photoManual));
                ry += 24;
                boolean man = cfg.photoManual;
                for (PhotoButton b : stepRow(x + 0, ry, "iso", () -> String.valueOf(cfg.photoIso),
                        () -> PhotoMode.stepIso(client, -1), () -> PhotoMode.stepIso(client, 1))) b.active = man;
                ry += 22;
                for (PhotoButton b : stepRow(x + 0, ry, "shutter", () -> "1/" + cfg.photoShutter,
                        () -> PhotoMode.stepShutter(client, 1), () -> PhotoMode.stepShutter(client, -1))) b.active = man;
                ry += 22;
                for (PhotoButton b : stepRow(x + 0, ry, "aperture", () -> "F" + (cfg.photoAperture % 1 == 0 ? String.valueOf((int) cfg.photoAperture) : String.valueOf(cfg.photoAperture)),
                        () -> PhotoMode.stepAperture(client, -1), () -> PhotoMode.stepAperture(client, 1))) b.active = man;
                ry += 22;
                stepRow(x + 0, ry, "ev", () -> (cfg.photoEv > 0 ? "+" : "") + String.format(Locale.ROOT, "%.1f", cfg.photoEv * 0.5),
                        () -> PhotoMode.changeEv(client, -1), () -> PhotoMode.changeEv(client, 1));
                ry += 22;
            }
            case 2 -> {
                stepRow(x + 0, ry, "wb", () -> t("wb." + PhotoMode.WB[cfg.photoWb]).getString(),
                        () -> PhotoMode.stepWb(client, -1), () -> PhotoMode.stepWb(client, 1));
                ry += 24;
                addDrawableChild(new PhotoButton(x + 6, ry, PW - 12, 17, t("hdr"), b -> PhotoMode.toggleHdr()).toggled(() -> cfg.photoHdr));
                ry += 19;
            }
            case 4 -> {
                addDrawableChild(new PhotoButton(x + 6, ry, PW - 12, 17, net.minecraft.text.Text.literal(""), b -> { PhotoMode.cycleFocus(client); rebuild(); }) {
                    @Override
                    public net.minecraft.text.Text getMessage() { return t("focus.mode." + cfg.photoFocus); }
                }.toggled(() -> cfg.photoFocus > 0));
                ry += 24;
                for (PhotoButton b : stepRow(x + 0, ry, "focusdist", () -> String.format(Locale.ROOT, "%.1f m", cfg.photoFocusDist),
                        () -> PhotoMode.stepFocusDist(client, 1 / 1.25), () -> PhotoMode.stepFocusDist(client, 1.25))) b.active = cfg.photoFocus == 2;
                ry += 22;
                rows.add(new Row(ry, "blur", () -> Math.round(PhotoMode.dofStrength() * 100) + "%"));
                ry += 20;
            }
            default -> {
                stepRow(x + 0, ry, "aspect", () -> PhotoMode.ASPECTS[cfg.photoAspect][0] == 0 ? t("aspect.native").getString()
                                : PhotoMode.ASPECTS[cfg.photoAspect][0] + ":" + PhotoMode.ASPECTS[cfg.photoAspect][1],
                        () -> PhotoMode.stepAspect(-1), () -> PhotoMode.stepAspect(1));
                ry += 24;
                addDrawableChild(new PhotoButton(x + 6, ry, PW - 12, 17, net.minecraft.text.Text.literal(""), b -> PhotoMode.toggleGrid()) {
                    @Override
                    public net.minecraft.text.Text getMessage() { return t("gridtype", t("grid." + PhotoMode.GRIDS[cfg.photoGridType]).getString()); }
                }.toggled(() -> cfg.photoGridType > 0));
                ry += 19;
                addDrawableChild(new PhotoButton(x + 6, ry, PW - 12, 17, net.minecraft.text.Text.literal(""), b -> PhotoMode.cycleTimer()) {
                    @Override
                    public net.minecraft.text.Text getMessage() { return cfg.photoTimer > 0 ? t("timer.value", cfg.photoTimer) : t("timer.off"); }
                }.toggled(() -> cfg.photoTimer > 0));
                ry += 19;
                addDrawableChild(new PhotoButton(x + 6, ry, PW - 12, 17, t("mirror"), b -> PhotoMode.toggleMirror()).toggled(() -> cfg.photoMirror));
                ry += 19;
            }
        }
        ry += 6;
        addDrawableChild(new PhotoButton(x + 6, ry, PW - 12, 17, t("done"), b -> close()));
        panelH = ry + 17 + 6 - y;
    }

    @Override
    public void render(DrawContext g, int mx, int my, float delta) {
        int x = width - PW - 8, y = 26;
        g.fill(x, y, x + PW, y + panelH, 0xD0000000);
        UiUtil.outline(g, x, y, PW, panelH, 0xFF3A3A3A);
        for (Row r : rows) {
            g.drawText(textRenderer, t(r.label()).getString(), x + 8, r.y() + 4, 0xFFA8A8A8, false);
            String v = r.value().get();
            g.drawText(textRenderer, v, x + PW - 58 - textRenderer.getWidth(v), r.y() + 4, 0xFFFFFFFF, false);
        }
        super.render(g, mx, my, delta);
    }
}
