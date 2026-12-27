package sashwind.mc.mod.ffcraft.client.state;

import com.mojang.blaze3d.platform.NativeImage;
import sashwind.mc.mod.ffcraft.compat.render.NativeImageHelper;
import sashwind.mc.mod.ffcraft.compat.gui.GuiCompat;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import sashwind.mc.mod.ffcraft.client.audio.OpenAlAudioPlayer;
import sashwind.mc.mod.ffcraft.client.media.MpvPlayer;
import sashwind.mc.mod.ffcraft.common.model.PlaybackStatus;
import sashwind.mc.mod.ffcraft.common.model.ScreenVertex;
import sashwind.mc.mod.ffcraft.common.model.UvTransform;
import sashwind.mc.mod.ffcraft.common.model.VideoPlayerData;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ClientVideoPlaybackManager {
    private static final Map<UUID, MpvPlayer> players = new ConcurrentHashMap<>();
    /** 空间音频（每播放器一个，从 MpvPlayer 的音频队列拉 PCM） */
    private static final Map<UUID, OpenAlAudioPlayer> audioPlayers = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> uvRecalculated = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> videoFrameSeq = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> uvManuallyEdited = new ConcurrentHashMap<>();
    private static NativeImage placeholderImage = null;

    private static int pixelsPerBlock = 64;
    public static final int[] QUALITY_OPTIONS = {0, 16, 32, 64, 128, 256};
    public static final String[] QUALITY_LABELS = {"原画", "16x", "32x", "64x", "128x", "256x"};

    // ===== 超出距离的省电策略（纯本地行为，不改变服务器状态/网络协议） =====
    /** >256 格 → 直接停止播放（销毁播放器，省解码+渲染 CPU） */
    private static final double STOP_DISTANCE = 256.0;
    /** >128 格 → 暂停播放（保留播放器，走近自动恢复） */
    private static final double PAUSE_DISTANCE = 128.0;
    /** 滞回：越过阈值 32 格才恢复，防止边界抖动导致反复暂停/恢复/销毁重建 */
    private static final double HYSTERESIS = 32.0;
    private static final Map<UUID, Boolean> stopByDistance = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> pauseByDistance = new ConcurrentHashMap<>();

    public static int getPixelsPerBlock() { return pixelsPerBlock; }
    public static void setPixelsPerBlock(int ppb) { pixelsPerBlock = ppb; }

    public static String[] getQualityOptions(int videoMaxDim) {
        var list = new java.util.ArrayList<String>();
        for (int i = 0; i < QUALITY_OPTIONS.length; i++) {
            int q = QUALITY_OPTIONS[i];
            if (q == 0 || q <= videoMaxDim) list.add(QUALITY_LABELS[i]);
        }
        return list.toArray(new String[0]);
    }
    public static int getQualityIndex() {
        for (int i = 0; i < QUALITY_OPTIONS.length; i++)
            if (QUALITY_OPTIONS[i] == pixelsPerBlock) return i;
        return 3;
    }
    public static void setQualityByIndex(int idx) {
        if (idx >= 0 && idx < QUALITY_OPTIONS.length) pixelsPerBlock = QUALITY_OPTIONS[idx];
    }

    // ===== 对外接口 =====

    public static double getVideoAspect(UUID playerId) {
        var p = players.get(playerId);
        if (p != null && p.getVideoWidth() > 0 && p.getVideoHeight() > 0) {
            return (double) p.getVideoWidth() / p.getVideoHeight();
        }
        return 16.0 / 9.0;
    }

    public static double getDuration(UUID playerId) {
        var p = players.get(playerId);
        return p != null ? p.getDuration() : 0;
    }
    public static int getVideoFps(UUID playerId) {
        var p = players.get(playerId);
        return p != null ? (int) p.getFrameRate() : 30;
    }
    public static void seekStream(UUID playerId, double seconds) {
        var p = players.get(playerId);
        if (p != null) p.seekTo(seconds);
        playbackStartMs.put(playerId, System.currentTimeMillis());
        playbackStartSecs.put(playerId, (int) seconds);
    }
    public static boolean isLive(UUID playerId) {
        var p = players.get(playerId);
        return p != null && p.isLive();
    }
    public static void setGlobalVolume(float v) {
        currentVolume = v;
        // 空间音频：音量由 OpenAL 应用侧控制（空间计算已含 currentVolume）
        for (var ap : audioPlayers.values()) ap.setVolume(v);
        // 回退模式（旧版 libmpv 无音频渲染 API）：mpv 直接输出，音量走 mpv volume
        for (var mp : players.values()) {
            if (!mp.hasSpatialAudio()) mp.setVolume(v);
        }
    }

    // ===== 进度计算 =====

    private static float currentVolume = 1f;
    private static final Map<UUID, Long> playbackStartMs = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> playbackStartSecs = new ConcurrentHashMap<>();

    public static int getLocalProgressSeconds(UUID playerId) {
        var snap = ClientVideoPlayerCache.getSnapshot();
        PlaybackStatus status = PlaybackStatus.STOPPED;
        int serverProg = 0;
        if (snap != null) {
            for (var p : snap.players()) {
                if (p.id().equals(playerId)) {
                    serverProg = p.playbackState().progressSeconds();
                    status = p.playbackState().status();
                    break;
                }
            }
        }
        if (status != PlaybackStatus.PLAYING) return serverProg;
        if (Minecraft.getInstance().isPaused()) return serverProg;
        Long startMs = playbackStartMs.get(playerId);
        Integer startSecs = playbackStartSecs.get(playerId);
        if (startMs != null && startSecs != null && startMs > 0) {
            long elapsed = (System.currentTimeMillis() - startMs) / 1000;
            return startSecs + (int) elapsed;
        }
        return serverProg;
    }

    // ===== 占位图 =====

    private static NativeImage getOrCreatePlaceholder() {
        if (placeholderImage != null) return placeholderImage;
        try {
            placeholderImage = GuiCompat.loadTexture("ffcraft", "music.png");
            return placeholderImage;
        } catch (Exception ignored) {}
        int w = 320, h = 180;
        placeholderImage = new NativeImage(NativeImage.Format.RGBA, w, h, false);
        return placeholderImage;
    }

    // ===== 缩放 + 推送 =====

    private static int calcMaxScreenPixels(VideoPlayerData player) {
        if (pixelsPerBlock <= 0) return Integer.MAX_VALUE;
        double maxBlockDim = 0;
        for (var sd : player.screens()) {
            if (sd.vertices().size() < 3) continue;
            double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE;
            double minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
            double minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
            for (var v : sd.vertices()) {
                minX = Math.min(minX, v.x()); maxX = Math.max(maxX, v.x());
                minY = Math.min(minY, v.y()); maxY = Math.max(maxY, v.y());
                minZ = Math.min(minZ, v.z()); maxZ = Math.max(maxZ, v.z());
            }
            double screenW = Math.max(maxX - minX, maxZ - minZ);
            double screenH = (maxY - minY < 0.01) ? Math.min(maxX - minX, maxZ - minZ) : maxY - minY;
            maxBlockDim = Math.max(maxBlockDim, Math.max(screenW, screenH));
        }
        return (int) (maxBlockDim * pixelsPerBlock);
    }

    private static NativeImage downscale(NativeImage src, int maxPixels) {
        int sw = src.getWidth(), sh = src.getHeight();
        int maxDim = Math.max(sw, sh);
        if (maxDim <= maxPixels) return null;
        double scale = (double) maxPixels / maxDim;
        int dw = Math.max(2, (int) (sw * scale));
        int dh = Math.max(2, (int) (sh * scale));
        NativeImage dst = new NativeImage(NativeImage.Format.RGBA, dw, dh, false);
        long srcPtr = NativeImageHelper.getPointer(src);
        long dstPtr = NativeImageHelper.getPointer(dst);
        for (int y = 0; y < dh; y++) {
            int sy = y * sh / dh;
            for (int x = 0; x < dw; x++) {
                int sx = x * sw / dw;
                int pixel = org.lwjgl.system.MemoryUtil.memGetInt(srcPtr + ((long) (sy * sw + sx) << 2));
                org.lwjgl.system.MemoryUtil.memPutInt(dstPtr + ((long) (y * dw + x) << 2), pixel);
            }
        }
        return dst;
    }

    private static void pushDownscaledToScreens(VideoPlayerData player, NativeImage frame) {
        NativeImage toPush = frame;
        NativeImage downscaled = null;
        int maxPixels = calcMaxScreenPixels(player);
        if (maxPixels > 0 && Math.max(frame.getWidth(), frame.getHeight()) > maxPixels) {
            downscaled = downscale(frame, maxPixels);
            if (downscaled != null) toPush = downscaled;
        }
        // 1px 黑边（复用缓存 buffer，setTexture 同步拷贝，上传后可复用）：
        // clamp 采样会把最边缘的像素拉伸到屏幕边缘，黑边让拉伸区域落在纯黑上
        toPush = padBorder(toPush);
        var wd = ClientScreenRenderManager.getPlayerWorldDraw(player.id());
        if (wd != null) {
            wd.setTexture(toPush.getWidth(), toPush.getHeight(), toPush);
        }
        if (downscaled != null) downscaled.close();
    }

    /** 黑边缓存（尺寸匹配时复用，避免每帧分配） */
    private static NativeImage borderCache;
    private static int borderCacheW = -1, borderCacheH = -1;

    /**
     * 给帧四周各加 1px 纯黑边框（视频内容保持在原区域，边缘被拉伸时显示黑色）。
     * 行拷贝用 bulk 内存操作，1280x720 约 3.7MB/帧，亚毫秒级。
     */
    private static NativeImage padBorder(NativeImage src) {
        int sw = src.getWidth(), sh = src.getHeight();
        int dw = sw + 2, dh = sh + 2;
        if (borderCache == null || borderCacheW != dw || borderCacheH != dh) {
            if (borderCache != null) borderCache.close();
            borderCache = new NativeImage(NativeImage.Format.RGBA, dw, dh, false);
            borderCacheW = dw; borderCacheH = dh;
        }
        java.nio.ByteBuffer d = org.lwjgl.system.MemoryUtil.memByteBuffer(NativeImageHelper.getPointer(borderCache), dw * dh * 4);
        java.nio.ByteBuffer s = org.lwjgl.system.MemoryUtil.memByteBuffer(NativeImageHelper.getPointer(src), sw * sh * 4);
        // 顶/底黑边行
        for (int x = 0; x < dw; x++) {
            d.putInt(x * 4, 0xFF000000);
            d.putInt((dh - 1) * dw * 4 + x * 4, 0xFF000000);
        }
        for (int y = 0; y < sh; y++) {
            int rowDst = (y + 1) * dw * 4;
            d.putInt(rowDst, 0xFF000000);                                  // 左黑边
            d.put(rowDst + 4, s, y * sw * 4, sw * 4);                      // 视频行（bulk 拷贝）
            d.putInt(rowDst + (dw - 1) * 4, 0xFF000000);                   // 右黑边
        }
        return borderCache;
    }

    // ===== 生命周期 =====

    /** 每个播放器当前使用的播放参数（per-pid，支持同时多个播放器）。
     *  单值缓存（lastPlayerId/lastIndex/lastUrl/lastMode）在多播放器快照下
     *  每 tick 都会误判"参数变更"→ 销毁上一个 + 新建当前 → mpv 反复销毁重建 → CPU 满载 */
    private record PlayerKey(int index, String url, sashwind.mc.mod.ffcraft.common.model.PlaybackMode mode) {}
    private static final Map<UUID, PlayerKey> playerKeys = new ConcurrentHashMap<>();

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(ClientVideoPlaybackManager::onTick);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(c -> stopAll());
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> stopAll());
    }

    private static int tickCounter = 0;

    private static void onTick(Minecraft client) {
        if (!MpvPlayer.isAvailable()) return;
        if (client.player == null || client.level == null) {
            // 兜底销毁：退到主界面/连接断开后 level 为 null，此时若还有播放器残留
            // （整合包环境 DISCONNECT 事件可能被其他 mod 的监听器异常中断，stopAll 永远到不了），
            // 直接在这里清掉，不依赖事件分发。
            if (!players.isEmpty() || !audioPlayers.isEmpty()) stopAll();
            return;
        }
        if (client.isPaused() && client.getCurrentServer() == null) return;
        tickCounter++;
        var snap = ClientVideoPlayerCache.getSnapshot();
        if (snap == null) return;

        for (VideoPlayerData player : snap.players()) {
            var pb = player.playbackState();

            if (pb.status() != PlaybackStatus.PLAYING) {
                UUID pid = player.id();
                stopLocalPlayer(pid);
                stopByDistance.remove(pid);
                pauseByDistance.remove(pid);
                continue;
            }

            int idx = pb.currentIndex();
            if (idx < 0 || idx >= player.playlist().size()) continue;

            String url = player.playlist().get(idx).url();
            UUID pid = player.id();

            // 超出距离的省电策略（滞回防抖动：跨过阈值 32 格才恢复）
            double dist = distanceToPlayer(player);
            if (dist > STOP_DISTANCE) {
                if (!stopByDistance.getOrDefault(pid, false)) {
                    stopByDistance.put(pid, true);
                    stopLocalPlayer(pid);
                }
                continue; // 已停止：下 tick 在范围内时才重建播放器
            } else if (dist < STOP_DISTANCE - HYSTERESIS) {
                stopByDistance.remove(pid);
            }
            boolean farPause;
            if (dist > PAUSE_DISTANCE) {
                farPause = true;
                pauseByDistance.put(pid, true);
            } else if (dist < PAUSE_DISTANCE - HYSTERESIS) {
                pauseByDistance.remove(pid);
                farPause = false;
            } else {
                farPause = pauseByDistance.getOrDefault(pid, false); // 滞回区间内保持原状态
            }

            // 创建/重建 MpvPlayer：无播放器 或 该 pid 自己的 URL/index/mode 变更时（per-pid 缓存）
            PlayerKey key = new PlayerKey(idx, url, pb.mode());
            MpvPlayer existing = players.get(pid);
            if (existing == null || !key.equals(playerKeys.get(pid))) {
                if (existing != null) {
                    players.remove(pid);
                    existing.stopPulling();
                }
                try {
                    MpvPlayer mp = new MpvPlayer(url);
                    players.put(pid, mp);
                    // 单曲循环：mpv 原生 loop-file 无缝循环（不重载不卡顿）；其他模式关闭
                    mp.setLoopFile(pb.mode() == sashwind.mc.mod.ffcraft.common.model.PlaybackMode.SINGLE_LOOP);
                    // 空间音频：OpenAlAudioPlayer 从 mpv 的音频队列拉 PCM
                    // （旧版 libmpv 无音频渲染 API → mpv 系统直出，跳过）
                    audioPlayers.remove(pid);
                    if (mp.hasSpatialAudio()) {
                        OpenAlAudioPlayer ap = new OpenAlAudioPlayer(mp.getAudioQueue());
                        ap.start(mp.getAudioSampleRate(), mp.getAudioChannels());
                        audioPlayers.put(pid, ap);
                    }
                    if (pb.progressSeconds() > 0) mp.seekTo(pb.progressSeconds());

                    // 【自动音量校准与同步】：创建/重建播放器时立即用该播放器配置的音量重置本地音量状态
                    float targetVol = pb.volume() / 100f;
                    setGlobalVolume(targetVol);

                    playerKeys.put(pid, key);
                    playbackStartMs.put(pid, System.currentTimeMillis());
                    playbackStartSecs.put(pid, pb.progressSeconds());
                    uvRecalculated.remove(pid);
                    videoFrameSeq.remove(pid);

                    // 预计算 UV
                    var vs = player.playlist().get(idx);
                    if (vs.originalWidth() > 0 && vs.originalHeight() > 0) {
                        recalcUvForVideo(pid, player, (double) vs.originalWidth() / vs.originalHeight());
                        uvRecalculated.put(pid, true);
                    }
                } catch (Exception e) {
                    System.err.println("[VideoPlayer] MpvPlayer 创建失败: " + e.getMessage());
                    continue;
                }
            }

            var mp = players.get(pid);
            if (mp == null) continue;

            // 处理 mpv 事件（属性变化等）
            mp.processEvents();
            // 单曲循环（loop-file 无缝循环无事件）：检测到循环点 → 重置服务器进度，进度条归零
            if (mp.consumeLoopDetected()) {
                sashwind.mc.mod.ffcraft.client.net.VideoPlayerClientNetworking.seekPlayback(pid, 0);
                playbackStartMs.put(pid, System.currentTimeMillis());
                playbackStartSecs.put(pid, 0);
            }
            // 渲染待处理帧到 frameQueue（远距离暂停时跳过，省解码+渲染 CPU）
            if (!farPause) mp.pollAndRender();

            // === 空间音频 ===
            OpenAlAudioPlayer ap = audioPlayers.get(pid);
            if (ap != null) {
                if (!ap.isRunning()) ap.start(mp.getAudioSampleRate(), mp.getAudioChannels());
                if (!farPause) {
                    updateSpatialAudio(player, mp, ap);
                    ap.update(); // 排空 PCM 队列到 OpenAL
                }
            } else if (!farPause) {
                // 伪空间音频（mpv 直出）：audio-pan-x/volume 模拟
                updateSpatialAudio(player, mp, null);
            }

            // 取帧
            long pushed = videoFrameSeq.getOrDefault(pid, 0L);
            NativeImage latest = null;
            for (int taken = 0; taken < 3; taken++) {
                NativeImage f = mp.getFrame();
                if (f == null) break;
                if (latest != null) latest.close();
                latest = f;
                pushed++;
            }
            // 排空积压帧
            while (true) {
                NativeImage f = mp.getFrame();
                if (f == null) break;
                f.close();
                pushed++;
            }

            if (latest != null) {
                pushDownscaledToScreens(player, latest);
                videoFrameSeq.put(pid, pushed);

                // 实时监测视频画幅变化（切集、分辨率就绪、大变小或小变大），自动重算比例
                double curAspect = (latest.getWidth() > 0 && latest.getHeight() > 0)
                        ? ((double) latest.getWidth() / latest.getHeight()) : (16.0 / 9.0);
                Double lastAsp = lastKnownAspects.get(pid);
                if (lastAsp == null || Math.abs(lastAsp - curAspect) > 0.005) {
                    lastKnownAspects.put(pid, curAspect);
                    updateAspectRatiosForPlayer(pid, player, curAspect);
                    ClientVideoPlayerCache.replace(ClientVideoPlayerCache.getSnapshot());
                }
                latest.close();
            }

            // 纯音频流 → 推送占位图
            Long pms = playbackStartMs.get(pid);
            long elapsed = pms != null ? System.currentTimeMillis() - pms : 0;
            if (elapsed > 1000 && !mp.hasVideoFrame()) {
                pushDownscaledToScreens(player, getOrCreatePlaceholder());
            }

            // 暂停状态：服务器暂停 或 远距离暂停（本地省电）
            boolean pausedByServer = (pb.status() == PlaybackStatus.PAUSED);
            mp.setPaused(pausedByServer || farPause);
        }

        // 清理不再播放的 player
        for (var e : players.entrySet()) {
            UUID pid = e.getKey();
            boolean keep = false;
            for (var p : snap.players()) {
                if (p.id().equals(pid) && p.playbackState().status() == PlaybackStatus.PLAYING)
                { keep = true; break; }
            }
            if (keep && e.getValue().isEndedCleanly()) {
                // 播放正常结束 → 按模式处理：单曲重播（本地 reload，保留播放器）或切集（通知服务器，等广播后重建）
                boolean singleLoopRestart = false;
                for (var p : snap.players()) {
                    if (p.id().equals(pid)) {
                        var pb = p.playbackState();
                        var pm = pb.mode();
                        int size = p.playlist().size();
                        switch (pm) {
                            case SINGLE_LOOP -> {
                                e.getValue().reload();
                                // 同步服务器进度归零（协议不变：复用现有 seek 指令）
                                sashwind.mc.mod.ffcraft.client.net.VideoPlayerClientNetworking.seekPlayback(pid, 0);
                                singleLoopRestart = true;
                            }
                            case LOOP_LIST -> {
                                int ni = pb.currentIndex() + 1;
                                if (ni >= size) ni = 0;
                                sashwind.mc.mod.ffcraft.client.net.VideoPlayerClientNetworking.updatePlayback(
                                        pid, PlaybackStatus.PLAYING, pm, ni, pb.volume());
                                sashwind.mc.mod.ffcraft.client.net.VideoPlayerClientNetworking.seekPlayback(pid, 0);
                            }
                            case SEQUENTIAL -> {
                                int ni = pb.currentIndex() + 1;
                                if (ni >= size) {
                                    // 列表播完 → 停止
                                    sashwind.mc.mod.ffcraft.client.net.VideoPlayerClientNetworking.updatePlayback(
                                            pid, PlaybackStatus.STOPPED, pm, pb.currentIndex(), pb.volume());
                                } else {
                                    sashwind.mc.mod.ffcraft.client.net.VideoPlayerClientNetworking.updatePlayback(
                                            pid, PlaybackStatus.PLAYING, pm, ni, pb.volume());
                                    sashwind.mc.mod.ffcraft.client.net.VideoPlayerClientNetworking.seekPlayback(pid, 0);
                                }
                            }
                            case RANDOM -> {
                                int ni = pb.currentIndex();
                                if (size > 1) {
                                    do { ni = (int) (Math.random() * size); } while (ni == pb.currentIndex());
                                }
                                sashwind.mc.mod.ffcraft.client.net.VideoPlayerClientNetworking.updatePlayback(
                                        pid, PlaybackStatus.PLAYING, pm, ni, pb.volume());
                                sashwind.mc.mod.ffcraft.client.net.VideoPlayerClientNetworking.seekPlayback(pid, 0);
                            }
                        }
                        playbackStartMs.put(pid, System.currentTimeMillis());
                        playbackStartSecs.put(pid, 0);
                        break;
                    }
                }
                if (singleLoopRestart) {
                    continue; // 单曲循环：播放器保留（reload 中），跳过下面的移除逻辑
                }
                keep = false; // 切集/停止：移除已结束的播放器，等服务器广播新快照后重建
            }
            boolean paused = false;
            for (var p : snap.players()) {
                if (p.id().equals(pid) && p.playbackState().status() == PlaybackStatus.PAUSED)
                { paused = true; break; }
            }
            if (!keep && !paused) {
                e.getValue().stopPulling();
                var oldAp = audioPlayers.remove(e.getKey());
                if (oldAp != null) oldAp.stop();
                players.remove(e.getKey());
                playbackStartMs.remove(e.getKey());
                playbackStartSecs.remove(e.getKey());
                playerKeys.remove(e.getKey());
            }
        }
    }

    // ===== 距离检测 + 本地停止 =====

    /** 播放器到最近屏幕中心的距离（格） */
    private static double distanceToPlayer(VideoPlayerData player) {
        var cam = Minecraft.getInstance().player;
        if (cam == null) return 0;
        double minSq = Double.MAX_VALUE;
        for (var sc : player.screens()) {
            if (sc.vertices().isEmpty()) continue;
            double cx = 0, cy = 0, cz = 0;
            for (var v : sc.vertices()) { cx += v.x(); cy += v.y(); cz += v.z(); }
            int n = sc.vertices().size();
            cx /= n; cy /= n; cz /= n;
            double dx = cx - cam.getX(), dy = cy - cam.getEyeY(), dz = cz - cam.getZ();
            minSq = Math.min(minSq, dx * dx + dy * dy + dz * dz);
        }
        return minSq == Double.MAX_VALUE ? 0 : Math.sqrt(minSq);
    }

    /** 本地停止一个播放器（不通知服务器，网络协议不变） */
    private static void stopLocalPlayer(UUID pid) {
        var old = players.remove(pid);
        if (old != null) old.stopPulling();
        var oldAp = audioPlayers.remove(pid);
        if (oldAp != null) oldAp.stop();
        uvRecalculated.remove(pid);
        videoFrameSeq.remove(pid);
        playbackStartMs.remove(pid);
        playbackStartSecs.remove(pid);
        playerKeys.remove(pid);
    }

    // ===== 空间音频 =====

    /**
     * 计算空间音量：
     * 遍历播放器下的每一个屏幕独立计算空间声场与声道设置，
     * 并通过声学能量叠加模型合成玩家左右耳总声压，杜绝多屏幕声音被互相顶掉或忽略！
     */
    private static void updateSpatialAudio(VideoPlayerData player, MpvPlayer mp, OpenAlAudioPlayer ap) {
        var cam = Minecraft.getInstance().player;
        if (cam == null || player.screens().isEmpty()) return;

        float u = currentVolume;
        if (u <= 0.0001f) {
            if (ap != null) ap.setSpatialVolumes(0f, 0f);
            else mp.setSpatialFallback(0f, 0f);
            return;
        }

        var look = cam.getLookAngle();
        var right = new net.minecraft.world.phys.Vec3(-look.z, 0, look.x).normalize();

        double sumL2 = 0.0;
        double sumR2 = 0.0;

        for (var sc : player.screens()) {
            if (sc.vertices().isEmpty()) continue;

            var ch = sc.channelState();
            float leftFactor = ch.leftEnabled() ? 1f : 0f;
            float rightFactor = ch.rightEnabled() ? 1f : 0f;
            if (leftFactor <= 0.001f && rightFactor <= 0.001f) continue;

            float lVol = 0f, rVol = 0f;

            if (sc.isSphere()) {
                // 【3D 球形屏幕声场】
                var bp = sc.vertices().get(0);
                double r = sc.radius();
                double cx = bp.x();
                double cy = bp.y() + r; // 球心在底点上方半径处
                double cz = bp.z();

                double dx = cam.getX() - cx;
                double dy = cam.getEyeY() - cy;
                double dz = cam.getZ() - cz;
                double distToCenter = Math.sqrt(dx * dx + dy * dy + dz * dz);

                if (distToCenter <= r) {
                    // 玩家在球体内部：全方位沉浸包裹，全音量发声
                    lVol = u * leftFactor;
                    rVol = u * rightFactor;
                } else {
                    // 玩家在球体外部：根据表面距离衰减与方位平衡
                    double distToSurface = distToCenter - r;
                    float distVol = (float) Math.max(0.0, Math.min(1.0, 1.0 / Math.max(1, distToSurface / 16.0)));
                    var toScr = new net.minecraft.world.phys.Vec3(cx - cam.getX(), 0, cz - cam.getZ()).normalize();
                    float pan = (float) Math.max(-1.0, Math.min(1.0, right.dot(toScr)));
                    lVol = distVol * u * leftFactor  * (float) Math.sqrt((1 - pan) / 2);
                    rVol = distVol * u * rightFactor * (float) Math.sqrt((1 + pan) / 2);
                }
            } else {
                // 【平面多边形屏幕声场】
                double cx = 0, cy = 0, cz = 0;
                for (var v : sc.vertices()) { cx += v.x(); cy += v.y(); cz += v.z(); }
                int n = sc.vertices().size();
                cx /= n; cy /= n; cz /= n;

                double dx = cx - cam.getX();
                double dy = cy - cam.getEyeY();
                double dz = cz - cam.getZ();
                double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                float distVol = (float) Math.max(0.0, Math.min(1.0, 1.0 / Math.max(1, dist / 16.0)));

                var toScr = new net.minecraft.world.phys.Vec3(dx, 0, dz).normalize();
                float pan = (float) Math.max(-1.0, Math.min(1.0, right.dot(toScr)));

                lVol = distVol * u * leftFactor  * (float) Math.sqrt((1 - pan) / 2);
                rVol = distVol * u * rightFactor * (float) Math.sqrt((1 + pan) / 2);
            }

            sumL2 += lVol * lVol;
            sumR2 += rVol * rVol;
        }

        // 多声源能量叠加，上限钳制在用户设定总音量 u 内
        float finalL = (float) Math.min(u, Math.sqrt(sumL2));
        float finalR = (float) Math.min(u, Math.sqrt(sumR2));

        if (ap != null) ap.setSpatialVolumes(finalL, finalR);
        else mp.setSpatialFallback(finalL, finalR);
    }

    public static void stopAll() {
        if (players.isEmpty() && audioPlayers.isEmpty()) return;
        System.out.println("[VideoPlayer] stopAll: 销毁 " + players.size() + " 个播放器");
        for (var mp : players.values()) mp.stopPulling();
        players.clear();
        for (var ap : audioPlayers.values()) ap.stop();
        audioPlayers.clear();
        uvRecalculated.clear();
        videoFrameSeq.clear();
        uvManuallyEdited.clear();
        playbackStartMs.clear();
        playbackStartSecs.clear();
        if (placeholderImage != null) { placeholderImage.close(); placeholderImage = null; }
        if (borderCache != null) { borderCache.close(); borderCache = null; borderCacheW = -1; borderCacheH = -1; }
        ClientScreenRenderManager.clearAll();
        stopByDistance.clear();
        pauseByDistance.clear();
        playerKeys.clear();
        // 清空快照缓存：残留的 PLAYING 快照会在重进世界（单机）时被 onTick 重建播放器
        ClientVideoPlayerCache.clear();
    }

    public static void stopLocal(UUID playerId) {
        stopLocalPlayer(playerId);
        stopByDistance.remove(playerId);
        pauseByDistance.remove(playerId);
        ClientVideoPlayerCache.forceStop(playerId);
    }

    // ===== UV 与画幅自适应机制 =====

    private static final Map<UUID, Double> screenBaseAspects = new ConcurrentHashMap<>();
    private static final Map<UUID, Double> screenAspectRatios = new ConcurrentHashMap<>();
    private static final Map<UUID, Double> lastKnownAspects = new ConcurrentHashMap<>();

    /**
     * 每次玩家手动编辑 UV（滑块拖动、数值修改、手柄调整、保存）后调用：
     * 强制重置当前自适应重算系数为 1.0，并将当前视频画幅锚定为新的基准比例！
     */
    public static void markUvManuallyEdited(UUID screenId) {
        uvManuallyEdited.put(screenId, true);
        resetAspectScaleRatio(screenId);
    }

    public static void resetAspectScaleRatio(UUID screenId) {
        screenAspectRatios.put(screenId, 1.0);
        UUID pid = findScreenPlayerId(screenId);
        if (pid != null) {
            double cur = getVideoAspect(pid);
            screenBaseAspects.put(screenId, cur);
        }
    }

    public static double getAspectScaleRatio(UUID screenId) {
        return screenAspectRatios.getOrDefault(screenId, 1.0);
    }

    public static double getBaseAspect(UUID screenId) {
        return screenBaseAspects.getOrDefault(screenId, 16.0 / 9.0);
    }

    public static UUID findScreenPlayerId(UUID screenId) {
        var snapshot = ClientVideoPlayerCache.getSnapshot();
        if (snapshot != null) {
            for (var p : snapshot.players()) {
                for (var s : p.screens()) {
                    if (s.id().equals(screenId)) return p.id();
                }
            }
        }
        return null;
    }

    public static void updateAspectRatiosForPlayer(UUID pid, VideoPlayerData player, double currentAspect) {
        if (currentAspect <= 0.01) currentAspect = 16.0 / 9.0;
        for (var sd : player.screens()) {
            if (sd.isSphere()) continue;
            UUID sid = sd.id();
            Double base = screenBaseAspects.get(sid);
            if (base == null || base <= 0.01) {
                screenBaseAspects.put(sid, currentAspect);
                screenAspectRatios.put(sid, 1.0);
            } else {
                // 当视频画幅比例变化时双向自适应重算：
                // 宽屏化 (小变大 currentAspect > base) 缩放放大，窄屏化 (大变小 currentAspect < base) 缩放缩小
                double ratio = currentAspect / base;
                screenAspectRatios.put(sid, ratio);
            }
        }
    }

    public static boolean isUvManuallyEdited(UUID screenId) { return uvManuallyEdited.getOrDefault(screenId, false); }

    private static void recalcUvForVideo(UUID pid, VideoPlayerData player, double videoAspect) {
        // 全新 UV 架构：屏幕默认 16:9 画布居中，非 16:9 视频在渲染端通过 MetricPlaneProjection 动态等比适应，不再篡改屏幕自身 UV Transform
    }

    /**
     * 屏幕顶点在 UV 方向上的跨距 {uSpan, vSpan}：u 轴 = 首条非退化边方向
     * （与渲染端 Plane.D3D22D 的 UV 基一致），v = 法线 × u。
     * 退化（边长为 0 / 顶点共线）返回 null。
     */
    private static double[] uvSpanOf(List<ScreenVertex> verts) {
        int n = verts.size();
        if (n < 3) return null;
        ScreenVertex p0 = null;
        double ux = 0, uy = 0, uz = 0;
        double eLen = 0;
        for (int i = 0; i < n; i++) {
            ScreenVertex a = verts.get(i), b = verts.get((i + 1) % n);
            double ex = b.x() - a.x(), ey = b.y() - a.y(), ez = b.z() - a.z();
            eLen = Math.sqrt(ex * ex + ey * ey + ez * ez);
            if (eLen > 1e-4) {
                p0 = a;
                ux = ex / eLen; uy = ey / eLen; uz = ez / eLen;
                break;
            }
        }
        if (p0 == null) return null;
        // 法线：在其余顶点中找一个与首边不平行的点
        double nx = 0, ny = 0, nz = 0;
        double nLen = 0;
        for (ScreenVertex v : verts) {
            double ax = v.x() - p0.x(), ay = v.y() - p0.y(), az = v.z() - p0.z();
            double cx = ay * uz - az * uy, cy = az * ux - ax * uz, cz = ax * uy - ay * ux;
            nLen = Math.sqrt(cx * cx + cy * cy + cz * cz);
            if (nLen > 1e-4) { nx = cx / nLen; ny = cy / nLen; nz = cz / nLen; break; }
        }
        if (nLen < 1e-4) return null;
        // v = 法线 × u（与渲染端一致的正交基）
        double vx = ny * uz - nz * uy, vy = nz * ux - nx * uz, vz = nx * uy - ny * ux;
        double minU = Double.MAX_VALUE, maxU = -Double.MAX_VALUE;
        double minV = Double.MAX_VALUE, maxV = -Double.MAX_VALUE;
        for (ScreenVertex v : verts) {
            double du = (v.x() - p0.x()) * ux + (v.y() - p0.y()) * uy + (v.z() - p0.z()) * uz;
            double dv = (v.x() - p0.x()) * vx + (v.y() - p0.y()) * vy + (v.z() - p0.z()) * vz;
            minU = Math.min(minU, du); maxU = Math.max(maxU, du);
            minV = Math.min(minV, dv); maxV = Math.max(maxV, dv);
        }
        double uSpan = maxU - minU, vSpan = maxV - minV;
        if (uSpan < 1e-4 || vSpan < 1e-4) return null;
        return new double[]{uSpan, vSpan};
    }
}
