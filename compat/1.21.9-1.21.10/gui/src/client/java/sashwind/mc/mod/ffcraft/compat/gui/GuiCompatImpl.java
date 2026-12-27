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
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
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
        KeyMapping.Category cat = KeyMapping.Category.register(ResourceLocation.fromNamespaceAndPath(categoryNamespace, categoryPath));
        return KeyBindingHelper.registerKeyBinding(new KeyMapping(translationKey, InputConstants.Type.KEYSYM, defaultKey, cat));
    }

    @Override
    public boolean isCtrlDown(Minecraft client) {
        if (client == null || client.getWindow() == null) return false;
        return InputConstants.isKeyDown(client.getWindow(), InputConstants.KEY_LCONTROL)
                || InputConstants.isKeyDown(client.getWindow(), InputConstants.KEY_RCONTROL);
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

    @Override public boolean dispatchMouseClicked(AbstractWidget w, CompatMouseEvent e, boolean dbl) { return w.mouseClicked((MouseButtonEvent) e.nativeEvent(), dbl); }
    @Override public boolean dispatchMouseReleased(AbstractWidget w, CompatMouseEvent e) { return w.mouseReleased((MouseButtonEvent) e.nativeEvent()); }
    @Override public boolean dispatchMouseDragged(AbstractWidget w, CompatMouseEvent e, double dx, double dy) { return w.mouseDragged((MouseButtonEvent) e.nativeEvent(), dx, dy); }
    @Override public boolean dispatchKeyPressed(AbstractWidget w, CompatKeyEvent e) { return w.keyPressed((KeyEvent) e.nativeEvent()); }
    @Override public boolean dispatchKeyReleased(AbstractWidget w, CompatKeyEvent e) { return w.keyReleased((KeyEvent) e.nativeEvent()); }
    @Override public boolean dispatchCharTyped(AbstractWidget w, CompatCharEvent e) { return w.charTyped((CharacterEvent) e.nativeEvent()); }
}
