package com.dchebakov.fiskcompanions.debug;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.WorldServer;

import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.Alignment;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Dev-only cost of group battles (suite {@code groups}): an empty world, then 10, 20 and 40 characters fighting, half
 * heroes and half villains, picking their own targets. Reports how long a server tick takes. Compare two builds by
 * running both at the same time; the numbers alone depend on the computer. Writes {@code fiskcompanions-grouptest.txt}.
 */
public final class GroupTests {

    private static final int[] SIZES = { 0, 10, 20, 40 };
    private static final String[] SUITS = { "captain_america", "iron_man_mk50", "iron_man", "vision", "black_panther",
        "captain_cold", "the_flash", "doctor_strange", "firestorm", "spider_man" };
    private static final int WARM_UP = 80, MEASURED = 280;

    private final MinecraftServer server;
    private final WorldServer world;
    private final List<String> report = new ArrayList<>();
    private final List<EntityFiskHero> fighters = new ArrayList<>();
    private final long[] times = new long[MEASURED];
    private int waitTicks, ticks, scene = -1, fighting;
    private long startedAt;

    private GroupTests(MinecraftServer server) {
        this.server = server;
        this.world = server.worldServerForDimension(0);
    }

    public static void start(MinecraftServer server) {
        FMLCommonHandler.instance()
            .bus()
            .register(new GroupTests(server));
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            startedAt = System.nanoTime();
            return;
        }
        long time = System.nanoTime() - startedAt;
        if (scene < 0) {
            if (!world.playerEntities.isEmpty() && ++waitTicks >= 100) {
                world.setWorldTime(6000L);
                world.getGameRules()
                    .setOrCreateGameRule("doDaylightCycle", "false");
                world.getGameRules()
                    .setOrCreateGameRule("doMobSpawning", "false");
                next();
            }
            return;
        }
        if (ticks >= WARM_UP) {
            times[ticks - WARM_UP] = time;
            for (EntityFiskHero f : fighters) {
                EntityLivingBase target = f.getAttackTarget();
                if (target instanceof EntityFiskHero) ++fighting;
            }
        }
        for (EntityFiskHero f : fighters) {
            if (f.getHealth() < f.getMaxHealth() * 0.5F) f.setHealth(f.getMaxHealth());
        }
        if (++ticks >= WARM_UP + MEASURED) {
            finishScene();
            next();
        }
    }

    private void next() {
        for (Object o : new ArrayList<Object>(world.loadedEntityList)) {
            if (!(o instanceof EntityPlayer)) ((Entity) o).setDead();
        }
        fighters.clear();
        ticks = fighting = 0;
        if (++scene >= SIZES.length) {
            finish();
            return;
        }
        ChunkCoordinates spawn = world.getSpawnPoint();
        double y = world.getTopSolidOrLiquidBlock(spawn.posX, spawn.posZ);
        for (int i = 0; i < SIZES[scene]; ++i) {
            boolean hero = i % 2 == 0;
            EntityFiskHero f = new EntityFiskHero(world);
            // Two lines facing each other, 16 blocks apart, 4 blocks between neighbours.
            f.setLocationAndAngles(
                spawn.posX + (i / 2 - SIZES[scene] / 4.0D) * 4.0D,
                y,
                spawn.posZ + (hero ? 8.0D : 24.0D),
                0.0F,
                0.0F);
            f.setAlignment(hero ? Alignment.HERO : Alignment.VILLAIN);
            // Both sides get every suit: neighbours differ, and opposite each other stand different suits.
            f.setHero(FiskBridge.lookup("fiskheroes:" + SUITS[(i / 2 + (hero ? 0 : 3)) % SUITS.length]));
            world.spawnEntityInWorld(f);
            fighters.add(f);
        }
    }

    private void finishScene() {
        long[] sorted = times.clone();
        Arrays.sort(sorted);
        long sum = 0L;
        for (long t : sorted) sum += t;
        int alive = 0;
        for (EntityFiskHero f : fighters) if (f.isEntityAlive()) ++alive;
        int n = SIZES[scene];
        boolean pass = alive == n && (n == 0 || fighting >= n * MEASURED * 0.8D);
        String line = String.format(
            "%d fighters: %s (tick avg %.2f ms, median %.2f ms, 95%% under %.2f ms, worst %.1f ms; %d alive, in a fight %d%% of the time)",
            n,
            pass ? "PASS" : "FAIL",
            sum / 1.0E6D / MEASURED,
            sorted[MEASURED / 2] / 1.0E6D,
            sorted[MEASURED * 95 / 100] / 1.0E6D,
            sorted[MEASURED - 1] / 1.0E6D,
            alive,
            n == 0 ? 0 : fighting * 100 / (n * MEASURED));
        FiskCompanions.LOG.info("[grouptest] {}", line);
        report.add(line);
    }

    private void finish() {
        try {
            Files.write(
                new File(server.getFile("."), "fiskcompanions-grouptest.txt").toPath(),
                report,
                StandardCharsets.UTF_8);
        } catch (IOException e) {
            FiskCompanions.LOG.error("[grouptest] could not write report", e);
        }
        FMLCommonHandler.instance()
            .bus()
            .unregister(this);
        TestQueue.done();
    }
}
