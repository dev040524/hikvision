package com.cameramonitor.mixin;

import com.cameramonitor.PhotoMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * В режиме съёмки вместо всего игрового интерфейса рисуется только видоискатель. Отменяется весь InGameHud.render,
 * поэтому пропадают хотбар, чат, мини-карты и HUD любых модов, которые рисуются из него.
 */
@Mixin(value = InGameHud.class, priority = 100)
public abstract class InGameHudMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void cameramonitor$photoHud(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
        if (!PhotoMode.active()) return;
        PhotoMode.markHudHooked();
        PhotoMode.hudFrame(context, MinecraftClient.getInstance());
        ci.cancel();
    }
}
