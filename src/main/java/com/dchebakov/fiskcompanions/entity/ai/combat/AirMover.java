package com.dchebakov.fiskcompanions.entity.ai.combat;

import java.util.Random;

import net.minecraft.entity.Entity;

import com.dchebakov.fiskcompanions.entity.EntityFiskHero;

/**
 * Where a flying character wants to be in a fight. Its height is its own: a level it took up when the fight went into
 * the air, which moves only when the two levels have been far apart for a while, and then towards the opponent's. It is
 * the level that counts, not where the opponent happens to be: following momentary heights adds up every upward swing.
 * So nothing makes two fliers out-climb each other, and no ceiling is needed. Dives and climbs are offsets
 * from that level that fade out by themselves. It goes in when the brain wants to punch and circles otherwise.
 */
public final class AirMover {

    /** A height difference beyond this, for this long, moves the character's own level. */
    private static final double FOLLOW_FROM = 3.0D, FOLLOW_TO = 1.5D;
    private static final int FOLLOW_AFTER = 20;
    private static final double FOLLOW_STEP = 0.12D;
    /** Above an opponent on the ground: to shoot at it, to go in. */
    private static final double SHOOT_HEIGHT = 3.0D, PUNCH_HEIGHT = 1.5D;
    private static final double MAX_LIFT = 3.0D;

    private final EntityFiskHero hero;
    private final CombatBrain brain;
    private final Random random;
    private double level;
    private int apartTicks;
    /** The place it circles through: bearing seen from the opponent, distance, extra height at the start. */
    private double bearing, radius, lift, turn;
    private int slotAge, slotTicks;
    /** The wish, set by {@link #update}. */
    public double x, y, z, stopDistance;

    AirMover(EntityFiskHero hero, CombatBrain brain, Random random) {
        this.hero = hero;
        this.brain = brain;
        this.random = random;
    }

    /**
     * The fight goes on in the air from here. Only a take-off adds height; picking the fight up again in the air (the
     * opponent was out of sight for a moment, say) keeps the level it had.
     */
    public void enter(boolean takeOff) {
        double feet = hero.boundingBox.minY;
        if (takeOff) level = feet + 1.0D + random.nextDouble() * 2.0D;
        else if (Math.abs(level - feet) > MAX_LIFT) level = feet;
        slotAge = slotTicks = 0;
    }

    /** Its own level. */
    public double height() {
        return level;
    }

    public void update(Entity target, boolean targetFlies, boolean landing) {
        double feet = target.boundingBox.minY;
        double theirs = feet;
        if (target instanceof EntityFiskHero && ((EntityFiskHero) target).getFlight()
            .isAirFighting()) {
            theirs = ((EntityFiskHero) target).getCombat().airMover.level;
        }
        boolean shooter = brain.getProfile() != null && brain.getProfile().keepsRange >= 70 && !brain.pressesOn();
        if (targetFlies) {
            double apart = theirs - level;
            if (Math.abs(apart) > FOLLOW_FROM || apartTicks > FOLLOW_AFTER && Math.abs(apart) > FOLLOW_TO) {
                if (++apartTicks > FOLLOW_AFTER) level += Math.signum(apart) * FOLLOW_STEP;
            } else {
                apartTicks = 0;
            }
        } else {
            double off = feet + (landing ? 0.0D : shooter ? SHOOT_HEIGHT : PUNCH_HEIGHT) - level;
            level += Math.max(-FOLLOW_STEP, Math.min(FOLLOW_STEP, off));
        }
        if (brain.closesIn()) {
            x = target.posX;
            z = target.posZ;
            y = targetFlies ? Math.max(level - MAX_LIFT, Math.min(level + MAX_LIFT, feet)) : feet;
            stopDistance = 1.2D;
            slotAge = slotTicks; // afterwards somewhere else
            return;
        }
        if (++slotAge >= slotTicks) {
            newSlot(target, shooter);
        }
        bearing += turn;
        x = target.posX + Math.cos(bearing) * radius;
        z = target.posZ + Math.sin(bearing) * radius;
        y = level + lift * (1.0D - slotAge / (double) slotTicks);
        stopDistance = 0.8D;
    }

    private void newSlot(Entity target, boolean shooter) {
        boolean hurry = brain.senses.underFire();
        slotAge = 0;
        slotTicks = hurry ? brain.between(20, 40) : brain.between(35, 70);
        double side = random.nextBoolean() ? 1.0D : -1.0D;
        bearing = Math.atan2(hero.posZ - target.posZ, hero.posX - target.posX)
            + side * Math.toRadians(20.0D + random.nextDouble() * 50.0D);
        turn = side * Math.toRadians(0.4D + random.nextDouble() * 0.8D);
        radius = shooter ? 7.0D + random.nextDouble() * 5.0D : 3.5D + random.nextDouble() * 3.0D;
        lift = (random.nextDouble() * 2.0D - 1.0D) * MAX_LIFT * 0.8D;
    }
}
