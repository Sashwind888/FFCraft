package sashwind.mc.mod.ffcraft.server.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import sashwind.mc.mod.ffcraft.common.model.PlaybackMode;
import sashwind.mc.mod.ffcraft.common.model.PlaybackState;
import sashwind.mc.mod.ffcraft.common.model.PlaybackStatus;
import sashwind.mc.mod.ffcraft.common.model.ScreenChannelState;
import sashwind.mc.mod.ffcraft.common.model.ScreenVertex;
import sashwind.mc.mod.ffcraft.common.model.UvTransform;
import sashwind.mc.mod.ffcraft.common.model.VideoSource;
import sashwind.mc.mod.ffcraft.compat.net.PlatformCompat;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 跨 MC 版本共享的 SavedData Codec 定义（兼容 1.20.1–26.4）。
 */
public final class VideoPlayerCodecs {
    private VideoPlayerCodecs() {}

    public static final Codec<Set<UUID>> UUID_SET_CODEC = Codec.STRING.listOf().xmap(
            values -> {
                Set<UUID> result = new LinkedHashSet<>();
                for (String value : values) {
                    result.add(UUID.fromString(value));
                }
                return result;
            },
            values -> values.stream().map(UUID::toString).toList()
    );

    public static final Codec<ScreenVertex> SCREEN_VERTEX_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.DOUBLE.fieldOf("x").forGetter(ScreenVertex::x),
            Codec.DOUBLE.fieldOf("y").forGetter(ScreenVertex::y),
            Codec.DOUBLE.fieldOf("z").forGetter(ScreenVertex::z),
            Codec.DOUBLE.fieldOf("pitch").forGetter(ScreenVertex::pitch),
            Codec.DOUBLE.fieldOf("yaw").forGetter(ScreenVertex::yaw)
    ).apply(instance, ScreenVertex::new));

    public static final Codec<UvTransform> UV_TRANSFORM_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.DOUBLE.fieldOf("offsetU").forGetter(UvTransform::offsetU),
            Codec.DOUBLE.fieldOf("offsetV").forGetter(UvTransform::offsetV),
            Codec.DOUBLE.fieldOf("scaleU").forGetter(UvTransform::scaleU),
            Codec.DOUBLE.fieldOf("scaleV").forGetter(UvTransform::scaleV),
            Codec.DOUBLE.fieldOf("rotationDegrees").forGetter(UvTransform::rotationDegrees),
            Codec.BOOL.fieldOf("flipU").forGetter(UvTransform::flipU),
            Codec.BOOL.fieldOf("flipV").forGetter(UvTransform::flipV),
            Codec.BOOL.optionalFieldOf("is3D", false).forGetter(UvTransform::is3D)
    ).apply(instance, UvTransform::new));

    public static final Codec<ScreenChannelState> CHANNEL_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.fieldOf("leftEnabled").forGetter(ScreenChannelState::leftEnabled),
            Codec.BOOL.fieldOf("rightEnabled").forGetter(ScreenChannelState::rightEnabled)
    ).apply(instance, ScreenChannelState::new));

    public static final Codec<VideoSource> VIDEO_SOURCE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("url").forGetter(VideoSource::url),
            Codec.INT.fieldOf("targetWidth").forGetter(VideoSource::targetWidth),
            Codec.INT.fieldOf("targetHeight").forGetter(VideoSource::targetHeight),
            Codec.INT.optionalFieldOf("targetFps").forGetter(source -> Optional.ofNullable(source.targetFps()))
    ).apply(instance, (url, width, height, fps) -> new VideoSource(url, width, height, fps.orElse(null))));

    public static final Codec<PlaybackState> PLAYBACK_STATE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.xmap(PlaybackStatus::valueOf, PlaybackStatus::name).fieldOf("status").forGetter(PlaybackState::status),
            Codec.STRING.xmap(PlaybackMode::valueOf, PlaybackMode::name).fieldOf("mode").forGetter(PlaybackState::mode),
            Codec.INT.fieldOf("currentIndex").forGetter(PlaybackState::currentIndex),
            Codec.INT.fieldOf("progressSeconds").forGetter(PlaybackState::progressSeconds),
            Codec.INT.fieldOf("volume").forGetter(PlaybackState::volume),
            Codec.LONG.fieldOf("lastUpdatedEpochSeconds").forGetter(PlaybackState::lastUpdatedEpochSeconds)
    ).apply(instance, PlaybackState::new));

    public static final Codec<ServerVideoScreen> SCREEN_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.xmap(UUID::fromString, UUID::toString).fieldOf("id").forGetter(ServerVideoScreen::id),
            Codec.STRING.xmap(UUID::fromString, UUID::toString).fieldOf("playerId").forGetter(ServerVideoScreen::playerId),
            Codec.STRING.fieldOf("name").forGetter(ServerVideoScreen::name),
            PlatformCompat.levelKeyCodec().fieldOf("dimension").forGetter(ServerVideoScreen::dimension),
            SCREEN_VERTEX_CODEC.listOf().fieldOf("vertices").forGetter(ServerVideoScreen::vertices),
            UV_TRANSFORM_CODEC.fieldOf("uvTransform").forGetter(ServerVideoScreen::uvTransform),
            CHANNEL_CODEC.fieldOf("channelState").forGetter(ServerVideoScreen::channelState),
            Codec.BOOL.optionalFieldOf("uvManuallyEdited").forGetter(s -> Optional.of(s.uvManuallyEdited())),
            Codec.INT.optionalFieldOf("screenType", 0).forGetter(ServerVideoScreen::screenType),
            Codec.DOUBLE.optionalFieldOf("radius", 5.0).forGetter(ServerVideoScreen::radius)
    ).apply(instance, (id, pid, name, dim, verts, uv, ch, edited, stype, r) ->
            new ServerVideoScreen(id, pid, name, dim, verts, uv, ch, edited.orElse(false), stype, r)));

    public static final Codec<ServerVideoPlayer> PLAYER_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.xmap(UUID::fromString, UUID::toString).fieldOf("id").forGetter(ServerVideoPlayer::id),
            Codec.STRING.fieldOf("name").forGetter(ServerVideoPlayer::name),
            Codec.BOOL.fieldOf("isPublic").forGetter(ServerVideoPlayer::isPublic),
            UUID_SET_CODEC.fieldOf("editors").forGetter(ServerVideoPlayer::editors),
            VIDEO_SOURCE_CODEC.listOf().fieldOf("playlist").forGetter(ServerVideoPlayer::playlist),
            PLAYBACK_STATE_CODEC.fieldOf("playbackState").forGetter(ServerVideoPlayer::playbackState),
            SCREEN_CODEC.listOf().fieldOf("screens").forGetter(ServerVideoPlayer::screens)
    ).apply(instance, ServerVideoPlayer::new));

    public static final Codec<List<ServerVideoPlayer>> PLAYER_LIST_CODEC = PLAYER_CODEC.listOf();
}
