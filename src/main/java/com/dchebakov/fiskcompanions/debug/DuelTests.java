package com.dchebakov.fiskcompanions.debug;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.Entity;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.WorldServer;

import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.Alignment;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.dchebakov.fiskcompanions.entity.ai.PowerController;
import com.fiskmods.heroes.common.hero.HeroIteration;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Dev-only check of the fight rhythm (suite {@code duels}): several hero vs villain duels at once, far apart, kept
 * alive for a minute. Two shield users must not end up blocking at each other, nobody may stop attacking for long, and
 * attacks must come at a pace a person could play. Writes {@code fiskcompanions-dueltest.txt}.
 */
public final class DuelTests {

    private static final String[][] PAIRS = { { "captain_america", "iron_man_mk50" },
        { "iron_man_mk50", "iron_man_mk85" }, { "captain_america", "captain_america" },
        { "doctor_strange", "iron_man_mk50" }, { "iron_man", "vision" }, { "deadpool_xmen", "batman_dceu" },
        { "captain_cold", "black_panther" }, { "martian_manhunter", "firestorm" }, { "green_arrow", "black_panther" },
        { "spider_man", "captain_america" }, { "black_panther", "firestorm" } };
    private static final int FIGHT_TICKS = 1200;
    private static final double SPACING = 56.0D;
    /** Longest time (ticks) in which neither side of a duel attacks. */
    private static final int MAX_LULL = 140;
    /** Two attacks of one character closer together than this look like a machine. */
    private static final int TOO_FAST = 8;

    private final MinecraftServer server;
    private final WorldServer world;
    private final List<String> report = new ArrayList<>();
    private final List<Duel> duels = new ArrayList<>();
    private int waitTicks, ticks;

    private DuelTests(MinecraftServer server) {
        this.server = server;
        this.world = server.worldServerForDimension(0);
    }

    public static void start(MinecraftServer server) {
        FMLCommonHandler.instance()
            .bus()
            .register(new DuelTests(server));
    }

    private static final class Fighter {

        final EntityFiskHero mob;
        Map<String, Integer> seen = new HashMap<>();
        final List<Integer> attacks = new ArrayList<>();
        int blockTicks;
        /** On foot: ticks, ticks moving across the line to the opponent, hops. */
        int footTicks, sidewaysTicks, hops;
        boolean wasOnGround;
        double lastX, lastZ;

        Fighter(EntityFiskHero mob) {
            this.mob = mob;
        }

        /** Attacks started since the last call. */
        int newAttacks() {
            int n = 0;
            Map<String, Integer> now = mob.getPowers()
                .getUsage();
            for (Map.Entry<String, Integer> e : now.entrySet()) {
                if (PowerController.isAttack(e.getKey())) {
                    n += e.getValue() - seen.getOrDefault(e.getKey(), 0);
                }
            }
            seen = new HashMap<>(now);
            return n;
        }

        List<Integer> gaps() {
            List<Integer> gaps = new ArrayList<>();
            for (int i = 1; i < attacks.size(); ++i) {
                gaps.add(attacks.get(i) - attacks.get(i - 1));
            }
            Collections.sort(gaps);
            return gaps;
        }

        String describe() {
            List<Integer> gaps = gaps();
            return String.format(
                "%s: %d attacks, median gap %d, %d too fast, blocking %d%%, %d stalemates, on foot %d%% (sideways %d%%, %d hops), %s",
                mob.getHeroKey(),
                attacks.size(),
                gaps.isEmpty() ? -1 : gaps.get(gaps.size() / 2),
                tooFast(),
                blockTicks * 100 / FIGHT_TICKS,
                mob.getCombat()
                    .stalemates(),
                footTicks * 100 / FIGHT_TICKS,
                sidewaysTicks * 100 / Math.max(1, footTicks),
                hops,
                mob.getPowers()
                    .getUsage());
        }

        int tooFast() {
            int n = 0;
            for (int gap : gaps()) {
                if (gap < TOO_FAST) ++n;
            }
            return n;
        }
    }

    private static final class Duel {

        Fighter a, b;
        int lastAttack, longestLull, bothBlocking;
        /** Ticks spent farther apart than any fight needs, e.g. blown away by a blast. */
        int apart;
        /** Height above the start: highest point, and the average over the last quarter of the fight. */
        double startY, peak, lateHeight, distance;
        double x, z;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (duels.isEmpty()) {
            if (!world.playerEntities.isEmpty() && ++waitTicks >= 100) {
                setUp((EntityPlayerMP) world.playerEntities.get(0));
            }
            return;
        }
        ++ticks;
        for (Object o : new ArrayList<Object>(world.loadedEntityList)) {
            if (o instanceof IMob) ((Entity) o).setDead();
        }
        for (Duel d : duels) {
            tick(d);
        }
        if (ticks >= FIGHT_TICKS) {
            finish();
        }
    }

    private void setUp(EntityPlayerMP player) {
        world.setWorldTime(6000L);
        world.getGameRules()
            .setOrCreateGameRule("doDaylightCycle", "false");
        world.getGameRules()
            .setOrCreateGameRule("doMobSpawning", "false");
        ChunkCoordinates spawn = world.getSpawnPoint();
        double cy = world.getTopSolidOrLiquidBlock(spawn.posX, spawn.posZ);
        for (int i = 0; i < PAIRS.length; ++i) {
            double x = spawn.posX + (i % 4 - 1.5D) * SPACING;
            double z = spawn.posZ + (i / 4 - 0.5D) * SPACING;
            Duel d = new Duel();
            d.startY = cy;
            d.x = x;
            d.z = z;
            d.a = new Fighter(spawnMob(PAIRS[i][0], Alignment.HERO, x - 5.0D, cy, z));
            d.b = new Fighter(spawnMob(PAIRS[i][1], Alignment.VILLAIN, x + 5.0D, cy, z));
            duels.add(d);
        }
        player.capabilities.isFlying = true;
        player.sendPlayerAbilities();
        player.playerNetServerHandler.setPlayerLocation(
            spawn.posX - SPACING * 0.5D,
            cy + 5.0D,
            spawn.posZ - SPACING * 0.5D - 12.0D,
            0.0F,
            20.0F);
    }

    private EntityFiskHero spawnMob(String key, Alignment side, double x, double y, double z) {
        HeroIteration iter = FiskBridge.lookup("fiskheroes:" + key);
        EntityFiskHero mob = new EntityFiskHero(world);
        mob.setLocationAndAngles(x, y, z, 0.0F, 0.0F);
        mob.setAlignment(side);
        mob.setHero(iter);
        world.spawnEntityInWorld(mob);
        return mob;
    }

    private void tick(Duel d) {
        EntityFiskHero a = d.a.mob, b = d.b.mob;
        if (a.getHealth() < a.getMaxHealth() * 0.5F) a.setHealth(a.getMaxHealth());
        if (b.getHealth() < b.getMaxHealth() * 0.5F) b.setHealth(b.getMaxHealth());
        // Far from the player the game stops moving them, so a fight that wanders off is shifted back (flat world).
        double sx = d.x - (a.posX + b.posX) / 2.0D, sz = d.z - (a.posZ + b.posZ) / 2.0D;
        if (sx * sx + sz * sz > 20.0D * 20.0D) {
            for (Fighter f : new Fighter[] { d.a, d.b }) {
                f.mob.setPosition(f.mob.posX + sx, f.mob.posY, f.mob.posZ + sz);
                f.lastX += sx;
                f.lastZ += sz;
            }
        }
        a.setAttackTarget(b);
        b.setAttackTarget(a);
        boolean attacked = false;
        for (Fighter f : new Fighter[] { d.a, d.b }) {
            for (int n = f.newAttacks(); n > 0; --n) {
                f.attacks.add(ticks);
                attacked = true;
            }
            if (f.mob.getShield()
                .isBlocking()) {
                ++f.blockTicks;
            }
        }
        walk(d.a, b);
        walk(d.b, a);
        d.distance += a.getDistanceToEntity(b) / FIGHT_TICKS;
        if (attacked) d.lastAttack = ticks;
        d.longestLull = Math.max(d.longestLull, ticks - d.lastAttack);
        if (a.getShield()
            .isBlocking()
            && b.getShield()
                .isBlocking()) {
            ++d.bothBlocking;
        }
        if (a.getDistanceToEntity(b) > 16.0D) ++d.apart;
        d.peak = Math.max(d.peak, Math.max(a.posY, b.posY) - d.startY);
        if (ticks > FIGHT_TICKS * 3 / 4) {
            d.lateHeight += ((a.posY + b.posY) / 2.0D - d.startY) / (FIGHT_TICKS / 4);
        }
    }

    private static void walk(Fighter f, EntityFiskHero other) {
        EntityFiskHero m = f.mob;
        double vx = m.posX - f.lastX, vz = m.posZ - f.lastZ;
        f.lastX = m.posX;
        f.lastZ = m.posZ;
        if (!m.getFlight()
            .isFlying()) {
            ++f.footTicks;
            double dx = other.posX - m.posX, dz = other.posZ - m.posZ;
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d > 0.5D && Math.abs(vx * dz - vz * dx) / d > 0.05D) ++f.sidewaysTicks;
            // Up from the ground without having been hit: a jump.
            if (f.wasOnGround && !m.onGround && m.motionY > 0.2D && m.hurtTime == 0) ++f.hops;
        }
        f.wasOnGround = m.onGround;
    }

    private void finish() {
        for (Duel d : duels) {
            int attacks = d.a.attacks.size() + d.b.attacks.size();
            int tooFast = d.a.tooFast() + d.b.tooFast();
            boolean pass = d.a.mob.isEntityAlive() && d.b.mob.isEntityAlive()
                && d.longestLull <= MAX_LULL
                && d.bothBlocking <= FIGHT_TICKS / 20
                && tooFast * 20 <= attacks
                && Math.min(d.a.attacks.size(), d.b.attacks.size()) >= FIGHT_TICKS / 120
                && Math.max(d.a.blockTicks, d.b.blockTicks) <= FIGHT_TICKS * 2 / 5;
            String line = String.format(
                "%s vs %s: %s (longest lull %d ticks, both blocking %d ticks, over 16 blocks apart %d ticks, peak height %.1f, late height %.1f, average distance %.1f; %s; %s)",
                d.a.mob.getHeroKey(),
                d.b.mob.getHeroKey(),
                pass ? "PASS" : "FAIL",
                d.longestLull,
                d.bothBlocking,
                d.apart,
                d.peak,
                d.lateHeight,
                d.distance,
                d.a.describe(),
                d.b.describe());
            FiskCompanions.LOG.info("[dueltest] {}", line);
            report.add(line);
            d.a.mob.setDead();
            d.b.mob.setDead();
        }
        try {
            Files.write(
                new File(server.getFile("."), "fiskcompanions-dueltest.txt").toPath(),
                report,
                StandardCharsets.UTF_8);
        } catch (IOException e) {
            FiskCompanions.LOG.error("[dueltest] could not write report", e);
        }
        FMLCommonHandler.instance()
            .bus()
            .unregister(this);
        TestQueue.done();
    }
}
