package com.dchebakov.fiskcompanions.entity.ai;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityFlying;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.boss.IBossDisplayData;
import net.minecraft.entity.passive.EntityBat;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;

import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.dchebakov.fiskcompanions.entity.ai.combat.AirMover;
import com.fiskmods.heroes.common.data.var.Vars;
import com.fiskmods.heroes.common.hero.Hero;
import com.fiskmods.heroes.common.hero.modifier.Modifier;
import com.fiskmods.heroes.common.hero.power.ModifierEntry;
import com.fiskmods.heroes.common.hero.power.PowerProperty;

/**
 * Flight for heroes whose suit can fly. Fisk's flight modifiers only steer players, so the mob drives its own motion,
 * as Fisk's {@code EntityIronMan} does. The flying state lives here: {@code Vars.FLYING} is only set for the pose and
 * sound, and Fisk resets it for heroes without controlled flight.
 */
public class FlightController {

    /** Share of the old speed kept each tick: following someone, and in a fight, where changes take longer. */
    private static final double KEEP_FOLLOW = 0.6D, KEEP_FIGHT = 0.78D;
    private static final double MAX_FIGHT_SPEED = 1.3D;
    /**
     * Fisk's player flight reaches about 11x the suit's {@code speed} when cruising (moveFlying, air drag 0.91) and 20x
     * its {@code boostSpeed} when boosting (0.96 retention + 0.99 drag). Companions fly at those speeds, within limits.
     */
    private static final double CRUISE_MULT = 11.0D, BOOST_MULT = 20.0D;
    private static final double MIN_SPEED = 0.3D, MAX_SPEED = 10.0D;
    /** Minimum ticks in the air before landing, and on the ground before taking off again. */
    private static final int MIN_AIR_TICKS = 60;
    private static final int MIN_GROUND_TICKS = 20;
    private static final int SHOOTING_FLIGHT_TICKS = 120;
    private static final int TAKE_OFF_TICKS = 10;
    /** Ticks pressed against a wall before giving up on flying there and walking (path-finding) instead. */
    private static final int BLOCKED_TICKS = 15;
    /** After landing because of a wall, stay on the ground this long unless the goal is in the air. */
    private static final int OBSTRUCTED_GROUND_TICKS = 100;
    /** The reason to fly must last this long before taking off: a hop or a knock-back is not a reason. */
    private static final int TAKEOFF_DELAY = 10;
    /** Something counts as "up in the air" only this far above the ground (a jump peaks at 1.25 blocks). */
    private static final double AIRBORNE_HEIGHT = 2.5D;
    /** While flying, stay this high above the ground: touching it makes Fisk reset the flying state (pose flicker). */
    private static final double MIN_HOVER = 1.2D;
    /** Boost pose (sprinting) on beyond this distance and off below the other, so it doesn't flip at one threshold. */
    private static final double BOOST_ON = 8.0D, BOOST_OFF = 5.0D;
    private static final double FIGHT_BOOST = 8.0D;
    /** Turn rates while flying, degrees per tick: a body that snaps to a new heading looks like a glitch. */
    private static final float MAX_YAW_STEP = 15.0F, MAX_PITCH_STEP = 10.0F;

    private final EntityFiskHero hero;
    private boolean flying;
    private int stateTicks;
    private int blockedTicks;
    private int obstructedUntil = -1;
    private int lastPathCheck = -100;
    private boolean lastPathOk;
    private int wantTicks;
    private boolean boosting;
    private boolean airFighting;

    public FlightController(EntityFiskHero hero) {
        this.hero = hero;
    }

    public boolean canFly() {
        Hero h = FiskBridge.hero(hero);
        return h != null && (h.getModifiers()
            .contains(Modifier.FLIGHT)
            || h.getModifiers()
                .contains(Modifier.CONTROLLED_FLIGHT)
            || h.getModifiers()
                .contains(Modifier.PROPELLED_FLIGHT));
    }

    public boolean isFlying() {
        return flying;
    }

    public boolean isAirFighting() {
        return flying && airFighting;
    }

    /** True for a while after flight was stopped by walls (e.g. a Nether tunnel): the follow AI may teleport then. */
    public boolean wasObstructed() {
        return hero.ticksExisted < obstructedUntil + OBSTRUCTED_GROUND_TICKS * 2;
    }

    /** Room to rise: the hitbox, lifted two blocks, is free. Tunnels and low caves give none. */
    private boolean hasHeadroom() {
        return hero.worldObj.func_147461_a(
            hero.boundingBox.getOffsetBoundingBox(0.0D, 2.0D, 0.0D)
                .contract(0.05D, 0.05D, 0.05D))
            .isEmpty();
    }

    /** A walking path reaches the goal (checked once a second; path-finding is not free). */
    private boolean canWalkTo(Entity goal) {
        if (hero.ticksExisted - lastPathCheck >= 20) {
            lastPathCheck = hero.ticksExisted;
            net.minecraft.pathfinding.PathEntity path = hero.getNavigator()
                .getPathToEntityLiving(goal);
            lastPathOk = false;
            if (path != null) {
                net.minecraft.pathfinding.PathPoint end = path.getFinalPathPoint();
                double ex = end.xCoord + 0.5D - goal.posX, ez = end.zCoord + 0.5D - goal.posZ;
                lastPathOk = ex * ex + ez * ez < 9.0D && Math.abs(end.yCoord - goal.boundingBox.minY) < 3.0D;
            }
        }
        return lastPathOk;
    }

    public void update() {
        ++stateTicks;
        if (GrabController.isHeld(hero)) {
            return; // someone's telekinesis has it
        }
        if (!canFly()) {
            if (flying) setFlying(false);
            return;
        }
        Entity goal = hero.getAttackTarget();
        double yOffset;
        double stopDist;
        if (goal != null && goal.isEntityAlive()) {
            yOffset = 0.0D; // feet level with the target's: aiming higher makes two fliers out-climb each other forever
            stopDist = 1.5D;
        } else {
            goal = hero.isSitting() ? null : hero.getOwner();
            yOffset = 2.0D; // hover above the owner's shoulder
            stopDist = 3.0D;
        }
        if (goal == null) {
            if (flying && stateTicks > MIN_AIR_TICKS) setFlying(false);
            return;
        }

        boolean fighting = goal == hero.getAttackTarget();
        boolean goalAirborne = isAirborne(goal);
        boolean airFight = flying && fighting;
        if (airFight && !airFighting) {
            hero.getCombat().airMover.enter(stateTicks < TAKE_OFF_TICKS);
            hero.getPowers()
                .record("air-fight");
        }
        airFighting = airFight;
        double dx = goal.posX - hero.posX;
        double dz = goal.posZ - hero.posZ;
        double horiz = MathHelper.sqrt_double(dx * dx + dz * dz);
        // Climbing is a reason to fly only for a real height difference, not counting the hover offset above the owner
        // (with it, every jump of the owner launched the fliers).
        double climb = goal.boundingBox.minY - hero.boundingBox.minY;
        boolean wantFly = goalAirborne || climb > AIRBORNE_HEIGHT
            || horiz > 14.0D
            || fighting && hero.getCombat()
                .cannotGetClose();
        wantTicks = wantFly ? wantTicks + 1 : 0;
        double goalY = goal.boundingBox.minY + yOffset;
        double toGoal = horiz;
        boolean landing = false;
        if (airFight) {
            // Shooting at someone on the ground from the air is fine for a while, not for the whole fight.
            landing = !goalAirborne && climb <= AIRBORNE_HEIGHT
                && toGoal <= 14.0D
                && stateTicks > SHOOTING_FLIGHT_TICKS;
            AirMover mover = hero.getCombat().airMover;
            mover.update(goal, goalAirborne, landing);
            dx = mover.x - hero.posX;
            dz = mover.z - hero.posZ;
            horiz = MathHelper.sqrt_double(dx * dx + dz * dz);
            goalY = mover.y;
            stopDist = mover.stopDistance;
        }
        if (flying) {
            goalY = Math.max(goalY, groundBelow() + MIN_HOVER);
        }
        double dy = goalY - hero.posY;
        // Flight goes in a straight line. When the goal is out of sight round a corner (caves, Nether tunnels) and a
        // path leads there, or flight just hit a wall, walk like everyone else instead.
        boolean grounded = !goalAirborne && (hero.ticksExisted < obstructedUntil + OBSTRUCTED_GROUND_TICKS
            || !hero.canEntityBeSeen(goal) && canWalkTo(goal));

        if (!flying) {
            if (wantTicks >= TAKEOFF_DELAY && !grounded && stateTicks > MIN_GROUND_TICKS && hasHeadroom()) {
                setFlying(true);
                hero.motionY = 0.5D;
                hero.getPowers()
                    .record("flight");
            }
            return;
        }
        if (landing && hero.posY - groundBelow() < 2.0D
            || !wantFly && stateTicks > MIN_AIR_TICKS && toGoal < 3.5D + (airFight ? 0.0D : stopDist - 1.5D)) {
            setFlying(false); // drop the last block or two; fall damage is reduced in EntityFiskHero.fall
            hero.getCombat()
                .landed();
            return;
        }
        // Pressed against a wall (or a ceiling) without getting closer: land and let path-finding take over.
        double progress = Math.abs(hero.motionX) + Math.abs(hero.motionZ) + Math.abs(hero.motionY);
        blockedTicks = (hero.isCollidedHorizontally || hero.isCollidedVertically && dy > 0.5D) && progress < 0.15D
            ? blockedTicks + 1
            : 0;
        if (blockedTicks >= BLOCKED_TICKS) {
            blockedTicks = 0;
            obstructedUntil = hero.ticksExisted;
            setFlying(false);
            hero.getPowers()
                .record("flight-blocked");
            return;
        }
        if (!Vars.FLYING.get(hero)) {
            Vars.FLYING.set(hero, true)
                .sync(); // re-assert at once if Fisk reset it: every tick off blends the flight pose out and back in
        }

        hero.getNavigator()
            .clearPathEntity();
        hero.fallDistance = 0.0F;
        double dist = MathHelper.sqrt_double(dx * dx + dy * dy + dz * dz);
        // In a fight it takes a real chase: circling the opponent isn't one.
        double chase = airFight ? toGoal - FIGHT_BOOST : dist;
        if (boosting ? chase < BOOST_OFF : chase > BOOST_ON) {
            boosting = !boosting;
        }
        // Sprinting while flying is Fisk's "boost": suits with a boost pose fly horizontally, arm out.
        hero.setSprinting(boosting);
        if (dist > stopDist) {
            // The suit's own flight speed, easing off on the way in so a fast suit doesn't overshoot.
            double top = flightSpeed(boosting);
            // Full speed while far away; inside 12 blocks ease off so a fast suit doesn't overshoot.
            double speed = dist > 12.0D ? top : Math.min(top, MIN_SPEED + (dist - stopDist) * 0.35D);
            if (airFight && dist < 24.0D) {
                speed = Math.min(Math.min(top, MAX_FIGHT_SPEED), 0.12D + (dist - stopDist) * 0.12D);
            }
            double vx = dx / dist * speed, vy = dy / dist * speed, vz = dz / dist * speed;
            if (!fighting) {
                // Following: also match the owner's own speed, or a fast owner keeps a fixed lead on us.
                vx += goal.posX - goal.lastTickPosX;
                vy += goal.posY - goal.lastTickPosY;
                vz += goal.posZ - goal.lastTickPosZ;
                double v = Math.sqrt(vx * vx + vy * vy + vz * vz);
                if (v > top) {
                    vx *= top / v;
                    vy *= top / v;
                    vz *= top / v;
                }
            }
            double keep = airFight ? KEEP_FIGHT : KEEP_FOLLOW;
            hero.motionX = hero.motionX * keep + vx * (1.0D - keep);
            hero.motionY = hero.motionY * keep + vy * (1.0D - keep);
            hero.motionZ = hero.motionZ * keep + vz * (1.0D - keep);
            if (airFight && toGoal < 16.0D) {
                faceOpponent(goal, toGoal);
            } else {
                turnTowards(dx, dz, horiz, (float) -(Math.atan2(dy, horiz) * 180.0D / Math.PI));
            }
        } else {
            hero.motionX *= 0.5D;
            hero.motionY = hero.motionY * 0.5D + dy * 0.05D; // settle at the hover height
            hero.motionZ *= 0.5D;
            if (airFight) faceOpponent(goal, toGoal);
            else turnTowards(dx, dz, horiz, 0.0F); // level out, keep facing the goal
        }
    }

    private void faceOpponent(Entity opponent, double horiz) {
        double dy = opponent.boundingBox.minY + opponent.height * 0.5D - hero.posY - hero.getEyeHeight();
        turnTowards(
            opponent.posX - hero.posX,
            opponent.posZ - hero.posZ,
            horiz,
            (float) -(Math.atan2(dy, Math.max(0.5D, horiz)) * 180.0D / Math.PI));
    }

    /**
     * Turns body, head and pitch toward a heading at a limited rate. Near the goal (under half a block horizontally)
     * the heading is meaningless and would spin, so only the pitch eases.
     */
    private void turnTowards(double dx, double dz, double horiz, float pitch) {
        if (horiz > 0.5D) {
            float yaw = (float) (Math.atan2(dz, dx) * 180.0D / Math.PI) - 90.0F;
            float step = MathHelper.wrapAngleTo180_float(yaw - hero.renderYawOffset);
            step = Math.max(-MAX_YAW_STEP, Math.min(MAX_YAW_STEP, step));
            hero.rotationYaw = hero.renderYawOffset = hero.rotationYawHead = hero.renderYawOffset + step;
        }
        // Step from the pitch shown last tick: the AI's look helper has turned the head up to 40 degrees since, and
        // starting from that would show as a jerk. So would going back to an older pitch after a beam.
        float from = hero.prevRotationPitch;
        float pstep = Math.max(-MAX_PITCH_STEP, Math.min(MAX_PITCH_STEP, pitch - from));
        hero.rotationPitch = from + pstep;
    }

    /**
     * Up in the air for real: flying (a player in flight mode, a flying character, ghasts, bats, bosses) or at least
     * {@link #AIRBORNE_HEIGHT} above the ground. A jump, a step or a knock-back doesn't count.
     */
    private boolean isAirborne(Entity goal) {
        if (goal.onGround || goal.isInWater()
            || goal instanceof EntityLivingBase && ((EntityLivingBase) goal).isOnLadder()) {
            return false;
        }
        if (goal instanceof EntityPlayer && ((EntityPlayer) goal).capabilities.isFlying) {
            return true;
        }
        if ((goal instanceof EntityPlayer || goal instanceof EntityFiskHero) && Vars.FLYING.get(goal)) {
            return true;
        }
        if (goal instanceof EntityFlying || goal instanceof EntityBat || goal instanceof IBossDisplayData) {
            return true;
        }
        AxisAlignedBB below = goal.boundingBox.copy();
        below.minY -= AIRBORNE_HEIGHT;
        return hero.worldObj.func_147461_a(below)
            .isEmpty();
    }

    /** Top of the highest block under the hero, up to 6 blocks down (or 6 below if there is none). */
    private double groundBelow() {
        AxisAlignedBB column = hero.boundingBox.copy();
        column.maxY = column.minY + 0.01D;
        column.minY -= 6.0D;
        double top = hero.boundingBox.minY - 6.0D;
        for (Object o : hero.worldObj.func_147461_a(column)) {
            top = Math.max(top, ((AxisAlignedBB) o).maxY);
        }
        return top;
    }

    /**
     * The suit's own top flight speed in blocks per tick, as a player in it would fly: controlled flight cruises at
     * about 11x its {@code speed} and boosts at 20x its {@code boostSpeed}; plain flight cruises at 11x {@code speed}
     * and sprints 1.2x faster. Suits whose flight entries change with the speed level (sind's Mark 40 "mach" entries)
     * get faster as {@link SpeedController} raises the level in flight. Propelled flight keeps a modest fixed speed.
     */
    public double flightSpeed(boolean boosting) {
        ModifierEntry entry = FiskBridge.enabled(hero, Modifier.CONTROLLED_FLIGHT);
        if (entry == null) entry = FiskBridge.enabled(hero, Modifier.FLIGHT);
        if (entry == null) entry = FiskBridge.enabled(hero, Modifier.PROPELLED_FLIGHT);
        if (entry == null) {
            // Not enabled by the hero's script right now (e.g. Anti-Monitor): use the suit's declared flight settings.
            entry = FiskBridge.declared(hero, Modifier.CONTROLLED_FLIGHT, Modifier.FLIGHT, Modifier.PROPELLED_FLIGHT);
        }
        if (entry == null) {
            return 0.45D;
        }
        float speed = FiskBridge.prop(entry, PowerProperty.SPEED, 0.1F);
        double top;
        if (entry.modifier == Modifier.CONTROLLED_FLIGHT) {
            boolean canBoost = FiskBridge.prop(entry, PowerProperty.CAN_BOOST, true);
            top = boosting && canBoost ? BOOST_MULT * FiskBridge.prop(entry, PowerProperty.BOOST_SPEED, 0.2F)
                : CRUISE_MULT * speed;
        } else if (entry.modifier == Modifier.FLIGHT) {
            top = CRUISE_MULT * speed * (boosting ? 1.2D : 1.0D);
        } else {
            top = boosting ? 0.9D : 0.6D;
        }
        float scale = Vars.SCALE.get(hero);
        top *= Math.pow(Math.max(0.1F, scale), 0.25D);
        return Math.max(MIN_SPEED, Math.min(MAX_SPEED, top));
    }

    private void setFlying(boolean value) {
        flying = value;
        stateTicks = 0;
        wantTicks = 0;
        boosting = false;
        if (!value) {
            hero.setSprinting(false);
        }
        Vars.FLYING.set(hero, value)
            .sync();
    }
}
