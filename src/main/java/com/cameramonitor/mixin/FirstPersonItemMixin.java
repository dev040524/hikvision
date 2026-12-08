package com.cameramonitor.mixin;

import com.cameramonitor.PhotoMode;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Вид от первого лица в режиме съёмки: рука с фотоаппаратом (головой) не рисуется. */
@Mixin(HeldItemRenderer.class)
public abstract class FirstPersonItemMixin {
    @Inject(method = "renderFirstPersonItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void cameramonitor$hide(AbstractClientPlayerEntity player, float tickProgress, float pitch, Hand hand,
                                    float swingProgress, ItemStack item, float equipProgress, MatrixStack matrices,
                                    @Coerce Object queue, int light, CallbackInfo ci) {
        if (PhotoMode.active() && PhotoMode.isCamera(item)) ci.cancel();
    }
}
