package com.dchebakov.fiskcompanions.client.gui;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;

import net.minecraft.client.Minecraft;
import net.minecraft.util.MathHelper;

import org.lwjgl.opengl.GL11;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * A 0-100% slider that looks and handles like the ones in vanilla's options (Music &amp; Sounds): the dark bar with the
 * label on it and a knob to drag; clicking the bar moves the knob there. The value is reported once, on release.
 */
@SideOnly(Side.CLIENT)
public class PercentSlider extends SizedButton {

    private static final int KNOB = 8;

    private final IntFunction<String> label;
    private final IntConsumer onRelease;
    private int value;
    private boolean dragging;

    public PercentSlider(int id, int x, int y, int width, IntFunction<String> label, IntConsumer onRelease) {
        super(id, x, y, width, 20, "");
        this.label = label;
        this.onRelease = onRelease;
        setValue(0);
    }

    public int getValue() {
        return value;
    }

    /** Shows a value from outside (the server's); ignored while the player is dragging the knob. */
    public void setValue(int percent) {
        if (!dragging) {
            show(percent);
        }
    }

    private void show(int percent) {
        value = MathHelper.clamp_int(percent, 0, 100);
        displayString = label.apply(value);
    }

    private void dragTo(int mouseX) {
        show(Math.round((mouseX - (xPosition + KNOB / 2)) * 100.0F / (width - KNOB)));
    }

    /** Always the dark bar, as vanilla sliders. */
    @Override
    public int getHoverState(boolean hovered) {
        return 0;
    }

    /** Called while drawing, between the bar and its label. */
    @Override
    protected void mouseDragged(Minecraft mc, int mouseX, int mouseY) {
        if (!visible) {
            return;
        }
        if (dragging) {
            dragTo(mouseX);
        }
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        int knobX = xPosition + value * (width - KNOB) / 100;
        drawTexturedModalRect(knobX, yPosition, 0, 66, KNOB / 2, 20);
        drawTexturedModalRect(knobX + KNOB / 2, yPosition, 200 - KNOB / 2, 66, KNOB / 2, 20);
    }

    @Override
    public boolean mousePressed(Minecraft mc, int mouseX, int mouseY) {
        if (!super.mousePressed(mc, mouseX, mouseY)) {
            return false;
        }
        dragging = true;
        dragTo(mouseX);
        return true;
    }

    @Override
    public void mouseReleased(int mouseX, int mouseY) {
        if (dragging) {
            dragTo(mouseX);
            dragging = false;
            onRelease.accept(value);
        }
    }
}
