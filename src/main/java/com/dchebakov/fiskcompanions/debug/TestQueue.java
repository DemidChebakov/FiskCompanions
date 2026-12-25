package com.dchebakov.fiskcompanions.debug;

import net.minecraft.server.MinecraftServer;

import com.dchebakov.fiskcompanions.FiskCompanions;

import cpw.mods.fml.common.FMLCommonHandler;

/**
 * Dev-only: runs the suites named in {@code -Dfiskcompanions.suites} (comma separated) one after another in one client,
 * each in its own fresh world, so the game loads once instead of once per suite. {@code arena:2/3} is the second third
 * of the arena rounds. The client closes after the last suite.
 */
public final class TestQueue {

    private static final String ALL = "menus,dimensions,arena,roster,settings,air,web,duels,groups,senses,scenes";
    private static final String[] SUITES = System.getProperty("fiskcompanions.suites", ALL)
        .split(",");

    private static int index;
    private static long startedAt;
    /** Set by the server when a suite is over and another one waits; read on the client thread. */
    private static volatile boolean nextRequest;

    private TestQueue() {}

    /** The integrated server is up: start the current suite. */
    public static void start(MinecraftServer server) {
        String suite = SUITES[index].trim();
        startedAt = System.currentTimeMillis();
        FiskCompanions.LOG.info("[suite] {} starting ({}/{})", suite, index + 1, SUITES.length);
        if (suite.startsWith("arena")) {
            int part = 0, parts = 1;
            if (suite.contains(":")) {
                String[] split = suite.substring(suite.indexOf(':') + 1)
                    .split("/");
                part = Integer.parseInt(split[0]) - 1;
                parts = Integer.parseInt(split[1]);
            }
            SelfTest.start(server, true, part, parts);
            return;
        }
        if (suite.startsWith("dimensions")) {
            DimensionTests.setPart(suite.endsWith("/3") ? suite.charAt(suite.length() - 3) - '1' : -1);
            Gallery.start(server, true, TestQueue::done);
            return;
        }
        switch (suite) {
            case "menus":
                Gallery.start(server, false, TestQueue::done);
                break;
            case "roster":
                RosterTest.start(server);
                break;
            case "settings":
                SettingsTest.start(server);
                break;
            case "airlong":
                System.setProperty("fiskcompanions.airtest.only", "air-long");
                AirTests.start(server);
                break;
            case "air":
                AirTests.start(server);
                break;
            case "web":
                WebTests.start(server);
                break;
            case "groups":
                GroupTests.start(server);
                break;
            case "senses":
                SenseTests.start(server);
                break;
            case "scenes":
                SceneTests.start(server);
                break;
            case "duels":
                DuelTests.start(server);
                break;
            case "speedshow":
                SpeedShowcase.start(server);
                break;
            default:
                FiskCompanions.LOG.error("[suite] FAIL: unknown suite {}", suite);
                done();
                break;
        }
    }

    /** A suite has written its report. */
    static void done() {
        FiskCompanions.LOG
            .info("[suite] {} done in {} s", SUITES[index].trim(), (System.currentTimeMillis() - startedAt) / 1000L);
        if (++index < SUITES.length) {
            nextRequest = true;
        } else {
            FMLCommonHandler.instance()
                .exitJava(0, false);
        }
    }

    /** Client side: true once when the client should leave this world and open a new one. */
    static boolean takeNextRequest() {
        boolean b = nextRequest;
        nextRequest = false;
        return b;
    }
}
