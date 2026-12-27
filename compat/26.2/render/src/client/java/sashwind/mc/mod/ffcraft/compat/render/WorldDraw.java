package sashwind.mc.mod.ffcraft.compat.render;

import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

public class WorldDraw {
    DrawBackend backend;
    private final Queue<Runnable> RENDER_TASKS = new ConcurrentLinkedQueue<>();
    DynamicTexture dynamicTexture;
    private int currentWidth, currentHeight;

    private static final java.util.concurrent.atomic.AtomicInteger TEXTURE_ID_COUNTER =
            new java.util.concurrent.atomic.AtomicInteger(0);
    private static final String MOD_ID = "ffcraft";
    private final Identifier VIDEO_TEXTURE_ID;

    public WorldDraw(int x, int y, int z, TopologyCompat topo) {
        VIDEO_TEXTURE_ID = Identifier.fromNamespaceAndPath(MOD_ID, "stream_" + TEXTURE_ID_COUNTER.getAndIncrement());
        backend = new DrawBackend(x, y, z, topo);
    }

    public void init() {
        LevelRenderEvents.END_EXTRACTION.register(backend::extractWaypoint);
        // 先 draw（用上帧已上传的纹理），再 flush（为本帧 upload 下帧使用）
        // Blaze3D 不允许同帧创建+使用 GPU 纹理
        LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN.register(backend::renderAndDrawWaypoint);
        LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN.register(this::RENDER_TASKS_FLUSH);
    }

    public void addVertices(float x, float y, float z, int light, float u, float v, float r, float g, float b, float a) {
        int l = ((light & 0xFF) << 16) | (light & 0xFF);
        backend.vertices.add(new Vertex(x, y, z, r, g, b, a, u, v, l, 0, 1, 0));
    }

    public void clearVertices() { backend.vertices.clear(); }

    // ──────────────────────────────────────────────
    //  逐屏纹理：copy 数据后 RENDER_TASKS 创建独立 DynamicTexture
    // ──────────────────────────────────────────────
    public void setTexture(int w, int h, NativeImage image) {
        int size = w * h * 4;
        long srcPtr = image.getPointer();
        NativeImage.Format fmt = image.format();
        byte[] rawPixels = new byte[size];
        org.lwjgl.system.MemoryUtil.memByteBuffer(srcPtr, size).get(rawPixels);

        RENDER_TASKS.offer(() -> {
            NativeImage nativeImage = null;
            try {
                nativeImage = new NativeImage(fmt, w, h, false);
                // 单次 memCopy（原先 int[] 中转拷贝完全冗余：拷完即丢，从未使用）
                ByteBuffer dst = org.lwjgl.system.MemoryUtil.memByteBuffer(nativeImage.getPointer(), size);
                dst.put(rawPixels);
                // 批量强制 alpha=255（mpv rgb0 的 alpha 是垃圾值；int 批量比逐字节快 4 倍）
                dst.rewind();
                IntBuffer ib = dst.asIntBuffer();
                int n = w * h;
                for (int i = 0; i < n; i++) ib.put(i, ib.get(i) | 0xFF000000);
                ensureTexture(w, h);
                dynamicTexture.setPixels(nativeImage);
                dynamicTexture.upload();
                backend.WAYPOINT_TEXTURE = dynamicTexture;
            } finally {
                if (nativeImage != null) nativeImage.close();
            }
        });
    }

    public void setTexture(int w, int h, Buffer[] image) {
        Buffer[] pixels = image.clone();
        RENDER_TASKS.offer(() -> {
            ensureTexture(w, h);
            NativeImage nativeImage = null;
            try {
                nativeImage = bufferArrayToNativeImage(w, h, pixels, false);
                dynamicTexture.setPixels(nativeImage);
                dynamicTexture.upload();
                backend.WAYPOINT_TEXTURE = dynamicTexture;
            } finally {
                if (nativeImage != null) nativeImage.close();
            }
        });
    }

    public void close() {
        // 立即设置 closed 标志，阻止后续渲染回调执行
        backend.closed = true;

        // GPU 资源必须由渲染线程释放，不能直接在 Netty/其他线程调用
        // 提交到 RENDER_TASKS，由下一帧 RENDER_TASKS_FLUSH 在渲染线程执行
        RENDER_TASKS.offer(() -> {
            try {
                if (backend.vertexBuffer != null) { backend.vertexBuffer.close(); backend.vertexBuffer = null; }
            } catch (Exception e) { System.err.println("[WorldDraw.close] vertexBuffer: " + e); }
            try {
                if (dynamicTexture != null) {
                    Minecraft.getInstance().getTextureManager().release(VIDEO_TEXTURE_ID);
                    dynamicTexture.close();
                    dynamicTexture = null;
                }
            } catch (Exception e) { System.err.println("[WorldDraw.close] dynamicTexture: " + e); }
            try {
                if (backend.WAYPOINT_TEXTURE != null) { backend.WAYPOINT_TEXTURE.close(); backend.WAYPOINT_TEXTURE = null; }
            } catch (Exception e) { System.err.println("[WorldDraw.close] WAYPOINT_TEXTURE: " + e); }
            try {
                backend.close();
            } catch (Exception e) { System.err.println("[WorldDraw.close] DrawBackend: " + e); }
        });

        // 非 GPU 资源可立即清理
        clearVertices();
    }

    // ──────────────────────────────────────────────
    //  内部方法
    // ──────────────────────────────────────────────
    private void ensureTexture(int w, int h) {
        TextureManager textureManager = Minecraft.getInstance().getTextureManager();
        if (dynamicTexture == null || currentWidth != w || currentHeight != h) {
            if (dynamicTexture != null) textureManager.release(VIDEO_TEXTURE_ID);
            dynamicTexture = new DynamicTexture(MOD_ID + ".stream", w, h, true);
            textureManager.register(VIDEO_TEXTURE_ID, dynamicTexture);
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
                pixels[i] = (0xFF << 24) | (b << 16) | (g << 8) | r; // 强制 alpha=255
            }
        } else {
            dstIntBuf.put(srcIntBuf);
            // 强制所有像素 alpha=255（视频帧不含有效透明通道，避免黑边透底）
            for (int i = 0; i < pixelCount; i++) {
                pixels[i] = pixels[i] | 0xFF000000;
            }
        }
        return nativeImage;
    }

    private void RENDER_TASKS_FLUSH(LevelRenderContext ctx) {
        Runnable task = RENDER_TASKS.poll();
        while (task != null) {
            try { task.run(); } catch (Throwable e) { System.err.println("[RENDER_TASKS_FLUSH] " + e); }
            task = RENDER_TASKS.poll();
        }
    }
}
