package com.dchebakov.fiskcompanions.client.gui;

import java.util.ArrayList;
import java.util.List;

import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.BaseSkin;
import com.fiskmods.heroes.common.hero.HeroIteration;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Dev-only: draws suits in the preview box, unclipped, and reports the ones that reach over its edge. */
@SideOnly(Side.CLIENT)
public final class HeroPreviewCheck {

    private static final int W = 98, H = 136;

    private HeroPreviewCheck() {}

    /** A few suits of different sizes, or a part such as "1/2" of all loaded ones. */
    public static List<String> run(String part) {
        List<String> lines = new ArrayList<>(), small = new ArrayList<>(), over = new ArrayList<>(),
            empty = new ArrayList<>(), effects = new ArrayList<>();
        String[] some = { "fiskheroes:captain_america", "fiskheroes:falcon", "fiskheroes:doctor_octopus",
            "fiskheroes:ant_man", "jmctheroes:big_wheel" };
        List<String> keys = new ArrayList<>();
        if (part != null) {
            int slash = part.indexOf('/'), n = Integer.parseInt(part.substring(slash + 1));
            int at = Integer.parseInt(part.substring(0, slash)) - 1;
            for (HeroIteration i : FiskBridge.allIterations()) if (at++ % n == 0) keys.add(FiskBridge.keyOf(i));
        } else {
            for (String key : some) if (FiskBridge.lookup(key) != null) keys.add(key);
        }
        long start = System.nanoTime();
        for (String key : keys) {
            HeroPreview p = new HeroPreview();
            p.setSkin(BaseSkin.NONE);
            p.show(key);
            for (int t = 0; t < 24; ++t) {
                p.tick();
                p.measure();
            }
            float past = p.overflowForTest(W, H), size = p.shrinkForTest(W, H);
            if (size < 0.995F) small.add(String.format("%s %.0f%%", key, size * 100.0F));
            if (Float.isNaN(past)) empty.add(key);
            if (past > 0.0F && p.cutOffForTest(W, H)) effects.add(key);
            else if (past > 0.0F) over.add(String.format("%s by %.1f px", key, past));
        }
        lines.add(
            String.format(
                "previews stay inside the box: %s (%d suits in %d ms, over the edge: %s, suits that stay invisible: %d, effects cut off: %s, made smaller: %s)",
                over.isEmpty() && empty.size() * 10 <= keys.size() ? "PASS" : "FAIL",
                keys.size(),
                (System.nanoTime() - start) / 1000000L,
                over,
                empty.size(),
                effects,
                small));
        return lines;
    }
}
