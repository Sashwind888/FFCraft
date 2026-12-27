package sashwind.mc.mod.ffcraft.compat.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class GuiCanvas26 implements GuiCanvas {
    private final GuiGraphicsExtractor delegate;

    public GuiCanvas26(GuiGraphicsExtractor delegate) {
        this.delegate = delegate;
    }

    @Override
    public void fill(int x1, int y1, int x2, int y2, int color) {
        delegate.fill(x1, y1, x2, y2, color);
    }

    @Override
    public void text(Font font, String text, int x, int y, int color) {
        delegate.text(font, text, x, y, color);
    }

    @Override
    public void enableScissor(int x1, int y1, int x2, int y2) {
        delegate.enableScissor(x1, y1, x2, y2);
    }

    @Override
    public void disableScissor() {
        delegate.disableScissor();
    }

    @Override
    public void translate(float x, float y) {
        delegate.pose().translate(x, y);
    }

    @Override
    public int guiWidth() {
        return delegate.guiWidth();
    }

    @Override
    public int guiHeight() {
        return delegate.guiHeight();
    }

    @Override
    public Object raw() {
        return delegate;
    }
}
