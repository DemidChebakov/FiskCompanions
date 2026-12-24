package com.dchebakov.fiskcompanions.world;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import com.dchebakov.fiskcompanions.FiskCompanions;
import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.Alignment;
import com.fiskmods.heroes.common.hero.HeroIteration;
import com.google.gson.Gson;

/**
 * Who is a hero and who is a villain. Fisk's suits don't say, so {@code assets/fiskcompanions/characters.json} lists
 * characters with their side and the suits (from Fisk and the known heropacks) they wear. This matches it to the suits
 * that are actually loaded and picks random characters from it.
 * <p>
 * A suit is matched by its exact key ({@code pack:hero/variant}), then by its hero ({@code pack:hero}), then, for packs
 * the file doesn't know, by its display name. Gadgets and other non-characters are never picked.
 */
public final class CharacterRoster {

    private static final String FILE = "/assets/fiskcompanions/characters.json";

    /** One character of the file. {@code side} is hero, villain or both. */
    private static final class Character {

        String name;
        String side;
        List<String> aliases = new ArrayList<>();
        List<String> suits = new ArrayList<>();

        boolean isOn(Alignment alignment) {
            return "both".equals(side) || alignment.name()
                .equalsIgnoreCase(side);
        }
    }

    private static final class Data {

        List<Character> characters = new ArrayList<>();
        List<String> excluded = new ArrayList<>();
    }

    /** A randomly chosen character in one of its suits. */
    public static final class Pick {

        public final String character;
        public final HeroIteration suit;

        private Pick(String character, HeroIteration suit) {
            this.character = character;
            this.suit = suit;
        }
    }

    private static Data data;

    /** Characters with at least one loaded suit. */
    private final Map<Character, List<HeroIteration>> loaded = new LinkedHashMap<>();
    private final List<String> unknown = new ArrayList<>();

    /** Matches the character file to these suits. */
    public CharacterRoster(Collection<HeroIteration> suits) {
        Data d = data();
        Map<String, Character> byKey = new HashMap<>();
        Map<String, Character> byName = new HashMap<>();
        for (Character c : d.characters) {
            for (String suit : c.suits) byKey.put(suit, c);
            byName.put(normalize(c.name), c);
            for (String alias : c.aliases) byName.put(normalize(alias), c);
        }
        Set<String> excluded = new HashSet<>(d.excluded);
        for (HeroIteration suit : suits) {
            String key = FiskBridge.keyOf(suit);
            int slash = key.indexOf('/');
            String hero = slash < 0 ? key : key.substring(0, slash);
            if (excluded.contains(key) || excluded.contains(hero)) {
                continue;
            }
            Character c = byKey.get(key);
            if (c == null) c = byKey.get(hero);
            if (c == null) {
                if (suit.hero.isHidden()) {
                    continue; // equipment and other internals of a pack
                }
                c = byName.get(normalize(suit.hero.getLocalizedName()));
            }
            if (c == null) {
                unknown.add(key);
            } else {
                loaded.computeIfAbsent(c, k -> new ArrayList<>())
                    .add(suit);
            }
        }
    }

    private static synchronized Data data() {
        if (data == null) {
            try (InputStream in = CharacterRoster.class.getResourceAsStream(FILE)) {
                if (in == null) {
                    throw new IOException("missing " + FILE);
                }
                try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                    data = new Gson().fromJson(r, Data.class);
                }
            } catch (IOException | RuntimeException e) {
                FiskCompanions.LOG.error("Could not read the character list; random characters are off", e);
                data = new Data();
            }
        }
        return data;
    }

    /** "§4Iron Man/Mark 50" -> "iron man": no colour codes, and without the part that names the version. */
    private static String normalize(String name) {
        String s = name.replaceAll("\u00a7.", "");
        int slash = s.indexOf('/');
        return (slash > 0 ? s.substring(0, slash) : s).trim()
            .toLowerCase(Locale.ROOT);
    }

    /** Visible suits that are neither in the file nor recognised by name; they are never picked at random. */
    public List<String> unknownSuits() {
        return Collections.unmodifiableList(unknown);
    }

    /** Names of the characters that can be picked for this side. */
    public List<String> names(Alignment side) {
        List<String> names = new ArrayList<>();
        for (Character c : loaded.keySet()) {
            if (c.isOn(side)) names.add(c.name);
        }
        return names;
    }

    /**
     * Picks {@code count} random characters of the side, each in a random one of its suits. Every character is equally
     * likely however many suits it has, and nobody comes twice until everyone has been picked. {@code avoid} (a
     * character name or null) is left out as long as there is anyone else. Empty if no suit of that side is loaded.
     */
    public List<Pick> pick(Alignment side, int count, Random rand, String avoid) {
        List<Character> pool = new ArrayList<>();
        for (Character c : loaded.keySet()) {
            if (c.isOn(side)) pool.add(c);
        }
        if (pool.size() > 1) {
            pool.removeIf(c -> c.name.equals(avoid));
        }
        List<Pick> picks = new ArrayList<>();
        while (!pool.isEmpty() && picks.size() < count) {
            Collections.shuffle(pool, rand);
            for (int i = 0; i < pool.size() && picks.size() < count; ++i) {
                Character c = pool.get(i);
                List<HeroIteration> suits = loaded.get(c);
                picks.add(new Pick(c.name, suits.get(rand.nextInt(suits.size()))));
            }
        }
        return picks;
    }
}
