package com.dchebakov.fiskcompanions.client.gui;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.util.EnumChatFormatting;

import com.dchebakov.fiskcompanions.CommonProxy;
import com.dchebakov.fiskcompanions.client.MenuTheme;
import com.dchebakov.fiskcompanions.client.Squads;
import com.dchebakov.fiskcompanions.compat.fisk.FiskBridge;
import com.dchebakov.fiskcompanions.entity.Alignment;
import com.dchebakov.fiskcompanions.entity.BaseSkin;
import com.dchebakov.fiskcompanions.network.PacketRemoveAll;
import com.dchebakov.fiskcompanions.network.PacketSettingsSync;
import com.dchebakov.fiskcompanions.network.PacketSpawnHeroes;
import com.dchebakov.fiskcompanions.network.PacketUpdateSettings;
import com.dchebakov.fiskcompanions.world.CharacterRoster;
import com.dchebakov.fiskcompanions.world.CompanionSettings;
import com.dchebakov.fiskcompanions.world.Spawning;
import com.fiskmods.heroes.common.hero.HeroIteration;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * The Hero Configurator's main menu (right-click with the tool). Three tabs:
 * <ul>
 * <li>Spawn: pick a hero (searchable list + 3D preview), side, count, health and owner; spawn it or add it to a
 * squad.</li>
 * <li>Squads: saved profiles (e.g. Avengers) spawned with one button; create, rename, delete, edit members.</li>
 * <li>Settings: the world's rules (singleplayer host or ops) and the menus' colour theme.</li>
 * </ul>
 * Positions and colours are in the generated {@link HeroSpawnerMenuLayout}.
 */
@SideOnly(Side.CLIENT)
public class GuiHeroSpawner extends HeroSpawnerMenuLayout {

    public static final String TAB_SPAWN = "spawn", TAB_SQUADS = "squads", TAB_SETTINGS = "settings";

    private static final int MAX_COUNT = 10;
    private static final int CONFIRM_TICKS = 60;
    private static final int STATUS_TICKS = 60;
    /** What "Random" on the Settings tab means: half of the characters drop their suit. */
    private static final int RANDOM_DROP = 50;

    // State that survives reopening the menu during a session.
    private static String lastTab = TAB_SPAWN;
    private static String lastHero = "";
    /** Character the Random button picked, or null if the suit was picked by hand. */
    private static String randomCharacter;
    private static Alignment side = Alignment.HERO;
    private static boolean bindToMe = true;
    private static int count = 1;
    /** Max health for the next Spawn, or 0 to follow the world setting for the side. */
    private static int spawnHealth;
    private static int selectedSquad;
    private static BaseSkin skin = BaseSkin.PLAYER;

    private final HeroList list = new HeroList(heroes, noMatch);
    private final CharacterRoster roster = new CharacterRoster(list.all);
    private final HeroPreview figure = new HeroPreview();
    /** Settings value rows: hero range, villain range, hero health, villain health. */
    private final Button[] less = { heroRangeLess, villainRangeLess, heroHealthLess, villainHealthLess };
    private final Button[] more = { heroRangeMore, villainRangeMore, heroHealthMore, villainHealthMore };
    private final Label[] values = { heroRangeValue, villainRangeValue, heroHealthValue, villainHealthValue };
    /** Ticks left to click Remove all a second time. */
    private int removeAllArmed;
    /** Hero waiting for the duplicate decision (Add again / Remove it / Cancel). */
    private String duplicateKey;
    private int statusTicks;

    public GuiHeroSpawner() {
        setTheme(MenuTheme.get());
        if (lastHero.isEmpty() && !list.all.isEmpty()) {
            lastHero = FiskBridge.keyOf(list.all.get(0));
        }
        figure.setSkin(skin);
        select(lastHero);
        selectSquad(selectedSquad);
        showTab(lastTab);
    }

    @Override
    protected void onViewChanged() {
        lastTab = getTab();
        refresh();
    }

    @Override
    protected void onTheme(String id) {
        MenuTheme.set(id);
    }

    @Override
    public void onGuiClosed() {
        super.onGuiClosed();
        Squads.save();
    }

    private static List<Squads.Squad> squads() {
        return Squads.all();
    }

    private static Squads.Squad currentSquad() {
        List<Squads.Squad> all = squads();
        return selectedSquad >= 0 && selectedSquad < all.size() ? all.get(selectedSquad) : null;
    }

    /** The member selected on the Squads tab, or null. */
    private Squads.Member currentMember() {
        Squads.Squad squad = currentSquad();
        int i = members.selected;
        return squad != null && i >= 0 && i < squad.members.size() ? squad.members.get(i) : null;
    }

    private void selectSquad(int index) {
        selectedSquad = Math.max(0, Math.min(index, squads().size() - 1));
        members.selected = -1;
        members.scroll = 0;
        Squads.Squad squad = currentSquad();
        squadName.setText(squad != null ? squad.name : "");
        fillSquads();
    }

    /** Rebuilds both lists of the Squads tab. */
    private void fillSquads() {
        squadList.rows.clear();
        for (Squads.Squad s : squads()) {
            squadList.rows.add(s.name + "\t" + EnumChatFormatting.GRAY + s.members.size());
        }
        squadList.selected = currentSquad() != null ? selectedSquad : -1;
        members.rows.clear();
        Squads.Squad squad = currentSquad();
        if (squad != null) {
            for (Squads.Member m : squad.members) {
                HeroIteration iter = FiskBridge.lookup(m.hero);
                String name = iter != null ? FiskBridge.displayName(iter)
                    : EnumChatFormatting.DARK_GRAY + m.hero + " " + tr("gui.fiskcompanions.not_installed");
                Alignment a = m.alignment();
                members.rows.add(
                    name + "\t"
                        + EnumChatFormatting.GRAY
                        + m.baseSkin()
                            .label()
                        + "  "
                        + a.color
                        + tr(a.translationKey()));
            }
        }
        squadEmpty.visible = squad != null && squad.members.isEmpty();
    }

    /** Brings every text and switch in line with the current choices. */
    private void refresh() {
        boolean hero = side == Alignment.HERO;
        removeAll.text = tr(
            removeAllArmed > 0 ? "gui.fiskcompanions.remove_all_confirm" : "gui.fiskcompanions.remove_all");

        // Spawn tab
        heroName.text = list.selectedName();
        skinName.text = skin.label();
        random.tooltip = new String[] { tr(hero ? "gui.fiskcompanions.random" : "gui.fiskcompanions.random_villain") };
        sideHero.on = hero;
        sideVillain.on = !hero;
        countValue.text = String.valueOf(count);
        countLess.enabled = count > 1;
        countMore.enabled = count < MAX_COUNT;
        int hp = shownSpawnHealth();
        healthValue.text = tr("gui.fiskcompanions.hp", hp);
        healthValue.tooltip = new String[] { tr("gui.fiskcompanions.spawn_health"),
            EnumChatFormatting.GRAY + tr(
                spawnHealth > 0 ? "gui.fiskcompanions.spawn_health_note_custom"
                    : "gui.fiskcompanions.spawn_health_note_world"),
            EnumChatFormatting.GRAY + tr("gui.fiskcompanions.shift_hint") };
        healthReset.visible = spawnHealth > 0;
        healthReset.tooltip = new String[] { tr("gui.fiskcompanions.use_world_health") };
        healthLess.enabled = hp > CompanionSettings.MIN_HEALTH;
        healthMore.enabled = hp < CompanionSettings.MAX_HEALTH;
        bind.enabled = hero;
        bind.text = tr(bindToMe && hero ? "gui.fiskcompanions.bind_on" : "gui.fiskcompanions.bind_off");
        bind.tooltip = hero ? null : new String[] { tr("gui.fiskcompanions.bind_villain") };
        randomMore.visible = randomCharacter != null && count > 1;
        randomMore.text = tr("gui.fiskcompanions.random_more", count - 1);
        Squads.Squad squad = currentSquad();
        squadTarget.text = squad != null ? squad.name : "-";
        squadPrev.enabled = squadNext.enabled = squads().size() > 1;
        addToSquad.enabled = squad != null;
        status.visible = statusTicks > 0;

        // Squads tab
        boolean member = currentMember() != null;
        switchSide.enabled = memberSkin.enabled = removeMember.enabled = member;
        deleteSquad.enabled = squad != null;
        squadBind.text = tr(bindToMe ? "gui.fiskcompanions.bind_on" : "gui.fiskcompanions.bind_off");
        squadBind.tooltip = new String[] {
            tr(bindToMe ? "gui.fiskcompanions.squad_bind_on" : "gui.fiskcompanions.squad_bind_off") };
        spawnSquad.enabled = squad != null && !squad.members.isEmpty();
        spawnSquad.text = tr("gui.fiskcompanions.spawn_squad", squad != null ? squad.name : "-");
        if (fontRendererObj != null) {
            spawnSquad.text = fontRendererObj.trimStringToWidth(spawnSquad.text, spawnSquad.w - 8);
        }

        // Settings tab
        boolean canEdit = PacketSettingsSync.clientCanEdit;
        String[] locked = canEdit ? null : new String[] { tr("gui.fiskcompanions.settings_locked") };
        showSwitch(fightBack, PacketSettingsSync.clientFightBackPlayers);
        showSwitch(friendlyFire, PacketSettingsSync.clientAllyFriendlyFire);
        int drop = PacketSettingsSync.clientSuitDropChance;
        suitDropMode.text = tr(
            drop <= 0 ? "gui.fiskcompanions.suit_drop_never"
                : drop >= 100 ? "gui.fiskcompanions.suit_drop_always" : "gui.fiskcompanions.suit_drop_random");
        suitDropNote.text = tr(canEdit ? "gui.fiskcompanions.suit_drop_note" : "gui.fiskcompanions.suit_drop_locked");
        for (Button b : new Button[] { fightBack, friendlyFire, suitDropModePrev, suitDropModeNext }) {
            b.enabled = canEdit;
            b.tooltip = locked;
        }
        for (int row = 0; row < values.length; ++row) {
            int v = value(row);
            boolean range = row < 2;
            values[row].text = tr(range ? "gui.fiskcompanions.blocks" : "gui.fiskcompanions.hp", v);
            values[row].tooltip = locked != null ? locked : new String[] { tr("gui.fiskcompanions.shift_hint") };
            less[row].enabled = canEdit && v > (range ? CompanionSettings.MIN_RANGE : CompanionSettings.MIN_HEALTH);
            more[row].enabled = canEdit && v < (range ? CompanionSettings.MAX_RANGE : CompanionSettings.MAX_HEALTH);
            less[row].tooltip = more[row].tooltip = locked;
        }
    }

    private static void showSwitch(Button b, boolean on) {
        b.on = on;
        b.text = tr(on ? "gui.fiskcompanions.on" : "gui.fiskcompanions.off");
    }

    @Override
    protected void onClick(Button button) {
        int steps = isShiftKeyDown() ? 5 : 1;
        if (button == removeAll) {
            if (removeAllArmed > 0) {
                CommonProxy.network.sendToServer(new PacketRemoveAll());
                mc.displayGuiScreen(null);
                return;
            }
            removeAllArmed = CONFIRM_TICKS; // second click within 3 s confirms
        } else if (button == spawn) {
            spawnSelected();
            return;
        } else if (button == spawnSquad) {
            spawnCurrentSquad();
            return;
        } else if (button == sideHero) setSide(Alignment.HERO);
        else if (button == sideVillain) setSide(Alignment.VILLAIN);
        else if (button == bind || button == squadBind) bindToMe = !bindToMe;
        else if (button == skinPrev) setSkin(skin.previous());
        else if (button == skinNext) setSkin(skin.next());
        else if (button == skinBrowse) {
            mc.displayGuiScreen(new GuiSkinBrowser(this, skin, this::setSkin));
            return;
        } else if (button == random) pickRandom();
        else if (button == countLess) count = Math.max(1, count - 1);
        else if (button == countMore) count = Math.min(MAX_COUNT, count + 1);
        else if (button == healthLess) changeSpawnHealth(-steps);
        else if (button == healthMore) changeSpawnHealth(steps);
        else if (button == healthReset) spawnHealth = 0;
        else if (button == squadPrev) selectSquad((selectedSquad + squads().size() - 1) % squads().size());
        else if (button == squadNext) selectSquad((selectedSquad + 1) % squads().size());
        else if (button == addToSquad) addToSquad();
        else if (button == duplicateAdd) addMember(duplicateKey);
        else if (button == duplicateRemove) removeDuplicate();
        else if (!clickedSquads(button)) clickedSettings(button, steps);
        refresh();
    }

    private boolean clickedSquads(Button button) {
        Squads.Squad squad = currentSquad();
        Squads.Member member = currentMember();
        if (button == newSquad) {
            Squads.Squad created = new Squads.Squad();
            created.name = tr("gui.fiskcompanions.new_squad_name", squads().size() + 1);
            squads().add(created);
            selectSquad(squads().size() - 1);
            squadList.scrollToSelected();
        } else if (button == deleteSquad && squad != null) {
            squads().remove(squad);
            selectSquad(selectedSquad);
        } else if (button == removeMember && member != null) {
            squad.members.remove(members.selected);
            members.selected = -1;
        } else if (button == switchSide && member != null) {
            member.side = member.alignment()
                .opposite()
                .name();
        } else if (button == memberSkin && member != null) {
            member.skin = member.baseSkin()
                .next()
                .name();
        } else {
            return false;
        }
        Squads.save();
        fillSquads();
        return true;
    }

    private void clickedSettings(Button button, int steps) {
        if (button == fightBack) {
            PacketSettingsSync.clientFightBackPlayers = !PacketSettingsSync.clientFightBackPlayers;
        } else if (button == friendlyFire) {
            PacketSettingsSync.clientAllyFriendlyFire = !PacketSettingsSync.clientAllyFriendlyFire;
        } else if (button == suitDropModePrev || button == suitDropModeNext) {
            // Disabled, Random, Always; any other chance (an older world's slider value) counts as Random
            int[] chances = { 0, RANDOM_DROP, 100 };
            int drop = PacketSettingsSync.clientSuitDropChance;
            int mode = drop <= 0 ? 0 : drop >= 100 ? 2 : 1;
            PacketSettingsSync.clientSuitDropChance = chances[(mode + (button == suitDropModeNext ? 1 : 2)) % 3];
        } else {
            int row = 0;
            while (row < values.length && button != less[row] && button != more[row]) ++row;
            if (row == values.length) {
                return;
            }
            changeValue(row, button == more[row] ? steps : -steps);
        }
        CommonProxy.network.sendToServer(
            new PacketUpdateSettings(
                PacketSettingsSync.clientFightBackPlayers,
                PacketSettingsSync.clientAllyFriendlyFire,
                PacketSettingsSync.clientHeroRange,
                PacketSettingsSync.clientVillainRange,
                PacketSettingsSync.clientHeroHealth,
                PacketSettingsSync.clientVillainHealth,
                PacketSettingsSync.clientSuitDropChance));
    }

    private static int value(int row) {
        switch (row) {
            case 0:
                return PacketSettingsSync.clientHeroRange;
            case 1:
                return PacketSettingsSync.clientVillainRange;
            case 2:
                return PacketSettingsSync.clientHeroHealth;
            default:
                return PacketSettingsSync.clientVillainHealth;
        }
    }

    /** Steps a value row, clamped to the allowed range (the server clamps again). */
    private static void changeValue(int row, int steps) {
        if (row < 2) {
            int v = CompanionSettings.clampRange(value(row) + steps * CompanionSettings.RANGE_STEP);
            if (row == 0) PacketSettingsSync.clientHeroRange = v;
            else PacketSettingsSync.clientVillainRange = v;
        } else {
            int v = CompanionSettings.clampHealth(value(row) + steps * CompanionSettings.HEALTH_STEP);
            if (row == 2) PacketSettingsSync.clientHeroHealth = v;
            else PacketSettingsSync.clientVillainHealth = v;
        }
    }

    /** Health the next Spawn will give: the player's own value, else the world setting for the side. */
    private static int shownSpawnHealth() {
        if (spawnHealth > 0) {
            return spawnHealth;
        }
        return side == Alignment.HERO ? PacketSettingsSync.clientHeroHealth : PacketSettingsSync.clientVillainHealth;
    }

    /** Steps the next spawn's health; the first step starts from the world value. */
    private static void changeSpawnHealth(int steps) {
        spawnHealth = CompanionSettings.clampHealth(shownSpawnHealth() + steps * CompanionSettings.HEALTH_STEP);
    }

    private static void setSide(Alignment newSide) {
        if (side != newSide) {
            side = newSide;
            randomCharacter = null; // that pick was for the other side
        }
    }

    private void setSkin(BaseSkin newSkin) {
        skin = newSkin;
        figure.setSkin(newSkin);
    }

    /** Shows a random character of the chosen side (another one than last time) in one of its suits. */
    private void pickRandom() {
        List<CharacterRoster.Pick> picks = roster.pick(side, 1, mc.theWorld.rand, randomCharacter);
        if (picks.isEmpty()) {
            setStatus(tr("gui.fiskcompanions.random_none"));
            return;
        }
        CharacterRoster.Pick pick = picks.get(0);
        select(FiskBridge.keyOf(pick.suit));
        randomCharacter = pick.character;
    }

    private void select(String heroKey) {
        lastHero = heroKey;
        search.setText("");
        list.setFilter("");
        list.select(heroKey);
        figure.show(heroKey);
    }

    /** Adds the selected hero to the squad, or asks first if it's already in it. */
    private void addToSquad() {
        Squads.Squad squad = currentSquad();
        HeroIteration iter = FiskBridge.lookup(list.selectedKey());
        if (squad == null || iter == null) {
            return;
        }
        for (Squads.Member m : squad.members) {
            if (m.hero.equals(list.selectedKey())) {
                duplicateKey = m.hero;
                duplicateText.text = tr("gui.fiskcompanions.duplicate", FiskBridge.displayName(iter), squad.name);
                openPopup("duplicate");
                return;
            }
        }
        addMember(list.selectedKey());
    }

    private void addMember(String heroKey) {
        Squads.Squad squad = currentSquad();
        squad.members.add(new Squads.Member(heroKey, side, skin));
        Squads.save();
        fillSquads();
        setStatus(tr("gui.fiskcompanions.added", squad.name));
    }

    private void removeDuplicate() {
        Squads.Squad squad = currentSquad();
        for (int i = 0; i < squad.members.size(); ++i) {
            if (squad.members.get(i).hero.equals(duplicateKey)) {
                squad.members.remove(i);
                break;
            }
        }
        members.selected = -1;
        Squads.save();
        fillSquads();
        setStatus(tr("gui.fiskcompanions.removed_from", squad.name));
    }

    private void setStatus(String text) {
        status.text = text;
        statusTicks = STATUS_TICKS;
    }

    private void spawnSelected() {
        String key = list.selectedKey();
        if (FiskBridge.lookup(key) == null) {
            return;
        }
        List<Spawning.Entry> entries = new ArrayList<>();
        entries.add(new Spawning.Entry(key, side, skin));
        if (randomCharacter != null) {
            // A random pick with a count is a random group: the previewed character plus other ones.
            for (CharacterRoster.Pick p : roster.pick(side, count - 1, mc.theWorld.rand, randomCharacter)) {
                entries.add(new Spawning.Entry(FiskBridge.keyOf(p.suit), side, skin));
            }
        } else {
            while (entries.size() < count) {
                entries.add(new Spawning.Entry(key, side, skin));
            }
        }
        CommonProxy.network.sendToServer(new PacketSpawnHeroes(entries, bindToMe, spawnHealth));
        mc.displayGuiScreen(null);
    }

    private void spawnCurrentSquad() {
        Squads.Squad squad = currentSquad();
        if (squad == null) {
            return;
        }
        List<Spawning.Entry> entries = new ArrayList<>();
        for (Squads.Member m : squad.members) {
            if (FiskBridge.lookup(m.hero) != null) {
                entries.add(new Spawning.Entry(m.hero, m.alignment(), m.baseSkin()));
            }
        }
        if (!entries.isEmpty()) {
            CommonProxy.network.sendToServer(new PacketSpawnHeroes(entries, bindToMe));
        }
        mc.displayGuiScreen(null);
    }

    @Override
    protected void onSelect(ListBox box) {
        if (box == heroes) {
            list.clicked();
            lastHero = list.selectedKey();
            randomCharacter = null;
            figure.show(lastHero);
        } else if (box == squadList) {
            selectSquad(squadList.selected);
        }
        refresh();
    }

    @Override
    protected void onType(TextField field) {
        if (field == search) {
            list.setFilter(field.getText());
            return;
        }
        Squads.Squad squad = currentSquad();
        String name = field.getText()
            .trim();
        if (squad != null && !name.isEmpty()) {
            squad.name = name;
            fillSquads();
            refresh();
        }
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        figure.tick();
        if (statusTicks > 0) --statusTicks;
        if (removeAllArmed > 0) --removeAllArmed;
        refresh(); // the server's answer may arrive after the menu opened
    }

    // ---- 3D preview ----

    @Override
    protected void drawSlot(Slot slot, int x, int y, int mouseX, int mouseY, float partialTicks) {
        figure.draw(fontRendererObj, x, y, slot.w, slot.h, partialTicks);
    }

    @Override
    protected void onSlotClick(Slot slot, int mouseX, int mouseY, int button) {
        figure.mousePressed(mouseX, button);
    }

    @Override
    protected void mouseClickMove(int x, int y, int button, long time) {
        super.mouseClickMove(x, y, button, time);
        figure.mouseDragged(x);
    }

    @Override
    protected void mouseMovedOrUp(int x, int y, int which) {
        super.mouseMovedOrUp(x, y, which);
        if (which == 0) figure.mouseReleased();
    }

    // ---- dev self-test hooks: real mouse clicks wherever a player would click ----

    private void tap(Element e) {
        int x = left + e.x + e.w / 2, y = top + e.y - scrollOf(e) + e.h / 2;
        mouseClicked(x, y, 0);
        mouseMovedOrUp(x, y, 0);
    }

    /** Selects a hero, as clicking its row would. */
    public void selectForTest(String heroKey) {
        select(heroKey);
        randomCharacter = null;
        refresh();
    }

    /** Switches the skin selector under the preview, as clicking its arrows would. */
    public void setSkinForTest(BaseSkin newSkin) {
        if (newSkin.group != null) setSkin(newSkin); // the arrows don't go there
        while (skin != newSkin) tap(skinNext);
    }

    /** Opens the skin browser, as clicking its button would. */
    public void browseForTest() {
        tap(skinBrowse);
    }

    /** Selects a hero and presses Add to squad; returns true if the duplicate warning came up. */
    public boolean addToSquadForTest(String heroKey) {
        selectForTest(heroKey);
        tap(addToSquad);
        return "duplicate".equals(getPopup());
    }

    /** Clicks Health - / + until the next spawn has this health. */
    public void setSpawnHealthForTest(int health) {
        showTab(TAB_SPAWN);
        for (int i = 0; i < 50 && shownSpawnHealth() != health; ++i) {
            tap(shownSpawnHealth() < health ? healthMore : healthLess);
        }
    }

    /** Selects a hero and presses Spawn (count 1), as a player would. */
    public void spawnForTest(String heroKey, Alignment newSide) {
        tap(newSide == Alignment.HERO ? sideHero : sideVillain);
        count = 1;
        selectForTest(heroKey);
        tap(spawn);
    }

    /** Presses the Random button with the given side and returns the tooltip it showed. */
    public String randomForTest(Alignment newSide) {
        showTab(TAB_SPAWN);
        tap(newSide == Alignment.HERO ? sideHero : sideVillain);
        tap(random);
        return random.tooltip[0];
    }

    /** Sets side and count and presses Random. */
    public void previewRandomForTest(Alignment newSide, int newCount) {
        showTab(TAB_SPAWN);
        tap(newSide == Alignment.HERO ? sideHero : sideVillain);
        while (count < newCount) tap(countMore);
        tap(random);
    }

    /** As {@link #previewRandomForTest}, then presses Spawn. */
    public void spawnRandomForTest(Alignment newSide, int newCount) {
        previewRandomForTest(newSide, newCount);
        tap(spawn);
        count = 1;
    }

    /** Drags across the character box by {@code dx} pixels; returns how far the character turned. */
    public float dragPreviewForTest(int dx) {
        int x = left + preview.x + preview.w / 2, y = top + preview.y + 60;
        float before = figure.getYaw();
        mouseClicked(x, y, 0);
        mouseClickMove(x + dx, y, 0, 50L);
        mouseMovedOrUp(x + dx, y, 0);
        return figure.getYaw() - before;
    }

    /** Clicks an arrow of the suit drop selector; returns the chance it chose. */
    public int stepSuitDropForTest(boolean next) {
        tap(next ? suitDropModeNext : suitDropModePrev);
        return PacketSettingsSync.clientSuitDropChance;
    }

    /** Clicks - or + of a settings row this many times. */
    public void changeValueForTest(int row, int steps) {
        for (int i = 0; i < Math.abs(steps); ++i) tap(steps > 0 ? more[row] : less[row]);
    }

    /** Clicks the theme selector's right arrow; the Settings tab must be scrolled down to it. */
    public String nextThemeForTest() {
        tap(themeNext);
        return getTheme();
    }

    /** How far the Settings tab is scrolled. */
    public int settingsScrollForTest() {
        return scrollOf(themeNext);
    }

    /** Answers the duplicate warning with Cancel. */
    public void cancelDuplicateForTest() {
        tap(duplicateCancel);
    }

    /** Picks a squad in the "< Squad >" selector. */
    public void selectSquadNamed(String name) {
        for (int i = 0; i < squads().size(); ++i) {
            if (squads().get(i).name.equals(name)) {
                selectSquad(i);
                refresh();
                return;
            }
        }
    }

    /** Clicks Remove all twice, as a player confirming it. */
    public void removeAllForTest() {
        tap(removeAll);
        tap(removeAll);
    }

    /** Selects the squad with this name and presses its Spawn button, as a player would. */
    public void spawnSquadNamed(String name) {
        showTab(TAB_SQUADS);
        selectSquadNamed(name);
        tap(spawnSquad);
    }
}
