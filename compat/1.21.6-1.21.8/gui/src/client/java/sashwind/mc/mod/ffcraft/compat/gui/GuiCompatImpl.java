package sashwind.mc.mod.ffcraft.compat.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStream;
import java.net.URI;
import java.util.function.Consumer;

public class GuiCompatImpl implements GuiCompat {

    @Override
    public void setScreen(Minecraft client, Screen screen) {
        if (client != null) client.setScreen(screen);
    }

    @Override
    public KeyMapping registerKeyMapping(String translationKey, String categoryNamespace, String categoryPath, int defaultKey) {
        return KeyBindingHelper.registerKeyBinding(new KeyMapping(
                translationKey, InputConstants.Type.KEYSYM, defaultKey,
                "key.categories." + categoryNamespace + "." + categoryPath));
    }

    @Override
    public boolean isCtrlDown(Minecraft client) {
        if (client == null || client.getWindow() == null) return false;
        long win = client.getWindow().getWindow();
        return InputConstants.isKeyDown(win, InputConstants.KEY_LCONTROL)
                || InputConstants.isKeyDown(win, InputConstants.KEY_RCONTROL);
    }

    @Override
    public void openUri(URI uri) {
        Util.getPlatform().openUri(uri);
    }

    @Override
    public void registerHudBeforeChat(String namespace, String path, Consumer<GuiCanvas> renderer) {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                ResourceLocation.fromNamespaceAndPath(namespace, path),
                (graphics, delta) -> renderer.accept(new GuiCanvas1216(graphics)));
    }

    @Override
    public NativeImage loadModTexture(String namespace, String path) throws Exception {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(namespace, path);
        try (InputStream is = Minecraft.getInstance().getResourceManager().getResourceOrThrow(id).open()) {
            return NativeImage.read(is);
        }
    }

    @Override public boolean isWidgetVisible(AbstractWidget widget) { return widget.visible; }
    @Override public void setWidgetVisible(AbstractWidget widget, boolean visible) { widget.visible = visible; }
    @Override public void setWidgetHeight(AbstractWidget widget, int height) { widget.setHeight(height); }
    @Override public void moveEditBoxCursorToStart(EditBox editBox) { editBox.moveCursorToStart(false); }

    @Override
    public void extractWidget(AbstractWidget widget, GuiCanvas graphics, int mouseX, int mouseY, float delta) {
        widget.render((GuiGraphics) graphics.raw(), mouseX, mouseY, delta);
    }

    @Override public boolean dispatchMouseClicked(AbstractWidget w, CompatMouseEvent e, boolean dbl) { return w.mouseClicked(e.x(), e.y(), e.button()); }
    @Override public boolean dispatchMouseReleased(AbstractWidget w, CompatMouseEvent e) { return w.mouseReleased(e.x(), e.y(), e.button()); }
    @Override public boolean dispatchMouseDragged(AbstractWidget w, CompatMouseEvent e, double dx, double dy) { return w.mouseDragged(e.x(), e.y(), e.button(), dx, dy); }
    @Override public boolean dispatchKeyPressed(AbstractWidget w, CompatKeyEvent e) { return w.keyPressed(e.key(), e.scanCode(), e.modifiers()); }
    @Override public boolean dispatchKeyReleased(AbstractWidget w, CompatKeyEvent e) { return w.keyReleased(e.key(), e.scanCode(), e.modifiers()); }
    @Override public boolean dispatchCharTyped(AbstractWidget w, CompatCharEvent e) { return w.charTyped(e.codePoint(), e.modifiers()); }
}
