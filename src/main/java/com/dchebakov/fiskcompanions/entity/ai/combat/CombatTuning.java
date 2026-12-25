package com.dchebakov.fiskcompanions.entity.ai.combat;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

/**
 * Every number that shapes how characters fight, from {@code config/fiskcompanions-combat.cfg} on the server. Times are
 * in game ticks (20 = one second). Out-of-range values are clamped by Forge. Only settings that do something are
 * listed.
 */
public final class CombatTuning {

    /** Ticks between looks at the surroundings (incoming projectiles). */
    public static int scanInterval = 2;
    /** Ticks from seeing a threat to being able to act on it. */
    public static int reactionMin = 4, reactionMax = 10;
    /** The same for characters with super speed or slow motion. */
    public static int fastReactionMin = 2, fastReactionMax = 5;
    /** Chance (percent) that a threat goes unnoticed. */
    public static int missChance = 20, fastMissChance = 8;
    /** Ticks between two looks for something to do while nothing is worth doing. */
    public static int decisionMin = 5, decisionMax = 12;
    /** Aiming before a power or weapon fires. */
    public static int windUpMin = 2, windUpMax = 5;
    /** Drawing a bow: from raising it to letting go. */
    public static int drawMin = 14, drawMax = 22;
    /** Between the punches of a combo, and how many there can be. */
    public static int punchGapMin = 10, punchGapMax = 15, maxCombo = 3;
    /** Shots of a gun in one go. */
    public static int burstMin = 3, burstMax = 5;
    /** Pause after a combo, after a shot or gadget, and after a big move (beam, smash, shield throw, gun burst). */
    public static int comboRestMin = 16, comboRestMax = 32;
    public static int shotRestMin = 14, shotRestMax = 30;
    public static int heavyRestMin = 20, heavyRestMax = 40;
    /** Pauses of characters with super speed or slow motion, in percent of the others'. */
    public static int fastPausePercent = 75;
    /** How readily a character guards (100 = normal, 0 = never). */
    public static int guardTendency = 100;
    /** Shortest and longest time a shield stays up, and how long guarding stays unattractive afterwards. */
    public static int guardMin = 10, guardMax = 40, guardRest = 70;
    /** How readily a character steps out of the way (100 = normal, 0 = never). */
    public static int dodgeTendency = 100;
    /** How long a dodge lasts, and how long dodging stays unattractive afterwards. */
    public static int dodgeMin = 6, dodgeMax = 12, dodgeRest = 50;
    /** Pushed again within this many ticks, a character braces itself and is thrown less far (0 = never). */
    public static int braceTicks = 40;
    /** Spread of the random part of every choice, in percent. */
    public static int randomness = 15;
    /** Ticks between changes of position: side, distance, standing still. */
    public static int positionMin = 20, positionMax = 60;
    /** Distances (blocks) kept between attacks, by characters who fight up close and by those who fight from afar. */
    public static float meleeDistanceMin = 2.5F, meleeDistanceMax = 4.0F;
    public static float rangedDistanceMin = 7.0F, rangedDistanceMax = 11.0F;
    /** Someone who fights from afar and hasn't been hurt for this many ticks moves in to finish it. */
    public static int pressAfter = 80;
    /** Ticks without any damage or approach before a character tries something else. */
    public static int stalemateTicks = 80;
    /** Not 0: characters make the same random choices every time, to repeat a fight while testing. */
    public static int seed = 0;

    private CombatTuning() {}

    public static void load(File configDir) {
        Configuration cfg = new Configuration(new File(configDir, "fiskcompanions-combat.cfg"));
        String c = "reactions";
        scanInterval = cfg.getInt("scanInterval", c, scanInterval, 1, 10, "Ticks between looks for projectiles");
        reactionMin = cfg.getInt("reactionMin", c, reactionMin, 0, 40, "Fastest reaction to a threat, in ticks");
        reactionMax = cfg.getInt("reactionMax", c, reactionMax, 0, 60, "Slowest reaction to a threat, in ticks");
        fastReactionMin = cfg
            .getInt("fastReactionMin", c, fastReactionMin, 0, 40, "Fastest reaction with super speed or slow motion");
        fastReactionMax = cfg
            .getInt("fastReactionMax", c, fastReactionMax, 0, 60, "Slowest reaction with super speed or slow motion");
        missChance = cfg.getInt("missChance", c, missChance, 0, 100, "Percent of threats that go unnoticed");
        fastMissChance = cfg
            .getInt("fastMissChance", c, fastMissChance, 0, 100, "The same with super speed or slow motion");
        c = "pacing";
        decisionMin = cfg.getInt("decisionMin", c, decisionMin, 1, 60, "Ticks between decisions while waiting");
        decisionMax = cfg.getInt("decisionMax", c, decisionMax, 1, 60, "Ticks between decisions while waiting");
        windUpMin = cfg.getInt("windUpMin", c, windUpMin, 0, 40, "Ticks of aiming before a power or weapon");
        windUpMax = cfg.getInt("windUpMax", c, windUpMax, 0, 40, "Ticks of aiming before a power or weapon");
        braceTicks = cfg
            .getInt("braceTicks", c, braceTicks, 0, 200, "Hit again within this many ticks, thrown less far (0 = off)");
        drawMin = cfg.getInt("drawMin", c, drawMin, 5, 100, "Ticks to draw a bow before the shot");
        drawMax = cfg.getInt("drawMax", c, drawMax, 5, 100, "Ticks to draw a bow before the shot");
        punchGapMin = cfg.getInt("punchGapMin", c, punchGapMin, 1, 60, "Ticks between punches of a combo");
        punchGapMax = cfg.getInt("punchGapMax", c, punchGapMax, 1, 60, "Ticks between punches of a combo");
        maxCombo = cfg.getInt("maxCombo", c, maxCombo, 1, 10, "Most punches in one combo");
        burstMin = cfg.getInt("burstMin", c, burstMin, 1, 30, "Fewest gun shots in one go");
        burstMax = cfg.getInt("burstMax", c, burstMax, 1, 30, "Most gun shots in one go");
        comboRestMin = cfg.getInt("comboRestMin", c, comboRestMin, 0, 200, "Pause after a combo, in ticks");
        comboRestMax = cfg.getInt("comboRestMax", c, comboRestMax, 0, 200, "Pause after a combo, in ticks");
        shotRestMin = cfg.getInt("shotRestMin", c, shotRestMin, 0, 200, "Pause after a shot or gadget, in ticks");
        shotRestMax = cfg.getInt("shotRestMax", c, shotRestMax, 0, 200, "Pause after a shot or gadget, in ticks");
        heavyRestMin = cfg.getInt("heavyRestMin", c, heavyRestMin, 0, 200, "Pause after a beam or big move, in ticks");
        heavyRestMax = cfg.getInt("heavyRestMax", c, heavyRestMax, 0, 200, "Pause after a beam or big move, in ticks");
        fastPausePercent = cfg
            .getInt("fastPausePercent", c, fastPausePercent, 10, 100, "Pauses with super speed or slow motion");
        c = "choices";
        guardTendency = cfg.getInt("guardTendency", c, guardTendency, 0, 300, "How readily shields go up, percent");
        guardMin = cfg.getInt("guardMin", c, guardMin, 1, 200, "Shortest time a shield stays up, in ticks");
        guardMax = cfg.getInt("guardMax", c, guardMax, 1, 400, "Longest time a shield stays up, in ticks");
        guardRest = cfg.getInt("guardRest", c, guardRest, 0, 400, "Ticks until guarding is fully attractive again");
        dodgeTendency = cfg
            .getInt("dodgeTendency", c, dodgeTendency, 0, 300, "How readily characters step out of the way, percent");
        dodgeMin = cfg.getInt("dodgeMin", c, dodgeMin, 2, 40, "Shortest dodge, in ticks");
        dodgeMax = cfg.getInt("dodgeMax", c, dodgeMax, 2, 40, "Longest dodge, in ticks");
        dodgeRest = cfg.getInt("dodgeRest", c, dodgeRest, 0, 400, "Ticks until dodging is fully attractive again");
        randomness = cfg.getInt("randomness", c, randomness, 0, 50, "Random part of every choice, percent");
        stalemateTicks = cfg
            .getInt("stalemateTicks", c, stalemateTicks, 20, 1200, "Ticks without progress before trying another way");
        c = "movement";
        pressAfter = cfg
            .getInt("pressAfter", c, pressAfter, 20, 12000, "Ticks unhurt before a ranged character moves in");
        positionMin = cfg.getInt("positionMin", c, positionMin, 5, 400, "Ticks between changes of position");
        positionMax = cfg.getInt("positionMax", c, positionMax, 5, 400, "Ticks between changes of position");
        meleeDistanceMin = cfg.getFloat("meleeDistanceMin", c, meleeDistanceMin, 1.5F, 16.0F, "Blocks, up close");
        meleeDistanceMax = cfg.getFloat("meleeDistanceMax", c, meleeDistanceMax, 1.5F, 16.0F, "Blocks, up close");
        rangedDistanceMin = cfg.getFloat("rangedDistanceMin", c, rangedDistanceMin, 1.5F, 16.0F, "Blocks, from afar");
        rangedDistanceMax = cfg.getFloat("rangedDistanceMax", c, rangedDistanceMax, 1.5F, 16.0F, "Blocks, from afar");
        seed = cfg.getInt("seed", "testing", seed, 0, Integer.MAX_VALUE, "Not 0: repeat the same random choices");
        if (cfg.hasChanged()) {
            cfg.save();
        }
    }
}
