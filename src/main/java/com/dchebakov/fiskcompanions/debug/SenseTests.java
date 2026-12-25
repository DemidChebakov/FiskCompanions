package com.dchebakov.fiskcompanions.debug;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.Entity;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.WorldServer;

import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.Alignment;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.dchebakov.fiskcompanions.entity.ai.combat.CombatProfile;
import com.dchebakov.fiskcompanions.entity.ai.combat.CombatTuning;
import com.dchebakov.fiskcompanions.entity.ai.combat.ReactionBuffer;
import com.dchebakov.fiskcompanions.entity.ai.combat.Threat;
import com.fiskmods.heroes.common.hero.HeroIteration;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Dev-only check of what a character's combat brain sees (suite {@code senses}): suits are read right, arrows flying at
 * it are noticed with a human delay while passing and friendly ones are not, the opponent's guard and beam charge are
 * seen, and nothing survives the end of a fight. Writes {@code fiskcompanions-sensetest.txt}.
 */
public final class SenseTests {

    private static final int ARROWS = 60, ARROW_EVERY = 5;

    private final MinecraftServer server;
    private final WorldServer world;
    private final List<String> report = new ArrayList<>();
    private final Map<String, EntityFiskHero> suits = new LinkedHashMap<>();
    private final EntityFiskHero[] targets = new EntityFiskHero[4];
    private EntityFiskHero watcher, opponent, charger, archer;
    private int waitTicks, ticks;
    private double cx, cy, cz;
    private final Map<String, Integer> chargeDetails = new LinkedHashMap<>();
    private boolean sawGuard, sawCharge, sawNothingBefore = true;

    private SenseTests(MinecraftServer server) {
        this.server = server;
        this.world = server.worldServerForDimension(0);
    }

    public static void start(MinecraftServer server) {
        FMLCommonHandler.instance()
            .bus()
            .register(new SenseTests(server));
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (suits.isEmpty()) {
            if (!world.playerEntities.isEmpty() && ++waitTicks >= 100) setUp();
            return;
        }
        ++ticks;
        for (Object o : new ArrayList<Object>(world.loadedEntityList)) {
            if (o instanceof IMob) ((Entity) o).setDead();
        }
        if (ticks == 60) checkProfiles();
        if (ticks > 60 && ticks <= 60 + ARROWS * ARROW_EVERY) shoot();
        if (ticks == 60 + ARROWS * ARROW_EVERY + 20) checkArrows();
        watch();
        if (ticks > 60 + ARROWS * ARROW_EVERY + 20) finish();
    }

    private void setUp() {
        world.getGameRules()
            .setOrCreateGameRule("doMobSpawning", "false");
        ChunkCoordinates spawn = world.getSpawnPoint();
        cx = spawn.posX + 0.5D;
        cz = spawn.posZ + 0.5D;
        cy = world.getTopSolidOrLiquidBlock(spawn.posX, spawn.posZ);
        String[] keys = { "captain_america", "iron_man_mk50", "the_flash", "black_panther", "iron_man", "spider_man",
            "green_arrow", "deadpool_xmen" };
        for (int i = 0; i < keys.length; ++i) {
            suits.put(keys[i], spawnMob(keys[i], Alignment.HERO, cx + 6.0D * i - 20.0D, cz + 50.0D));
        }
        // 0 is shot at, 1 is missed by 5 blocks, 2 is shot at by an ally, 3 has super speed and is shot at.
        for (int i = 0; i < 4; ++i) {
            targets[i] = spawnMob(i == 3 ? "the_flash" : "captain_cold", Alignment.HERO, cx + 24.0D * i - 36.0D, cz);
        }
        archer = spawnMob("captain_cold", Alignment.HERO, cx, cz + 70.0D);
        watcher = spawnMob("captain_cold", Alignment.HERO, cx - 4.0D, cz - 50.0D);
        opponent = spawnMob("captain_america", Alignment.VILLAIN, cx + 4.0D, cz - 50.0D);
        charger = spawnMob("black_manta_dceu", Alignment.VILLAIN, cx + 60.0D, cz - 50.0D);
    }

    private EntityFiskHero spawnMob(String key, Alignment side, double x, double z) {
        HeroIteration iter = FiskBridge.lookup("fiskheroes:" + key);
        EntityFiskHero mob = new EntityFiskHero(world);
        mob.setLocationAndAngles(x, cy, z, 0.0F, 0.0F);
        mob.setAlignment(side);
        mob.setHero(iter);
        mob.setSitting(true);
        world.spawnEntityInWorld(mob);
        return mob;
    }

    private void checkProfiles() {
        CombatProfile cap = profile("captain_america"), mk50 = profile("iron_man_mk50"), flash = profile("the_flash");
        CombatProfile panther = profile("black_panther"), iron = profile("iron_man"), spider = profile("spider_man");
        CombatProfile arrow = profile("green_arrow"), deadpool = profile("deadpool_xmen");
        result("suit: item shield", cap.shield == CombatProfile.Shield.ITEM && !cap.flies, cap);
        result("suit: suit shield, flies", mk50.shield == CombatProfile.Shield.SUIT && mk50.flies, mk50);
        result("suit: super speed, fast reflexes", flash.superSpeed && flash.fastReflexes, flash);
        result("suit: melee only", panther.style == CombatProfile.Style.MELEE && !panther.superSpeed, panther);
        result("suit: ranged powers", iron.style != CombatProfile.Style.MELEE && !iron.powers.isEmpty(), iron);
        result("suit: webs", spider.webs, spider);
        result("suit: bow", arrow.bow && arrow.style != CombatProfile.Style.MELEE, arrow);
        result("suit: gun", deadpool.gun && deadpool.style != CombatProfile.Style.MELEE, deadpool);
    }

    private CombatProfile profile(String key) {
        return suits.get(key)
            .getCombat()
            .getProfile();
    }

    private void shoot() {
        for (int i = 0; i < 4; ++i) {
            EntityFiskHero t = targets[i];
            t.setPosition(cx + 24.0D * i - 36.0D, cy, cz);
            t.motionX = t.motionZ = 0.0D;
            t.setHealth(t.getMaxHealth());
            t.setAttackTarget(null);
            if ((ticks - 61) % ARROW_EVERY == 0) {
                EntityArrow a = new EntityArrow(world);
                a.setPosition(t.posX + (i == 1 ? 5.0D : 0.0D), cy + 1.0D, cz - 11.0D);
                a.motionY = 0.17D; // makes up for the drop
                a.motionZ = 1.5D;
                a.setDamage(0.1D);
                a.canBePickedUp = 0;
                a.shootingEntity = i == 2 ? archer : null;
                world.spawnEntityInWorld(a);
            }
        }
    }

    private void checkArrows() {
        ReactionBuffer hit = buffer(0), passed = buffer(1), ally = buffer(2), fast = buffer(3);
        double delay = averageDelay(hit), fastDelay = averageDelay(fast);
        int n = seen(hit), nFast = seen(fast);
        result("arrows flying at it are seen", n >= ARROWS * 0.95D && n <= ARROWS, n + " of " + ARROWS);
        result("arrows passing by are not", seen(passed) == 0, seen(passed) + " of " + ARROWS);
        result("an ally's arrows are not", seen(ally) == 0, seen(ally) + " of " + ARROWS);
        result(
            "human reaction time",
            delay >= CombatTuning.reactionMin && delay <= CombatTuning.reactionMax && hit.missed > 0,
            String.format("average %.1f ticks, %d of %d never noticed", delay, hit.missed, hit.seen));
        result(
            "super speed reacts faster",
            nFast >= ARROWS * 0.95D && fastDelay < delay,
            String.format("average %.1f ticks, %d of %d never noticed", fastDelay, fast.missed, fast.seen));
    }

    private ReactionBuffer buffer(int i) {
        return targets[i].getCombat().reactions;
    }

    private static int seen(ReactionBuffer b) {
        return b.seenOf(Threat.Kind.PROJECTILE);
    }

    private static double averageDelay(ReactionBuffer b) {
        return b.delaySum / (double) Math.max(1, b.seen - b.missed);
    }

    /** Next to the arrows: a watcher whose opponent raises its shield, then charges a beam at it, then dies. */
    private void watch() {
        if (ticks < 60) return;
        int t = ticks - 60;
        watcher.setPosition(cx - 4.0D, cy, cz - 50.0D);
        watcher.setHealth(watcher.getMaxHealth());
        if (t < 200) {
            opponent.setPosition(cx + 4.0D, cy, cz - 50.0D);
            opponent.setHealth(opponent.getMaxHealth());
            opponent.setAttackTarget(null);
            watcher.setAttackTarget(opponent);
            boolean guards = watcher.getCombat().senses.opponentGuards;
            if (t < 20 && t > 2) sawNothingBefore &= !guards;
            if (t >= 20 && t < 40) {
                opponent.getShield()
                    .forceBlockForTest();
                sawGuard |= guards;
            }
            if (t == 60) {
                result("sees the opponent's guard", sawNothingBefore && sawGuard, "raised=" + sawGuard);
            }
            if (t >= 80 && t < 160) {
                // A suit that really has a charged beam; it charges by itself once it has a target.
                charger.setPosition(cx + 4.0D, cy, cz - 50.0D);
                charger.setHealth(charger.getMaxHealth());
                charger.setAttackTarget(watcher);
                opponent.setPosition(cx + 40.0D, cy, cz - 50.0D);
                watcher.setAttackTarget(charger);
                Threat threat = watcher.getCombat()
                    .threat();
                sawCharge |= watcher.getCombat().reactions.seenOf(Threat.Kind.CHARGE) > 0;
                chargeDetails.merge(
                    String.format(
                        "%s%s%s",
                        watcher.getCombat().senses.opponentCharges ? "charges" : "no charge",
                        watcher.getCombat().senses.sees ? "" : " hidden",
                        threat != null ? " " + threat.kind() : ""),
                    1,
                    Integer::sum);
            }
            if (t == 160) {
                result("sees a beam charging at it", sawCharge, "charge seen=" + sawCharge + " " + chargeDetails);
                charger.setDead();
                watcher.setAttackTarget(opponent);
            }
        } else if (t == 200) {
            watcher.getCombat().memory.used("melee", watcher.ticksExisted);
            opponent.setDead();
            opponent.setHealth(0.0F);
        } else if (t == 205) {
            boolean clean = watcher.getCombat().senses.opponent == null && watcher.getCombat()
                .threat() == null && watcher.getCombat().memory.get("melee") == null;
            boolean anyBroken = watcher.getCombat()
                .isBroken();
            for (EntityFiskHero s : suits.values()) {
                anyBroken |= s.getCombat()
                    .isBroken();
            }
            result("nothing is left when the opponent is gone", clean && !anyBroken, "broken=" + anyBroken);
        }
    }

    private void result(String name, boolean pass, Object details) {
        String line = String.format("%s: %s (%s)", name, pass ? "PASS" : "FAIL", details);
        FiskCompanions.LOG.info("[sensetest] {}", line);
        report.add(line);
    }

    private void finish() {
        try {
            Files.write(
                new File(server.getFile("."), "fiskcompanions-sensetest.txt").toPath(),
                report,
                StandardCharsets.UTF_8);
        } catch (IOException e) {
            FiskCompanions.LOG.error("[sensetest] could not write report", e);
        }
        FMLCommonHandler.instance()
            .bus()
            .unregister(this);
        TestQueue.done();
    }
}
