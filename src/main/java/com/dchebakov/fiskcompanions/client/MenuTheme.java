package com.dchebakov.fiskcompanions.client;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import net.minecraft.client.Minecraft;

import com.dchebakov.fiskcompanions.FiskCompanions;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * The colour theme of the mod's menus (Settings tab, Appearance). It belongs to the player, not to a world: stored in
 * {@code config/fiskcompanions-theme.txt}, so it is the same in every world, on every server and after a restart.
 */
@SideOnly(Side.CLIENT)
public final class MenuTheme {

    private static String current;

    private MenuTheme() {}

    private static File file() {
        return new File(Minecraft.getMinecraft().mcDataDir, "config/fiskcompanions-theme.txt");
    }

    /** Id of the chosen theme, or "" if none was chosen yet. The menus show their first theme for unknown ids. */
    public static String get() {
        if (current == null) {
            reload();
        }
        return current;
    }

    /** Reads the saved choice again, as a restart would. */
    public static void reload() {
        current = "";
        File f = file();
        if (f.isFile()) {
            try {
                current = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim();
            } catch (IOException e) {
                FiskCompanions.LOG.warn("Could not read {}", f, e);
            }
        }
    }

    public static void set(String id) {
        current = id;
        File f = file();
        try {
            f.getParentFile()
                .mkdirs();
            Files.write(f.toPath(), id.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            FiskCompanions.LOG.warn("Could not save {}", f, e);
        }
    }
}
