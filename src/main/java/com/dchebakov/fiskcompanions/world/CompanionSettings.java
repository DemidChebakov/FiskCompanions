package com.dchebakov.fiskcompanions.world;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;

/**
 * Per-world rules, saved with the world: friendly fire, how far characters spot enemies and how much health they have.
 * Changed from the spawner's Settings tab (singleplayer host or
 * ops) and synced to every client so the GUI can show them.
 */
public class CompanionSettings extends WorldSavedData {

    private static final String NAME = "fiskcompanions";

    /** When a player hits a character, the character fights back (heroes normally never target players). */
    public boolean fightBackPlayers;
    /** Characters on the same side are hurt by, and retaliate against, each other's (accidental) hits. */
    public boolean allyFriendlyFire;

    public static final int MIN_RANGE = 8, MAX_RANGE = 96, DEFAULT_RANGE = 32, RANGE_STEP = 4;
    public static final int MIN_HEALTH = 10, MAX_HEALTH = 400, DEFAULT_HEALTH = 40, HEALTH_STEP = 10;

    /** How far (blocks) heroes / villains notice and pick targets. Vanilla calls this the follow range. */
    public int heroRange = DEFAULT_RANGE, villainRange = DEFAULT_RANGE;
    /** Max health (half-hearts) of heroes / villains. */
    public int heroHealth = DEFAULT_HEALTH, villainHealth = DEFAULT_HEALTH;
    /** Chance (percent) to drop the suit on death that newly spawned characters get; 0 = never. */
    public int suitDropChance;
    /** Bumped on every change, so characters know to re-apply range and health (not saved). */
    public int revision;

    public CompanionSettings() {
        this(NAME);
    }

    public CompanionSettings(String name) {
        super(name);
    }

    public static CompanionSettings get(World world) {
        CompanionSettings data = (CompanionSettings) world.mapStorage.loadData(CompanionSettings.class, NAME);
        if (data == null) {
            data = new CompanionSettings();
            world.mapStorage.setData(NAME, data);
        }
        return data;
    }

    public void set(boolean fightBackPlayers, boolean allyFriendlyFire) {
        this.fightBackPlayers = fightBackPlayers;
        this.allyFriendlyFire = allyFriendlyFire;
        ++revision;
        markDirty();
    }

    public void setLimits(int heroRange, int villainRange, int heroHealth, int villainHealth) {
        this.heroRange = clampRange(heroRange);
        this.villainRange = clampRange(villainRange);
        this.heroHealth = clampHealth(heroHealth);
        this.villainHealth = clampHealth(villainHealth);
        ++revision;
        markDirty();
    }

    public void setSuitDropChance(int percent) {
        suitDropChance = clampPercent(percent);
        markDirty();
    }

    public int range(boolean hero) {
        return hero ? heroRange : villainRange;
    }

    public int health(boolean hero) {
        return hero ? heroHealth : villainHealth;
    }

    public static int clampRange(int v) {
        return Math.max(MIN_RANGE, Math.min(MAX_RANGE, v));
    }

    public static int clampHealth(int v) {
        return Math.max(MIN_HEALTH, Math.min(MAX_HEALTH, v));
    }

    public static int clampPercent(int v) {
        return Math.max(0, Math.min(100, v));
    }

    @Override
    public void readFromNBT(NBTTagCompound nbt) {
        fightBackPlayers = nbt.getBoolean("FightBackPlayers");
        allyFriendlyFire = nbt.getBoolean("AllyFriendlyFire");
        // Worlds saved before these settings existed keep the old fixed values.
        heroRange = nbt.hasKey("HeroRange") ? clampRange(nbt.getInteger("HeroRange")) : DEFAULT_RANGE;
        villainRange = nbt.hasKey("VillainRange") ? clampRange(nbt.getInteger("VillainRange")) : DEFAULT_RANGE;
        heroHealth = nbt.hasKey("HeroHealth") ? clampHealth(nbt.getInteger("HeroHealth")) : DEFAULT_HEALTH;
        villainHealth = nbt.hasKey("VillainHealth") ? clampHealth(nbt.getInteger("VillainHealth")) : DEFAULT_HEALTH;
        suitDropChance = clampPercent(nbt.getInteger("SuitDropChance")); // older worlds: 0, no drops
        ++revision;
    }

    @Override
    public void writeToNBT(NBTTagCompound nbt) {
        nbt.setBoolean("FightBackPlayers", fightBackPlayers);
        nbt.setBoolean("AllyFriendlyFire", allyFriendlyFire);
        nbt.setInteger("HeroRange", heroRange);
        nbt.setInteger("VillainRange", villainRange);
        nbt.setInteger("HeroHealth", heroHealth);
        nbt.setInteger("VillainHealth", villainHealth);
        nbt.setInteger("SuitDropChance", suitDropChance);
    }
}
