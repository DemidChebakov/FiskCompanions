package com.dchebakov.fiskcompanions.entity.ai.combat;

import net.minecraft.entity.EntityLivingBase;

import com.dchebakov.fiskcompanions.entity.EntityFiskHero;

/** Notices when a fight goes nowhere: nobody gets hurt and nobody gets closer. */
final class StalemateWatch {

    private static final double APPROACH = 0.05D;

    private final EntityFiskHero hero;
    private int lastProgress;
    private float ownHealth, theirHealth;
    int count;

    StalemateWatch(EntityFiskHero hero) {
        this.hero = hero;
    }

    void reset() {
        lastProgress = hero.ticksExisted;
    }

    /** True once each time the limit runs out. */
    boolean update(CombatSenses senses) {
        EntityLivingBase opponent = senses.opponent;
        int now = hero.ticksExisted;
        if (opponent == null || hero.getHealth() < ownHealth
            || opponent.getHealth() < theirHealth
            || senses.distance > 6.0D && senses.closingSpeed > APPROACH) {
            lastProgress = now;
        }
        ownHealth = hero.getHealth();
        theirHealth = opponent != null ? opponent.getHealth() : 0.0F;
        if (now - lastProgress < CombatTuning.stalemateTicks) {
            return false;
        }
        lastProgress = now;
        ++count;
        return true;
    }
}
