package com.dchebakov.fiskcompanions.entity.ai;

import java.util.Random;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.boss.IBossDisplayData;
import net.minecraft.util.Vec3;

import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.fiskmods.heroes.common.data.var.Vars;
import com.fiskmods.heroes.common.hero.modifier.Modifier;
import com.fiskmods.heroes.common.hero.power.ModifierEntry;
import com.fiskmods.heroes.common.hero.power.PowerProperty;
import com.fiskmods.heroes.common.hero.power.prop.Grabbables;

/**
 * TELEKINESIS in a fight: lift the opponent for a moment, then throw it. Fisk's modifier keeps the victim floating in
 * front of the character for as long as the key is "held", for any entity; this holds the key, for a limited time only.
 * Hurting the character badly enough breaks its grip. Every way out goes through {@link #release}.
 */
public class GrabController {

    private static final int HOLD_MIN = 20, HOLD_MAX = 38;
    private static final int COOLDOWN = 260;
    private static final double MIN_RANGE = 2.5D, MAX_DISTANCE = 20.0D;
    private static final double THROW_SPEED = 1.1D, THROW_LIFT = 0.35D;
    /** Losing this share of its health during a hold makes the character let go. */
    private static final float GRIP = 0.08F;
    private static final float LIFT_PITCH = -14.0F, LIFT_STEP = 2.0F;

    private final EntityFiskHero hero;
    private final Random random = new Random();
    private EntityLivingBase victim;
    private int ticksLeft, readyAt;
    private float healthAtStart, yaw, pitch;

    GrabController(EntityFiskHero hero) {
        this.hero = hero;
    }

    public boolean isHolding() {
        return victim != null;
    }

    /** Someone else's telekinesis has it: it can't steer itself. */
    public static boolean isHeld(Entity entity) {
        return Vars.GRABBED_BY.get(entity) > -1;
    }

    boolean ready(EntityLivingBase target, double dist) {
        ModifierEntry entry = FiskBridge.enabled(hero, Modifier.TELEKINESIS);
        if (entry == null || target == null
            || hero.ticksExisted < readyAt
            || dist < MIN_RANGE
            || dist > FiskBridge.prop(entry, PowerProperty.RANGE, 10.0F)) {
            return false;
        }
        Grabbables can = FiskBridge.prop(entry, PowerProperty.CAN_GRAB, null);
        return can != null && can.canGrab(target)
            && !(target instanceof IBossDisplayData)
            && target.height <= hero.height * 2.0F
            && !isHeld(target)
            && !isHeld(hero);
    }

    void start(EntityLivingBase target) {
        float range = FiskBridge.prop(FiskBridge.enabled(hero, Modifier.TELEKINESIS), PowerProperty.RANGE, 10.0F);
        victim = target;
        ticksLeft = HOLD_MIN + random.nextInt(HOLD_MAX - HOLD_MIN + 1);
        healthAtStart = hero.getHealth();
        hero.faceEntity(target);
        yaw = hero.rotationYaw;
        pitch = hero.rotationPitch;
        float at = Math.max(0.0F, hero.getDistanceToEntity(target) - 2.0F) / range;
        Vars.GRAB_DISTANCE.set(hero, Math.min(1.0F, at))
            .sync();
        Vars.GRABBED_BY.set(target, hero.getEntityId())
            .sync();
        Vars.GRAB_ID.set(hero, target.getEntityId())
            .sync();
        Vars.TELEKINESIS.set(hero, true)
            .sync();
    }

    /** Every tick. True while holding someone. */
    boolean update(EntityLivingBase target) {
        if (isHeld(hero)) {
            // Whoever held this character is gone without letting go (unloaded, say).
            Entity by = hero.worldObj.getEntityByID(Vars.GRABBED_BY.get(hero));
            if (by == null || !by.isEntityAlive()
                || Vars.GRAB_ID.get(by) != hero.getEntityId()
                || !Vars.TELEKINESIS.get(by)) {
                letGo(hero);
            }
        }
        if (victim == null) {
            return false;
        }
        boolean lost = !victim.isEntityAlive() || victim != target
            || victim.worldObj != hero.worldObj
            || hero.getDistanceToEntity(victim) > MAX_DISTANCE
            || Vars.GRAB_ID.get(hero) != victim.getEntityId() // teleported out of it
            || FiskBridge.enabled(hero, Modifier.TELEKINESIS) == null
            || healthAtStart - hero.getHealth() > hero.getMaxHealth() * GRIP;
        if (lost) {
            release();
            return false;
        }
        if (--ticksLeft <= 0) {
            hurl();
            return false;
        }
        // The victim floats where the character looks: lift it slowly, don't chase it around.
        pitch = Math.max(LIFT_PITCH, pitch - LIFT_STEP);
        hero.rotationYaw = hero.rotationYawHead = hero.renderYawOffset = yaw;
        hero.rotationPitch = pitch;
        return true;
    }

    private void hurl() {
        EntityLivingBase thrown = victim;
        release();
        Vec3 look = hero.getLookVec();
        thrown.motionX = look.xCoord * THROW_SPEED;
        thrown.motionY = THROW_LIFT;
        thrown.motionZ = look.zCoord * THROW_SPEED;
        thrown.velocityChanged = true;
        hero.swingItem();
        hero.getPowers()
            .record("throw");
    }

    /** Lets go of whoever it holds. Safe to call at any time. */
    public void release() {
        if (victim == null) {
            return;
        }
        letGo(victim);
        victim = null;
        readyAt = hero.ticksExisted + COOLDOWN;
        Vars.TELEKINESIS.set(hero, false)
            .sync();
        Vars.GRAB_ID.set(hero, -1)
            .sync();
    }

    /** Teleported out of it: the holder notices that its hands are empty. */
    static void escape(Entity held) {
        if (isHeld(held)) {
            Entity by = held.worldObj.getEntityByID(Vars.GRABBED_BY.get(held));
            if (by != null && Vars.GRAB_ID.get(by) == held.getEntityId()) {
                Vars.GRAB_ID.set(by, -1)
                    .sync();
            }
            letGo(held);
        }
    }

    private static void letGo(Entity held) {
        Vars.GRABBED_BY.set(held, -1)
            .sync();
    }
}
