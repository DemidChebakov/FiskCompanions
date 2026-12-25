package com.dchebakov.fiskcompanions.debug;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.Entity;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.init.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;

import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.Alignment;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.dchebakov.fiskcompanions.entity.ai.GrabController;
import com.dchebakov.fiskcompanions.entity.ai.SpellController;
import com.dchebakov.fiskcompanions.entity.ai.combat.CombatTuning;
import com.fiskmods.heroes.common.entity.EntityIllusionDrone;
import com.fiskmods.heroes.common.hero.HeroIteration;
import com.fiskmods.heroes.common.hero.modifier.Modifier;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Dev-only scenes for single abilities (suite {@code scenes}), all played at the same time, some blocks apart: drawing
 * a
 * bow, dodging. Each has its own pass rule. Writes {@code fiskcompanions-scenetest.txt} and a few screenshots.
 */
public final class SceneTests {

    private static final int LENGTH = 900;

    public abstract class Scene {

        final String name;
        double x, z;

        Scene(String name) {
            this.name = name;
        }

        abstract void setUp();

        abstract void tick(int t);

        abstract void check();
    }

    private final MinecraftServer server;
    private final WorldServer world;
    private final List<Scene> scenes = new ArrayList<>();
    private final List<String> report = new ArrayList<>();
    private int waitTicks, ticks;
    private double cx, cy, cz;

    private SceneTests(MinecraftServer server) {
        this.server = server;
        this.world = server.worldServerForDimension(0);
    }

    public static void start(MinecraftServer server) {
        FMLCommonHandler.instance()
            .bus()
            .register(new SceneTests(server));
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (scenes.isEmpty()) {
            if (!world.playerEntities.isEmpty() && ++waitTicks >= 100) setUp();
            return;
        }
        ++ticks;
        for (Object o : new ArrayList<Object>(world.loadedEntityList)) {
            if (o instanceof IMob) ((Entity) o).setDead();
        }
        for (Scene s : scenes) s.tick(ticks);
        if (ticks >= LENGTH) finish();
    }

    private void setUp() {
        world.getGameRules()
            .setOrCreateGameRule("doMobSpawning", "false");
        ChunkCoordinates spawn = world.getSpawnPoint();
        cx = spawn.posX + 0.5D;
        cz = spawn.posZ + 0.5D;
        cy = world.getTopSolidOrLiquidBlock(spawn.posX, spawn.posZ);
        scenes.add(new BowScene());
        scenes.add(new DodgeScene());
        scenes.add(new PowerScene(Modifier.LIGHTNING_CAST, "shot:", 9.0D, 2.0D, true));
        scenes.add(new PowerScene(Modifier.SPIKE_BURST, "shot:", 6.0D, 3.0D, true));
        scenes.add(new PowerScene(Modifier.EARTHQUAKE, "shot:", 5.0D, 3.0D, true));
        scenes.add(new PowerScene(Modifier.SPELLCASTING, "spell:", 9.0D, 3.0D, false));
        scenes.add(new TeleportScene());
        scenes.add(new GrabScene());
        scenes.add(new ResetScene());
        for (int i = 0; i < scenes.size(); ++i) {
            Scene s = scenes.get(i);
            s.x = cx + (i % 4) * 40.0D - 60.0D;
            s.z = cz + (i / 4) * 45.0D - 45.0D;
            s.setUp();
        }
    }

    EntityFiskHero spawnMob(String key, Alignment side, double x, double z, float yaw) {
        HeroIteration iter = FiskBridge.lookup("fiskheroes:" + key);
        EntityFiskHero mob = new EntityFiskHero(world);
        mob.setLocationAndAngles(x, cy, z, yaw, 0.0F);
        mob.setAlignment(side);
        mob.setHero(iter);
        world.spawnEntityInWorld(mob);
        return mob;
    }

    /** Stands there, takes everything and never fights back. */
    void dummy(EntityFiskHero mob, double x, double z) {
        mob.setPosition(x, cy, z);
        mob.motionX = mob.motionZ = 0.0D;
        mob.setHealth(mob.getMaxHealth());
        mob.setAttackTarget(null);
        mob.setRevengeTarget(null);
        mob.getCombat()
            .reset(null);
    }

    /** Next to (x, z), looking at it from {@code angle} degrees and {@code dist} blocks. Shoot three ticks later. */
    void camera(double x, double z, double angle, double dist) {
        double a = Math.toRadians(angle);
        double px = x + Math.cos(a) * dist, pz = z + Math.sin(a) * dist;
        float yaw = (float) Math.toDegrees(Math.atan2(z - pz, x - px)) - 90.0F;
        EntityPlayerMP player = (EntityPlayerMP) world.playerEntities.get(0);
        player.playerNetServerHandler.setPlayerLocation(px, cy + 0.2D, pz, yaw, 5.0F);
    }

    void result(String name, boolean pass, String details) {
        String line = String.format("%s: %s (%s)", name, pass ? "PASS" : "FAIL", details);
        FiskCompanions.LOG.info("[scenetest] {}", line);
        report.add(line);
    }

    /** Green Arrow draws for about a second before every arrow, and everyone can see it. */
    private final class BowScene extends Scene {

        private EntityFiskHero archer, target;
        private int drawn, shots, tooQuick, cancelled, shotsBefore, shotAt = -1, photos;

        BowScene() {
            super("bow");
        }

        @Override
        void setUp() {
            archer = spawnMob("green_arrow", Alignment.HERO, x, z, 0.0F);
            target = spawnMob("captain_cold", Alignment.VILLAIN, x, z + 9.0D, 180.0F);
        }

        @Override
        void tick(int t) {
            dummy(target, x, z + 9.0D);
            archer.setAttackTarget(target);
            archer.setHealth(archer.getMaxHealth());
            if (archer.getDistance(x, cy, z) > 6.0D) archer.setPosition(x, cy, z);
            int all = 0;
            for (java.util.Map.Entry<String, Integer> e : archer.getPowers()
                .getUsage()
                .entrySet()) {
                if (e.getKey()
                    .startsWith("bow:")) all += e.getValue();
            }
            if (all > shotsBefore) {
                ++shots;
                if (drawn < CombatTuning.drawMin - 2) ++tooQuick;
                drawn = 0;
            } else if (archer.getDrawnArrow() >= 0) {
                ++drawn;
                if (drawn == 9 && photos < 3) {
                    // From the right, the left and the front, close by.
                    camera(archer.posX, archer.posZ, photos == 0 ? 180.0D : photos == 1 ? 0.0D : 60.0D, 2.6D);
                    shotAt = t + 4;
                }
            } else if (drawn > 0) {
                ++cancelled;
                drawn = 0;
            }
            if (t == shotAt) Gallery.requestShot("fc-bow-" + photos++);
            shotsBefore = all;
        }

        @Override
        void check() {
            result(
                "bow: drawn before every shot",
                shots >= 6 && tooQuick == 0,
                shots + " shots, " + tooQuick + " without a full draw, " + cancelled + " draws broken off");
        }
    }

    /** Arrows at four characters facing their opponent: two may dodge, two may not. */
    public final class DodgeScene extends Scene {

        private static final int EVERY = 45;
        private final EntityFiskHero[] mobs = new EntityFiskHero[4], opponents = new EntityFiskHero[4];
        private final int[] hits = new int[4], shots = new int[4];

        DodgeScene() {
            super("dodge");
        }

        @Override
        void setUp() {
            MinecraftForge.EVENT_BUS.register(this);
            for (int i = 0; i < 4; ++i) {
                mobs[i] = spawnMob("captain_cold", Alignment.HERO, x + i * 9.0D, z, 0.0F);
                opponents[i] = spawnMob("captain_cold", Alignment.VILLAIN, x + i * 9.0D, z + 22.0D, 180.0F);
                mobs[i].getCombat().mover.noDodgeForTest = i >= 2;
            }
        }

        @Override
        void tick(int t) {
            for (int i = 0; i < 4; ++i) {
                double mx = x + i * 9.0D;
                EntityFiskHero m = mobs[i];
                dummy(opponents[i], mx, z + 22.0D);
                m.setAttackTarget(opponents[i]);
                m.setHealth(m.getMaxHealth());
                if (t % EVERY == 0) {
                    m.setPosition(mx, cy, z);
                    m.motionX = m.motionZ = 0.0D;
                    EntityArrow a = new EntityArrow(world);
                    a.setPosition(mx, cy + 0.9D, z + 22.0D);
                    a.motionY = 0.37D;
                    a.motionZ = -1.5D;
                    a.setDamage(3.0D);
                    a.canBePickedUp = 0;
                    a.shootingEntity = opponents[i];
                    world.spawnEntityInWorld(a);
                    ++shots[i];
                }
            }
        }

        @SubscribeEvent
        public void onAttacked(LivingAttackEvent event) {
            for (int i = 0; i < 4; ++i) {
                if (event.entityLiving == mobs[i] && event.source.getSourceOfDamage() instanceof EntityArrow) ++hits[i];
            }
        }

        @Override
        void check() {
            MinecraftForge.EVENT_BUS.unregister(this);
            int with = hits[0] + hits[1], without = hits[2] + hits[3], n = shots[0] + shots[1];
            int dodges = mobs[0].getCombat()
                .dodges()
                + mobs[1].getCombat()
                    .dodges();
            result(
                "dodge: some arrows miss, some hit",
                dodges >= n / 5 && with < without && with > n / 10,
                String.format("%d arrows: %d hit with dodging (%d dodges), %d hit without", n, with, dodges, without));
        }
    }

    /** First Fisk suit that has this power and may use it from the start. */
    private EntityFiskHero spawnWith(Modifier power, double x, double z) {
        for (HeroIteration iter : FiskBridge.allIterations()) {
            if (FiskBridge.keyOf(iter)
                .startsWith("fiskheroes:")
                && iter.hero.getModifiers()
                    .contains(power)) {
                EntityFiskHero mob = new EntityFiskHero(world);
                mob.setHero(iter);
                if (FiskBridge.enabled(mob, power) == null
                    || power == Modifier.SPELLCASTING && !SpellController.hasAny(FiskBridge.enabled(mob, power))) {
                    continue;
                }
                mob.setLocationAndAngles(x, cy, z, 0.0F, 0.0F);
                mob.setAlignment(Alignment.HERO);
                mob.setHero(iter);
                world.spawnEntityInWorld(mob);
                mob.getCombat().onlyForTest = power;
                return mob;
            }
        }
        return null;
    }

    private static int uses(EntityFiskHero mob, String prefix) {
        int n = 0;
        for (Map.Entry<String, Integer> e : mob.getPowers()
            .getUsage()
            .entrySet()) {
            if (e.getKey()
                .startsWith(prefix)) n += e.getValue();
        }
        return n;
    }

    /** One power against an opponent with an ally of the user standing next to it. */
    public final class PowerScene extends Scene {

        private final Modifier power;
        private final String record;
        private final double dist, allyAside;
        private final boolean hurts;
        private EntityFiskHero user, target, ally;
        private int targetHits, allyHits, photoAt = -1, uses, blinded, drones, blocks;

        PowerScene(Modifier power, String record, double dist, double allyAside, boolean hurts) {
            super(power.getName());
            this.power = power;
            this.record = record;
            this.dist = dist;
            this.allyAside = allyAside;
            this.hurts = hurts;
        }

        @Override
        void setUp() {
            user = spawnWith(power, x, z);
            if (user == null) return;
            target = spawnMob("captain_cold", Alignment.VILLAIN, x, z + dist, 180.0F);
            ally = spawnMob("captain_cold", Alignment.HERO, x + allyAside, z + dist, 180.0F);
            blocks = blocks();
            MinecraftForge.EVENT_BUS.register(this);
        }

        /** When the camera looks at this scene; the first ones are for the bow and telekinesis. */
        private int window() {
            return 280 + 110 * (scenes.indexOf(this) - 2);
        }

        /** Solid blocks around the scene: no power may break any. */
        private int blocks() {
            int n = 0;
            for (int dx = -12; dx <= 12; ++dx) for (int dz = -8; dz <= 16; ++dz) for (int dy = -3; dy <= 2; ++dy) {
                if (!world.isAirBlock((int) Math.floor(x) + dx, (int) cy + dy, (int) Math.floor(z) + dz)) ++n;
            }
            return n;
        }

        @Override
        void tick(int t) {
            if (user == null) return;
            boolean shaken = power == Modifier.EARTHQUAKE; // must be able to be tossed about
            if (!shaken || target.getDistance(x, cy, z + dist) > 4.0D) dummy(target, x, z + dist);
            else {
                target.setHealth(target.getMaxHealth());
                target.setAttackTarget(null);
                target.setRevengeTarget(null);
            }
            dummy(ally, x + allyAside, z + dist);
            user.setHealth(user.getMaxHealth());
            user.setAttackTarget(target);
            if (user.getDistance(x, cy, z) > 3.0D) user.setPosition(x, cy, z);
            if (target.isPotionActive(net.minecraft.potion.Potion.blindness)) ++blinded;
            int now = uses(user, record);
            if (now > uses && photoAt < 0 && t > window() + 12) {
                photoAt = t;
                Gallery.requestShot(
                    "fc-" + power.getName()
                        .replace(':', '-'));
            }
            if (photoAt < 0 && t % 20 == 0 && t >= window() && t < window() + 110) {
                camera(x + 4.0D, z + dist / 2.0D, 0.0D, 6.0D);
            }
            uses = now;
            if (power == Modifier.SPELLCASTING && t % 10 == 0) {
                for (Object o : world.loadedEntityList) {
                    if (o instanceof EntityIllusionDrone && ((EntityIllusionDrone) o).getOwner() == user) ++drones;
                }
            }
        }

        @SubscribeEvent
        public void onHurt(LivingHurtEvent event) {
            if (event.source.getEntity() != user || event.ammount <= 0.0F) return;
            if (event.entityLiving == target) ++targetHits;
            if (event.entityLiving == ally) ++allyHits;
        }

        @Override
        void check() {
            MinecraftForge.EVENT_BUS.unregister(this);
            if (user == null) {
                result(name + ": works", false, "no suit found");
                return;
            }
            boolean effect = hurts ? targetHits > 0 : blinded > 0 || drones > 0;
            result(
                name + ": hits the opponent, spares allies, breaks nothing",
                uses >= 2 && effect && allyHits == 0 && blocks() == blocks,
                String.format(
                    "%s used it %d times, %d hits, %d on an ally, blocks %d -> %d, blinded %d ticks, drones seen %d",
                    user.getHeroKey(),
                    uses,
                    targetHits,
                    allyHits,
                    blocks,
                    blocks(),
                    blinded,
                    drones));
        }
    }

    /** Jumps around a guarding opponent that stands between a wall, water and lava; never ends up in any of them. */
    private final class TeleportScene extends Scene {

        private EntityFiskHero user, target;
        private double lastX, lastZ;
        private int jumps, bad, quickAfter, attacksBefore, jumpedAt = -1000;

        TeleportScene() {
            super("teleport");
        }

        @Override
        void setUp() {
            user = spawnWith(Modifier.TELEPORTATION, x, z);
            if (user == null) return;
            int bx = (int) Math.floor(x), bz = (int) Math.floor(z) + 10, by = (int) cy;
            for (int i = -3; i <= 3; ++i) {
                for (int h = 0; h < 3; ++h) world.setBlock(bx + i, by + h, bz + 3, Blocks.stone, 0, 2);
                world.setBlock(bx - 3, by - 1, bz + i, Blocks.lava, 0, 2);
                for (int y = 0; y < by; ++y) world.setBlock(bx + 3, y, bz + i, Blocks.air, 0, 2);
            }
            target = spawnMob("captain_cold", Alignment.VILLAIN, bx + 0.5D, bz + 0.5D, 180.0F);
            lastX = x;
            lastZ = z;
        }

        @Override
        void tick(int t) {
            if (user == null) return;
            dummy(target, Math.floor(x) + 0.5D, Math.floor(z) + 10.5D);
            user.setAttackTarget(target);
            user.setHealth(user.getMaxHealth());
            int attacks = 0;
            for (Map.Entry<String, Integer> e : user.getPowers()
                .getUsage()
                .entrySet()) {
                if (com.dchebakov.fiskcompanions.entity.ai.PowerController.isAttack(e.getKey()))
                    attacks += e.getValue();
            }
            if (attacks > attacksBefore && t - jumpedAt < 3) ++quickAfter;
            attacksBefore = attacks;
            double dx = user.posX - lastX, dz = user.posZ - lastZ;
            if (dx * dx + dz * dz > 6.0D) {
                ++jumps;
                jumpedAt = t;
                boolean stuck = !world.func_147461_a(user.boundingBox.contract(0.02D, 0.02D, 0.02D))
                    .isEmpty();
                boolean ground = !world.func_147461_a(user.boundingBox.getOffsetBoundingBox(0.0D, -1.1D, 0.0D))
                    .isEmpty();
                if (stuck || !ground || user.handleLavaMovement() || user.isInWater()) ++bad;
                FiskCompanions.LOG.info("[scenes] teleport to {} {} {}", user.posX - x, user.posY - cy, user.posZ - z);
            }
            if (t % 120 == 0) { // away again, ready for another jump
                user.setPosition(x, cy, z);
                user.getPowers()
                    .rechargeTeleportForTest();
            }
            lastX = user.posX;
            lastZ = user.posZ;
        }

        @Override
        void check() {
            if (user == null) {
                result("teleport: works", false, "no suit found");
                return;
            }
            result(
                "teleport: lands on free, solid ground and doesn't strike at once",
                jumps >= 4 && bad == 0 && quickAfter == 0 && uses(user, "teleport") >= 4,
                String.format(
                    "%s: %d jumps, %d bad landings, %d attacks within 3 ticks",
                    user.getHeroKey(),
                    uses(user, "teleport"),
                    bad,
                    quickAfter));
        }
    }

    /** Lifts, throws, lets go; and lets go at once when the fight ends in the middle of it. */
    private final class GrabScene extends Scene {

        private EntityFiskHero user, target;
        private int held, longest, holding, leftovers, cutOff;
        private double highest;

        GrabScene() {
            super("telekinesis");
        }

        @Override
        void setUp() {
            user = spawnWith(Modifier.TELEKINESIS, x, z);
            if (user != null) target = spawnMob("captain_cold", Alignment.VILLAIN, x, z + 6.0D, 180.0F);
        }

        @Override
        void tick(int t) {
            if (user == null) return;
            GrabController grab = user.getPowers()
                .getGrab();
            boolean isHeld = GrabController.isHeld(target);
            if (isHeld != grab.isHolding()) ++leftovers;
            if (isHeld) {
                if (++holding == 1) ++held;
                longest = Math.max(longest, holding);
                highest = Math.max(highest, target.posY - cy);
                target.setAttackTarget(null);
                if (holding == 12 && held == 1) Gallery.requestShot("fc-telekinesis");
                if (holding == 5 && held == 1) camera(x + 2.0D, z + 3.0D, 0.0D, 6.0D);
                if (held == 2 && holding == 8) { // the opponent is far away all of a sudden
                    target.setPosition(x, cy, z + 45.0D);
                    cutOff = t;
                }
                if (held == 3 && holding == 8) {
                    user.setDead();
                    cutOff = t;
                }
            } else {
                holding = 0;
                if (t % 60 == 0) dummy(target, x, z + 6.0D);
                target.setAttackTarget(null);
                target.setRevengeTarget(null);
            }
            if (user.isDead) {
                if (t > cutOff + 3 && isHeld) leftovers += 100;
                return;
            }
            if (cutOff > 0 && t == cutOff + 3 && (isHeld || grab.isHolding())) leftovers += 100;
            user.setAttackTarget(target);
            user.setHealth(user.getMaxHealth());
            if (user.getDistance(x, cy, z) > 3.0D && !isHeld) user.setPosition(x, cy, z);
        }

        @Override
        void check() {
            if (user == null) {
                result("telekinesis: works", false, "no suit found");
                return;
            }
            result(
                "telekinesis: lifts, throws and always lets go",
                held >= 3 && longest <= 45 && leftovers <= held && highest > 0.5D && uses(user, "throw") >= 1,
                String.format(
                    "%s: %d grabs, longest %d ticks, up to %.1f blocks high, %d throws, %d ticks out of step",
                    user.getHeroKey(),
                    held,
                    longest,
                    highest,
                    uses(user, "throw"),
                    leftovers));
        }
    }

    /** The opponent is removed, killed, taken far away or swapped in the middle of a fight: nothing may stay "on". */
    private final class ResetScene extends Scene {

        private static final int CYCLE = 100, EVENT = 55, CLEAN = 40;
        private final String[] keys = { "captain_america", "iron_man_mk50", "green_arrow", "vision" };
        private final EntityFiskHero[] fighters = new EntityFiskHero[keys.length];
        private final EntityFiskHero[] targets = new EntityFiskHero[keys.length];
        private int events, busy, stuck, lost;
        private String details = "";

        ResetScene() {
            super("reset");
        }

        @Override
        void setUp() {
            for (int i = 0; i < keys.length; ++i) {
                fighters[i] = spawnMob(keys[i], Alignment.HERO, x + i * 9.0D, z, 0.0F);
            }
        }

        private EntityFiskHero opponent(int i) {
            return spawnMob("captain_cold", Alignment.VILLAIN, x + i * 9.0D, z + 5.0D, 180.0F);
        }

        private String state(EntityFiskHero f) {
            String s = "";
            if (f.getShield()
                .isBlocking()) s += "shield ";
            if (f.getPowers()
                .isBeaming()) s += "beam ";
            if (f.getDrawnArrow() >= 0) s += "bow ";
            if (f.getCombat()
                .isWindingUp()) s += "wind-up ";
            if (f.getCombat()
                .isBroken()) s += "broken ";
            return s;
        }

        @Override
        void tick(int t) {
            int phase = t % CYCLE, round = t / CYCLE;
            for (int i = 0; i < keys.length; ++i) {
                EntityFiskHero f = fighters[i];
                f.setHealth(f.getMaxHealth());
                int event = (round + i) % 4;
                if (phase == 1) {
                    if (targets[i] != null) targets[i].setDead();
                    f.setPosition(x + i * 9.0D, cy, z);
                    targets[i] = opponent(i);
                }
                if (targets[i] == null) continue;
                if (phase > 0 && phase < EVENT) {
                    targets[i].setHealth(targets[i].getMaxHealth());
                    f.setAttackTarget(targets[i]);
                } else if (phase == EVENT) {
                    ++events;
                    if (!state(f).isEmpty()) ++busy;
                    if (event == 0) {
                        targets[i].setDead();
                    } else if (event == 1) {
                        targets[i].setHealth(0.0F);
                    } else if (event == 2) {
                        targets[i].setPosition(x + i * 9.0D, cy, z + 90.0D);
                    } else {
                        targets[i].setDead();
                        targets[i] = opponent(i);
                    }
                } else if (phase > EVENT && event == 3) {
                    f.setAttackTarget(targets[i]);
                    if (phase == EVENT + CLEAN && f.getAttackTarget() != targets[i]) ++lost;
                } else if (phase > EVENT) {
                    if (f.getAttackTarget() != null) f.setAttackTarget(null);
                    if (phase == EVENT + CLEAN && !state(f).isEmpty()) {
                        ++stuck;
                        details += keys[i] + " " + event + ": " + state(f);
                    }
                }
            }
        }

        @Override
        void check() {
            result(
                "reset: nothing stays switched on when the opponent is gone",
                events >= 30 && busy > 0 && stuck == 0 && lost == 0,
                String.format(
                    "%d interruptions, %d in the middle of something, %d stuck, %d lost the new opponent %s",
                    events,
                    busy,
                    stuck,
                    lost,
                    details));
        }
    }

    private void finish() {
        for (Scene s : scenes) s.check();
        try {
            Files.write(
                new File(server.getFile("."), "fiskcompanions-scenetest.txt").toPath(),
                report,
                StandardCharsets.UTF_8);
        } catch (IOException e) {
            FiskCompanions.LOG.error("[scenetest] could not write report", e);
        }
        FMLCommonHandler.instance()
            .bus()
            .unregister(this);
        TestQueue.done();
    }
}
