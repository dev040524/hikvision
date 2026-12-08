package com.cameramonitor;

import net.minecraft.util.math.Vec3d;

/**
 * Состояние «виртуальной камеры», которое применяет CameraMixin.
 * ABSOLUTE — позиция и углы задаются полностью (блок, рука).
 * OFFSET — позиция и базовый взгляд берутся у игры (камера на голове: игра сама ведёт камеру сущности),
 * мы добавляем только небольшой осмотр на WASD.
 */
public final class CameraView {
    public static final CameraView INSTANCE = new CameraView();

    private boolean active, absolute, selfie, selfieRight = true;
    private double x, y, z;
    private float yaw, pitch, zoom = 1f;
    private float selfieSide = 1f, selfieTarget = 1f;
    private long sideNanos;

    public void setAbsolute(Vec3d p, float yaw, float pitch, float zoom) {
        this.x = p.x;
        this.y = p.y;
        this.z = p.z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.zoom = zoom;
        this.absolute = true;
        this.selfie = false;
        this.active = true;
    }

    public void setOffset(float yawOffset, float pitchOffset, float zoom) {
        this.yaw = yawOffset;
        this.pitch = pitchOffset;
        this.zoom = zoom;
        this.absolute = false;
        this.selfie = false;
        this.active = true;
    }

    /** Селфи: камера перед игроком на вытянутой руке, направлена на его персонажа (положение считает CameraMixin каждый кадр). */
    public void setSelfie(boolean rightArm) {
        this.selfieRight = rightArm;
        if (!this.selfie) { // первый вход: камера со стороны руки, дальше сторону выбирает направление движения
            this.selfieSide = this.selfieTarget = rightArm ? 1f : -1f;
            this.sideNanos = 0;
        }
        this.selfie = true;
        this.absolute = false;
        this.zoom = 1f;
        this.yaw = 0f;
        this.pitch = 0f;
        this.active = true;
    }

    public void deactivate() { active = false; selfie = false; }

    /** В какую сторону от игрока ставить камеру в селфи: +1 — вправо, −1 — влево (плавно переключается). */
    public void selfieTarget(float side) { this.selfieTarget = side; }

    /** Текущее (сглаженное) положение камеры сбоку, −1…+1; вызывается каждый кадр из CameraMixin. */
    public float stepSide() {
        long now = System.nanoTime();
        float dt = sideNanos == 0 ? 0f : Math.min(0.1f, (now - sideNanos) / 1e9f);
        sideNanos = now;
        selfieSide += (selfieTarget - selfieSide) * Math.min(1f, dt * 6f);
        return selfieSide;
    }

    public float selfieSide() { return selfieSide; }
    public boolean isActive() { return active; }
    public boolean absolute() { return absolute; }
    public boolean selfie() { return selfie; }
    public boolean selfieRight() { return selfieRight; }
    public double x() { return x; }
    public double y() { return y; }
    public double z() { return z; }
    public float yaw() { return yaw; }
    public float pitch() { return pitch; }
    public float zoom() { return zoom; }
}
