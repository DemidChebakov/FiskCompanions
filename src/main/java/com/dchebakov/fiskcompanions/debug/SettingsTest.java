package com.dchebakov.fiskcompanions.debug;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.WorldServer;

import com.dchebakov.fiskcompanions.CommonProxy;
import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.Alignment;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.dchebakov.fiskcompanions.network.PacketSettingsSync;
import com.dchebakov.fiskcompanions.world.CompanionSettings;
import com.fiskmods.heroes.common.hero.HeroIteration;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Dev-only check of the Settings tab's detection range and max health ({@code -PfcSelftest -PfcSettingsTest}). A hero
 * and a villain stand 40 blocks apart: with the default range (32) neither notices the other. The client then changes
 * the values through the real spawner menu (hero range 48, villain range 16, hero health 100, villain health 20): the
 * hero must now target the villain, the villain still not the hero, and health must follow (a hero at half health
 * stays at half). Writes {@code fiskcompanions-settingstest.txt} and closes the client.
 */
public final class SettingsTest {

    public static final boolean ENABLED = Boolean.getBoolean("fiskcompanions.settingstest");
    private static final double GAP = 40.0D;
    private static final int WATCH = 80;

    /** Set by the server when the client should change the settings through the menu; read on the client thread. */
    private static volatile boolean guiRequest;
    /** Set by the server when the client should spawn with its own health; read on the client thread. */
    private static volatile boolean spawnRequest;
    /** Random button tooltips the client saw for hero and villain, set on the client thread. */
    public static volatile String randomLabels;
    public static final int SPAWN_HEALTH = 150;
    public static final String SPAWN_HERO = "fiskheroes:captain_cold";

    private final MinecraftServer server;
    private final WorldServer world;
    private final List<String> report = new ArrayList<>();
    private EntityPlayerMP player;
    private EntityFiskHero hero, villain;
    private int waitTicks, ticks, phase;
    private double cx, cy, cz;
    private boolean heroSawBefore, villainSawBefore, heroSawAfter, villainSawAfter;

    private SettingsTest(MinecraftServer server) {
        this.server = server;
        this.world = server.worldServerForDimension(0);
    }

    public static void start(MinecraftServer server) {
        FMLCommonHandler.instance()
            .bus()
            .register(new SettingsTest(server));
    }

    public static boolean takeSpawnRequest() {
        boolean b = spawnRequest;
        spawnRequest = false;
        return b;
    }

    public static boolean takeGuiRequest() {
        boolean b = guiRequest;
        guiRequest = false;
        return b;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || phase > 4) {
            return;
        }
        if (player == null) {
            if (world.playerEntities.isEmpty() || ++waitTicks < 100) {
                return;
            }
            setUp((EntityPlayerMP) world.playerEntities.get(0));
            return;
        }
        ++ticks;
        clearHostiles();
        pin(hero, cx - GAP / 2.0D);
        pin(villain, cx + GAP / 2.0D);
        CompanionSettings s = CompanionSettings.get(world);
        switch (phase) {
            case 0: // defaults: nobody in range
                heroSawBefore |= hero.getAttackTarget() == villain;
                villainSawBefore |= villain.getAttackTarget() == hero;
                if (ticks >= WATCH) {
                    result(
                        "default range 32: nobody notices at 40 blocks",
                        !heroSawBefore && !villainSawBefore,
                        String.format("hero saw=%s villain saw=%s", heroSawBefore, villainSawBefore));
                    hero.setHealth(hero.getMaxHealth() / 2.0F);
                    // Right-clicking the tool sends this; without it the client may not change the settings.
                    CommonProxy.network.sendTo(PacketSettingsSync.of(player), player);
                    guiRequest = true;
                    phase = 1;
                    ticks = 0;
                }
                break;
            case 1: // wait for the menu's packet to arrive
                if (s.heroRange == 48 && s.villainRange == 16 && s.heroHealth == 100 && s.villainHealth == 20) {
                    result("menu changed the world settings", true, describe(s));
                    phase = 2;
                    ticks = 0;
                } else if (ticks > 200) {
                    result("menu changed the world settings", false, describe(s));
                    finish();
                }
                break;
            case 2:
                heroSawAfter |= hero.getAttackTarget() == villain;
                villainSawAfter |= villain.getAttackTarget() == hero;
                if (ticks >= WATCH) {
                    result(
                        "hero range 48 / villain range 16 at 40 blocks",
                        heroSawAfter && !villainSawAfter,
                        String.format("hero saw=%s villain saw=%s", heroSawAfter, villainSawAfter));
                    double heroFollow = hero.getEntityAttribute(SharedMonsterAttributes.followRange)
                        .getBaseValue();
                    double villainFollow = villain.getEntityAttribute(SharedMonsterAttributes.followRange)
                        .getBaseValue();
                    result(
                        "follow range attribute",
                        heroFollow == 48.0D && villainFollow == 16.0D,
                        String.format("hero=%.0f villain=%.0f", heroFollow, villainFollow));
                    result(
                        "max health, current health keeps its share",
                        hero.getMaxHealth() == 100.0F && Math.abs(hero.getHealth() - 50.0F) < 0.5F
                            && villain.getMaxHealth() == 20.0F
                            && Math.abs(villain.getHealth() - 20.0F) < 0.5F,
                        String.format(
                            "hero %.1f/%.0f (was 20/40), villain %.1f/%.0f (was 40/40)",
                            hero.getHealth(),
                            hero.getMaxHealth(),
                            villain.getHealth(),
                            villain.getMaxHealth()));
                    checkNewSpawnAndSave(s);
                    player.inventory.setInventorySlotContents(
                        player.inventory.currentItem,
                        new ItemStack(CommonProxy.configurator));
                    spawnRequest = true;
                    phase = 3;
                    ticks = 0;
                }
                break;
            case 3: // the client spawns Captain Cold as a villain with 150 HP from the Spawn tab
                EntityFiskHero spawned = findSpawned();
                if (spawned != null && spawned.ticksExisted > 2) {
                    checkSpawned(spawned, s);
                    finish();
                } else if (ticks > 300) {
                    result("spawn with own health", false, "no new character arrived");
                    finish();
                }
                break;
            default:
                break;
        }
    }

    private void setUp(EntityPlayerMP p) {
        player = p;
        ChunkCoordinates spawn = world.getSpawnPoint();
        cx = spawn.posX + 0.5D;
        cz = spawn.posZ + 0.5D;
        cy = world.getTopSolidOrLiquidBlock(spawn.posX, spawn.posZ);
        world.getGameRules()
            .setOrCreateGameRule("doMobSpawning", "false");
        CompanionSettings.get(world)
            .setLimits(
                CompanionSettings.DEFAULT_RANGE,
                CompanionSettings.DEFAULT_RANGE,
                CompanionSettings.DEFAULT_HEALTH,
                CompanionSettings.DEFAULT_HEALTH);
        HeroIteration h = FiskBridge.lookup("fiskheroes:captain_america");
        HeroIteration v = FiskBridge.lookup("fiskheroes:captain_cold");
        if (h == null) h = FiskBridge.allIterations()
            .get(0);
        if (v == null) v = h;
        hero = spawn(h, Alignment.HERO, cx - GAP / 2.0D);
        villain = spawn(v, Alignment.VILLAIN, cx + GAP / 2.0D);
        player.playerNetServerHandler.setPlayerLocation(cx, cy + 30.0D, cz - 20.0D, 0.0F, 40.0F);
        player.capabilities.isFlying = true;
        player.sendPlayerAbilities();
    }

    private EntityFiskHero spawn(HeroIteration iter, Alignment side, double x) {
        EntityFiskHero e = new EntityFiskHero(world);
        e.setLocationAndAngles(x, cy, cz, 0.0F, 0.0F);
        e.setAlignment(side);
        e.setHero(iter);
        world.spawnEntityInWorld(e);
        return e;
    }

    /** Both stay on their spot: only noticing counts, not walking into range. */
    private void pin(EntityFiskHero e, double x) {
        e.getNavigator()
            .clearPathEntity();
        if (Math.abs(e.posX - x) > 0.5D || Math.abs(e.posZ - cz) > 0.5D) {
            e.setPositionAndUpdate(x, cy, cz);
        }
        e.motionX = e.motionZ = 0.0D;
    }

    /** A newly spawned character gets the settings on its first tick, and the values survive a save. */
    private void checkNewSpawnAndSave(CompanionSettings s) {
        EntityFiskHero fresh = spawn(FiskBridge.lookup(hero.getHeroKey()), Alignment.HERO, cx);
        fresh.onUpdate();
        boolean spawnOk = fresh.getMaxHealth() == 100.0F && fresh.getHealth() == 100.0F;
        fresh.setDead();
        NBTTagCompound nbt = new NBTTagCompound();
        s.writeToNBT(nbt);
        CompanionSettings copy = new CompanionSettings();
        copy.readFromNBT(nbt);
        boolean saveOk = copy.heroRange == 48 && copy.villainRange == 16
            && copy.heroHealth == 100
            && copy.villainHealth == 20;
        CompanionSettings old = new CompanionSettings();
        old.readFromNBT(new NBTTagCompound()); // a world saved before these settings existed
        boolean oldOk = old.heroRange == 32 && old.heroHealth == 40;
        result(
            "new spawn, save/load, old worlds",
            spawnOk && saveOk && oldOk,
            String.format(
                "new spawn %.0f/%.0f, saved=%s, old world defaults=%s",
                fresh.getHealth(),
                fresh.getMaxHealth(),
                saveOk,
                oldOk));
    }

    private EntityFiskHero findSpawned() {
        for (Object o : world.loadedEntityList) {
            if (o instanceof EntityFiskHero && o != hero && o != villain && !((EntityFiskHero) o).isDead) {
                return (EntityFiskHero) o;
            }
        }
        return null;
    }

    /** Custom health from the Spawn tab beats the world setting, survives a world change and a save. */
    private void checkSpawned(EntityFiskHero e, CompanionSettings s) {
        boolean spawned = e.getMaxHealth() == SPAWN_HEALTH && e.getHealth() == SPAWN_HEALTH
            && e.getAlignment() == Alignment.VILLAIN
            && e.getHeroKey()
                .equals(SPAWN_HERO);
        s.setLimits(s.heroRange, s.villainRange, s.heroHealth, 60);
        e.onUpdate();
        boolean keeps = e.getMaxHealth() == SPAWN_HEALTH;
        NBTTagCompound nbt = new NBTTagCompound();
        e.writeEntityToNBT(nbt);
        EntityFiskHero loaded = new EntityFiskHero(world);
        loaded.readEntityFromNBT(nbt);
        boolean saved = loaded.getCustomHealth() == SPAWN_HEALTH;
        e.setDead();
        result(
            "spawn with own health: custom health",
            spawned && keeps && saved,
            String.format(
                "%s %s %.0f/%.0f, after world villain hp 60: %.0f, saved=%s",
                e.getHeroKey(),
                e.getAlignment(),
                e.getHealth(),
                e.getMaxHealth(),
                e.getMaxHealth(),
                saved));
        String labels = randomLabels;
        result("random button follows the side", "Random hero|Random villain".equals(labels), String.valueOf(labels));
    }

    private static String describe(CompanionSettings s) {
        return String.format(
            "hero range %d, villain range %d, hero hp %d, villain hp %d",
            s.heroRange,
            s.villainRange,
            s.heroHealth,
            s.villainHealth);
    }

    private void clearHostiles() {
        for (Object o : new ArrayList<>(world.loadedEntityList)) {
            if (o instanceof IMob) {
                ((Entity) o).setDead();
            }
        }
    }

    private void result(String name, boolean pass, String details) {
        String line = String.format("settings test [%s]: %s (%s)", name, pass ? "PASS" : "FAIL", details);
        FiskCompanions.LOG.info("[settingstest] {}", line);
        report.add(line);
    }

    private void finish() {
        phase = 4;
        hero.setDead();
        villain.setDead();
        CompanionSettings.get(world)
            .setLimits(
                CompanionSettings.DEFAULT_RANGE,
                CompanionSettings.DEFAULT_RANGE,
                CompanionSettings.DEFAULT_HEALTH,
                CompanionSettings.DEFAULT_HEALTH);
        try {
            Files.write(
                new File(server.getFile("."), "fiskcompanions-settingstest.txt").toPath(),
                report,
                StandardCharsets.UTF_8);
        } catch (IOException e) {
            FiskCompanions.LOG.error("[settingstest] could not write report", e);
        }
        FMLCommonHandler.instance()
            .bus()
            .unregister(this);
        TestQueue.done();
    }
}
