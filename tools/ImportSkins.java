import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import javax.imageio.ImageIO;

/**
 * Fills the skin browser from an unpacked CustomNPCs jar: java tools/ImportSkins.java <.../textures/entity>
 * Writes assets/fiskcompanions/textures/skins/<group>/*.png and the index skins.json. Only folders made for the player
 * body are taken; copies of the same picture and skins with missing body parts are left out.
 */
public class ImportSkins {

    private static final Map<String, String[]> GROUPS = new LinkedHashMap<>();
    static {
        GROUPS.put("heroes", new String[] { "Super Heroes" });
        GROUPS.put("heroines", new String[] { "Super Heroettes" });
        GROUPS.put("humans", new String[] { "humanmale", "humanfemale" });
        GROUPS.put("elves", new String[] { "elfmale", "elffemale" });
        GROUPS.put("dwarves", new String[] { "dwarfmale", "dwarffemale" });
        GROUPS.put("orcs", new String[] { "orcmale", "orcfemale" });
        GROUPS.put("monsters", new String[] { "monstermale", "monsterfemale" });
        GROUPS.put("skeletons", new String[] { "skeleton" });
        GROUPS.put("beasts", new String[] { "furrymale", "furryfemale" });
    }
    /** Front of head, body, arm and leg: x, y, w, h on a 64x32 skin. */
    private static final int[][] FRONT = { { 8, 8, 8, 8 }, { 20, 20, 8, 12 }, { 44, 20, 4, 12 }, { 4, 20, 4, 12 } };

    public static void main(String[] args) throws IOException {
        File from = new File(args[0]), assets = new File("src/main/resources/assets/fiskcompanions");
        Set<Integer> pictures = new HashSet<>();
        Set<String> ids = new HashSet<>();
        List<String> index = new ArrayList<>();
        for (Map.Entry<String, String[]> group : GROUPS.entrySet()) {
            File to = new File(assets, "textures/skins/" + group.getKey());
            to.mkdirs();
            for (File old : to.listFiles((d, n) -> n.endsWith(".png"))) old.delete();
            Map<String, File> files = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            for (String folder : group.getValue()) {
                File[] found = new File(from, folder).listFiles((d, n) -> n.endsWith(".png"));
                Arrays.sort(found);
                for (File f : found) {
                    String name = title(f.getName().replaceAll("\\.png$", "")), free = name;
                    for (int n = 2; files.containsKey(free); ++n) free = name + " " + n;
                    files.put(free, f);
                }
            }
            int count = 0;
            for (Map.Entry<String, File> e : files.entrySet()) {
                BufferedImage skin = normal(ImageIO.read(e.getValue()));
                if (!whole(skin)) {
                    System.out.println("left out, parts missing: " + e.getValue());
                    continue;
                }
                int[] rgb = skin.getRGB(0, 0, skin.getWidth(), skin.getHeight(), null, 0, skin.getWidth());
                if (!pictures.add(Arrays.hashCode(rgb))) {
                    System.out.println("left out, same picture as another: " + e.getValue());
                    continue;
                }
                String slug = e.getKey().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
                String id = group.getKey() + "/" + slug;
                for (int n = 2; !ids.add(id); ++n) id = group.getKey() + "/" + slug + "_" + n;
                ImageIO.write(skin, "png", new File(assets, "textures/skins/" + id + ".png"));
                index.add("  \"" + id + "\": \"" + e.getKey().replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
                ++count;
            }
            System.out.println(group.getKey() + ": " + count);
        }
        Files.write(
            new File(assets, "skins.json").toPath(),
            ("{\n" + String.join(",\n", index) + "\n}\n").getBytes(StandardCharsets.UTF_8));
        System.out.println("total: " + index.size());
    }

    /** "Dark_Elf Knight", "MercenarySteve 2", "Stan-Lee_2955432" as a person would write them. */
    private static String title(String file) {
        return file.replaceAll("_\\d{5,}$", "").replace('_', ' ').replaceAll("(?<=[a-z])(?=[A-Z][a-z])", " ")
            .replaceAll("(?<=[a-z])(?=\\d)", " ").replaceAll("(?<=\\S)\\(", " (").replaceAll(" +", " ").trim();
    }

    /** Twice as wide as high, as the 1.7.10 player model wants; and no hat if the hat area is one solid block. */
    private static BufferedImage normal(BufferedImage in) {
        int w = in.getWidth(), h = w / 2, k = w / 64;
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(in, 0, 0, null);
        g.dispose();
        if (opaque(out, 32 * k, 0, 32 * k, 16 * k) == 1.0F) {
            out.setRGB(32 * k, 0, 32 * k, 16 * k, new int[32 * k * 16 * k], 0, 32 * k);
        }
        return out;
    }

    private static float opaque(BufferedImage i, int x, int y, int w, int h) {
        int n = 0;
        for (int a = 0; a < w; ++a) for (int b = 0; b < h; ++b) if (i.getRGB(x + a, y + b) >>> 24 > 25) ++n;
        return n / (float) (w * h);
    }

    private static boolean whole(BufferedImage i) {
        int k = i.getWidth() / 64;
        for (int[] f : FRONT) if (opaque(i, f[0] * k, f[1] * k, f[2] * k, f[3] * k) < 0.3F) return false;
        return true;
    }
}
