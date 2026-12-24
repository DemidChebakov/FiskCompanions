package com.dchebakov.fiskcompanions.client.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.util.EnumChatFormatting;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import com.dchebakov.fiskcompanions.client.MenuTheme;
import com.dchebakov.fiskcompanions.entity.BaseSkin;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * The skin library as a grid of 3 x 3 Steve models, opened from under the preview of both menus. A click marks a skin,
 * Use skin or a double click takes it and goes back; Back and Esc go back without a change.
 */
@SideOnly(Side.CLIENT)
public class GuiSkinBrowser extends SkinBrowserMenuLayout {

    private static final int COLUMNS = 3;
    private static final long DOUBLE_CLICK = 400L;
    private static final ModelBiped BODY = new ModelBiped();

    private final GuiScreen parent;
    private final Consumer<BaseSkin> onPick;
    private final Slot[] cells = { cell1, cell2, cell3, cell4, cell5, cell6, cell7, cell8, cell9 };
    private final Label[] names = { name1, name2, name3, name4, name5, name6, name7, name8, name9 };
    /** Group ids in the order of the list; null = all. */
    private final List<String> groupIds = new ArrayList<>();
    private final List<BaseSkin> shown = new ArrayList<>();
    private BaseSkin selected;
    /** First row of the grid on screen. */
    private int row;
    private boolean draggingTrack;
    private BaseSkin clicked;
    private long clickedAt;

    public GuiSkinBrowser(GuiScreen parent, BaseSkin current, Consumer<BaseSkin> onPick) {
        this.parent = parent;
        this.onPick = onPick;
        this.selected = current;
        setTheme(MenuTheme.get());
        List<BaseSkin> all = BaseSkin.library();
        groupIds.add(null);
        for (BaseSkin s : all) if (!groupIds.contains(s.group)) groupIds.add(s.group);
        groups.rows.clear();
        for (String id : groupIds) {
            long n = all.stream()
                .filter(s -> id == null || id.equals(s.group))
                .count();
            groups.rows
                .add(tr("fiskcompanions.skins." + (id == null ? "all" : id)) + "\t" + EnumChatFormatting.GRAY + n);
        }
        groups.selected = 0;
        filter();
        scrollTo(shown.indexOf(selected) / COLUMNS - 1);
    }

    /** Shows the skins of the selected group whose name contains the search text. */
    private void filter() {
        String q = search.getText()
            .trim()
            .toLowerCase(Locale.ROOT), group = groupIds.get(groups.selected);
        shown.clear();
        for (BaseSkin s : BaseSkin.library()) {
            if ((group == null || group.equals(s.group)) && s.label()
                .toLowerCase(Locale.ROOT)
                .contains(q)) shown.add(s);
        }
        found.text = shown.size() + " / "
            + BaseSkin.library()
                .size();
        noMatch.visible = shown.isEmpty();
        scrollTo(0);
    }

    private int maxRow() {
        return Math.max(0, (shown.size() + COLUMNS - 1) / COLUMNS - cells.length / COLUMNS);
    }

    private void scrollTo(int to) {
        row = Math.max(0, Math.min(maxRow(), to));
        refresh();
    }

    private BaseSkin at(int cell) {
        int i = row * COLUMNS + cell;
        return i < shown.size() ? shown.get(i) : null;
    }

    private void refresh() {
        for (int i = 0; i < cells.length; ++i) {
            BaseSkin s = at(i);
            cells[i].visible = names[i].visible = s != null;
            if (s == null) continue;
            boolean marked = s == selected;
            cells[i].border = marked ? use.hoverBorder : track.border;
            names[i].text = s.label();
            names[i].color = marked ? use.hoverBorder : groups.color;
        }
        use.enabled = selected.group != null;
    }

    private void back() {
        mc.displayGuiScreen(parent);
    }

    private void take() {
        onPick.accept(selected);
        back();
    }

    @Override
    protected void onClick(Button button) {
        if (button == use) take();
        else if (button == cancel || button == done) back();
    }

    @Override
    protected void onSelect(ListBox box) {
        filter();
    }

    @Override
    protected void onType(TextField field) {
        filter();
    }

    @Override
    protected void onSlotClick(Slot slot, int mouseX, int mouseY, int button) {
        if (button != 0) return;
        if (slot == track) {
            draggingTrack = true;
            dragTrack(mouseY);
            return;
        }
        for (int i = 0; i < cells.length; ++i) {
            if (cells[i] != slot) continue;
            selected = at(i);
            long now = Minecraft.getSystemTime();
            boolean twice = selected == clicked && now - clickedAt < DOUBLE_CLICK;
            clicked = selected;
            clickedAt = now;
            refresh();
            if (twice) take();
            return;
        }
    }

    // ---- scrolling ----

    private int thumbHeight() {
        int rows = maxRow() + cells.length / COLUMNS;
        return Math.max(12, (track.h - 2) * cells.length / COLUMNS / rows);
    }

    private void dragTrack(int mouseY) {
        int free = Math.max(1, track.h - 2 - thumbHeight());
        scrollTo(Math.round((mouseY - top - track.y - 1 - thumbHeight() / 2) * maxRow() / (float) free));
    }

    @Override
    protected void mouseClickMove(int x, int y, int button, long time) {
        super.mouseClickMove(x, y, button, time);
        if (draggingTrack) dragTrack(y);
    }

    @Override
    protected void mouseMovedOrUp(int x, int y, int which) {
        super.mouseMovedOrUp(x, y, which);
        if (which == 0) draggingTrack = false;
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0 && Mouse.getEventX() * width / mc.displayWidth >= left + cell1.x)
            scrollTo(row + (wheel > 0 ? -1 : 1));
    }

    @Override
    protected void keyTyped(char c, int key) {
        int page = cells.length / COLUMNS;
        if (key == Keyboard.KEY_ESCAPE) back();
        else if (key == Keyboard.KEY_RETURN && use.enabled) take();
        else if (key == Keyboard.KEY_UP) scrollTo(row - 1);
        else if (key == Keyboard.KEY_DOWN) scrollTo(row + 1);
        else if (key == Keyboard.KEY_PRIOR) scrollTo(row - page);
        else if (key == Keyboard.KEY_NEXT) scrollTo(row + page);
        else super.keyTyped(c, key);
    }

    // ---- drawing ----

    @Override
    protected void drawSlot(Slot slot, int x, int y, int mouseX, int mouseY, float partialTicks) {
        if (slot == track) {
            if (maxRow() > 0) {
                int at = y + 1 + (slot.h - 2 - thumbHeight()) * row / maxRow();
                drawRect(x + 1, at, x + slot.w - 1, at + thumbHeight(), groups.scrollbar);
            }
            return;
        }
        for (int i = 0; i < cells.length; ++i) {
            if (cells[i] != slot || at(i) == null) continue;
            boolean over = mouseX >= x && mouseX < x + slot.w && mouseY >= y && mouseY < y + slot.h;
            float yaw = over ? Minecraft.getSystemTime() % 3600L / 10.0F : 25.0F; // the one under the mouse turns
            drawBody(at(i), x + slot.w / 2, y + 3, (slot.h - 16) / 2.0F, yaw);
        }
    }

    /**
     * A standing Steve model, {@code scale} pixels per block, with the top of its head at y. The parts are drawn one by
     * one: Fisk hooks the model's own render method and expects an entity there.
     */
    private void drawBody(BaseSkin skin, int x, int y, float scale, float yaw) {
        mc.getTextureManager()
            .bindTexture(skin.texture);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT);
        GL11.glPushMatrix();
        GL11.glTranslatef(x, y + scale * 0.5F, 50.0F);
        GL11.glScalef(-scale, scale, scale);
        GL11.glRotatef(180.0F, 0.0F, 0.0F, 1.0F);
        GL11.glRotatef(135.0F, 0.0F, 1.0F, 0.0F);
        RenderHelper.enableStandardItemLighting(); // the same light as the preview in the other menus
        GL11.glRotatef(-135.0F, 0.0F, 1.0F, 0.0F);
        GL11.glRotatef(-10.0F, 1.0F, 0.0F, 0.0F);
        GL11.glRotatef(180.0F - yaw, 0.0F, 1.0F, 0.0F);
        GL11.glScalef(-1.0F, -1.0F, 1.0F);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL12.GL_RESCALE_NORMAL);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        for (ModelRenderer part : new ModelRenderer[] { BODY.bipedHead, BODY.bipedBody, BODY.bipedRightArm,
            BODY.bipedLeftArm, BODY.bipedRightLeg, BODY.bipedLeftLeg, BODY.bipedHeadwear }) {
            part.render(0.0625F);
        }
        GL11.glPopMatrix();
        RenderHelper.disableStandardItemLighting();
        GL11.glPopAttrib();
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    // ---- dev self-test hooks: real mouse clicks wherever a player would click ----

    private void tap(Element e) {
        mouseClicked(left + e.x + e.w / 2, top + e.y + e.h / 2, 0);
        mouseMovedOrUp(left + e.x + e.w / 2, top + e.y + e.h / 2, 0);
    }

    public int rowForTest() {
        return row;
    }

    /** Types into the search field; returns how many skins are left. */
    public int searchForTest(String text) {
        search.setText(text);
        filter();
        return shown.size();
    }

    /** Clicks a group of the list; returns how many skins it shows. */
    public int groupForTest(int index) {
        mouseClicked(left + groups.x + 10, top + groups.y + 1 + index * groups.rowH + 4, 0);
        return shown.size();
    }

    /** Clicks a cell and returns the skin that got marked. */
    public BaseSkin clickForTest(int cell) {
        tap(cells[cell]);
        return selected;
    }

    public void useForTest() {
        tap(use);
    }

    public void backForTest() {
        tap(cancel);
    }
}
