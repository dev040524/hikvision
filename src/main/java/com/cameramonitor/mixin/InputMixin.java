package com.cameramonitor.mixin;

import com.cameramonitor.PhotoMode;
import net.minecraft.client.input.Input;
import net.minecraft.util.math.Vec2f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Замедление при включённом фотоаппарате: масштабируется вектор движения на клиенте при вводе.
 * Атрибуты игрока не меняются, поэтому на серверах ничего не нужно синхронизировать и нечему «залипнуть».
 */
@Mixin(Input.class)
public abstract class InputMixin {
    @Inject(method = "getMovementInput", at = @At("RETURN"), cancellable = true, require = 0)
    private void cameramonitor$slow(CallbackInfoReturnable<Vec2f> cir) {
        float f = PhotoMode.moveFactor();
        if (f >= 0.999f) return;
        Vec2f v = cir.getReturnValue();
        if (v != null) cir.setReturnValue(new Vec2f(v.x * f, v.y * f));
    }
}
