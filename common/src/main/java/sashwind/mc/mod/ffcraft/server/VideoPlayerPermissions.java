package sashwind.mc.mod.ffcraft.server;

import net.minecraft.server.level.ServerPlayer;
import sashwind.mc.mod.ffcraft.compat.net.PlatformCompat;
import sashwind.mc.mod.ffcraft.server.state.ServerVideoPlayer;

public final class VideoPlayerPermissions {
    private VideoPlayerPermissions() {
    }

    public static boolean canAdmin(ServerPlayer player) {
        return PlatformCompat.isOp(player);
    }

    public static boolean canEdit(ServerPlayer player, ServerVideoPlayer videoPlayer) {
        return videoPlayer.isPublic() || canAdmin(player) || videoPlayer.editors().contains(player.getUUID());
    }
}
