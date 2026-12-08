package com.cameramonitor.mixin;

import com.cameramonitor.PhotoMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Вид от третьего лица (селфи): предмет в руке игрока не рисуется. */
@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerHeldItemMixin {
    @Inject(method = "updateRenderState(Lnet/minecraft/client/network/AbstractClientPlayerEntity;Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;F)V",
            at = @At("RETURN"), require = 0)
    private void cameramonitor$hideItem(AbstractClientPlayerEntity player, PlayerEntityRenderState state, float tickProgress, CallbackInfo ci) {
        if (!PhotoMode.active() || player != MinecraftClient.getInstance().player) return;
        state.rightHandItemState.clear();
        state.leftHandItemState.clear();
    }
}
