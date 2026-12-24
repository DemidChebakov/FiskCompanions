package com.dchebakov.fiskcompanions.client.gui;

import java.nio.ByteBuffer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.util.StatCollector;

import org.lwjgl.BufferUtils;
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
 * Turns slowly until the player drags it with the left mouse button. A model too big for the box (Big Wheel) is drawn
 * smaller, so all of it stays inside at every angle.
 */
@SideOnly(Side.CLIENT)
public class HeroPreview {

    /** Side of the hidden picture the model is measured in. */
    private static final int PICTURE = 256;
    /** Angles all around, measured before the first frame; later one of them per tick, as suits move and unfold. */
    private static final int ANGLES = 16;
    /** What would make the character smaller than this is an effect (a beam into the sky): it is cut off instead. */
    private static final float SMALLEST = 0.2F;
    /** Free space kept to the left, right and top edge of the box, and what the hint below the feet needs. */
    private static final int EDGE = 3, FLOOR = 11;

    private static Framebuffer picture;
    private static ByteBuffer pixels;

    private EntityFiskHero entity;
    /**
     * How far the model reaches from its feet: up, down and sideways, in blocks, over the last {@link #ANGLES}
     * measurements.
     */
    private float up, down, aside;
    /**
     * Some models stand beside the point they turn around. Their middle then moves sideways like
     * middleCos * cos(yaw) + middleSin * sin(yaw); asideMiddle is how far they reach from there.
     */
    private float middleCos, middleSin, asideMiddle;
    /** Half the width of the measured area in blocks. */
    private float range = 4.0F;
    private int measured;
    /** The last measurements: left, top, right, bottom in blocks, or null where nothing was drawn. */
    private final float[][] seen = new float[ANGLES][];
    private float shownScale;
    private boolean measureNow;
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
        forgetSize();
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
        forgetSize();
        if (entity != null) {
            entity.setSkin(skin, ""); // "" = the viewing player's own skin
        }
    }

    public void tick() {
        if (entity != null) {
            entity.tickPreview(); // drives transformation timers and suit renderer animations
            measureNow = true;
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
            float shownYaw = yaw + (userRotated || dragging ? 0.0F : 1.5F * partialTicks);
            boolean tick = measureNow;
            measure();
            float fits = fit(w, h); // smaller at once, larger again slowly
            if (shownScale == 0.0F || fits < shownScale) shownScale = fits;
            else if (tick) shownScale = Math.min(fits, shownScale * 1.05F);
            float scale = shownScale;
            drawEntity(x + w / 2 - shift(w, h, shownYaw) * scale, y + feet(w, h, scale), scale, shownYaw, entity);
        }
        String hint = StatCollector.translateToLocal("gui.fiskcompanions.drag_rotate");
        float s = 0.75F;
        GL11.glPushMatrix();
        GL11.glTranslatef(x + (int) ((w - font.getStringWidth(hint) * s) / 2), y + h - 9, 0.0F);
        GL11.glScalef(s, s, 1.0F);
        font.drawStringWithShadow(hint, 0, 0, 0x777777);
        GL11.glPopMatrix();
    }

    // ---- keeping big models inside the box ----

    private void forgetSize() {
        measured = 0;
        range = 4.0F;
        shownScale = 0.0F;
    }

    private float usual(int w, int h) {
        return (int) (Math.min(h * 0.36F, w * 0.46F) / Math.max(1.0F, Vars.SCALE.get(entity)));
    }

    /** Wider than the box at the usual size: such a model is kept in the middle, so it can be drawn larger. */
    private boolean centered(int w, int h) {
        return aside * usual(w, h) > w / 2 - EDGE;
    }

    /** Pixels per block: the usual size, or less if the model would leave the box. */
    private float fit(int w, int h) {
        float reach = centered(w, h) ? Math.min(aside, asideMiddle) : aside;
        float usual = usual(w, h), wide = (w / 2 - EDGE) / Math.max(0.01F, reach),
            high = (h - FLOOR - EDGE) / Math.max(0.01F, up + down);
        if (wide < usual * SMALLEST) wide = usual;
        if (high < usual * SMALLEST) high = usual;
        return Math.min(usual, Math.min(wide, high));
    }

    /** Blocks the model's middle is beside the point it turns around at this angle, if it needs centering. */
    private float shift(int w, int h, float angle) {
        return centered(w, h) && asideMiddle < aside ? middle(angle) : 0.0F;
    }

    private float middle(float angle) {
        double a = Math.toRadians(angle);
        return (float) (middleCos * Math.cos(a) + middleSin * Math.sin(a));
    }

    /** Where the feet stand, from the top of the box; higher when something hangs below them, such as a wheel. */
    private int feet(int w, int h, float scale) {
        if ((h - FLOOR - EDGE) / Math.max(0.01F, up + down) < usual(w, h) * SMALLEST) {
            return h - FLOOR; // an effect, not something the character stands on
        }
        return h - FLOOR - Math.max(0, (int) Math.ceil(down * scale) - 3);
    }

    /** Draws the model into a hidden picture and reads how much room it takes. */
    void measure() {
        if (!OpenGlHelper.isFramebufferEnabled()) {
            return; // the box still cuts off what doesn't fit
        }
        int count = measured < ANGLES ? ANGLES : measureNow ? 1 : 0;
        for (int n = 0; n < count; ++n, ++measured) {
            float angle = angle(measured);
            float[] b = bounds(0.0F, 0.0F, 1.0F, angle, 0.0F, 0.0F, range);
            while (b != null && range < 64.0F && reach(b) > range * 0.97F) {
                range *= 2.0F; // it reaches the edge of the picture: step back
                b = bounds(0.0F, 0.0F, 1.0F, angle, 0.0F, 0.0F, range);
            }
            seen[measured % ANGLES] = b;
        }
        if (count > 0) summarize();
        measureNow = false;
    }

    /** 0, 45, 90... and then 22.5, 67.5...: any {@link #ANGLES} in a row are spread evenly. */
    private static float angle(int n) {
        return n * 45.0F + n % ANGLES / 8 * 22.5F;
    }

    private static float reach(float[] b) {
        return Math.max(Math.max(-b[0], b[2]), Math.max(-b[1], b[3]));
    }

    private void summarize() {
        up = down = aside = middleCos = middleSin = asideMiddle = 0.0F;
        float farthest = 0.0F;
        for (int n = 0; n < ANGLES; ++n) {
            float[] b = seen[n];
            if (b == null) continue;
            double a = Math.toRadians(angle(n));
            middleCos += (b[0] + b[2]) / ANGLES * Math.cos(a);
            middleSin += (b[0] + b[2]) / ANGLES * Math.sin(a);
            aside = Math.max(aside, Math.max(-b[0], b[2]));
            up = Math.max(up, -b[1]);
            down = Math.max(down, b[3]);
            farthest = Math.max(farthest, reach(b));
        }
        for (int n = 0; n < ANGLES; ++n) {
            float[] b = seen[n];
            if (b == null) continue;
            float m = middle(angle(n));
            asideMiddle = Math.max(asideMiddle, Math.max(m - b[0], b[2] - m));
        }
        if (range > 4.0F && farthest < range * 0.4F) range /= 2.0F; // a sharper picture again
    }

    /** Dev self-test: something so big that it is cut off at the edge of the box on purpose. */
    boolean cutOffForTest(int w, int h) {
        float usual = usual(w, h);
        return (w / 2 - EDGE) / Math.max(0.01F, Math.min(aside, asideMiddle)) < usual * SMALLEST
            || (h - FLOOR - EDGE) / Math.max(0.01F, up + down) < usual * SMALLEST;
    }

    /**
     * Draws the character with its feet at x, y into the hidden picture, which shows the square of half-width
     * {@code half} around centerX, centerY, and returns the left, top, right and bottom edge of what was drawn.
     */
    private float[] bounds(float x, float y, float scale, float angle, float centerX, float centerY, float half) {
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glColorMask(true, true, true, true);
        GL11.glDepthMask(true);
        if (picture == null) {
            picture = new Framebuffer(PICTURE, PICTURE, true);
            picture.setFramebufferColor(0.0F, 0.0F, 0.0F, 0.0F);
            pixels = BufferUtils.createByteBuffer(PICTURE * PICTURE * 4);
        }
        picture.framebufferClear();
        picture.bindFramebuffer(true);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glOrtho(centerX - half, centerX + half, centerY + half, centerY - half, -1000.0D, 1000.0D);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        drawEntity(x, y, scale, angle, entity);
        pixels.clear();
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        GL11.glReadPixels(0, 0, PICTURE, PICTURE, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPopMatrix();
        GL11.glPopAttrib();
        Minecraft.getMinecraft()
            .getFramebuffer()
            .bindFramebuffer(true);

        int x0 = PICTURE, x1 = -1, y0 = PICTURE, y1 = -1; // y counts from the bottom, as OpenGL does
        for (int i = 0; i < PICTURE * PICTURE; ++i) {
            int c = pixels.getInt(i * 4);
            if ((c & 0xF0F0F0F0) != 0) {
                int px = i % PICTURE, py = i / PICTURE;
                x0 = Math.min(x0, px);
                x1 = Math.max(x1, px);
                y0 = Math.min(y0, py);
                y1 = Math.max(y1, py);
            }
        }
        if (x1 < 0) {
            return null;
        }
        float unit = 2.0F * half / PICTURE;
        return new float[] { centerX - half + x0 * unit, centerY + half - (y1 + 1) * unit,
            centerX - half + (x1 + 1) * unit, centerY + half - y0 * unit };
    }

    /** Dev self-test: how many pixels the model reaches over the edge of a w x h box, the worst of 12 angles. */
    float overflowForTest(int w, int h) {
        measure();
        float scale = fit(w, h), worst = Float.NaN; // NaN = nothing was drawn at any angle
        for (int i = 0; i < 12; ++i) {
            float[] b = bounds(
                w / 2 - shift(w, h, i * 30.0F) * scale,
                feet(w, h, scale),
                scale,
                i * 30.0F,
                w / 2.0F,
                h / 2.0F,
                h);
            if (b != null) {
                float past = Math.max(Math.max(-b[0], b[2] - w), Math.max(-b[1], b[3] - h));
                worst = Float.isNaN(worst) ? past : Math.max(worst, past);
            }
        }
        return worst;
    }

    /** Dev self-test: drawn size compared to the usual one, 1 = not made smaller. */
    float shrinkForTest(int w, int h) {
        return fit(w, h) / usual(w, h);
    }

    /** Same setup as vanilla {@code GuiInventory.func_147046_a}, with a free yaw instead of following the mouse. */
    private static void drawEntity(float x, float y, float scale, float yaw, EntityFiskHero entity) {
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
