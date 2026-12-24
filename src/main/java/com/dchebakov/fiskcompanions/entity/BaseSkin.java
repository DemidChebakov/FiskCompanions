package com.dchebakov.fiskcompanions.entity;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import com.dchebakov.fiskcompanions.FiskCompanions;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * The body drawn under a character's suit. Heropack suits are made for different bodies, so the player picks per
 * character: their own skin (as a player wearing the suit would look), Steve, none (see-through gaps), or a skin of the
 * library that comes with the mod ({@code assets/fiskcompanions/skins.json}, filled by {@code tools/ImportSkins.java}).
 * <p>
 * There is one object per skin, so skins can be compared with {@code ==}.
 */
public final class BaseSkin {

    private static final String INDEX = "/assets/fiskcompanions/skins.json";

    public static final BaseSkin PLAYER = new BaseSkin("PLAYER", null, null, null);
    public static final BaseSkin STEVE = new BaseSkin(
        "STEVE",
        null,
        null,
        new ResourceLocation("textures/entity/steve.png"));
    public static final BaseSkin NONE = new BaseSkin("NONE", null, null, null);

    /** What the arrows of the selector go through. */
    private static final BaseSkin[] BASIC = { PLAYER, STEVE, NONE };
    private static final Map<String, BaseSkin> BY_NAME = new HashMap<>();
    private static final List<BaseSkin> LIBRARY = Collections.unmodifiableList(load());

    private final String name, title;
    /** Folder of a library skin, such as "heroes"; null for the basic ones. */
    public final String group;
    /** Picture of the body, or null if there is no fixed one (Player, None). */
    public final ResourceLocation texture;

    private BaseSkin(String name, String title, String group, ResourceLocation texture) {
        this.name = name;
        this.title = title;
        this.group = group;
        this.texture = texture;
    }

    private static List<BaseSkin> load() {
        for (BaseSkin skin : BASIC) BY_NAME.put(skin.name, skin);
        List<BaseSkin> library = new ArrayList<>();
        try (InputStream in = BaseSkin.class.getResourceAsStream(INDEX)) {
            JsonObject index = new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8))
                .getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : index.entrySet()) {
                String id = e.getKey();
                BaseSkin skin = new BaseSkin(
                    id,
                    e.getValue()
                        .getAsString(),
                    id.substring(0, id.indexOf('/')),
                    new ResourceLocation(FiskCompanions.MODID, "textures/skins/" + id + ".png"));
                library.add(skin);
                BY_NAME.put(id, skin);
            }
        } catch (IOException | RuntimeException e) {
            FiskCompanions.LOG.error("Could not read {}: the skin browser stays empty", INDEX, e);
        }
        return library;
    }

    /** Every skin of the browser, in the order of the file: by group, then by name. */
    public static List<BaseSkin> library() {
        return LIBRARY;
    }

    /**
     * The skin with this {@link #name}. Unknown ones (older squad files, a skin that no longer exists, a made-up
     * packet)
     * give Player.
     */
    public static BaseSkin byName(String name) {
        BaseSkin skin = BY_NAME.get(name);
        return skin != null ? skin : PLAYER;
    }

    /** What is saved and sent: PLAYER, STEVE, NONE, or the id of a library skin such as "heroes/batman". */
    public String name() {
        return name;
    }

    /** From a library skin the arrows lead back to the basic ones. */
    public BaseSkin next() {
        return BASIC[(basicIndex() + 1) % BASIC.length];
    }

    public BaseSkin previous() {
        return BASIC[(Math.max(0, basicIndex()) + BASIC.length - 1) % BASIC.length];
    }

    private int basicIndex() {
        for (int i = 0; i < BASIC.length; ++i) if (BASIC[i] == this) return i;
        return -1;
    }

    /** Name to show in the menus. */
    public String label() {
        return title != null ? title : StatCollector.translateToLocal("fiskcompanions.skin." + name.toLowerCase());
    }

    @Override
    public String toString() {
        return name;
    }
}
