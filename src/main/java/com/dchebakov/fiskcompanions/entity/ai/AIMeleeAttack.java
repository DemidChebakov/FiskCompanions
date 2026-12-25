package com.dchebakov.fiskcompanions.entity.ai;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.ai.EntityAIBase;
import net.minecraft.util.AxisAlignedBB;

import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.dchebakov.fiskcompanions.entity.ai.combat.CombatBrain;

/**
 * Faces the attack target, moves on foot as {@code combat.GroundMover} says, and punches when the combat brain picked a
 * punch and the target is in reach. Unlike vanilla {@code EntityAIAttackOnCollide} it keeps going without a path: there
 * is never one to a flying hero.
 */
public class AIMeleeAttack extends EntityAIBase {

    private final EntityFiskHero hero;
    private final double speed;

    public AIMeleeAttack(EntityFiskHero hero, double speed) {
        this.hero = hero;
        this.speed = speed;
        setMutexBits(3);
    }

    @Override
    public boolean shouldExecute() {
        EntityLivingBase target = hero.getAttackTarget();
        return target != null && target.isEntityAlive();
    }

    @Override
    public void resetTask() {
        hero.getNavigator()
            .clearPathEntity();
    }

    /** Within arm's reach of the target's box, or of any of its body parts (the Ender Dragon's head, wings, tail). */
    private static boolean touches(EntityFiskHero hero, EntityLivingBase target) {
        AxisAlignedBB reachBox = hero.boundingBox.expand(1.0D, 1.5D, 1.0D);
        if (reachBox.intersectsWith(target.boundingBox)) {
            return true;
        }
        Entity[] parts = target.getParts();
        if (parts != null) {
            for (Entity part : parts) {
                if (reachBox.intersectsWith(part.boundingBox)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Close enough to punch. */
    public static boolean inReach(EntityFiskHero hero, EntityLivingBase target) {
        double reach = hero.width * 2.0F * hero.width * 2.0F + target.width;
        double dist = hero.getDistanceSq(target.posX, target.boundingBox.minY, target.posZ);
        return dist <= reach + 1.0D || touches(hero, target);
    }

    @Override
    public void updateTask() {
        EntityLivingBase target = hero.getAttackTarget();
        if (target == null) {
            return;
        }
        hero.getLookHelper()
            .setLookPositionWithEntity(target, 30.0F, 30.0F);
        if (!hero.getFlight()
            .isFlying()
            && !hero.getWeb()
                .isActive()) {
            hero.getCombat().mover.update(target, speed);
        }
        if (hero.getCombat()
            .mayUse(CombatBrain.Kind.MELEE) && inReach(hero, target)) {
            hero.getCombat()
                .punched();
            hero.attackEntityAsMob(target);
        }
    }
}
