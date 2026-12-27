package sashwind.mc.mod.ffcraft.compat.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public abstract class CompatScreen extends Screen {

    protected CompatScreen(Component title) {
        super(title);
    }

    @Override
    public final void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        renderScreen(new GuiCanvas26(graphics), mouseX, mouseY, delta);
    }

    protected void renderScreen(GuiCanvas graphics, int mouseX, int mouseY, float delta) {
        renderSuperScreen(graphics, mouseX, mouseY, delta);
    }

    protected final void renderSuperScreen(GuiCanvas graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState((GuiGraphicsExtractor) graphics.raw(), mouseX, mouseY, delta);
    }

    @Override
    public final boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return onMouseClicked(new CompatMouseEvent(event.x(), event.y(), event.button(), event), doubleClick);
    }

    public boolean onMouseClicked(CompatMouseEvent event, boolean doubleClick) {
        return superMouseClicked(event, doubleClick);
    }

    protected final boolean superMouseClicked(CompatMouseEvent event, boolean doubleClick) {
        return super.mouseClicked((MouseButtonEvent) event.nativeEvent(), doubleClick);
    }

    @Override
    public final boolean mouseReleased(MouseButtonEvent event) {
        return onMouseReleased(new CompatMouseEvent(event.x(), event.y(), event.button(), event));
    }

    public boolean onMouseReleased(CompatMouseEvent event) {
        return superMouseReleased(event);
    }

    protected final boolean superMouseReleased(CompatMouseEvent event) {
        return super.mouseReleased((MouseButtonEvent) event.nativeEvent());
    }

    @Override
    public final boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        return onMouseDragged(new CompatMouseEvent(event.x(), event.y(), event.button(), event), dx, dy);
    }

    public boolean onMouseDragged(CompatMouseEvent event, double dx, double dy) {
        return superMouseDragged(event, dx, dy);
    }

    protected final boolean superMouseDragged(CompatMouseEvent event, double dx, double dy) {
        return super.mouseDragged((MouseButtonEvent) event.nativeEvent(), dx, dy);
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
    public final boolean keyPressed(KeyEvent event) {
        return onKeyPressed(new CompatKeyEvent(event.key(), 0, event.modifiers(), event.isEscape(), event));
    }

    public boolean onKeyPressed(CompatKeyEvent event) {
        return superKeyPressed(event);
    }

    protected final boolean superKeyPressed(CompatKeyEvent event) {
        return super.keyPressed((KeyEvent) event.nativeEvent());
    }

    @Override
    public final boolean keyReleased(KeyEvent event) {
        return onKeyReleased(new CompatKeyEvent(event.key(), 0, event.modifiers(), event.isEscape(), event));
    }

    public boolean onKeyReleased(CompatKeyEvent event) {
        return superKeyReleased(event);
    }

    protected final boolean superKeyReleased(CompatKeyEvent event) {
        return super.keyReleased((KeyEvent) event.nativeEvent());
    }

    @Override
    public final boolean charTyped(CharacterEvent event) {
        return onCharTyped(new CompatCharEvent((char) event.codepoint(), 0, event));
    }

    public boolean onCharTyped(CompatCharEvent event) {
        return superCharTyped(event);
    }

    protected final boolean superCharTyped(CompatCharEvent event) {
        return super.charTyped((CharacterEvent) event.nativeEvent());
    }
}
