package com.cameramonitor;

import net.minecraft.client.texture.NativeImage;

import java.util.Random;

/**
 * «Проявка» снимка после съёмки (на процессоре, в фоновом потоке): обрезка до выбранного формата кадра,
 * зеркало для селфи, HDR-тонирование и шум по ISO. Яркость, баланс белого и фильтры применены раньше — шейдером.
 */
public final class PhotoDevelop {
    /** aw/ah — формат кадра (0 — как экран), noise — амплитуда шума (0…~0,07). */
    public record Params(int aw, int ah, boolean mirror, boolean hdr, float noise) {}

    private PhotoDevelop() {}

    /** Возвращает готовое изображение; если это не исходное, исходное нужно закрыть самому (проверяйте result != src). */
    public static NativeImage run(NativeImage src, Params p) {
        int sw = src.getWidth(), sh = src.getHeight();
        int cw = sw, ch = sh;
        if (p.aw() > 0 && p.ah() > 0) {
            double target = (double) p.aw() / p.ah(), cur = (double) sw / sh;
            if (cur > target + 0.001) cw = Math.max(1, (int) Math.round(sh * target));
            else if (cur < target - 0.001) ch = Math.max(1, (int) Math.round(sw / target));
        }
        boolean copy = cw != sw || ch != sh || p.mirror();
        boolean tone = p.hdr() || p.noise() > 0.001f;
        if (!copy && !tone) return src;

        int x0 = (sw - cw) / 2, y0 = (sh - ch) / 2;
        NativeImage dst = copy ? new NativeImage(cw, ch, false) : src;
        Random rnd = new Random();
        float noise = p.noise() * 255f * 2f;
        for (int y = 0; y < ch; y++) {
            for (int x = 0; x < cw; x++) {
                int argb = src.getColorArgb(x0 + (p.mirror() ? cw - 1 - x : x), y0 + y);
                if (tone) {
                    float r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
                    if (p.hdr()) {
                        float l = (0.299f * r + 0.587f * g + 0.114f * b) / 255f;
                        float k = 1f + 0.5f * (1f - l) * (1f - l) - 0.14f * l * l; // тени вытягиваем, света сжимаем
                        float lum = l * k;
                        r = r * k; g = g * k; b = b * k;
                        float sat = 1.14f; // HDR слегка поднимает насыщенность
                        r = lum * 255f + (r - lum * 255f) * sat;
                        g = lum * 255f + (g - lum * 255f) * sat;
                        b = lum * 255f + (b - lum * 255f) * sat;
                    }
                    if (noise > 0f) {
                        float n = (rnd.nextFloat() - 0.5f) * noise;
                        r += n; g += n * 0.9f; b += n * 1.1f;
                    }
                    int ir = Math.max(0, Math.min(255, Math.round(r)));
                    int ig = Math.max(0, Math.min(255, Math.round(g)));
                    int ib = Math.max(0, Math.min(255, Math.round(b)));
                    argb = 0xFF000000 | ir << 16 | ig << 8 | ib;
                } else {
                    argb |= 0xFF000000;
                }
                dst.setColorArgb(x, y, argb);
            }
        }
        return dst;
    }
}
