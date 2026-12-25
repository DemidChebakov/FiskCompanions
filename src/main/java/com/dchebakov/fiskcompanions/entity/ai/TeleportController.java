package com.dchebakov.fiskcompanions.entity.ai;

import java.util.Random;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.Blocks;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.fiskmods.heroes.client.pack.json.sound.SoundTrigger;
import com.fiskmods.heroes.common.DimensionalCoords;
import com.fiskmods.heroes.common.data.var.Vars;
import com.fiskmods.heroes.common.hero.modifier.Modifier;
import com.fiskmods.heroes.common.hero.power.ModifierEntry;
import com.fiskmods.heroes.common.hero.power.PowerProperty;
import com.fiskmods.heroes.common.network.MessageTeleport;
import com.fiskmods.heroes.common.network.SHNetworkManager;
import com.fiskmods.heroes.util.SHHelper;

/**
 * TELEPORTATION in a fight: beside or behind the opponent, or out of its reach when things go badly. Picks a
 * destination that is free, stands on solid ground (only a flier may end in the air) and can see the opponent, and
 * jumps
 * there after the same delay as a player. Same dimension only. Fisk's modifier could do the jump itself, but it leaves
 * {@code TELEPORT_DEST} set to null in the entity's data, and its own sync crashes the server on null values; so that
 * variable is never touched here.
 */
public class TeleportController {

    /** As for a player. */
    private static final byte DELAY = 6;
    private static final int COOLDOWN_MIN = 140, COOLDOWN_MAX = 240;
    private static final float MAX_RANGE = 32.0F;
    private static final int TRIES = 16;

    private final EntityFiskHero hero;
    private final Random random = new Random();
    private int readyAt;
    private DimensionalCoords destination;
    private int ticksLeft;

    TeleportController(EntityFiskHero hero) {
        this.hero = hero;
    }

    boolean ready(EntityLivingBase target, double dist) {
        ModifierEntry entry = FiskBridge.enabled(hero, Modifier.TELEPORTATION);
        return entry != null && target != null
            && hero.ticksExisted >= readyAt
            && dist <= Math.min(MAX_RANGE, FiskBridge.prop(entry, PowerProperty.RANGE, MAX_RANGE))
            && destination == null
            && !SHHelper.isEarthCrackTarget(hero);
    }

    /** Starts the jump; false if there is no good place to go. */
    boolean start(EntityLivingBase target) {
        ModifierEntry entry = FiskBridge.enabled(hero, Modifier.TELEPORTATION);
        boolean retreat = hero.getCombat()
            .wantsDistance();
        DimensionalCoords to = entry != null ? findSpot(target, retreat) : null;
        readyAt = hero.ticksExisted
            + (to == null ? 40 : COOLDOWN_MIN + random.nextInt(COOLDOWN_MAX - COOLDOWN_MIN + 1));
        if (to == null) {
            return false;
        }
        SHNetworkManager.wrapper.sendToDimension(new MessageTeleport(hero, to), hero.dimension);
        destination = to;
        ticksLeft = DELAY;
        entry.dispatchSoundAtEntity(hero, SoundTrigger.TELEPORT);
        Vars.TELEPORT_DELAY.set(hero, DELAY)
            .sync();
        return true;
    }

    /** Every tick. */
    void update(EntityLivingBase target) {
        if (destination == null || --ticksLeft > 0) {
            return;
        }
        DimensionalCoords to = destination;
        destination = null;
        boolean air = !hasGround(to.posX, to.posY, to.posZ);
        if (target == null || !isGood(
            target,
            to.posX,
            to.posY,
            to.posZ,
            air && hero.getFlight()
                .isFlying())) {
            return; // something is in the way by now
        }
        if (hero.isRiding()) {
            hero.mountEntity(null);
        }
        GrabController.escape(hero);
        hero.setPositionAndUpdate(
            to.posX + 0.5D,
            air ? to.posY : ground(to.posX, to.posY, to.posZ).maxY,
            to.posZ + 0.5D);
        hero.motionX = hero.motionY = hero.motionZ = 0.0D;
        hero.fallDistance = 0.0F;
        hero.getNavigator()
            .clearPathEntity();
    }

    private AxisAlignedBB ground(int x, int y, int z) {
        return hero.worldObj.getBlock(x, y - 1, z)
            .getCollisionBoundingBoxFromPool(hero.worldObj, x, y - 1, z);
    }

    private boolean hasGround(int x, int y, int z) {
        return ground(x, y, z) != null;
    }

    void recharge() {
        readyAt = 0;
    }

    /** A jump that hasn't happened yet is called off. */
    void reset() {
        destination = null;
    }

    private DimensionalCoords findSpot(EntityLivingBase target, boolean retreat) {
        boolean air = !target.onGround && hero.getFlight()
            .isFlying();
        // Behind the opponent (or away from it, on the character's own side), further round with every try.
        double base = retreat ? Math.atan2(hero.posZ - target.posZ, hero.posX - target.posX)
            : Math.toRadians(target.rotationYaw - 90.0F);
        int y0 = MathHelper.floor_double(target.boundingBox.minY + 0.01D);
        for (int i = 0; i < TRIES; ++i) {
            double angle = base + Math.toRadians(12.0D * i + random.nextInt(12)) * (random.nextBoolean() ? 1 : -1);
            double r = retreat ? 8.0D + random.nextInt(4)
                : 1.8D + (hero.width + target.width) * 0.5D + random.nextDouble();
            int x = MathHelper.floor_double(target.posX + Math.cos(angle) * r);
            int z = MathHelper.floor_double(target.posZ + Math.sin(angle) * r);
            for (int dy = 0; dy <= 3; ++dy) {
                if (isGood(target, x, y0 - dy, z, air)) return at(x, y0 - dy, z);
                if (dy > 0 && dy < 3 && isGood(target, x, y0 + dy, z, air)) return at(x, y0 + dy, z);
            }
        }
        return null;
    }

    private DimensionalCoords at(int x, int y, int z) {
        return new DimensionalCoords(x, y, z, hero.dimension);
    }

    private boolean isGood(EntityLivingBase target, int x, int y, int z, boolean air) {
        World world = hero.worldObj;
        if (y < 1 || !world.blockExists(x, y, z)) {
            return false;
        }
        double feet = y;
        if (!air) {
            AxisAlignedBB ground = ground(x, y, z);
            if (ground == null || world.getBlock(x, y - 1, z) == Blocks.cactus) {
                return false;
            }
            feet = ground.maxY;
        }
        double half = hero.width * 0.5D + 0.05D;
        AxisAlignedBB box = AxisAlignedBB.getBoundingBox(
            x + 0.5D - half,
            feet + 0.01D,
            z + 0.5D - half,
            x + 0.5D + half,
            feet + hero.height,
            z + 0.5D + half);
        return world.func_147461_a(box)
            .isEmpty() && !world.isAnyLiquid(box)
            && !world.func_147470_e(box) // fire or lava
            && world.rayTraceBlocks(
                Vec3.createVectorHelper(x + 0.5D, feet + hero.getEyeHeight(), z + 0.5D),
                Vec3.createVectorHelper(target.posX, target.boundingBox.minY + target.getEyeHeight(), target.posZ))
                == null;
    }
}
