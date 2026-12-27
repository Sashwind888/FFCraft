package sashwind.mc.mod.ffcraft.compat.render;

import com.mojang.blaze3d.platform.NativeImage;

public final class NativeImageHelper {
    private NativeImageHelper() {}

    public static long getPointer(NativeImage image) {
        return image.getPointer();
    }

    public static boolean isClosed(NativeImage image) {
        return image.getPointer() == 0L;
    }
}
