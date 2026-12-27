package sashwind.mc.mod.ffcraft.compat.render;

import com.mojang.blaze3d.platform.NativeImage;
import sashwind.mc.mod.ffcraft.mixin.client.NativeImageAccessor;

public final class NativeImageHelper {
    private NativeImageHelper() {}

    public static long getPointer(NativeImage image) {
        return ((NativeImageAccessor) (Object) image).ffcraft$getPixels();
    }

    public static boolean isClosed(NativeImage image) {
        return getPointer(image) == 0L;
    }
}
