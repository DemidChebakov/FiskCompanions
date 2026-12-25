package com.dchebakov.fiskcompanions.entity.ai;

import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.fiskmods.heroes.client.animation.Animation;
import com.fiskmods.heroes.client.pack.json.sound.SoundTrigger;
import com.fiskmods.heroes.common.damage.ModDamageSources;
import com.fiskmods.heroes.common.data.var.Vars;
import com.fiskmods.heroes.common.entity.attribute.ArmorAttribute;
import com.fiskmods.heroes.common.entity.projectile.EntityWebRope;
import com.fiskmods.heroes.common.hero.Hero;
import com.fiskmods.heroes.common.hero.modifier.Modifier;
import com.fiskmods.heroes.common.hero.power.ModifierEntry;
import com.fiskmods.heroes.common.hero.power.PowerProperty;
import com.fiskmods.heroes.util.SHHelper;

/**
 * Web swinging and web zip for suits with Fisk's {@code WEB_SWINGING} / {@code WEB_ZIP} (Spider-Man and pack heroes).
 * <p>
 * Fisk starts both from a player's key press and moves only a player along the rope ({@code EntityWebRope.updateAll}
 * is called from the player tick). The rope entity itself works for any shooter, so the mob fires Fisk's rope and moves
 * itself here:
 * <ul>
 * <li><b>Swing</b>: to travel to a far target or owner. Picks a block above and ahead, fires a swing rope at it, hangs
 * from it as a pendulum (pushing forward like a player holding W), lets go past the bottom of the arc with a boost and
 * chains the next rope before landing.</li>
 * <li><b>Zip</b>: in a fight, zips at the target (Fisk's zip into an entity: the shooter is pulled in and hits it with
 * collision damage). Following, zips up to an owner on a ledge or roof.</li>
 * </ul>
 */
public class WebController {

    private enum State {
        IDLE,
        SWING,
        AIR,
        ZIP
    }

    /** Swing only to goals at least this far away (horizontally); closer ones are walked to. */
    private static final double SWING_FOLLOW_DIST = 12.0D;
    private static final double SWING_TARGET_DIST = 10.0D;
    /** Stop chaining swings this close to the goal. */
    private static final double ARRIVE_DIST = 6.0D;
    private static final double MAX_ROPE = 30.0D;
    private static final double MIN_ANCHOR_HEIGHT = 3.0D;
    private static final int MISS_TICKS = 8;
    private static final int MAX_SWING_TICKS = 50;
    /** Ticks between ropes (the suit's {@code cooldownTime} if longer). */
    private static final int SWING_COOLDOWN = 4;
    private static final int ANCHOR_SEARCH_INTERVAL = 5;
    /** Release boost: Fisk's player release nearly doubles the speed; capped here so a fast arc doesn't fling. */
    private static final double RELEASE_BOOST = 1.35D;
    private static final double MAX_RELEASE_SPEED = 1.5D;

    private static final double ZIP_MIN_DIST = 6.0D;
    private static final int ZIP_MIN_COOLDOWN = 60;
    /** After a rope that missed the target, the next try may come sooner. */
    private static final int ZIP_MISS_COOLDOWN = 20;
    /** Fisk's pull into an entity. After that it lasts only while it still brings the hero closer. */
    private static final int ZIP_ENTITY_PULL_TICKS = 10;
    private static final int ZIP_ENTITY_MAX_TICKS = 30;
    private static final int ZIP_STALL_TICKS = 3;
    private static final int ZIP_MAX_TICKS = 30;
    private static final double MAX_ZIP_SPEED = 2.0D;
    /** Following: zip up to an owner standing at least this much higher. */
    private static final double ZIP_CLIMB = 3.5D;

    private final EntityFiskHero hero;
    private State state = State.IDLE;
    private EntityWebRope rope;
    private Vec3 anchor;
    /** Zip up to a ledge: a point just outside and above its edge, then the landing spot on top. */
    private Vec3 zipEdge, zipLanding;
    private int lastNoAnchorTick = -1000;
    private double ropeLength;
    private int stateTicks;
    private int swingCooldown;
    private int zipCooldown;
    private int nextSearch;
    private int pullTicks;
    /** Zip into an entity: distance to it one tick ago, and for how many ticks it has not shrunk. */
    private double zipDist;
    private int stallTicks;
    /** Owner web travel on: {@code Vars.WEB_SWINGING} set and the utility belt put away, as the player's key does. */
    private boolean travelMode;
    private byte prevBelt;
    /** Tick of the last web movement; fall damage is skipped for a while after it. */
    private int lastWebTick = -1000;

    public WebController(EntityFiskHero hero) {
        this.hero = hero;
    }

    /** Moving on a web right now (swinging, zipping or in the air between ropes): other AI must not steer. */
    public boolean isActive() {
        return state != State.IDLE;
    }

    /** Dev trace: state, rope and length. */
    public String debugState() {
        return state
            + (rope != null ? (rope.inGround ? " hooked" : rope.hookedEntity != null ? " on-entity" : " flying") : "")
            + (ropeLength > 0 ? String.format(" len=%.1f", ropeLength) : "")
            + (anchor != null ? String.format(" anchor=(%.1f, %.1f, %.1f)", anchor.xCoord, anchor.yCoord, anchor.zCoord)
                : "");
    }

    /**
     * Web travel is how this hero catches up: it can swing and has not just failed to find anything to swing from.
     * The follow AI then doesn't teleport it to the owner.
     */
    public boolean prefersWebTravel() {
        return declared(Modifier.WEB_SWINGING) != null && !hero.isInWater()
            && (isActive() || hero.ticksExisted - lastNoAnchorTick > 60);
    }

    /** Recently on a web: a landing from a swing does not hurt. */
    public boolean recentlyOnWeb() {
        return hero.ticksExisted - lastWebTick < 60;
    }

    private ModifierEntry declared(Modifier modifier) {
        return FiskBridge.declared(hero, modifier);
    }

    public void update() {
        if (swingCooldown > 0) --swingCooldown;
        if (zipCooldown > 0) --zipCooldown;
        ++stateTicks;

        boolean hasSwing = declared(Modifier.WEB_SWINGING) != null;
        boolean hasZip = declared(Modifier.WEB_ZIP) != null;
        if (!hasSwing && !hasZip) {
            return;
        }
        if (hero.isSitting() || hero.isInWater()
            || hero.getFlight()
                .isFlying()
            || hero.getHeldItem() != null) {
            stop();
            setTravelMode(false);
            return;
        }
        EntityLivingBase target = hero.getAttackTarget();
        boolean fight = target != null && target.isEntityAlive();
        Entity goal = fight ? target : hero.getOwner();

        if (state != State.IDLE) {
            lastWebTick = hero.ticksExisted;
            hero.getNavigator()
                .clearPathEntity();
        }
        switch (state) {
            case SWING:
                tickSwing(goal, fight);
                return;
            case ZIP:
                tickZip(goal);
                return;
            case AIR:
                if (hero.onGround || hero.isInWater()) {
                    setState(State.IDLE);
                    break;
                }
                tryStartSwing(goal, fight, hasSwing);
                return;
            default:
                break;
        }
        // IDLE
        if (goal == null) {
            setTravelMode(false);
            return;
        }
        if (hasZip && fight && tryZipAtTarget(target)) {
            return;
        }
        if (hasZip && !fight && tryZipUpTo(goal)) {
            return;
        }
        if (hasSwing && hero.onGround) {
            tryStartSwing(goal, fight, true);
        }
        if (state == State.IDLE && hero.onGround && hero.ticksExisted - lastWebTick > 40) {
            setTravelMode(false);
        }
    }

    // ---- swinging ------------------------------------------------------------------------------------------------

    private boolean farEnough(Entity goal, boolean fight) {
        double horiz = horizDist(goal);
        if (state == State.AIR) {
            return horiz > ARRIVE_DIST; // keep chaining until close
        }
        return horiz > (fight ? SWING_TARGET_DIST : SWING_FOLLOW_DIST);
    }

    private void tryStartSwing(Entity goal, boolean fight, boolean hasSwing) {
        if (!hasSwing || goal == null || swingCooldown > 0 || !farEnough(goal, fight)) {
            return;
        }
        if (hero.ticksExisted < nextSearch) {
            return;
        }
        nextSearch = hero.ticksExisted + (state == State.AIR ? 1 : ANCHOR_SEARCH_INTERVAL);
        setTravelMode(true); // the suit's script enables web swinging only with the utility belt put away
        ModifierEntry entry = FiskBridge.enabled(hero, Modifier.WEB_SWINGING);
        if (entry == null) {
            return;
        }
        Vec3 found = findAnchor(goal);
        if (found == null) {
            if (state == State.AIR) {
                return; // keep falling; another anchor may come into view
            }
            hero.getPowers()
                .record("web-no-anchor");
            lastNoAnchorTick = hero.ticksExisted;
            return;
        }
        if (hero.onGround) {
            // Jump into the swing, as a player does.
            hero.motionY = 0.55D;
            Vec3 dir = horizDir(goal);
            hero.motionX += dir.xCoord * 0.25D;
            hero.motionZ += dir.zCoord * 0.25D;
            hero.isAirBorne = true;
        }
        aimAt(found.xCoord, found.yCoord, found.zCoord);
        Animation animation = hero.getRNG()
            .nextInt(3) == 0
                ? (hero.getRNG()
                    .nextBoolean() ? Animation.SWING_LEFT : Animation.SWING_RIGHT)
                : Animation.SWING_DEFAULT;
        rope = new EntityWebRope(hero.worldObj, hero, animation);
        hero.worldObj.spawnEntityInWorld(rope);
        Vars.WEB_ROPE_ID.set(hero, rope.getEntityId())
            .sync();
        entry.dispatchSoundAtEntity(hero, SoundTrigger.SHOOT);
        anchor = found;
        ropeLength = -1.0D;
        setState(State.SWING);
        swingCooldown = Math.max(SWING_COOLDOWN, FiskBridge.prop(entry, PowerProperty.COOLDOWN_TIME, SWING_COOLDOWN));
        hero.getPowers()
            .record("web-swing");
    }

    /**
     * A block face above and ahead, toward the goal: rays at several headings around the goal's direction and several
     * pitches up. Scored by forward progress and height; anchors past the goal are not wanted.
     */
    private Vec3 findAnchor(Entity goal) {
        Vec3 eye = Vec3.createVectorHelper(hero.posX, hero.posY + hero.getEyeHeight(), hero.posZ);
        Vec3 dir = horizDir(goal);
        double goalDist = horizDist(goal);
        double baseYaw = Math.atan2(dir.zCoord, dir.xCoord);
        Vec3 best = null;
        double bestScore = 0.0D;
        for (int yawStep : new int[] { 0, -15, 15, -30, 30, -45, 45 }) {
            double yaw = baseYaw + Math.toRadians(yawStep);
            for (int pitchDeg : new int[] { 35, 45, 55, 65, 75 }) {
                double pitch = Math.toRadians(pitchDeg);
                double h = Math.cos(pitch);
                Vec3 end = eye
                    .addVector(Math.cos(yaw) * h * MAX_ROPE, Math.sin(pitch) * MAX_ROPE, Math.sin(yaw) * h * MAX_ROPE);
                MovingObjectPosition hit = hero.worldObj.func_147447_a(copy(eye), end, false, true, false);
                if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK || hit.sideHit == 1) {
                    continue; // nothing there, or a floor's top face (a rope on top of a block pulls nothing up)
                }
                Vec3 p = hit.hitVec;
                double height = p.yCoord - hero.boundingBox.maxY;
                double forward = (p.xCoord - hero.posX) * dir.xCoord + (p.zCoord - hero.posZ) * dir.zCoord;
                if (height < MIN_ANCHOR_HEIGHT || forward < 1.5D || forward > goalDist + 4.0D) {
                    continue;
                }
                double score = Math.min(forward, 14.0D) + Math.min(height, 12.0D) * 0.6D - Math.abs(yawStep) * 0.03D;
                if (score > bestScore) {
                    bestScore = score;
                    best = p;
                }
            }
        }
        return best;
    }

    private void tickSwing(Entity goal, boolean fight) {
        if (rope == null || rope.isDead || rope.isDisconnected()) {
            endRope(false);
            setState(hero.onGround ? State.IDLE : State.AIR);
            return;
        }
        if (!rope.inGround) {
            if (stateTicks > MISS_TICKS) {
                hero.getPowers()
                    .record("web-miss");
                endRope(false);
                setState(hero.onGround ? State.IDLE : State.AIR);
            }
            return;
        }
        if (ropeLength < 0.0D) {
            // Hooked: the rope's real end may differ a little from the anchor picked. Shorten it so the bottom of the
            // arc clears the ground (a player reels in by rappelling).
            anchor = Vec3.createVectorHelper(rope.posX, rope.posY, rope.posZ);
            double dist = handPos().distanceTo(anchor);
            double clear = anchor.yCoord - groundBelow(anchor) - hero.height - 1.0D;
            ropeLength = Math.max(2.5D, Math.min(dist, clear));
            rope.setLength((float) ropeLength);
            hero.getPowers()
                .record("web-hook");
        }
        hero.fallDistance = 0.0F;
        Vec3 dir = goal != null ? horizDir(goal) : yawDir();
        turnTowards(Math.atan2(dir.zCoord, dir.xCoord), 12.0F);

        // Push forward like a player holding W (Fisk: moveFlying with the speed / 12, up to 2 / 12).
        double speed = Math.sqrt(sq(hero.motionX) + sq(hero.motionY) + sq(hero.motionZ));
        hero.moveFlying(0.0F, 1.0F, (float) (Math.max(0.3D, Math.min(speed, 2.0D)) / 12.0D));
        constrain();

        // Let go past the bottom of the arc, while rising: the boost then carries on forward and up.
        Vec3 rel = Vec3.createVectorHelper(hero.posX - anchor.xCoord, 0.0D, hero.posZ - anchor.zCoord);
        double past = rel.xCoord * dir.xCoord + rel.zCoord * dir.zCoord;
        boolean arrived = goal != null && horizDist(goal) < ARRIVE_DIST;
        boolean release = past > ropeLength * 0.3D && hero.motionY > -0.1D || stateTicks > MAX_SWING_TICKS
            || arrived && stateTicks > 6
            || hero.isCollidedHorizontally && stateTicks > 10;
        if (hero.onGround && stateTicks > 6) {
            endRope(false);
            setState(State.IDLE);
            return;
        }
        if (release) {
            endRope(!hero.isCollidedHorizontally && !arrived);
            setState(State.AIR);
        }
    }

    /** Pendulum constraint: past the rope's length, pull back in and drop the outward speed (an inelastic rope). */
    private void constrain() {
        Vec3 hand = handPos();
        double dx = anchor.xCoord - hand.xCoord, dy = anchor.yCoord - hand.yCoord, dz = anchor.zCoord - hand.zCoord;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist <= ropeLength || dist < 1.0E-3D) {
            return;
        }
        double nx = dx / dist, ny = dy / dist, nz = dz / dist;
        double outward = -(hero.motionX * nx + hero.motionY * ny + hero.motionZ * nz);
        if (outward > 0.0D) {
            hero.motionX += nx * outward;
            hero.motionY += ny * outward;
            hero.motionZ += nz * outward;
        }
        double excess = Math.min(dist - ropeLength, 1.0D) * 0.5D;
        hero.moveEntity(nx * excess, ny * excess, nz * excess);
    }

    // ---- zipping -------------------------------------------------------------------------------------------------

    /** Zips into a target at medium range, now and then: Fisk's zip into an entity ends in a collision hit. */
    private boolean tryZipAtTarget(EntityLivingBase target) {
        if (zipCooldown > 0 || !SHHelper.canBeHeld(target, false)) {
            return false;
        }
        double dist = hero.getDistanceToEntity(target);
        ModifierEntry entry = FiskBridge.enabled(hero, Modifier.WEB_ZIP);
        if (entry == null || dist < ZIP_MIN_DIST
            || dist > FiskBridge.prop(entry, PowerProperty.RANGE, 32.0F) * 0.8D
            || !hero.getEntitySenses()
                .canSee(target)) {
            return false;
        }
        if (hero.getRNG()
            .nextInt(15) != 0) {
            return false; // not the moment a target comes into range: mix it with the other powers
        }
        hero.faceEntity(target);
        return fireZip(entry, "web-zip-target");
    }

    /**
     * Following: the owner stands on a ledge or roof well above. Finds the edge of what they stand on, on our side,
     * fires the zip at the top of its face and lands just past the edge.
     */
    private boolean tryZipUpTo(Entity goal) {
        if (zipCooldown > 0 || !hero.onGround || hero.ticksExisted < nextSearch) {
            return false;
        }
        double climb = goal.boundingBox.minY - hero.boundingBox.minY;
        if (climb < ZIP_CLIMB || !standsOnBlock(goal)) {
            return false;
        }
        nextSearch = hero.ticksExisted + ANCHOR_SEARCH_INTERVAL;
        setTravelMode(true);
        ModifierEntry entry = FiskBridge.enabled(hero, Modifier.WEB_ZIP);
        if (entry == null) {
            return false;
        }
        double range = FiskBridge.prop(entry, PowerProperty.RANGE, 32.0F);
        // Walk from the owner toward us over the top surface until it ends: that is the edge.
        Vec3 back = horizDir(goal);
        int top = MathHelper.floor_double(goal.boundingBox.minY - 0.01D);
        double ex = goal.posX, ez = goal.posZ;
        for (int i = 1; i <= 24; ++i) {
            double x = goal.posX - back.xCoord * i * 0.25D, z = goal.posZ - back.zCoord * i * 0.25D;
            if (!solid(MathHelper.floor_double(x), top, MathHelper.floor_double(z))) {
                break;
            }
            ex = x;
            ez = z;
        }
        Vec3 eye = Vec3.createVectorHelper(hero.posX, hero.posY + hero.getEyeHeight(), hero.posZ);
        // Just below the top of the face, a little outside it, so the ray meets the face itself.
        Vec3 aim = Vec3.createVectorHelper(ex - back.xCoord * 0.3D, top + 0.8D, ez - back.zCoord * 0.3D);
        if (eye.distanceTo(aim) > range * 0.9D) {
            return false;
        }
        Vec3 through = Vec3.createVectorHelper(
            aim.xCoord + (aim.xCoord - eye.xCoord) * 0.1D,
            aim.yCoord + (aim.yCoord - eye.yCoord) * 0.1D,
            aim.zCoord + (aim.zCoord - eye.zCoord) * 0.1D);
        MovingObjectPosition hit = hero.worldObj.func_147447_a(copy(eye), through, false, true, false);
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
            || hit.hitVec.yCoord < top - 1.5D
            || hit.hitVec.distanceTo(aim) > 2.5D) {
            return false; // something in the way: the ledge isn't in reach from here
        }
        aimAt(hit.hitVec.xCoord, hit.hitVec.yCoord, hit.hitVec.zCoord);
        anchor = hit.hitVec;
        zipEdge = Vec3.createVectorHelper(ex - back.xCoord * 0.7D, top + 1.6D, ez - back.zCoord * 0.7D);
        zipLanding = Vec3.createVectorHelper(ex + back.xCoord * 1.0D, top + 1.0D, ez + back.zCoord * 1.0D);
        return fireZip(entry, "web-zip-up");
    }

    private boolean standsOnBlock(Entity e) {
        int y = MathHelper.floor_double(e.boundingBox.minY - 0.01D);
        return Math.abs(e.motionY) < 0.2D && solid(MathHelper.floor_double(e.posX), y, MathHelper.floor_double(e.posZ));
    }

    private boolean solid(int x, int y, int z) {
        return hero.worldObj.getBlock(x, y, z)
            .getCollisionBoundingBoxFromPool(hero.worldObj, x, y, z) != null;
    }

    private boolean fireZip(ModifierEntry entry, String record) {
        rope = new EntityWebRope(hero.worldObj, hero, null, true, FiskBridge.prop(entry, PowerProperty.RANGE, 32.0F));
        hero.worldObj.spawnEntityInWorld(rope);
        Vars.WEB_ROPE_ID.set(hero, rope.getEntityId())
            .sync();
        entry.dispatchSoundAtEntity(hero, SoundTrigger.SHOOT);
        hero.swingItem();
        pullTicks = 0;
        stallTicks = 0;
        zipDist = Double.MAX_VALUE;
        if (!"web-zip-up".equals(record)) {
            zipEdge = zipLanding = null;
        }
        setState(State.ZIP);
        zipCooldown = Math.max(ZIP_MIN_COOLDOWN, FiskBridge.prop(entry, PowerProperty.COOLDOWN_TIME, 20));
        if (!"web-zip-up".equals(record)) {
            hero.getCombat()
                .used("web-zip", true);
        }
        hero.getPowers()
            .record(record);
        return true;
    }

    private void tickZip(Entity goal) {
        if (rope == null || rope.isDead || rope.isDisconnected()) {
            endRope(false);
            setState(hero.onGround ? State.IDLE : State.AIR);
            return;
        }
        hero.fallDistance = 0.0F;
        Entity hooked = rope.hookedEntity;
        if (hooked != null) {
            // Fisk: pulled toward the hooked entity for 10 ticks; hitting it is a collision hit. From far away,
            // or along the ground (friction), 10 ticks end blocks short of it, so the pull goes on while it helps.
            Vec3 from = centerOf(hero), at = centerOf(hooked);
            double dist = from.distanceTo(at);
            stallTicks = dist < zipDist - 0.1D ? 0 : stallTicks + 1;
            zipDist = dist;
            ++pullTicks;
            if (!hooked.isEntityAlive() || pullTicks > ZIP_ENTITY_MAX_TICKS
                || pullTicks > ZIP_ENTITY_PULL_TICKS && stallTicks >= ZIP_STALL_TICKS) {
                endRope(false);
                setState(State.AIR);
                return;
            }
            // Straight along the rope: sideways speed and gravity would carry the hero past the target.
            Vec3 to = Vec3.createVectorHelper(at.xCoord - from.xCoord, at.yCoord - from.yCoord, at.zCoord - from.zCoord)
                .normalize();
            double along = hero.motionX * to.xCoord + hero.motionY * to.yCoord + hero.motionZ * to.zCoord;
            double speed = Math.min(Math.max(along, 0.0D) + 0.5D, MAX_ZIP_SPEED);
            hero.motionX = to.xCoord * speed;
            hero.motionY = to.yCoord * speed;
            hero.motionZ = to.zCoord * speed;
            hero.isAirBorne = true;
            hero.faceEntity(hooked);
            if (collide(hooked)) {
                endRope(false);
                setState(State.AIR);
            }
            return;
        }
        if (rope.inGround) {
            if (zipLanding == null) {
                missZip(); // the target moved out of the way: a pull to the block behind it would fly past it
                return;
            }
            // Up to a ledge: rise along the face to just above the edge, then over it onto the top.
            boolean over = hero.boundingBox.minY >= zipLanding.yCoord + 0.1D;
            Vec3 point = over ? zipLanding : zipEdge;
            steerTo(point, over ? 0.6D : 1.2D, !over);
            if (anchor != null && !over) {
                aimAt(anchor.xCoord, anchor.yCoord, anchor.zCoord);
            }
            double lx = zipLanding.xCoord - hero.posX, lz = zipLanding.zCoord - hero.posZ;
            boolean landed = hero.boundingBox.minY >= zipLanding.yCoord - 0.1D
                && (hero.onGround || hero.boundingBox.minY < zipLanding.yCoord + 0.6D && lx * lx + lz * lz < 1.0D);
            if (landed || stateTicks > ZIP_MAX_TICKS + 10) {
                hero.motionX *= 0.3D;
                hero.motionZ *= 0.3D;
                endRope(false);
                setState(hero.onGround ? State.IDLE : State.AIR);
                if (landed) {
                    hero.getPowers()
                        .record("web-zip-landed");
                }
            }
            return;
        }
        if (stateTicks > MISS_TICKS) {
            missZip();
        }
    }

    private void missZip() {
        hero.getPowers()
            .record("web-miss");
        zipCooldown = Math.min(zipCooldown, ZIP_MISS_COOLDOWN);
        endRope(false);
        setState(hero.onGround ? State.IDLE : State.AIR);
    }

    /**
     * Fisk's zip collision: the first solid entity in the way (normally the target) takes speed-based impact damage
     * (the suit's {@code IMPACT_DAMAGE} applies) and is knocked on; the zipper loses some speed.
     */
    private boolean collide(Entity hooked) {
        AxisAlignedBB box = hero.boundingBox.expand(0.6D, 0.6D, 0.6D);
        Entity hit = null;
        List<?> list = hero.worldObj.getEntitiesWithinAABBExcludingEntity(hero, box);
        for (Object o : list) {
            Entity e = (Entity) o;
            if (e instanceof EntityLivingBase && e.canBeCollidedWith()
                && e != hero.getOwner()
                && !hero.isOnSameTeam((EntityLivingBase) e)) {
                hit = e;
                break;
            }
        }
        if (hit == null) {
            return false;
        }
        double speed = Math.sqrt(sq(hero.motionX) + sq(hero.motionY) + sq(hero.motionZ));
        float damage = (float) speed * 3.0F - 1.0F;
        if (damage <= 0.0F) {
            return true;
        }
        damage += 3.0F;
        Hero h = FiskBridge.hero(hero);
        if (h != null) {
            damage = ArmorAttribute.IMPACT_DAMAGE.get(hero, h, damage);
        }
        if (hit.attackEntityFrom(ModDamageSources.COLLISION.apply(hero), damage)) {
            hit.motionX += hero.motionX * 0.75D;
            hit.motionY += hero.motionY * 0.75D + 0.1D;
            hit.motionZ += hero.motionZ * 0.75D;
            hit.isAirBorne = true;
            hero.getPowers()
                .record("web-zip-hit");
        }
        hero.motionX -= hero.motionX * 0.375D;
        hero.motionY -= hero.motionY * 0.375D;
        hero.motionZ -= hero.motionZ * 0.375D;
        return true;
    }

    // ---- helpers -------------------------------------------------------------------------------------------------

    /** Ends the current rope. {@code boost}: the release push of a swing (forward and up). */
    private void endRope(boolean boost) {
        if (boost && anchor != null) {
            hero.motionX *= RELEASE_BOOST;
            hero.motionZ *= RELEASE_BOOST;
            hero.motionY = hero.motionY * RELEASE_BOOST
                + MathHelper.clamp_double((anchor.yCoord - hero.posY) * 0.1D, 0.0D, 0.6D);
            double horiz = Math.sqrt(sq(hero.motionX) + sq(hero.motionZ));
            if (horiz > MAX_RELEASE_SPEED) {
                hero.motionX *= MAX_RELEASE_SPEED / horiz;
                hero.motionZ *= MAX_RELEASE_SPEED / horiz;
            }
            hero.isAirBorne = true;
            SHHelper.dispatchSound(hero, SoundTrigger.RELEASE, Modifier.WEB_SWINGING);
        }
        if (rope != null && !rope.isDead && !rope.isDisconnected()) {
            rope.setDisconnected(true); // Fisk lets a released rope go slack and vanish
        }
        rope = null;
        lastWebTick = hero.ticksExisted;
    }

    /** Leaves the web (e.g. the suit changed or the hero was told to stay). */
    public void stop() {
        if (state != State.IDLE) {
            endRope(false);
            setState(State.IDLE);
        }
    }

    private void setState(State next) {
        state = next;
        stateTicks = 0;
    }

    /**
     * What the web-swinging key does for a player: {@code Vars.WEB_SWINGING} on, utility belt (gadget selector) put
     * away. Spider-Man's script enables web swinging only then.
     */
    private void setTravelMode(boolean on) {
        if (on == travelMode) {
            return;
        }
        travelMode = on;
        if (on) {
            prevBelt = Vars.UTILITY_BELT_TYPE.get(hero);
            Vars.UTILITY_BELT_TYPE.set(hero, (byte) -1)
                .sync();
            Vars.GLIDING.set(hero, false)
                .sync();
        } else {
            Vars.UTILITY_BELT_TYPE.set(hero, prevBelt)
                .sync();
        }
        if (Vars.WEB_SWINGING.get(hero) != on) {
            Vars.WEB_SWINGING.set(hero, on)
                .sync();
        }
    }

    /** Flies toward a point at up to {@code max} blocks a tick, slowing on arrival (a controlled zip). */
    private void steerTo(Vec3 p, double max, boolean holdUp) {
        double dx = p.xCoord - hero.posX, dy = p.yCoord - hero.boundingBox.minY, dz = p.zCoord - hero.posZ;
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d < 1.0E-3D) {
            return;
        }
        double v = Math.min(max, d * 0.4D + 0.15D);
        hero.motionX = hero.motionX * 0.4D + dx / d * v * 0.6D;
        hero.motionY = hero.motionY * 0.4D + dy / d * v * 0.6D + (holdUp ? 0.08D : 0.0D); // against gravity
        hero.motionZ = hero.motionZ * 0.4D + dz / d * v * 0.6D;
        hero.isAirBorne = true;
    }

    /** Body, head and pitch toward a point: the rope flies along the look vector. */
    private void aimAt(double x, double y, double z) {
        double dx = x - hero.posX, dy = y - (hero.posY + hero.getEyeHeight()), dz = z - hero.posZ;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Math.atan2(dz, dx) * 180.0D / Math.PI) - 90.0F;
        hero.rotationYaw = hero.rotationYawHead = hero.renderYawOffset = yaw;
        hero.rotationPitch = (float) -(Math.atan2(dy, horiz) * 180.0D / Math.PI);
    }

    private void turnTowards(double radians, float maxStep) {
        float yaw = (float) Math.toDegrees(radians) - 90.0F;
        float step = MathHelper.wrapAngleTo180_float(yaw - hero.rotationYaw);
        step = Math.max(-maxStep, Math.min(maxStep, step));
        hero.rotationYaw = hero.rotationYawHead = hero.renderYawOffset = hero.rotationYaw + step;
        hero.rotationPitch *= 0.8F;
    }

    private Vec3 handPos() {
        return Vec3.createVectorHelper(hero.posX, hero.boundingBox.maxY, hero.posZ);
    }

    private Vec3 horizDir(Entity goal) {
        double dx = goal.posX - hero.posX, dz = goal.posZ - hero.posZ;
        double d = Math.sqrt(dx * dx + dz * dz);
        return d < 1.0E-3D ? yawDir() : Vec3.createVectorHelper(dx / d, 0.0D, dz / d);
    }

    private Vec3 yawDir() {
        float yaw = hero.rotationYaw * (float) Math.PI / 180.0F;
        return Vec3.createVectorHelper(-MathHelper.sin(yaw), 0.0D, MathHelper.cos(yaw));
    }

    private double horizDist(Entity goal) {
        return Math.sqrt(sq(goal.posX - hero.posX) + sq(goal.posZ - hero.posZ));
    }

    /** Top of the highest solid block in the column under {@code p}, down to 40 blocks below it. */
    private double groundBelow(Vec3 p) {
        int x = MathHelper.floor_double(p.xCoord), z = MathHelper.floor_double(p.zCoord);
        int y0 = MathHelper.floor_double(p.yCoord) - 1;
        for (int y = y0; y > y0 - 40 && y > 0; --y) {
            if (!hero.worldObj.getBlock(x, y, z)
                .getMaterial()
                .isReplaceable()
                && hero.worldObj.getBlock(x, y, z)
                    .getCollisionBoundingBoxFromPool(hero.worldObj, x, y, z) != null) {
                return y + 1.0D;
            }
        }
        return Math.min(hero.boundingBox.minY, p.yCoord - 40.0D);
    }

    private static Vec3 centerOf(Entity e) {
        return Vec3.createVectorHelper(e.posX, (e.boundingBox.minY + e.boundingBox.maxY) / 2.0D, e.posZ);
    }

    private static Vec3 copy(Vec3 v) {
        return Vec3.createVectorHelper(v.xCoord, v.yCoord, v.zCoord);
    }

    private static double sq(double d) {
        return d * d;
    }
}
