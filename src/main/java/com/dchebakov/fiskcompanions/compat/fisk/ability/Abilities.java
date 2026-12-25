package com.dchebakov.fiskcompanions.compat.fisk.ability;

import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

import com.dchebakov.fiskcompanions.compat.fisk.ability.ToggleAbility.Mode;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.fiskmods.heroes.client.pack.json.sound.SoundTrigger;
import com.fiskmods.heroes.common.damage.DamageProfile;
import com.fiskmods.heroes.common.damage.ModDamageSources;
import com.fiskmods.heroes.common.data.var.Vars;
import com.fiskmods.heroes.common.entity.effect.EntityEnergyBlast;
import com.fiskmods.heroes.common.entity.effect.EntityLightningCast;
import com.fiskmods.heroes.common.entity.projectile.EntityCactusSpike;
import com.fiskmods.heroes.common.entity.projectile.EntityColdBall;
import com.fiskmods.heroes.common.entity.projectile.EntityEnergyBolt;
import com.fiskmods.heroes.common.entity.projectile.EntityFireBlast;
import com.fiskmods.heroes.common.entity.projectile.EntityIcicle;
import com.fiskmods.heroes.common.hero.HeroIteration;
import com.fiskmods.heroes.common.hero.HeroTracker;
import com.fiskmods.heroes.common.hero.modifier.Modifier;
import com.fiskmods.heroes.common.hero.power.ModifierEntry;
import com.fiskmods.heroes.common.hero.power.PowerProperty;
import com.fiskmods.heroes.common.interaction.InteractionRepulsor;
import com.fiskmods.heroes.util.FiskMath;
import com.fiskmods.heroes.util.Raytrace;
import com.fiskmods.heroes.util.SHHelper;
import com.fiskmods.heroes.util.Vectors;
import com.google.common.collect.ImmutableList;

/** The power types the mob can use. See docs/fisk-internals.md for what is not covered yet. */
public final class Abilities {

    private Abilities() {}

    public static final List<ToggleAbility> TOGGLES = ImmutableList.of(
        new ToggleAbility(Modifier.HEAT_VISION, Vars.HEAT_VISION, Mode.BEAM, 32.0F),
        new ToggleAbility(Modifier.ENERGY_PROJECTION, Vars.ENERGY_PROJECTION, Mode.BEAM, 10.0F),
        new ToggleAbility(Modifier.SONIC_WAVES, Vars.SONIC_WAVES, Mode.BEAM, 12.0F),
        new ToggleAbility(Modifier.GRAVITY_MANIPULATION, Vars.GRAVITY_MANIP, Mode.BEAM, 24.0F),
        new ToggleAbility(Modifier.BLADE, Vars.BLADE, Mode.MELEE, 6.0F),
        new ToggleAbility(Modifier.CHARGED_PUNCH, Vars.PUNCHMODE, Mode.MELEE, 6.0F));
    // SHIELD is not a toggle here: ShieldController raises it against incoming attacks.

    /** In priority order: the first usable shot wins each decision. */
    public static final List<ShotAbility> SHOTS = ImmutableList.of(
        new ShotAbility(Modifier.GROUND_SMASH, 3.0F, true, Abilities::groundSmash),
        new ShotAbility(Modifier.REPULSOR_BLAST, 32.0F, false, (s, t, e) -> InteractionRepulsor.shoot(s)),
        new ShotAbility(Modifier.ENERGY_BLAST, 32.0F, false, Abilities::energyBlast),
        new ShotAbility(Modifier.ENERGY_BOLT, 32.0F, false, Abilities::energyBolt),
        new ShotAbility(Modifier.FIREBALL, 24.0F, false, Abilities::fireball),
        new ShotAbility(Modifier.CRYOBALL, 20.0F, false, Abilities::coldBall),
        new ShotAbility(Modifier.ICICLES, 20.0F, false, Abilities::icicles),
        new ShotAbility(Modifier.LIGHTNING_CAST, 32.0F, false, Abilities::lightning),
        new ShotAbility(Modifier.SPIKE_BURST, 14.0F, false, Abilities::spikeBurst),
        // Useless against someone in the air, and wasted on someone at the edge of it.
        new ShotAbility(
            Modifier.EARTHQUAKE,
            12.0F,
            true,
            Abilities::earthquake,
            (s, t, e, d) -> s.onGround && t.onGround && d <= e.get(PowerProperty.RADIUS) * 0.6F));

    /** Powers Fisk only lets a player use without the aiming pose. */
    private static boolean isBareHanded(Modifier modifier) {
        return modifier == Modifier.LIGHTNING_CAST || modifier == Modifier.SPIKE_BURST
            || modifier == Modifier.EARTHQUAKE;
    }

    /** True if the hero has any power that needs line-of-sight aiming (used to raise Fisk's AIMING pose). */
    public static boolean isRanged(Modifier modifier) {
        for (ShotAbility shot : SHOTS) {
            if (shot.modifier == modifier && modifier != Modifier.GROUND_SMASH && !isBareHanded(modifier)) {
                return true;
            }
        }
        for (ToggleAbility toggle : TOGGLES) {
            if (toggle.modifier == modifier && toggle.mode == Mode.BEAM) {
                return true;
            }
        }
        return false;
    }

    private static final double SPIKE_SPREAD = 0.9D;

    // ---- ports of Interaction*.receive (server side) ----

    /** InteractionEnergyBlast */
    private static void energyBlast(EntityLivingBase s, EntityLivingBase t, ModifierEntry e) {
        float range = e.get(PowerProperty.RANGE);
        DamageProfile profile = e.get(PowerProperty.DAMAGE_PROFILE);
        MovingObjectPosition mop = Raytrace.rayTrace(s, range, 4, 1.0F);
        if (mop != null && mop.entityHit != null) {
            profile.apply(mop.entityHit, s, ModDamageSources.ENERGY_BLAST, false);
        }
        if (mop == null) {
            mop = new MovingObjectPosition(0, 0, 0, 0, Vectors.getOffsetCoords(s, 0.0D, 0.0D, range), false);
        }
        s.worldObj.spawnEntityInWorld(new EntityEnergyBlast(s.worldObj, s, mop.hitVec));
        e.dispatchSoundAtEntity(s, SoundTrigger.SHOOT);
    }

    /** InteractionEnergyBolt */
    private static void energyBolt(EntityLivingBase s, EntityLivingBase t, ModifierEntry e) {
        HeroIteration iter = HeroTracker.iter(s);
        Vec3 src = Vectors.getOffsetCoords(s, -0.3D, -0.3D, 0.6D);
        EntityEnergyBolt bolt = new EntityEnergyBolt(s.worldObj, s, e.get(PowerProperty.DAMAGE_PROFILE), iter, false);
        bolt.setPosition(src.xCoord, src.yCoord, src.zCoord);
        if (Boolean.TRUE.equals(e.get(PowerProperty.IS_EXPLOSIVE))) {
            bolt.setExplosive(true);
        }
        s.worldObj.spawnEntityInWorld(bolt);
        e.dispatchSoundAtEntity(s, SoundTrigger.SHOOT);
    }

    /** InteractionFireball */
    private static void fireball(EntityLivingBase s, EntityLivingBase t, ModifierEntry e) {
        s.worldObj.spawnEntityInWorld(
            new EntityFireBlast(s.worldObj, s, e.get(PowerProperty.DAMAGE_PROFILE), e.get(PowerProperty.RADIUS)));
        s.swingItem();
        e.dispatchSoundAtEntity(s, SoundTrigger.SHOOT);
    }

    /** InteractionColdBall */
    private static void coldBall(EntityLivingBase s, EntityLivingBase t, ModifierEntry e) {
        s.worldObj.spawnEntityInWorld(
            new EntityColdBall(s.worldObj, s, e.get(PowerProperty.DAMAGE_PROFILE), e.get(PowerProperty.RADIUS)));
        s.swingItem();
        e.dispatchSoundAtEntity(s, SoundTrigger.SHOOT);
    }

    /** InteractionIcicleShoot */
    private static void icicles(EntityLivingBase s, EntityLivingBase t, ModifierEntry e) {
        DamageProfile profile = e.get(PowerProperty.DAMAGE_PROFILE);
        float charge = Vars.CRYO_CHARGE.get(s);
        float spread = e.get(PowerProperty.SPREAD);
        int count = (int) (charge * e.get(PowerProperty.QUANTITY));
        for (int i = 0; i <= count; ++i) {
            EntityIcicle icicle = new EntityIcicle(s.worldObj, s, profile);
            if (i > 0) {
                icicle.motionX += (Math.random() - 0.5D) * spread;
                icicle.motionY += (Math.random() - 0.5D) * spread;
                icicle.motionZ += (Math.random() - 0.5D) * spread;
            }
            s.worldObj.spawnEntityInWorld(icicle);
        }
        Vars.CRYO_CHARGE.set(s, 0.0F)
            .sync();
        s.swingItem();
        e.dispatchSoundAtEntity(s, SoundTrigger.SHOOT);
    }

    /** InteractionLightning: a bolt that jumps on to others near the point it hits. Allies are left out. */
    private static void lightning(EntityLivingBase s, EntityLivingBase t, ModifierEntry e) {
        float range = e.get(PowerProperty.RANGE);
        float radius = e.get(PowerProperty.CHAIN_RADIUS);
        DamageProfile profile = e.get(PowerProperty.DAMAGE_PROFILE);
        MovingObjectPosition mop = Raytrace.rayTrace(s, range, 0, 1.0F);
        if (mop == null) {
            mop = new MovingObjectPosition(0, 0, 0, 0, Vectors.getOffsetCoords(s, 0.0D, 0.0D, range), false);
        }
        Entity hit = mop.entityHit;
        s.worldObj.spawnEntityInWorld(new EntityLightningCast(s.worldObj, s, null, mop.hitVec, 3));
        if (hit != null && !isFriend(s, hit)) {
            profile.apply(hit, s, ModDamageSources.LIGHTNING.apply(s), false);
        }
        List<EntityLivingBase> chain = Vectors.getEntitiesNear(
            EntityLivingBase.class,
            s.worldObj,
            mop.hitVec.xCoord,
            mop.hitVec.yCoord,
            mop.hitVec.zCoord,
            radius);
        chain.removeIf(c -> c == s || c == hit || isFriend(s, c));
        for (EntityLivingBase c : chain) {
            s.worldObj.spawnEntityInWorld(new EntityLightningCast(s.worldObj, s, hit, Vectors.centerOf(c), 3));
            profile.apply(c, s, ModDamageSources.LIGHTNING.apply(s), 1.0F / chain.size(), false);
        }
        s.swingItem();
        e.dispatchSoundAtEntity(s, SoundTrigger.SHOOT);
    }

    /** InteractionSpikeBurst */
    private static void spikeBurst(EntityLivingBase s, EntityLivingBase t, ModifierEntry e) {
        DamageProfile profile = e.get(PowerProperty.DAMAGE_PROFILE);
        for (int i = 0; i <= 10; ++i) {
            EntityCactusSpike spike = new EntityCactusSpike(s.worldObj, s, profile);
            if (i > 0) {
                spike.motionX += (Math.random() - 0.5D) * SPIKE_SPREAD;
                spike.motionY += (Math.random() - 0.5D) * SPIKE_SPREAD;
                spike.motionZ += (Math.random() - 0.5D) * SPIKE_SPREAD;
            }
            s.worldObj.spawnEntityInWorld(spike);
        }
        s.swingItem();
        e.dispatchSoundAtEntity(s, SoundTrigger.SHOOT);
    }

    private static void earthquake(EntityLivingBase s, EntityLivingBase t, ModifierEntry e) {
        if (s instanceof EntityFiskHero) {
            ((EntityFiskHero) s).getPowers()
                .startQuake(new Quake((EntityFiskHero) s, e));
        }
        s.swingItem();
    }

    static boolean isFriend(EntityLivingBase s, Entity e) {
        return e instanceof EntityLivingBase && s.isOnSameTeam((EntityLivingBase) e)
            || s instanceof EntityFiskHero && e == ((EntityFiskHero) s).getOwner();
    }

    /**
     * InteractionGroundSmash, centred on the shooter. The block-throwing part is left out (no griefing yet), and allies
     * of the shooter are not hit.
     */
    private static void groundSmash(EntityLivingBase s, EntityLivingBase t, ModifierEntry e) {
        DamageProfile profile = e.get(PowerProperty.DAMAGE_PROFILE);
        float radius = e.get(PowerProperty.RADIUS);
        float knockback = e.get(PowerProperty.KNOCKBACK);
        Vec3 center = Vec3.createVectorHelper(s.posX, s.boundingBox.minY, s.posZ);
        for (EntityLivingBase entity : Vectors
            .getEntitiesNear(EntityLivingBase.class, s.worldObj, center.xCoord, center.yCoord, center.zCoord, radius)) {
            if (entity == s || s.isOnSameTeam(entity)) {
                continue;
            }
            float mult = FiskMath.getScaledDistance(center, Vectors.centerOf(entity), radius);
            profile.apply(entity, s, ModDamageSources.EXPLOSION.apply((Entity) entity), mult, false);
            if (knockback * mult > 0.0F) {
                // A zero amount reaches vanilla knockBack as a 0/0 and turns the victim's position into NaN.
                SHHelper.knockbackWithoutNotify(entity, s, knockback * mult);
            }
        }
        s.worldObj.playSoundEffect(center.xCoord, center.yCoord, center.zCoord, "random.explode", 2.0F, 0.8F);
        s.swingItem();
    }
}
