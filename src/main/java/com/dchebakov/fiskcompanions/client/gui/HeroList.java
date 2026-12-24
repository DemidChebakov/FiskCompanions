package com.dchebakov.fiskcompanions.client.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.util.EnumChatFormatting;

import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.fiskmods.heroes.common.hero.HeroIteration;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Fills a menu's list with every loaded hero (Fisk's and all heropacks), grouped by pack; finds them by name or pack.
 */
@SideOnly(Side.CLIENT)
public class HeroList {

    public final List<HeroIteration> all = FiskBridge.allIterations();
    private final List<HeroIteration> filtered = new ArrayList<>();
    private final MenuScreen.ListBox box;
    private final MenuScreen.Label noMatch;
    private String selectedKey = "";

    public HeroList(MenuScreen.ListBox box, MenuScreen.Label noMatch) {
        this.box = box;
        this.noMatch = noMatch;
    }

    public int size() {
        return filtered.size();
    }

    public String selectedKey() {
        return selectedKey;
    }

    /** Name of the selected hero, or "-". */
    public String selectedName() {
        HeroIteration iter = FiskBridge.lookup(selectedKey);
        return iter != null ? FiskBridge.displayName(iter) : "-";
    }

    /** Shows the heroes whose name or pack contains the text. */
    public void setFilter(String text) {
        String q = text.toLowerCase(Locale.ROOT);
        filtered.clear();
        box.rows.clear();
        for (HeroIteration iter : all) {
            String name = FiskBridge.displayName(iter), pack = FiskBridge.domain(iter);
            if (q.isEmpty() || name.toLowerCase(Locale.ROOT)
                .contains(q)
                || pack.toLowerCase(Locale.ROOT)
                    .contains(q)) {
                filtered.add(iter);
                box.rows.add(EnumChatFormatting.GRAY + pack + " " + EnumChatFormatting.RESET + name);
            }
        }
        box.scroll = 0;
        noMatch.visible = filtered.isEmpty();
        mark();
    }

    /** Selects a hero from code and brings it into view. */
    public void select(String heroKey) {
        selectedKey = heroKey;
        mark();
        box.scrollToSelected();
    }

    /** Takes over the row the player clicked. */
    public void clicked() {
        selectedKey = FiskBridge.keyOf(filtered.get(box.selected));
    }

    private void mark() {
        box.selected = -1;
        for (int i = 0; i < filtered.size(); ++i) {
            if (FiskBridge.keyOf(filtered.get(i))
                .equals(selectedKey)) {
                box.selected = i;
                return;
            }
        }
    }
}
