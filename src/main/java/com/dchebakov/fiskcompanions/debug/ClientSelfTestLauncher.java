package com.dchebakov.fiskcompanions.debug;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.entity.Entity;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;

import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.client.gui.GuiHeroConfigurator;
import com.dchebakov.fiskcompanions.client.gui.GuiHeroSpawner;
import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.Alignment;
import com.dchebakov.fiskcompanions.entity.BaseSkin;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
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
            }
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
        } else if (guiTicks == 40) {
            gui.selectAndApply(Gallery.guiTestKey(), Alignment.VILLAIN, false, BaseSkin.STEVE);
            guiTicks = -1;
        }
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
            gui.showTab(GuiHeroSpawner.TAB_SQUADS);
        } else if (spawnerTicks == 22) {
            shot(mc, "fc-spawner-squads.png");
            gui.showTab(GuiHeroSpawner.TAB_SETTINGS);
        } else if (spawnerTicks == 29) {
            shot(mc, "fc-spawner-settings.png");
            gui.showTab(GuiHeroSpawner.TAB_SQUADS);
        } else if (spawnerTicks == 34) {
            gui.spawnSquadNamed("Avengers");
            spawnerTicks = -1;
        }
    }

    private int settingsTicks = -1;

    /** {@link SettingsTest}: changes the four value rows through the real Settings tab, with screenshots. */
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
            SettingsTest.randomLabels = net.minecraft.util.EnumChatFormatting.getTextWithoutFormattingCodes(hero) + "|"
                + net.minecraft.util.EnumChatFormatting.getTextWithoutFormattingCodes(villain);
        } else if (settingsTicks == 108) {
            shot(mc, "fc-spawn-tab-gear.png");
            gui.openSpawnOptionsForTest(SettingsTest.GEAR_HEALTH);
        } else if (settingsTicks == 115) {
            shot(mc, "fc-spawn-options.png");
            gui.spawnForTest(SettingsTest.GEAR_HERO, Alignment.VILLAIN);
            settingsTicks = -1;
        }
    }

    private int rosterTicks = -1;

    /** {@link RosterTest}: drags the suit drop slider in the real gear popup, then spawns random groups. */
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
                gui.openSpawnOptionsForTest(0);
                break;
            case 107:
                RosterTest.popupTurn = gui.isPopupOpen() ? gui.dragPreviewForTest(10) : 0.0F;
                break;
            case 110:
                shot(mc, "fc-drop-off.png");
                RosterTest.sliderValues.add(gui.dragSuitDropForTest(0.1F, 0.5F));
                break;
            case 120:
                shot(mc, "fc-drop-half.png");
                RosterTest.sliderValues.add(gui.dragSuitDropForTest(0.5F, 1.0F));
                break;
            case 130:
                shot(mc, "fc-drop-full.png");
                RosterTest.sliderValues.add(gui.dragSuitDropForTest(0.9F, 0.0F));
                break;
            case 140:
                RosterTest.sliderValues.add(gui.dragSuitDropForTest(0.3F, 0.3F)); // a plain click on the bar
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
        }
        if (event.phase == TickEvent.Phase.END && mc.theWorld != null && TestQueue.takeNextRequest()) {
            // As "Save and quit to title" does; the next suite gets its own world.
            mc.theWorld.sendQuittingDisconnectingPacket();
            mc.loadWorld(null);
            mc.displayGuiScreen(new GuiMainMenu());
            guiTicks = spawnerTicks = removeAllTicks = settingsTicks = rosterTicks = -1;
            launched = false;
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
