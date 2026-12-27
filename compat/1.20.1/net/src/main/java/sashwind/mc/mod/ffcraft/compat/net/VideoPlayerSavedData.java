package sashwind.mc.mod.ffcraft.compat.net;

import sashwind.mc.mod.ffcraft.server.state.ServerVideoPlayer;
import sashwind.mc.mod.ffcraft.server.state.VideoPlayerCodecs;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import sashwind.mc.mod.ffcraft.FFCraftConstants;

import java.util.ArrayList;
import java.util.List;

public class VideoPlayerSavedData extends SavedData {
    private static final String STORAGE_KEY = FFCraftConstants.MOD_ID + "_" + FFCraftConstants.PLAYERS_STATE_KEY;

    private final List<ServerVideoPlayer> players;

    public VideoPlayerSavedData() {
        this.players = new ArrayList<>();
    }

    public VideoPlayerSavedData(List<ServerVideoPlayer> players) {
        this.players = new ArrayList<>(players);
    }

    public static VideoPlayerSavedData load(CompoundTag tag) {
        if (!tag.contains("players")) {
            return new VideoPlayerSavedData();
        }
        return VideoPlayerCodecs.PLAYER_LIST_CODEC.parse(NbtOps.INSTANCE, tag.get("players"))
                .result()
                .map(VideoPlayerSavedData::new)
                .orElseGet(VideoPlayerSavedData::new);
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        VideoPlayerCodecs.PLAYER_LIST_CODEC.encodeStart(NbtOps.INSTANCE, this.players)
                .result()
                .ifPresent(nbt -> tag.put("players", nbt));
        return tag;
    }

    public static VideoPlayerSavedData get(DimensionDataStorage storage) {
        return storage.computeIfAbsent(VideoPlayerSavedData::load, VideoPlayerSavedData::new, STORAGE_KEY);
    }

    public List<ServerVideoPlayer> players() {
        return players;
    }
}
