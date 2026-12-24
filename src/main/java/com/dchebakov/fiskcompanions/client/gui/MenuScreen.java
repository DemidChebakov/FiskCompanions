package com.dchebakov.fiskcompanions.client.gui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Runtime for menus made in Minecraft Menu Builder (Forge 1.7.10). Generated XxxLayout classes extend this and place
 * the elements; your own screen extends the XxxLayout class and overrides the on... and drawSlot hooks.
 * Copied in by the builder: change it there (runtime/MenuScreen.java), together with shared/draw.js.
 */
@SideOnly(Side.CLIENT)
public abstract class MenuScreen extends GuiScreen {

    private static final ResourceLocation WIDGETS = new ResourceLocation("textures/gui/widgets.png");
    /** Popups are drawn this far forward, so 3D entities in slots stay behind them. */
    private static final float POPUP_Z = 300.0F;

    public enum Kind {
        ALWAYS,
        TAB,
        POPUP
    }

    // ---- elements ----

    /** Colours are 0xAARRGGBB; 0 means "none". */
    public abstract static class Element {

        public int x, y, w, h;
        public boolean visible = true, enabled = true;
        public String[] tooltip;
        int fill, fill2, border, light, dark;
        boolean notch;

        Element(int x, int y, int w, int h) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        /** Pass fill2 = fill for a plain colour. */
        public void box(int fill, int fill2, int border, int light, int dark, boolean notch) {
            this.fill = fill;
            this.fill2 = fill2;
            this.border = border;
            this.light = light;
            this.dark = dark;
            this.notch = notch;
        }
    }

    public static class Panel extends Element {

        public Panel(int x, int y, int w, int h) {
            super(x, y, w, h);
        }
    }

    public static class Label extends Element {

        public String text = "";
        public int color = 0xFFFFFFFF;
        /** -1 left, 0 centre, 1 right. */
        public int align = -1;
        public float scale = 1.0F;
        public boolean shadow = true, cut, wrap;
        /** Text that doesn't fit moves slowly to its end and back. */
        public boolean scroll;
        public int lineHeight = 10;
        final Run run = new Run();

        public Label(int x, int y, int w, int h) {
            super(x, y, w, h);
        }
    }

    public static class Button extends Element {

        public String text = "";
        /** Rows of '#' and '.', or null. */
        public String[] icon;
        /** 0 = the usual colours. */
        public int color;
        public boolean flat;
        /** Switched on: shows the "on" colours, for switches and one-of-a-group buttons. */
        public boolean on;
        int hoverFill, hoverBorder, hoverColor, activeFill, activeColor;
        String opensTab, opensPopup;
        boolean closesPopup, exits;
        int themeStep;

        public Button(int x, int y, int w, int h) {
            super(x, y, w, h);
        }

        public void flat(int hoverFill, int hoverBorder, int hoverColor, int activeFill, int activeColor) {
            flat = true;
            this.hoverFill = hoverFill;
            this.hoverBorder = hoverBorder;
            this.hoverColor = hoverColor;
            this.activeFill = activeFill;
            this.activeColor = activeColor;
        }
    }

    public static class Slider extends Element {

        /** "{v}" is replaced by the value. */
        public String text = "";
        public int min, max = 100, value, color;
        boolean flat, dragging;
        int knob, progress;

        public Slider(int x, int y, int w, int h) {
            super(x, y, w, h);
        }

        public void flat(int knob, int progress) {
            flat = true;
            this.knob = knob;
            this.progress = progress;
        }

        public boolean isDragging() {
            return dragging;
        }
    }

    public static class TextField extends Element {

        public String placeholder = "";
        public int maxLength = 32;
        public boolean flat;
        private String initial = "";
        private GuiTextField field;

        public TextField(int x, int y, int w, int h) {
            super(x, y, w, h);
        }

        public String getText() {
            return field != null ? field.getText() : initial;
        }

        public void setText(String text) {
            initial = text;
            if (field != null) field.setText(text);
        }

        public void setFocused(boolean focused) {
            if (field != null) field.setFocused(focused);
        }
    }

    /** What a scrolling text shows and since when, so another text starts from its beginning. */
    static final class Run {

        String text = "";
        long since;
    }

    /** Names too long for their row are cut; the selected row and the one under the mouse scroll them slowly. */
    public static class ListBox extends Element {

        /** One string per row; a tab character puts the rest at the right edge. */
        public List<String> rows = new ArrayList<>();
        final Run selectedRun = new Run(), hoverRun = new Run();
        public int rowH = 11, selected = -1, scroll, color = 0xFFFFFFFF, selectedFill, hoverFill, scrollbar;

        public ListBox(int x, int y, int w, int h) {
            super(x, y, w, h);
        }

        int inset() {
            return border != 0 ? 1 : 0;
        }

        public int visibleRows() {
            return Math.max(0, (h - 2 * inset()) / rowH);
        }

        public void scrollBy(int by) {
            scroll = Math.max(0, Math.min(Math.max(0, rows.size() - visibleRows()), scroll + by));
        }

        public void scrollToSelected() {
            scroll = 0;
            if (selected >= 0) scrollBy(selected - visibleRows() / 2);
        }
    }

    /** A box whose content your screen draws in {@link MenuScreen#drawSlot}. */
    public static class Slot extends Element {

        public Slot(int x, int y, int w, int h) {
            super(x, y, w, h);
        }
    }

    public static class Texture extends Element {

        final ResourceLocation texture;
        final int u, v, uw, vh, texW, texH, slice;
        public int tint = 0xFFFFFFFF;

        public Texture(int x, int y, int w, int h, String texture, int u, int v, int uw, int vh, int texW, int texH,
            int slice) {
            super(x, y, w, h);
            this.texture = new ResourceLocation(texture);
            this.u = u;
            this.v = v;
            this.uw = uw;
            this.vh = vh;
            this.texW = texW;
            this.texH = texH;
            this.slice = Math.min(Math.min(slice, Math.min(uw, vh) / 2), Math.min(w, h) / 2);
        }
    }

    public static class Icon extends Element {

        public String[] rows;
        public int color = 0xFFFFFFFF, scale = 1;
        public boolean shadow = true;

        public Icon(int x, int y, int w, int h) {
            super(x, y, w, h);
        }
    }

    static final class Layer {

        final String id;
        final Kind kind;
        final int dim;
        final List<Element> elements;
        /** Scrolling area in menu coordinates, or sh = 0 when the layer doesn't scroll. */
        int sx, sy, sw, sh, barColor, scroll;
        boolean draggingBar;

        Layer(String id, Kind kind, int dim, Element... elements) {
            this.id = id;
            this.kind = kind;
            this.dim = dim;
            this.elements = Arrays.asList(elements);
        }

        int maxScroll() {
            if (sh == 0) return 0;
            int end = 0;
            for (Element e : elements) end = Math.max(end, e.y + e.h);
            return Math.max(0, end + 8 - sy - sh);
        }

        void scrollTo(int to) {
            scroll = Math.max(0, Math.min(maxScroll(), to));
        }

        int barHeight() {
            return Math.max(12, (sh - 4) * sh / (sh + maxScroll()));
        }

        int barY() {
            return sy + 2 + (sh - 4 - barHeight()) * scroll / Math.max(1, maxScroll());
        }
    }

    // ---- state ----

    private final List<Layer> layers = new ArrayList<>();
    private final int menuW, menuH;
    private int backTop, backBottom;
    private String tab, popup;
    private int barGrab;
    /** Areas drawing is limited to, the innermost last; each is {x, y, right, bottom} on the screen. */
    private final List<int[]> clips = new ArrayList<>();
    /** Set by themes: buttons, sliders and fields use Minecraft's own textures instead of their flat colours. */
    protected boolean vanillaLook;
    /** Top-left corner of the menu on the screen. Element coordinates are relative to it. */
    protected int left, top;

    protected MenuScreen(int menuW, int menuH, int backTop, int backBottom) {
        this.menuW = menuW;
        this.menuH = menuH;
        this.backTop = backTop;
        this.backBottom = backBottom;
    }

    protected final void layer(String id, Kind kind, int dim, Element... elements) {
        layers.add(new Layer(id, kind, dim, elements));
        if (kind == Kind.TAB && tab == null) tab = id;
    }

    /** Makes a layer scroll inside this area. */
    protected final void scroll(String id, int x, int y, int w, int h, int barColor) {
        for (Layer layer : layers) {
            if (!layer.id.equals(id)) continue;
            layer.sx = x;
            layer.sy = y;
            layer.sw = w;
            layer.sh = h;
            layer.barColor = barColor;
        }
    }

    protected final void backdrop(int top, int bottom) {
        backTop = top;
        backBottom = bottom;
    }

    protected static String tr(String key, Object... args) {
        return StatCollector.translateToLocalFormatted(key, args);
    }

    public String getTab() {
        return tab;
    }

    public String getPopup() {
        return popup;
    }

    public void showTab(String id) {
        tab = id;
        popup = null;
        onViewChanged();
    }

    public void openPopup(String id) {
        popup = id;
        onViewChanged();
    }

    public void closePopup() {
        popup = null;
        onViewChanged();
    }

    // ---- hooks for your screen ----

    /** A button was clicked. Tabs, popups and closing are already handled. */
    protected void onClick(Button button) {}

    /** A slider was let go. */
    protected void onSlide(Slider slider) {}

    /** A row was clicked; {@code list.selected} is already set. */
    protected void onSelect(ListBox list) {}

    protected void onType(TextField field) {}

    /** The mouse was pressed inside a slot. */
    protected void onSlotClick(Slot slot, int mouseX, int mouseY, int button) {}

    /** The player picked another theme; it is already showing. */
    protected void onTheme(String id) {}

    protected void stepTheme(int by) {}

    /** Another tab or popup is showing. */
    protected void onViewChanged() {}

    /** Draw a slot's content; x and y are screen coordinates of its top-left corner. Nothing shows outside the slot. */
    protected void drawSlot(Slot slot, int x, int y, int mouseX, int mouseY, float partialTicks) {}

    // ---- GuiScreen ----

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        left = (width - menuW) / 2;
        top = Math.max(2, (height - menuH) / 2);
        for (Layer layer : layers) {
            for (Element e : layer.elements) {
                if (e instanceof TextField) initField((TextField) e);
            }
        }
    }

    private void initField(TextField f) {
        String text = f.getText();
        boolean focused = f.field != null && f.field.isFocused();
        int x = left + f.x, y = top + f.y;
        f.field = f.flat ? new GuiTextField(fontRendererObj, x + 4, y + (f.h - 8) / 2, f.w - 8, 8)
            : new GuiTextField(fontRendererObj, x, y, f.w, f.h);
        f.field.setEnableBackgroundDrawing(!f.flat);
        f.field.setMaxStringLength(f.maxLength);
        f.field.setText(text);
        f.field.setFocused(focused);
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void updateScreen() {
        for (Layer layer : layers) {
            for (Element e : layer.elements) {
                if (e instanceof TextField && ((TextField) e).field != null)
                    ((TextField) e).field.updateCursorCounter();
            }
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private boolean shown(Layer layer) {
        return layer.kind == Kind.ALWAYS || layer.id.equals(layer.kind == Kind.TAB ? tab : popup);
    }

    /** Layers on screen, bottom first: always, the open tab, the open popup. */
    private List<Layer> shownLayers() {
        List<Layer> out = new ArrayList<>();
        for (Kind kind : Kind.values()) {
            for (Layer layer : layers) {
                if (layer.kind == kind && shown(layer)) out.add(layer);
            }
        }
        return out;
    }

    private boolean over(Element e, int mx, int my) {
        return mx >= left + e.x && my >= top + e.y && mx < left + e.x + e.w && my < top + e.y + e.h;
    }

    private boolean inArea(Layer l, int mx, int my) {
        return mx >= left + l.sx && mx < left + l.sx + l.sw && my >= top + l.sy && my < top + l.sy + l.sh;
    }

    /** The scrolling layer under the mouse, or null. */
    private Layer scrollLayerAt(int mx, int my) {
        List<Layer> shown = shownLayers();
        for (int i = shown.size() - 1; i >= 0; --i) {
            Layer layer = shown.get(i);
            if (layer.maxScroll() > 0 && inArea(layer, mx, my)) return layer;
            if (layer.kind == Kind.POPUP) return null;
        }
        return null;
    }

    /** How far the layer of this element is scrolled. */
    protected final int scrollOf(Element e) {
        for (Layer layer : layers) {
            if (layer.elements.contains(e)) return layer.scroll;
        }
        return 0;
    }

    /** The topmost element that reacts to the mouse here. An open popup blocks everything below it. */
    private Element elementAt(int mx, int my) {
        List<Layer> shown = shownLayers();
        for (int i = shown.size() - 1; i >= 0; --i) {
            Layer layer = shown.get(i);
            boolean outside = layer.sh > 0 && !inArea(layer, mx, my);
            for (int j = layer.elements.size() - 1; j >= 0; --j) {
                Element e = layer.elements.get(j);
                boolean reacts = e.tooltip != null
                    || !(e instanceof Panel || e instanceof Label || e instanceof Texture || e instanceof Icon);
                if (e.visible && reacts && !outside && over(e, mx, my + layer.scroll)) return e;
            }
            if (layer.kind == Kind.POPUP) return null;
        }
        return null;
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        super.mouseClicked(mx, my, button);
        Layer bar = button == 0 ? scrollLayerAt(mx, my) : null;
        if (bar != null && mx >= left + bar.sx + bar.sw - 7) {
            int y = my - top - bar.barY();
            barGrab = y >= 0 && y < bar.barHeight() ? y : bar.barHeight() / 2;
            bar.draggingBar = true;
            dragBar(bar, my);
            return;
        }
        Element hit = elementAt(mx, my);
        for (Layer layer : layers) {
            for (Element e : layer.elements) {
                if (!(e instanceof TextField)) continue;
                TextField f = (TextField) e;
                if (f == hit) {
                    f.field.setFocused(true);
                    f.field.mouseClicked(mx, f.field.yPosition, button);
                } else f.field.setFocused(false);
            }
        }
        if (hit == null || !hit.enabled) return;
        if (hit instanceof Slot) {
            onSlotClick((Slot) hit, mx, my, button);
        } else if (button != 0) {
            return;
        } else if (hit instanceof Button) {
            press((Button) hit);
        } else if (hit instanceof Slider) {
            clickSound();
            ((Slider) hit).dragging = true;
            slideTo((Slider) hit, mx);
        } else if (hit instanceof ListBox) {
            ListBox list = (ListBox) hit;
            int dy = my + scrollOf(list) - top - list.y - list.inset();
            int row = dy / list.rowH;
            if (dy >= 0 && row < list.visibleRows() && list.scroll + row < list.rows.size()) {
                list.selected = list.scroll + row;
                onSelect(list);
            }
        }
    }

    private void dragBar(Layer l, int my) {
        int free = Math.max(1, l.sh - 4 - l.barHeight());
        l.scrollTo(Math.round((my - top - barGrab - l.sy - 2) * l.maxScroll() / (float) free));
    }

    private void press(Button b) {
        if (b.opensTab != null && b.opensTab.equals(tab)) return;
        clickSound();
        if (b.opensTab != null) showTab(b.opensTab);
        if (b.opensPopup != null) openPopup(b.opensPopup);
        if (b.closesPopup) closePopup();
        if (b.themeStep != 0) stepTheme(b.themeStep);
        onClick(b);
        if (b.exits) mc.displayGuiScreen(null);
    }

    private void clickSound() {
        mc.getSoundHandler()
            .playSound(PositionedSoundRecord.func_147674_a(new ResourceLocation("gui.button.press"), 1.0F));
    }

    private void slideTo(Slider s, int mx) {
        float f = (mx - (left + s.x + 4)) / (float) (s.w - 8);
        s.value = s.min + Math.round(Math.max(0.0F, Math.min(1.0F, f)) * (s.max - s.min));
    }

    @Override
    protected void mouseClickMove(int mx, int my, int button, long time) {
        super.mouseClickMove(mx, my, button, time);
        for (Layer layer : layers) {
            if (layer.draggingBar) dragBar(layer, my);
            for (Element e : layer.elements) {
                if (e instanceof Slider && ((Slider) e).dragging) slideTo((Slider) e, mx);
            }
        }
    }

    @Override
    protected void mouseMovedOrUp(int mx, int my, int which) {
        super.mouseMovedOrUp(mx, my, which);
        if (which != 0) return;
        for (Layer layer : layers) {
            layer.draggingBar = false;
            for (Element e : layer.elements) {
                if (e instanceof Slider && ((Slider) e).dragging) {
                    ((Slider) e).dragging = false;
                    onSlide((Slider) e);
                }
            }
        }
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0) return;
        int mx = Mouse.getEventX() * width / mc.displayWidth;
        int my = height - Mouse.getEventY() * height / mc.displayHeight - 1;
        Element hit = elementAt(mx, my);
        ListBox list = hit instanceof ListBox ? (ListBox) hit : null;
        Layer layer = scrollLayerAt(mx, my);
        if (list != null && list.rows.size() > list.visibleRows()) list.scrollBy(wheel > 0 ? -1 : 1);
        else if (layer != null) layer.scrollTo(layer.scroll + (wheel > 0 ? -12 : 12));
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            if (popup != null) closePopup();
            else super.keyTyped(c, key);
            return;
        }
        for (Layer layer : shownLayers()) {
            for (Element e : layer.elements) {
                if (e instanceof TextField && e.visible && ((TextField) e).field.textboxKeyTyped(c, key)) {
                    onType((TextField) e);
                    return;
                }
            }
        }
        super.keyTyped(c, key);
    }

    // ---- drawing ----

    @Override
    public void drawScreen(int mx, int my, float partialTicks) {
        drawGradientRect(0, 0, width, height, backTop, backBottom);
        Element hit = elementAt(mx, my);
        for (Layer layer : shownLayers()) {
            GL11.glPushMatrix();
            if (layer.kind == Kind.POPUP) {
                GL11.glTranslatef(0.0F, 0.0F, POPUP_Z);
                if (layer.dim != 0) drawRect(0, 0, width, height, layer.dim);
            }
            layer.scrollTo(layer.scroll); // the content may have changed
            if (layer.sh > 0) clip(left + layer.sx, top + layer.sy, layer.sw, layer.sh);
            for (Element e : layer.elements) {
                if (e.visible) {
                    drawElement(e, left + e.x, top + e.y - layer.scroll, e == hit, mx, my, partialTicks);
                }
            }
            if (layer.sh > 0) {
                unclip();
                if (layer.maxScroll() > 0) {
                    fill(left + layer.sx + layer.sw - 5, top + layer.barY(), 3, layer.barHeight(), layer.barColor);
                }
            }
            GL11.glPopMatrix();
        }
        super.drawScreen(mx, my, partialTicks);
        if (hit != null && hit.tooltip != null) {
            GL11.glPushMatrix();
            GL11.glTranslatef(0.0F, 0.0F, POPUP_Z);
            func_146283_a(Arrays.asList(hit.tooltip), mx, my);
            GL11.glPopMatrix();
            GL11.glDisable(GL11.GL_LIGHTING);
        }
    }

    /** Limits drawing to this screen area, inside the area set before; {@link #unclip} goes back to that one. */
    private void clip(int x, int y, int w, int h) {
        int[] c = { x, y, x + w, y + h };
        if (!clips.isEmpty()) {
            int[] o = clips.get(clips.size() - 1);
            c = new int[] { Math.max(c[0], o[0]), Math.max(c[1], o[1]), Math.min(c[2], o[2]), Math.min(c[3], o[3]) };
        }
        clips.add(c);
        scissor(c);
    }

    private void unclip() {
        clips.remove(clips.size() - 1);
        if (clips.isEmpty()) GL11.glDisable(GL11.GL_SCISSOR_TEST);
        else scissor(clips.get(clips.size() - 1));
    }

    private void scissor(int[] c) {
        int s = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaleFactor();
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(
            c[0] * s,
            mc.displayHeight - c[3] * s,
            Math.max(0, c[2] - c[0]) * s,
            Math.max(0, c[3] - c[1]) * s);
    }

    /** Minecraft draws the shadow first and lets its last style (bold, colour) run on into the text itself. */
    private static String whole(String text) {
        return text.indexOf('\u00a7') < 0 ? text : text + "\u00a7r";
    }

    /** How far a text that is {@code over} pixels too long has moved: rest, 20 pixels a second, rest, back. */
    static float runOffset(long millis, float over) {
        long rest = 1200L, move = (long) (over * 50.0F), t = millis % (2L * (rest + move));
        if (t < rest) return 0.0F;
        if (t < rest + move) return (t - rest) / 50.0F;
        if (t < 2L * rest + move) return over;
        return over - (t - 2L * rest - move) / 50.0F;
    }

    /** One line of text that moves to its end and back inside {@code w} pixels; another key starts it again. */
    private void drawRunning(Run run, String key, String text, int x, int y, int w, float scale, int color,
        boolean shadow) {
        long now = Minecraft.getSystemTime();
        if (!key.equals(run.text)) {
            run.text = key;
            run.since = now;
        }
        float step = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaleFactor();
        float off = runOffset(now - run.since, fontRendererObj.getStringWidth(text) * scale - w);
        clip(x, y - 1, w, (int) Math.ceil(9 * scale) + 1);
        GL11.glPushMatrix();
        GL11.glTranslatef(x - Math.round(off * step) / step, y, 0.0F); // whole screen pixels keep it sharp
        GL11.glScalef(scale, scale, 1.0F);
        fontRendererObj.drawString(whole(text), 0, 0, color, shadow);
        GL11.glPopMatrix();
        unclip();
    }

    private void drawElement(Element e, int x, int y, boolean hover, int mx, int my, float partialTicks) {
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        if (e instanceof Label) drawLabel((Label) e, x, y);
        else if (e instanceof Button) drawButton((Button) e, x, y, hover);
        else if (e instanceof Slider) drawSlider((Slider) e, x, y);
        else if (e instanceof TextField) drawField((TextField) e, x, y);
        else if (e instanceof ListBox) drawList((ListBox) e, x, y, hover, my);
        else if (e instanceof Texture) drawTexture((Texture) e, x, y);
        else if (e instanceof Icon) {
            Icon i = (Icon) e;
            drawIcon(i.rows, x, y, i.color, i.scale, i.shadow && !dark(i.color));
        } else {
            drawBox(x, y, e.w, e.h, e.fill, e.fill2, e.border, e.light, e.dark, e.notch);
            if (e instanceof Slot) {
                int d = e.border != 0 ? 1 : 0;
                clip(x + d, y + d, e.w - 2 * d, e.h - 2 * d);
                drawSlot((Slot) e, x, y, mx, my, partialTicks);
                unclip();
            }
        }
    }

    private static void fill(int x, int y, int w, int h, int color) {
        if (w > 0 && h > 0 && color != 0) drawRect(x, y, x + w, y + h, color);
    }

    protected void drawBox(int x, int y, int w, int h, int fill, int fill2, int border, int light, int dark,
        boolean notch) {
        if (w <= 0 || h <= 0) return;
        int n = notch ? 1 : 0;
        if (border != 0) {
            fill(x + n, y, w - 2 * n, 1, border);
            fill(x + n, y + h - 1, w - 2 * n, 1, border);
            fill(x, y + 1, 1, h - 2, border);
            fill(x + w - 1, y + 1, 1, h - 2, border);
            ++x;
            ++y;
            w -= 2;
            h -= 2;
        }
        int m = border == 0 ? n : 0;
        if (m == 1) {
            fill(x + 1, y, w - 2, 1, fill);
            fill(x + 1, y + h - 1, w - 2, 1, fill2);
        }
        if (fill == fill2) fill(x, y + m, w, h - 2 * m, fill);
        else drawGradientRect(x, y + m, x + w, y + h - m, fill, fill2);
        fill(x + m, y, w - 1 - m, 1, light);
        fill(x, y + 1, 1, h - 2, light);
        fill(x + 1, y + h - 1, w - 1 - m, 1, dark);
        fill(x + w - 1, y + 1, 1, h - 2, dark);
    }

    protected static void drawIcon(String[] rows, int x, int y, int color, int scale, boolean shadow) {
        for (int pass = shadow ? 0 : 1; pass < 2; ++pass) {
            int d = pass == 0 ? scale : 0;
            int c = pass == 0 ? 0xFF3F3F3F : color;
            for (int r = 0; r < rows.length; ++r) {
                for (int i = 0; i < rows[r].length(); ++i) {
                    if (rows[r].charAt(i) == '#') fill(x + i * scale + d, y + r * scale + d, scale, scale, c);
                }
            }
        }
    }

    private void drawLabel(Label l, int x, int y) {
        FontRenderer font = fontRendererObj;
        int max = (int) (l.w / l.scale);
        if (l.scroll && font.getStringWidth(l.text) > max) {
            drawRunning(l.run, l.text, l.text, x, y, l.w, l.scale, l.color, l.shadow && !dark(l.color));
            return;
        }
        List<String> lines = new ArrayList<>();
        if (l.wrap) {
            for (Object o : font.listFormattedStringToWidth(l.text, max)) lines.add((String) o);
        } else {
            for (String s : l.text.split("\n", -1)) lines.add(l.cut ? font.trimStringToWidth(s, max) : s);
        }
        for (int i = 0; i < lines.size(); ++i) {
            float w = font.getStringWidth(lines.get(i)) * l.scale;
            int dx = l.align < 0 ? 0 : (int) (l.align == 0 ? (l.w - w) / 2 : l.w - w);
            GL11.glPushMatrix();
            GL11.glTranslatef(x + dx, y + i * l.lineHeight * l.scale, 0.0F);
            GL11.glScalef(l.scale, l.scale, 1.0F);
            font.drawString(whole(lines.get(i)), 0, 0, l.color, l.shadow && !dark(l.color));
            GL11.glPopMatrix();
        }
    }

    private void blend() {
        GL11.glEnable(GL11.GL_BLEND);
        OpenGlHelper.glBlendFunc(770, 771, 1, 0);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** Vanilla button texture that keeps its bottom edge at any height; over 20 the middle rows repeat. */
    private void drawBar(int x, int y, int w, int h, int state) {
        mc.getTextureManager()
            .bindTexture(WIDGETS);
        blend();
        int v = 46 + state * 20, l = w / 2, r = w - l, foot = h > 20 ? 3 : 2, body = Math.max(0, h - foot);
        for (int at = 0; at < body;) {
            int from = at == 0 ? 0 : 2, n = Math.min(body - at, 20 - foot - from);
            drawTexturedModalRect(x, y + at, 0, v + from, l, n);
            drawTexturedModalRect(x + l, y + at, 200 - r, v + from, r, n);
            at += n;
        }
        drawTexturedModalRect(x, y + body, 0, v + 20 - foot, l, foot);
        drawTexturedModalRect(x + l, y + body, 200 - r, v + 20 - foot, r, foot);
    }

    /** Minecraft's shadow smears dark letters on light buttons, so dark colours go without. */
    private static boolean dark(int c) {
        return (c >> 16 & 255) + (c >> 8 & 255) + (c & 255) < 200;
    }

    private void drawCaption(Element e, int x, int y, String text, String[] icon, int color) {
        int tw = fontRendererObj.getStringWidth(text), cy = y + (e.h - 8) / 2;
        if (icon == null) {
            fontRendererObj.drawString(text, x + e.w / 2 - tw / 2, cy, color, !dark(color));
            return;
        }
        int iw = icon[0].length(), ix = x + (e.w - iw - (tw > 0 ? 4 + tw : 0)) / 2;
        drawIcon(icon, ix, y + (e.h - icon.length) / 2, color, 1, !dark(color));
        if (tw > 0) fontRendererObj.drawString(text, ix + iw + 4, cy, color, !dark(color));
    }

    private void drawButton(Button b, int x, int y, boolean hover) {
        boolean open = b.opensTab != null && b.opensTab.equals(tab), active = b.on || open;
        boolean off = !b.enabled || open;
        if (!b.flat || vanillaLook) {
            drawBar(x, y, b.w, b.h, off ? 0 : hover || b.on ? 2 : 1);
            int usual = off ? 0xFFA0A0A0 : hover || b.on ? 0xFFFFFFA0 : 0xFFE0E0E0;
            int own = b.on && b.activeColor != 0 ? b.activeColor : b.color;
            drawCaption(b, x, y, b.text, b.icon, own != 0 ? own : usual);
            return;
        }
        int f = b.fill, f2 = b.fill2, edge = b.border, color = b.color != 0 ? b.color : 0xFFE0E0E0;
        if (active) {
            if (b.activeFill != 0) f = f2 = b.activeFill;
            if (b.activeColor != 0) color = b.activeColor;
        } else if (off) {
            color = 0xFF808080;
        } else if (hover) {
            if (b.hoverFill != 0) f = f2 = b.hoverFill;
            if (b.hoverBorder != 0) edge = b.hoverBorder;
            if (b.hoverColor != 0) color = b.hoverColor;
        }
        drawBox(x, y, b.w, b.h, f, f2, edge, b.light, b.dark, b.notch);
        drawCaption(b, x, y, b.text, b.icon, color);
    }

    private void drawSlider(Slider s, int x, int y) {
        int kx = x + (s.value - s.min) * (s.w - 8) / Math.max(1, s.max - s.min);
        if (s.flat && !vanillaLook) {
            drawBox(x, y, s.w, s.h, s.fill, s.fill2, s.border, s.light, s.dark, s.notch);
            fill(x + 1, y + 1, kx + 3 - x, s.h - 2, s.progress);
            fill(kx + 1, y + 1, 6, s.h - 2, s.knob);
        } else {
            drawBar(x, y, s.w, s.h, 0);
            int h = Math.min(20, s.h);
            drawTexturedModalRect(kx, y, 0, 66, 4, h - 2);
            drawTexturedModalRect(kx + 4, y, 196, 66, 4, h - 2);
            drawTexturedModalRect(kx, y + h - 2, 0, 84, 4, 2);
            drawTexturedModalRect(kx + 4, y + h - 2, 196, 84, 4, 2);
        }
        int color = s.color != 0 ? s.color : s.enabled ? 0xFFE0E0E0 : 0xFFA0A0A0;
        drawCaption(s, x, y, s.text.replace("{v}", String.valueOf(s.value)), null, color);
    }

    private void drawField(TextField f, int x, int y) {
        if (f.flat && !vanillaLook) {
            drawBox(x, y, f.w, f.h, f.fill, f.fill2, f.border, f.light, f.dark, f.notch);
        } else if (f.flat) {
            fill(x - 1, y - 1, f.w + 2, f.h + 2, 0xFFA0A0A0);
            fill(x, y, f.w, f.h, 0xFF000000);
        }
        f.field.yPosition = f.flat ? y + (f.h - 8) / 2 : y; // follows scrolling
        f.field.drawTextBox();
        if (f.getText()
            .isEmpty() && !f.field.isFocused()) {
            fontRendererObj.drawStringWithShadow(
                fontRendererObj.trimStringToWidth(f.placeholder, f.w - 8),
                x + 4,
                y + (f.h - 8) / 2,
                0xFF777777);
        }
    }

    private void drawList(ListBox l, int x, int y, boolean hover, int my) {
        drawBox(x, y, l.w, l.h, l.fill, l.fill2, l.border, l.light, l.dark, l.notch);
        l.scrollBy(0); // the rows may have changed
        FontRenderer font = fontRendererObj;
        int d = l.inset(), n = l.visibleRows(), inner = l.w - 2 * d;
        boolean bar = l.scrollbar != 0 && l.rows.size() > n;
        int w = inner - (bar ? 4 : 0), ix = x + d, iy = y + d;
        for (int i = 0; i < n && l.scroll + i < l.rows.size(); ++i) {
            int ry = iy + i * l.rowH, ty = ry + (l.rowH - 7) / 2;
            boolean over = hover && my >= ry && my < ry + l.rowH;
            fill(ix, ry, w, l.rowH, l.scroll + i == l.selected ? l.selectedFill : over ? l.hoverFill : 0);
            String[] parts = l.rows.get(l.scroll + i)
                .split("\t", 2);
            int rw = parts.length > 1 ? font.getStringWidth(parts[1]) : 0;
            int room = w - 6 - (rw > 0 ? rw + 4 : 0);
            Run run = l.scroll + i == l.selected ? l.selectedRun : over ? l.hoverRun : null;
            if (run != null && font.getStringWidth(parts[0]) > room) {
                drawRunning(run, (l.scroll + i) + parts[0], parts[0], ix + 3, ty, room, 1.0F, l.color, true);
            } else {
                font.drawStringWithShadow(whole(font.trimStringToWidth(parts[0], room)), ix + 3, ty, l.color);
            }
            if (rw > 0) font.drawStringWithShadow(whole(parts[1]), ix + w - 3 - rw, ty, l.color);
        }
        if (bar) {
            int h = n * l.rowH, th = Math.max(8, h * n / l.rows.size());
            fill(ix + inner - 3, iy + (h - th) * l.scroll / (l.rows.size() - n), 2, th, l.scrollbar);
        }
    }

    private void drawTexture(Texture t, int x, int y) {
        mc.getTextureManager()
            .bindTexture(t.texture);
        blend();
        GL11.glColor4f(
            (t.tint >> 16 & 255) / 255.0F,
            (t.tint >> 8 & 255) / 255.0F,
            (t.tint & 255) / 255.0F,
            (t.tint >>> 24) / 255.0F);
        int s = t.slice;
        int[] us = { t.u, t.u + s, t.u + t.uw - s }, uws = { s, t.uw - 2 * s, s };
        int[] vs = { t.v, t.v + s, t.v + t.vh - s }, vhs = { s, t.vh - 2 * s, s };
        int[] xs = { 0, s, t.w - s }, ws = { s, t.w - 2 * s, s };
        int[] ys = { 0, s, t.h - s }, hs = { s, t.h - 2 * s, s };
        for (int r = 0; r < 3; ++r) {
            for (int c = 0; c < 3; ++c) {
                if (uws[c] > 0 && vhs[r] > 0 && ws[c] > 0 && hs[r] > 0) {
                    func_152125_a(x + xs[c], y + ys[r], us[c], vs[r], uws[c], vhs[r], ws[c], hs[r], t.texW, t.texH);
                }
            }
        }
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }
}
