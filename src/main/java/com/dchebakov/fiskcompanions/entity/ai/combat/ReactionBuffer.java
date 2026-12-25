package com.dchebakov.fiskcompanions.entity.ai.combat;

import java.util.Random;

import net.minecraft.entity.Entity;

/**
 * Human reactions: a threat the senses pick up reaches the character's decisions only after a delay, and sometimes not
 * at all. The same threat (kind and source) is judged once, until it is gone for {@link #FORGET_TICKS}.
 */
public final class ReactionBuffer {

    private static final int SIZE = 8;
    private static final int FORGET_TICKS = 12;

    private final Threat[] slots = new Threat[SIZE];
    private final Random random;
    public int seen, missed, delaySum;
    /** Dev self-test: notice everything. */
    boolean neverMiss;
    private final int[] seenByKind = new int[Threat.Kind.values().length];

    public ReactionBuffer(Random random) {
        this.random = random;
        for (int i = 0; i < SIZE; ++i) slots[i] = new Threat();
    }

    /** The senses see this threat right now. Returns true if it is a new one. */
    public boolean sense(Threat.Kind kind, Entity source, int now, int ticksToHit, boolean fast) {
        Threat free = null;
        for (Threat t : slots) {
            if (t.source == source && t.kind == kind && now <= t.expiresTick) {
                t.expiresTick = now + FORGET_TICKS;
                t.hitTick = now + ticksToHit;
                return false;
            }
            if (free == null || t.expiresTick < free.expiresTick) free = t; // an expired one, else the oldest
        }
        int min = fast ? CombatTuning.fastReactionMin : CombatTuning.reactionMin;
        int max = Math.max(min, fast ? CombatTuning.fastReactionMax : CombatTuning.reactionMax);
        int delay = min + random.nextInt(max - min + 1);
        free.kind = kind;
        free.source = source;
        free.judged = false;
        free.missed = !neverMiss
            && random.nextInt(100) < (fast ? CombatTuning.fastMissChance : CombatTuning.missChance);
        free.noticedTick = now + delay;
        free.hitTick = now + ticksToHit;
        free.expiresTick = now + FORGET_TICKS;
        ++seen;
        ++seenByKind[kind.ordinal()];
        if (free.missed) ++missed;
        else delaySum += delay;
        return true;
    }

    /** How many threats of this kind the senses picked up so far, noticed or not. */
    public int seenOf(Threat.Kind kind) {
        return seenByKind[kind.ordinal()];
    }

    /** The noticed threat that strikes first, or null. */
    public Threat mostUrgent(int now) {
        return mostUrgent(now, false);
    }

    /** {@code newOnly}: leave out threats the character has already made up its mind about. */
    Threat mostUrgent(int now, boolean newOnly) {
        Threat best = null;
        for (Threat t : slots) {
            if (t.source == null || t.missed || now < t.noticedTick || now > t.expiresTick) continue;
            if (newOnly && t.judged || !t.source.isEntityAlive()) continue;
            if (best == null || t.hitTick < best.hitTick) best = t;
        }
        return best;
    }

    public void clear() {
        for (Threat t : slots) {
            t.source = null;
            t.expiresTick = 0;
        }
    }
}
