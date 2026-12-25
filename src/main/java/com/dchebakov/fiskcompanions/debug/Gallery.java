package com.dchebakov.fiskcompanions.debug;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.DamageSource;
import net.minecraft.world.WorldServer;

import com.dchebakov.fiskcompanions.CommonProxy;
import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.Alignment;
import com.dchebakov.fiskcompanions.entity.BaseSkin;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.dchebakov.fiskcompanions.network.PacketSettingsSync;
import com.dchebakov.fiskcompanions.world.CompanionSettings;
import com.fiskmods.heroes.common.data.var.Vars;
import com.fiskmods.heroes.common.hero.HeroIteration;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Dev-only visual check (singleplayer): lines up {@link #PER_PAGE} heroes in front of the player, page by page, and
 * asks
 * the client to screenshot each page ({@link #takeShotRequest}). Heropack heroes come first. Writes
 * {@code fiskcompanions-gallery.txt} mapping screenshot names to hero keys, then runs {@code onDone}.
 */
public final class Gallery {

    private static final int PER_PAGE = 5;
    private static final boolean SHOW_GALLERY = Boolean.getBoolean("fiskcompanions.gallery");
    /** The "dimensions" suite: only the Nether/End tests and the flight probe. Otherwise everything but those. */
    private final boolean dimensionsOnly;
    private boolean dimensionTests;
    private static final int PAGE_TICKS = 80;
    private static final int SHOT_AT = 70;

    /** Screenshot name the client should save next; set on the server thread, cleared on the client thread. */
    private static volatile String shotRequest;
    /** Configurator test: entity the client should open the GUI for, and the hero key it should apply. */
    private static volatile int guiEntity = -1;
    private static volatile String guiKey;
    private static volatile String guiPreviewKey;
    /** Library skin the client picks in the skin browser, and whether it then arrived on the client's character. */
    public static final BaseSkin GUI_SKIN = BaseSkin.byName("heroes/batman");
    public static volatile boolean clientSawSkin;
    private final List<EntityFiskHero> fliers = new ArrayList<>();
    private int flightTicks = -1;
    private EntityFiskHero flightDummy;
    private final List<EntityFiskHero> racers = new ArrayList<>();
    private final java.util.Map<EntityFiskHero, Integer> arrivals = new java.util.HashMap<>();
    private EntityFiskHero raceDummy;
    private int raceTicks = -1;
    private static volatile boolean spawnerRequest;
    private static volatile boolean removeAllRequest;
    private int removeAllTicks = -1;
    private int spawnerTicks = -1;
    private int spawnerBefore;

    private EntityFiskHero guiMob;
    private String guiExpected;
    private int guiTicks = -1;

    private final MinecraftServer server;
    private final WorldServer world;
    private final List<HeroIteration> heroes;
    private final Runnable onDone;
    private final List<String> index = new ArrayList<>();
    private final List<EntityFiskHero> shown = new ArrayList<>();
    private EntityPlayerMP player;
    private int waitTicks;
    private int page = -1;
    private int ticks;
    private double cx, cy, cz;

    private Gallery(MinecraftServer server, boolean dimensionsOnly, Runnable onDone) {
        this.dimensionsOnly = dimensionsOnly;
        this.server = server;
        this.world = server.worldServerForDimension(0);
        this.onDone = onDone;
        this.heroes = FiskBridge.testIterations();
        heroes.sort(Comparator.comparing((HeroIteration i) -> "fiskheroes".equals(FiskBridge.domain(i))));
    }

    static void start(MinecraftServer server, boolean dimensionsOnly, Runnable onDone) {
        FMLCommonHandler.instance()
            .bus()
            .register(new Gallery(server, dimensionsOnly, onDone));
    }

    /** Client side: entity id to open the configurator for, or -1. */
    public static int takeGuiRequest() {
        int id = guiEntity;
        guiEntity = -1;
        return id;
    }

    public static String guiTestKey() {
        return guiKey;
    }

    /** Suit the client selects in the configurator to check that the preview follows the selection. */
    public static String guiPreviewKey() {
        return guiPreviewKey;
    }

    /** Client side: true once when the client should drive the spawner menu test. */
    public static boolean takeRemoveAllRequest() {
        boolean b = removeAllRequest;
        removeAllRequest = false;
        return b;
    }

    public static boolean takeSpawnerRequest() {
        boolean b = spawnerRequest;
        spawnerRequest = false;
        return b;
    }

    /** Asks the client to save a screenshot with this name at its next tick (other dev tests use it too). */
    public static void requestShot(String name) {
        shotRequest = name;
    }

    public static String takeShotRequest() {
        String s = shotRequest;
        shotRequest = null;
        return s;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (player == null) {
            if (world.playerEntities.isEmpty() || ++waitTicks < 60) {
                return;
            }
            setUp((EntityPlayerMP) world.playerEntities.get(0));
            return;
        }
        if (dimensionTests) {
            return; // DimensionTests ticks itself and calls finish()
        }
        if (dimensionsOnly) {
            startDimensionTests();
            return;
        }
        // Superflat slimes lure the characters under test away and leave slimeballs behind.
        for (Object o : new ArrayList<Object>(world.loadedEntityList)) {
            if (o instanceof net.minecraft.entity.monster.IMob) ((Entity) o).setDead();
        }
        if (guiTicks >= 0) {
            tickGuiTest();
            return;
        }
        if (flightTicks >= 0) {
            tickFlightTest();
            return;
        }
        if (raceTicks >= 0) {
            tickRace();
            return;
        }
        if (weaponsTicks >= 0) {
            tickWeaponsTest();
            return;
        }
        if (spawnerTicks >= 0) {
            tickSpawnerTest();
            return;
        }
        if (removeAllTicks >= 0) {
            tickRemoveAllTest();
            return;
        }
        if (!SHOW_GALLERY && page < 0) {
            page = Integer.MAX_VALUE / 2; // screenshot gallery is opt-in (-PfcGallery); go straight to the checks
            startGuiTest();
            return;
        }
        if (page < 0 || ++ticks >= PAGE_TICKS) {
            nextPage();
            return;
        }
        pinHeroes();
        if (ticks == SHOT_AT) {
            shotRequest = String.format("fc-gallery-%03d", page);
            for (EntityFiskHero mob : shown) {
                FiskCompanions.LOG.info("[gallery] server {} {}", mob.getHeroKey(), FiskBridge.debugState(mob));
            }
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
        FiskCompanions.LOG.info("[gallery] {} hero iterations, {} per screenshot", heroes.size(), PER_PAGE);
    }

    private void nextPage() {
        for (EntityFiskHero mob : shown) {
            mob.setDead();
        }
        shown.clear();
        ticks = 0;
        ++page;
        int from = page * PER_PAGE;
        if (from >= heroes.size()) {
            startGuiTest();
            return;
        }
        // Camera 6 blocks south of the row, looking north at it.
        player.playerNetServerHandler.setPlayerLocation(cx, cy, cz + 6.0D, 180.0F, 8.0F);
        StringBuilder line = new StringBuilder(String.format("fc-gallery-%03d.png:", page));
        for (int i = 0; i < PER_PAGE && from + i < heroes.size(); ++i) {
            HeroIteration iter = heroes.get(from + i);
            EntityFiskHero mob = new EntityFiskHero(world);
            mob.setLocationAndAngles(slotX(i), cy, cz, 0.0F, 0.0F);
            mob.setAlignment(Alignment.HERO);
            mob.setSitting(true);
            mob.setHero(iter);
            world.spawnEntityInWorld(mob);
            shown.add(mob);
            line.append(' ')
                .append(FiskBridge.keyOf(iter));
        }
        index.add(line.toString());
    }

    private double slotX(int i) {
        return cx + (i - (PER_PAGE - 1) / 2.0D) * 1.6D;
    }

    /** Hold every hero in place, facing the camera, so the screenshot is a clean line-up. */
    private void pinHeroes() {
        for (int i = 0; i < shown.size(); ++i) {
            EntityFiskHero mob = shown.get(i);
            mob.setAttackTarget(null);
            mob.motionX = mob.motionY = mob.motionZ = 0.0D;
            mob.setPositionAndRotation(slotX(i), cy, cz, 0.0F, 0.0F);
            mob.rotationYawHead = mob.renderYawOffset = 0.0F;
        }
    }

    /** Spawns a hero, hands the player the configurator and asks the client to drive the real GUI. */
    private void startGuiTest() {
        player.playerNetServerHandler.setPlayerLocation(cx, cy, cz + 4.0D, 180.0F, 8.0F);
        player.inventory
            .setInventorySlotContents(player.inventory.currentItem, new ItemStack(CommonProxy.configurator));
        player.inventoryContainer.detectAndSendChanges();
        guiMob = new EntityFiskHero(world);
        guiMob.setLocationAndAngles(cx, cy, cz, 0.0F, 0.0F);
        guiMob.setAlignment(Alignment.HERO);
        guiMob.setSitting(true);
        guiMob.setHero(heroes.get(0));
        world.spawnEntityInWorld(guiMob);
        guiExpected = FiskBridge.keyOf(heroes.get(heroes.size() - 1));
        guiKey = guiExpected;
        guiPreviewKey = firstKeyContaining("iron_man_mk85", "iron_man", "");
        guiTicks = 0;
    }

    private void tickGuiTest() {
        ++guiTicks;
        if (guiTicks == 20) {
            guiEntity = guiMob.getEntityId(); // client opens the GUI, screenshots it, applies after a moment
        } else if (guiTicks > 40) {
            boolean pass = guiExpected.equals(guiMob.getHeroKey()) && guiMob.getAlignment() == Alignment.VILLAIN
                && guiMob.getWornSuit() != null
                && guiMob.getSkin() == GUI_SKIN
                && clientSawSkin;
            // Wait for the client's Apply (its timing depends on when the screen opened), up to 10 seconds.
            if (!pass && guiTicks < 220) {
                return;
            }
            String result = String.format(
                "configurator GUI test: %s (hero=%s alignment=%s skin=%s suit=%s, client saw the skin: %s, expected %s VILLAIN %s)",
                pass ? "PASS" : "FAIL",
                guiMob.getHeroKey(),
                guiMob.getAlignment(),
                guiMob.getSkin(),
                guiMob.getWornSuit() != null,
                clientSawSkin,
                guiExpected,
                GUI_SKIN);
            FiskCompanions.LOG.info("[gallery] {}", result);
            index.add(result);
            NBTTagCompound nbt = new NBTTagCompound();
            guiMob.writeEntityToNBT(nbt);
            EntityFiskHero loaded = new EntityFiskHero(world);
            loaded.readEntityFromNBT(nbt);
            nbt.setString("Skin", "heroes/no_such_skin");
            EntityFiskHero unknown = new EntityFiskHero(world);
            unknown.readEntityFromNBT(nbt);
            String saved = String.format(
                "skin saved with the character: %s (loaded %s, a missing one gives %s)",
                loaded.getSkin() == GUI_SKIN && unknown.getSkin() == BaseSkin.PLAYER ? "PASS" : "FAIL",
                loaded.getSkin(),
                unknown.getSkin());
            FiskCompanions.LOG.info("[gallery] {}", saved);
            index.add(saved);
            guiMob.setDead();
            guiTicks = -1;
            startFlightTest();
        }
    }

    private String firstKeyContaining(String... parts) {
        for (String part : parts) {
            for (HeroIteration iter : heroes) {
                if (FiskBridge.keyOf(iter)
                    .contains(part)) {
                    return FiskBridge.keyOf(iter);
                }
            }
        }
        return FiskBridge.keyOf(heroes.get(0));
    }

    /**
     * Flight pose check, seen side-on: a villain dummy is held in the air in front of the camera and flying heroes
     * take off to one side and fly across the view to attack it (boost pose on the way, hover-fighting on arrival).
     */
    private void startFlightTest() {
        player.capabilities.isFlying = true;
        player.sendPlayerAbilities();
        flightDummy = new EntityFiskHero(world);
        flightDummy.setLocationAndAngles(cx - 2.0D, cy + 6.0D, cz, 0.0F, 0.0F);
        flightDummy.setAlignment(Alignment.VILLAIN);
        flightDummy.setSitting(true);
        flightDummy.setHero(heroes.get(0));
        world.spawnEntityInWorld(flightDummy);
        String[] wanted = { "iron_man_mk85", "secretheroes:homelander", "martian_manhunter", "vision",
            "fiskheroes:atom", "anti_monitor" };
        int i = 0;
        for (String part : wanted) {
            for (HeroIteration iter : heroes) {
                if (FiskBridge.keyOf(iter)
                    .contains(part) && FiskBridge.canFly(iter)) {
                    EntityFiskHero mob = new EntityFiskHero(world);
                    mob.setLocationAndAngles(cx - 5.0D + i * 1.5D, cy, cz - 22.0D, 0.0F, 0.0F);
                    mob.setAlignment(Alignment.HERO);
                    mob.setHero(iter);
                    world.spawnEntityInWorld(mob);
                    fliers.add(mob);
                    ++i;
                    break;
                }
            }
        }
        index.add("flight test: " + fliers.size() + " fliers");
        flightTicks = 0;
    }

    private void tickFlightTest() {
        ++flightTicks;
        // Camera 10 blocks east of the dummy at the same height, looking west: the fliers cross the view from the
        // right.
        player.playerNetServerHandler.setPlayerLocation(cx + 8.0D, cy + 5.0D, cz, 90.0F, 5.0F);
        flightDummy.setPositionAndRotation(cx - 2.0D, cy + 6.0D, cz, 90.0F, 0.0F);
        flightDummy.motionX = flightDummy.motionY = flightDummy.motionZ = 0.0D;
        flightDummy.setHealth(flightDummy.getMaxHealth());
        flightDummy.setAttackTarget(null);
        if (flightTicks == 25 || flightTicks == 35 || flightTicks == 45) {
            shotRequest = "fc-flight-" + flightTicks;
            for (EntityFiskHero mob : fliers) {
                FiskCompanions.LOG.info(
                    "[gallery] flight {} flying={} sprinting={} y={} distToTarget={} speed={} top speed={}/{} scale={}",
                    mob.getHeroKey(),
                    mob.getFlight()
                        .isFlying(),
                    mob.isSprinting(),
                    String.format("%.1f", mob.posY),
                    String.format("%.1f", mob.getDistanceToEntity(flightDummy)),
                    String.format("%.2f", Math.sqrt(mob.motionX * mob.motionX + mob.motionZ * mob.motionZ)),
                    String.format(
                        "%.2f",
                        mob.getFlight()
                            .flightSpeed(false)),
                    String.format(
                        "%.2f",
                        mob.getFlight()
                            .flightSpeed(true)),
                    String.format("%.2f", Vars.SCALE.get(mob)));
            }
        } else if (flightTicks == 100) {
            shotRequest = "fc-flight-arrived";
        } else if (flightTicks >= 120) {
            for (EntityFiskHero mob : fliers) {
                mob.setDead();
            }
            fliers.clear();
            flightDummy.setDead();
            flightTicks = -1;
            startRace();
        }
    }

    /**
     * Super speed check: speedsters and one normal hero race 60 blocks to a villain dummy pinned on the ground. Logs
     * each racer's top speed level and arrival tick; screenshots from the side catch the speed trails.
     */
    private void startRace() {
        raceDummy = new EntityFiskHero(world);
        raceDummy.setLocationAndAngles(cx, cy, cz - 18.0D, 0.0F, 0.0F);
        raceDummy.setAlignment(Alignment.VILLAIN);
        raceDummy.setSitting(true);
        raceDummy.setHero(heroes.get(0));
        world.spawnEntityInWorld(raceDummy);
        String[] wanted = { "fiskheroes:the_flash", "fiskheroes:reverse_flash", "fiskheroes:zoom",
            "secretheroes:impulse", "fiskheroes:godspeed", "fiskheroes:captain_america" };
        int i = 0;
        for (String part : wanted) {
            for (HeroIteration iter : heroes) {
                if (FiskBridge.keyOf(iter)
                    .startsWith(part)) {
                    EntityFiskHero mob = new EntityFiskHero(world);
                    mob.setLocationAndAngles(cx - 5.0D + i * 2.0D, cy, cz + 10.0D, 180.0F, 0.0F);
                    mob.setAlignment(Alignment.HERO);
                    mob.setHero(iter);
                    world.spawnEntityInWorld(mob);
                    racers.add(mob);
                    ++i;
                    break;
                }
            }
        }
        raceTicks = 0;
    }

    private final List<EntityFiskHero> gunners = new ArrayList<>();
    private EntityFiskHero weaponsDummy;
    private int weaponsTicks = -1;

    /** Green Arrow's bow and Captain America's shield throw against a villain dummy pinned 12 blocks away. */
    private void startWeaponsTest() {
        weaponsDummy = new EntityFiskHero(world);
        weaponsDummy.setLocationAndAngles(cx, cy, cz - 12.0D, 0.0F, 0.0F);
        weaponsDummy.setAlignment(Alignment.VILLAIN);
        weaponsDummy.setSitting(true);
        weaponsDummy.setHero(heroes.get(0));
        world.spawnEntityInWorld(weaponsDummy);
        int i = 0;
        for (String key : new String[] { "fiskheroes:green_arrow", "fiskheroes:captain_america" }) {
            HeroIteration iter = FiskBridge.lookup(key);
            if (iter == null) continue;
            EntityFiskHero mob = new EntityFiskHero(world);
            mob.setLocationAndAngles(cx - 2.0D + i * 4.0D, cy, cz, 180.0F, 0.0F);
            mob.setAlignment(Alignment.HERO);
            mob.setSitting(true); // stand and shoot/throw: stay at range
            mob.setHero(iter);
            world.spawnEntityInWorld(mob);
            gunners.add(mob);
            ++i;
        }
        HeroIteration cap = FiskBridge.lookup("fiskheroes:captain_america");
        if (cap != null) {
            EntityFiskHero b = new EntityFiskHero(world);
            b.setLocationAndAngles(cx + 8.0D, cy, cz - 10.0D, 270.0F, 0.0F);
            b.setAlignment(Alignment.HERO);
            b.setSitting(true);
            b.setHero(cap);
            world.spawnEntityInWorld(b);
            blockers.add(b);
        }
        weaponsTicks = 0;
    }

    private final List<EntityFiskHero> blockers = new ArrayList<>();

    private void tickWeaponsTest() {
        ++weaponsTicks;
        weaponsDummy.setPositionAndRotation(cx, cy, cz - 12.0D, 0.0F, 0.0F);
        weaponsDummy.motionX = weaponsDummy.motionY = weaponsDummy.motionZ = 0.0D;
        weaponsDummy.setHealth(weaponsDummy.getMaxHealth());
        weaponsDummy.setAttackTarget(null);
        for (int i = 0; i < gunners.size(); ++i) {
            EntityFiskHero mob = gunners.get(i);
            mob.setPositionAndRotation(cx - 2.0D + i * 4.0D, cy, cz, 180.0F, 0.0F); // keep them at range
            mob.setAttackTarget(weaponsDummy);
        }
        for (EntityFiskHero b : blockers) {
            // Captain America holding his shield up, facing the camera, for the blocking-pose screenshots. Kept (and
            // the cameras below) clear of the shield-throw lane: a thrown shield hitting the player drops as an item.
            b.setPositionAndRotation(cx + 8.0D, cy, cz - 10.0D, 270.0F, 0.0F);
            b.rotationYawHead = b.renderYawOffset = 270.0F;
            b.getShield()
                .forceBlockForTest();
        }
        if (weaponsTicks == 25) {
            player.playerNetServerHandler.setPlayerLocation(cx + 8.0D, cy + 2.0D, cz - 6.0D, 90.0F, 5.0F);
            shotRequest = "fc-weapons";
        }
        // Teleport a few ticks before each shot so the client has the new view when the screenshot is taken.
        if (weaponsTicks == 32) {
            player.playerNetServerHandler.setPlayerLocation(cx + 11.0D, cy + 0.3D, cz - 10.0D, 90.0F, 0.0F);
        }
        if (weaponsTicks == 37) {
            shotRequest = "fc-shield-block-front";
        }
        if (weaponsTicks == 42) {
            player.playerNetServerHandler.setPlayerLocation(cx + 11.0D, cy + 0.5D, cz - 8.0D, 135.0F, 5.0F);
        }
        if (weaponsTicks == 47) {
            shotRequest = "fc-shield-block-side";
        }
        if (weaponsTicks == 52) {
            player.playerNetServerHandler.setPlayerLocation(cx + 5.5D, cy + 0.5D, cz - 8.5D, 240.0F, 5.0F);
        }
        if (weaponsTicks == 57) {
            shotRequest = "fc-shield-block-back";
        }
        // Up to 3 s more for a shield that is still in the air.
        boolean inFlight = gunners.stream()
            .anyMatch(m -> m.getHeldItem() == null);
        if (weaponsTicks < 140 || inFlight && weaponsTicks < 200) {
            return;
        }
        for (EntityFiskHero mob : gunners) {
            java.util.Map<String, Integer> usage = mob.getPowers()
                .getUsage();
            boolean archer = mob.getHeroKey()
                .contains("green_arrow");
            boolean used = archer ? usage.keySet()
                .stream()
                .anyMatch(k -> k.startsWith("bow:")) : usage.containsKey("shield_throw");
            boolean armed = mob.getHeldItem() != null; // shield caught back / bow still in hand
            String result = String.format(
                "weapons test [%s]: %s (uses=%s, holding=%s)",
                archer ? "bow" : "shield throw",
                used && armed ? "PASS" : "FAIL",
                usage,
                mob.getHeldItem() != null ? mob.getHeldItem()
                    .getUnlocalizedName() : "nothing");
            FiskCompanions.LOG.info("[gallery] {}", result);
            index.add(result);
            mob.setDead();
        }
        int dropped = 0;
        List<String> names = new ArrayList<>();
        for (Object o : world.loadedEntityList) {
            if (o instanceof net.minecraft.entity.item.EntityItem) {
                ++dropped;
                ItemStack st = ((net.minecraft.entity.item.EntityItem) o).getEntityItem();
                names.add(st != null ? st.getUnlocalizedName() : "?");
            }
        }
        String drops = String.format(
            "weapons test [no free items dropped]: %s (%d item entities %s)",
            dropped == 0 ? "PASS" : "FAIL",
            dropped,
            names);
        FiskCompanions.LOG.info("[gallery] {}", drops);
        index.add(drops);
        gunners.clear();
        for (EntityFiskHero b : blockers) {
            b.setDead();
        }
        blockers.clear();
        weaponsDummy.setDead();
        weaponsTicks = -1;
        startSpawnerTest();
    }

    private void tickRace() {
        ++raceTicks;
        player.playerNetServerHandler.setPlayerLocation(cx + 14.0D, cy + 3.0D, cz - 4.0D, 90.0F, 10.0F);
        raceDummy.setPositionAndRotation(cx, cy, cz - 18.0D, 0.0F, 0.0F);
        raceDummy.motionX = raceDummy.motionY = raceDummy.motionZ = 0.0D;
        raceDummy.setHealth(raceDummy.getMaxHealth());
        raceDummy.setAttackTarget(null);
        for (EntityFiskHero mob : racers) {
            if (!arrivals.containsKey(mob) && mob.getDistanceToEntity(raceDummy) <= 3.5D) {
                arrivals.put(mob, raceTicks);
            }
        }
        if (raceTicks == 8 || raceTicks == 14) {
            shotRequest = "fc-race-" + raceTicks;
        }
        if (raceTicks % 5 == 0 && raceTicks <= 30) {
            for (EntityFiskHero mob : racers) {
                FiskCompanions.LOG.info(
                    "[gallery] race t={} {} speeding={} level={}/{} pos=({}, {}, {}) dist={} moveSpeed={}",
                    raceTicks,
                    mob.getHeroKey(),
                    mob.getSpeed()
                        .isSpeeding(),
                    Vars.SPEED.get(mob),
                    mob.getSpeed()
                        .maxLevel(),
                    String.format("%.1f", mob.posX),
                    String.format("%.1f", mob.posY),
                    String.format("%.1f", mob.posZ),
                    String.format("%.1f", mob.getDistanceToEntity(raceDummy)),
                    String.format(
                        "%.3f",
                        mob.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.movementSpeed)
                            .getAttributeValue()));
            }
        }
        if (raceTicks >= 300 || arrivals.size() == racers.size()) {
            for (EntityFiskHero mob : racers) {
                String line = String.format(
                    "race: %s arrived after %s ticks",
                    mob.getHeroKey(),
                    arrivals.containsKey(mob) ? String.valueOf(arrivals.get(mob)) : "never");
                FiskCompanions.LOG.info("[gallery] {}", line);
                index.add(line);
                mob.setDead();
            }
            racers.clear();
            raceDummy.setDead();
            raceTicks = -1;
            player.capabilities.isFlying = false;
            player.sendPlayerAbilities();
            startWeaponsTest();
        }
    }

    /**
     * Spawner menu check: the client opens the real menu, screenshots its tabs and presses "Spawn squad: Avengers";
     * the server then counts the characters that appeared.
     */
    private void startSpawnerTest() {
        player.playerNetServerHandler.setPlayerLocation(cx, cy, cz + 6.0D, 180.0F, 15.0F);
        player.inventory
            .setInventorySlotContents(player.inventory.currentItem, new ItemStack(CommonProxy.configurator));
        player.inventoryContainer.detectAndSendChanges();
        CommonProxy.network.sendTo(PacketSettingsSync.of(player), player);
        spawnerBefore = countCharacters();
        spawnerRequest = true;
        spawnerTicks = 0;
    }

    private int countCharacters() {
        int n = 0;
        for (Object o : world.loadedEntityList) {
            if (o instanceof EntityFiskHero && ((EntityFiskHero) o).isEntityAlive()) ++n;
        }
        return n;
    }

    private void tickSpawnerTest() {
        if (++spawnerTicks < 120) {
            return;
        }
        int expected = 0;
        for (String key : AVENGERS) {
            if (FiskBridge.lookup(key) != null) ++expected;
        }
        int spawned = countCharacters() - spawnerBefore;
        int playerSkins = 0;
        for (Object o : world.loadedEntityList) {
            if (o instanceof EntityFiskHero && ((EntityFiskHero) o).getSkin() == BaseSkin.PLAYER
                && player.getCommandSenderName()
                    .equals(((EntityFiskHero) o).getSkinPlayer())) {
                ++playerSkins;
            }
        }
        index.add("spawned squad with the spawner's player skin: " + playerSkins + "/" + spawned);
        FiskCompanions.LOG
            .info("[gallery] squad skins: {}/{} use {}'s skin", playerSkins, spawned, player.getCommandSenderName());
        String result = String.format(
            "spawner squad test: %s (spawned %d, Avengers members installed %d)",
            spawned == expected && expected > 0 ? "PASS" : "FAIL",
            spawned,
            expected);
        FiskCompanions.LOG.info("[gallery] {}", result);
        index.add(result);
        spawnerTicks = -1;
        // Next: Remove all, pressed (twice, to confirm) in the real menu.
        removeAllRequest = true;
        removeAllTicks = 0;
    }

    private void tickRemoveAllTest() {
        if (++removeAllTicks < 60) {
            return;
        }
        int left = countCharacters();
        String result = String.format("remove all test: %s (%d characters left)", left == 0 ? "PASS" : "FAIL", left);
        FiskCompanions.LOG.info("[gallery] {}", result);
        index.add(result);
        for (Object o : new ArrayList<Object>(world.loadedEntityList)) {
            if (o instanceof EntityFiskHero) ((EntityFiskHero) o).setDead();
        }
        removeAllTicks = -1;
        friendlyFireTest();
        shieldTest();
        creeperTest();
        finish();
    }

    private void startDimensionTests() {
        dimensionTests = true;
        DimensionTests.start(server, player, heroes, index::add, this::finish);
    }

    private static final String[] AVENGERS = { "fiskheroes:iron_man", "fiskheroes:captain_america",
        "fiskheroes:ant_man", "fiskheroes:black_panther", "fiskheroes:vision", "fiskheroes:falcon",
        "fiskheroes:spider_man", "fiskheroes:doctor_strange" };

    /** All four friendly-fire rule combinations, checked by direct hits on the server. */
    private void friendlyFireTest() {
        CompanionSettings rules = CompanionSettings.get(world);
        boolean savedFight = rules.fightBackPlayers, savedAlly = rules.allyFriendlyFire;
        player.setGameType(net.minecraft.world.WorldSettings.GameType.SURVIVAL);
        // Superflat slimes are hostile: an unowned hero would rightly target one instead of the attacker under test.
        for (Object o : new java.util.ArrayList<>(world.loadedEntityList)) {
            if (o instanceof net.minecraft.entity.monster.IMob) {
                ((Entity) o).setDead();
            }
        }
        String[] names = { "ally fire OFF: no damage", "ally fire ON: damage + retaliation",
            "fight back OFF: no retaliation", "fight back ON: retaliation",
            "fight back OFF, hit by owner: no retaliation" };
        for (int c = 0; c < 5; ++c) {
            rules.set(c == 3, c == 1);
            EntityFiskHero a = testMob(-2.0D), b = testMob(2.0D);
            if (c == 4) {
                b.setOwnerId(player.getUniqueID());
            }
            float before = b.getHealth();
            if (c < 2) {
                b.hurtResistantTime = 0;
                b.attackEntityFrom(DamageSource.causeMobDamage(a), 4.0F);
            } else {
                b.hurtResistantTime = 0;
                b.attackEntityFrom(DamageSource.causePlayerDamage(player), 4.0F);
            }
            boolean hurt = b.getHealth() < before;
            // Revenge targeting happens in the target AI on later ticks (every 3rd update), not in the hit itself.
            for (int t = 0; t < 12; ++t) {
                b.targetTasks.onUpdateTasks();
            }
            Entity target = b.getAttackTarget();
            boolean pass;
            switch (c) {
                case 0:
                    pass = !hurt && target == null;
                    break;
                case 1:
                    pass = hurt && target == a;
                    break;
                case 2:
                case 4:
                    pass = hurt && target != player;
                    break;
                default:
                    pass = hurt && target == player;
                    break;
            }
            String result = String.format(
                "friendly fire test [%s]: %s (hurt=%s target=%s)",
                names[c],
                pass ? "PASS" : "FAIL",
                hurt,
                target == null ? "none"
                    : target == player ? "player"
                        : target == a ? "ally"
                            : "other:" + target.getClass()
                                .getSimpleName());
            FiskCompanions.LOG.info("[gallery] {}", result);
            index.add(result);
            a.setDead();
            b.setDead();
        }
        rules.set(savedFight, savedAlly);
        player.setGameType(net.minecraft.world.WorldSettings.GameType.CREATIVE);
    }

    /**
     * Shield blocks: Iron Man Mk50 (suit nanite shield, blocked by Fisk's own handler) and Captain America (item
     * shield, blocked by our port). A zombie in front hits once, the character raises its shield, the second hit must
     * do no damage.
     */
    private void shieldTest() {
        String[] keys = { "fiskheroes:iron_man_mk50", "fiskheroes:captain_america" };
        for (String key : keys) {
            HeroIteration iter = FiskBridge.lookup(key);
            if (iter == null) {
                continue;
            }
            EntityFiskHero mob = new EntityFiskHero(world);
            mob.setLocationAndAngles(cx, cy, cz - 40.0D, 0.0F, 0.0F);
            mob.setAlignment(Alignment.HERO);
            mob.setSitting(true);
            mob.setHero(iter);
            world.spawnEntityInWorld(mob);
            for (int t = 0; t < 45; ++t) {
                ++mob.ticksExisted; // the world tick does this, onUpdate doesn't
                mob.onUpdate(); // suit up (Mk50 nanites) and take the shield in hand (Captain America)
            }
            // Only now: with an opponent in sight he may already have thrown his shield at it.
            net.minecraft.entity.monster.EntityZombie zombie = new net.minecraft.entity.monster.EntityZombie(world);
            zombie.setLocationAndAngles(cx, cy, cz - 38.0D, 180.0F, 0.0F); // 2 blocks in front (mob faces +Z)
            world.spawnEntityInWorld(zombie);
            mob.hurtResistantTime = 0;
            mob.getCombat()
                .surelyGuardForTest();
            mob.attackEntityFrom(DamageSource.causeMobDamage(zombie), 4.0F);
            // The slowest reaction and a moment to raise it. Hit while it is up: a short guard may be over by the end.
            for (int t = 0; t < 15 && !mob.getShield()
                .isBlocking(); ++t) {
                ++mob.ticksExisted;
                mob.onUpdate(); // raises the shield and turns to the attacker
            }
            boolean raised = mob.getShield()
                .isBlocking();
            mob.hurtResistantTime = 0;
            float before = mob.getHealth();
            mob.attackEntityFrom(DamageSource.causeMobDamage(zombie), 4.0F);
            boolean blocked = mob.getHealth() >= before;
            boolean pass = raised && blocked;
            String result = String.format(
                "shield test [%s]: %s (raised=%s blocked=%s held=%s uses=%s)",
                key,
                pass ? "PASS" : "FAIL",
                raised,
                blocked,
                mob.getHeldItem() != null ? mob.getHeldItem()
                    .getUnlocalizedName() : "-",
                mob.getPowers()
                    .getUsage());
            FiskCompanions.LOG.info("[gallery] {}", result);
            index.add(result);
            zombie.setDead();
            mob.setDead();
        }
    }

    /** Heroes fight creepers (vanilla mobs never target them): unowned, and guarding an owner. */
    private void creeperTest() {
        for (boolean owned : new boolean[] { false, true }) {
            EntityFiskHero mob = new EntityFiskHero(world);
            mob.setLocationAndAngles(player.posX + 2.0D, player.posY, player.posZ, 0.0F, 0.0F);
            mob.setAlignment(Alignment.HERO);
            mob.setHero(heroes.get(0));
            if (owned) {
                mob.setOwnerId(player.getUniqueID());
            }
            world.spawnEntityInWorld(mob);
            net.minecraft.entity.monster.EntityCreeper creeper = new net.minecraft.entity.monster.EntityCreeper(world);
            creeper.setLocationAndAngles(player.posX + 2.0D, player.posY, player.posZ + 4.0D, 0.0F, 0.0F);
            world.spawnEntityInWorld(creeper);
            for (int t = 0; t < 600 && mob.getAttackTarget() != creeper; ++t) {
                mob.targetTasks.onUpdateTasks(); // the guard task looks only now and then (1 in 10)
            }
            boolean pass = mob.getAttackTarget() == creeper;
            String result = String.format(
                "creeper test [%s]: %s (target=%s)",
                owned ? "guarding owner" : "unowned",
                pass ? "PASS" : "FAIL",
                mob.getAttackTarget() == null ? "none"
                    : mob.getAttackTarget()
                        .getClass()
                        .getSimpleName());
            FiskCompanions.LOG.info("[gallery] {}", result);
            index.add(result);
            creeper.setDead();
            mob.setDead();
        }
    }

    private EntityFiskHero testMob(double dx) {
        EntityFiskHero mob = new EntityFiskHero(world);
        mob.setLocationAndAngles(cx + dx, cy, cz - 30.0D, 0.0F, 0.0F);
        mob.setAlignment(Alignment.HERO);
        mob.setSitting(true);
        mob.setHero(heroes.get(0));
        world.spawnEntityInWorld(mob);
        return mob;
    }

    private void finish() {
        FMLCommonHandler.instance()
            .bus()
            .unregister(this);
        File out = server.getFile(dimensionsOnly ? "fiskcompanions-dimensions.txt" : "fiskcompanions-gallery.txt");
        try {
            Files.write(out.toPath(), index, StandardCharsets.UTF_8);
        } catch (IOException e) {
            FiskCompanions.LOG.error("[gallery] could not write {}", out, e);
        }
        FiskCompanions.LOG.info("[gallery] done: {} pages", page);
        onDone.run();
    }
}
