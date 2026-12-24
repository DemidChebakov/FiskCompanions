package com.dchebakov.fiskcompanions.client.gui;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.dchebakov.fiskcompanions.CommonProxy;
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
 * <li>Spawn: pick a hero (searchable list + 3D preview), side, owner and count; spawn it or add it to a squad.</li>
 * <li>Squads: saved profiles (e.g. Avengers) spawned with one button; create, rename, delete, edit members.</li>
 * <li>Settings: the world's friendly-fire rules (singleplayer host or ops).</li>
 * </ul>
 */
@SideOnly(Side.CLIENT)
public class GuiHeroSpawner extends GuiScreen {

    public static final int TAB_SPAWN = 0, TAB_SQUADS = 1, TAB_SETTINGS = 2;

    private static final int W = 404;
    private static final int H = 226;
    private static final int SQUAD_ROWS = 10;
    private static final int MAX_COUNT = 10;

    private static final int BTN_TAB = 0; // 0..2
    private static final int BTN_DONE = 3, BTN_REMOVE_ALL = 4;
    private static final int BTN_SIDE = 10, BTN_BIND = 11, BTN_LESS = 12, BTN_MORE = 13, BTN_RANDOM = 14,
        BTN_SPAWN = 15, BTN_ADD = 16, BTN_SQUAD_PREV = 17, BTN_SQUAD_NEXT = 18, BTN_DUP_ADD = 19;
    private static final int BTN_DUP_REMOVE = 25, BTN_DUP_CANCEL = 26, BTN_SKIN_PREV = 27, BTN_SKIN_NEXT = 28,
        BTN_MEMBER_SKIN = 29;
    private static final int CONFIRM_TICKS = 60;
    private static final int STATUS_TICKS = 60;
    private static final int BTN_NEW = 20, BTN_DELETE = 21, BTN_REMOVE = 22, BTN_SWITCH = 23, BTN_SPAWN_SQUAD = 24;
    private static final int BTN_FIGHT_BACK = 30, BTN_FRIENDLY_FIRE = 31;
    /** Settings value rows: hero range, villain range, hero health, villain health; each has a - and a + button. */
    private static final int BTN_VALUE_LESS = 32, BTN_VALUE_MORE = 36;
    private static final int ROWS = 4;
    /** Spawn tab gear button and its options popup (Bind to me, per-spawn health, suit drop chance). */
    private static final int BTN_GEAR = 40, BTN_POP_BIND = 41, BTN_POP_HP_LESS = 42, BTN_POP_HP_MORE = 43,
        BTN_POP_DEFAULT = 44, BTN_POP_DONE = 45, BTN_POP_DROP = 46;
    private static final int POP_W = 196, POP_H = 170;
    private static final String[] ROW_LABELS = { "gui.fiskcompanions.hero_range", "gui.fiskcompanions.villain_range",
        "gui.fiskcompanions.hero_health", "gui.fiskcompanions.villain_health" };

    // State that survives reopening the menu during a session.
    private static int tab = TAB_SPAWN;
    private static String lastHero = "";
    /** Character the Random button picked, or null if the suit was picked by hand. */
    private static String randomCharacter;
    private static Alignment side = Alignment.HERO;
    private static boolean bind = true;
    private static int count = 1;
    /** Max health for the next Spawn, or 0 to follow the world setting for the side. */
    private static int spawnHealth;
    private static int selectedSquad;
    private static BaseSkin skin = BaseSkin.PLAYER;

    private final HeroListWidget list = new HeroListWidget();
    private final CharacterRoster roster = new CharacterRoster(list.all);
    private final HeroPreview preview = new HeroPreview();
    private GuiTextField search;
    private GuiTextField squadName;
    private final List<GuiButton> spawnButtons = new ArrayList<>();
    private final List<GuiButton> squadButtons = new ArrayList<>();
    private final List<GuiButton> settingsButtons = new ArrayList<>();
    private final List<GuiButton> popupButtons = new ArrayList<>();
    private GuiButton sideButton, bindButton, randomButton, gearButton, fightBackButton, friendlyFireButton;
    private PercentSlider dropSlider;
    private boolean popupOpen;
    private int popX, popY;
    private int left, top, contentTop;
    private int selectedMember = -1;
    private int squadScroll, memberScroll;
    private GuiButton removeAllButton, addButton;
    /** Ticks left to click Remove all a second time. */
    private int removeAllArmed;
    /** Hero waiting for the duplicate decision (Add again / Remove it / Cancel), or null. */
    private String duplicateKey;
    private String status = "";
    private int statusTicks;

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        left = (width - W) / 2;
        top = Math.max(2, (height - H) / 2);
        contentTop = top + 32;
        buttonList.clear();
        spawnButtons.clear();
        squadButtons.clear();
        settingsButtons.clear();
        popupButtons.clear();

        String[] tabs = { "gui.fiskcompanions.tab.spawn", "gui.fiskcompanions.tab.squads",
            "gui.fiskcompanions.tab.settings" };
        for (int i = 0; i < tabs.length; ++i) {
            buttonList.add(new SizedButton(BTN_TAB + i, left + i * 84, top + 12, 80, 16, tr(tabs[i])));
        }
        buttonList.add(new SizedButton(BTN_DONE, left + W - 56, top + 12, 56, 16, tr("gui.done")));
        buttonList.add(removeAllButton = new SizedButton(BTN_REMOVE_ALL, left + 254, top + 12, 88, 16, ""));

        // Spawn tab: preview | search + list | options column
        if (lastHero.isEmpty() && !list.all.isEmpty()) {
            lastHero = FiskBridge.keyOf(list.all.get(0));
        }
        list.selectedKey = lastHero;
        preview.setBounds(left, contentTop, 80, 128);
        preview.setSkin(skin);
        preview.addSkinButtons(spawnButtons, BTN_SKIN_PREV, BTN_SKIN_NEXT);
        search = new GuiTextField(fontRendererObj, left + 86, contentTop, 196, 12);
        list.setBounds(left + 86, contentTop + 16, 196, 12);
        list.setFilter("");
        list.scrollToSelected();
        preview.show(lastHero);
        int cx = left + 288;
        int cw = W - 288;
        spawnButtons.add(sideButton = new SizedButton(BTN_SIDE, cx, contentTop, cw, 18, ""));
        spawnButtons.add(new SizedButton(BTN_LESS, cx, contentTop + 21, 20, 18, "-"));
        spawnButtons.add(new SizedButton(BTN_MORE, cx + cw - 20, contentTop + 21, 20, 18, "+"));
        spawnButtons.add(randomButton = new SizedButton(BTN_RANDOM, cx, contentTop + 42, cw, 18, ""));
        // [Spawn] [gear]: the gear opens the spawn options (Bind to me, health)
        spawnButtons.add(new SizedButton(BTN_SPAWN, cx, contentTop + 66, cw - 22, 20, tr("gui.fiskcompanions.spawn")));
        spawnButtons.add(gearButton = new SizedButton(BTN_GEAR, cx + cw - 20, contentTop + 66, 20, 20, ""));
        // "< Squad >": which squad Add to squad goes to
        spawnButtons.add(new SizedButton(BTN_SQUAD_PREV, cx, contentTop + 93, 18, 18, "<"));
        spawnButtons.add(new SizedButton(BTN_SQUAD_NEXT, cx + cw - 18, contentTop + 93, 18, 18, ">"));
        spawnButtons.add(
            addButton = new SizedButton(BTN_ADD, cx, contentTop + 114, cw, 18, tr("gui.fiskcompanions.add_to_squad")));
        // Duplicate warning answers: [Add] [Remove] [x], replacing Add to squad while the warning is shown.
        int half = (cw - 18 - 4) / 2;
        spawnButtons
            .add(new SizedButton(BTN_DUP_ADD, cx, contentTop + 114, half, 18, tr("gui.fiskcompanions.dup_add")));
        spawnButtons.add(
            new SizedButton(
                BTN_DUP_REMOVE,
                cx + half + 2,
                contentTop + 114,
                half,
                18,
                tr("gui.fiskcompanions.dup_remove")));
        spawnButtons.add(new SizedButton(BTN_DUP_CANCEL, cx + cw - 18, contentTop + 114, 18, 18, "x"));

        // Spawn options popup, over the hero list
        popX = left + 86;
        popY = contentTop + 16;
        int pw = POP_W - 16;
        popupButtons.add(bindButton = new SizedButton(BTN_POP_BIND, popX + 8, popY + 20, pw, 18, ""));
        popupButtons.add(new SizedButton(BTN_POP_HP_LESS, popX + 8, popY + 56, 20, 18, "-"));
        popupButtons.add(new SizedButton(BTN_POP_HP_MORE, popX + POP_W - 28, popY + 56, 20, 18, "+"));
        popupButtons.add(
            new SizedButton(BTN_POP_DEFAULT, popX + 8, popY + 77, pw, 18, tr("gui.fiskcompanions.use_world_health")));
        popupButtons.add(
            dropSlider = new PercentSlider(
                BTN_POP_DROP,
                popX + 8,
                popY + 114,
                pw,
                v -> v == 0 ? tr("gui.fiskcompanions.suit_drop_off") : tr("gui.fiskcompanions.suit_drop", v),
                v -> {
                    PacketSettingsSync.clientSuitDropChance = v;
                    sendSettings();
                }));
        popupButtons
            .add(new SizedButton(BTN_POP_DONE, popX + (POP_W - 60) / 2, popY + POP_H - 22, 60, 16, tr("gui.done")));

        // Squads tab: squad list | members
        squadName = new GuiTextField(fontRendererObj, left, contentTop + 138, 130, 12);
        squadButtons.add(new SizedButton(BTN_NEW, left, contentTop + 116, 63, 18, tr("gui.fiskcompanions.new_squad")));
        squadButtons
            .add(new SizedButton(BTN_DELETE, left + 67, contentTop + 116, 63, 18, tr("gui.fiskcompanions.delete")));
        int mx = left + 136;
        squadButtons.add(new SizedButton(BTN_REMOVE, mx, contentTop + 116, 88, 18, tr("gui.fiskcompanions.remove")));
        squadButtons
            .add(new SizedButton(BTN_SWITCH, mx + 90, contentTop + 116, 88, 18, tr("gui.fiskcompanions.switch_side")));
        squadButtons.add(
            new SizedButton(BTN_MEMBER_SKIN, mx + 180, contentTop + 116, 88, 18, tr("gui.fiskcompanions.member_skin")));
        squadButtons.add(new SizedButton(BTN_SPAWN_SQUAD, mx, contentTop + 138, 268, 20, ""));

        // Settings tab
        settingsButtons.add(fightBackButton = new SizedButton(BTN_FIGHT_BACK, left + 52, contentTop, 300, 18, ""));
        settingsButtons
            .add(friendlyFireButton = new SizedButton(BTN_FRIENDLY_FIRE, left + 52, contentTop + 44, 300, 18, ""));
        for (int row = 0; row < ROWS; ++row) {
            int y = rowY(row);
            settingsButtons.add(new SizedButton(BTN_VALUE_LESS + row, left + 212, y, 20, 16, "-"));
            settingsButtons.add(new SizedButton(BTN_VALUE_MORE + row, left + 342, y, 20, 16, "+"));
        }

        buttonList.addAll(spawnButtons);
        buttonList.addAll(squadButtons);
        buttonList.addAll(settingsButtons);
        buttonList.addAll(popupButtons);
        selectSquad(selectedSquad);
        refresh();
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        Squads.save();
    }

    private static String tr(String key, Object... args) {
        return StatCollector.translateToLocalFormatted(key, args);
    }

    private List<Squads.Squad> squads() {
        return Squads.all();
    }

    private Squads.Squad currentSquad() {
        List<Squads.Squad> all = squads();
        return selectedSquad >= 0 && selectedSquad < all.size() ? all.get(selectedSquad) : null;
    }

    private void selectSquad(int index) {
        selectedSquad = Math.max(0, Math.min(index, squads().size() - 1));
        selectedMember = -1;
        memberScroll = 0;
        Squads.Squad squad = currentSquad();
        squadName.setText(squad != null ? squad.name : "");
    }

    /** Shows the active tab's controls and updates button labels. */
    private void refresh() {
        if (tab != TAB_SPAWN) popupOpen = false;
        for (GuiButton b : spawnButtons) b.visible = tab == TAB_SPAWN && !popupOpen;
        for (GuiButton b : popupButtons) b.visible = popupOpen;
        for (GuiButton b : squadButtons) b.visible = tab == TAB_SQUADS;
        for (GuiButton b : settingsButtons) b.visible = tab == TAB_SETTINGS;
        for (int i = 0; i < 3; ++i) {
            ((GuiButton) buttonList.get(BTN_TAB + i)).enabled = tab != i;
        }
        sideButton.displayString = side.color + tr(side.translationKey());
        bindButton.displayString = tr(bind ? "gui.fiskcompanions.bind_on" : "gui.fiskcompanions.bind_off");
        bindButton.enabled = side == Alignment.HERO;
        if (side != Alignment.HERO) {
            bindButton.displayString = tr("gui.fiskcompanions.bind_villain");
        }
        randomButton.displayString = tr(
            side == Alignment.HERO ? "gui.fiskcompanions.random" : "gui.fiskcompanions.random_villain");
        dropSlider.enabled = PacketSettingsSync.clientCanEdit;
        dropSlider.setValue(PacketSettingsSync.clientSuitDropChance);
        for (GuiButton b : popupButtons) {
            if (b.id == BTN_POP_DEFAULT) {
                b.enabled = spawnHealth > 0;
            } else if (b.id == BTN_POP_HP_LESS) {
                b.enabled = shownSpawnHealth() > CompanionSettings.MIN_HEALTH;
            } else if (b.id == BTN_POP_HP_MORE) {
                b.enabled = shownSpawnHealth() < CompanionSettings.MAX_HEALTH;
            }
        }
        Squads.Squad squad = currentSquad();
        for (GuiButton b : squadButtons) {
            if (b.id == BTN_SPAWN_SQUAD) {
                b.displayString = tr("gui.fiskcompanions.spawn_squad", squad != null ? squad.name : "-");
                b.enabled = squad != null && !squad.members.isEmpty();
            } else if (b.id == BTN_REMOVE || b.id == BTN_SWITCH || b.id == BTN_MEMBER_SKIN) {
                b.enabled = squad != null && selectedMember >= 0 && selectedMember < squad.members.size();
            } else if (b.id == BTN_DELETE) {
                b.enabled = squad != null;
            }
        }
        for (GuiButton b : spawnButtons) {
            if (b.id == BTN_ADD) {
                b.enabled = squad != null;
                b.visible &= duplicateKey == null;
            } else if (b.id == BTN_DUP_ADD || b.id == BTN_DUP_REMOVE || b.id == BTN_DUP_CANCEL) {
                b.visible &= duplicateKey != null;
            } else if (b.id == BTN_SQUAD_PREV || b.id == BTN_SQUAD_NEXT) {
                b.enabled = squads().size() > 1;
            }
        }
        removeAllButton.displayString = removeAllArmed > 0
            ? EnumChatFormatting.RED + tr("gui.fiskcompanions.remove_all_confirm")
            : tr("gui.fiskcompanions.remove_all");
        boolean canEdit = PacketSettingsSync.clientCanEdit;
        fightBackButton.displayString = tr(
            PacketSettingsSync.clientFightBackPlayers ? "gui.fiskcompanions.fight_back_on"
                : "gui.fiskcompanions.fight_back_off");
        friendlyFireButton.displayString = tr(
            PacketSettingsSync.clientAllyFriendlyFire ? "gui.fiskcompanions.friendly_fire_on"
                : "gui.fiskcompanions.friendly_fire_off");
        fightBackButton.enabled = friendlyFireButton.enabled = canEdit;
        for (GuiButton b : settingsButtons) {
            if (b.id >= BTN_VALUE_LESS && b.id < BTN_VALUE_MORE + ROWS) {
                b.enabled = canEdit;
            }
        }
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        Squads.Squad squad = currentSquad();
        switch (button.id) {
            case BTN_TAB:
            case BTN_TAB + 1:
            case BTN_TAB + 2:
                tab = button.id - BTN_TAB;
                break;
            case BTN_DONE:
                mc.displayGuiScreen(null);
                return;
            case BTN_SIDE:
                side = side.opposite();
                randomCharacter = null; // that pick was for the other side
                break;
            case BTN_BIND:
            case BTN_POP_BIND:
                bind = !bind;
                break;
            case BTN_GEAR:
                popupOpen = true;
                duplicateKey = null;
                break;
            case BTN_POP_DONE:
                popupOpen = false;
                break;
            case BTN_POP_HP_LESS:
            case BTN_POP_HP_MORE:
                changeSpawnHealth((button.id == BTN_POP_HP_MORE ? 1 : -1) * (isShiftKeyDown() ? 5 : 1));
                break;
            case BTN_POP_DEFAULT:
                spawnHealth = 0;
                break;
            case BTN_LESS:
                count = Math.max(1, count - 1);
                break;
            case BTN_MORE:
                count = Math.min(MAX_COUNT, count + 1);
                break;
            case BTN_RANDOM:
                pickRandom();
                break;
            case BTN_SPAWN:
                spawnSelected();
                return;
            case BTN_ADD:
                addToSquad(squad, list.selectedKey);
                break;
            case BTN_DUP_ADD:
                if (squad != null && duplicateKey != null) {
                    squad.members.add(new Squads.Member(duplicateKey, side, skin));
                    Squads.save();
                    setStatus(tr("gui.fiskcompanions.added", squad.name));
                }
                duplicateKey = null;
                break;
            case BTN_DUP_REMOVE:
                if (squad != null && duplicateKey != null) {
                    for (int i = 0; i < squad.members.size(); ++i) {
                        if (squad.members.get(i).hero.equals(duplicateKey)) {
                            squad.members.remove(i);
                            break;
                        }
                    }
                    Squads.save();
                    setStatus(tr("gui.fiskcompanions.removed_from", squad.name));
                }
                duplicateKey = null;
                break;
            case BTN_DUP_CANCEL:
                duplicateKey = null;
                break;
            case BTN_SQUAD_PREV:
            case BTN_SQUAD_NEXT:
                if (!squads().isEmpty()) {
                    int n = squads().size();
                    selectSquad((selectedSquad + (button.id == BTN_SQUAD_NEXT ? 1 : n - 1)) % n);
                }
                duplicateKey = null;
                break;
            case BTN_REMOVE_ALL:
                if (removeAllArmed > 0) {
                    CommonProxy.network.sendToServer(new PacketRemoveAll());
                    mc.displayGuiScreen(null);
                    return;
                }
                removeAllArmed = CONFIRM_TICKS; // second click within 3 s confirms
                break;
            case BTN_NEW:
                Squads.Squad created = new Squads.Squad();
                created.name = tr("gui.fiskcompanions.new_squad_name", squads().size() + 1);
                squads().add(created);
                Squads.save();
                selectSquad(squads().size() - 1);
                break;
            case BTN_DELETE:
                if (squad != null) {
                    squads().remove(squad);
                    Squads.save();
                    selectSquad(selectedSquad);
                }
                break;
            case BTN_REMOVE:
                if (squad != null && selectedMember >= 0 && selectedMember < squad.members.size()) {
                    squad.members.remove(selectedMember);
                    selectedMember = -1;
                    Squads.save();
                }
                break;
            case BTN_SWITCH:
                if (squad != null && selectedMember >= 0 && selectedMember < squad.members.size()) {
                    Squads.Member m = squad.members.get(selectedMember);
                    m.side = m.alignment()
                        .opposite()
                        .name();
                    Squads.save();
                }
                break;
            case BTN_MEMBER_SKIN:
                if (squad != null && selectedMember >= 0 && selectedMember < squad.members.size()) {
                    Squads.Member m = squad.members.get(selectedMember);
                    m.skin = m.baseSkin()
                        .next()
                        .name();
                    Squads.save();
                }
                break;
            case BTN_SKIN_PREV:
            case BTN_SKIN_NEXT:
                preview.actionPerformed(button);
                skin = preview.getSkin();
                break;
            case BTN_SPAWN_SQUAD:
                spawnSquad(squad);
                return;
            case BTN_FIGHT_BACK:
                PacketSettingsSync.clientFightBackPlayers = !PacketSettingsSync.clientFightBackPlayers;
                sendSettings();
                break;
            case BTN_FRIENDLY_FIRE:
                PacketSettingsSync.clientAllyFriendlyFire = !PacketSettingsSync.clientAllyFriendlyFire;
                sendSettings();
                break;
            default:
                if (button.id >= BTN_VALUE_LESS && button.id < BTN_VALUE_MORE + ROWS) {
                    boolean more = button.id >= BTN_VALUE_MORE;
                    int row = button.id - (more ? BTN_VALUE_MORE : BTN_VALUE_LESS);
                    int steps = (more ? 1 : -1) * (isShiftKeyDown() ? 5 : 1);
                    changeValue(row, steps);
                    sendSettings();
                }
                break;
        }
        refresh();
    }

    /** Adds the hero to the squad, or asks first if it's already in it. */
    private void addToSquad(Squads.Squad squad, String heroKey) {
        if (squad == null || FiskBridge.lookup(heroKey) == null) {
            return;
        }
        for (Squads.Member m : squad.members) {
            if (m.hero.equals(heroKey)) {
                duplicateKey = heroKey;
                return;
            }
        }
        squad.members.add(new Squads.Member(heroKey, side, skin));
        Squads.save();
        setStatus(tr("gui.fiskcompanions.added", squad.name));
    }

    private void setStatus(String text) {
        status = text;
        statusTicks = STATUS_TICKS;
    }

    private void sendSettings() {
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

    private int rowY(int row) {
        return contentTop + 104 + row * 20 + (row >= 2 ? 2 : 0);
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

    /** World max health for the side being spawned. */
    private static int worldHealth() {
        return side == Alignment.HERO ? PacketSettingsSync.clientHeroHealth : PacketSettingsSync.clientVillainHealth;
    }

    /** Health the next Spawn will give: the gear menu's value, else the world setting. */
    private static int shownSpawnHealth() {
        return spawnHealth > 0 ? spawnHealth : worldHealth();
    }

    /** Steps the gear menu's health; the first step starts from the world value. */
    private static void changeSpawnHealth(int steps) {
        spawnHealth = CompanionSettings.clampHealth(shownSpawnHealth() + steps * CompanionSettings.HEALTH_STEP);
    }

    /** Test hook: what the Settings tab shows and changes. */
    public void changeValueForTest(int row, int steps) {
        changeValue(row, steps);
        sendSettings();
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
        list.selectedKey = lastHero = heroKey;
        search.setText("");
        list.setFilter("");
        list.scrollToSelected();
        preview.show(heroKey);
    }

    private void spawnSelected() {
        if (FiskBridge.lookup(list.selectedKey) == null) {
            return;
        }
        List<Spawning.Entry> entries = new ArrayList<>();
        entries.add(new Spawning.Entry(list.selectedKey, side, skin));
        if (randomCharacter != null) {
            // A random pick with a count is a random group: the previewed character plus other ones.
            for (CharacterRoster.Pick p : roster.pick(side, count - 1, mc.theWorld.rand, randomCharacter)) {
                entries.add(new Spawning.Entry(FiskBridge.keyOf(p.suit), side, skin));
            }
        } else {
            while (entries.size() < count) {
                entries.add(new Spawning.Entry(list.selectedKey, side, skin));
            }
        }
        CommonProxy.network.sendToServer(new PacketSpawnHeroes(entries, bind, spawnHealth));
        mc.displayGuiScreen(null);
    }

    private void spawnSquad(Squads.Squad squad) {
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
            CommonProxy.network.sendToServer(new PacketSpawnHeroes(entries, bind));
        }
        mc.displayGuiScreen(null);
    }

    // ---- dev self-test hooks ----

    public void showTab(int newTab) {
        tab = newTab;
        refresh();
    }

    /** Switches the skin selector under the preview, as clicking its arrows would. */
    public void setSkinForTest(BaseSkin newSkin) {
        skin = newSkin;
        preview.setSkin(newSkin);
    }

    /** Selects a hero and presses Add to squad; returns true if the duplicate warning came up. */
    public boolean addToSquadForTest(String heroKey) {
        list.selectedKey = lastHero = heroKey;
        randomCharacter = null;
        addToSquad(currentSquad(), heroKey);
        refresh();
        return duplicateKey != null;
    }

    /** Opens the gear popup and sets its health, as clicking + / - would; 0 = Use world health. */
    public void openSpawnOptionsForTest(int health) {
        showTab(TAB_SPAWN);
        actionPerformed(gearButton);
        spawnHealth = health > 0 ? CompanionSettings.clampHealth(health) : 0;
        refresh();
    }

    /** Selects a hero and presses Spawn (count 1), as a player would. */
    public void spawnForTest(String heroKey, Alignment newSide) {
        actionPerformed(buttonById(BTN_POP_DONE));
        side = newSide;
        count = 1;
        randomCharacter = null;
        select(heroKey);
        spawnSelected();
    }

    /** Presses the Random button with the given side and returns the label it showed. */
    public String randomForTest(Alignment newSide) {
        side = newSide;
        refresh();
        actionPerformed(randomButton);
        return randomButton.displayString;
    }

    /** Closes the gear popup, sets side and count and presses Random. */
    public void previewRandomForTest(Alignment newSide, int newCount) {
        popupOpen = false;
        side = newSide;
        count = newCount;
        showTab(TAB_SPAWN);
        actionPerformed(randomButton);
    }

    /** As {@link #previewRandomForTest}, then presses Spawn. */
    public void spawnRandomForTest(Alignment newSide, int newCount) {
        previewRandomForTest(newSide, newCount);
        actionPerformed(buttonById(BTN_SPAWN));
        count = 1;
    }

    /** Drags across the character box by {@code dx} pixels; returns how far the character turned. */
    public float dragPreviewForTest(int dx) {
        int x = preview.x + preview.w / 2, y = preview.y + 60;
        float before = preview.getYaw();
        mouseClicked(x, y, 0);
        mouseClickMove(x + dx, y, 0, 50L);
        mouseMovedOrUp(x + dx, y, 0);
        return preview.getYaw() - before;
    }

    public boolean isPopupOpen() {
        return popupOpen;
    }

    /** Clicks the suit drop slider at {@code from}, drags it to {@code to} (0-1 along the bar) and lets go. */
    public int dragSuitDropForTest(float from, float to) {
        int y = dropSlider.yPosition + 10;
        int end = dropSlider.xPosition + Math.round(to * (dropSlider.width - 1));
        mouseClicked(dropSlider.xPosition + Math.round(from * (dropSlider.width - 1)), y, 0);
        dropSlider.drawButton(mc, end, y); // vanilla sliders follow the mouse when drawn
        mouseMovedOrUp(end, y, 0);
        return dropSlider.getValue();
    }

    /** Answers the duplicate warning with the close (x) button. */
    public void cancelDuplicateForTest() {
        actionPerformed(buttonById(BTN_DUP_CANCEL));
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
        actionPerformed(removeAllButton);
        actionPerformed(removeAllButton);
    }

    private GuiButton buttonById(int id) {
        for (Object o : buttonList) {
            if (((GuiButton) o).id == id) return (GuiButton) o;
        }
        return null;
    }

    /** Selects the squad with this name and presses its Spawn button, as a player would. */
    public void spawnSquadNamed(String name) {
        for (int i = 0; i < squads().size(); ++i) {
            if (squads().get(i).name.equals(name)) {
                selectSquad(i);
                spawnSquad(currentSquad());
                return;
            }
        }
    }

    // ---- input ----

    @Override
    protected void keyTyped(char c, int key) {
        if (popupOpen) {
            if (key == Keyboard.KEY_ESCAPE) {
                popupOpen = false;
                refresh();
            }
            return;
        }
        if (tab == TAB_SPAWN && search.textboxKeyTyped(c, key)) {
            list.setFilter(search.getText());
        } else if (tab == TAB_SQUADS && squadName.textboxKeyTyped(c, key)) {
            Squads.Squad squad = currentSquad();
            if (squad != null && !squadName.getText()
                .trim()
                .isEmpty()) {
                squad.name = squadName.getText()
                    .trim();
                refresh();
            }
        } else {
            super.keyTyped(c, key);
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        super.mouseClicked(x, y, button);
        if (popupOpen) {
            preview.mouseClicked(x, y, button); // beside the popup: it can still be turned
            return;
        }
        if (tab == TAB_SPAWN) {
            search.mouseClicked(x, y, button);
            if (list.mouseClicked(x, y)) {
                lastHero = list.selectedKey;
                randomCharacter = null;
                preview.show(lastHero);
                duplicateKey = null;
                refresh();
            }
            preview.mouseClicked(x, y, button);
        } else if (tab == TAB_SQUADS) {
            squadName.mouseClicked(x, y, button);
            int row = rowAt(left, 130, x, y);
            if (row >= 0 && squadScroll + row < squads().size()) {
                selectSquad(squadScroll + row);
                refresh();
            }
            row = rowAt(left + 136, 268, x, y);
            Squads.Squad squad = currentSquad();
            if (row >= 0 && squad != null && memberScroll + row < squad.members.size()) {
                selectedMember = memberScroll + row;
                refresh();
            }
        }
    }

    private int rowAt(int x0, int w, int mx, int my) {
        if (mx < x0 || mx >= x0 + w || my < contentTop || my >= contentTop + SQUAD_ROWS * HeroListWidget.ROW_H) {
            return -1;
        }
        return (my - contentTop) / HeroListWidget.ROW_H;
    }

    @Override
    protected void mouseClickMove(int x, int y, int button, long time) {
        super.mouseClickMove(x, y, button, time);
        preview.mouseDragged(x);
    }

    @Override
    protected void mouseMovedOrUp(int x, int y, int which) {
        super.mouseMovedOrUp(x, y, which);
        if (which == 0) {
            preview.mouseReleased();
        }
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0) {
            return;
        }
        int dir = wheel > 0 ? -1 : 1;
        if (tab == TAB_SPAWN && !popupOpen) {
            list.scroll(wheel);
        } else if (tab == TAB_SQUADS) {
            int mx = Mouse.getEventX() * width / mc.displayWidth;
            Squads.Squad squad = currentSquad();
            if (mx < left + 133) {
                squadScroll = Math.max(0, Math.min(Math.max(0, squads().size() - SQUAD_ROWS), squadScroll + dir));
            } else if (squad != null) {
                memberScroll = Math
                    .max(0, Math.min(Math.max(0, squad.members.size() - SQUAD_ROWS), memberScroll + dir));
            }
        }
    }

    @Override
    public void updateScreen() {
        search.updateCursorCounter();
        squadName.updateCursorCounter();
        preview.tick();
        if (statusTicks > 0) --statusTicks;
        if (removeAllArmed > 0 && --removeAllArmed == 0) {
            refresh();
        }
        if (tab == TAB_SETTINGS || popupOpen) {
            refresh(); // the server's answer may arrive after the menu opened
        }
    }

    // ---- drawing ----

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRendererObj, tr("gui.fiskcompanions.spawner_title"), width / 2, top + 2, 0xFFFFFF);
        if (tab == TAB_SPAWN) {
            drawSpawnTab(mouseX, mouseY, partialTicks);
        } else if (tab == TAB_SQUADS) {
            drawSquadsTab(mouseX, mouseY);
        } else {
            drawSettingsTab();
        }
        if (popupOpen) {
            drawPopup();
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
        if (tab == TAB_SPAWN && !popupOpen) {
            drawGear(gearButton.xPosition + 4, gearButton.yPosition + 4, gearButton.enabled);
            if (mouseX >= gearButton.xPosition && mouseX < gearButton.xPosition + gearButton.width
                && mouseY >= gearButton.yPosition
                && mouseY < gearButton.yPosition + gearButton.height) {
                drawGearTooltip(mouseX, mouseY);
            }
        }
    }

    /** 11x11 gear drawn over the square button next to Spawn. */
    private static final String[] GEAR = { "....###....", ".##.###.##.", ".#########.", "..###.###..", "###.....###",
        "###.....###", "###.....###", "..###.###..", ".#########.", ".##.###.##.", "....###...." };

    private void drawGear(int x, int y, boolean enabled) {
        int color = enabled ? 0xFFE0E0E0 : 0xFFA0A0A0;
        for (int r = 0; r < GEAR.length; ++r) {
            for (int c = 0; c < GEAR[r].length(); ++c) {
                if (GEAR[r].charAt(c) == '#') {
                    drawRect(x + c + 1, y + r + 1, x + c + 2, y + r + 2, 0xFF3F3F3F);
                    drawRect(x + c, y + r, x + c + 1, y + r + 1, color);
                }
            }
        }
    }

    private void drawGearTooltip(int mouseX, int mouseY) {
        List<String> lines = new ArrayList<>();
        lines.add(tr("gui.fiskcompanions.spawn_options"));
        lines.add(
            EnumChatFormatting.GRAY
                + (side == Alignment.HERO ? bindButton.displayString : tr("gui.fiskcompanions.bind_villain")));
        lines.add(EnumChatFormatting.GRAY + healthLine());
        int w = 0;
        for (String l : lines) w = Math.max(w, fontRendererObj.getStringWidth(l));
        int x = Math.min(mouseX + 10, width - w - 6);
        int y = mouseY + 10;
        drawRect(x - 3, y - 3, x + w + 3, y + lines.size() * 10 + 1, 0xF0100010);
        for (int i = 0; i < lines.size(); ++i) {
            drawString(fontRendererObj, lines.get(i), x, y + i * 10, 0xFFFFFF);
        }
    }

    private String healthLine() {
        int hp = shownSpawnHealth();
        return spawnHealth > 0 ? tr("gui.fiskcompanions.spawn_health_custom", hp, hp / 2)
            : tr("gui.fiskcompanions.spawn_health_world", hp, hp / 2);
    }

    private void drawPopup() {
        drawRect(popX - 1, popY - 1, popX + POP_W + 1, popY + POP_H + 1, 0xFF000000);
        drawRect(popX, popY, popX + POP_W, popY + POP_H, 0xFF2A2A2A);
        drawCenteredString(
            fontRendererObj,
            tr("gui.fiskcompanions.spawn_options"),
            popX + POP_W / 2,
            popY + 6,
            0xFFFFFF);
        drawString(fontRendererObj, tr("gui.fiskcompanions.spawn_health"), popX + 8, popY + 44, 0xAAAAAA);
        int hp = shownSpawnHealth();
        String value = tr("gui.fiskcompanions.health_value", hp, hp / 2);
        drawCenteredString(fontRendererObj, value, popX + POP_W / 2, popY + 61, spawnHealth > 0 ? 0xFFFFA0 : 0xAAAAAA);
        String note = spawnHealth > 0 ? tr("gui.fiskcompanions.spawn_health_note_custom")
            : tr("gui.fiskcompanions.spawn_health_note_world");
        drawCenteredString(
            fontRendererObj,
            fontRendererObj.trimStringToWidth(note, POP_W - 8),
            popX + POP_W / 2,
            popY + 99,
            0x888888);
        String dropNote = tr(
            PacketSettingsSync.clientCanEdit ? "gui.fiskcompanions.suit_drop_note"
                : "gui.fiskcompanions.suit_drop_locked");
        drawCenteredString(
            fontRendererObj,
            fontRendererObj.trimStringToWidth(dropNote, POP_W - 8),
            popX + POP_W / 2,
            popY + 137,
            0x888888);
    }

    private void drawSpawnTab(int mouseX, int mouseY, float partialTicks) {
        preview.draw(fontRendererObj, partialTicks);
        search.drawTextBox();
        list.draw(fontRendererObj, mouseX, mouseY);
        if (popupOpen) {
            return;
        }
        int cx = left + 288;
        String c = tr("gui.fiskcompanions.count", count);
        drawCenteredString(fontRendererObj, c, cx + (W - 288) / 2, contentTop + 26, 0xFFFFFF);
        Squads.Squad squad = currentSquad();
        String squadLabel = squad != null ? squad.name : "-";
        drawCenteredString(
            fontRendererObj,
            fontRendererObj.trimStringToWidth(squadLabel, W - 288 - 40),
            cx + (W - 288) / 2,
            contentTop + 98,
            0xFFFFFF);
        int ty = contentTop + 136;
        if (duplicateKey != null) {
            HeroIteration dup = FiskBridge.lookup(duplicateKey);
            String warning = tr(
                "gui.fiskcompanions.duplicate",
                dup != null ? FiskBridge.displayName(dup) : duplicateKey,
                squadLabel);
            for (Object line : fontRendererObj.listFormattedStringToWidth(warning, W - 288)) {
                drawString(fontRendererObj, (String) line, cx, ty, 0xFFAA33);
                ty += 10;
            }
        } else if (statusTicks > 0) {
            drawString(fontRendererObj, fontRendererObj.trimStringToWidth(status, W - 288), cx, ty, 0x77DD77);
        } else {
            HeroIteration iter = FiskBridge.lookup(list.selectedKey);
            String name = iter != null ? FiskBridge.displayName(iter) : "-";
            drawString(fontRendererObj, fontRendererObj.trimStringToWidth(name, W - 288), cx, ty, 0xFFFF55);
            if (randomCharacter != null && count > 1) {
                drawString(
                    fontRendererObj,
                    tr("gui.fiskcompanions.random_more", count - 1),
                    cx,
                    ty + 10,
                    side == Alignment.HERO ? 0x77DD77 : 0xDD7777);
            }
        }
    }

    private void drawSquadsTab(int mouseX, int mouseY) {
        int rowsH = SQUAD_ROWS * HeroListWidget.ROW_H;
        drawRect(left - 1, contentTop - 1, left + 131, contentTop + rowsH + 1, 0xFF000000);
        drawRect(left, contentTop, left + 130, contentTop + rowsH, 0xFF202020);
        List<Squads.Squad> all = squads();
        for (int i = 0; i < SQUAD_ROWS && squadScroll + i < all.size(); ++i) {
            int idx = squadScroll + i;
            int ry = contentTop + i * HeroListWidget.ROW_H;
            if (idx == selectedSquad) drawRect(left, ry, left + 130, ry + HeroListWidget.ROW_H, 0xFF3A5A8A);
            Squads.Squad s = all.get(idx);
            String label = s.name + EnumChatFormatting.GRAY + " (" + s.members.size() + ")";
            drawString(fontRendererObj, fontRendererObj.trimStringToWidth(label, 124), left + 3, ry + 2, 0xFFFFFF);
        }
        int mx = left + 136;
        drawRect(mx - 1, contentTop - 1, mx + 269, contentTop + rowsH + 1, 0xFF000000);
        drawRect(mx, contentTop, mx + 268, contentTop + rowsH, 0xFF202020);
        Squads.Squad squad = currentSquad();
        if (squad != null) {
            for (int i = 0; i < SQUAD_ROWS && memberScroll + i < squad.members.size(); ++i) {
                int idx = memberScroll + i;
                int ry = contentTop + i * HeroListWidget.ROW_H;
                if (idx == selectedMember) drawRect(mx, ry, mx + 268, ry + HeroListWidget.ROW_H, 0xFF3A5A8A);
                Squads.Member m = squad.members.get(idx);
                HeroIteration iter = FiskBridge.lookup(m.hero);
                String name = iter != null ? FiskBridge.displayName(iter)
                    : EnumChatFormatting.DARK_GRAY + m.hero + " " + tr("gui.fiskcompanions.not_installed");
                Alignment a = m.alignment();
                String sideLabel = EnumChatFormatting.GRAY + tr(
                    m.baseSkin()
                        .translationKey())
                    + "  "
                    + a.color
                    + tr(a.translationKey());
                drawString(fontRendererObj, fontRendererObj.trimStringToWidth(name, 170), mx + 3, ry + 2, 0xFFFFFF);
                drawString(
                    fontRendererObj,
                    sideLabel,
                    mx + 265 - fontRendererObj.getStringWidth(sideLabel),
                    ry + 2,
                    0xFFFFFF);
            }
            if (squad.members.isEmpty()) {
                drawCenteredString(
                    fontRendererObj,
                    tr("gui.fiskcompanions.squad_empty"),
                    mx + 134,
                    contentTop + 40,
                    0x999999);
            }
        }
        squadName.drawTextBox();
        drawString(fontRendererObj, tr("gui.fiskcompanions.squad_name_hint"), left, contentTop + 154, 0x777777);
        drawString(
            fontRendererObj,
            tr(bind ? "gui.fiskcompanions.squad_bind_on" : "gui.fiskcompanions.squad_bind_off"),
            mx,
            contentTop + 162,
            0x999999);
    }

    private void drawSettingsTab() {
        int x = left + 52;
        drawString(fontRendererObj, tr("gui.fiskcompanions.fight_back_desc1"), x, contentTop + 21, 0xAAAAAA);
        drawString(fontRendererObj, tr("gui.fiskcompanions.fight_back_desc2"), x, contentTop + 31, 0xAAAAAA);
        drawString(fontRendererObj, tr("gui.fiskcompanions.friendly_fire_desc1"), x, contentTop + 65, 0xAAAAAA);
        drawString(fontRendererObj, tr("gui.fiskcompanions.friendly_fire_desc2"), x, contentTop + 75, 0xAAAAAA);
        drawString(fontRendererObj, tr("gui.fiskcompanions.limits_hint"), x, contentTop + 92, 0xAAAAAA);
        for (int row = 0; row < ROWS; ++row) {
            int y = rowY(row);
            drawString(fontRendererObj, tr(ROW_LABELS[row]), x, y + 4, 0xFFFFFF);
            int v = value(row);
            String text = row < 2 ? tr("gui.fiskcompanions.blocks", v)
                : tr("gui.fiskcompanions.health_value", v, v / 2);
            drawCenteredString(fontRendererObj, text, left + 287, y + 4, 0xFFFFA0);
        }
        drawString(
            fontRendererObj,
            tr(
                PacketSettingsSync.clientCanEdit ? "gui.fiskcompanions.settings_world"
                    : "gui.fiskcompanions.settings_locked"),
            x,
            contentTop + 190,
            PacketSettingsSync.clientCanEdit ? 0x77AA77 : 0xCC7777);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
