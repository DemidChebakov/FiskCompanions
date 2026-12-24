package com.dchebakov.fiskcompanions.debug;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.WorldServer;

import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.Alignment;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.fiskmods.heroes.common.hero.HeroIteration;
import com.fiskmods.heroes.common.hero.modifier.Modifier;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Dev-only web swinging / web zip test ({@code -PfcSelftest -PfcWebTest}). Builds a street of pillars joined by beams
 * (anchors), a tower and uses the open superflat next to them, then runs:
 * <ol>
 * <li>swing-follow: the owner waits at the far end of the street; Spider-Man must swing there.</li>
 * <li>swing-chase: a pinned villain at the far end; Spider-Man must swing to it and hit it.</li>
 * <li>zip-fight: a villain 18 blocks away in the open; Spider-Man must zip into it (collision hit).</li>
 * <li>zip-up: the owner stands on an 8-block tower; Spider-Man must zip up to the top.</li>
 * <li>open-follow: no anchors anywhere; Spider-Man must walk to the owner without firing ropes into the sky.</li>
 * </ol>
 * Screenshots {@code fc-web-*}, writes {@code fiskcompanions-webtest.txt} and closes the client.
 */
public final class WebTests {

    public static final boolean ENABLED = Boolean.getBoolean("fiskcompanions.webtest");
    private static final String[] SPIDERS = { "fiskheroes:spider_man", "fiskheroes:spider_man_ps4",
        "fiskheroes:spider_man_webb", "fiskheroes:spider_man_raimi" };
    private static final int STREET = 64;
    private static final int TOWER = 8;

    private final MinecraftServer server;
    private final WorldServer world;
    private final List<String> report = new ArrayList<>();
    private EntityPlayerMP player;
    private int waitTicks;
    private int scene = -1;
    private int ticks;
    private int cx, cy, cz;
    private HeroIteration spider;
    private HeroIteration villain;
    private EntityFiskHero mob;
    private EntityFiskHero dummy;
    private int arrivedAt;
    private double maxHeight;
    private float minHealth;
    private int embeddedTicks;
    private int shots;
    private int repeat;

    private static final String[] SCENES = { "swing-follow", "swing-chase", "zip-fight", "zip-up", "open-follow" };

    private WebTests(MinecraftServer server) {
        this.server = server;
        this.world = server.worldServerForDimension(0);
    }

    public static void start(MinecraftServer server) {
        FMLCommonHandler.instance()
            .bus()
            .register(new WebTests(server));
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
            setUp((EntityPlayerMP) world.playerEntities.get(0));
            if (spider == null) {
                report.add("FAIL: no hero with web swinging installed");
                finish();
                return;
            }
            next();
            return;
        }
        ++ticks;
        clearHostiles();
        try {
            tick();
        } catch (RuntimeException e) {
            FiskCompanions.LOG.error("[webtest] crashed in {}", SCENES[scene], e);
            report.add(SCENES[scene] + ": FAIL (exception " + e + ")");
            next();
        }
    }

    private void setUp(EntityPlayerMP p) {
        player = p;
        ChunkCoordinates spawn = world.getSpawnPoint();
        cx = spawn.posX;
        cz = spawn.posZ;
        cy = world.getTopSolidOrLiquidBlock(cx, cz);
        world.setWorldTime(6000L);
        world.getGameRules()
            .setOrCreateGameRule("doDaylightCycle", "false");
        world.getGameRules()
            .setOrCreateGameRule("doMobSpawning", "false");
        for (String key : SPIDERS) {
            HeroIteration iter = FiskBridge.lookup(key);
            if (iter != null && iter.hero.getModifiers()
                .contains(Modifier.WEB_SWINGING)) {
                spider = iter;
                break;
            }
        }
        if (spider == null) {
            for (HeroIteration iter : FiskBridge.allIterations()) {
                if (iter.hero.getModifiers()
                    .contains(Modifier.WEB_SWINGING)) {
                    spider = iter;
                    break;
                }
            }
        }
        villain = FiskBridge.lookup("fiskheroes:captain_cold");
        if (villain == null) villain = FiskBridge.allIterations()
            .get(0);
        build();
        report.add("hero: " + (spider != null ? FiskBridge.keyOf(spider) : "-"));
    }

    /** A street of 2x2 pillars every 10 blocks on both sides, 14 high, joined by beams; a tower to the east. */
    private void build() {
        for (int z = 0; z <= STREET; z += 10) {
            fill(cx - 8, cy, cz + z, cx - 7, cy + 13, cz + z + 1, Blocks.stone);
            fill(cx + 7, cy, cz + z, cx + 8, cy + 13, cz + z + 1, Blocks.stone);
            fill(cx - 8, cy + 14, cz + z, cx + 8, cy + 14, cz + z + 1, Blocks.stonebrick);
        }
        fill(cx + 24, cy, cz + 9, cx + 26, cy + TOWER - 1, cz + 11, Blocks.brick_block);
    }

    private void fill(int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
        for (int x = x0; x <= x1; ++x) {
            for (int y = y0; y <= y1; ++y) {
                for (int z = z0; z <= z1; ++z) {
                    world.setBlock(x, y, z, block, 0, 2);
                }
            }
        }
    }

    private void next() {
        clear();
        ++scene;
        String only = System.getProperty("fiskcompanions.webtest.only");
        while (only != null && scene < SCENES.length && !only.contains(SCENES[scene])) {
            ++scene;
        }
        ticks = 0;
        arrivedAt = -1;
        maxHeight = 0.0D;
        embeddedTicks = 0;
        shots = 0;
        if (scene >= SCENES.length) {
            finish();
            return;
        }
        FiskCompanions.LOG.info("[webtest] scene {}", SCENES[scene]);
        switch (scene) {
            case 0: // owner at the far end of the street
                stand(cx + 0.5D, cy, cz + STREET - 2.5D, 180.0F);
                mob = spawn(spider, Alignment.HERO, cx + 0.5D, cz + 2.5D, true);
                break;
            case 1: // pinned villain at the far end, camera beside the street
                camera(cx + 5.5D, cy + 4.0D, cz + 26.5D, 90.0F, 5.0F); // inside the street, close to the swings
                dummy = spawn(villain, Alignment.VILLAIN, cx + 0.5D, cz + STREET - 2.5D, false);
                mob = spawn(spider, Alignment.HERO, cx + 0.5D, cz + 2.5D, false);
                break;
            case 2: // open field, villain 18 blocks away
                camera(cx + 58.5D, cy + 5.0D, cz + 21.5D, 90.0F, 12.0F);
                dummy = spawn(villain, Alignment.VILLAIN, cx + 45.5D, cz + 30.5D, false);
                mob = spawn(spider, Alignment.HERO, cx + 45.5D, cz + 12.5D, false);
                break;
            case 3: // owner on the tower
                stand(cx + 25.5D, cy + TOWER, cz + 10.5D, 0.0F);
                mob = spawn(spider, Alignment.HERO, cx + 25.5D, cz + 22.5D, true);
                break;
            default: // open field follow
                stand(cx + 45.5D, cy, cz + 60.5D, 180.0F);
                mob = spawn(spider, Alignment.HERO, cx + 45.5D, cz + 20.5D, true);
                break;
        }
        minHealth = mob.getHealth();
        if (dummy != null) {
            mob.setAttackTarget(dummy);
        }
    }

    private void tick() {
        if (dummy != null) {
            pinDummy();
        }
        if (!mob.isEntityAlive()) {
            result(false, "hero died");
            return;
        }
        maxHeight = Math.max(maxHeight, mob.posY - cy);
        minHealth = Math.min(minHealth, mob.getHealth());
        if (mob.isEmbedded()) ++embeddedTicks;
        // Every tick of a zip: it is over in about ten, and where it passes the target decides hit or miss.
        if (ticks % 10 == 0 || scene == 2 && mob.getWeb()
            .isActive()) {
            FiskCompanions.LOG.info(
                "[webtest] {} t={} pos=({}, {}, {}) mot=({}, {}, {}) web={} ground={} target={} base=({}, {})",
                SCENES[scene],
                ticks,
                fmt(mob.posX - cx),
                fmt(mob.posY - cy),
                fmt(mob.posZ - cz),
                fmt(mob.motionX),
                fmt(mob.motionY),
                fmt(mob.motionZ),
                mob.getWeb()
                    .debugState(),
                mob.onGround,
                mob.getAttackTarget() == null ? "-"
                    : mob.getAttackTarget()
                        .getCommandSenderName() + "@"
                        + fmt(mob.getAttackTarget().posX - cx)
                        + ","
                        + fmt(mob.getAttackTarget().posZ - cz),
                cx,
                cz);
        }
        Map<String, Integer> use = mob.getPowers()
            .getUsage();
        int hooks = use.getOrDefault("web-hook", 0);
        // Screenshots while on a web: the pose and the rope.
        int every = scene == 1 ? 4 : 12, max = scene == 1 ? 8 : 3;
        if (shots < max && mob.getWeb()
            .isActive() && ticks % every == 0 && ticks > (scene == 1 ? 16 : 8)) {
            Gallery.requestShot(String.format("fc-web-%s-%d", SCENES[scene], ++shots));
        }
        switch (scene) {
            case 0: {
                double d = horiz(player.posX, player.posZ);
                if (arrivedAt < 0 && d <= 8.0D) arrivedAt = ticks;
                if (arrivedAt >= 0 && ticks > arrivedAt + 20 || ticks >= 400) {
                    result(arrivedAt >= 0 && hooks >= 2, String.format("arrived=%s hooks=%d", at(), hooks));
                }
                break;
            }
            case 1: {
                boolean hurt = dummy.getHealth() < dummy.getMaxHealth() || use.getOrDefault("melee", 0) > 0;
                if (arrivedAt < 0 && hurt) arrivedAt = ticks;
                if (arrivedAt >= 0 && ticks > arrivedAt + 20 || ticks >= 400) {
                    result(arrivedAt >= 0 && hooks >= 1, String.format("first hit=%s hooks=%d", at(), hooks));
                }
                break;
            }
            case 2: {
                int zips = use.getOrDefault("web-zip-target", 0), hits = use.getOrDefault("web-zip-hit", 0);
                if (arrivedAt < 0 && hits > 0) arrivedAt = ticks;
                if (arrivedAt >= 0 && ticks > arrivedAt + 30 || ticks >= 300) {
                    result(hits > 0, String.format("zips=%d zip hits=%d at=%s", zips, hits, at()));
                }
                break;
            }
            case 3: {
                boolean up = mob.onGround && mob.boundingBox.minY >= cy + TOWER - 0.5D;
                if (arrivedAt < 0 && up) arrivedAt = ticks;
                if (arrivedAt >= 0 && ticks > arrivedAt + 20 || ticks >= 240) {
                    result(
                        arrivedAt >= 0 && use.getOrDefault("web-zip-up", 0) > 0,
                        String.format("on top=%s zips=%d", at(), use.getOrDefault("web-zip-up", 0)));
                }
                break;
            }
            default: {
                double d = horiz(player.posX, player.posZ);
                if (arrivedAt < 0 && d <= 6.0D) arrivedAt = ticks;
                if (arrivedAt >= 0 && ticks > arrivedAt + 20 || ticks >= 400) {
                    int ropes = use.getOrDefault("web-swing", 0);
                    result(arrivedAt >= 0 && ropes <= 1, String.format("arrived=%s ropes=%d", at(), ropes));
                }
                break;
            }
        }
    }

    private void result(boolean pass, String details) {
        String line = String.format(
            "%s: %s (%s, max height %.1f, lowest hp %.0f/%.0f, embedded %d ticks, usage %s)",
            SCENES[scene],
            pass ? "PASS" : "FAIL",
            details,
            maxHeight,
            minHealth,
            mob.getMaxHealth(),
            embeddedTicks,
            mob.getPowers()
                .getUsage());
        FiskCompanions.LOG.info("[webtest] {}", line);
        report.add(line);
        next();
    }

    private void pinDummy() {
        double x = scene == 1 ? cx + 0.5D : cx + 45.5D, z = scene == 1 ? cz + STREET - 2.5D : cz + 30.5D;
        if (dummy.getDistance(x, cy, z) > 4.0D) {
            dummy.setPositionAndUpdate(x, cy, z);
        }
        dummy.setAttackTarget(null);
        dummy.setSitting(true);
        if (dummy.getHealth() < 8.0F) dummy.setHealth(dummy.getMaxHealth());
    }

    private EntityFiskHero spawn(HeroIteration iter, Alignment side, double x, double z, boolean owned) {
        EntityFiskHero e = new EntityFiskHero(world);
        e.setLocationAndAngles(x, cy, z, 0.0F, 0.0F);
        e.setAlignment(side);
        e.setHero(iter);
        if (owned) {
            e.setOwnerId(player.getUniqueID());
        }
        world.spawnEntityInWorld(e);
        return e;
    }

    /** The test player stands there (the owner), looking along the street. */
    private void stand(double x, double y, double z, float yaw) {
        player.capabilities.isFlying = false;
        player.sendPlayerAbilities();
        player.playerNetServerHandler.setPlayerLocation(x, y, z, yaw, 5.0F);
    }

    private void camera(double x, double y, double z, float yaw, float pitch) {
        player.capabilities.isFlying = true;
        player.sendPlayerAbilities();
        player.playerNetServerHandler.setPlayerLocation(x, y, z, yaw, pitch);
    }

    private double horiz(double x, double z) {
        double dx = mob.posX - x, dz = mob.posZ - z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    private String at() {
        return arrivedAt >= 0 ? arrivedAt + " ticks" : "never";
    }

    private static String fmt(double d) {
        return String.format("%.2f", d);
    }

    private void clearHostiles() {
        // Superflat slimes are hostile: an unowned hero would rightly chase them instead of the test's villain.
        for (Object o : new ArrayList<>(world.loadedEntityList)) {
            if (o instanceof net.minecraft.entity.monster.IMob) {
                ((net.minecraft.entity.Entity) o).setDead();
            }
        }
    }

    private void clear() {
        clearHostiles();
        if (mob != null) mob.setDead();
        if (dummy != null) dummy.setDead();
        mob = dummy = null;
    }

    private void finish() {
        clear();
        scene = SCENES.length;
        if (++repeat < Integer.getInteger("fiskcompanions.webtest.repeat", 1)) {
            report.add("---- run " + (repeat + 1));
            scene = -1;
            next();
            return;
        }
        try {
            Files.write(
                new File(server.getFile("."), "fiskcompanions-webtest.txt").toPath(),
                report,
                StandardCharsets.UTF_8);
        } catch (IOException e) {
            FiskCompanions.LOG.error("[webtest] could not write report", e);
        }
        FMLCommonHandler.instance()
            .bus()
            .unregister(this);
        TestQueue.done();
    }
}
