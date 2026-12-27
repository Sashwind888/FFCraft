package sashwind.mc.mod.ffcraft.compat.net;

import sashwind.mc.mod.ffcraft.server.state.ServerVideoPlayer;
import sashwind.mc.mod.ffcraft.server.state.VideoPlayerCodecs;
import com.mojang.serialization.Codec;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.SavedDataStorage;
import sashwind.mc.mod.ffcraft.FFCraftConstants;

import java.util.ArrayList;
import java.util.List;

public class VideoPlayerSavedData extends SavedData {
    private static final Codec<VideoPlayerSavedData> CODEC =
            VideoPlayerCodecs.PLAYER_LIST_CODEC.xmap(VideoPlayerSavedData::new, data -> data.players);

    public static final SavedDataType<VideoPlayerSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(FFCraftConstants.MOD_ID, FFCraftConstants.PLAYERS_STATE_KEY),
            VideoPlayerSavedData::new,
            CODEC,
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE
    );

    private final List<ServerVideoPlayer> players;

    public VideoPlayerSavedData() {
        this.players = new ArrayList<>();
    }

    public VideoPlayerSavedData(List<ServerVideoPlayer> players) {
        this.players = new ArrayList<>(players);
    }

    public static VideoPlayerSavedData get(SavedDataStorage storage) {
        return storage.computeIfAbsent(TYPE);
    }

    public List<ServerVideoPlayer> players() {
        return players;
    }
}
