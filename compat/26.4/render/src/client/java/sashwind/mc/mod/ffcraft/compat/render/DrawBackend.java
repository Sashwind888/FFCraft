package sashwind.mc.mod.ffcraft.compat.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelTerrainRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.EntityRenderPipelineVariant;
import net.minecraft.client.renderer.pipeline.variant.LineRenderPipelineVariant;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.logging.Logger;

public class DrawBackend {
    private static final Logger LOGGER = Logger.getLogger("FFCraft-DrawBackend");

    boolean closed = false;
    int POSx, POSy, POSz;
    TopologyCompat VFM;
    public ArrayList<Vertex> vertices = new ArrayList<>();
    public GpuTextureView WAYPOINT_TEXTURE_VIEW;
    private GpuTexture placeholderTexture;
    private GpuTextureView placeholderTextureView;
    public RenderPipeline FILLED_THROUGH_WALLS;
    public WaypointRenderState waypointState;

    private static final java.util.concurrent.atomic.AtomicInteger PLACEHOLDER_COUNTER =
            new java.util.concurrent.atomic.AtomicInteger(0);
    private static final String MOD_ID = "ffcraft";

    private static GpuTexture OVERLAY_WHITE_TEXTURE;
    private static GpuTextureView OVERLAY_WHITE_VIEW;

    private static PrimitiveTopology toPrimitiveTopology(TopologyCompat t) {
        return switch (t) {
            case TRIANGLES -> PrimitiveTopology.TRIANGLES;
            case LINES, DEBUG_LINE_STRIP -> PrimitiveTopology.LINES;
            case QUADS -> PrimitiveTopology.QUADS;
        };
    }

    private static void ensureOverlayWhite() {
        if (OVERLAY_WHITE_VIEW != null && OVERLAY_WHITE_TEXTURE != null && !OVERLAY_WHITE_TEXTURE.isClosed()) return;
        GpuDevice device = RenderSystem.getDevice();
        OVERLAY_WHITE_TEXTURE = device.createTexture(
                () -> MOD_ID + ".overlay_white",
                GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                GpuFormat.RGBA8_UNORM,
                1, 1, 1, 1);
        OVERLAY_WHITE_VIEW = device.createTextureView(OVERLAY_WHITE_TEXTURE);
        try (NativeImage img = new NativeImage(NativeImage.Format.RGBA, 1, 1, false)) {
            img.setPixel(0, 0, 0xFFFFFFFF);
            img.writeToGpuTexture(device.createCommandEncoder(), OVERLAY_WHITE_TEXTURE);
        }
    }

    public DrawBackend(int x, int y, int z, TopologyCompat topo) {
        POSx = x; POSy = y; POSz = z;
        VFM = topo;

        if (VFM.isLine()) {
            FILLED_THROUGH_WALLS = RenderPipelines.lines(
                    new RenderPipelines.LinesParameters(LineRenderPipelineVariant.SOLID, null));
            LOGGER.info("[ctor] Using RenderPipelines.lines(SOLID) for " + VFM);
        } else {
            FILLED_THROUGH_WALLS = RenderPipelines.entity(
                    new RenderPipelines.EntityParameters(EntityRenderPipelineVariant.CUTOUT, null));
            LOGGER.info("[ctor] Using RenderPipelines.entity(CUTOUT) for " + VFM);
        }
    }

    public void extractWaypoint(LevelExtractionContext context) {
        if (closed) return;
        waypointState = new WaypointRenderState(POSx, POSy, POSz, 1, 1, 1, 1);
    }

    public final ByteBufferBuilder ALLOCATOR = new ByteBufferBuilder(RenderType.SMALL_BUFFER_SIZE);
    public final Vector4f COLOR_MODULATOR = new Vector4f(1f, 1f, 1f, 1f);
    public final Vector3f MODEL_OFFSET = new Vector3f();
    public final Matrix4f TEXTURE_MATRIX = new Matrix4f();
    public BufferBuilder buffer;
    public MappableRingBuffer vertexBuffer;

    public void renderAndDrawWaypoint(LevelTerrainRenderContext context) {
        if (closed) return;
        ensureOverlayWhite();
        if (WAYPOINT_TEXTURE_VIEW == null) {
            GpuDevice device = RenderSystem.getDevice();
            String label = MOD_ID + ".placeholder_" + PLACEHOLDER_COUNTER.getAndIncrement();
            placeholderTexture = device.createTexture(
                    () -> label,
                    GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                    GpuFormat.RGBA8_UNORM,
                    1, 1, 1, 1);
            placeholderTextureView = device.createTextureView(placeholderTexture);
            try (NativeImage img = createPlaceholderImage(1, 1)) {
                img.writeToGpuTexture(device.createCommandEncoder(), placeholderTexture);
            }
            WAYPOINT_TEXTURE_VIEW = placeholderTextureView;
        }
        renderWaypoint(context);
        drawFilledThroughWalls(Minecraft.getInstance(), FILLED_THROUGH_WALLS);
    }

    public void renderWaypoint(LevelTerrainRenderContext context) {
        if (closed) return;
        try {
            ALLOCATOR.clear();
        } catch (IllegalStateException e) {
            LOGGER.warning("ALLOCATOR.clear() failed: " + e);
            buffer = null;
            return;
        }
        if (vertices.isEmpty() || WAYPOINT_TEXTURE_VIEW == null) {
            buffer = null;
            return;
        }
        if (VFM.isLine() && vertices.size() < 2) {
            buffer = null;
            return;
        }
        Vec3 camera = context.levelState().cameraRenderState.pos;
        Matrix4f pose = new Matrix4f().translation((float) -camera.x, (float) -camera.y, (float) -camera.z);
        buffer = new BufferBuilder(ALLOCATOR, toPrimitiveTopology(VFM), FILLED_THROUGH_WALLS.getVertexFormatBinding(0));
        renderFilledBox(pose, buffer);
    }

    public void renderFilledBox(Matrix4f positionMatrix, BufferBuilder buffer) {
        if (closed) return;
        if (VFM.isLine()) {
            float lineWidth = Math.max(5.0f, Minecraft.getInstance().getWindow().getAppropriateLineWidth() * 2.0f);
            if (VFM == TopologyCompat.DEBUG_LINE_STRIP) {
                for (int i = 0; i < vertices.size() - 1; i++) {
                    emitLineSegment(positionMatrix, buffer, vertices.get(i), vertices.get(i + 1), lineWidth);
                }
            } else {
                for (int i = 0; i + 1 < vertices.size(); i += 2) {
                    emitLineSegment(positionMatrix, buffer, vertices.get(i), vertices.get(i + 1), lineWidth);
                }
            }
        } else {
            for (Vertex v : vertices) {
                buffer.addVertex(positionMatrix, v.x, v.y, v.z)
                        .setColor(1f, 1f, 1f, v.a)
                        .setUv(v.u, v.v)
                        .setUv1(0, 0)
                        .setUv2(255, 255)
                        .setNormal(v.nx, v.ny, v.nz);
            }
        }
    }

    private static void emitLineSegment(Matrix4f positionMatrix, BufferBuilder buffer, Vertex a, Vertex b, float lineWidth) {
        float dx = b.x - a.x;
        float dy = b.y - a.y;
        float dz = b.z - a.z;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-6f) return;
        float nx = dx / len;
        float ny = dy / len;
        float nz = dz / len;
        buffer.addVertex(positionMatrix, a.x, a.y, a.z)
                .setColor(a.r, a.g, a.b, a.a)
                .setNormal(nx, ny, nz)
                .setLineWidth(lineWidth);
        buffer.addVertex(positionMatrix, b.x, b.y, b.z)
                .setColor(b.r, b.g, b.b, b.a)
                .setNormal(nx, ny, nz)
                .setLineWidth(lineWidth);
    }

    public void drawFilledThroughWalls(Minecraft client, RenderPipeline pipeline) {
        if (closed || vertices.isEmpty() || WAYPOINT_TEXTURE_VIEW == null || buffer == null) return;
        MeshData builtBuffer = buffer.build();
        if (builtBuffer == null) return;
        MeshData.DrawState drawParameters = builtBuffer.drawState();
        VertexFormat format = pipeline.getVertexFormatBinding(0);
        int vc = drawParameters.vertexCount();
        int ic = drawParameters.indexCount();

        int vertexBufferSize = vc * format.getVertexSize();
        int bufferCapacity = vertexBufferSize + (vertexBufferSize >> 2);
        if (vertexBuffer == null || vertexBuffer.size() < vertexBufferSize) {
            if (vertexBuffer != null) vertexBuffer.close();
            vertexBuffer = new MappableRingBuffer(() -> MOD_ID + " example render pipeline",
                    GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_MAP_WRITE, bufferCapacity);
        }
        GpuBuffer verts = vertexBuffer.currentBuffer();
        GpuBufferSlice uploadSlice = verts.slice(0, builtBuffer.vertexBuffer().remaining());
        try (GpuBufferSlice.MappedView mv = uploadSlice.map(false, true)) {
            MemoryUtil.memCopy(builtBuffer.vertexBuffer(), mv.data());
        } catch (Exception e) {
            LOGGER.warning("[draw] vertex upload failed: " + e);
        }

        if (closed) {
            builtBuffer.close();
            return;
        }
        GpuBuffer indices;
        IndexType indexType;
        boolean ownsIndexBuffer = false;
        if (VFM.isQuads()) {
            builtBuffer.sortQuads(ALLOCATOR, RenderSystem.getProjectionType().vertexSorting(), ChunkSectionLayer.TRANSLUCENT);
            indices = RenderSystem.getDevice().createBuffer(
                    () -> "immediate_index", GpuBuffer.USAGE_INDEX, builtBuffer.indexBuffer());
            indexType = drawParameters.indexType();
            ownsIndexBuffer = true;
        } else {
            RenderSystem.AutoStorageIndexBuffer shapeIndexBuffer =
                    RenderSystem.getSequentialBuffer(toPrimitiveTopology(VFM));
            indices = shapeIndexBuffer.getBuffer(ic);
            indexType = shapeIndexBuffer.type();
        }
        GpuBufferSlice dynamicTransforms = RenderSystem.getDynamicUniforms()
                .writeTransform(RenderSystem.getModelViewMatrixCopy(), COLOR_MODULATOR, MODEL_OFFSET, TEXTURE_MATRIX);
        RenderTarget rt = client.gameRenderer.mainRenderTarget();
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        try (RenderPass renderPass = encoder.createRenderPass(
                () -> MOD_ID + " example render pipeline rendering",
                RenderPassLayouts.COLOR_DEPTH,
                rt.getColorTextureView(), Optional.empty(),
                rt.getDepthTextureView(), OptionalDouble.empty())) {
            renderPass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, renderPass.activeSubpass()));
            RenderSystem.bindDefaultUniforms(renderPass);
            renderPass.setUniform("DynamicTransforms", dynamicTransforms);
            if (!VFM.isLine()) {
                GpuSampler pointSampler = RenderSystem.getSamplerCache().getSampler(
                        AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE,
                        FilterMode.NEAREST, FilterMode.NEAREST, false);
                renderPass.setUniform("Sampler0", WAYPOINT_TEXTURE_VIEW, pointSampler);
                renderPass.setUniform("Sampler2", client.gameRenderer.lightmap(), pointSampler);
                renderPass.setUniform("Sampler1", OVERLAY_WHITE_VIEW, pointSampler);
            }
            renderPass.setVertexBuffer(0, verts.slice());
            renderPass.setIndexBuffer(indices, indexType);
            renderPass.drawIndexed(ic, 1, 0, 0, 0);
        } catch (Exception e) {
            LOGGER.warning("[draw] render pass failed: " + e);
        }
        if (ownsIndexBuffer) {
            indices.close();
        }
        builtBuffer.close();
        if (vertexBuffer != null) vertexBuffer.rotate();
    }

    public static void setScreenCompat(Minecraft client, net.minecraft.client.gui.screens.Screen screen) {
        client.setScreenAndShow(screen);
    }

    public record WaypointRenderState(int x, int y, int z, float r, float g, float b, float a) {}

    private NativeImage createPlaceholderImage(int width, int height) {
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, width, height, false);
        long ptr = img.getPointer();
        ByteBuffer buf = MemoryUtil.memByteBuffer(ptr, width * height * 4);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                buf.put((byte) 0xFF); buf.put((byte) 0xFF);
                buf.put((byte) 0xFF); buf.put((byte) 0xFF);
            }
        }
        return img;
    }

    public void close() {
        if (closed) return;
        closed = true;
        if (vertexBuffer != null) { vertexBuffer.close(); vertexBuffer = null; }
        try { if (ALLOCATOR != null) ALLOCATOR.close(); } catch (Exception e) {}
        if (vertices != null) vertices.clear();
        if (WAYPOINT_TEXTURE_VIEW == placeholderTextureView) {
            WAYPOINT_TEXTURE_VIEW = null;
        }
        if (placeholderTextureView != null) {
            placeholderTextureView.close();
            placeholderTextureView = null;
        }
        if (placeholderTexture != null) {
            placeholderTexture.close();
            placeholderTexture = null;
        }
        WAYPOINT_TEXTURE_VIEW = null;
        buffer = null;
    }

    public static void cleanupStatics() {
        if (OVERLAY_WHITE_VIEW != null) {
            OVERLAY_WHITE_VIEW.close();
            OVERLAY_WHITE_VIEW = null;
        }
        if (OVERLAY_WHITE_TEXTURE != null) {
            OVERLAY_WHITE_TEXTURE.close();
            OVERLAY_WHITE_TEXTURE = null;
        }
    }
}
