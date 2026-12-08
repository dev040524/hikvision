package com.cameramonitor;

import com.cameramonitor.mixin.GameRendererAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Identifier;

/** Включает пост-эффект (шейдер) темы на время просмотра камеры. */
public final class PostFx {
    private PostFx() {}

    public static boolean apply(MinecraftClient c, String id, int weakLevel) {
        if (!ModConfig.get().useShader) return false;
        try {
            ((GameRendererAccessor) (Object) c.gameRenderer)
                    .cameramonitor$setPostProcessor(Identifier.of("cameramonitor", "feed_" + id + (weakLevel > 0 ? "_w" + weakLevel : "")));
            return true;
        } catch (Throwable t) { // миксин не применился — работаем без шейдера
            return false;
        }
    }

    /** Включает пост-эффект по имени файла в post_effect (фильтры фотоаппарата; не зависит от настройки useShader). */
    public static boolean applyNamed(MinecraftClient c, String name) {
        try {
            ((GameRendererAccessor) (Object) c.gameRenderer)
                    .cameramonitor$setPostProcessor(Identifier.of("cameramonitor", name));
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static void clear(MinecraftClient c) {
        c.gameRenderer.clearPostProcessor();
    }
}
