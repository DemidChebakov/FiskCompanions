package com.dchebakov.fiskcompanions.entity.ai.combat;

import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;

/**
 * Optional log of what fighting characters see and think, once a second each: {@code /fccombat debug on}, or
 * {@code -Dfiskcompanions.combatdebug=true}. Off by default; no text is built while it is off.
 */
public final class CombatDebug {

    public static volatile boolean enabled = Boolean.getBoolean("fiskcompanions.combatdebug");

    private CombatDebug() {}

    /** An action or toggle just happened (called for every use, so check {@link #enabled} first). */
    public static void used(EntityFiskHero hero, String what) {
        FiskCompanions.LOG
            .info("[combat] {}#{} t={} USES {}", hero.getHeroKey(), hero.getEntityId(), hero.ticksExisted, what);
    }

    static void decided(EntityFiskHero hero, String scores, String pick) {
        FiskCompanions.LOG.info(
            "[combat] {}#{} t={} PICKS {} of {}",
            hero.getHeroKey(),
            hero.getEntityId(),
            hero.ticksExisted,
            pick,
            scores);
    }

    static void trace(EntityFiskHero hero, CombatBrain brain) {
        CombatSenses s = brain.senses;
        if (s.opponent == null || (hero.ticksExisted + hero.getEntityId()) % 20 != 0) {
            return;
        }
        Threat t = brain.threat();
        FiskCompanions.LOG.info(
            "[combat] {}#{} vs {} | {} | {} | {} | threat={} noticed {} of {} | last={} | used/landed/blocked: {}",
            hero.getHeroKey(),
            hero.getEntityId(),
            s.opponent.getCommandSenderName(),
            brain,
            brain.getProfile() != null ? brain.getProfile().style : "no suit",
            String.format(
                "dist %.1f closing %.2f height %+.1f%s%s%s%s%s%s",
                s.distance,
                s.closingSpeed,
                s.heightDifference,
                s.sees ? "" : " HIDDEN",
                s.opponentGuards ? " GUARDS" : "",
                s.opponentCharges ? " CHARGES" : "",
                s.opponentBeams ? " BEAMS" : "",
                s.opponentFlies ? " flies" : "",
                s.opponentIsOpen() ? " OPEN" : ""),
            t != null ? t.kind() + " in " + Math.max(0, t.hitTick() - hero.ticksExisted) : "-",
            brain.reactions.seen - brain.reactions.missed,
            brain.reactions.seen,
            brain.memory.lastAttack(),
            brain.memory);
    }
}
