package sashwind.mc.mod.ffcraft.compat.gui;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;

import java.net.URI;
import java.util.function.Consumer;

/**
 * 跨版本 Minecraft 客户端 GUI/输入/HUD/资源兼容中层（支持 1.20.1–26.4）。
 */
public interface GuiCompat {

    void setScreen(Minecraft client, Screen screen);

    KeyMapping registerKeyMapping(String translationKey, String categoryNamespace, String categoryPath, int defaultKey);

    boolean isCtrlDown(Minecraft client);

    void openUri(URI uri);

    void registerHudBeforeChat(String namespace, String path, Consumer<GuiCanvas> renderer);

    NativeImage loadModTexture(String namespace, String path) throws Exception;

    boolean isWidgetVisible(AbstractWidget widget);

    void setWidgetVisible(AbstractWidget widget, boolean visible);

    void setWidgetHeight(AbstractWidget widget, int height);

    void moveEditBoxCursorToStart(EditBox editBox);

    void extractWidget(AbstractWidget widget, GuiCanvas graphics, int mouseX, int mouseY, float delta);

    boolean dispatchMouseClicked(AbstractWidget widget, CompatMouseEvent event, boolean doubleClick);

    boolean dispatchMouseReleased(AbstractWidget widget, CompatMouseEvent event);

    boolean dispatchMouseDragged(AbstractWidget widget, CompatMouseEvent event, double dx, double dy);

    boolean dispatchKeyPressed(AbstractWidget widget, CompatKeyEvent event);

    boolean dispatchKeyReleased(AbstractWidget widget, CompatKeyEvent event);

    boolean dispatchCharTyped(AbstractWidget widget, CompatCharEvent event);

    static void openScreen(Minecraft client, Screen screen) {
        Holder.INSTANCE.setScreen(client, screen);
    }

    static KeyMapping registerOpenGuiKey(String translationKey, String categoryNamespace, String categoryPath, int defaultKey) {
        return Holder.INSTANCE.registerKeyMapping(translationKey, categoryNamespace, categoryPath, defaultKey);
    }

    static boolean ctrlDown(Minecraft client) {
        return Holder.INSTANCE.isCtrlDown(client);
    }

    static void openUriInBrowser(URI uri) {
        Holder.INSTANCE.openUri(uri);
    }

    static void attachHudBeforeChat(String namespace, String path, Consumer<GuiCanvas> renderer) {
        Holder.INSTANCE.registerHudBeforeChat(namespace, path, renderer);
    }

    static NativeImage loadTexture(String namespace, String path) throws Exception {
        return Holder.INSTANCE.loadModTexture(namespace, path);
    }

    static boolean isVisible(AbstractWidget widget) {
        return widget != null && Holder.INSTANCE.isWidgetVisible(widget);
    }

    static void setVisible(AbstractWidget widget, boolean visible) {
        if (widget != null) {
            Holder.INSTANCE.setWidgetVisible(widget, visible);
        }
    }

    static void setHeight(AbstractWidget widget, int height) {
        if (widget != null) {
            Holder.INSTANCE.setWidgetHeight(widget, height);
        }
    }

    static void resetEditBoxCursor(EditBox editBox) {
        if (editBox != null) {
            Holder.INSTANCE.moveEditBoxCursorToStart(editBox);
        }
    }

    static void renderChildWidget(AbstractWidget widget, GuiCanvas graphics, int mouseX, int mouseY, float delta) {
        if (widget != null) {
            Holder.INSTANCE.extractWidget(widget, graphics, mouseX, mouseY, delta);
        }
    }

    static boolean mouseClicked(AbstractWidget widget, CompatMouseEvent event, boolean doubleClick) {
        return widget != null && Holder.INSTANCE.dispatchMouseClicked(widget, event, doubleClick);
    }

    static boolean mouseReleased(AbstractWidget widget, CompatMouseEvent event) {
        return widget != null && Holder.INSTANCE.dispatchMouseReleased(widget, event);
    }

    static boolean mouseDragged(AbstractWidget widget, CompatMouseEvent event, double dx, double dy) {
        return widget != null && Holder.INSTANCE.dispatchMouseDragged(widget, event, dx, dy);
    }

    static boolean keyPressed(AbstractWidget widget, CompatKeyEvent event) {
        return widget != null && Holder.INSTANCE.dispatchKeyPressed(widget, event);
    }

    static boolean keyReleased(AbstractWidget widget, CompatKeyEvent event) {
        return widget != null && Holder.INSTANCE.dispatchKeyReleased(widget, event);
    }

    static boolean charTyped(AbstractWidget widget, CompatCharEvent event) {
        return widget != null && Holder.INSTANCE.dispatchCharTyped(widget, event);
    }

    class Holder {
        private static final GuiCompat INSTANCE = load();

        private static GuiCompat load() {
            String[] candidateClasses = {
                "sashwind.mc.mod.ffcraft.compat.gui.GuiCompatImpl",
                "sashwind.mc.mod.ffcraft.compat.gui.v26_4.GuiCompat26_4",
                "sashwind.mc.mod.ffcraft.compat.gui.v26_3.GuiCompat26_3",
                "sashwind.mc.mod.ffcraft.compat.gui.v26_2.GuiCompat26_2",
                "sashwind.mc.mod.ffcraft.compat.gui.v26_1.GuiCompat26_1"
            };
            for (String clazzName : candidateClasses) {
                try {
                    Class<?> clazz = Class.forName(clazzName);
                    return (GuiCompat) clazz.getDeclaredConstructor().newInstance();
                } catch (Throwable ignored) {
                }
            }
            return new FallbackGuiCompat();
        }
    }
}
