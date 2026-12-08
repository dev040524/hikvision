package com.cameramonitor.ui;

import com.cameramonitor.CameraMonitorClient;
import com.cameramonitor.PhotoStore;
import com.cameramonitor.Sfx;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Библиотека фотографий (открывается назначенной игроком клавишей инвентаря): сетка превью,
 * просмотр во весь экран, листание и удаление.
 */
public class PhotoGalleryScreen extends Screen {
    private record Thumb(Path file, Identifier id, NativeImageBackedTexture tex) {}

    private final List<Path> files = new ArrayList<>();
    private final List<Thumb> thumbs = new ArrayList<>();
    private int page, cols = 4, rows = 3, view = -1, counter;
    private Identifier bigId;
    private NativeImageBackedTexture bigTex;
    private int bigW, bigH;
    private Text status = Text.empty();
    private long statusUntil;

    public PhotoGalleryScreen() {
        super(Text.translatable("cameramonitor.photo.gallery"));
        files.addAll(PhotoStore.list());
    }

    private static Text t(String k, Object... a) { return Text.translatable("cameramonitor.photo." + k, a); }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void renderBackground(DrawContext c, int mx, int my, float d) {
        c.fill(0, 0, width, height, 0xF0080808);
    }

    private int perPage() { return cols * rows; }

    private int pages() { return Math.max(1, (files.size() + perPage() - 1) / perPage()); }

    @Override
    protected void init() {
        cols = Math.max(1, Math.min(4, (width - 24) / 136));
        rows = Math.max(1, Math.min(3, (height - 70) / 80));
        page = Math.max(0, Math.min(page, pages() - 1));
        clearChildren();
        addDrawableChild(new PhotoButton(width - 66, 8, 58, 18, t("close"), b -> close()));
        if (view < 0) {
            loadPage();
            int gw = cols * 136, gx = (width - gw) / 2;
            for (int i = 0; i < thumbs.size(); i++) {
                final int n = page * perPage() + i;
                Thumb th = thumbs.get(i);
                int x = gx + (i % cols) * 136 + 4, y = 36 + (i / cols) * 80;
                addDrawableChild(new ThumbButton(x, y, th, b -> openView(n)));
            }
            addDrawableChild(new PhotoButton(width / 2 - 66, height - 28, 60, 18, Text.literal("◀"), b -> { page--; init(); }))
                    .active = page > 0;
            addDrawableChild(new PhotoButton(width / 2 + 6, height - 28, 60, 18, Text.literal("▶"), b -> { page++; init(); }))
                    .active = page < pages() - 1;
        } else {
            addDrawableChild(new PhotoButton(8, 8, 58, 18, t("back"), b -> { freeBig(); view = -1; init(); }));
            addDrawableChild(new PhotoButton(width / 2 - 66, height - 28, 60, 18, Text.literal("◀"), b -> openView(view - 1)))
                    .active = view > 0;
            addDrawableChild(new PhotoButton(width / 2 + 6, height - 28, 60, 18, Text.literal("▶"), b -> openView(view + 1)))
                    .active = view < files.size() - 1;
            addDrawableChild(new PhotoButton(width - 134, 8, 62, 18, t("delete"), b -> deleteCurrent()));
            addDrawableChild(new PhotoButton(width - 240, 8, 100, 18, t("copy"), b -> copyCurrent()));
        }
    }

    private void freeThumbs() {
        for (Thumb th : thumbs) client.getTextureManager().destroyTexture(th.id());
        thumbs.clear();
    }

    private void freeBig() {
        if (bigId != null) client.getTextureManager().destroyTexture(bigId);
        bigId = null;
        bigTex = null;
    }

    private void loadPage() {
        freeThumbs();
        int from = page * perPage(), to = Math.min(files.size(), from + perPage());
        for (int i = from; i < to; i++) {
            Path f = files.get(i);
            try {
                NativeImage img = PhotoStore.read(f);
                try {
                    NativeImageBackedTexture tex = new NativeImageBackedTexture("cameramonitor_gallery_" + counter, PhotoStore.THUMB_W, PhotoStore.THUMB_H, false);
                    NativeImage dst = tex.getImage();
                    if (dst != null) PhotoStore.scale(img, dst);
                    tex.upload();
                    Identifier id = Identifier.of(CameraMonitorClient.MOD_ID, "gallery/" + (counter++));
                    client.getTextureManager().registerTexture(id, tex);
                    thumbs.add(new Thumb(f, id, tex));
                } finally {
                    img.close();
                }
            } catch (IOException | RuntimeException e) {
                CameraMonitorClient.LOG.warn("Не удалось прочитать фотографию " + f, e);
                files.remove(i);
                i--;
                to = Math.min(files.size(), to);
            }
        }
    }

    private void openView(int index) {
        if (index < 0 || index >= files.size()) return;
        freeBig();
        view = index;
        try {
            NativeImage img = PhotoStore.read(files.get(index));
            try {
                int maxW = width - 24, maxH = height - 80;
                double k = Math.min((double) maxW / img.getWidth(), (double) maxH / img.getHeight());
                bigW = Math.max(16, (int) (img.getWidth() * k));
                bigH = Math.max(16, (int) (img.getHeight() * k));
                bigTex = new NativeImageBackedTexture("cameramonitor_gallery_big_" + counter, bigW, bigH, false);
                NativeImage dst = bigTex.getImage();
                if (dst != null) PhotoStore.scale(img, dst);
                bigTex.upload();
                bigId = Identifier.of(CameraMonitorClient.MOD_ID, "gallery/" + (counter++));
                client.getTextureManager().registerTexture(bigId, bigTex);
            } finally {
                img.close();
            }
        } catch (IOException | RuntimeException e) {
            CameraMonitorClient.LOG.warn("Не удалось открыть фотографию", e);
        }
        freeThumbs();
        init();
    }

    private void copyCurrent() {
        if (view < 0 || view >= files.size()) return;
        com.cameramonitor.PhotoClipboard.copy(client, files.get(view), r -> {
            status = switch (r) {
                case IMAGE -> t("copied.image");
                case PATH -> t("copied.path");
                case FAIL -> t("copied.fail");
            };
            statusUntil = System.currentTimeMillis() + 3000;
        });
    }

    private void deleteCurrent() {
        if (view < 0 || view >= files.size()) return;
        try {
            Files.deleteIfExists(files.get(view));
        } catch (IOException e) {
            CameraMonitorClient.LOG.warn("Не удалось удалить фотографию", e);
            return;
        }
        files.remove(view);
        PhotoStore.invalidate();
        freeBig();
        if (files.isEmpty()) {
            view = -1;
            init();
        } else {
            openView(Math.min(view, files.size() - 1));
        }
    }

    @Override
    public void removed() {
        freeThumbs();
        freeBig();
        Sfx.photoClick();
    }

    @Override
    public void render(DrawContext g, int mx, int my, float delta) {
        renderBackground(g, mx, my, delta);
        g.fill(0, 0, width, 34, 0xFF111111);
        g.fill(0, 34, width, 35, PhotoButton.ORANGE);
        g.drawText(textRenderer, t("gallery").getString().toUpperCase(), 76, 13, 0xFFFFFFFF, false);
        String info = view < 0 ? t("page", page + 1, pages()).getString() + "   " + files.size() + " " + t("photos").getString()
                : (view + 1) + "/" + files.size() + "   " + files.get(view).getFileName();
        g.drawText(textRenderer, info, width / 2 - textRenderer.getWidth(info) / 2, height - 46, 0xFFA8A8A8, false);
        if (view >= 0 && bigId != null) {
            int x = (width - bigW) / 2, y = 42;
            UiUtil.outline(g, x - 2, y - 2, bigW + 4, bigH + 4, PhotoButton.ORANGE);
            g.drawTexture(RenderPipelines.GUI_TEXTURED, bigId, x, y, 0f, 0f, bigW, bigH, bigW, bigH);
        } else if (view < 0 && files.isEmpty()) {
            String e = t("empty").getString();
            g.drawText(textRenderer, e, (width - textRenderer.getWidth(e)) / 2, height / 2, 0xFFA8A8A8, false);
        }
        super.render(g, mx, my, delta);
        if (System.currentTimeMillis() < statusUntil) {
            String s = status.getString();
            int sw = textRenderer.getWidth(s) + 16, sx = (width - sw) / 2, sy = height - 70;
            g.fill(sx, sy, sx + sw, sy + 16, 0xE0111111);
            UiUtil.outline(g, sx, sy, sw, 16, PhotoButton.ORANGE);
            g.drawText(textRenderer, s, sx + 8, sy + 4, 0xFFFFFFFF, false);
        }
    }

    /** Превью-кнопка: картинка в рамке. */
    private static final class ThumbButton extends ButtonWidget {
        private final Thumb thumb;

        ThumbButton(int x, int y, Thumb thumb, PressAction action) {
            super(x, y, PhotoStore.THUMB_W, PhotoStore.THUMB_H, net.minecraft.text.Text.literal(""), action, DEFAULT_NARRATION_SUPPLIER);
            this.thumb = thumb;
        }

        @Override
        public void playDownSound(net.minecraft.client.sound.SoundManager sm) {
            Sfx.photoClick();
        }

        @Override
        public void drawIcon(DrawContext g, int mx, int my, float delta) {
            g.fill(getX() - 2, getY() - 2, getX() + getWidth() + 2, getY() + getHeight() + 2, 0xFF080808);
            g.drawTexture(RenderPipelines.GUI_TEXTURED, thumb.id(), getX(), getY(), 0f, 0f, getWidth(), getHeight(), getWidth(), getHeight());
            UiUtil.outline(g, getX() - 2, getY() - 2, getWidth() + 4, getHeight() + 4, isHovered() ? PhotoButton.ORANGE : 0xFF3A3A3A);
        }
    }
}
