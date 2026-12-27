package sashwind.mc.mod.ffcraft.compat.gui;

import net.minecraft.client.gui.Font;

/**
 * 跨 MC 版本统一 GUI 画布接口。
 * 26.x 包装 GuiGraphicsExtractor，1.20.1–1.21.11 包装 GuiGraphics。
 */
public interface GuiCanvas {
    void fill(int x1, int y1, int x2, int y2, int color);

    void text(Font font, String text, int x, int y, int color);

    void enableScissor(int x1, int y1, int x2, int y2);

    void disableScissor();

    void translate(float x, float y);

    int guiWidth();

    int guiHeight();

    Object raw();
}
