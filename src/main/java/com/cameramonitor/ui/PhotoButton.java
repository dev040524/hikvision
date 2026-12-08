package com.cameramonitor.ui;

import com.cameramonitor.Sfx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.sound.SoundManager;

import java.util.function.BooleanSupplier;

/** Кнопка интерфейса фотоаппарата: тёмная, с оранжевым акцентом (подложку игры закрываем так же, как в ThemedButton). */
public class PhotoButton extends ButtonWidget {
    public static final int BG = 0xFF111111, EDGE = 0xFF4A4A4A, ORANGE = 0xFFFF7A00;
    private BooleanSupplier toggled = () -> false;

    public PhotoButton(int x, int y, int w, int h, net.minecraft.text.Text label, PressAction action) {
        super(x, y, w, h, label, action, DEFAULT_NARRATION_SUPPLIER);
    }

    public PhotoButton toggled(BooleanSupplier s) { this.toggled = s; return this; }

    @Override
    public void playDownSound(SoundManager soundManager) {
        Sfx.photoClick();
    }

    @Override
    public void drawIcon(DrawContext g, int mx, int my, float delta) {
        boolean on = toggled.getAsBoolean();
        boolean hov = isHovered() && active;
        int bg = on ? ORANGE : hov ? 0xFF2A2A2A : 0xFF1B1B1B;
        int border = on || hov ? ORANGE : EDGE;
        int fg = !active ? 0xFF707070 : on ? 0xFF000000 : 0xFFFFFFFF;
        g.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), BG);
        g.fill(getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() - 1, bg);
        UiUtil.outline(g, getX(), getY(), getWidth(), getHeight(), border);
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        net.minecraft.text.Text m = getMessage();
        g.drawText(tr, m, getX() + (getWidth() - tr.getWidth(m)) / 2, getY() + (getHeight() - 8) / 2, fg, false);
    }
}
