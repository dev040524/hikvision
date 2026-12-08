package com.cameramonitor.mixin;

import com.cameramonitor.PhotoMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;
import net.minecraft.client.model.ModelPart;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Селфи: рука с фотоаппаратом вытянута вперёд, как будто игрок держит камеру перед собой. */
@Mixin(BipedEntityModel.class)
public abstract class BipedModelMixin {
    @Inject(method = "setAngles(Lnet/minecraft/client/render/entity/state/BipedEntityRenderState;)V", at = @At("RETURN"), require = 0)
    private void cameramonitor$selfieArm(BipedEntityRenderState state, CallbackInfo ci) {
        if (!PhotoMode.active() || !PhotoMode.selfie()) return;
        MinecraftClient c = MinecraftClient.getInstance();
        ClientPlayerEntity p = c.player;
        if (p == null) return;
        // только модель самого игрока (и его броня): у состояния рендера совпадает положение
        Vec3d at = p.getLerpedPos(c.getRenderTickCounter().getTickProgress(false));
        if (Math.abs(state.x - at.x) > 0.05 || Math.abs(state.y - at.y) > 0.05 || Math.abs(state.z - at.z) > 0.05) return;
        BipedEntityModel<?> m = (BipedEntityModel<?>) (Object) this;
        boolean right = PhotoMode.armIsRight();
        ModelPart arm = right ? m.rightArm : m.leftArm;
        arm.pitch = -1.5708f + (float) Math.toRadians(p.getPitch());
        // рука тянется к камере, которая стоит сбоку (CameraMixin): угол от плеча до камеры
        float camX = com.cameramonitor.CameraView.INSTANCE.selfieSide() * 0.6f;
        float shoulder = right ? 0.3f : -0.3f;
        float aim = (float) Math.atan2(camX - shoulder, 1.3);
        arm.yaw = aim;
        // голова поворачивается к объективу (камера стоит сбоку), а не смотрит мимо неё
        m.head.yaw += (float) Math.atan2(camX, 1.3);
        arm.roll = 0f;
    }
}
