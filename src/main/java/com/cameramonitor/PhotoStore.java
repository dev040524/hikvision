package com.cameramonitor;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/** Фотографии (в папке screenshots игры, файлы photo_*.png), съёмка кадра и уменьшенные копии для интерфейса. */
public final class PhotoStore {
    public static final int THUMB_W = 128, THUMB_H = 72;
    /** Снимки лежат в папке скриншотов игры; из них в библиотеку попадают только файлы фотоаппарата. */
    public static final String PREFIX = "photo_";

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "hikvision-photo-io");
        t.setDaemon(true);
        return t;
    });

    private static NativeImageBackedTexture lastThumb;
    private static Identifier lastThumbId;
    private static int session, base = -1;

    private PhotoStore() {}

    public static Path dir() {
        return FabricLoader.getInstance().getGameDir().resolve("screenshots");
    }

    public static int count() { return list().size(); }

    /** Новые снимки первыми. */
    public static List<Path> list() {
        List<Path> out = new ArrayList<>();
        Path d = dir();
        if (!Files.isDirectory(d)) return out;
        try (Stream<Path> s = Files.list(d)) {
            s.filter(p -> {
                String n = p.getFileName().toString().toLowerCase();
                return n.startsWith(PREFIX) && n.endsWith(".png");
            }).forEach(out::add);
        } catch (IOException e) {
            CameraMonitorClient.LOG.warn("Не удалось прочитать папку фотографий", e);
        }
        out.sort(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed());
        return out;
    }

    public static int sessionShots() { return session; }

    /** Сбросить кэш счётчика (после удаления фотографии). */
    public static void invalidate() {
        base = -1;
        session = 0;
    }

    /** Число фотографий (папка читается один раз, дальше учитываются снимки сессии). */
    public static int total() {
        if (base < 0) base = count();
        return base + session;
    }

    public static Identifier lastThumbId() { return lastThumbId; }

    /** Снимает текущий кадр (мир уже с фильтром, интерфейса ещё нет), проявляет, сохраняет PNG и обновляет превью. */
    public static void capture(MinecraftClient c, PhotoDevelop.Params params) {
        try {
            ScreenshotRecorder.takeScreenshot(c.getFramebuffer(), image -> {
                String name = PREFIX + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss.SSS")) + ".png";
                Path file = dir().resolve(name);
                c.execute(() -> session++);
                IO.execute(() -> {
                    NativeImage out = image;
                    try {
                        out = PhotoDevelop.run(image, params);
                        Files.createDirectories(file.getParent());
                        out.writeTo(file);
                        NativeImage ready = out;
                        c.execute(() -> {
                            try {
                                updateThumb(c, ready);
                            } catch (Throwable t) {
                                CameraMonitorClient.LOG.warn("Не удалось сделать превью фотографии", t);
                            } finally {
                                ready.close();
                                if (ready != image) image.close();
                            }
                        });
                    } catch (Throwable t) {
                        CameraMonitorClient.LOG.error("Не удалось сохранить фотографию " + file, t);
                        if (out != image) out.close();
                        image.close();
                    }
                });
            });
        } catch (Throwable t) {
            CameraMonitorClient.LOG.error("Съёмка не удалась", t);
        }
    }

    private static void updateThumb(MinecraftClient c, NativeImage src) {
        if (lastThumb == null) {
            lastThumb = new NativeImageBackedTexture("cameramonitor_photo_thumb", THUMB_W, THUMB_H, false);
            lastThumbId = Identifier.of(CameraMonitorClient.MOD_ID, "photo_thumb");
            c.getTextureManager().registerTexture(lastThumbId, lastThumb);
        }
        NativeImage dst = lastThumb.getImage();
        if (dst == null) return;
        scale(src, dst);
        lastThumb.upload();
    }

    /** Освобождает текстуру превью (вызывать в потоке рендера). */
    public static void release(MinecraftClient c) {
        if (lastThumbId != null) c.getTextureManager().destroyTexture(lastThumbId);
        lastThumb = null;
        lastThumbId = null;
        session = 0;
        base = -1;
    }

    public static NativeImage read(Path p) throws IOException {
        try (InputStream in = Files.newInputStream(p)) {
            return NativeImage.read(in);
        }
    }

    /** Уменьшение/растяжение src до размеров dst с усреднением по нескольким точкам. */
    public static void scale(NativeImage src, NativeImage dst) {
        int sw = src.getWidth(), sh = src.getHeight(), dw = dst.getWidth(), dh = dst.getHeight();
        int bx = Math.max(1, sw / dw), by = Math.max(1, sh / dh);
        int stepX = Math.max(1, bx / 3), stepY = Math.max(1, by / 3);
        for (int y = 0; y < dh; y++) {
            for (int x = 0; x < dw; x++) {
                int sx = (int) ((long) x * sw / dw), sy = (int) ((long) y * sh / dh);
                int r = 0, g = 0, b = 0, n = 0;
                for (int oy = 0; oy < by; oy += stepY) {
                    for (int ox = 0; ox < bx; ox += stepX) {
                        int argb = src.getColorArgb(Math.min(sw - 1, sx + ox), Math.min(sh - 1, sy + oy));
                        r += (argb >> 16) & 0xFF;
                        g += (argb >> 8) & 0xFF;
                        b += argb & 0xFF;
                        n++;
                    }
                }
                dst.setColorArgb(x, y, 0xFF000000 | (r / n) << 16 | (g / n) << 8 | (b / n));
            }
        }
    }
}
