package com.dchebakov.fiskcompanions.entity.ai.combat;

import net.minecraft.entity.Entity;

/** One danger to a character. Objects are reused by {@link ReactionBuffer}; don't keep references. */
public final class Threat {

    public enum Kind {
        /** Flying at the character; {@link #hitTick} estimates when it arrives. */
        PROJECTILE,
        /** The opponent swings at it in reach. */
        MELEE,
        /** The opponent charges a beam while facing it: the wind-up is visible, the shot isn't out yet. */
        CHARGE,
        /** The opponent's beam is on, aimed at it. */
        BEAM,
        /** Something hurt it, seen coming or not. */
        HIT
    }

    Kind kind;
    Entity source;
    /** Tick from which the character may act on it. */
    int noticedTick;
    int hitTick;
    int expiresTick;
    /** Never noticed: kept only so the same threat isn't judged twice. */
    boolean missed;
    /** The character has decided whether to guard against it. */
    boolean judged;

    public Kind kind() {
        return kind;
    }

    public Entity source() {
        return source;
    }

    public int hitTick() {
        return hitTick;
    }
}
