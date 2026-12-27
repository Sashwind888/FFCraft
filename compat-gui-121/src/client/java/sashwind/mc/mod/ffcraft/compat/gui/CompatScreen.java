package sashwind.mc.mod.ffcraft.compat.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public abstract class CompatScreen extends Screen {
    private long lastClickMs;
    private double lastClickX, lastClickY;
    private int lastClickBtn = -1;

    protected CompatScreen(Component title) {
        super(title);
    }

    @Override
    public final void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        renderScreen(new GuiCanvasLegacy(graphics), mouseX, mouseY, delta);
    }

    protected void renderScreen(GuiCanvas graphics, int mouseX, int mouseY, float delta) {
        renderSuperScreen(graphics, mouseX, mouseY, delta);
    }

    protected final void renderSuperScreen(GuiCanvas graphics, int mouseX, int mouseY, float delta) {
        super.render((GuiGraphics) graphics.raw(), mouseX, mouseY, delta);
    }

    @Override
    public final boolean mouseClicked(double mouseX, double mouseY, int button) {
        long now = System.currentTimeMillis();
        boolean dbl = (now - lastClickMs) < 250
                && button == lastClickBtn
                && Math.abs(mouseX - lastClickX) < 5
                && Math.abs(mouseY - lastClickY) < 5;
        lastClickMs = dbl ? 0 : now;
        lastClickX = mouseX;
        lastClickY = mouseY;
        lastClickBtn = button;
        return onMouseClicked(new CompatMouseEvent(mouseX, mouseY, button, null), dbl);
    }

    public boolean onMouseClicked(CompatMouseEvent event, boolean doubleClick) {
        return superMouseClicked(event, doubleClick);
    }

    protected final boolean superMouseClicked(CompatMouseEvent event, boolean doubleClick) {
        return super.mouseClicked(event.x(), event.y(), event.button());
    }

    @Override
    public final boolean mouseReleased(double mouseX, double mouseY, int button) {
        return onMouseReleased(new CompatMouseEvent(mouseX, mouseY, button, null));
    }

    public boolean onMouseReleased(CompatMouseEvent event) {
        return superMouseReleased(event);
    }

    protected final boolean superMouseReleased(CompatMouseEvent event) {
        return super.mouseReleased(event.x(), event.y(), event.button());
    }

    @Override
    public final boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        return onMouseDragged(new CompatMouseEvent(mouseX, mouseY, button, null), dx, dy);
    }

    public boolean onMouseDragged(CompatMouseEvent event, double dx, double dy) {
        return superMouseDragged(event, dx, dy);
    }

    protected final boolean superMouseDragged(CompatMouseEvent event, double dx, double dy) {
        return super.mouseDragged(event.x(), event.y(), event.button(), dx, dy);
    }

    @Override
    public final boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return onMouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    public boolean onMouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return superMouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    protected final boolean superMouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public final boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return onKeyPressed(new CompatKeyEvent(keyCode, scanCode, modifiers, keyCode == 256, null));
    }

    public boolean onKeyPressed(CompatKeyEvent event) {
        return superKeyPressed(event);
    }

    protected final boolean superKeyPressed(CompatKeyEvent event) {
        return super.keyPressed(event.key(), event.scanCode(), event.modifiers());
    }

    @Override
    public final boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        return onKeyReleased(new CompatKeyEvent(keyCode, scanCode, modifiers, keyCode == 256, null));
    }

    public boolean onKeyReleased(CompatKeyEvent event) {
        return superKeyReleased(event);
    }

    protected final boolean superKeyReleased(CompatKeyEvent event) {
        return super.keyReleased(event.key(), event.scanCode(), event.modifiers());
    }

    @Override
    public final boolean charTyped(char codePoint, int modifiers) {
        return onCharTyped(new CompatCharEvent(codePoint, modifiers, null));
    }

    public boolean onCharTyped(CompatCharEvent event) {
        return superCharTyped(event);
    }

    protected final boolean superCharTyped(CompatCharEvent event) {
        return super.charTyped(event.codePoint(), event.modifiers());
    }
}
