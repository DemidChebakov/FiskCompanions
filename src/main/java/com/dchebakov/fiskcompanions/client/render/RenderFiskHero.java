package com.dchebakov.fiskcompanions.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.renderer.entity.RenderBiped;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Vec3;

import org.lwjgl.opengl.GL11;

import com.dchebakov.fiskcompanions.CommonProxy;
import com.dchebakov.fiskcompanions.entity.BaseSkin;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.fiskmods.heroes.client.animation.GLProxy;
import com.fiskmods.heroes.client.model.ModelHelper;
import com.fiskmods.heroes.client.render.item.weapon.RenderItemCapsShield;
import com.fiskmods.heroes.common.data.var.Vars;
import com.fiskmods.heroes.common.entity.projectile.EntityWebRope;
import com.fiskmods.heroes.common.item.weapon.ItemCapsShield;
import com.fiskmods.heroes.util.SHClientUtils;
import com.fiskmods.heroes.util.SHRenderHelper;
import com.fiskmods.heroes.util.Vectors;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Like Fisk's {@code RenderIronMan}, the suit itself is drawn by the {@code ItemHeroArmor} pieces, so any heropack
 * suit renders with its own model and JS renderer. Underneath is the character's base skin ({@link BaseSkin}): the
 * spawning player's skin (as a player wearing the suit looks), Steve, a library skin, or none for suits with their own
 * body shape.
 */
@SideOnly(Side.CLIENT)
public class RenderFiskHero extends RenderBiped {

    public RenderFiskHero() {
        super(new ModelBiped(), 0.5F);
    }

    /** Blocking with Captain America's shield: the arm stays down, as Fisk does for a blocking player. */
    @Override
    protected void func_82420_a(EntityLiving entity, ItemStack held) {
        super.func_82420_a(entity, held);
        if (isBlockingWithShield(entity)) {
            field_82423_g.heldItemRight = field_82425_h.heldItemRight = modelBipedMain.heldItemRight = 0;
        }
    }

    private static boolean isBlockingWithShield(EntityLivingBase entity) {
        ItemStack held = entity.getHeldItem();
        return entity instanceof EntityFiskHero && ((EntityFiskHero) entity).isBlockingWithItem()
            && held != null
            && held.getItem() instanceof ItemCapsShield;
    }

    /**
     * Fisk draws a raised Captain America's shield (held in front of the body) only for a player using the item, and
     * its shield renderer reads the local player for anyone else. So while blocking, the shield is drawn here in front
     * of the torso, face out, instead of in the lowered hand.
     */
    @Override
    protected void renderEquippedItems(EntityLiving entity, float partialTicks) {
        if (!isBlockingWithShield(entity)) {
            super.renderEquippedItems(entity, partialTicks);
            return;
        }
        ItemStack shield = entity.getHeldItem();
        entity.setCurrentItemOrArmor(0, null); // vanilla would draw it in the lowered hand
        try {
            super.renderEquippedItems(entity, partialTicks);
        } finally {
            entity.setCurrentItemOrArmor(0, shield);
        }
        GL11.glPushMatrix();
        try {
            // Face out over the chest, just in front of the hand: in the block pose (arm X -1.14, Y -0.9 from the
            // shoulder at (-5, 2, 0) px) the hand ends at about (2, 6, -5.7) px, so the arm grips it from behind.
            modelBipedMain.bipedBody.postRender(0.0625F);
            GL11.glTranslatef(0.1F, 0.375F, -0.45F);
            GL11.glRotatef(90.0F, 1.0F, 0.0F, 0.0F);
            RenderItemCapsShield.render(shield, entity, false);
        } finally {
            GL11.glPopMatrix();
        }
    }

    /** Fisk only scales players in their renderer; apply the synced scale (size manipulation, e.g. Hulk). */
    @Override
    protected void preRenderCallback(EntityLivingBase entity, float partialTicks) {
        float scale = Vars.SCALE.interpolate(entity);
        if (scale != 1.0F) {
            GL11.glScalef(scale, scale, scale);
        }
    }

    /**
     * Fisk tilts the body for flight, gliding and other poses from {@code RenderPlayer} only; do the same for the mob
     * so
     * suits use their flight animations (horizontal boost pose, hover lean, …).
     */
    @Override
    protected void rotateCorpse(EntityLivingBase entity, float ageInTicks, float rotationYaw, float partialTicks) {
        super.rotateCorpse(entity, ageInTicks, rotationYaw, partialTicks);
        Vec3 motion = SHClientUtils.getMotion(entity);
        ModelHelper.rotateGliding(entity, motion, GLProxy.RENDER, partialTicks);
        rotateWebSwing(entity, motion, partialTicks);
        ModelHelper.applyRotations(entity, motion, GLProxy.RENDER, partialTicks);
    }

    /**
     * As Fisk's player renderer does: while hanging from a swing rope, lean the body toward the rope's end. Fisk's rope
     * renderer places the rope's hand end with the same rotation, so without it the rope misses the hand.
     */
    private static void rotateWebSwing(EntityLivingBase entity, Vec3 motion, float partialTicks) {
        int ropeId = Vars.WEB_ROPE_ID.get(entity);
        if (ropeId <= -1) {
            return;
        }
        float timer = SHClientUtils.getWebSwingTimer(entity);
        Entity rope = timer > 0.0F ? entity.worldObj.getEntityByID(ropeId) : null;
        if (!(rope instanceof EntityWebRope)) {
            return;
        }
        double dx = SHRenderHelper.interpolate(rope.posX, rope.prevPosX)
            - SHRenderHelper.interpolate(entity.posX, entity.prevPosX);
        double dy = SHRenderHelper.interpolate(rope.posY, rope.prevPosY) + rope.height / 2.0F
            - SHRenderHelper.interpolate(entity.posY, entity.prevPosY)
            - Vectors.getOffset(entity);
        double dz = SHRenderHelper.interpolate(rope.posZ, rope.prevPosZ)
            - SHRenderHelper.interpolate(entity.posZ, entity.prevPosZ);
        ModelHelper.rotateWebSwing(entity, motion, GLProxy.RENDER, dx, dy, dz, timer, partialTicks);
    }

    /** The body under the suit, unless the character's base skin is set to None (see-through). */
    @Override
    protected void renderModel(EntityLivingBase entity, float limbSwing, float limbSwingAmount, float ageInTicks,
        float headYaw, float headPitch, float scale) {
        if (!(entity instanceof EntityFiskHero) || ((EntityFiskHero) entity).getSkin() != BaseSkin.NONE) {
            // A skin's hat layer (hair, headphones, ...) sits outside the head and would poke through the suit's
            // helmet, so it's only drawn when the suit leaves the head bare.
            modelBipedMain.bipedHeadwear.showModel = !coversHead(entity);
            ItemStack held = posingShieldArm(entity);
            try {
                super.renderModel(entity, limbSwing, limbSwingAmount, ageInTicks, headYaw, headPitch, scale);
            } finally {
                restoreHeld(entity, held);
                modelBipedMain.bipedHeadwear.showModel = true;
            }
        }
    }

    private static final ItemStack SHIELD_POSE = new ItemStack(CommonProxy.shieldPose);

    /**
     * While a character blocks with Captain America's shield, its held item is briefly the pose stand-in, so Fisk's
     * model hook raises the right arm across the chest on the body and on every suit layer (as for a blocking
     * player). Returns the real held item to put back, or null if nothing was swapped.
     */
    private static ItemStack posingShieldArm(EntityLivingBase entity) {
        if (!isBlockingWithShield(entity)) {
            return null;
        }
        ItemStack held = entity.getHeldItem();
        entity.setCurrentItemOrArmor(0, SHIELD_POSE);
        return held;
    }

    private static void restoreHeld(EntityLivingBase entity, ItemStack held) {
        if (held != null) {
            entity.setCurrentItemOrArmor(0, held);
        }
    }

    /** Suit layers are drawn by their own models in the armor passes: pose those too. */
    @Override
    protected int shouldRenderPass(EntityLiving entity, int pass, float partialTicks) {
        int result = super.shouldRenderPass(entity, pass, partialTicks);
        if (result > 0 && renderPassModel != null && isBlockingWithShield(entity)) {
            renderPassModel = new PosedModel(renderPassModel);
        }
        return result;
    }

    /** Delegates to a suit layer's model with the pose stand-in held while it sets its angles and renders. */
    private static final class PosedModel extends ModelBase {

        private final ModelBase inner;

        PosedModel(ModelBase inner) {
            this.inner = inner;
        }

        @Override
        public void setLivingAnimations(EntityLivingBase entity, float limbSwing, float limbSwingAmount,
            float partialTicks) {
            inner.setLivingAnimations(entity, limbSwing, limbSwingAmount, partialTicks);
        }

        @Override
        public void render(Entity entity, float limbSwing, float limbSwingAmount, float ageInTicks, float headYaw,
            float headPitch, float scale) {
            EntityLivingBase living = (EntityLivingBase) entity;
            ItemStack held = posingShieldArm(living);
            try {
                inner.render(entity, limbSwing, limbSwingAmount, ageInTicks, headYaw, headPitch, scale);
            } finally {
                restoreHeld(living, held);
            }
        }
    }

    /** A helmet piece, or a chest-only suit (nanite suits like Mk50/Mk85 build their helmet from the chestplate). */
    private static boolean coversHead(EntityLivingBase entity) {
        return entity.getEquipmentInSlot(4) != null
            || entity.getEquipmentInSlot(3) != null && entity.getEquipmentInSlot(2) == null
                && entity.getEquipmentInSlot(1) == null;
    }

    /**
     * Skin of the named player if they're in this world (their real, already-downloaded skin), else Steve. In
     * singleplayer that's always your own skin.
     */
    public static ResourceLocation playerSkin(String name) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != null && name != null && !name.isEmpty()) {
            EntityPlayer player = mc.theWorld.getPlayerEntityByName(name);
            if (player instanceof AbstractClientPlayer) {
                return ((AbstractClientPlayer) player).getLocationSkin();
            }
        }
        if (mc.thePlayer != null && (name == null || name.isEmpty())) {
            return mc.thePlayer.getLocationSkin();
        }
        return BaseSkin.STEVE.texture;
    }

    @Override
    protected ResourceLocation getEntityTexture(Entity entity) {
        if (entity instanceof EntityFiskHero) {
            BaseSkin skin = ((EntityFiskHero) entity).getSkin();
            if (skin == BaseSkin.PLAYER) {
                return playerSkin(((EntityFiskHero) entity).getSkinPlayer());
            }
            if (skin.texture != null) {
                return skin.texture;
            }
        }
        return BaseSkin.STEVE.texture;
    }
}
