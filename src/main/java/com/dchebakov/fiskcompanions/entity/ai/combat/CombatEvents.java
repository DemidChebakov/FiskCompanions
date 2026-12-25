package com.dchebakov.fiskcompanions.entity.ai.combat;

import net.minecraft.entity.Entity;
import net.minecraftforge.event.entity.living.LivingHurtEvent;

import com.dchebakov.fiskcompanions.entity.EntityFiskHero;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Tells an attacking character that its attack landed, on any target. */
public final class CombatEvents {

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onHurt(LivingHurtEvent event) {
        Entity attacker = event.source.getEntity();
        if (attacker instanceof EntityFiskHero && attacker != event.entityLiving
            && !attacker.worldObj.isRemote
            && event.ammount > 0.0F) {
            ((EntityFiskHero) attacker).getCombat().memory.landed(event.ammount, attacker.ticksExisted);
        }
    }
}
