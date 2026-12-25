package com.dchebakov.fiskcompanions.entity.ai.combat;

import java.util.HashMap;
import java.util.Map;

/**
 * What the character tried lately and how it went, per kind of attack. A hit counts for the attack used last, if that
 * was under {@link #RESULT_TICKS} ago, as a person would judge it.
 */
public final class CombatMemory {

    private static final int RESULT_TICKS = 40;

    public static final class Entry {

        public int used, landed, blocked;
        public int lastUsed;
        public float damage;
    }

    private final Map<String, Entry> entries = new HashMap<>();
    private Entry last;
    private String lastName = "-";

    public void used(String attack, int now) {
        last = entries.computeIfAbsent(attack, k -> new Entry());
        lastName = attack;
        ++last.used;
        last.lastUsed = now;
    }

    public void landed(float damage, int now) {
        if (last != null && now - last.lastUsed <= RESULT_TICKS) {
            ++last.landed;
            last.damage += damage;
        }
    }

    public void blocked(int now) {
        if (last != null && now - last.lastUsed <= RESULT_TICKS) {
            ++last.blocked;
        }
    }

    public String lastAttack() {
        return lastName;
    }

    public Entry get(String attack) {
        return entries.get(attack);
    }

    public void clear() {
        entries.clear();
        last = null;
        lastName = "-";
    }

    @Override
    public String toString() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Entry> e : entries.entrySet()) {
            Entry v = e.getValue();
            b.append(b.length() > 0 ? ", " : "")
                .append(e.getKey())
                .append(' ')
                .append(v.used)
                .append('/')
                .append(v.landed)
                .append('/')
                .append(v.blocked);
        }
        return b.toString();
    }
}
