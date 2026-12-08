package com.cameramonitor.mixin;

import com.cameramonitor.CameraView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.Camera;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    protected abstract void setPos(double x, double y, double z);

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Shadow
    public abstract float getYaw();

    @Shadow
    public abstract float getPitch();

    @Inject(method = "update", at = @At("RETURN"))
    private void cameramonitor$override(CallbackInfo ci) {
        CameraView v = CameraView.INSTANCE;
        if (!v.isActive()) return;
        if (v.selfie()) {
            cameramonitor$selfie(v);
        } else if (v.absolute()) {
            setPos(v.x(), v.y(), v.z());
            setRotation(v.yaw(), v.pitch());
        } else {
            // Камера сущности (вид «глазами»): положение и взгляд уже выставила игра — добавляем только осмотр.
            setRotation(getYaw() + v.yaw(), Math.max(-90f, Math.min(90f, getPitch() + v.pitch())));
        }
    }

    /** Селфи: камера на вытянутой руке перед игроком (чуть сбоку, со стороны руки) и смотрит ему в лицо. */
    private void cameramonitor$selfie(CameraView v) {
        MinecraftClient c = MinecraftClient.getInstance();
        ClientPlayerEntity p = c.player;
        if (p == null) return;
        float d = c.getRenderTickCounter().getTickProgress(false);
        Vec3d eye = p.getCameraPosVec(d);
        double ry = Math.toRadians(p.getYaw(d)), rp = Math.toRadians(p.getPitch(d));
        Vec3d fwd = new Vec3d(-Math.sin(ry) * Math.cos(rp), -Math.sin(rp), Math.cos(ry) * Math.cos(rp));
        Vec3d right = new Vec3d(-Math.cos(ry), 0, -Math.sin(ry));
        double side = v.stepSide() * 0.6; // камера слева или справа — в сторону, куда идёт игрок
        Vec3d pos = eye.add(fwd.multiply(1.3)).add(right.multiply(side)).add(0, 0.05, 0);
        Vec3d to = eye.subtract(pos);
        double len = Math.max(1e-4, to.length());
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        float pitch = (float) Math.toDegrees(-Math.asin(to.y / len));
        setPos(pos.x, pos.y, pos.z);
        setRotation(yaw, pitch);
    }
}
