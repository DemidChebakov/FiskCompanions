package com.dchebakov.fiskcompanions.client.gui;

import com.dchebakov.fiskcompanions.CommonProxy;
import com.dchebakov.fiskcompanions.client.MenuTheme;
import com.dchebakov.fiskcompanions.entity.Alignment;
import com.dchebakov.fiskcompanions.entity.BaseSkin;
import com.dchebakov.fiskcompanions.entity.EntityFiskHero;
import com.dchebakov.fiskcompanions.network.PacketConfigureHero;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Edit one existing character (right-click it with the Hero Configurator): pick any loaded hero, set Hero/Villain,
 * optionally bind to yourself. A 3D preview of the selected suit sits left of the list.
 */
@SideOnly(Side.CLIENT)
public class GuiHeroConfigurator extends HeroConfiguratorMenuLayout {

    private final EntityFiskHero hero;
    private final HeroList list = new HeroList(heroes, noMatch);
    private final HeroPreview figure = new HeroPreview();
    private Alignment alignment;
    private boolean bindToMe, opened;

    public GuiHeroConfigurator(EntityFiskHero hero) {
        this.hero = hero;
        this.alignment = hero.getAlignment();
        this.bindToMe = hero.getOwnerId() == null;
        setTheme(MenuTheme.get());
        figure.setSkin(hero.getSkin());
        list.setFilter("");
        list.select(hero.getHeroKey());
        figure.show(list.selectedKey());
        refresh();
    }

    @Override
    public void initGui() {
        super.initGui();
        if (!opened) {
            opened = true;
            search.setFocused(true);
        }
    }

    private void refresh() {
        heroName.text = list.selectedName();
        found.text = list.size() + " / " + list.all.size();
        skinName.text = figure.getSkin()
            .label();
        sideHero.on = alignment == Alignment.HERO;
        sideVillain.on = !sideHero.on;
        bind.enabled = sideHero.on;
        bind.text = tr(bindToMe && sideHero.on ? "gui.fiskcompanions.bind_on" : "gui.fiskcompanions.bind_off");
        bind.tooltip = sideHero.on ? null : new String[] { tr("gui.fiskcompanions.bind_villain") };
    }

    @Override
    protected void onClick(Button button) {
        if (button == sideHero) alignment = Alignment.HERO;
        else if (button == sideVillain) alignment = Alignment.VILLAIN;
        else if (button == bind) bindToMe = !bindToMe;
        else if (button == skinPrev) figure.setSkin(
            figure.getSkin()
                .previous());
        else if (button == skinNext) figure.setSkin(
            figure.getSkin()
                .next());
        else if (button == skinBrowse) {
            mc.displayGuiScreen(new GuiSkinBrowser(this, figure.getSkin(), this::pickSkin));
            return;
        } else if (button == apply) {
            apply();
            return;
        }
        refresh();
    }

    private void pickSkin(BaseSkin skin) {
        figure.setSkin(skin);
        refresh();
    }

    private void apply() {
        CommonProxy.network.sendToServer(
            new PacketConfigureHero(
                hero,
                list.selectedKey(),
                alignment,
                bindToMe && alignment == Alignment.HERO,
                figure.getSkin()));
        mc.displayGuiScreen(null);
    }

    @Override
    protected void onSelect(ListBox box) {
        list.clicked();
        figure.show(list.selectedKey());
        refresh();
    }

    @Override
    protected void onType(TextField field) {
        list.setFilter(field.getText());
        refresh();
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

    @Override
    public void updateScreen() {
        super.updateScreen();
        figure.tick();
    }

    // ---- dev self-test hooks ----

    /** Selects a hero as a click in the list would (updates the preview). */
    public void select(String heroKey) {
        list.select(heroKey);
        figure.show(heroKey);
        refresh();
    }

    /** Opens the skin browser, as clicking its button would. */
    public void browseForTest() {
        mouseClicked(left + skinBrowse.x + 5, top + skinBrowse.y + 5, 0);
    }

    public BaseSkin skinForTest() {
        return figure.getSkin();
    }

    /** Makes the same choices a player would click, then presses Apply. */
    public void selectAndApply(String heroKey, Alignment newAlignment, boolean bind, BaseSkin newSkin) {
        select(heroKey);
        figure.setSkin(newSkin);
        alignment = newAlignment;
        bindToMe = bind;
        mouseClicked(left + apply.x + 5, top + apply.y + 5, 0);
    }
}
