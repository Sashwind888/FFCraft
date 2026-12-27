package sashwind.mc.mod.ffcraft.compat.gui;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.net.URI;
import java.util.function.Consumer;

/**
 * 兜底空实现（实际各版本均由 GuiCompatImpl / GuiCompat26_X 接管）。
 */
public class FallbackGuiCompat implements GuiCompat {

    private static final MethodHandle SET_SCREEN_HANDLE;

    static {
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        MethodHandle handle = null;
        try {
            handle = lookup.findVirtual(Minecraft.class, "setScreenAndShow", MethodType.methodType(void.class, Screen.class));
        } catch (NoSuchMethodException | IllegalAccessException e1) {
            try {
                handle = lookup.findVirtual(Minecraft.class, "setScreen", MethodType.methodType(void.class, Screen.class));
            } catch (NoSuchMethodException | IllegalAccessException ignored) {
            }
        }
        SET_SCREEN_HANDLE = handle;
    }

    @Override
    public void setScreen(Minecraft client, Screen screen) {
        if (client == null || SET_SCREEN_HANDLE == null) return;
        try {
            SET_SCREEN_HANDLE.invokeExact(client, screen);
        } catch (Throwable t) {
            t.printStackTrace();
        }
    }

    @Override
    public KeyMapping registerKeyMapping(String translationKey, String categoryNamespace, String categoryPath, int defaultKey) {
        throw new UnsupportedOperationException("No version-specific GuiCompat loaded");
    }

    @Override
    public boolean isCtrlDown(Minecraft client) { return false; }

    @Override
    public void openUri(URI uri) {}

    @Override
    public void registerHudBeforeChat(String namespace, String path, Consumer<GuiCanvas> renderer) {}

    @Override
    public NativeImage loadModTexture(String namespace, String path) throws Exception {
        throw new UnsupportedOperationException("No version-specific GuiCompat loaded");
    }

    @Override
    public boolean isWidgetVisible(AbstractWidget widget) { return true; }

    @Override
    public void setWidgetVisible(AbstractWidget widget, boolean visible) {}

    @Override
    public void setWidgetHeight(AbstractWidget widget, int height) {}

    @Override
    public void moveEditBoxCursorToStart(EditBox editBox) {}

    @Override
    public void extractWidget(AbstractWidget widget, GuiCanvas graphics, int mouseX, int mouseY, float delta) {}

    @Override
    public boolean dispatchMouseClicked(AbstractWidget widget, CompatMouseEvent event, boolean doubleClick) { return false; }

    @Override
    public boolean dispatchMouseReleased(AbstractWidget widget, CompatMouseEvent event) { return false; }

    @Override
    public boolean dispatchMouseDragged(AbstractWidget widget, CompatMouseEvent event, double dx, double dy) { return false; }

    @Override
    public boolean dispatchKeyPressed(AbstractWidget widget, CompatKeyEvent event) { return false; }

    @Override
    public boolean dispatchKeyReleased(AbstractWidget widget, CompatKeyEvent event) { return false; }

    @Override
    public boolean dispatchCharTyped(AbstractWidget widget, CompatCharEvent event) { return false; }
}
