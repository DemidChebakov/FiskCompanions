package com.dchebakov.fiskcompanions.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.BaseSkin;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.fiskmods.heroes.common.data.var.Vars;
import com.fiskmods.heroes.common.hero.HeroIteration;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * 3D preview of a hero suit for GUIs: the suit fully transformed on a client-side stand-in that is never spawned.
 * Turns slowly until the player drags it with the left mouse button.
 */
@SideOnly(Side.CLIENT)
public class HeroPreview {

    private EntityFiskHero entity;
    private String shownKey;
    private float yaw = 20.0F;
    private boolean dragging, userRotated;
    private int dragX;
    private BaseSkin skin = BaseSkin.PLAYER;

    public void show(String heroKey) {
        if (heroKey == null || heroKey.equals(shownKey)) {
            return;
        }
        shownKey = heroKey;
        HeroIteration iter = FiskBridge.lookup(heroKey);
        Minecraft mc = Minecraft.getMinecraft();
        if (iter == null || mc.theWorld == null) {
            entity = null;
            return;
        }
        entity = new EntityFiskHero(mc.theWorld); // fresh per suit, so no transformation state carries over
        entity.setSkin(skin, "");
        entity.showSuit(iter);
        FiskBridge.previewSuitUp(entity);
    }

    public BaseSkin getSkin() {
        return skin;
    }

    public void setSkin(BaseSkin skin) {
        this.skin = skin;
        if (entity != null) {
            entity.setSkin(skin, ""); // "" = the viewing player's own skin
        }
    }

    public void tick() {
        if (entity != null) {
            entity.tickPreview(); // drives transformation timers and suit renderer animations
        }
        if (!userRotated && !dragging) {
            yaw += 1.5F;
        }
    }

    float getYaw() {
        return yaw;
    }

    /** The mouse was pressed on the preview: turn the character while it is held. */
    public void mousePressed(int mx, int button) {
        if (button == 0) {
            dragging = true;
            dragX = mx;
        }
    }

    public void mouseDragged(int mx) {
        if (dragging) {
            yaw -= (mx - dragX) * 2.5F;
            dragX = mx;
            userRotated = true;
        }
    }

    public void mouseReleased() {
        dragging = false;
    }

    /** Draws the character and the hint into a box of the menu. */
    public void draw(FontRenderer font, int x, int y, int w, int h, float partialTicks) {
        if (entity != null) {
            float size = Math.max(1.0F, Vars.SCALE.get(entity));
            float shownYaw = yaw + (userRotated || dragging ? 0.0F : 1.5F * partialTicks);
            drawEntity(x + w / 2, y + h - 11, (int) (Math.min(h * 0.36F, w * 0.46F) / size), shownYaw, entity);
        }
        String hint = StatCollector.translateToLocal("gui.fiskcompanions.drag_rotate");
        float s = 0.75F;
        GL11.glPushMatrix();
        GL11.glTranslatef(x + (int) ((w - font.getStringWidth(hint) * s) / 2), y + h - 9, 0.0F);
        GL11.glScalef(s, s, 1.0F);
        font.drawStringWithShadow(hint, 0, 0, 0x777777);
        GL11.glPopMatrix();
    }

    /** Same setup as vanilla {@code GuiInventory.func_147046_a}, with a free yaw instead of following the mouse. */
    private static void drawEntity(int x, int y, int scale, float yaw, EntityFiskHero entity) {
        GL11.glEnable(GL11.GL_COLOR_MATERIAL);
        GL11.glPushMatrix();
        GL11.glTranslatef(x, y, 50.0F);
        GL11.glScalef(-scale, scale, scale);
        GL11.glRotatef(180.0F, 0.0F, 0.0F, 1.0F);
        GL11.glRotatef(135.0F, 0.0F, 1.0F, 0.0F);
        RenderHelper.enableStandardItemLighting();
        GL11.glRotatef(-135.0F, 0.0F, 1.0F, 0.0F);
        GL11.glRotatef(-10.0F, 1.0F, 0.0F, 0.0F);
        entity.renderYawOffset = entity.prevRenderYawOffset = yaw;
        entity.rotationYaw = entity.prevRotationYaw = yaw;
        entity.rotationYawHead = entity.prevRotationYawHead = yaw;
        entity.rotationPitch = entity.prevRotationPitch = 0.0F;
        GL11.glTranslatef(0.0F, entity.yOffset, 0.0F);
        RenderManager.instance.playerViewY = 180.0F;
        RenderManager.instance.renderEntityWithPosYaw(entity, 0.0D, 0.0D, 0.0D, 0.0F, 1.0F);
        GL11.glPopMatrix();
        RenderHelper.disableStandardItemLighting();
        GL11.glDisable(GL12.GL_RESCALE_NORMAL);
        OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
    }
}
