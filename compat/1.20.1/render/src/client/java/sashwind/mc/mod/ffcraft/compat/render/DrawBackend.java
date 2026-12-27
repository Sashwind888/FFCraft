package sashwind.mc.mod.ffcraft.compat.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.logging.Logger;

public class DrawBackend {
    private static final Logger LOGGER = Logger.getLogger("FFCraft-DrawBackend");

    boolean closed = false;
    int POSx, POSy, POSz;
    TopologyCompat VFM;

    public ArrayList<Vertex> vertices = new ArrayList<>();
    public AbstractTexture WAYPOINT_TEXTURE;
    public ResourceLocation activeTextureId;
    private ResourceLocation waypointTextureId;
    public RenderType renderType;
    public WaypointRenderState waypointState;

    private static final java.util.concurrent.atomic.AtomicInteger PLACEHOLDER_COUNTER =
            new java.util.concurrent.atomic.AtomicInteger(0);
    private static final String MOD_ID = "ffcraft";

    public DrawBackend(int x, int y, int z, TopologyCompat topo) {
        POSx = x; POSy = y; POSz = z;
        VFM = topo;

        // 使用原版内置 RenderType，确保光影（Iris/Oculus）完全兼容，禁止构造自定义 RenderPipeline
        if (VFM.isLine()) {
            renderType = RenderType.lines();
        } else {
            renderType = RenderType.debugQuads();
        }
    }

    public void extractWaypoint() {
        if (closed) return;
        waypointState = new WaypointRenderState(POSx, POSy, POSz, 1f, 1f, 1f, 1f);
    }

    public BufferBuilder buffer = new BufferBuilder(RenderType.SMALL_BUFFER_SIZE);
    // 保持字段兼容，避免旧引用报 NoSuchFieldError
    public Object vertexBuffer = null;

    public void renderAndDrawWaypoint(WorldRenderContext context) {
        if (closed) return;
        extractWaypoint();
        if (WAYPOINT_TEXTURE == null) {
            waypointTextureId = new ResourceLocation(MOD_ID, "_placeholder" + PLACEHOLDER_COUNTER.getAndIncrement());
            TextureManager textureManager = Minecraft.getInstance().getTextureManager();
            DynamicTexture dt = new DynamicTexture(1, 1, true);
            textureManager.register(waypointTextureId, dt);
            NativeImage img = createPlaceholderImage(1, 1);
            dt.setPixels(img);
            dt.upload();
            img.close();
            WAYPOINT_TEXTURE = dt;
            if (activeTextureId == null) {
                activeTextureId = waypointTextureId;
            }
        }

        // 视频面片使用原版 entityCutoutNoCull(activeTextureId)（双面、带深度测试、全亮、Iris/Oculus 兼容）
        if (!VFM.isLine()) {
            ResourceLocation texId = activeTextureId != null ? activeTextureId : waypointTextureId;
            if (texId != null) {
                renderType = RenderType.entityCutoutNoCull(texId);
            }
        }

        renderWaypoint(context);
        drawWaypoint(Minecraft.getInstance(), renderType);
    }

    public void renderWaypoint(WorldRenderContext context) {
        if (closed) return;
        if (vertices.isEmpty() || WAYPOINT_TEXTURE == null) {
            return;
        }
        if (VFM.isLine() && vertices.size() < 2) {
            return;
        }
        if (VFM == TopologyCompat.TRIANGLES && vertices.size() < 3) {
            return;
        }
        if (buffer.building()) {
            buffer.clear();
        }
        PoseStack matrices = context.matrixStack();
        Vec3 camera = context.camera().getPosition();
        matrices.pushPose();
        matrices.translate(-camera.x, -camera.y, -camera.z);

        VertexFormat.Mode mode = renderType.mode();
        VertexFormat format = renderType.format();
        buffer.begin(mode, format);

        int emitted = renderFilledBox(matrices.last().pose(), buffer, waypointState.r(), waypointState.g(), waypointState.b(), waypointState.a());
        matrices.popPose();
        if (emitted == 0 && buffer.building()) {
            buffer.clear();
        }
    }

    public int renderFilledBox(Matrix4f positionMatrix, BufferBuilder buffer, float red, float green, float blue, float alpha) {
        if (closed) return 0;
        int emitted = 0;
        if (VFM.isLine()) {
            if (VFM == TopologyCompat.DEBUG_LINE_STRIP) {
                for (int i = 0; i < vertices.size() - 1; i++) {
                    emitted += emitLineSegment(positionMatrix, buffer, vertices.get(i), vertices.get(i + 1));
                }
            } else {
                for (int i = 0; i + 1 < vertices.size(); i += 2) {
                    emitted += emitLineSegment(positionMatrix, buffer, vertices.get(i), vertices.get(i + 1));
                }
            }
        } else if (VFM == TopologyCompat.TRIANGLES) {
            for (int i = 0; i + 2 < vertices.size(); i += 3) {
                Vertex v0 = vertices.get(i);
                Vertex v1 = vertices.get(i + 1);
                Vertex v2 = vertices.get(i + 2);
                emitEntityVertex(positionMatrix, buffer, v0);
                emitEntityVertex(positionMatrix, buffer, v1);
                emitEntityVertex(positionMatrix, buffer, v2);
                emitEntityVertex(positionMatrix, buffer, v2);
                emitted += 4;
            }
        } else {
            for (Vertex v : vertices) {
                emitEntityVertex(positionMatrix, buffer, v);
                emitted++;
            }
        }
        return emitted;
    }

    private static int emitLineSegment(Matrix4f positionMatrix, BufferBuilder buffer, Vertex a, Vertex b) {
        float dx = b.x - a.x;
        float dy = b.y - a.y;
        float dz = b.z - a.z;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-6f) return 0;
        float nx = dx / len;
        float ny = dy / len;
        float nz = dz / len;
        buffer.vertex(positionMatrix, a.x, a.y, a.z)
                .color(a.r, a.g, a.b, a.a)
                .normal(nx, ny, nz)
                .endVertex();
        buffer.vertex(positionMatrix, b.x, b.y, b.z)
                .color(b.r, b.g, b.b, b.a)
                .normal(nx, ny, nz)
                .endVertex();
        return 2;
    }

    private static void emitEntityVertex(Matrix4f positionMatrix, BufferBuilder buffer, Vertex v) {
        buffer.vertex(positionMatrix, v.x, v.y, v.z)
                .color(1f, 1f, 1f, v.a)
                .uv(v.u, v.v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT)
                .normal(0f, 1f, 0f)
                .endVertex();
    }

    public void drawWaypoint(Minecraft client, RenderType type) {
        if (closed || vertices.isEmpty() || WAYPOINT_TEXTURE == null || !buffer.building()) return;
        if (VFM.isLine()) {
            RenderSystem.lineWidth(Math.max(5.0f, client.getWindow().getWidth() / 1920.0f * 5.0f));
            try {
                type.end(buffer, RenderSystem.getVertexSorting());
            } finally {
                RenderSystem.lineWidth(1.0f);
            }
        } else {
            type.end(buffer, RenderSystem.getVertexSorting());
        }
    }

    public static void setScreenCompat(Minecraft client, net.minecraft.client.gui.screens.Screen screen) {
        client.setScreen(screen);
    }

    public record WaypointRenderState(int x, int y, int z, float r, float g, float b, float a) {}

    private NativeImage createPlaceholderImage(int width, int height) {
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, width, height, false);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                img.setPixelRGBA(x, y, 0xFFFFFFFF);
            }
        }
        return img;
    }

    public void close() {
        if (closed) return;
        closed = true;
        try { if (buffer != null && buffer.building()) buffer.clear(); } catch (Exception e) {}
        if (vertices != null) vertices.clear();
        if (waypointTextureId != null && WAYPOINT_TEXTURE != null) {
            try { Minecraft.getInstance().getTextureManager().release(waypointTextureId); } catch (Exception e) {}
            WAYPOINT_TEXTURE.close();
        }
        WAYPOINT_TEXTURE = null;
        activeTextureId = null;
        waypointTextureId = null;
    }

    public static void cleanupStatics() {
    }
}
