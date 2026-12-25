package com.dchebakov.fiskcompanions.compat.fisk.ability;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Random;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.Vec3;

import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.fiskmods.heroes.common.damage.DamageProfile;
import com.fiskmods.heroes.common.damage.ModDamageSources;
import com.fiskmods.heroes.common.entity.effect.EntityEarthquake;
import com.fiskmods.heroes.common.hero.modifier.Modifier;
import com.fiskmods.heroes.common.hero.power.ModifierEntry;
import com.fiskmods.heroes.common.hero.power.PowerProperty;

/**
 * An EARTHQUAKE around the character. Fisk's own quake entity shakes everyone, allies too, and almost every other tick;
 * so it is spawned for its looks only (the client gets the full size, the server's copy is shrunk to nothing), and the
 * shaking is done here: allies are spared and there is time to jump or fly out between the tremors. No blocks break.
 */
public final class Quake {

    private static final int TREMOR_TICKS = 5;
    private static final Field RADIUS = radiusField();

    private final EntityFiskHero hero;
    private final DamageProfile damage;
    private final float radius, knockback;
    private final double x, y, z;
    private final Random random = new Random();
    private int ticksLeft;

    Quake(EntityFiskHero hero, ModifierEntry entry) {
        this.hero = hero;
        damage = entry.get(PowerProperty.DAMAGE_PROFILE);
        radius = entry.get(PowerProperty.RADIUS);
        knockback = entry.get(PowerProperty.KNOCKBACK);
        ticksLeft = FiskBridge.prop(entry, PowerProperty.DURATION, 60);
        x = hero.posX;
        y = hero.boundingBox.minY;
        z = hero.posZ;
        if (RADIUS != null) {
            EntityEarthquake effect = new EntityEarthquake(
                hero.worldObj,
                hero,
                Vec3.createVectorHelper(x, y, z),
                damage,
                radius,
                knockback,
                ticksLeft);
            hero.worldObj.spawnEntityInWorld(effect); // sends the size to the clients at once
            try {
                RADIUS.setFloat(effect, 0.0F);
            } catch (IllegalAccessException e) {
                effect.setDead();
            }
        }
    }

    /** Every tick; false once it is over. */
    public boolean tick() {
        if (--ticksLeft % TREMOR_TICKS == 0) {
            List<?> near = hero.worldObj.getEntitiesWithinAABB(
                EntityLivingBase.class,
                net.minecraft.util.AxisAlignedBB
                    .getBoundingBox(x - radius, y - radius / 3, z - radius, x + radius, y + radius / 3, z + radius));
            for (Object o : near) {
                EntityLivingBase e = (EntityLivingBase) o;
                if (e == hero || !e.onGround || Abilities.isFriend(hero, e) || Modifier.EARTHQUAKE.test(e)) {
                    continue;
                }
                e.motionX += (random.nextDouble() - 0.5D) * knockback;
                e.motionY += random.nextDouble() * knockback * 0.5D;
                e.motionZ += (random.nextDouble() - 0.5D) * knockback;
                e.velocityChanged = true;
                damage.apply(e, hero, ModDamageSources.TREMOR.apply(hero), false);
            }
        }
        return ticksLeft > 0;
    }

    private static Field radiusField() {
        try {
            Field f = EntityEarthquake.class.getDeclaredField("radius");
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null; // another Fisk version: no effect to see, the quake itself still works
        }
    }
}
