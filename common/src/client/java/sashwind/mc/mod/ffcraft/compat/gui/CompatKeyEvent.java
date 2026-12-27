package sashwind.mc.mod.ffcraft.compat.gui;

import com.mojang.blaze3d.platform.InputConstants;

public record CompatKeyEvent(int key, int scanCode, int modifiers, boolean escape, Object nativeEvent) {
    public boolean isEscape() {
        return escape || key == InputConstants.KEY_ESCAPE;
    }
}
