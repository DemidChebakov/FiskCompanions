package com.dchebakov.fiskcompanions.entity.ai.combat;

import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.util.MathHelper;

import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.dchebakov.fiskcompanions.entity.ai.GrabController;

/**
 * How a character on the ground moves in a fight. Far away, or round a corner, it takes a path like any mob. Close by
 * it
 * moves like a player: it goes in to punch, and between attacks circles, changes side, steps back or stands still for a
 * moment, at a distance that suits its powers. It walks sideways and backwards while facing the opponent, which vanilla
 * mobs can't, at its normal walking speed; {@link EntityFiskHero#moveEntityWithHeading} applies the result.
 */
public final class GroundMover {

    /** Within this distance, on about the same level and in sight, it moves freely instead of along a path. */
    private static final double FREE_RANGE = 16.0D;
    private static final double LEVEL = 2.0D;
    /** The opponent has to stay higher this long before jumping at it helps: a hop is over sooner. */
    private static final int HIGH_TICKS = 15;
    private static final double SPRINT_FROM = 4.0D, SPRINT = 1.45D, BACKWARDS = 0.55D, ZIGZAG = 0.9D,
        BREAK_AWAY = 1.25D;
    private static final int BREAK_AWAY_TICKS = 15;
    private static final float MAX_TURN = 30.0F;
    /** Deepest drop it walks down in a fight. */
    private static final int MAX_DROP = 3;

    private final EntityFiskHero hero;
    private final CombatBrain brain;
    private final Random random;
    private int repathTimer, reassessTimer, zigzagTimer, highTicks, retreatTicks;
    private int side = 1;
    private double distance = 3.0D;
    private boolean still;
    private double groundY;
    /** Dodge under way: until when, and which way. */
    private int dodgeUntil;
    private static final double PUSH_OFF = 0.26D;
    private double dodgeX, dodgeZ;
    private int lastUpdate = -1000;
    /** Dev self-test: stands its ground. */
    public boolean noDodgeForTest;
    // the wish for this tick
    private int wishTick = -1;
    private double wishX, wishZ;

    GroundMover(EntityFiskHero hero, CombatBrain brain, Random random) {
        this.hero = hero;
        this.brain = brain;
        this.random = random;
    }

    void reset() {
        repathTimer = reassessTimer = highTicks = 0;
        wishTick = -1;
        dodgeUntil = 0;
    }

    public boolean isDodging() {
        return hero.ticksExisted < dodgeUntil;
    }

    /** On its feet and in charge of its own movement (not flying, swinging or held). */
    boolean canDodge() {
        return !noDodgeForTest && !GrabController.isHeld(hero) && hero.onGround && hero.ticksExisted - lastUpdate <= 2;
    }

    /** Steps out of the way of {@code threat} at running speed; false if there is no safe spot to step to. */
    boolean dodge(Threat threat, int ticks) {
        Entity source = threat.source;
        double x, z;
        if (threat.kind == Threat.Kind.PROJECTILE) {
            x = source.motionX;
            z = source.motionZ;
        } else {
            x = hero.posX - source.posX;
            z = hero.posZ - source.posZ;
        }
        double length = Math.sqrt(x * x + z * z);
        if (length < 0.01D) {
            return false;
        }
        x /= length;
        z /= length;
        // Across its path, on the side the character already stands on; a punch is stepped back from as well.
        double miss = (hero.posX - source.posX) * -z + (hero.posZ - source.posZ) * x;
        int to = threat.kind == Threat.Kind.PROJECTILE && Math.abs(miss) > 0.15D ? miss > 0.0D ? 1 : -1
            : random.nextBoolean() ? 1 : -1;
        double back = threat.kind == Threat.Kind.MELEE || threat.kind == Threat.Kind.HIT ? 0.9D : 0.0D;
        for (int i = 0; i < 2; ++i, to = -to) {
            double dx = -z * to + x * back, dz = x * to + z * back;
            double d = Math.sqrt(dx * dx + dz * dz);
            if (safe(dx / d, dz / d) && safe(dx / d, dz / d, 1.7D)) {
                dodgeX = dx / d;
                dodgeZ = dz / d;
                dodgeUntil = hero.ticksExisted + ticks;
                side = to;
                // Pushes off: at running speed right away, not faster.
                double push = PUSH_OFF * Math.min(
                    1.0D,
                    hero.getEntityAttribute(SharedMonsterAttributes.movementSpeed)
                        .getAttributeValue() / 0.25D);
                hero.motionX = dodgeX * push;
                hero.motionZ = dodgeZ * push;
                return true;
            }
        }
        return false;
    }

    private void moveAside(EntityLivingBase target, double speed) {
        if (!safe(dodgeX, dodgeZ)) {
            dodgeUntil = 0;
            return;
        }
        wish(dodgeX, dodgeZ, SPRINT, target, speed);
    }

    /** From the melee task, every tick on foot. {@code speed}: as for the navigator. */
    public void update(EntityLivingBase target, double speed) {
        if (hero.onGround) {
            groundY = hero.boundingBox.minY;
        }
        lastUpdate = hero.ticksExisted;
        if (GrabController.isHeld(hero)) {
            hero.getNavigator()
                .clearPathEntity();
            return;
        }
        if (isDodging()) {
            moveAside(target, speed);
            return;
        }
        highTicks = target.boundingBox.minY > groundY + 0.5D ? highTicks + 1 : 0;
        double dx = target.posX - hero.posX, dz = target.posZ - hero.posZ;
        double d = Math.sqrt(dx * dx + dz * dz);
        boolean free = d <= FREE_RANGE && d > 0.01D
            && Math.abs(target.boundingBox.minY - groundY) < LEVEL
            && target.width <= 3.0F
            && !hero.isInWater()
            && hero.getEntitySenses()
                .canSee(target)
            && steer(dx / d, dz / d, d, target, speed);
        if (!free) {
            followPath(target, speed);
        }
        if (hero.onGround && highTicks >= HIGH_TICKS && d < 4.0D) {
            jump();
            highTicks = 0;
        }
    }

    private void followPath(EntityLivingBase target, double speed) {
        if (--repathTimer > 0) {
            return;
        }
        repathTimer = 4 + random.nextInt(7);
        if (!hero.getNavigator()
            .tryMoveToEntityLiving(target, speed)) {
            // Its own level while the opponent only hops: the move helper jumps at anything higher.
            double y = highTicks >= HIGH_TICKS ? target.boundingBox.minY : Math.min(groundY, target.boundingBox.minY);
            hero.getMoveHelper()
                .setMoveTo(target.posX, y, target.posZ, speed);
        }
    }

    /** Free movement; {@code nx, nz} points at the target. False if there is no safe way: then a path is better. */
    private boolean steer(double nx, double nz, double d, EntityLivingBase target, double speed) {
        if (--reassessTimer <= 0) {
            reassess();
        }
        boolean goIn = brain.closesIn();
        double pace = 1.0D;
        double x, z;
        if (goIn) {
            x = nx;
            z = nz;
            if (d > SPRINT_FROM) pace = SPRINT; // someone who keeps backing off can be caught
            if (d > SPRINT_FROM && brain.senses.underFire()) {
                // Under fire nobody runs in a straight line: zigzag.
                if (--zigzagTimer <= 0) {
                    zigzagTimer = brain.between(8, 20);
                    side = -side;
                }
                double length = Math.sqrt(1.0D + ZIGZAG * ZIGZAG);
                x = (nx - nz * side * ZIGZAG) / length;
                z = (nz + nx * side * ZIGZAG) / length;
            }
        } else {
            // In or out until the distance fits, and round the opponent meanwhile.
            // A raised shield covers the front: go round it, closely and without stopping.
            boolean flank = brain.senses.opponentGuards && d < 6.0D;
            if (flank) reassessTimer = Math.max(reassessTimer, 5);
            double off = d
                - (flank ? 2.2D : brain.pressesOn() ? Math.min(distance, CombatTuning.meleeDistanceMax) : distance);
            double radial = Math.max(-1.0D, Math.min(1.0D, off / 1.5D));
            double around = still && !flank ? 0.0D : 1.0D - 0.6D * Math.abs(radial);
            x = nx * radial - nz * side * around;
            z = nz * radial + nx * side * around;
            double length = Math.sqrt(x * x + z * z);
            if (length < 0.25D) {
                x = z = 0.0D;
            } else {
                x /= length;
                z /= length;
            }
            boolean back = radial < -0.3D;
            // Breaking away is quick for a moment; after that, whoever runs forwards is faster.
            retreatTicks = back ? retreatTicks + 1 : Math.max(0, retreatTicks - 1);
            pace = flank ? 1.2D
                : off > 3.0D ? 1.0D : !back ? 0.85D : retreatTicks <= BREAK_AWAY_TICKS ? BREAK_AWAY : BACKWARDS;
        }
        if (hero.getShield()
            .isBlocking()
            || hero.getPowers()
                .isBeaming()) {
            pace *= 0.6D; // busy hands, careful feet
        }
        if (brain.isDrawingBow()) pace *= 0.6D;
        if ((x != 0.0D || z != 0.0D) && !safe(x, z)) {
            if (goIn) {
                side = -side;
                return false;
            }
            side = -side;
            x = -nz * side;
            z = nx * side;
            if (!safe(x, z)) {
                if (d > distance + 1.5D) {
                    return false;
                }
                x = z = 0.0D; // cornered: stand and fight
            }
        }
        wish(x, z, pace, target, speed);
        if (hero.isCollidedHorizontally && hero.onGround && (x != 0.0D || z != 0.0D)) {
            jump(); // a step in the way; walls are ruled out by safe()
        }
        return true;
    }

    /** Walk this way at this pace, facing the opponent. */
    private void wish(double x, double z, double pace, EntityLivingBase target, double speed) {
        hero.getNavigator()
            .clearPathEntity();
        float yaw = (float) (Math.atan2(target.posZ - hero.posZ, target.posX - hero.posX) * 180.0D / Math.PI) - 90.0F;
        float turn = MathHelper.wrapAngleTo180_float(yaw - hero.rotationYaw);
        hero.rotationYaw += Math.max(-MAX_TURN, Math.min(MAX_TURN, turn));
        wishX = x * pace;
        wishZ = z * pace;
        wishTick = hero.ticksExisted;
        hero.setAIMoveSpeed(
            (float) (speed * hero.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.movementSpeed)
                .getAttributeValue()));
    }

    private void reassess() {
        reassessTimer = brain.between(CombatTuning.positionMin, CombatTuning.positionMax);
        if (random.nextInt(100) < 45) side = -side;
        still = random.nextInt(100) < 12;
        CombatProfile profile = brain.getProfile();
        int keepsRange = profile != null ? profile.keepsRange : 0;
        if (random.nextInt(100) < keepsRange) {
            distance = between(CombatTuning.rangedDistanceMin, CombatTuning.rangedDistanceMax);
        } else {
            distance = between(CombatTuning.meleeDistanceMin, CombatTuning.meleeDistanceMax);
        }
    }

    private double between(double min, double max) {
        return min + random.nextDouble() * Math.max(0.0D, max - min);
    }

    /** A block ahead there is room (at most one step up) and ground (at most a small drop), and nothing that burns. */
    private boolean safe(double x, double z) {
        return safe(x, z, 0.7D);
    }

    private boolean safe(double x, double z, double ahead) {
        double reach = hero.width * 0.5D + ahead;
        int bx = MathHelper.floor_double(hero.posX + x * reach);
        int bz = MathHelper.floor_double(hero.posZ + z * reach);
        int feet = MathHelper.floor_double(groundY + 0.1D);
        int floor = feet;
        if (solid(bx, feet, bz)) {
            ++floor;
        }
        int head = MathHelper.ceiling_float_int(hero.height);
        for (int y = floor; y < floor + head; ++y) {
            if (solid(bx, y, bz) || burns(bx, y, bz)) return false;
        }
        for (int y = floor - 1; y >= floor - 1 - MAX_DROP; --y) {
            if (burns(bx, y, bz)) return false;
            if (solid(bx, y, bz)) return true;
        }
        return false;
    }

    private boolean solid(int x, int y, int z) {
        Block block = hero.worldObj.getBlock(x, y, z);
        return block.getMaterial()
            .blocksMovement() && block.getCollisionBoundingBoxFromPool(hero.worldObj, x, y, z) != null;
    }

    private boolean burns(int x, int y, int z) {
        Material m = hero.worldObj.getBlock(x, y, z)
            .getMaterial();
        return m == Material.lava || m == Material.fire || m == Material.cactus;
    }

    private void jump() {
        hero.getJumpHelper()
            .setJumping();
    }

    /** Whether this tick's movement comes from here; then {@link #strafe()} and {@link #forward()} are its input. */
    public boolean isSteering() {
        return wishTick == hero.ticksExisted;
    }

    public float strafe() {
        double yaw = Math.toRadians(hero.rotationYaw);
        return (float) (wishX * Math.cos(yaw) + wishZ * Math.sin(yaw)) * hero.getAIMoveSpeed();
    }

    public float forward() {
        double yaw = Math.toRadians(hero.rotationYaw);
        return (float) (wishZ * Math.cos(yaw) - wishX * Math.sin(yaw)) * hero.getAIMoveSpeed();
    }
}
