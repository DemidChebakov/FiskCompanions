package com.dchebakov.fiskcompanions.debug;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.entity.Entity;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;

import org.lwjgl.input.Mouse;

import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.client.MenuTheme;
import com.dchebakov.fiskcompanions.client.gui.GuiHeroConfigurator;
import com.dchebakov.fiskcompanions.client.gui.GuiHeroSpawner;
import com.dchebakov.fiskcompanions.client.gui.GuiSkinBrowser;
import com.dchebakov.fiskcompanions.client.gui.HeroPreviewCheck;
import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.Alignment;
import com.dchebakov.fiskcompanions.entity.BaseSkin;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.ReflectionHelper;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Dev-only: with {@code -Dfiskcompanions.selftest=true} the client leaves the main menu for a fresh creative superflat
 * world, so {@link SelfTest} runs on the integrated server. Waits for the menu to be on screen for a moment, because
 * the first menu opens before the game has finished initialising.
 */
@SideOnly(Side.CLIENT)
public class ClientSelfTestLauncher {

    private boolean launched;
    private int guiTicks = -1;
    private int spawnerTicks = -1;
    private int removeAllTicks = -1;
    private int menuTicks;

    /** Opens the real configurator for the requested mob, screenshots it, then applies a choice through the GUI. */
    private void driveGuiTest(Minecraft mc) {
        int id = Gallery.takeGuiRequest();
        if (id >= 0) {
            Entity entity = mc.theWorld.getEntityByID(id);
            if (entity instanceof EntityFiskHero) {
                FiskCompanions.proxy.openConfigurator((EntityFiskHero) entity);
                guiTicks = 0;
                guiMobId = id;
            }
            return;
        }
        if (guiTicks >= 100) { // applied: the skin must come back from the server
            Entity entity = mc.theWorld.getEntityByID(guiMobId);
            if (!(entity instanceof EntityFiskHero) || ++guiTicks > 300) guiTicks = -1;
            else if (guiTicks > 120 && ((EntityFiskHero) entity).getSkin() == Gallery.GUI_SKIN) {
                shot(mc, "fc-skin-in-world.png");
                Gallery.clientSawSkin = true;
                guiTicks = -1;
            }
            return;
        }
        if (guiTicks >= 0 && mc.currentScreen instanceof GuiSkinBrowser) {
            driveSkinBrowser(mc, (GuiSkinBrowser) mc.currentScreen);
            return;
        }
        if (guiTicks < 0 || !(mc.currentScreen instanceof GuiHeroConfigurator)) {
            return;
        }
        ++guiTicks;
        GuiHeroConfigurator gui = (GuiHeroConfigurator) mc.currentScreen;
        if (guiTicks == 20) {
            ScreenShotHelper.saveScreenshot(
                mc.mcDataDir,
                "fc-configurator.png",
                mc.displayWidth,
                mc.displayHeight,
                mc.getFramebuffer());
            gui.select(Gallery.guiPreviewKey());
        } else if (guiTicks == 32) {
            ScreenShotHelper.saveScreenshot(
                mc.mcDataDir,
                "fc-configurator-preview.png",
                mc.displayWidth,
                mc.displayHeight,
                mc.getFramebuffer());
        } else if (guiTicks == 34) {
            checkSkinFiles(mc);
            skinBefore = gui.skinForTest();
            gui.browseForTest();
        } else if (guiTicks == 51) {
            check("skin browser: Back changes nothing", gui.skinForTest() == skinBefore, gui.skinForTest() + "");
            gui.browseForTest();
        } else if (guiTicks == 65) {
            check("skin browser: Use skin", gui.skinForTest() == Gallery.GUI_SKIN, gui.skinForTest() + "");
            shot(mc, "fc-configurator-skin.png");
            gui.selectAndApply(Gallery.guiTestKey(), Alignment.VILLAIN, false, gui.skinForTest());
            guiTicks = 100;
        }
    }

    private int guiMobId;
    private BaseSkin skinBefore;

    /** Opened twice by {@link #driveGuiTest}: look around and go back, then pick a skin. */
    private void driveSkinBrowser(Minecraft mc, GuiSkinBrowser gui) {
        ++guiTicks;
        if (guiTicks == 40) {
            shot(mc, "fc-skins-all.png");
            int before = gui.rowForTest();
            wheel(gui, -120);
            check(
                "skin browser: mouse wheel",
                before == 0 && gui.rowForTest() == 1,
                before + " -> " + gui.rowForTest());
            int heroines = gui.groupForTest(2), found = gui.searchForTest("spider"), all = gui.groupForTest(0);
            boolean narrowed = found > 0 && found < all
                && all < heroines
                && heroines < BaseSkin.library()
                    .size();
            check("skin browser: groups and search", narrowed, heroines + ", " + found + ", " + all);
            gui.clickForTest(4);
        } else if (guiTicks == 45) {
            shot(mc, "fc-skins-search.png");
            check("skin browser: no match", gui.searchForTest("zzzzz") == 0, "");
        } else if (guiTicks == 48) {
            shot(mc, "fc-skins-none.png");
            gui.backForTest();
            guiTicks = 50;
        } else if (guiTicks == 55) {
            gui.searchForTest("batman");
            for (int i = 0; i < 9 && gui.clickForTest(i) != Gallery.GUI_SKIN; ++i);
        } else if (guiTicks == 60) {
            gui.useForTest();
        }
    }

    /** Every skin of the index must have a picture that fits the player model. */
    private static void checkSkinFiles(Minecraft mc) {
        String bad = "";
        for (BaseSkin skin : BaseSkin.library()) {
            try (InputStream in = mc.getResourceManager()
                .getResource(skin.texture)
                .getInputStream()) {
                BufferedImage image = ImageIO.read(in);
                if (image.getWidth() != image.getHeight() * 2) bad += " " + skin;
            } catch (IOException | RuntimeException e) {
                bad += " " + skin;
            }
        }
        int n = BaseSkin.library()
            .size();
        check("skin files", n > 800 && bad.isEmpty(), n + " skins, bad:" + bad);
    }

    /** Opens the real spawner menu, screenshots each tab, then spawns the Avengers squad through it. */
    private void driveSpawnerTest(Minecraft mc) {
        if (Gallery.takeRemoveAllRequest()) {
            FiskCompanions.proxy.openSpawner();
            removeAllTicks = 0;
        }
        if (removeAllTicks >= 0 && mc.currentScreen instanceof GuiHeroSpawner && ++removeAllTicks == 5) {
            shot(mc, "fc-spawner-before-remove.png");
            ((GuiHeroSpawner) mc.currentScreen).removeAllForTest();
            removeAllTicks = -1;
        }
        if (Gallery.takeSpawnerRequest()) {
            FiskCompanions.proxy.openSpawner();
            spawnerTicks = 0;
            return;
        }
        if (spawnerTicks < 0 || !(mc.currentScreen instanceof GuiHeroSpawner)) {
            return;
        }
        GuiHeroSpawner gui = (GuiHeroSpawner) mc.currentScreen;
        ++spawnerTicks;
        if (spawnerTicks == 2) {
            gui.showTab(GuiHeroSpawner.TAB_SPAWN);
            gui.setSkinForTest(BaseSkin.NONE); // the spawn-tab screenshot shows the skin selector on None
            gui.selectSquadNamed("Avengers");
            boolean warned = gui.addToSquadForTest("fiskheroes:iron_man"); // already in the Avengers
            FiskCompanions.LOG.info("[gallery] client duplicate warning test: {}", warned ? "PASS" : "FAIL");
        } else if (spawnerTicks == 15) {
            shot(mc, "fc-spawner-spawn.png");
            gui.cancelDuplicateForTest();
            gui.setSkinForTest(BaseSkin.PLAYER);
            for (String line : HeroPreviewCheck.run(null)) {
                FiskCompanions.LOG.info("[gallery] client {}", line);
            }
        } else if (spawnerTicks == 19) {
            shot(mc, "fc-spawner-tab.png");
            gui.showTab(GuiHeroSpawner.TAB_SQUADS);
        } else if (spawnerTicks == 22) {
            shot(mc, "fc-spawner-squads.png");
            gui.showTab(GuiHeroSpawner.TAB_SETTINGS);
        } else if (spawnerTicks == 29) {
            shot(mc, "fc-spawner-settings.png");
            int before = gui.settingsScrollForTest();
            for (int i = 0; i < 5; ++i) wheel(gui, -120);
            int after = gui.settingsScrollForTest();
            check("mouse wheel scrolls the Settings tab", before == 0 && after > 0, before + " -> " + after);
        } else if (spawnerTicks == 31) {
            chooseTheme(gui, "doomsday");
            gui.showTab(GuiHeroSpawner.TAB_SPAWN);
        } else if (spawnerTicks == 35) {
            shot(mc, "fc-theme-doomsday.png");
            gui.showTab(GuiHeroSpawner.TAB_SETTINGS);
            chooseTheme(gui, "stark");
            gui.showTab(GuiHeroSpawner.TAB_SPAWN);
        } else if (spawnerTicks == 39) {
            shot(mc, "fc-theme-stark.png");
            gui.showTab(GuiHeroSpawner.TAB_SETTINGS);
            chooseTheme(gui, "christmas");
            gui.showTab(GuiHeroSpawner.TAB_SPAWN);
        } else if (spawnerTicks == 43) {
            shot(mc, "fc-theme-christmas.png");
            gui.showTab(GuiHeroSpawner.TAB_SETTINGS);
            chooseTheme(gui, TEST_THEME);
            MenuTheme.reload(); // from the file, as after a restart
            checkTheme(mc, "theme saved and shared by both menus");
        } else if (spawnerTicks == 50) {
            shot(mc, "fc-spawner-theme.png");
            gui.showTab(GuiHeroSpawner.TAB_SQUADS);
        } else if (spawnerTicks == 55) {
            gui.spawnSquadNamed("Avengers");
            spawnerTicks = -1;
        }
    }

    /** Clicks the theme selector until this theme shows, or until it has gone round once. */
    private static void chooseTheme(GuiHeroSpawner gui, String id) {
        String first = gui.getTheme();
        while (!id.equals(gui.nextThemeForTest()) && !first.equals(gui.getTheme()));
        check("theme " + id, id.equals(gui.getTheme()), gui.getTheme());
    }

    private static final String TEST_THEME = "spiderman";
    /** Counts up in the world after the one the theme was chosen in; -1 = nothing to check. */
    private int themeTicks = -1;
    private int previewTicks;

    /** The theme chosen in the last world must still be there in this one, in both menus. */
    private void driveThemeTest(Minecraft mc) {
        if (themeTicks < 0 || mc.thePlayer == null) {
            return;
        }
        ++themeTicks;
        if (themeTicks == 20) {
            MenuTheme.reload();
            checkTheme(mc, "theme kept in the next world");
            EntityFiskHero hero = new EntityFiskHero(mc.theWorld);
            FiskCompanions.proxy.openConfigurator(hero);
            ((GuiHeroConfigurator) mc.currentScreen).select("fiskheroes:spider_man");
        } else if (themeTicks == 41) {
            GuiHeroSpawner gui = new GuiHeroSpawner();
            gui.showTab(GuiHeroSpawner.TAB_SPAWN);
            mc.displayGuiScreen(gui);
            gui.selectForTest("jmctheroes:big_wheel"); // too big for the preview box, if its pack is loaded
        } else if (themeTicks == 60) {
            shot(mc, "fc-preview-big.png");
            ((GuiHeroSpawner) mc.currentScreen).selectForTest("sind:mark46/ip");
        } else if (themeTicks == 65 || themeTicks == 125) {
            shot(mc, "fc-long-name-" + themeTicks + ".png");
        } else if (themeTicks == 126) {
            mc.displayGuiScreen(null);
            themeTicks = -1;
        } else if (themeTicks == 40) {
            shot(mc, "fc-configurator-theme.png");
        }
    }

    private static void checkTheme(Minecraft mc, String name) {
        String spawner = new GuiHeroSpawner().getTheme();
        String configurator = new GuiHeroConfigurator(new EntityFiskHero(mc.theWorld)).getTheme();
        check(name, TEST_THEME.equals(spawner) && TEST_THEME.equals(configurator), spawner + ", " + configurator);
    }

    private static void check(String name, boolean pass, String details) {
        FiskCompanions.LOG.info("[gallery] client {}: {} ({})", name, pass ? "PASS" : "FAIL", details);
    }

    /** Turns the mouse wheel over the middle of the screen: fakes LWJGL's current event, then handles it as usual. */
    private static void wheel(GuiScreen gui, int amount) {
        Minecraft mc = Minecraft.getMinecraft();
        ReflectionHelper.setPrivateValue(Mouse.class, null, mc.displayWidth / 2, "event_x");
        ReflectionHelper.setPrivateValue(Mouse.class, null, mc.displayHeight / 2, "event_y");
        ReflectionHelper.setPrivateValue(Mouse.class, null, -1, "eventButton");
        ReflectionHelper.setPrivateValue(Mouse.class, null, false, "eventState");
        ReflectionHelper.setPrivateValue(Mouse.class, null, amount, "event_dwheel");
        gui.handleMouseInput();
        ReflectionHelper.setPrivateValue(Mouse.class, null, 0, "event_dwheel");
    }

    private int settingsTicks = -1;

    /** {@link SettingsTest}: clicks the four value rows on the real Settings tab, with screenshots. */
    private void driveSettingsTest(Minecraft mc) {
        if (SettingsTest.takeSpawnRequest()) {
            FiskCompanions.proxy.openSpawner();
            settingsTicks = 100;
            return;
        }
        if (SettingsTest.takeGuiRequest()) {
            FiskCompanions.proxy.openSpawner();
            settingsTicks = 0;
            return;
        }
        if (settingsTicks < 0 || !(mc.currentScreen instanceof GuiHeroSpawner)) {
            return;
        }
        GuiHeroSpawner gui = (GuiHeroSpawner) mc.currentScreen;
        ++settingsTicks;
        if (settingsTicks == 3) {
            gui.showTab(GuiHeroSpawner.TAB_SETTINGS);
        } else if (settingsTicks == 8) {
            shot(mc, "fc-settings-before.png");
            gui.changeValueForTest(0, 4); // hero range 32 -> 48
            gui.changeValueForTest(1, -4); // villain range 32 -> 16
            gui.changeValueForTest(2, 6); // hero health 40 -> 100
            gui.changeValueForTest(3, -2); // villain health 40 -> 20
        } else if (settingsTicks == 20) {
            shot(mc, "fc-settings-after.png");
        } else if (settingsTicks == 22) {
            mc.displayGuiScreen(null);
            settingsTicks = -1;
        } else if (settingsTicks == 103) {
            gui.showTab(GuiHeroSpawner.TAB_SPAWN);
            String hero = gui.randomForTest(Alignment.HERO);
            String villain = gui.randomForTest(Alignment.VILLAIN);
            SettingsTest.randomLabels = hero + "|" + villain;
        } else if (settingsTicks == 108) {
            gui.setSpawnHealthForTest(SettingsTest.SPAWN_HEALTH);
        } else if (settingsTicks == 115) {
            shot(mc, "fc-spawn-health.png");
            gui.spawnForTest(SettingsTest.SPAWN_HERO, Alignment.VILLAIN);
            settingsTicks = -1;
        }
    }

    private int rosterTicks = -1;

    /**
     * {@link RosterTest}: clicks through the suit drop selector on the real Settings tab, then spawns random groups.
     */
    private void driveRosterTest(Minecraft mc) {
        int request = RosterTest.takeClientRequest();
        if (request > 0) {
            FiskCompanions.proxy.openSpawner();
            rosterTicks = request * 100;
            return;
        }
        if (rosterTicks < 0 || !(mc.currentScreen instanceof GuiHeroSpawner)) {
            return;
        }
        GuiHeroSpawner gui = (GuiHeroSpawner) mc.currentScreen;
        switch (++rosterTicks) {
            case 105:
                gui.showTab(GuiHeroSpawner.TAB_SPAWN);
                break;
            case 107:
                RosterTest.previewTurn = gui.dragPreviewForTest(10);
                gui.showTab(GuiHeroSpawner.TAB_SETTINGS);
                break;
            case 110:
                shot(mc, "fc-drop-off.png");
                RosterTest.dropChances.add(gui.stepSuitDropForTest(true));
                break;
            case 120:
                shot(mc, "fc-drop-random.png");
                RosterTest.dropChances.add(gui.stepSuitDropForTest(true));
                break;
            case 130:
                shot(mc, "fc-drop-always.png");
                RosterTest.dropChances.add(gui.stepSuitDropForTest(true));
                break;
            case 140:
                RosterTest.dropChances.add(gui.stepSuitDropForTest(false));
                break;
            case 150:
                mc.displayGuiScreen(null);
                rosterTicks = -1;
                break;
            case 205:
                gui.spawnRandomForTest(Alignment.HERO, RosterTest.GROUP);
                rosterTicks = -1;
                break;
            case 305:
                gui.previewRandomForTest(Alignment.VILLAIN, RosterTest.GROUP);
                break;
            case 315:
                shot(mc, "fc-random-villain.png");
                gui.spawnRandomForTest(Alignment.VILLAIN, RosterTest.GROUP);
                rosterTicks = -1;
                break;
            default:
                break;
        }
    }

    private int jumpTicks;

    /** The flight probe's "owner jumping" situation: the real client player hops, as a person playing would. */
    private void driveJumps(Minecraft mc) {
        int every = FlightProbe.jumpInterval;
        if (every <= 0 || mc.thePlayer == null) {
            jumpTicks = 0;
            return;
        }
        if (++jumpTicks >= every && mc.thePlayer.onGround) {
            jumpTicks = 0;
            mc.thePlayer.jump();
        }
    }

    private static void shot(Minecraft mc, String name) {
        ScreenShotHelper.saveScreenshot(mc.mcDataDir, name, mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        String shot = event.phase == TickEvent.Phase.END ? Gallery.takeShotRequest() : null;
        if (shot != null && mc.theWorld != null) {
            mc.gameSettings.hideGUI = true;
            for (Object o : mc.theWorld.loadedEntityList) {
                if (o instanceof EntityFiskHero) {
                    EntityFiskHero mob = (EntityFiskHero) o;
                    FiskCompanions.LOG.info(
                        "[gallery] client {} skin={} {}",
                        mob.getHeroKey(),
                        mob.getSkin(),
                        FiskBridge.debugState(mob));
                }
            }
            ScreenShotHelper
                .saveScreenshot(mc.mcDataDir, shot + ".png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        }
        if (event.phase == TickEvent.Phase.END && mc.theWorld != null) {
            driveGuiTest(mc);
            driveSpawnerTest(mc);
            driveSettingsTest(mc);
            driveRosterTest(mc);
            driveJumps(mc);
            driveThemeTest(mc);
            String shots = System.getProperty("fiskcompanions.previewShots"); // "NONE,suit key,suit key"
            if (shots != null && mc.thePlayer != null && ++previewTicks >= 60) {
                String[] keys = shots.split(",");
                int at = previewTicks - 60, n = at / 25 + 1;
                if (at == 0) FiskCompanions.proxy.openSpawner();
                if (n >= keys.length) {
                    FMLCommonHandler.instance()
                        .exitJava(0, false);
                } else if (mc.currentScreen instanceof GuiHeroSpawner && at % 25 == 0) {
                    ((GuiHeroSpawner) mc.currentScreen).setSkinForTest(BaseSkin.byName(keys[0]));
                    ((GuiHeroSpawner) mc.currentScreen).selectForTest(keys[n]);
                } else if (at % 25 == 24) shot(mc, "fc-look-" + keys[0].replace('/', '_') + "-" + n + ".png");
            }
            String part = System.getProperty("fiskcompanions.allPreviews"); // "1/2" = the first half of all suits
            if (part != null && mc.thePlayer != null && ++previewTicks == 60) {
                for (String line : HeroPreviewCheck.run(part)) FiskCompanions.LOG.info("[gallery] client {}", line);
                FMLCommonHandler.instance()
                    .exitJava(0, false);
            }
        }
        if (event.phase == TickEvent.Phase.END && mc.theWorld != null && TestQueue.takeNextRequest()) {
            // As "Save and quit to title" does; the next suite gets its own world.
            mc.theWorld.sendQuittingDisconnectingPacket();
            mc.loadWorld(null);
            mc.displayGuiScreen(new GuiMainMenu());
            guiTicks = spawnerTicks = removeAllTicks = settingsTicks = rosterTicks = -1;
            launched = false;
            themeTicks = TEST_THEME.equals(MenuTheme.get()) ? 0 : -1;
            return;
        }
        if (launched || event.phase != TickEvent.Phase.END || !(mc.currentScreen instanceof GuiMainMenu)) {
            return;
        }
        if (++menuTicks < 40) {
            return;
        }
        launched = true;
        String name = "fc-selftest-" + System.currentTimeMillis();
        WorldSettings settings = new WorldSettings(0L, WorldSettings.GameType.CREATIVE, false, false, WorldType.FLAT);
        mc.gameSettings.hideGUI = true; // clean gallery screenshots from the first one
        mc.launchIntegratedServer(name, name, settings);
    }
}
