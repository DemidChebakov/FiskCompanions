package com.dchebakov.fiskcompanions.debug;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.Entity;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.WorldServer;

import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.Alignment;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.fiskmods.heroes.common.data.var.Vars;
import com.fiskmods.heroes.common.hero.HeroIteration;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Dev-only air combat and flight speed checks ({@code -PfcSelftest -PfcAirTest}, optional
 * {@code -PfcAirOnly=<scene,...>}):
 * <ol>
 * <li>air-duel: two fliers (hero vs villain) start on the ground 20 blocks apart. The fight must stay near the ground,
 * not drift up into the sky, and get close enough for melee now and then.</li>
 * <li>air-vs-ground: a flier against a walking villain: it must come down and fight, not hover overhead.</li>
 * <li>follow-speed: the owner flies a straight line fast (3 blocks a tick); a fast suit (Mark 40 "Shotgun" if
 * installed) must keep up the way a player in that suit could.</li>
 * </ol>
 * Writes {@code fiskcompanions-airtest.txt} and closes the client.
 */
public final class AirTests {

    public static final boolean ENABLED = Boolean.getBoolean("fiskcompanions.airtest");
    private static final String[] SCENES = { "air-duel", "air-high", "air-void", "air-vs-ground", "follow-speed",
        "air-long" };
    private static final int FIGHT_TICKS = 600;
    /** Five minutes; only when asked for by name. */
    private static final int LONG_TICKS = 6000;
    private static final int VS_GROUND = 3, FOLLOW = 4, LONG = 5;
    private static final int FOLLOW_TICKS = 300;
    private static final double OWNER_SPEED = 6.0D;

    private final MinecraftServer server;
    private final WorldServer world;
    private final List<String> report = new ArrayList<>();
    private EntityPlayerMP player;
    private int waitTicks, scene = -1, ticks;
    private double cx, cy, cz;
    private EntityFiskHero a, b;
    // measurements
    private double maxHeight, sumHeight, sumDist, maxLag, sumLag, maxSpeed;
    private static final int HOLE = 28;
    private final double[] thirdSum = new double[3];
    private final int[] thirdCount = new int[3];
    private double minHeight;
    private int highTicks, closeTicks, samples, lagSamples;
    private float dealtA, dealtB;
    private int maxSpeedLevel;

    private AirTests(MinecraftServer server) {
        this.server = server;
        this.world = server.worldServerForDimension(0);
    }

    public static void start(MinecraftServer server) {
        FMLCommonHandler.instance()
            .bus()
            .register(new AirTests(server));
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || scene >= SCENES.length) {
            return;
        }
        if (player == null) {
            if (world.playerEntities.isEmpty() || ++waitTicks < 100) {
                return;
            }
            player = (EntityPlayerMP) world.playerEntities.get(0);
            ChunkCoordinates spawn = world.getSpawnPoint();
            cx = spawn.posX + 0.5D;
            cz = spawn.posZ + 0.5D;
            cy = world.getTopSolidOrLiquidBlock(spawn.posX, spawn.posZ);
            world.setWorldTime(6000L);
            world.getGameRules()
                .setOrCreateGameRule("doDaylightCycle", "false");
            world.getGameRules()
                .setOrCreateGameRule("doMobSpawning", "false");
            next();
            return;
        }
        ++ticks;
        clearHostiles();
        try {
            if (scene != FOLLOW) {
                tickFight();
            } else {
                tickFollow();
            }
        } catch (RuntimeException e) {
            FiskCompanions.LOG.error("[airtest] crashed", e);
            report.add(SCENES[scene] + ": FAIL (" + e + ")");
            next();
        }
    }

    private void next() {
        if (a != null) a.setDead();
        if (b != null) b.setDead();
        a = b = null;
        ++scene;
        String only = System.getProperty("fiskcompanions.airtest.only");
        while (scene < SCENES.length && (only != null ? !only.contains(SCENES[scene]) : scene == LONG)) {
            ++scene;
        }
        ticks = 0;
        maxHeight = sumHeight = sumDist = maxLag = sumLag = maxSpeed = 0.0D;
        highTicks = closeTicks = samples = lagSamples = maxSpeedLevel = 0;
        dealtA = dealtB = 0.0F;
        minHeight = 0.0D;
        Arrays.fill(thirdSum, 0.0D);
        Arrays.fill(thirdCount, 0);
        if (scene == VS_GROUND) hole(false);
        if (scene >= SCENES.length) {
            finish();
            return;
        }
        FiskCompanions.LOG.info("[airtest] scene {}", SCENES[scene]);
        switch (scene) {
            case 2:
                hole(true);
                // fall through
            case 0:
            case 1:
            case LONG:
                a = spawn(
                    pick("fiskheroes:iron_man_mk50", "fiskheroes:iron_man", "fiskheroes:superman"),
                    Alignment.HERO,
                    cx - 10.0D,
                    false);
                b = spawn(
                    pick("fiskheroes:war_machine", "fiskheroes:iron_man_mk85", "fiskheroes:iron_man"),
                    Alignment.VILLAIN,
                    cx + 10.0D,
                    false);
                if (scene == 1) {
                    a.setPosition(a.posX, cy + 60.0D, a.posZ);
                    b.setPosition(b.posX, cy + 60.0D, b.posZ);
                }
                camera(cx, cy + 8.0D + (scene == 1 ? 60.0D : 0.0D), cz - 26.0D, 0.0F, 8.0F);
                break;
            case VS_GROUND:
                a = spawn(
                    pick("fiskheroes:iron_man_mk50", "fiskheroes:iron_man", "fiskheroes:superman"),
                    Alignment.HERO,
                    cx - 10.0D,
                    false);
                b = spawn(
                    pick("fiskheroes:captain_cold", "fiskheroes:deathstroke"),
                    Alignment.VILLAIN,
                    cx + 10.0D,
                    false);
                camera(cx, cy + 8.0D, cz - 26.0D, 0.0F, 8.0F);
                break;
            default:
                a = spawn(
                    pick("sind:mark40", "fiskheroes:iron_man_mk85", "fiskheroes:iron_man"),
                    Alignment.HERO,
                    cx,
                    true);
                camera(cx, cy + 6.0D, cz + 4.0D, 0.0F, 0.0F);
                break;
        }
        report.add(SCENES[scene] + ": " + a.getHeroKey() + (b != null ? " vs " + b.getHeroKey() : ""));
    }

    /** First installed suit of these; fliers must be able to fly. */
    private HeroIteration pick(String... keys) {
        boolean walker = keys[0].contains("captain_cold");
        for (String key : keys) {
            HeroIteration iter = FiskBridge.lookup(key);
            if (iter != null && (walker || FiskBridge.canFly(iter))) {
                return iter;
            }
        }
        for (HeroIteration iter : FiskBridge.allIterations()) {
            if (FiskBridge.canFly(iter) != walker) {
                return iter;
            }
        }
        return FiskBridge.allIterations()
            .get(0);
    }

    private EntityFiskHero spawn(HeroIteration iter, Alignment side, double x, boolean owned) {
        EntityFiskHero e = new EntityFiskHero(world);
        e.setLocationAndAngles(x, cy, cz, 0.0F, 0.0F);
        e.setAlignment(side);
        e.setHero(iter);
        if (owned) {
            e.setOwnerId(player.getUniqueID());
        }
        world.spawnEntityInWorld(e);
        return e;
    }

    // ---- fights -------------------------------------------------------------------------------------------------

    private float lastHpA, lastHpB;

    private void tickFight() {
        if (ticks == 1) {
            a.setAttackTarget(b);
            b.setAttackTarget(a);
            lastHpA = a.getHealth();
            lastHpB = b.getHealth();
        }
        // damage dealt, then keep both alive so the fight lasts
        dealtB += Math.max(0.0F, lastHpA - a.getHealth());
        dealtA += Math.max(0.0F, lastHpB - b.getHealth());
        for (EntityFiskHero e : new EntityFiskHero[] { a, b }) {
            if (e.getHealth() < e.getMaxHealth() * 0.4F) e.setHealth(e.getMaxHealth());
            if (e.getAttackTarget() == null) e.setAttackTarget(e == a ? b : a);
        }
        lastHpA = a.getHealth();
        lastHpB = b.getHealth();
        double ha = a.posY - cy, hb = b.posY - cy;
        maxHeight = Math.max(maxHeight, Math.max(ha, hb));
        sumHeight += (ha + hb) / 2.0D;
        double d = a.getDistanceToEntity(b);
        sumDist += d;
        ++samples;
        if (ha > 16.0D && (scene == VS_GROUND || hb > 16.0D)) ++highTicks;
        int third = Math.min(2, ticks * 3 / fightTicks());
        thirdSum[third] += (ha + hb) / 2.0D;
        ++thirdCount[third];
        minHeight = Math.min(minHeight, Math.min(ha, hb));
        if (d < 4.0D) ++closeTicks;
        if (ticks % 20 == 0) {
            FiskCompanions.LOG.info(
                "[airtest] {} t={} levels={}/{} A h={} fly={} B h={} fly={} dist={} usesA={} usesB={}",
                SCENES[scene],
                ticks,
                fmt(a.getCombat().airMover.height() - cy),
                fmt(b.getCombat().airMover.height() - cy),
                fmt(ha),
                a.getFlight()
                    .isFlying(),
                fmt(hb),
                b.getFlight()
                    .isFlying(),
                fmt(d),
                a.getPowers()
                    .getUsage(),
                b.getPowers()
                    .getUsage());
        }
        if (ticks == 200 || ticks == 400) {
            Gallery.requestShot(String.format("fc-air-%s-%d", SCENES[scene], ticks));
        }
        if (ticks >= fightTicks()) {
            double avgH = sumHeight / samples, avgD = sumDist / samples;
            int melee = melee(a) + melee(b);
            boolean pass;
            double climb = thirdSum[2] / Math.max(1, thirdCount[2]) - thirdSum[1] / Math.max(1, thirdCount[1]);
            if (scene == 1) {
                // They may come down, but must not climb.
                pass = maxHeight < 72.0D && climb < 4.0D && closeTicks >= 30;
            } else if (scene != VS_GROUND) {
                // A blast may throw one of them up for a second or two; what counts is that they come back.
                pass = maxHeight < 28.0D && avgH < 10.0D
                    && climb < 4.0D
                    && closeTicks >= fightTicks() / 20
                    && (scene != 2 || minHeight > -20.0D);
            } else {
                pass = avgH < 5.0D && closeTicks >= 60 && melee(a) > 0;
            }
            result(
                pass,
                String.format(
                    "climb %.1f, lowest %.1f, max height %.1f, avg height %.1f, both above 16 for %d ticks, avg distance %.1f, within 4 blocks %d ticks, melee %d, damage dealt A %.0f B %.0f, A %s, B %s",
                    climb,
                    minHeight,
                    maxHeight,
                    avgH,
                    highTicks,
                    avgD,
                    closeTicks,
                    melee,
                    dealtA,
                    dealtB,
                    a.getPowers()
                        .getUsage(),
                    b.getPowers()
                        .getUsage()));
        }
    }

    private int fightTicks() {
        return scene == LONG ? LONG_TICKS : FIGHT_TICKS;
    }

    /** Opens the ground under the fight down to the void, or closes it again. */
    private void hole(boolean open) {
        int x0 = (int) Math.floor(cx), z0 = (int) Math.floor(cz), top = (int) cy - 1;
        for (int x = x0 - HOLE; x <= x0 + HOLE; ++x) {
            for (int z = z0 - HOLE; z <= z0 + HOLE; ++z) {
                for (int y = 0; y <= top; ++y) {
                    if (open) world.setBlock(x, y, z, Blocks.air, 0, 2);
                    else if (y == top) world.setBlock(x, y, z, Blocks.grass, 0, 2);
                }
            }
        }
    }

    private static int melee(EntityFiskHero e) {
        Map<String, Integer> u = e.getPowers()
            .getUsage();
        return u.getOrDefault("melee", 0);
    }

    // ---- follow speed -------------------------------------------------------------------------------------------

    private double ownerX;

    private void tickFollow() {
        // The owner takes off 6 blocks up, waits 40 ticks for the companion to join, then flies +X fast.
        double oy = cy + 6.0D;
        if (ticks <= 40) {
            ownerX = cx;
            owner(ownerX, oy);
            return;
        }
        ownerX += OWNER_SPEED;
        owner(ownerX, oy);
        double lag = player.getDistanceToEntity(a);
        double speed = Math.sqrt(a.motionX * a.motionX + a.motionZ * a.motionZ);
        maxSpeed = Math.max(maxSpeed, speed);
        maxSpeedLevel = Math.max(maxSpeedLevel, Vars.SPEEDING.get(a) ? Vars.SPEED.get(a) : 0);
        if (ticks > 140) {
            maxLag = Math.max(maxLag, lag);
            sumLag += lag;
            ++lagSamples;
        }
        if (ticks % 20 == 0) {
            FiskCompanions.LOG.info(
                "[airtest] follow t={} lag={} speed={} fly={} sprint={} speeding={} level={} maxLevel={} flyVar={} superSpeed={} top={}",
                ticks,
                fmt(lag),
                fmt(speed),
                a.getFlight()
                    .isFlying(),
                a.isSprinting(),
                Vars.SPEEDING.get(a),
                Vars.SPEED.get(a),
                a.getSpeed()
                    .maxLevel(),
                Vars.FLYING.get(a),
                FiskBridge.enabled(a, com.fiskmods.heroes.common.hero.modifier.Modifier.SUPER_SPEED) != null,
                fmt(
                    a.getFlight()
                        .flightSpeed(true)));
        }
        if (ticks >= FOLLOW_TICKS) {
            double avg = sumLag / Math.max(1, lagSamples);
            result(
                avg < 24.0D && maxLag < 40.0D,
                String.format(
                    "owner at %.1f blocks/tick: avg lag %.1f, max lag %.1f, top speed %.2f blocks/tick, top speed level %d",
                    OWNER_SPEED,
                    avg,
                    maxLag,
                    maxSpeed,
                    maxSpeedLevel));
        }
    }

    private void owner(double x, double y) {
        player.capabilities.isFlying = true;
        player.playerNetServerHandler.setPlayerLocation(x, y, cz, -90.0F, 10.0F);
        player.motionX = OWNER_SPEED;
    }

    // ---- helpers ------------------------------------------------------------------------------------------------

    private void result(boolean pass, String details) {
        String line = String.format("%s: %s (%s)", SCENES[scene], pass ? "PASS" : "FAIL", details);
        FiskCompanions.LOG.info("[airtest] {}", line);
        report.add(line);
        next();
    }

    private void camera(double x, double y, double z, float yaw, float pitch) {
        player.capabilities.isFlying = true;
        player.sendPlayerAbilities();
        player.playerNetServerHandler.setPlayerLocation(x, y, z, yaw, pitch);
    }

    private void clearHostiles() {
        for (Object o : new ArrayList<>(world.loadedEntityList)) {
            if (o instanceof IMob) {
                ((Entity) o).setDead();
            }
        }
    }

    private static String fmt(double d) {
        return String.format("%.1f", d);
    }

    private void finish() {
        scene = SCENES.length;
        try {
            Files.write(
                new File(server.getFile("."), "fiskcompanions-airtest.txt").toPath(),
                report,
                StandardCharsets.UTF_8);
        } catch (IOException e) {
            FiskCompanions.LOG.error("[airtest] could not write report", e);
        }
        FMLCommonHandler.instance()
            .bus()
            .unregister(this);
        TestQueue.done();
    }
}
