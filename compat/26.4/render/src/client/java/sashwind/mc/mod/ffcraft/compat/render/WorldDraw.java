package sashwind.mc.mod.ffcraft.compat.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelTerrainRenderContext;

import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

public class WorldDraw {
    DrawBackend backend;
    private final Queue<Runnable> RENDER_TASKS = new ConcurrentLinkedQueue<>();
    private GpuTexture videoTexture;
    private GpuTextureView videoTextureView;
    private int currentWidth, currentHeight;

    private static final java.util.concurrent.atomic.AtomicInteger TEXTURE_ID_COUNTER =
            new java.util.concurrent.atomic.AtomicInteger(0);
    private static final String MOD_ID = "ffcraft";
    private final String textureLabel;

    public WorldDraw(int x, int y, int z, TopologyCompat topo) {
        textureLabel = MOD_ID + ".stream_" + TEXTURE_ID_COUNTER.getAndIncrement();
        backend = new DrawBackend(x, y, z, topo);
    }

    public void init() {
        LevelExtractionEvents.END_EXTRACTION.register(backend::extractWaypoint);
        // 26.4 RenderPearl: 在主 RenderPass 结束之后执行，避免在活跃 RenderPass 内上传纹理或嵌套 RenderPass
        LevelRenderEvents.AFTER_RENDER_PASS.register(backend::renderAndDrawWaypoint);
        LevelRenderEvents.AFTER_RENDER_PASS.register(this::RENDER_TASKS_FLUSH);
    }

    public void addVertices(float x, float y, float z, int light, float u, float v, float r, float g, float b, float a) {
        int l = ((light & 0xFF) << 16) | (light & 0xFF);
        backend.vertices.add(new Vertex(x, y, z, r, g, b, a, u, v, l, 0, 1, 0));
    }

    public void clearVertices() { backend.vertices.clear(); }

    // ──────────────────────────────────────────────
    //  逐屏纹理：copy 数据后在渲染线程上传到独立 GpuTexture
    // ──────────────────────────────────────────────
    public void setTexture(int w, int h, NativeImage image) {
        int size = w * h * 4;
        long srcPtr = image.getPointer();
        NativeImage.Format fmt = image.format();
        byte[] rawPixels = new byte[size];
        org.lwjgl.system.MemoryUtil.memByteBuffer(srcPtr, size).get(rawPixels);

        RENDER_TASKS.offer(() -> {
            if (backend.closed) return;
            NativeImage nativeImage = null;
            try {
                nativeImage = new NativeImage(fmt, w, h, false);
                ByteBuffer dst = org.lwjgl.system.MemoryUtil.memByteBuffer(nativeImage.getPointer(), size);
                dst.put(rawPixels);
                // 批量强制 alpha=255（mpv rgb0 的 alpha 是垃圾值）
                dst.rewind();
                IntBuffer ib = dst.asIntBuffer();
                int n = w * h;
                for (int i = 0; i < n; i++) ib.put(i, ib.get(i) | 0xFF000000);
                ensureTexture(w, h);
                nativeImage.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), videoTexture);
                backend.WAYPOINT_TEXTURE_VIEW = videoTextureView;
            } finally {
                if (nativeImage != null) nativeImage.close();
            }
        });
    }

    public void setTexture(int w, int h, Buffer[] image) {
        Buffer[] pixels = image.clone();
        RENDER_TASKS.offer(() -> {
            if (backend.closed) return;
            ensureTexture(w, h);
            NativeImage nativeImage = null;
            try {
                nativeImage = bufferArrayToNativeImage(w, h, pixels, false);
                nativeImage.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), videoTexture);
                backend.WAYPOINT_TEXTURE_VIEW = videoTextureView;
            } finally {
                if (nativeImage != null) nativeImage.close();
            }
        });
    }

    public void close() {
        backend.closed = true;

        RENDER_TASKS.offer(() -> {
            try {
                if (backend.WAYPOINT_TEXTURE_VIEW == videoTextureView) {
                    backend.WAYPOINT_TEXTURE_VIEW = null;
                }
                if (videoTextureView != null) {
                    videoTextureView.close();
                    videoTextureView = null;
                }
                if (videoTexture != null) {
                    videoTexture.close();
                    videoTexture = null;
                }
            } catch (Exception e) { System.err.println("[WorldDraw.close] videoTexture: " + e); }
            try {
                backend.close();
            } catch (Exception e) { System.err.println("[WorldDraw.close] DrawBackend: " + e); }
        });

        clearVertices();
    }

    // ──────────────────────────────────────────────
    //  内部方法
    // ──────────────────────────────────────────────
    private void ensureTexture(int w, int h) {
        if (videoTexture == null || videoTexture.isClosed() || currentWidth != w || currentHeight != h) {
            if (backend.WAYPOINT_TEXTURE_VIEW == videoTextureView) {
                backend.WAYPOINT_TEXTURE_VIEW = null;
            }
            if (videoTextureView != null) {
                videoTextureView.close();
                videoTextureView = null;
            }
            if (videoTexture != null) {
                videoTexture.close();
                videoTexture = null;
            }
            GpuDevice device = RenderSystem.getDevice();
            videoTexture = device.createTexture(
                    () -> textureLabel,
                    GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                    GpuFormat.RGBA8_UNORM,
                    w, h, 1, 1);
            videoTextureView = device.createTextureView(videoTexture);
            currentWidth = w;
            currentHeight = h;
        }
    }

    private NativeImage bufferArrayToNativeImage(int w, int h, Buffer[] image, boolean swapRB) {
        NativeImage nativeImage = new NativeImage(NativeImage.Format.RGBA, w, h, false);
        int pixelCount = w * h;
        if (image == null || image.length == 0 || image[0] == null) return nativeImage;
        int[] pixels = nativeImage.getPixels();
        Buffer srcBuf = image[0];
        IntBuffer srcIntBuf;
        if (srcBuf instanceof IntBuffer ib) srcIntBuf = ib;
        else if (srcBuf instanceof ByteBuffer bb) srcIntBuf = bb.asIntBuffer();
        else return nativeImage;
        srcIntBuf.rewind();
        IntBuffer dstIntBuf = IntBuffer.wrap(pixels);
        if (swapRB) {
            int[] temp = new int[pixelCount];
            srcIntBuf.get(temp, 0, Math.min(pixelCount, srcIntBuf.remaining()));
            for (int i = 0; i < pixelCount && i < temp.length; i++) {
                int val = temp[i];
                int r = (val >>> 16) & 0xFF;
                int g = (val >>> 8) & 0xFF;
                int b = val & 0xFF;
                pixels[i] = (0xFF << 24) | (b << 16) | (g << 8) | r;
            }
        } else {
            dstIntBuf.put(srcIntBuf);
            for (int i = 0; i < pixelCount; i++) {
                pixels[i] = pixels[i] | 0xFF000000;
            }
        }
        return nativeImage;
    }

    private void RENDER_TASKS_FLUSH(LevelTerrainRenderContext ctx) {
        Runnable task = RENDER_TASKS.poll();
        while (task != null) {
            try { task.run(); } catch (Throwable e) { System.err.println("[RENDER_TASKS_FLUSH] " + e); }
            task = RENDER_TASKS.poll();
        }
    }
}
