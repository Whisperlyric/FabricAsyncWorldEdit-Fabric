/*
 * WorldEdit, a Minecraft world manipulation toolkit
 * Copyright (C) sk89q <http://www.sk89q.com>
 * Copyright (C) WorldEdit team and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.sk89q.worldedit.fabric.client;

import com.sk89q.worldedit.fabric.net.SelViewPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
//#if MC < 260200
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.phys.Vec3;
//#endif

/**
 * litematica 风格选区自绘（{@code /faweselmode litematica}）：半透明面包围 +
 * 相机对齐恒定像素宽的亮色描边条带（视线平行时几何退化为点，不存在
 * LINES 管线的屏幕空间外扩粗棒伪影）。选区包围盒由服务端经
 * {@link SelViewPayload} 推送；非 CUI 模式下同时反射清空 WorldEditCUI
 * 的会话状态使其停画。
 */
public final class SelectionRenderer {

    private static final float FACE_ALPHA = 0.10f;
    private static final float EDGE_ALPHA = 0.85f;
    private static final float EDGE_WIDTH_PX = 1.5f;

    private static volatile int mode = SelViewPayload.MODE_CUI;
    private static volatile boolean hasRegion;
    private static volatile int minX;
    private static volatile int minY;
    private static volatile int minZ;
    private static volatile int maxX;
    private static volatile int maxY;
    private static volatile int maxZ;
    private static volatile boolean cuiCleared;
    //#if MC < 260200
    private static RenderType faceType;
    private static RenderType edgeType;
    //#endif

    private SelectionRenderer() {
    }

    public static void init() {
        ClientPlayNetworking.registerGlobalReceiver(SelViewPayload.TYPE,
                (payload, context) -> apply(payload));
        //#if MC < 260200
        LevelRenderEvents.AFTER_TRANSLUCENT_FEATURES.register(SelectionRenderer::render);
        //#endif
    }

    /** Applies a mode/region snapshot pushed by the server. */
    public static void apply(SelViewPayload payload) {
        mode = payload.mode();
        hasRegion = payload.hasRegion();
        minX = payload.minX();
        minY = payload.minY();
        minZ = payload.minZ();
        maxX = payload.maxX();
        maxY = payload.maxY();
        maxZ = payload.maxZ();
        if (mode != SelViewPayload.MODE_CUI) {
            // CUI 包已被服务端停发，清掉客户端残留的旧选区数据
            clearCuiState();
        } else {
            cuiCleared = false;
        }
    }

    private static void clearCuiState() {
        if (cuiCleared || !FabricLoader.getInstance().isModLoaded("worldeditcui")) {
            return;
        }
        cuiCleared = true;
        try {
            Class<?> fabMod = Class.forName("org.enginehub.worldeditcui.fabric.FabricModWorldEditCUI");
            Object instance = fabMod.getMethod("getInstance").invoke(null);
            Object controller = fabMod.getMethod("getController").invoke(instance);
            controller.getClass().getMethod("clear").invoke(controller);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // CUI 未安装或内部结构变化：无可清理，静默
        }
    }

    private static void render(LevelRenderContext ctx) {
        //#if MC < 260200
        if (mode != SelViewPayload.MODE_LITEMATICA || !hasRegion) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        Vec3 camera = minecraft.gameRenderer.getMainCamera().position();
        double ax = minX - camera.x;
        double ay = minY - camera.y;
        double az = minZ - camera.z;
        double bx = maxX - camera.x;
        double by = maxY - camera.y;
        double bz = maxZ - camera.z;

        ensureTypes();
        // faces：半透明，两个绕行方向都发，避免依赖剔除状态
        try (ByteBufferBuilder faceAlloc = new ByteBufferBuilder(4096)) {
            BufferBuilder faces = new BufferBuilder(faceAlloc, VertexFormat.Mode.QUADS,
                    DefaultVertexFormat.POSITION_COLOR);
            quad(faces, ax, ay, az, bx, by, bz);
            MeshData faceMesh = faces.buildOrThrow();
            faceType.draw(faceMesh);
        }
        // edges：12 条棱，相机对齐恒定像素宽条带
        try (ByteBufferBuilder edgeAlloc = new ByteBufferBuilder(4096)) {
            BufferBuilder edges = new BufferBuilder(edgeAlloc, VertexFormat.Mode.QUADS,
                    DefaultVertexFormat.POSITION_COLOR);
            edge(edges, ax, ay, az, bx, ay, az);
            edge(edges, ax, by, az, bx, by, az);
            edge(edges, ax, ay, bz, bx, ay, bz);
            edge(edges, ax, by, bz, bx, by, bz);
            edge(edges, ax, ay, az, ax, by, az);
            edge(edges, bx, ay, az, bx, by, az);
            edge(edges, ax, ay, bz, ax, by, bz);
            edge(edges, bx, ay, bz, bx, by, bz);
            edge(edges, ax, ay, az, ax, ay, bz);
            edge(edges, bx, ay, az, bx, ay, bz);
            edge(edges, ax, by, az, ax, by, bz);
            edge(edges, bx, by, az, bx, by, bz);
            MeshData edgeMesh = edges.buildOrThrow();
            edgeType.draw(edgeMesh);
        }
        //#endif
    }

    //#if MC < 260200
    private static void quad(BufferBuilder buffer, double ax, double ay, double az,
            double bx, double by, double bz) {
        int color = color(0, 0xE5, 0xFF, FACE_ALPHA);
        buffer.addVertex((float) ax, (float) ay, (float) az).setColor(color);
        buffer.addVertex((float) ax, (float) by, (float) bz).setColor(color);
        buffer.addVertex((float) bx, (float) by, (float) bz).setColor(color);
        buffer.addVertex((float) bx, (float) ay, (float) az).setColor(color);
        buffer.addVertex((float) bx, (float) ay, (float) az).setColor(color);
        buffer.addVertex((float) bx, (float) by, (float) bz).setColor(color);
        buffer.addVertex((float) ax, (float) by, (float) bz).setColor(color);
        buffer.addVertex((float) ax, (float) ay, (float) az).setColor(color);
    }

    /** 相机对齐恒定像素宽条带；线段朝向相机时侧向量退化，按一个点处理。 */
    private static void edge(BufferBuilder buffer, double ax, double ay, double az,
            double bx, double by, double bz) {
        Minecraft minecraft = Minecraft.getInstance();
        double dx = bx - ax;
        double dy = by - ay;
        double dz = bz - az;
        // 相对坐标下相机在原点，视线向量 = 顶点向量本身
        double cx = dy * az - dz * ay;
        double cy = dz * ax - dx * az;
        double cz = dx * ay - dy * ax;
        double len = Math.sqrt(cx * cx + cy * cy + cz * cz);
        double midX = (ax + bx) / 2;
        double midY = (ay + by) / 2;
        double midZ = (az + bz) / 2;
        double dist = Math.sqrt(midX * midX + midY * midY + midZ * midZ);
        if (dist < 1.0e-4) {
            return;
        }
        double fovRadians = Math.toRadians(minecraft.options.fov().get());
        double screenHeight = minecraft.getWindow().getHeight();
        double halfWorld = EDGE_WIDTH_PX * 0.5 * dist * 2.0 * Math.tan(fovRadians / 2)
                / screenHeight;
        int color = color(0, 0xE5, 0xFF, EDGE_ALPHA);
        if (len < 1.0e-6) {
            // 线段朝向相机：中点处画一个短条带（视觉为一个亮点）
            buffer.addVertex((float) (midX - halfWorld), (float) midY, (float) midZ)
                    .setColor(color);
            buffer.addVertex((float) (midX + halfWorld), (float) midY, (float) midZ)
                    .setColor(color);
            buffer.addVertex((float) (midX + halfWorld), (float) (midY + 2 * halfWorld),
                    (float) midZ).setColor(color);
            buffer.addVertex((float) (midX - halfWorld), (float) (midY + 2 * halfWorld),
                    (float) midZ).setColor(color);
            return;
        }
        cx = cx / len * halfWorld;
        cy = cy / len * halfWorld;
        cz = cz / len * halfWorld;
        buffer.addVertex((float) (ax + cx), (float) (ay + cy), (float) (az + cz))
                .setColor(color);
        buffer.addVertex((float) (bx + cx), (float) (by + cy), (float) (bz + cz))
                .setColor(color);
        buffer.addVertex((float) (bx - cx), (float) (by - cy), (float) (bz - cz))
                .setColor(color);
        buffer.addVertex((float) (ax - cx), (float) (ay - cy), (float) (az - cz))
                .setColor(color);
    }

    private static int color(int r, int g, int b, float alpha) {
        int a = (int) (alpha * 255) & 0xFF;
        return (a << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    private static void ensureTypes() {
        if (faceType == null) {
            faceType = buildType("hfut_sel_faces", CompareOp.LESS_THAN_OR_EQUAL);
        }
        if (edgeType == null) {
            edgeType = buildType("hfut_sel_edges", CompareOp.LESS_THAN_OR_EQUAL);
        }
    }

    /**
     * 与 WorldEditCUI 新管线同配方：MATRICES_PROJECTION_SNIPPET +
     * core/position_color + TRANSLUCENT 混合 + POSITION_COLOR/QUADS +
     * 双面 + 深度测试。
     */
    private static RenderType buildType(String name, CompareOp depthOp) {
        var snippet = RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
                .withVertexShader("core/position_color")
                .withFragmentShader("core/position_color")
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS)
                .withCull(false)
                .withDepthStencilState(DepthStencilState.DEFAULT)
                .buildSnippet();
        var pipeline = RenderPipeline.builder(snippet,
                        RenderPipelines.MATRICES_FOG_SNIPPET,
                        RenderPipelines.GLOBALS_SNIPPET)
                .withLocation("fawe:" + name)
                .withDepthStencilState(new DepthStencilState(depthOp, true))
                .build();
        var setup = RenderSetup.builder(pipeline).createRenderSetup();
        return RenderType.create("fawe:" + name, setup);
    }
    //#endif
}
