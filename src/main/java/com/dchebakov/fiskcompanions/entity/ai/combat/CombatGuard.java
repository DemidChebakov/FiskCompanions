package com.dchebakov.fiskcompanions.entity.ai.combat;

import java.util.Random;

import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.dchebakov.fiskcompanions.entity.ai.ShieldController;

/**
 * Decides between hiding behind the shield, stepping aside and taking the hit. Only a threat the character has noticed
 * counts, each one is judged once, and
 * a guard is worth less right after the last one. The shield comes down when the danger is over, after a while in any
 * case, and soon when the opponent guards too: then there is nothing to hide from.
 */
final class CombatGuard {

    private static final float RAISE_SCORE = 0.6F;

    private final EntityFiskHero hero;
    private final CombatBrain brain;
    private final Random random;
    private boolean up;
    private int heldTicks, reassessAt, mutualTicks, mutualLimit;
    private int loweredTick = -1000, lastDodge = -1000;
    private boolean sure;

    CombatGuard(EntityFiskHero hero, CombatBrain brain, Random random) {
        this.hero = hero;
        this.brain = brain;
        this.random = random;
    }

    /** Dev self-test: the next attack is not one the character misses or takes on purpose. */
    void sureForTest() {
        sure = true;
        brain.reactions.neverMiss = true;
    }

    void update() {
        ShieldController shield = hero.getShield();
        if (shield.isForcedForTest()) {
            return;
        }
        if (up && !shield.isBlocking()) {
            down(); // broken or switched off by the suit
        } else if (up) {
            hold(shield);
        } else if (!hero.getPowers()
            .isBeaming() && !brain.mover.isDodging()) {
                consider(shield);
            }
    }

    private void consider(ShieldController shield) {
        Threat threat = brain.reactions.mostUrgent(hero.ticksExisted, true);
        if (threat == null) {
            return;
        }
        threat.judged = true;
        float guard = shield.canGuard() ? sure ? 10.0F : score(threat) : 0.0F;
        float dodge = brain.mover.canDodge() ? dodgeScore(threat) : 0.0F;
        if (Math.max(guard, dodge) < RAISE_SCORE) {
            return;
        }
        if (dodge > guard) {
            int ticks = brain.between(CombatTuning.dodgeMin, CombatTuning.dodgeMax);
            if (brain.mover.dodge(threat, ticks)) {
                lastDodge = hero.ticksExisted;
                brain.dodged(ticks);
                return;
            }
            if (guard < RAISE_SCORE) {
                return; // no room to step aside
            }
        }
        sure = brain.reactions.neverMiss = false;
        shield.raise(threat.source);
        if (shield.isBlocking()) {
            up = true;
            heldTicks = mutualTicks = 0;
            reassessAt = brain.between(CombatTuning.guardMin, CombatTuning.guardMin * 2);
            mutualLimit = brain.between(CombatTuning.reactionMin, CombatTuning.reactionMax);
            brain.guardRaised();
        }
    }

    /** A shot from afar is best stepped aside from; a punch only now and then, or nobody would ever hit back. */
    private float dodgeScore(Threat threat) {
        int now = hero.ticksExisted;
        float score;
        switch (threat.kind) {
            case PROJECTILE:
                if (threat.hitTick - now < 2) return 0.0F; // too late
                score = 0.95F;
                break;
            case CHARGE:
                score = 0.85F;
                break;
            case BEAM:
                score = 0.8F;
                break;
            case MELEE:
                score = 0.55F;
                break;
            default:
                score = brain.senses.distance > 5.0D ? 0.65F : 0.35F; // being shot by something it can't see coming
                break;
        }
        int rested = now - lastDodge;
        score *= CombatTuning.dodgeRest <= 0 ? 1.0F : Math.min(1.0F, rested / (float) CombatTuning.dodgeRest);
        if (hero.getHealth() < hero.getMaxHealth() * 0.4F) score *= 1.2F;
        if (brain.senses.opponentIsOpen()) score *= 0.7F;
        if (brain.inCombo()) score *= 0.6F;
        return score * CombatTuning.dodgeTendency / 100.0F * (0.65F + random.nextFloat() * 0.7F);
    }

    private float score(Threat threat) {
        CombatSenses senses = brain.senses;
        boolean flying = threat.kind == Threat.Kind.PROJECTILE;
        if (!flying && threat.source == senses.opponent && senses.opponentGuards) {
            return 0.0F;
        }
        float score;
        switch (threat.kind) {
            case BEAM:
                score = 1.0F;
                break;
            case CHARGE:
                score = 0.95F;
                break;
            case PROJECTILE:
                score = 0.9F;
                break;
            default:
                score = 0.75F;
                break;
        }
        // Fresh from the last guard, it is time to hit back; attack rather than hide from someone who is open.
        int rested = hero.ticksExisted - loweredTick;
        score *= CombatTuning.guardRest <= 0 ? 1.0F : Math.min(1.0F, rested / (float) CombatTuning.guardRest);
        if (hero.getHealth() < hero.getMaxHealth() * 0.4F) score *= 1.25F;
        if (senses.opponentIsOpen()) score *= 0.7F;
        if (brain.inCombo()) score *= 0.7F;
        score *= CombatTuning.guardTendency / 100.0F;
        return score * (0.65F + random.nextFloat() * 0.7F);
    }

    private void hold(ShieldController shield) {
        ++heldTicks;
        Threat threat = brain.reactions.mostUrgent(hero.ticksExisted);
        boolean projectile = threat != null && threat.kind == Threat.Kind.PROJECTILE;
        if (threat != null) {
            threat.judged = true;
            shield.face(threat.source);
        }
        mutualTicks = brain.senses.opponentGuards && !projectile ? mutualTicks + 1 : 0;
        if (heldTicks >= CombatTuning.guardMax || mutualTicks >= mutualLimit
            || heldTicks >= reassessAt && threat == null) {
            shield.lower();
            down();
        } else if (heldTicks >= reassessAt) {
            reassessAt = heldTicks + brain.between(5, 15);
        }
    }

    private void down() {
        up = false;
        loweredTick = hero.ticksExisted;
        brain.guardLowered();
    }

    void drop() {
        if (up) {
            hero.getShield()
                .lower();
            down();
        }
    }
}
