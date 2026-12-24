package com.dchebakov.fiskcompanions.debug;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.DamageSource;
import net.minecraft.world.WorldServer;

import com.dchebakov.fiskcompanions.CommonProxy;
import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.Alignment;
import com.dchebakov.fiskcompanions.entity.BaseSkin;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.dchebakov.fiskcompanions.network.PacketSettingsSync;
import com.dchebakov.fiskcompanions.world.CharacterRoster;
import com.dchebakov.fiskcompanions.world.CompanionSettings;
import com.dchebakov.fiskcompanions.world.Spawning;
import com.fiskmods.heroes.common.hero.HeroIteration;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Dev-only check of the character list, random spawns and suit drops ({@code -PfcSelftest -PfcRosterTest}). Also
 * exports every loaded suit to {@code fiskcompanions-roster.tsv}, the source for {@code characters.json}. Writes
 * {@code fiskcompanions-rostertest.txt} and closes the client.
 */
public final class RosterTest {

    public static final boolean ENABLED = Boolean.getBoolean("fiskcompanions.rostertest");
    public static final int GROUP = 8;
    private static final int TIMEOUT = 400;
    private static final String SUIT = "fiskheroes:captain_america";

    /** 1 = slider, 2 = random heroes, 3 = random villains; read on the client thread. */
    private static volatile int clientRequest;
    /** Degrees the previewed character turned when dragged with the gear popup open; set on the client thread. */
    static volatile float popupTurn;
    /** What the slider showed after each drag, added on the client thread. */
    public static final List<Integer> sliderValues = Collections.synchronizedList(new ArrayList<>());

    private final MinecraftServer server;
    private final WorldServer world;
    private final List<String> report = new ArrayList<>();
    private final Set<Integer> seenSettings = new HashSet<>();
    private CharacterRoster roster;
    private EntityPlayerMP player;
    private int waitTicks, ticks, phase;

    private RosterTest(MinecraftServer server) {
        this.server = server;
        this.world = server.worldServerForDimension(0);
    }

    public static void start(MinecraftServer server) {
        FMLCommonHandler.instance()
            .bus()
            .register(new RosterTest(server));
    }

    public static int takeClientRequest() {
        int r = clientRequest;
        clientRequest = 0;
        return r;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || phase > 3) {
            return;
        }
        if (player == null) {
            if (world.playerEntities.isEmpty() || ++waitTicks < 60) {
                return;
            }
            player = (EntityPlayerMP) world.playerEntities.get(0);
            world.getGameRules()
                .setOrCreateGameRule("doMobSpawning", "false");
            checkRoster();
            checkDrops();
            player.inventory
                .setInventorySlotContents(player.inventory.currentItem, new ItemStack(CommonProxy.configurator));
            // Right-clicking the tool sends this; without it the client may not change the settings.
            CommonProxy.network.sendTo(PacketSettingsSync.of(player), player);
            request(1);
            return;
        }
        ++ticks;
        if (phase == 1) {
            seenSettings.add(CompanionSettings.get(world).suitDropChance);
            if (sliderValues.size() == 4 && ticks > 170 || ticks > TIMEOUT) {
                List<Integer> v = new ArrayList<>(sliderValues);
                boolean ok = v.size() == 4 && Math.abs(v.get(0) - 50) <= 1
                    && v.get(1) == 100
                    && v.get(2) == 0
                    && Math.abs(v.get(3) - 30) <= 2
                    && seenSettings.containsAll(v)
                    && CompanionSettings.get(world).suitDropChance == v.get(3);
                result(
                    "slider dragged to 50, 100, 0, clicked at 30",
                    ok,
                    "slider " + v + ", server saw " + seenSettings);
                result("character turns with the gear popup open", Math.abs(popupTurn) > 10.0F, popupTurn + " degrees");
                request(2);
            }
        } else {
            List<EntityFiskHero> group = characters();
            if (group.size() >= GROUP && ticks > 20 || ticks > TIMEOUT) {
                checkGroup(phase == 2 ? Alignment.HERO : Alignment.VILLAIN, group);
                if (phase == 2) request(3);
                else finish();
            }
        }
    }

    private void request(int step) {
        phase = step;
        ticks = 0;
        clientRequest = step;
    }

    private void checkRoster() {
        List<HeroIteration> all = FiskBridge.allIterations();
        List<String> lines = new ArrayList<>();
        for (HeroIteration i : all) {
            StringBuilder durability = new StringBuilder();
            for (ItemStack s : i.createArmorStacks()) {
                durability.append(s == null ? "-" : String.valueOf(s.getMaxDamage()))
                    .append(' ');
            }
            lines.add(
                FiskBridge.keyOf(i) + "\t"
                    + FiskBridge.displayName(i)
                    + "\t"
                    + FiskBridge.hasHelmet(i)
                    + "\t"
                    + i.hero.isHidden()
                    + "\t"
                    + durability);
        }
        write("fiskcompanions-roster.tsv", lines);

        roster = new CharacterRoster(all);
        List<String> heroes = roster.names(Alignment.HERO), villains = roster.names(Alignment.VILLAIN);
        result(
            "every visible suit is known",
            roster.unknownSuits()
                .isEmpty(),
            all.size() + " suits, "
                + heroes.size()
                + " heroes, "
                + villains.size()
                + " villains, unknown "
                + roster.unknownSuits());

        Random rand = new Random(1L);
        for (Alignment side : Alignment.values()) {
            Map<String, Integer> counts = new HashMap<>();
            int repeats = 0;
            String last = null;
            for (int i = 0; i < 20000; ++i) {
                CharacterRoster.Pick p = roster.pick(side, 1, rand, last)
                    .get(0);
                if (p.character.equals(last)) ++repeats;
                last = p.character;
                counts.merge(last, 1, Integer::sum);
            }
            List<String> names = roster.names(side);
            double mean = 20000.0D / names.size();
            int min = Collections.min(counts.values()), max = Collections.max(counts.values());
            result(
                "20000 random picks, " + side,
                counts.keySet()
                    .equals(new HashSet<>(names)) && repeats == 0
                    && min > mean * 0.5D
                    && max < mean * 1.5D,
                String.format("%d characters, %d-%d picks each, %d repeats", counts.size(), min, max, repeats));
        }
        String[] onlyHeroes = { "The Flash", "Spider-Man", "Iron Man" };
        String[] onlyVillains = { "Doctor Octopus", "Deathstroke", "Reverse-Flash", "Zoom" };
        result(
            "sides",
            heroes.containsAll(Arrays.asList(onlyHeroes)) && villains.containsAll(Arrays.asList(onlyVillains))
                && Collections.disjoint(villains, Arrays.asList(onlyHeroes))
                && Collections.disjoint(heroes, Arrays.asList(onlyVillains))
                && heroes.contains("Deadpool")
                && villains.contains("Deadpool"),
            String.join("/", onlyHeroes) + " vs " + String.join("/", onlyVillains) + ", Deadpool on both");
    }

    /** Kills characters with a Looting III sword at 0, 50 and 100% and counts what lands on the ground. */
    private void checkDrops() {
        ItemStack sword = new ItemStack(Items.diamond_sword);
        sword.addEnchantment(Enchantment.looting, 3);
        player.inventory.setInventorySlotContents(player.inventory.currentItem, sword);
        CompanionSettings s = CompanionSettings.get(world);
        result("off by default", s.suitDropChance == 0, "chance " + s.suitDropChance);
        for (int chance : new int[] { 0, 50, 100 }) {
            int kills = 200, dead = 0, drops = 0, partial = 0;
            int minWear = 100, maxWear = 0;
            Set<Integer> wears = new HashSet<>();
            for (int i = 0; i < kills; ++i) {
                EntityFiskHero e = spawn(i % 2 == 0 ? Alignment.HERO : Alignment.VILLAIN);
                e.setSuitDropChance(chance);
                e.attackEntityFrom(DamageSource.causePlayerDamage(player), 100000.0F);
                if (!e.isEntityAlive()) ++dead;
                List<EntityItem> items = items();
                if (!items.isEmpty()) ++drops;
                if (!items.isEmpty() && items.size() != 4) ++partial;
                for (EntityItem item : items) {
                    ItemStack stack = item.getEntityItem();
                    int wear = Math.round(stack.getItemDamage() * 100.0F / stack.getMaxDamage());
                    wears.add(wear);
                    minWear = Math.min(minWear, wear);
                    maxWear = Math.max(maxWear, wear);
                    item.setDead();
                    world.removeEntity(item);
                }
                world.removeEntity(e);
            }
            boolean countOk = chance == 50 ? drops > 70 && drops < 130 : drops == kills * chance / 100;
            boolean wearOk = drops == 0 || minWear >= 10 && maxWear <= 40 && wears.size() > 20;
            result(
                "suit drops at " + chance + "%",
                dead == kills && countOk && partial == 0 && wearOk,
                String.format(
                    "%d of %d killed, %d suits dropped, %d incomplete, wear %d-%d%%",
                    dead,
                    kills,
                    drops,
                    partial,
                    minWear,
                    maxWear));
        }
        checkOnlyNewSpawnsDrop(s);
        s.setSuitDropChance(100);
        EntityFiskHero removed = spawn(Alignment.HERO);
        removed.setSuitDropChance(100);
        removed.setDead();
        world.removeEntity(removed);
        boolean removeOk = items().isEmpty();
        NBTTagCompound nbt = new NBTTagCompound();
        s.writeToNBT(nbt);
        CompanionSettings copy = new CompanionSettings();
        copy.readFromNBT(nbt);
        result(
            "Remove all drops nothing, chance is saved",
            removeOk && copy.suitDropChance == 100,
            "saved " + copy.suitDropChance);
        s.setSuitDropChance(0);
    }

    /** Two characters through the real spawn code, one before and one after the slider moves; both die afterwards. */
    private void checkOnlyNewSpawnsDrop(CompanionSettings s) {
        s.setSuitDropChance(0);
        int before = suitsFromSpawnedBefore(s, 100);
        int after = suitsFromSpawnedBefore(s, 0);
        EntityFiskHero saved = spawn(Alignment.HERO), loaded = new EntityFiskHero(world);
        saved.setSuitDropChance(70);
        NBTTagCompound nbt = new NBTTagCompound();
        saved.writeEntityToNBT(nbt);
        loaded.readEntityFromNBT(nbt);
        int kept = loaded.getSuitDropChance();
        nbt.removeTag("SuitDropChance"); // a character from an older version
        loaded.readEntityFromNBT(nbt);
        saved.setDead();
        world.removeEntity(saved);
        result(
            "only characters spawned with the setting drop suits",
            before == 0 && after == 4 && kept == 70 && loaded.getSuitDropChance() == 0,
            String.format(
                "spawned at 0%% then set to 100%%: %d pieces, spawned at 100%% then set to 0%%: %d, saved %d%%, old save %d%%",
                before,
                after,
                kept,
                loaded.getSuitDropChance()));
    }

    /** Spawns a character, changes the setting to {@code then}, kills it; returns how many pieces dropped. */
    private int suitsFromSpawnedBefore(CompanionSettings s, int then) {
        Spawning.spawn(
            player,
            Collections.singletonList(new Spawning.Entry(SUIT, Alignment.VILLAIN, BaseSkin.STEVE)),
            false);
        s.setSuitDropChance(then);
        for (EntityFiskHero e : characters()) {
            e.attackEntityFrom(DamageSource.causePlayerDamage(player), 100000.0F);
            world.removeEntity(e);
        }
        int pieces = 0;
        for (EntityItem item : items()) {
            ++pieces;
            item.setDead();
            world.removeEntity(item);
        }
        return pieces;
    }

    private EntityFiskHero spawn(Alignment side) {
        EntityFiskHero e = new EntityFiskHero(world);
        e.setLocationAndAngles(player.posX + 3.0D, player.posY, player.posZ, 0.0F, 0.0F);
        e.setAlignment(side);
        e.setHero(FiskBridge.lookup(SUIT));
        world.spawnEntityInWorld(e);
        return e;
    }

    private List<EntityItem> items() {
        List<EntityItem> list = new ArrayList<>();
        for (Object o : world.loadedEntityList) {
            if (o instanceof EntityItem && !((Entity) o).isDead) list.add((EntityItem) o);
        }
        return list;
    }

    private List<EntityFiskHero> characters() {
        List<EntityFiskHero> list = new ArrayList<>();
        for (Object o : world.loadedEntityList) {
            if (o instanceof EntityFiskHero && ((EntityFiskHero) o).isEntityAlive()) list.add((EntityFiskHero) o);
        }
        return list;
    }

    /** The menu's Random + Spawn with a count: that many different suits, all of the right side. */
    private void checkGroup(Alignment side, List<EntityFiskHero> group) {
        Set<String> keys = new HashSet<>();
        List<String> names = new ArrayList<>();
        boolean ok = group.size() == GROUP;
        for (EntityFiskHero e : group) {
            HeroIteration suit = FiskBridge.lookup(e.getHeroKey());
            CharacterRoster single = new CharacterRoster(Collections.singletonList(suit));
            ok &= e.getAlignment() == side && !single.names(side)
                .isEmpty();
            keys.addAll(single.names(side));
            names.add(e.getHeroKey());
            e.setDead();
        }
        result("menu: Random + Spawn x" + GROUP + ", " + side, ok && keys.size() == GROUP, names.toString());
    }

    private void result(String name, boolean pass, String details) {
        String line = String.format("roster test [%s]: %s (%s)", name, pass ? "PASS" : "FAIL", details);
        FiskCompanions.LOG.info("[rostertest] {}", line);
        report.add(line);
    }

    private void write(String file, List<String> lines) {
        try {
            Files.write(new File(server.getFile("."), file).toPath(), lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            FiskCompanions.LOG.error("[rostertest] could not write {}", file, e);
        }
    }

    private void finish() {
        phase = 4;
        write("fiskcompanions-rostertest.txt", report);
        FMLCommonHandler.instance()
            .bus()
            .unregister(this);
        TestQueue.done();
    }
}
