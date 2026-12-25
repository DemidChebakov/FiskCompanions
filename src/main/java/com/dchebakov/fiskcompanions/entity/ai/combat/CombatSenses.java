package com.dchebakov.fiskcompanions.entity.ai.combat;

import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.IProjectile;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.entity.projectile.EntityFireball;
import net.minecraft.entity.projectile.EntityThrowable;
import net.minecraft.potion.Potion;
import net.minecraft.util.Vec3;

import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.fiskmods.heroes.common.data.var.Vars;
import com.fiskmods.heroes.common.entity.projectile.AbstractEntityGrapplingHook;

/**
 * What a character can see of its fight: where the opponent is and how it moves, what it is visibly doing, and which
 * projectiles are on their way. Only things a player could see too. Dangers go to the {@link ReactionBuffer}.
 */
public final class CombatSenses {

    private static final double SCAN_RANGE = 24.0D;
    /** Projectiles that would arrive later than this are not worth a thought yet. */
    private static final int MAX_TICKS_TO_HIT = 25;
    private static final double MELEE_RANGE = 4.5D;
    /** Cosine of how directly the opponent must face the character for a beam to be meant for it. */
    private static final double FACING = 0.95D;
    /** After an attack the opponent needs a moment: an opening. */
    private static final int OPENING_TICKS = 12;
    /** How far a blinded character still makes something out, about as far as a blinded player. */
    private static final double BLIND_SIGHT = 5.0D;
    private static final double BESIDE_GUARD = 0.1D;
    private static final int UNDER_FIRE_TICKS = 60;

    private final EntityFiskHero hero;
    private final ReactionBuffer reactions;

    public EntityLivingBase opponent;
    public double distance, heightDifference;
    /** Blocks per tick the distance shrinks (positive = getting closer), smoothed. */
    public double closingSpeed;
    public boolean sees, opponentGuards, opponentAims, opponentCharges, opponentBeams, opponentFlies, opponentSwings;
    /** Its shield is up, but the character stands where it doesn't cover. */
    public boolean besideGuard;
    private double lastDistance;
    private int lastShotAt = -1000;
    private int lastOpponentAttack = -1000;

    CombatSenses(EntityFiskHero hero, ReactionBuffer reactions) {
        this.hero = hero;
        this.reactions = reactions;
    }

    void reset(EntityLivingBase newOpponent) {
        opponent = newOpponent;
        closingSpeed = 0.0D;
        lastDistance = newOpponent != null ? hero.getDistanceToEntity(newOpponent) : 0.0D;
        lastOpponentAttack = -1000;
        besideGuard = false;
        sees = opponentGuards = opponentAims = opponentCharges = opponentBeams = opponentFlies = opponentSwings = false;
    }

    /** The opponent just finished an attack and hasn't recovered yet. */
    public boolean opponentIsOpen() {
        return opponent != null && !opponentGuards
            && !opponentBeams
            && hero.ticksExisted - lastOpponentAttack <= OPENING_TICKS;
    }

    void update(boolean fastReflexes) {
        int now = hero.ticksExisted;
        if (opponent != null) {
            look(now, fastReflexes);
        }
        // Staggered by entity id, so a group doesn't scan in the same tick.
        if ((now + hero.getEntityId()) % CombatTuning.scanInterval == 0) {
            scanProjectiles(now, fastReflexes);
        }
    }

    private void look(int now, boolean fast) {
        distance = hero.getDistanceToEntity(opponent);
        closingSpeed = closingSpeed * 0.7D + (lastDistance - distance) * 0.3D;
        lastDistance = distance;
        heightDifference = opponent.boundingBox.minY - hero.boundingBox.minY;
        sees = hero.getEntitySenses()
            .canSee(opponent) && !(distance > BLIND_SIGHT && hero.isPotionActive(Potion.blindness));
        boolean suited = opponent instanceof EntityFiskHero || opponent instanceof EntityPlayer; // have Fisk's vars
        boolean wasActive = opponentSwings || opponentBeams;
        opponentGuards = opponent instanceof EntityFiskHero && ((EntityFiskHero) opponent).getShield()
            .isBlocking() || opponent instanceof EntityPlayer && ((EntityPlayer) opponent).isBlocking()
            || suited && Vars.SHIELD_BLOCKING.get(opponent);
        besideGuard = opponentGuards && lookDot() < BESIDE_GUARD;
        opponentAims = suited && Vars.AIMING.get(opponent);
        opponentCharges = suited && Vars.BEAM_CHARGING.get(opponent);
        opponentBeams = suited && (Vars.HEAT_VISION.get(opponent) || Vars.ENERGY_PROJECTION.get(opponent)
            || Vars.SONIC_WAVES.get(opponent)
            || Vars.GRAVITY_MANIP.get(opponent)
            || Vars.BEAM_SHOOTING.get(opponent) > 0.0F);
        opponentFlies = suited && Vars.FLYING.get(opponent);
        opponentSwings = opponent.isSwingInProgress;
        if (wasActive && !opponentSwings && !opponentBeams) {
            lastOpponentAttack = now;
        }
        if (!sees) {
            return;
        }
        if (opponentSwings && distance <= MELEE_RANGE) {
            reactions.sense(Threat.Kind.MELEE, opponent, now, 0, fast);
        }
        if ((opponentCharges || opponentBeams) && facesUs()) {
            Threat.Kind kind = opponentBeams ? Threat.Kind.BEAM : Threat.Kind.CHARGE;
            reactions.sense(kind, opponent, now, opponentBeams ? 0 : 10, fast);
        }
    }

    /** 1 = the opponent looks straight at the character, 0 = it stands to its side, -1 = behind it (level only). */
    private double lookDot() {
        double yaw = Math.toRadians(opponent.rotationYawHead);
        double dx = hero.posX - opponent.posX, dz = hero.posZ - opponent.posZ;
        double d = Math.sqrt(dx * dx + dz * dz);
        return d < 0.01D ? 1.0D : (-Math.sin(yaw) * dx + Math.cos(yaw) * dz) / d;
    }

    private boolean facesUs() {
        Vec3 look = opponent.getLookVec();
        double dx = hero.posX - opponent.posX, dz = hero.posZ - opponent.posZ;
        double dy = hero.boundingBox.minY + hero.height * 0.5D - (opponent.boundingBox.minY + opponent.getEyeHeight());
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return d < 1.0D || (look.xCoord * dx + look.yCoord * dy + look.zCoord * dz) / d > FACING;
    }

    /** Someone has been shooting at it from a distance lately. */
    public boolean underFire() {
        return hero.ticksExisted - lastShotAt <= UNDER_FIRE_TICKS;
    }

    void hurtBy(Entity attacker, boolean fast) {
        if (attacker == opponent && distance > MELEE_RANGE) {
            lastShotAt = hero.ticksExisted;
        }
        reactions.sense(Threat.Kind.HIT, attacker, hero.ticksExisted, 0, fast);
    }

    private void scanProjectiles(int now, boolean fast) {
        List<?> near = hero.worldObj
            .getEntitiesWithinAABB(Entity.class, hero.boundingBox.expand(SCAN_RANGE, SCAN_RANGE, SCAN_RANGE));
        for (int i = 0; i < near.size(); ++i) {
            Entity e = (Entity) near.get(i);
            if (!isProjectile(e) || !e.isEntityAlive()) {
                continue;
            }
            double speedSq = e.motionX * e.motionX + e.motionY * e.motionY + e.motionZ * e.motionZ;
            if (speedSq < 0.04D) {
                continue; // lying around or stuck in a block
            }
            Entity shooter = shooter(e);
            if (shooter == hero || shooter instanceof EntityLivingBase
                && (hero.isOnSameTeam((EntityLivingBase) shooter) || shooter == hero.getOwner())) {
                continue;
            }
            // Closest approach of its straight path to the middle of the body.
            double dx = hero.posX - e.posX, dz = hero.posZ - e.posZ;
            double dy = hero.boundingBox.minY + hero.height * 0.5D - e.posY;
            double ticks = (dx * e.motionX + dy * e.motionY + dz * e.motionZ) / speedSq;
            if (ticks < 0.0D || ticks > MAX_TICKS_TO_HIT) {
                continue;
            }
            double mx = dx - e.motionX * ticks, my = dy - e.motionY * ticks, mz = dz - e.motionZ * ticks;
            double sideways = hero.width * 0.5D + 1.0D, upDown = hero.height * 0.5D + 1.0D;
            if (mx * mx + mz * mz <= sideways * sideways && Math.abs(my) <= upDown) {
                lastShotAt = now;
                reactions.sense(Threat.Kind.PROJECTILE, e, now, (int) ticks, fast);
            }
        }
    }

    private static boolean isProjectile(Entity e) {
        return (e instanceof IProjectile || e instanceof EntityFireball) && !(e instanceof AbstractEntityGrapplingHook); // travel
                                                                                                                         // ropes,
                                                                                                                         // not
                                                                                                                         // attacks
    }

    private static Entity shooter(Entity e) {
        if (e instanceof EntityArrow) return ((EntityArrow) e).shootingEntity;
        if (e instanceof EntityThrowable) return ((EntityThrowable) e).getThrower();
        if (e instanceof EntityFireball) return ((EntityFireball) e).shootingEntity;
        return null;
    }
}
