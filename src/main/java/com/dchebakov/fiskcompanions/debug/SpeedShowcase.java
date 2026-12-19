package com.dchebakov.fiskcompanions.debug;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.WorldServer;

import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.Alignment;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.fiskmods.heroes.common.hero.HeroIteration;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Dev-only filmable scene ({@code -PfcSelftest -PfcSpeedShow}): two takes of a speedster race against Captain America
 * (side camera, then from behind the start line) and a speedster fight (heroes vs villains) from three fixed camera
 * angles. Logs wall-clock scene starts ({@code [speedshow]}) so a screen recording can be cut, writes race results to
 * {@code fiskcompanions-speedshow.txt}, then closes the client.
 */
public final class SpeedShowcase {

    public static final boolean ENABLED = Boolean.getBoolean("fiskcompanions.speedshow");

    private static final String[] RACERS = { "fiskheroes:the_flash", "fiskheroes:reverse_flash", "fiskheroes:zoom",
        "fiskheroes:godspeed", "secretheroes:impulse", "fiskheroes:captain_america" };
    private static final String[] FIGHT_HEROES = { "fiskheroes:the_flash", "secretheroes:impulse",
        "fiskheroes:godspeed" };
    private static final String[] FIGHT_VILLAINS = { "fiskheroes:reverse_flash", "fiskheroes:zoom" };
    private static final double TRACK = 14.0D; // start at cz + TRACK, finish at cz - TRACK (28 blocks: targeting
                                               // reaches 32)
    private static final int HOLD = 40; // racers pinned at the line before the start
    private static final int RACE_MAX = 220;
    private static final int FIGHT_ANGLE_TICKS = 140;

    private final MinecraftServer server;
    private final WorldServer world;
    private final List<HeroIteration> all;
    private final List<String> report = new ArrayList<>();
    private final List<EntityFiskHero> mobs = new ArrayList<>();
    private final Map<EntityFiskHero, Integer> arrivals = new HashMap<>();
    private EntityFiskHero dummy;
    private EntityPlayerMP player;
    private int waitTicks;
    private int scene = -1; // 0 race side, 1 race behind, 2 fight, 3 done
    private int ticks;
    private double cx, cy, cz;

    private SpeedShowcase(MinecraftServer server) {
        this.server = server;
        this.world = server.worldServerForDimension(0);
        this.all = FiskBridge.allIterations();
    }

    public static void start(MinecraftServer server) {
        FMLCommonHandler.instance()
            .bus()
            .register(new SpeedShowcase(server));
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || scene >= 3) {
            return;
        }
        if (player == null) {
            if (world.playerEntities.isEmpty() || ++waitTicks < 100) {
                return;
            }
            setUp((EntityPlayerMP) world.playerEntities.get(0));
            nextScene();
            return;
        }
        ++ticks;
        if (scene <= 1) {
            tickRace();
        } else {
            tickFight();
        }
    }

    private void setUp(EntityPlayerMP p) {
        player = p;
        ChunkCoordinates spawn = world.getSpawnPoint();
        cx = spawn.posX + 0.5D;
        cz = spawn.posZ + 0.5D;
        cy = world.getTopSolidOrLiquidBlock(spawn.posX, spawn.posZ);
        world.setWorldTime(6000L);
        world.getGameRules()
            .setOrCreateGameRule("doDaylightCycle", "false");
        world.getGameRules()
            .setOrCreateGameRule("doMobSpawning", "false");
    }

    private void nextScene() {
        clear();
        ++scene;
        ticks = 0;
        String[] names = { "race-side", "race-behind", "fight", "done" };
        FiskCompanions.LOG.info("[speedshow] scene={} wallclock={}", names[scene], System.currentTimeMillis());
        report.add(String.format("scene %s at %d", names[scene], System.currentTimeMillis()));
        if (scene <= 1) {
            startRace();
        } else if (scene == 2) {
            startFight();
        } else {
            finish();
        }
    }

    private HeroIteration find(String prefix) {
        for (HeroIteration iter : all) {
            if (FiskBridge.keyOf(iter)
                .startsWith(prefix)) {
                return iter;
            }
        }
        return null;
    }

    private EntityFiskHero spawn(HeroIteration iter, Alignment side, double x, double z, float yaw) {
        EntityFiskHero mob = new EntityFiskHero(world);
        mob.setLocationAndAngles(x, cy, z, yaw, 0.0F);
        mob.setAlignment(side);
        mob.setHero(iter);
        world.spawnEntityInWorld(mob);
        return mob;
    }

    // ---- race ---------------------------------------------------------------------------------------------------

    private void startRace() {
        HeroIteration target = find("fiskheroes:captain_cold");
        dummy = spawn(target != null ? target : all.get(0), Alignment.VILLAIN, cx, cz - TRACK, 180.0F);
        dummy.setSitting(true);
        int lane = 0;
        for (String key : RACERS) {
            HeroIteration iter = find(key);
            if (iter == null) {
                report.add("race: missing " + key);
                continue;
            }
            mobs.add(spawn(iter, Alignment.HERO, laneX(lane++), cz + TRACK, 180.0F));
        }
        arrivals.clear();
    }

    private double laneX(int lane) {
        return cx - 5.0D + lane * 2.0D;
    }

    private void tickRace() {
        if (scene == 0) {
            camera(cx + 20.0D, cy + 6.0D, cz, 90.0F, 12.0F); // side-on, whole track in view
        } else {
            camera(cx, cy + 5.0D, cz + TRACK + 9.0D, 180.0F, 14.0F); // behind the start line
        }
        dummy.setPositionAndRotation(cx, cy, cz - TRACK, 180.0F, 0.0F);
        dummy.motionX = dummy.motionY = dummy.motionZ = 0.0D;
        dummy.setHealth(dummy.getMaxHealth());
        dummy.setAttackTarget(null);
        if (ticks <= HOLD) {
            for (int i = 0; i < mobs.size(); ++i) {
                EntityFiskHero mob = mobs.get(i);
                mob.setAttackTarget(null);
                mob.motionX = mob.motionY = mob.motionZ = 0.0D;
                mob.setPositionAndRotation(laneX(i), cy, cz + TRACK, 180.0F, 0.0F);
                mob.rotationYawHead = mob.renderYawOffset = 180.0F;
            }
            if (ticks == HOLD) {
                FiskCompanions.LOG.info("[speedshow] go wallclock={}", System.currentTimeMillis());
            }
            return;
        }
        for (EntityFiskHero mob : mobs) {
            if (!arrivals.containsKey(mob) && mob.getDistanceToEntity(dummy) <= 3.5D) {
                arrivals.put(mob, ticks - HOLD);
            }
        }
        boolean done = arrivals.size() == mobs.size();
        if (ticks >= HOLD + RACE_MAX || (done && ticks >= HOLD + 60)) {
            for (EntityFiskHero mob : mobs) {
                String line = String.format(
                    "race %d: %s %s",
                    scene + 1,
                    mob.getHeroKey(),
                    arrivals.containsKey(mob) ? arrivals.get(mob) + " ticks" : "did not arrive");
                FiskCompanions.LOG.info("[speedshow] {}", line);
                report.add(line);
            }
            nextScene();
        }
    }

    // ---- fight --------------------------------------------------------------------------------------------------

    private void startFight() {
        int i = 0;
        for (String key : FIGHT_HEROES) {
            HeroIteration iter = find(key);
            if (iter != null) mobs.add(spawn(iter, Alignment.HERO, cx - 4.0D + i++ * 4.0D, cz + 8.0D, 180.0F));
        }
        i = 0;
        for (String key : FIGHT_VILLAINS) {
            HeroIteration iter = find(key);
            if (iter != null) mobs.add(spawn(iter, Alignment.VILLAIN, cx - 2.0D + i++ * 4.0D, cz - 8.0D, 0.0F));
        }
    }

    private void tickFight() {
        int angle = ticks / FIGHT_ANGLE_TICKS;
        if (angle == 0) {
            camera(cx + 18.0D, cy + 6.0D, cz, 90.0F, 15.0F);
        } else if (angle == 1) {
            camera(cx - 13.0D, cy + 9.0D, cz + 13.0D, 225.0F, 25.0F);
        } else if (angle == 2) {
            camera(cx, cy + 16.0D, cz - 16.0D, 0.0F, 42.0F);
        } else {
            for (EntityFiskHero mob : mobs) {
                report.add(String.format("fight: %s alive=%s hp=%.0f", mob.getHeroKey(), !mob.isDead, mob.getHealth()));
            }
            nextScene();
            return;
        }
        // keep the fight in frame: anyone who drifts too far is pulled back to the arena
        for (EntityFiskHero mob : mobs) {
            if (mob.getDistance(cx, cy, cz) > 22.0D) {
                mob.setPositionAndUpdate(
                    cx + (world.rand.nextDouble() - 0.5D) * 8.0D,
                    cy,
                    cz + (world.rand.nextDouble() - 0.5D) * 8.0D);
            }
            if (mob.getHealth() < mob.getMaxHealth() * 0.3F) {
                mob.setHealth(mob.getMaxHealth()); // nobody dies on camera before the last angle
            }
        }
    }

    // ---- helpers ------------------------------------------------------------------------------------------------

    private void camera(double x, double y, double z, float yaw, float pitch) {
        player.playerNetServerHandler.setPlayerLocation(x, y, z, yaw, pitch);
        player.capabilities.isFlying = true;
    }

    private void clear() {
        for (EntityFiskHero mob : mobs) {
            mob.setDead();
        }
        mobs.clear();
        if (dummy != null) {
            dummy.setDead();
            dummy = null;
        }
    }

    private void finish() {
        clear();
        try {
            Files.write(
                new File(server.getFile("."), "fiskcompanions-speedshow.txt").toPath(),
                report,
                StandardCharsets.UTF_8);
        } catch (IOException e) {
            FiskCompanions.LOG.error("[speedshow] could not write report", e);
        }
        FMLCommonHandler.instance()
            .bus()
            .unregister(this);
        FMLCommonHandler.instance()
            .exitJava(0, false);
    }
}
