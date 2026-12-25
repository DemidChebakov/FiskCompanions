package com.dchebakov.fiskcompanions.entity.ai.combat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;

import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.dchebakov.fiskcompanions.entity.ai.AIMeleeAttack;
import com.fiskmods.heroes.common.hero.HeroIteration;
import com.fiskmods.heroes.common.hero.modifier.Modifier;

/**
 * Decides what a character does in a fight, one thing at a time: it scores everything its suit can do at this moment,
 * picks one of the best, does it, and recovers before the next. The controllers (powers, weapons, shield, melee task)
 * are the hands: they ask {@link #mayUse}/{@link #powerToUse} and report back what they did. Server side.
 */
public final class CombatBrain {

    public enum Kind {
        MELEE,
        POWER,
        GUN,
        BOW,
        THROW
    }

    enum Phase {
        /** Nothing to do yet; decides when the timer runs out. */
        IDLE,
        /** Picked an action: winding up, or closing in for a punch. */
        COMMIT,
        /** In a combo or a burst of shots. */
        ACTIVE,
        BEAM,
        RECOVER
    }

    private static final class Option {

        final Kind kind;
        final Modifier power;
        final String name;
        float score;

        Option(Kind kind, Modifier power, String name) {
            this.kind = kind;
            this.power = power;
            this.name = name;
        }
    }

    private static final int PROFILE_TICKS = 40;
    /** A picked action that can't be done within this time (target moved off, power went off) is dropped. */
    private static final int COMMIT_TICKS = 20;
    private static final int COUNTER_MIN = 4, COUNTER_MAX = 8;
    private static final int COUNTER_TICKS = 25;
    /** Options this close to the best one are equally good; one of them is picked at random. */
    private static final float NEAR_BEST = 0.85F;
    /** Waiting for a better moment competes with this score. */
    private static final float WAIT_SCORE = 0.22F;
    private static final int FRESH_TICKS = 100;
    private static final int TIRED_TICKS = 100;
    /** Once it moves in, it stays in for at least this long, hurt or not. */
    private static final int PRESS_TICKS = 60;
    private static final int BROKEN_PUNCH_TICKS = 20;

    /** Dev self-test: use this power whenever it is ready. */
    public Modifier onlyForTest;

    private final EntityFiskHero hero;
    private final Random random = new Random();
    public final ReactionBuffer reactions = new ReactionBuffer(random);
    public final CombatSenses senses;
    public final CombatMemory memory = new CombatMemory();
    private final CombatGuard guard;
    private final StalemateWatch stalemate;
    public final GroundMover mover;
    public final AirMover airMover;
    private CombatProfile profile;
    private HeroIteration profiledSuit;
    private boolean broken;

    private Phase phase = Phase.IDLE;
    private Option action;
    /** Ticks until the current phase may go on. */
    private int timer;
    /** Ticks spent waiting for the current action's next step. */
    private int waited;
    /** Punches or bullets left in the combo or burst. */
    private int left;
    /** Punches picked in a row that never got within reach. */
    private int outOfReach;
    /** Since when nobody has hurt the character (or since the fight began). */
    private int unhurtSince, pressUntil;
    private float lastHealth;
    private int dodges;
    /** After a stalemate: what didn't work, and until when it is unattractive. */
    private String tiredOf;
    /** Until then a counterattack is attractive: a blow was just blocked or dodged. */
    private int counterUntil;
    private int tiredUntil;

    public CombatBrain(EntityFiskHero hero) {
        this.hero = hero;
        senses = new CombatSenses(hero, reactions);
        guard = new CombatGuard(hero, this, random);
        stalemate = new StalemateWatch(hero);
        mover = new GroundMover(hero, this, random);
        airMover = new AirMover(hero, this, random);
    }

    /** What the suit can do; null without a suit. */
    public CombatProfile getProfile() {
        return profile;
    }

    /** Every tick, before the controllers. An error stops only the brain of this character; it then just punches. */
    public void update() {
        if (broken) {
            if (timer > 0) --timer;
            return;
        }
        try {
            if (hero.ticksExisted == 1 && CombatTuning.seed != 0) {
                random.setSeed(CombatTuning.seed);
            }
            HeroIteration suit = hero.getWornSuit();
            if (suit != profiledSuit || (hero.ticksExisted + hero.getEntityId()) % PROFILE_TICKS == 0) {
                profile = CombatProfile.of(hero); // again now and then: transformations change the punch
                profiledSuit = suit;
            }
            EntityLivingBase target = hero.getAttackTarget();
            if (target != null && !target.isEntityAlive()) {
                target = null;
            }
            if (target != senses.opponent) {
                reset(target);
            }
            if (hero.getHealth() < lastHealth) unhurtSince = hero.ticksExisted;
            lastHealth = hero.getHealth();
            if (hero.ticksExisted - unhurtSince >= CombatTuning.pressAfter) {
                pressUntil = hero.ticksExisted + PRESS_TICKS;
            }
            senses.update(fast());
            guard.update();
            act();
            if (CombatDebug.enabled) {
                CombatDebug.trace(hero, this);
            }
        } catch (RuntimeException e) {
            reset(null);
            broken = true;
            FiskCompanions.LOG.warn("Combat brain of {} stopped", hero.getHeroKey(), e);
        }
    }

    private void act() {
        if (senses.opponent == null || mover.isDodging()
            || hero.getShield()
                .isBlocking()) {
            return;
        }
        if (hero.getPowers()
            .isBeaming()) {
            phase = Phase.BEAM;
            return;
        }
        if (stalemate.update(senses)) {
            tiredOf = memory.lastAttack();
            tiredUntil = hero.ticksExisted + TIRED_TICKS;
            idle(0);
        }
        if (timer > 0) {
            --timer;
        }
        switch (phase) {
            case BEAM:
                recover(CombatTuning.heavyRestMin, CombatTuning.heavyRestMax);
                break;
            case COMMIT:
                if (timer <= 0 && ++waited > COMMIT_TICKS) {
                    if (action.kind == Kind.MELEE) ++outOfReach;
                    idle(0);
                }
                break;
            case ACTIVE:
                if (timer <= 0 && ++waited > COMMIT_TICKS) {
                    recover(CombatTuning.shotRestMin, CombatTuning.shotRestMax);
                }
                break;
            case RECOVER:
            case IDLE:
            default:
                if (timer <= 0) decide();
                break;
        }
    }

    // ---- choosing ----

    private void decide() {
        List<Option> options = new ArrayList<>();
        boolean reach = AIMeleeAttack.inReach(hero, senses.opponent);
        add(options, Kind.MELEE, null, "melee", reach);
        if (senses.sees) {
            for (Modifier m : hero.getPowers()
                .readyPowers(senses.distance)) {
                add(options, Kind.POWER, m, m.getName(), reach);
            }
            if (hero.getWeapons()
                .canFireGun(senses.distance)) add(options, Kind.GUN, null, "gun", reach);
            if (hero.getWeapons()
                .canShootBow(senses.distance)) add(options, Kind.BOW, null, "bow", reach);
            if (hero.getWeapons()
                .canThrowShield(senses.distance)) add(options, Kind.THROW, null, "shield_throw", reach);
        }
        float best = 0.0F;
        if (onlyForTest != null && options.stream()
            .anyMatch(o -> o.power == onlyForTest)) {
            options.removeIf(o -> o.power != onlyForTest);
        }
        for (Option o : options) best = Math.max(best, o.score);
        List<Option> good = new ArrayList<>();
        for (Option o : options) if (o.score >= best * NEAR_BEST) good.add(o);
        boolean wait = reach && best < WAIT_SCORE && hero.ticksExisted >= tiredUntil;
        Option pick = wait ? null : good.get(random.nextInt(good.size()));
        if (CombatDebug.enabled) {
            StringBuilder b = new StringBuilder();
            for (Option o : options) b.append(String.format("%s %.2f, ", o.name, o.score));
            CombatDebug.decided(hero, b.toString(), pick != null ? pick.name : "wait");
        }
        if (pick == null) {
            idle(between(CombatTuning.decisionMin, CombatTuning.decisionMax));
            return;
        }
        action = pick;
        phase = Phase.COMMIT;
        waited = left = 0;
        timer = pick.kind == Kind.MELEE ? 0
            : pick.kind == Kind.BOW ? between(CombatTuning.drawMin, CombatTuning.drawMax)
                : between(CombatTuning.windUpMin, CombatTuning.windUpMax);
    }

    private void add(List<Option> options, Kind kind, Modifier power, String name, boolean reach) {
        Option o = new Option(kind, power, name);
        float punch = profile != null ? Math.max(1.0F, profile.punchDamage) : 3.0F;
        CombatProfile.Power known = power != null && profile != null ? profile.find(power) : null;
        boolean beam = known != null
            && (known.kind == CombatProfile.PowerKind.BEAM || known.kind == CombatProfile.PowerKind.CHARGED_BEAM);
        boolean area = known != null && known.kind == CombatProfile.PowerKind.AREA;
        boolean move = known != null && known.kind == CombatProfile.PowerKind.MOVE;
        // These don't hurt by themselves; their use is what comes after.
        boolean trick = known != null
            && (known.kind == CombatProfile.PowerKind.GRAB || known.kind == CombatProfile.PowerKind.SPELLS);
        // Expected effect, against its own punch. A beam hits many times; a gadget or gun is more than its number.
        float damage = kind == Kind.MELEE ? 1.0F : known != null && !trick ? known.damage / punch : 0.8F;
        boolean ranged = profile != null && profile.keepsRange >= 70;
        float score = 0.6F + 0.3F * Math.min(2.0F, damage) + (beam ? 0.15F : 0.0F);
        if (move) {
            score = moveScore(reach, ranged);
            if (score <= 0.0F) return;
        }
        if (kind == Kind.MELEE && ranged && !pressesOn()) score *= 0.75F; // fists are its second choice
        if (kind == Kind.MELEE && !reach) {
            score *= pressesOn() ? 0.9F : senses.distance <= 6.0D ? 0.6F : senses.distance <= 12.0D ? 0.35F : 0.25F;
            score /= 1 + Math.min(3, outOfReach); // walking up to the opponent isn't working: use something else
        }
        // What was used lately is less interesting, and so is what the opponent keeps blocking or evading.
        CombatMemory.Entry past = memory.get(name);
        if (past != null) {
            float age = Math.min(1.0F, (hero.ticksExisted - past.lastUsed) / (float) FRESH_TICKS);
            score *= 0.5F + 0.5F * age;
            if (past.used >= 2) {
                score *= 1.0F - 0.5F * Math.min(1.0F, past.blocked / (float) past.used);
                // Never did anything (a bulletproof suit, say): try it less and less, but not never.
                if (past.landed == 0 && !move && !trick) score *= Math.max(0.35F, 1.0F - 0.1F * past.used);
            }
        }
        if (move) {
            // where to stand doesn't depend on the opponent's shield
        } else if (senses.opponentGuards) {
            // Shields cover the front: from the side or behind it is a good moment.
            score *= senses.besideGuard ? kind == Kind.MELEE && reach ? 1.3F : 1.0F : area ? 0.9F : 0.5F;
        } else if (kind == Kind.MELEE && reach && (senses.opponentIsOpen() || senses.opponentCharges)) {
            score *= 1.35F;
        }
        if (hero.ticksExisted < counterUntil && !beam && (kind != Kind.MELEE || reach)) score *= 1.25F;
        if (beam && reach && senses.opponentSwings) score *= 0.7F; // stands still while being hit
        if (hero.getHealth() < hero.getMaxHealth() * 0.4F) score *= kind == Kind.MELEE ? 0.85F : 1.1F;
        if (name.equals(tiredOf) && hero.ticksExisted < tiredUntil) score *= 0.4F;
        float spread = CombatTuning.randomness / 100.0F;
        o.score = score * (1.0F - spread + random.nextFloat() * 2.0F * spread);
        options.add(o);
    }

    /** Jumping somewhere else is worth it when walking there isn't. */
    private float moveScore(boolean reach, boolean ranged) {
        if (onlyForTest == Modifier.TELEPORTATION) return 1.0F;
        if (wantsDistance()) return 0.95F;
        if (senses.opponentGuards && senses.distance < 8.0D && !senses.besideGuard) return 0.85F;
        if (reach || ranged && !pressesOn()) return 0.0F;
        if (outOfReach > 0) return 0.9F;
        return senses.distance > 6.0D ? 0.7F : 0.0F;
    }

    /** Badly hurt, with the opponent right in front of it. */
    public boolean wantsDistance() {
        return hero.getHealth() < hero.getMaxHealth() * 0.35F && senses.distance < 4.0D;
    }

    // ---- for the controllers ----

    /** The character may do this now: it picked it, and neither guards nor waits. */
    public boolean mayUse(Kind kind) {
        if (broken) {
            return kind == Kind.MELEE && timer <= 0;
        }
        return action != null && action.kind == kind
            && (phase == Phase.COMMIT || phase == Phase.ACTIVE)
            && timer <= 0
            && !mover.isDodging()
            && !hero.getShield()
                .isBlocking()
            && !hero.getPowers()
                .isBeaming();
    }

    /** Going in for a punch, or in the middle of a combo. */
    boolean closesIn() {
        return broken || action != null && action.kind == Kind.MELEE
            && (phase == Phase.COMMIT || phase == Phase.ACTIVE)
            && !hero.getShield()
                .isBlocking();
    }

    /**
     * It is winning from afar without a scratch: time to go in. Being hurt sends it back to its distance, a little
     * later.
     */
    boolean pressesOn() {
        return hero.ticksExisted < pressUntil;
    }

    /** Walking up to the opponent has failed several times in a row, and that is how it wants to fight. */
    public boolean cannotGetClose() {
        return outOfReach >= 2 && (profile == null || profile.keepsRange < 70 || pressesOn());
    }

    /** Back on the ground: walking up to the opponent gets a new chance. */
    public void landed() {
        outOfReach = 0;
    }

    /** About to use a power or weapon: turns to the target first. */
    public boolean isWindingUp() {
        return phase == Phase.COMMIT && timer > 0 && action.kind != Kind.MELEE;
    }

    public boolean isPreparing(Modifier power) {
        return isWindingUp() && action.power == power;
    }

    /** The bow is up and being drawn, or drawn and about to be let go. */
    public boolean isDrawingBow() {
        return action != null && action.kind == Kind.BOW
            && phase == Phase.COMMIT
            && !mover.isDodging()
            && !hero.getShield()
                .isBlocking();
    }

    /** The power to use now, or null. */
    public Modifier powerToUse() {
        return mayUse(Kind.POWER) ? action.power : null;
    }

    public void punched() {
        if (broken) {
            timer = BROKEN_PUNCH_TICKS;
            return;
        }
        memory.used("melee", hero.ticksExisted);
        outOfReach = 0;
        if (phase != Phase.ACTIVE) {
            left = between(1, CombatTuning.maxCombo);
            hero.getPowers()
                .record("combo");
        }
        step(CombatTuning.punchGapMin, CombatTuning.punchGapMax, CombatTuning.comboRestMin, CombatTuning.comboRestMax);
    }

    public void shotGun() {
        memory.used("gun", hero.ticksExisted);
        if (phase != Phase.ACTIVE) {
            left = between(CombatTuning.burstMin, CombatTuning.burstMax);
        }
        step(0, 0, CombatTuning.heavyRestMin, CombatTuning.heavyRestMax); // the gun's own cooldown paces its shots
    }

    private void step(int gapMin, int gapMax, int restMin, int restMax) {
        if (--left > 0) {
            phase = Phase.ACTIVE;
            waited = 0;
            timer = pause(gapMin, gapMax);
        } else {
            recover(restMin, restMax);
        }
    }

    /** A single attack is over: a shot, a gadget, an arrow, or a big move ({@code heavy}). */
    public void used(String name, boolean heavy) {
        memory.used(name, hero.ticksExisted);
        if (heavy) recover(CombatTuning.heavyRestMin, CombatTuning.heavyRestMax);
        else recover(CombatTuning.shotRestMin, CombatTuning.shotRestMax);
    }

    public void beamStarted() {
        if (action != null) {
            memory.used(action.name, hero.ticksExisted);
        }
        phase = Phase.BEAM;
    }

    // ---- for the guard ----

    boolean inCombo() {
        return phase == Phase.ACTIVE;
    }

    void guardRaised() {
        idle(0);
    }

    /** Stepped aside: whatever it was doing is off, and the next thing may be a counterattack. */
    void dodged(int ticks) {
        idle(ticks + between(COUNTER_MIN, COUNTER_MAX));
        counterUntil = hero.ticksExisted + ticks + COUNTER_TICKS;
        ++dodges;
        hero.getPowers()
            .record("dodge");
    }

    public int dodges() {
        return dodges;
    }

    /** The guard just came down: strike back almost at once, that is the opening the block was for. */
    void guardLowered() {
        counterUntil = hero.ticksExisted + COUNTER_TICKS;
        idle(between(COUNTER_MIN, COUNTER_MAX));
    }

    int between(int min, int max) {
        return min + random.nextInt(Math.max(1, max - min + 1));
    }

    // ---- state ----

    private void idle(int ticks) {
        phase = Phase.IDLE;
        action = null;
        timer = ticks;
        waited = left = 0;
    }

    private void recover(int min, int max) {
        idle(pause(min, max));
        phase = Phase.RECOVER;
    }

    private static final int SHORTEST_PAUSE = 8;

    private int pause(int min, int max) {
        int ticks = between(min, max);
        // Quicker, but never two attacks in a blink.
        return fast() ? Math.max(Math.min(ticks, SHORTEST_PAUSE), ticks * CombatTuning.fastPausePercent / 100) : ticks;
    }

    private boolean fast() {
        return profile != null && profile.fastReflexes;
    }

    /** The one place where a fight ends or changes opponent: nothing temporary survives it. */
    public void reset(EntityLivingBase newOpponent) {
        // A new opponent is noticed first, and changing opponents is no way around the pause after an attack.
        idle(Math.max(timer, between(CombatTuning.reactionMin, CombatTuning.reactionMax)));
        if (newOpponent == null) {
            guard.drop();
            reactions.clear();
        } // else keep them: the hit that started this fight is a threat too
        if (newOpponent != senses.opponent) {
            hero.getPowers()
                .dropTarget();
        }
        memory.clear();
        senses.reset(newOpponent);
        stalemate.reset();
        unhurtSince = hero.ticksExisted;
        pressUntil = counterUntil = 0;
        mover.reset();
        tiredOf = null;
        tiredUntil = outOfReach = 0;
    }

    /** The suit or the side changed. */
    public void forget() {
        profiledSuit = null;
        profile = null;
        reset(null);
    }

    public void hurtBy(Entity attacker) {
        if (attacker != null && attacker != hero
            && !broken
            && !(attacker instanceof EntityLivingBase && hero.isOnSameTeam((EntityLivingBase) attacker))) {
            senses.hurtBy(attacker, fast());
        }
    }

    /** The noticed threat that strikes first, or null. */
    public Threat threat() {
        return reactions.mostUrgent(hero.ticksExisted);
    }

    /** Dev self-test: guard against the next attack for sure. */
    public void surelyGuardForTest() {
        guard.sureForTest();
    }

    public boolean isBroken() {
        return broken;
    }

    public int stalemates() {
        return stalemate.count;
    }

    @Override
    public String toString() {
        return phase + (action != null ? " " + action.name : "") + " " + timer;
    }
}
